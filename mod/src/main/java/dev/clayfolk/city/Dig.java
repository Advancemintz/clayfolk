package dev.clayfolk.city;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Where an avatar digs, and how far it has got. Every step ends at a spot it can stand on, from where it
 * reaches all of the next one. What is left of a step is read from the world, so it does not matter who
 * digs it, or when.
 */
final class Dig {
    enum Kind {
        /** Straight into a hill. */
        QUARRY,
        /** Down a winding stair, and then along. */
        MINE
    }

    static final Codec<Dig> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("city").forGetter(d -> d.city),
            Codec.STRING.xmap(Kind::valueOf, Kind::name).fieldOf("kind").forGetter(d -> d.kind),
            Direction.CODEC.fieldOf("dir").forGetter(d -> d.dir),
            Codec.LONG_STREAM.fieldOf("way").forGetter(d -> d.way.stream().mapToLong(BlockPos::asLong)),
            Codec.INT.optionalFieldOf("along", 0).forGetter(d -> d.along),
            BlockPos.CODEC.optionalFieldOf("aim").forGetter(d -> Optional.ofNullable(d.aim)),
            Codec.BOOL.optionalFieldOf("done", false).forGetter(d -> d.done))
            .apply(i, (city, kind, dir, way, along, aim, done) -> new Dig(city, kind, dir, way.mapToObj(BlockPos::of).toList(), along, aim.orElse(null), done)));

    /** Of a quarry: how far in, to each side and up. A player reaches all of that from the middle. */
    static final int DEEP = 16, SIDE = 2, HIGH = 4;
    /** Steps down before the stair turns, and along a tunnel before it turns back, that far to the side. */
    private static final int FLIGHT = 6, TUNNEL = 40, APART = 4;
    /** How far it notices ore that lies open, and gets at it from where it stands. */
    private static final int SEES = 12, REACH = 3;
    private static final int LONGEST = 1500, TORCHES = 8;

    /** Whether it may dig here, and if ore is worth the trouble. */
    interface Rules {
        boolean may(BlockPos at);
    }

    final int city;
    final Kind kind;
    Direction dir;
    /** Every spot from the way in to where the work is. */
    final List<BlockPos> way;
    /** Steps since the bottom of the stair. */
    private int along;
    /** Ore it is making for, or null. */
    BlockPos aim;
    /** Nothing more to be had here. */
    boolean done;

    Dig(int city, Kind kind, Direction dir, BlockPos start) {
        this(city, kind, dir, List.of(start), 0, null, false);
    }

    private Dig(int city, Kind kind, Direction dir, List<BlockPos> way, int along, BlockPos aim, boolean done) {
        this.city = city;
        this.kind = kind;
        this.dir = dir;
        this.way = new ArrayList<>(way);
        this.along = along;
        this.aim = aim;
        this.done = done;
    }

    /** Where to stand for what comes next. */
    BlockPos head() {
        return way.getLast();
    }

    /**
     * What is still to be dug before the next step, in order. Empty if that is all, and then {@link #advance}
     * goes there. {@code depth} is how far down the ore is that it wants.
     */
    List<BlockPos> left(ServerLevel level, int depth, Rules rules) {
        if (done) return List.of();
        if (kind == Kind.QUARRY) return slice(level, rules);
        List<BlockPos> ore = open(level, head().above(), REACH);
        ore.removeIf(p -> !rules.may(p) || way.contains(p.above()));
        if (!ore.isEmpty()) return ore;
        BlockPos next = next(level, depth, rules);
        return next == null ? List.of() : solid(level, column(next));
    }

    private List<BlockPos> slice(ServerLevel level, Rules rules) {
        BlockPos mid = head().relative(dir);
        List<BlockPos> all = new ArrayList<>();
        for (int up = HIGH - 1; up >= 0; up--) {
            for (int side : new int[] {0, -1, 1, -2, 2}) all.add(mid.above(up).relative(dir.getClockWise(), side));
        }
        boolean all16 = way.size() > DEEP;
        if (all16 || !rules.may(mid) || all.stream().anyMatch(p -> !diggable(level.getBlockState(p)))) {
            done = true;
            return List.of();
        }
        return solid(level, all);
    }

    /** What has to be open to step from here to there. */
    private List<BlockPos> column(BlockPos next) {
        int up = next.getY() == head().getY() ? 1 : 2;
        List<BlockPos> out = new ArrayList<>();
        for (int y = up; y >= 0; y--) out.add(next.above(y));
        if (next.getY() > head().getY()) out.addFirst(head().above(2));
        return out;
    }

    private static List<BlockPos> solid(ServerLevel level, List<BlockPos> all) {
        List<BlockPos> out = new ArrayList<>(all);
        out.removeIf(p -> level.getBlockState(p).isAir() || level.getBlockState(p).is(Blocks.TORCH));
        return out;
    }

    /** The spot after this one, or null if there is no way on. Asked twice, it says the same. */
    private BlockPos next(ServerLevel level, int depth, Rules rules) {
        BlockPos at = head();
        if (way.size() >= LONGEST) {
            done = true;
            return null;
        }
        if (aim != null && !ore(level.getBlockState(aim))) aim = null;
        Set<BlockPos> been = new HashSet<>(way);
        int lowest = level.getMinY() + 6;
        Direction to = heading(at, depth);
        for (int turns = 0; turns < 4; turns++, to = to.getClockWise()) {
            int dy = aim != null ? Integer.signum(aim.getY() - at.getY()) : at.getY() > depth ? -1 : 0;
            if (at.getY() + dy < lowest) dy = 0;
            BlockPos next = at.relative(to).above(dy);
            if (been.contains(next) || !rules.may(next)) continue;
            // Nor from under its own feet.
            if (column(next).stream().allMatch(p -> diggable(level.getBlockState(p)) && !been.contains(p.above()))) return next;
        }
        done = true;
        StringBuilder why = new StringBuilder();
        for (Direction d : Direction.Plane.HORIZONTAL) for (int dy = -1; dy <= 1; dy++) {
            BlockPos n = at.relative(d).above(dy);
            why.append(d).append(dy).append(been.contains(n) ? " been" : "").append(rules.may(n) ? "" : " mayn't");
            for (BlockPos q : column(n)) if (!diggable(level.getBlockState(q))) why.append(' ').append(level.getBlockState(q)); else if (been.contains(q.above())) why.append(" floor");
            why.append("; ");
        }
        dev.clayfolk.Clayfolk.LOG.info("DBG stop at {} aim {} depth {}: {}", at, aim, depth, why);
        return null;
    }

    private Direction heading(BlockPos at, int depth) {
        if (aim != null) {
            int dx = aim.getX() - at.getX(), dz = aim.getZ() - at.getZ(), dy = Math.abs(aim.getY() - at.getY());
            if (Math.abs(dx) + Math.abs(dz) >= Math.max(dy, 1)) return Math.abs(dx) >= Math.abs(dz) ? dx > 0 ? Direction.EAST : Direction.WEST : dz > 0 ? Direction.SOUTH : Direction.NORTH;
            return way.size() % FLIGHT == 0 ? dir.getClockWise() : dir;
        }
        if (at.getY() > depth) return way.size() % FLIGHT == 0 ? dir.getClockWise() : dir;
        int lap = TUNNEL + APART, k = along % lap;
        if (along > 0 && (k == 0 || k == TUNNEL)) {
            int row = (along - 1) / lap;
            return row % 2 == 0 ? dir.getClockWise() : dir.getCounterClockWise();
        }
        return dir;
    }

    /** Goes on to the next spot, once nothing is left in the way. Returns false if it is finished here. */
    boolean advance(ServerLevel level, int depth, Rules rules) {
        if (done) return false;
        BlockPos next = kind == Kind.QUARRY ? head().relative(dir) : next(level, depth, rules);
        if (next == null) return false;
        if (kind == Kind.MINE && aim == null && next.getY() == head().getY()) along++;
        if (kind == Kind.MINE) dir = Direction.getApproximateNearest(next.getX() - head().getX(), 0, next.getZ() - head().getZ());
        BlockPos under = next.below();
        if (!level.getBlockState(under).isFaceSturdy(level, under, Direction.UP)) fill(level, under);
        way.add(next);
        if (way.size() % TORCHES == 0 && level.getBlockState(next).isAir()) level.setBlock(next, Blocks.TORCH.defaultBlockState(), Block.UPDATE_ALL);
        if (kind == Kind.MINE && aim == null && way.size() % 4 == 0) {
            aim = open(level, next, SEES).stream().filter(rules::may).findFirst().orElse(null);
        }
        return true;
    }

    /** Before a block goes, whatever would flow in is stopped up. */
    static void dam(ServerLevel level, BlockPos p, List<BlockPos> cells) {
        for (Direction d : Direction.values()) {
            BlockPos q = p.relative(d);
            BlockState s = level.getBlockState(q);
            if (!s.getFluidState().isEmpty() && !cells.contains(q)) fill(level, q);
        }
    }

    private static void fill(ServerLevel level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        if (s.isAir() || s.canBeReplaced() || !s.getFluidState().isEmpty()) level.setBlock(p, Blocks.COBBLESTONE.defaultBlockState(), Block.UPDATE_ALL);
    }

    /** Ore within so many blocks that something open lies against, nearest first. */
    static List<BlockPos> open(ServerLevel level, BlockPos c, int r) {
        List<BlockPos> out = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-r, -r, -r), c.offset(r, r, r))) {
            if (p.distSqr(c) > r * r + 1 || !Ground.loaded(level, p.getX(), p.getZ()) || !ore(level.getBlockState(p))) continue;
            for (Direction d : Direction.values()) {
                BlockPos q = p.relative(d);
                if (Ground.loaded(level, q.getX(), q.getZ()) && level.getBlockState(q).isAir()) {
                    out.add(p.immutable());
                    break;
                }
            }
        }
        out.sort(java.util.Comparator.comparingDouble(p -> p.distSqr(c)));
        return out;
    }

    /** Ore a city has a use for. */
    static boolean ore(BlockState s) {
        return s.is(BlockTags.IRON_ORES) || s.is(BlockTags.GOLD_ORES) || s.is(Blocks.DIAMOND_ORE) || s.is(Blocks.DEEPSLATE_DIAMOND_ORE) || s.is(BlockTags.COPPER_ORES);
    }

    private static final Set<Block> ROCK = new HashSet<>(Arrays.asList(Blocks.CALCITE, Blocks.DRIPSTONE_BLOCK, Blocks.POINTED_DRIPSTONE, Blocks.SMOOTH_BASALT,
            Blocks.MOSS_BLOCK, Blocks.MUD, Blocks.RED_SANDSTONE, Blocks.TERRACOTTA, Blocks.MAGMA_BLOCK, Blocks.SNOW, Blocks.ICE));

    /** Whether it is nothing but land. Open space is fine too, and so is water, as they stop that up. */
    static boolean diggable(BlockState s) {
        if (s.isAir() || s.is(Blocks.TORCH)) return true;
        if (s.hasBlockEntity()) return false;
        return Pit.natural(s) || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.ORES) || ROCK.contains(s.getBlock()) || s.liquid() || s.canBeReplaced() || Trees.leaf(s);
    }

    /** Whether this torch or stone is one of its own. */
    boolean left(BlockPos p) {
        BlockPos a = way.getFirst(), b = way.getLast();
        for (BlockPos w : way) if (Math.abs(w.getX() - p.getX()) <= 3 && Math.abs(w.getY() - p.getY()) <= 4 && Math.abs(w.getZ() - p.getZ()) <= 3) return true;
        return a.equals(p) || b.equals(p);
    }
}

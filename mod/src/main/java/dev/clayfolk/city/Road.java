package dev.clayfolk.city;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.clayfolk.mini.MiniBlock;
import dev.clayfolk.mini.MiniBlockEntity;
import dev.clayfolk.mini.MiniContent;
import dev.clayfolk.mini.Piece;
import dev.clayfolk.mini.PieceGrid;
import dev.clayfolk.mini.Shape;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * One stretch of trail or walkway, and what it looks like. It is a thin layer
 * of pieces on top of natural ground, so the ground itself never changes. Over
 * water, trails are lily pads and the rest are floating wooden bridges. Its
 * blocks are marked as {@link MiniBlock#PATH} until a player changes them.
 */
public final class Road {
    /** The kinds: worn earth, gravel with earth at the edges, and stone on a gravel bed. */
    public static final int TRAIL = 1, GRAVEL = 2, STONE = 3;
    /** How far from the middle the main part goes, and how far anything goes, in blocks. */
    private static final double[] CORE = {0, 0.3, 0.45, 0.55}, EDGE = {0, 0.65, 0.85, 1.1};
    /** Half the width of a bridge, with and without its edge. */
    private static final double DECK = 0.6, RAIL = 0.85;
    private static final int N = PieceGrid.SIZE;
    private static final int[][] SIDES = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};

    static final Codec<Road> CODEC = RecordCodecBuilder.create(i -> i.group(
            BlockPos.CODEC.fieldOf("from").forGetter(r -> r.from),
            Codec.LONG_STREAM.fieldOf("way").forGetter(r -> r.way.stream().mapToLong(BlockPos::asLong)),
            Codec.INT.fieldOf("tier").forGetter(r -> r.tier),
            Codec.INT.fieldOf("old").forGetter(r -> r.old),
            Codec.INT.fieldOf("done").forGetter(r -> r.done),
            Codec.LONG.listOf().optionalFieldOf("dug").forGetter(r -> r.asked ? Optional.of(List.copyOf(r.dug)) : Optional.empty())).apply(i, (from, way, tier, old, done, dug) -> {
                Road r = new Road(from, way.mapToObj(BlockPos::of).toList(), tier, old, done);
                dug.ifPresent(r.dug::addAll);
                r.asked = dug.isPresent();
                return r;
            }));

    /** What it was made for, such as a door. */
    final BlockPos from;
    /** The middle of it. Empty if there was no way through. */
    public final List<BlockPos> way;
    public int tier;
    /** What it was before, and how many blocks have been changed since: -1 once all have, so that nobody has to count again. */
    private int old, done;
    /** Where a player dug it up, so they do not want it there. */
    private final Set<Long> dug = new HashSet<>();
    /** False for one from before anybody kept count of that. Any hole in it may be a player's. */
    private boolean asked = true;
    private List<Spot> spots;
    private double[][] line;

    /** One block it covers, and the nearest point of the middle line. */
    private record Spot(int x, int z, int near) {}

    Road(BlockPos from, List<BlockPos> way, int tier) {
        this(from, way, tier, 0, 0);
    }

    private Road(BlockPos from, List<BlockPos> way, int tier, int old, int done) {
        this.from = from;
        this.way = List.copyOf(way);
        this.tier = tier;
        this.old = old;
        this.done = done;
    }

    /** Whether a block is part of a road nobody has changed. Where a road goes through a gate, it is a gate. */
    static boolean is(BlockState s) {
        return s.is(MiniContent.MINI_BLOCK) && s.getValue(MiniBlock.PATH) && s.getValue(MiniBlock.PART) == MiniBlock.Part.NONE;
    }

    public boolean finished() {
        return done < 0 || done >= spots().size();
    }

    int left() {
        return spots().size() - done;
    }

    void improve(int to) {
        if (to <= tier || !finished()) return;
        old = tier;
        tier = to;
        done = 0;
        spots = null;
    }

    /** Lays the next block. False if it has to wait: a player is standing there, or it is not loaded. */
    boolean lay(ServerLevel level, Faction folk, boolean noisy) {
        Spot s = spots().get(done);
        if (!lay(level, folk, s, noisy, false)) return false;
        if (++done >= spots().size()) {
            done = -1;
            spots = null;
            line = null;
        }
        return true;
    }

    /** A player broke a block here. */
    void dug(BlockPos p) {
        if (by(p)) dug.add(Wall.key(p.getX(), p.getZ()));
    }

    /** Fills one hole that no player made, and says where. {@code taken} is where other things stand. */
    BlockPos mend(ServerLevel level, Faction folk, Predicate<BlockPos> taken) {
        if (!finished() || way.isEmpty()) return null;
        if (!asked && !spots().stream().allMatch(s -> Ground.loaded(level, s.x, s.z))) return null;
        BlockPos filled = null;
        for (Spot s : spots()) {
            if (dug.contains(Wall.key(s.x, s.z)) || !Ground.loaded(level, s.x, s.z)) continue;
            int y = Ground.way(level, s.x, s.z);
            if (y == Ground.NONE) continue;
            BlockPos p = new BlockPos(s.x, y, s.z);
            if (!level.getBlockState(p).canBeReplaced() || taken.test(p)) continue;
            if (!asked) {
                dug.add(Wall.key(s.x, s.z));
                continue;
            }
            lay(level, folk, s, true, true);
            BlockState now = level.getBlockState(p);
            if (!is(now) && !now.is(Blocks.LILY_PAD)) continue; // nothing was meant to be there, or someone stands in it
            filled = p;
            break;
        }
        asked = true;
        rest();
        return filled;
    }

    /** Where another one filled a hole, this one shows too if it goes there. */
    void join(ServerLevel level, Faction folk, BlockPos p) {
        if (!finished() || !by(p)) return;
        for (Spot s : spots()) if (s.x == p.getX() && s.z == p.getZ()) lay(level, folk, s, false, true);
        rest();
    }

    /** Forgets long lists that are not needed for a while. */
    private void rest() {
        spots = null;
        line = null;
    }

    private boolean by(BlockPos p) {
        return way.stream().anyMatch(w -> Math.abs(w.getX() - p.getX()) < 4 && Math.abs(w.getZ() - p.getZ()) < 4 && Math.abs(w.getY() - p.getY()) < 4);
    }

    private boolean lay(ServerLevel level, Faction folk, Spot s, boolean noisy, boolean again) {
        // Steps look at the blocks on each side.
        for (int[] d : SIDES) if (!Ground.loaded(level, s.x + d[0], s.z + d[1])) return false;
        int y = Ground.way(level, s.x, s.z);
        if (y == Ground.NONE || Math.abs(y - way.get(s.near).getY()) > 2) return true;
        BlockPos p = new BlockPos(s.x, y, s.z);
        boolean wet = !level.getFluidState(p.below()).isEmpty();
        if (!wet && !Wall.natural(level.getBlockState(p.below()))) return true;
        BlockState there = level.getBlockState(p);
        boolean road = is(there), pad = wet && away(s.x + 0.5, s.z + 0.5, s.near) < 0.6;
        if (wet && tier == TRAIL) {
            if (pad && there.isAir()) level.setBlock(p, Blocks.LILY_PAD.defaultBlockState(), Block.UPDATE_ALL);
            return true;
        }
        if (wet && old == TRAIL && pad && !again) {
            // The pads they put down make way for a bridge. If one is gone, somebody took it.
            if (!there.is(Blocks.LILY_PAD) && !road) return true;
            if (!road) there = Blocks.AIR.defaultBlockState();
        }
        if (!road && (!there.isAir() && !there.canBeReplaced() || !there.getFluidState().isEmpty())) return true;
        // Somebody took this bit away, so they do not want it.
        if (!road && !again && old > (wet ? TRAIL : 0) && !PieceGrid.of(pieces(level, folk, old, s, y)).isEmpty()) return true;
        Piece[] next = pieces(level, folk, tier, s, y);
        if (road && level.getBlockEntity(p) instanceof MiniBlockEntity m) {
            // Where two meet, the better one shows.
            for (int i = 0; i < next.length; i++) {
                Piece had = m.grid().get(i % N, i / (N * N), i / N % N);
                if (rank(had) > rank(next[i])) next[i] = had;
            }
        }
        PieceGrid grid = PieceGrid.of(next);
        if (grid.isEmpty()) return true;
        AABB box = new AABB(p);
        for (var player : level.players()) if (!player.isSpectator() && player.getBoundingBox().intersects(box)) return false;
        if (!road) level.setBlock(p, MiniContent.MINI_BLOCK.defaultBlockState().setValue(MiniBlock.PATH, true), Block.UPDATE_ALL);
        if (level.getBlockEntity(p) instanceof MiniBlockEntity m && !grid.equals(m.grid())) m.setGrid(grid);
        if (noisy) {
            var sound = grid.pieces().getFirst().material().defaultBlockState().getSounds(level);
            sound.placeSound().ifPresent(x -> level.playSound(null, p, x, SoundSource.BLOCKS, 0.25f, 1.6f));
        }
        return true;
    }

    /** For pictures: a finished stretch heading south. */
    public static void sample(ServerLevel level, BlockPos from, int length, Faction folk, int tier) {
        List<BlockPos> way = new ArrayList<>();
        for (int i = 0; i < length; i++) way.add(from.south(i));
        Road r = new Road(from, way, tier);
        for (int i = 0; i < length * 8 && !r.finished(); i++) r.lay(level, folk, false);
    }

    /** Weeds win: nearly half the pieces go. */
    void crumble(ServerLevel level, RandomSource random) {
        for (Spot s : spots()) {
            if (!Ground.loaded(level, s.x, s.z)) continue;
            int y = Ground.way(level, s.x, s.z);
            BlockPos p = new BlockPos(s.x, y == Ground.NONE ? 0 : y, s.z);
            if (y == Ground.NONE || !is(level.getBlockState(p)) || !(level.getBlockEntity(p) instanceof MiniBlockEntity m)) continue;
            Piece[] left = new Piece[PieceGrid.CELLS];
            for (int i = 0; i < left.length; i++) left[i] = random.nextInt(100) < 45 ? null : m.grid().get(i % N, i / (N * N), i / N % N);
            m.setGrid(PieceGrid.of(left));
        }
    }

    // ---- Looks ----

    /** Stone beats gravel beats earth, and a step is never worn flat. */
    private static int rank(Piece p) {
        if (p == null) return -1;
        Block b = p.material();
        return (p.shape() == Shape.CUBE ? 4 : 0) + (b == Blocks.COARSE_DIRT || b == Blocks.DIRT ? 0 : b == Blocks.GRAVEL ? 1 : 2);
    }

    private Piece[] pieces(ServerLevel level, Faction folk, int tier, Spot s, int y) {
        Piece[] out = new Piece[PieceGrid.CELLS];
        boolean wet = !level.getFluidState(new BlockPos(s.x, y - 1, s.z)).isEmpty();
        double deck = wet ? DECK : CORE[tier];
        int[] up = null; // the side with ground one block higher, if the road goes there
        if (away(s.x + 0.5, s.z + 0.5, s.near) < 0.8) {
            for (int[] d : SIDES) {
                if (away(s.x + d[0] + 0.5, s.z + d[1] + 0.5, s.near) < 0.6 && Ground.top(level, s.x + d[0], s.z + d[1]) == y + 1) up = d;
            }
        }
        for (int z = 0; z < N; z++) {
            for (int x = 0; x < N; x++) {
                double far = away(s.x + (x + 0.5) / N, s.z + (z + 0.5) / N, s.near);
                if (far > (wet ? RAIL : EDGE[tier])) continue;
                double chance = noise(s.x * N + x, s.z * N + z, 1), kind = noise(s.x * N + x, s.z * N + z, 2);
                boolean core = far <= deck;
                if (core && up != null) {
                    int high = up[0] > 0 ? x + 1 : up[0] < 0 ? N - x : up[1] > 0 ? z + 1 : N - z;
                    for (int h = 0; h < high; h++) out[PieceGrid.index(x, h, z)] = new Piece(wet ? folk.material('f') : core(folk, tier, kind), Shape.CUBE);
                    continue;
                }
                if (wet) {
                    // Planks, with a log along each side once they can build in stone.
                    if (core) out[PieceGrid.index(x, 0, z)] = new Piece(folk.material('f'), Shape.SLAB);
                    else if (tier == STONE) out[PieceGrid.index(x, 0, z)] = new Piece(folk.material('l'), Shape.CUBE);
                    else if ((s.x * N + x + s.z * N + z & 3) == 0) out[PieceGrid.index(x, 0, z)] = new Piece(folk.material('p'), Shape.POST);
                    continue;
                }
                Block b;
                if (core) {
                    if (tier < STONE && chance > 0.94) continue;
                    b = core(folk, tier, kind);
                } else {
                    // Ragged edges, thinner further out. The bed of a walkway shows on both sides of it.
                    double out01 = (far - CORE[tier]) / (EDGE[tier] - CORE[tier]);
                    if (chance > (tier == STONE ? 1.3 : 0.8) - out01) continue;
                    b = tier == STONE && kind < 0.75 - out01 * 0.5 ? Blocks.GRAVEL : kind < 0.6 ? Blocks.COARSE_DIRT : Blocks.DIRT;
                }
                out[PieceGrid.index(x, 0, z)] = new Piece(b, core && tier == STONE ? Shape.CUBE : Shape.SLAB);
            }
        }
        return out;
    }

    private static Block core(Faction folk, int tier, double kind) {
        return switch (tier) {
            case TRAIL -> kind < 0.7 ? Blocks.COARSE_DIRT : Blocks.DIRT;
            case GRAVEL -> kind < 0.8 ? Blocks.GRAVEL : Blocks.COARSE_DIRT;
            default -> folk.material(kind < 0.8 ? 'b' : 'w');
        };
    }

    /** Always the same for the same spot, from 0 to 1. */
    private static double noise(int x, int z, int salt) {
        long h = x * 0x9E3779B97F4A7C15L ^ z * 0xC2B2AE3D27D4EB4FL ^ salt * 0x165667B19E3779F9L;
        h = (h ^ h >>> 32) * 0xD6E8FEB86659FD93L;
        return ((h ^ h >>> 32) & 0xFFFFFF) / (double) 0x1000000;
    }

    // ---- Where it goes ----

    /** The middle, with the corners taken off. */
    private double[][] line() {
        if (line != null) return line;
        int n = way.size();
        boolean round = n > 3 && way.getFirst().equals(way.getLast());
        double[][] out = new double[n][];
        for (int i = 0; i < n; i++) {
            int reach = round ? 1 : Math.min(3, Math.min(i, n - 1 - i));
            double x = 0, z = 0;
            for (int j = i - reach; j <= i + reach; j++) {
                BlockPos p = way.get(round ? Math.floorMod(j, n - 1) : j);
                x += p.getX() + 0.5;
                z += p.getZ() + 0.5;
            }
            out[i] = new double[] {x / (reach * 2 + 1), z / (reach * 2 + 1)};
        }
        return line = out;
    }

    /** How far a point is from the middle line, looking only around point {@code near} of it. */
    private double away(double x, double z, int near) {
        double[][] l = line();
        double best = Math.hypot(l[near][0] - x, l[near][1] - z);
        for (int i = Math.max(1, near - 4); i <= Math.min(l.length - 1, near + 5); i++) {
            double ax = l[i - 1][0], az = l[i - 1][1], dx = l[i][0] - ax, dz = l[i][1] - az, len = dx * dx + dz * dz;
            double t = len == 0 ? 0 : Math.clamp(((x - ax) * dx + (z - az) * dz) / len, 0, 1);
            best = Math.min(best, Math.hypot(ax + dx * t - x, az + dz * t - z));
        }
        return best;
    }

    /** Every block it touches, in order from one end to the other. */
    private List<Spot> spots() {
        if (spots != null) return spots;
        double[][] l = line();
        Map<Long, Integer> near = new LinkedHashMap<>();
        Map<Long, Double> least = new HashMap<>();
        double wide = EDGE[tier];
        for (int i = 0; i < l.length; i++) {
            int steps = i + 1 < l.length ? Math.max(1, (int) Math.ceil(Math.hypot(l[i + 1][0] - l[i][0], l[i + 1][1] - l[i][1]))) : 1;
            for (int k = 0; k < steps; k++) {
                double f = (double) k / steps;
                double px = i + 1 < l.length ? l[i][0] + (l[i + 1][0] - l[i][0]) * f : l[i][0], pz = i + 1 < l.length ? l[i][1] + (l[i + 1][1] - l[i][1]) * f : l[i][1];
                for (int x = (int) Math.floor(px - wide); x <= Math.floor(px + wide); x++) {
                    for (int z = (int) Math.floor(pz - wide); z <= Math.floor(pz + wide); z++) {
                        long key = Wall.key(x, z);
                        double d = Math.hypot(x + 0.5 - px, z + 0.5 - pz);
                        if (d >= least.getOrDefault(key, Double.MAX_VALUE)) continue;
                        least.put(key, d);
                        near.put(key, i);
                    }
                }
            }
        }
        List<Spot> out = new ArrayList<>();
        near.forEach((k, i) -> out.add(new Spot((int) (k >> 32), (int) (long) k, i)));
        return spots = out;
    }
}

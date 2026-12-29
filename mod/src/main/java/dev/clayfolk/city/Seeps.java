package dev.clayfolk.city;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.clayfolk.under.UnderContent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Where clay people come up. The core says where a seep is. Here it is put in the ground when a player comes near:
 * a wet patch of clay, under it a vein that winds down through the stone, and at the vein's end a well with a
 * crack in its wall. A city whose mine broke through has a crack of its own by the mouth of the mine.
 */
final class Seeps {
    /** One that is in the ground. {@code id} is the core's number for it, or for a city's breach -1 less the city's. */
    record Laid(int id, BlockPos top, BlockPos crack, Direction facing) {
        static final Codec<Laid> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.fieldOf("id").forGetter(Laid::id), BlockPos.CODEC.fieldOf("top").forGetter(Laid::top),
                BlockPos.CODEC.fieldOf("crack").forGetter(Laid::crack), Direction.CODEC.fieldOf("facing").forGetter(Laid::facing)).apply(i, Laid::new));

        boolean breach() {
            return id < 0;
        }
    }

    /** Never this near to anything somebody built. */
    static final int APART = 32;
    /** A player this near has it laid, and this much land around it has to be there. */
    static final int NEAR = 96, REACH = 48;
    /** How deep the well lies under the seep, at least, and how much more it may be. */
    static final int DEEP = 40, DEEPER = 40;
    /** How far to the side a vein may wander, and where around the core's spot the seep may come up. */
    private static final int ASTRAY = 14, SPOTS = 40;
    /** The well: how wide it is at each height above its floor. */
    private static final double[] WIDE = {3.3, 3.3, 3.3, 2.4};
    private static final int WALL = 4;
    /**
     * With the King below broken, soft clay grows back down there and more of it leaks up: ticks from one block of
     * clay that wells up by a seep to the next, while a player is near it, and how far from the seep it may come up.
     */
    static final int WELLS_UP = 1200, WELLS = 3;
    /** Ticks until one that found no room is tried again. */
    private static final int AGAIN = 2400;

    private final Cities cities;
    private Laying laying;
    private final Map<Integer, Long> failed = new HashMap<>();

    Seeps(Cities cities) {
        this.cities = cities;
    }

    void clear() {
        laying = null;
        failed.clear();
    }

    /** For when one does not turn up: what is being laid and what found no room. */
    String state() {
        return (laying == null ? "none being laid" : "laying " + laying.id + " at " + laying.near) + ", no room for " + failed.keySet();
    }

    boolean busy() {
        return laying != null;
    }

    /** Begins on a seep that a player has come near, if none is being laid. */
    void think(ServerLevel level, List<Laid> laid, List<CoreView.Seep> open) {
        if (laying != null || open.isEmpty()) return;
        long now = level.getGameTime();
        for (CoreView.Seep s : open) {
            if (failed.getOrDefault(s.id(), Long.MIN_VALUE) > now - AGAIN || laid.stream().anyMatch(l -> l.id == s.id())) continue;
            BlockPos at = cities.seepAt(s);
            boolean near = false;
            for (ServerPlayer p : level.players()) near |= !p.isSpectator() && Math.hypot(p.getX() - at.getX(), p.getZ() - at.getZ()) < NEAR;
            if (!near || !cities.loaded(at, REACH)) continue;
            laying = new Laying(level, s.id(), at, cities.sites().stream().map(site -> site.center).toList());
            return;
        }
    }

    /**
     * Clay wells up by every seep that a player is near: one block each, where somebody dug a hollow or where the
     * ground is earth, sand or gravel. So what is dug away by a seep comes again, slowly.
     */
    void wellUp(ServerLevel level, List<Laid> laid) {
        for (Laid l : laid) {
            if (l.breach()) continue;
            boolean near = false;
            for (ServerPlayer p : level.players()) near |= !p.isSpectator() && Math.hypot(p.getX() - l.top.getX(), p.getZ() - l.top.getZ()) < NEAR;
            if (near && cities.loaded(l.top, WELLS + 1)) wellUp(level, l.top, level.getRandom());
        }
    }

    /** One block of clay by this seep, if there is a place for it among a few that are tried. The place, or null. */
    static BlockPos wellUp(ServerLevel level, BlockPos seep, RandomSource random) {
        for (int tries = 0; tries < 8; tries++) {
            int dx = random.nextInt(WELLS * 2 + 1) - WELLS, dz = random.nextInt(WELLS * 2 + 1) - WELLS;
            if (dx == 0 && dz == 0 || dx * dx + dz * dz > WELLS * WELLS + 1) continue;
            int y = Ground.top(level, seep.getX() + dx, seep.getZ() + dz);
            if (y == Ground.NONE) continue;
            // The top of the ground there: in a hollow below the seep clay fills it up, and level with it earth turns to clay.
            BlockPos ground = new BlockPos(seep.getX() + dx, y - 1, seep.getZ() + dz), at = y - 1 < seep.getY() ? ground.above() : ground;
            if (y - 1 > seep.getY() + 1 || y - 1 < seep.getY() - 6 || Placed.is(level, at)) continue;
            BlockState is = level.getBlockState(at);
            boolean room = at == ground ? is.is(net.minecraft.tags.BlockTags.DIRT) || is.is(net.minecraft.tags.BlockTags.SAND) || is.is(Blocks.GRAVEL) || is.is(Blocks.MUD)
                    : (is.isAir() || is.canBeReplaced()) && !level.getBlockState(ground).is(UnderContent.SEEP);
            if (!room) continue;
            level.setBlock(at, Blocks.CLAY.defaultBlockState(), Block.UPDATE_ALL);
            level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(net.minecraft.core.particles.ParticleTypes.BLOCK, Blocks.CLAY.defaultBlockState()), at.getX() + 0.5, at.getY() + 1.05, at.getZ() + 0.5, 8, 0.25, 0.05, 0.25, 0.02);
            level.playSound(null, at, net.minecraft.sounds.SoundEvents.SLIME_SQUISH_SMALL, net.minecraft.sounds.SoundSource.BLOCKS, 0.6f, 0.8f);
            return at;
        }
        return null;
    }

    /** A little more of the one being laid. When it is done it is added to {@code laid} and true is returned. */
    boolean step(ServerLevel level, List<Laid> laid, long nanos) {
        if (laying == null) return false;
        if (!cities.loaded(laying.near, REACH)) {
            // What is half laid is laid again from the start, the same way.
            laying = null;
            return false;
        }
        Laid done = laying.look(nanos);
        if (laying.failed) {
            failed.put(laying.id, level.getGameTime());
            laying = null;
        }
        if (done == null) return false;
        laid.add(done);
        laying = null;
        return true;
    }

    /**
     * A city's mine has broken through: beside its mouth is a pit one block deep, with a crack in its far side. True if it
     * was dug now. It is small, as everything of theirs is, and nothing that somebody laid is touched.
     */
    static boolean breach(ServerLevel level, int city, Vec3 mouth, List<Laid> laid) {
        int id = -1 - city;
        if (mouth == null || laid.stream().anyMatch(l -> l.id == id)) return false;
        BlockPos at = BlockPos.containing(mouth);
        // Not where the anvil or the heap of ore is.
        for (Direction side : new Direction[] {Direction.SOUTH, Direction.NORTH}) {
            BlockPos top = at.relative(side), pit = top.below(), crack = pit.relative(side);
            // Grass may stand there, and nothing else.
            if (!clear(level, top) || !clear(level, crack.above())) continue;
            if (!open(level, pit) || !open(level, crack) || !level.getBlockState(pit.below()).isSolidRender() || Placed.is(level, pit.below())) continue;
            Direction facing = side.getOpposite();
            for (BlockPos p : new BlockPos[] {top, crack.above(), pit}) if (!level.getBlockState(p).isAir()) level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            if (Pit.natural(level.getBlockState(pit.below()))) level.setBlock(pit.below(), UnderContent.UMBER.defaultBlockState(), Block.UPDATE_CLIENTS);
            level.setBlock(crack, UnderContent.CRACK.defaultBlockState().setValue(dev.clayfolk.under.CrackBlock.FACING, facing), Block.UPDATE_CLIENTS);
            laid.add(new Laid(id, top, crack, facing));
            return true;
        }
        return false;
    }

    private static boolean clear(ServerLevel level, BlockPos p) {
        BlockState is = level.getBlockState(p);
        return is.isAir() || is.canBeReplaced() && is.getFluidState().isEmpty();
    }

    /** Ground that grew there and that nobody put there. */
    private static boolean open(ServerLevel level, BlockPos p) {
        return Pit.natural(level.getBlockState(p)) && !Placed.is(level, p);
    }

    /** One way to lay a seep, a little each tick. Everything is worked out first, and nothing is changed until it is known to fit. */
    static final class Laying {
        private record Edit(BlockPos at, BlockState to, boolean always) {}

        final int id;
        final BlockPos near;
        boolean failed;
        private final ServerLevel level;
        private final List<BlockPos> keepFrom;
        private final RandomSource random;
        private int tried, done;
        private BlockPos top, crack;
        private Direction facing;
        private List<Edit> edits;

        Laying(ServerLevel level, int id, BlockPos near, List<BlockPos> keepFrom) {
            this.level = level;
            this.id = id;
            this.near = near;
            this.keepFrom = keepFrom;
            // The same world lays the same vein.
            random = RandomSource.create(level.getSeed() ^ id * 0x9E3779B97F4A7C15L);
        }

        /** The finished seep, or null if there is more to do or it {@link #failed}. The land around must be loaded. */
        Laid look(long nanos) {
            long until = System.nanoTime() + nanos;
            while (top == null) {
                if (tried >= SPOTS) {
                    failed = true;
                    return null;
                }
                top = spot(tried++);
                if (System.nanoTime() - until > 0) return null;
            }
            if (edits == null) {
                edits = plan();
                if (edits == null) failed = true;
                return null;
            }
            for (; done < edits.size(); done++) {
                if (System.nanoTime() - until > 0) return null;
                Edit e = edits.get(done);
                // Someone may have dug or built here since it was looked at.
                if (!e.always && !soft(e.at)) continue;
                if (Placed.is(level, e.at)) continue;
                level.setBlock(e.at, e.to, Block.UPDATE_CLIENTS);
            }
            return new Laid(id, top, crack, facing);
        }

        /** Open, natural ground with nothing built anywhere near, or null. They wind outward from the core's spot. */
        private BlockPos spot(int n) {
            double a = n * 2.4, d = 2 * Math.sqrt(n);
            int x = near.getX() + (int) Math.round(Math.cos(a) * d), z = near.getZ() + (int) Math.round(Math.sin(a) * d);
            int y = Ground.top(level, x, z);
            if (y == Ground.NONE || y - DEEP - WALL < level.getMinY() + 8) return null;
            BlockPos at = new BlockPos(x, y, z);
            if (!soft(at.below()) || Pit.built(level, x, z)) return null;
            for (BlockPos c : keepFrom) if (Math.hypot(c.getX() - x, c.getZ() - z) < APART + 16) return null;
            return Placed.near(level, at, APART) ? null : at;
        }

        /** Ground that grew there and that nobody put there. */
        private boolean soft(BlockPos p) {
            return Pit.natural(level.getBlockState(p)) && !Placed.is(level, p);
        }

        /** Everything to change, from the top down, or null if the well would break into something that is somebody's. */
        private List<Edit> plan() {
            List<Edit> out = new ArrayList<>();
            BlockPos seep = top.below();
            int floor = Math.max(seep.getY() - DEEP - random.nextInt(DEEPER + 1), level.getMinY() + 8), roof = floor + WIDE.length;
            double x = seep.getX() + 0.5, z = seep.getZ() + 0.5, heading = random.nextDouble() * Math.PI * 2;
            BlockPos last = seep;
            for (int y = seep.getY() - 1; y >= roof; y--) {
                heading += (random.nextDouble() - 0.5) * 1.3;
                // Not off into land that may not be loaded.
                if (Math.hypot(x - seep.getX(), z - seep.getZ()) > ASTRAY) heading = Math.atan2(seep.getZ() + 0.5 - z, seep.getX() + 0.5 - x);
                double far = random.nextDouble() * 1.1;
                x += Math.cos(heading) * far;
                z += Math.sin(heading) * far;
                BlockPos here = new BlockPos((int) Math.floor(x), y, (int) Math.floor(z));
                BlockState of = vein((double) (seep.getY() - y) / Math.max(1, seep.getY() - roof));
                // Each block lies against the one before, so that it can be followed.
                if (here.getX() != last.getX() || here.getZ() != last.getZ()) out.add(new Edit(new BlockPos(last.getX(), y, last.getZ()), of, false));
                if (here.getX() != last.getX() && here.getZ() != last.getZ()) out.add(new Edit(new BlockPos(here.getX(), y, last.getZ()), of, false));
                out.add(new Edit(here, of, false));
                if (random.nextInt(3) == 0) out.add(new Edit(here.relative(Direction.from2DDataValue(random.nextInt(4))), of, false));
                last = here;
            }
            BlockPos middle = new BlockPos(last.getX(), floor, last.getZ());
            if (!well(out, middle)) return null;
            patch(out, seep);
            return out;
        }

        /** Clay at the top, redder further down, and umber at the bottom. */
        private BlockState vein(double down) {
            double d = down + (random.nextDouble() - 0.5) * 0.12;
            return (d < 0.33 ? Blocks.CLAY : d < 0.68 ? UnderContent.STREAKED_CLAY : UnderContent.UMBER).defaultBlockState();
        }

        /** A room at the foot of the vein that a player can stand up in, shut off from water and lava, with the crack in one wall. */
        private boolean well(List<Edit> out, BlockPos middle) {
            Set<BlockPos> room = new HashSet<>();
            for (int h = 0; h < WIDE.length; h++) {
                int r = (int) Math.ceil(WIDE[h]);
                for (int dx = -r; dx <= r; dx++) {
                    for (int dz = -r; dz <= r; dz++) if (dx * dx + dz * dz <= WIDE[h] * WIDE[h]) room.add(middle.offset(dx, h, dz));
                }
            }
            facing = Direction.from2DDataValue(random.nextInt(4));
            crack = middle.relative(facing.getOpposite(), WALL);
            Set<BlockPos> shell = new HashSet<>();
            for (BlockPos p : room) {
                if (taken(p)) return false;
                for (Direction d : Direction.values()) if (!room.contains(p.relative(d))) shell.add(p.relative(d));
            }
            shell.add(crack.relative(facing.getOpposite()));
            shell.add(crack.above());
            for (BlockPos p : shell) if (taken(p)) return false;
            BlockState air = Blocks.AIR.defaultBlockState(), umber = UnderContent.UMBER.defaultBlockState(), streaked = UnderContent.STREAKED_CLAY.defaultBlockState();
            for (BlockPos p : shell) {
                if (p.equals(crack)) continue;
                BlockState is = level.getBlockState(p);
                boolean holds = is.isSolidRender() && is.getFluidState().isEmpty() && !(is.getBlock() instanceof FallingBlock);
                boolean under = p.getY() < middle.getY();
                // Whatever would run or fall in is stopped up, and much of the rest is clay too.
                if (!holds || under || Pit.natural(is) && random.nextInt(5) < 2) out.add(new Edit(p, under && random.nextInt(4) > 0 || random.nextBoolean() ? umber : streaked, true));
            }
            for (BlockPos p : room) out.add(new Edit(p, air, true));
            out.add(new Edit(crack, UnderContent.CRACK.defaultBlockState().setValue(dev.clayfolk.under.CrackBlock.FACING, facing), true));
            return true;
        }

        /** Something that must stay as it is: what somebody put there, what holds things, and what cannot be broken. */
        private boolean taken(BlockPos p) {
            BlockState is = level.getBlockState(p);
            return Placed.is(level, p) || is.hasBlockEntity() || !is.isAir() && is.getFluidState().isEmpty() && is.getDestroySpeed(level, p) < 0;
        }

        /** The seep itself, and wet clay around it. */
        private void patch(List<Edit> out, BlockPos seep) {
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    if (dx == 0 && dz == 0 || dx * dx + dz * dz > 6) continue;
                    int y = Ground.top(level, seep.getX() + dx, seep.getZ() + dz);
                    if (y == Ground.NONE || Math.abs(y - 1 - seep.getY()) > 2 || Pit.built(level, seep.getX() + dx, seep.getZ() + dz)) continue;
                    int n = random.nextInt(10);
                    if (n < 7) out.add(new Edit(new BlockPos(seep.getX() + dx, y - 1, seep.getZ() + dz), (n < 5 ? Blocks.CLAY : UnderContent.STREAKED_CLAY).defaultBlockState(), false));
                }
            }
            BlockState over = level.getBlockState(seep.above());
            if (!over.isAir() && over.canBeReplaced() && over.getFluidState().isEmpty()) out.add(new Edit(seep.above(), Blocks.AIR.defaultBlockState(), true));
            out.add(new Edit(seep, UnderContent.SEEP.defaultBlockState(), false));
        }
    }
}

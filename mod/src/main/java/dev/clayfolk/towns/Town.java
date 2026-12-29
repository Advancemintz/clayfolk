package dev.clayfolk.towns;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.clayfolk.city.Ground;
import dev.clayfolk.city.Placed;
import dev.clayfolk.under.Lands;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * One town of the land below, as it stands in the world: where its fire is, and each building with how far along it
 * is. The simulation says how much there is to build, and this says where.
 */
public final class Town {
    /** What goes up, in order, after the shelters. The list repeats from {@link #REPEAT}. */
    private static final String[] ORDER = {"home", "home", "stall", "home", "urn", "home", "wheel", "home", "coil", "home", "teapot", "home", "home", "stall", "home",
            "urn", "home", "home", "coil", "home", "home", "wheel", "home", "home", "urn", "home"};
    private static final int REPEAT = 12, SHELTERS = 2;
    /** How far from the fire the first ring of buildings stands, how far apart rings are, and how much room one building gets along a ring. */
    static final int FIRST = 15, APART = 15, ROOM = 14, RINGS = 7;
    /** The square around the fire that is kept free and paved. */
    static final int SQUARE = 7;
    /** Ground under one building may differ by this much. */
    private static final int ROUGH = 4;

    public static final Codec<Town> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("city").forGetter(t -> t.city),
            BlockPos.CODEC.fieldOf("hearth").forGetter(t -> t.hearth),
            Codec.INT.fieldOf("style").forGetter(t -> t.style),
            Codec.INT.fieldOf("slot").forGetter(t -> t.slot),
            Codec.INT.optionalFieldOf("paved", 0).forGetter(t -> t.paved),
            Codec.BOOL.optionalFieldOf("ruin", false).forGetter(t -> t.ruin),
            Lot.CODEC.listOf().fieldOf("lots").forGetter(t -> t.lots)).apply(i, Town::new));

    /** One building. {@code corner} is where the plan's 0, 0, 0 is once turned, and {@code done} how many of its blocks have had their turn. */
    public static final class Lot {
        static final Codec<Lot> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("plan").forGetter(l -> l.plan),
                BlockPos.CODEC.fieldOf("corner").forGetter(l -> l.corner),
                Codec.INT.fieldOf("turns").forGetter(l -> l.turns),
                Codec.INT.fieldOf("done").forGetter(l -> l.done),
                Codec.INT.fieldOf("placed").forGetter(l -> l.placed),
                Codec.BOOL.optionalFieldOf("street", false).forGetter(l -> l.street)).apply(i, Lot::new));

        public final String plan;
        public final BlockPos corner;
        public final int turns;
        int done, placed;
        /** Whether the way from its door to the square is laid. */
        boolean street;

        Lot(String plan, BlockPos corner, int turns, int done, int placed, boolean street) {
            this.plan = plan;
            this.corner = corner;
            this.turns = turns;
            this.done = done;
            this.placed = placed;
            this.street = street;
        }

        public Plan plan() {
            return Jars.get(plan);
        }

        public boolean finished() {
            return done >= plan().cells().size();
        }

        /** Where a block of the plan is in the world. */
        public BlockPos at(Plan.Cell c) {
            Plan p = plan();
            Plan.Cell t = c.turned(turns, p.width(), p.depth());
            return corner.offset(t.x(), t.y(), t.z());
        }

        /** The block just outside the door, at the height of the floor inside. */
        public BlockPos doorstep() {
            Plan p = plan();
            Plan.Cell d = p.door() != null ? p.door() : new Plan.Cell(p.width() / 2, 1, p.depth() - 1, Plan.AIR, 0);
            return at(d).relative(Palette.WAYS[turns & 3]);
        }

        /** Where someone sleeps here, or null: beside the bed. */
        public BlockPos bedside() {
            Plan p = plan();
            return p.bed() == null ? null : at(p.bed()).relative(Palette.WAYS[turns & 3]);
        }

        /** Somewhere people live. The inn has beds too, but they are for whoever comes by. */
        public boolean home() {
            return plan().bed() != null && !plan.equals("teapot");
        }

        /** Where goods are laid out here, or null. */
        public BlockPos mat() {
            return plan().mat() == null ? null : at(plan().mat());
        }

        /** Where whoever keeps the place stands, or null. */
        public BlockPos post() {
            return plan().post() == null ? null : at(plan().post());
        }
    }

    /** Buildings stay this far from the foot of a door to the world above. */
    static final int OFF = 6;
    /** The feet of the doors near here. Not saved: the doors know where they are. */
    List<BlockPos> keepOff = List.of();

    public final int city;
    public final BlockPos hearth;
    final int style;
    /** The next place on the rings to try. */
    private int slot;
    /** How much of the square is laid. */
    private int paved;
    boolean ruin;
    public final List<Lot> lots;

    Town(int city, BlockPos hearth, int style, int slot, int paved, boolean ruin, List<Lot> lots) {
        this.city = city;
        this.hearth = hearth;
        this.style = style;
        this.slot = slot;
        this.paved = paved;
        this.ruin = ruin;
        this.lots = new ArrayList<>(lots);
    }

    /** A new town with a fire at {@code hearth}, which is the block the fire's bowl stands in. */
    static Town found(int city, BlockPos hearth) {
        Town t = new Town(city, hearth, Math.floorMod(city * 0x9E3779B9, 4), 0, 0, false, List.of());
        Plan fire = Jars.get("hearth");
        t.lots.add(new Lot("hearth", hearth.offset(-fire.width() / 2, 0, -fire.depth() / 2), 0, 0, 0, true));
        return t;
    }

    public Palette palette(int faction) {
        return Palette.of(faction, style);
    }

    /** Blocks that stand, not counting the fire and the shelters, which cost a town nothing. */
    public long built() {
        long n = 0;
        for (Lot l : lots) if (!l.plan.equals("hearth") && !l.plan.equals("shelter")) n += l.placed;
        return n;
    }

    public Lot unfinished() {
        for (Lot l : lots) if (!l.finished()) return l;
        return null;
    }

    public boolean around(double x, double z, double within) {
        return Math.hypot(hearth.getX() + 0.5 - x, hearth.getZ() + 0.5 - z) < within;
    }

    /** How far out the town reaches by now. */
    public int reach() {
        int far = FIRST;
        for (Lot l : lots) far = Math.max(far, (int) Math.sqrt(l.corner.distSqr(hearth)) + ROOM);
        return far;
    }

    /**
     * Puts up to {@code most} blocks, of whatever is not finished, as long as the town is owed more than stands: {@code owed}
     * is what the simulation says it has built. True if anything changed.
     */
    boolean work(ServerLevel level, int faction, long owed, int most) {
        if (ruin) return false;
        Palette palette = palette(faction);
        boolean changed = false;
        if (paved < (2 * SQUARE + 1) * (2 * SQUARE + 1)) {
            square(level, palette, most);
            changed = true;
        }
        for (int n = 0; n < most; ) {
            Lot l = unfinished();
            if (l == null) {
                for (Lot done : lots) {
                    if (!done.street) {
                        street(level, done, palette);
                        done.street = changed = true;
                    }
                }
                int shelters = (int) lots.stream().filter(x -> x.plan.equals("shelter")).count();
                if (shelters >= SHELTERS && built() >= owed) break;
                l = plan(level, shelters < SHELTERS ? "shelter" : next());
                if (l == null) break;
                lots.add(l);
                changed = true;
            }
            boolean free = l.plan.equals("hearth") || l.plan.equals("shelter");
            if (!free && built() >= owed && l.done > 0) break;
            if (!Ground.loaded(level, l.corner.getX(), l.corner.getZ()) || !Ground.loaded(level, l.corner.getX() + l.plan().across(l.turns), l.corner.getZ() + l.plan().along(l.turns))) break;
            List<Plan.Cell> cells = l.plan().cells();
            for (; n < most && l.done < cells.size(); l.done++) {
                Plan.Cell c = cells.get(l.done);
                if (Raise.put(level, l.at(c), c.turned(l.turns, l.plan().width(), l.plan().depth()), palette) && c.kind() != Plan.AIR && c.kind() != Plan.KEEP) {
                    l.placed++;
                    n++;
                }
            }
            changed = true;
        }
        return changed;
    }

    /** The kind of building that comes next. Homes take turns at their shapes. */
    private String next() {
        int built = (int) lots.stream().filter(l -> !l.plan.equals("hearth") && !l.plan.equals("shelter")).count();
        String kind = ORDER[built < ORDER.length ? built : REPEAT + (built - REPEAT) % (ORDER.length - REPEAT)];
        if (!kind.equals("home")) return kind;
        int homes = (int) lots.stream().filter(Lot::home).count();
        return Jars.HOMES[Math.floorMod(homes * 7 + city, Jars.HOMES.length)];
    }

    /** Finds the next place on the rings where this fits, with its door to the fire, or null if the land around is not loaded or all taken. */
    private Lot plan(ServerLevel level, String name) {
        Plan p = Jars.get(name);
        for (int tries = 0; tries < 40; tries++) {
            BlockPos middle = spot(slot++);
            if (middle == null) {
                slot--;
                return null;
            }
            int cx = middle.getX(), cz = middle.getZ();
            // The door looks at the fire: 0 is a door to +z, 1 to -x, 2 to -z and 3 to +x.
            double dx = hearth.getX() - cx, dz = hearth.getZ() - cz;
            int turns = Math.abs(dx) > Math.abs(dz) ? dx < 0 ? 1 : 3 : dz < 0 ? 2 : 0;
            int w = p.across(turns), d = p.along(turns);
            BlockPos corner = new BlockPos(cx - w / 2, 0, cz - d / 2);
            if (!Ground.loaded(level, corner.getX(), corner.getZ()) || !Ground.loaded(level, corner.getX() + w, corner.getZ() + d)) {
                slot--;
                return null;
            }
            int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE, sum = 0;
            int[][] spots = {{w / 2, d / 2}, {0, 0}, {w - 1, 0}, {0, d - 1}, {w - 1, d - 1}};
            for (int[] at : spots) {
                int y = stand(level, corner.getX() + at[0], corner.getZ() + at[1]);
                low = Math.min(low, y);
                high = Math.max(high, y);
                sum += y;
            }
            if (high - low > ROUGH) continue;
            int floor = Math.round(sum / (float) spots.length) - 1;
            // Never where somebody has built, or right against it.
            if (Placed.near(level, new BlockPos(cx, floor + 2, cz), Math.max(w, d) / 2 + 2)) continue;
            // Nor over the way up to the world above.
            int clear = Math.max(w, d) / 2 + OFF;
            if (keepOff.stream().anyMatch(k -> Math.abs(k.getX() - cx) <= clear && Math.abs(k.getZ() - cz) <= clear)) continue;
            return new Lot(name, corner.atY(floor), turns, 0, 0, false);
        }
        return null;
    }

    /** The middle of the place on the rings with this number, at the height of the fire, or null beyond the last ring. */
    BlockPos spot(int s) {
        int ring = 0, first = 0;
        for (; ring < RINGS; ring++) {
            int here = slots(ring);
            if (s < first + here) break;
            first += here;
        }
        if (ring == RINGS) return null;
        // Each town starts its rings at a different point of the compass.
        double r = FIRST + ring * APART, a = 2 * Math.PI * (s - first + (ring & 1) * 0.5) / slots(ring) + city;
        return new BlockPos(hearth.getX() + (int) Math.round(Math.cos(a) * r), hearth.getY(), hearth.getZ() + (int) Math.round(Math.sin(a) * r));
    }

    private static int slots(int ring) {
        return Math.max(4, (int) (2 * Math.PI * (FIRST + ring * APART) / ROOM));
    }

    /** The height someone stands at here: on the ground, or on the slip, which towns build over. */
    static int stand(ServerLevel level, int x, int z) {
        int y = Ground.top(level, x, z);
        return y == Ground.NONE ? Lands.SLIP : y;
    }

    /** Paves the square around the fire, a little at a time. */
    private void square(ServerLevel level, Palette palette, int most) {
        int side = 2 * SQUARE + 1;
        for (int n = 0; n < most * 4 && paved < side * side; paved++) {
            int dx = paved % side - SQUARE, dz = paved / side - SQUARE;
            if (Math.hypot(dx, dz) > SQUARE + 0.5) continue;
            if (pave(level, hearth.getX() + dx, hearth.getZ() + dz, palette)) n++;
        }
    }

    /** A way two wide from a door towards the fire, as far as the square. */
    private void street(ServerLevel level, Lot l, Palette palette) {
        if (l.plan.equals("hearth")) return;
        BlockPos from = l.doorstep();
        double dx = hearth.getX() - from.getX(), dz = hearth.getZ() - from.getZ(), far = Math.hypot(dx, dz);
        boolean wide = Math.abs(dx) > Math.abs(dz);
        for (double t = 0; t < far - SQUARE; t += 0.5) {
            int x = from.getX() + (int) Math.round(dx / far * t), z = from.getZ() + (int) Math.round(dz / far * t);
            if (!Ground.loaded(level, x, z)) return;
            pave(level, x, z, palette);
            pave(level, wide ? x : x + 1, wide ? z + 1 : z, palette);
        }
    }

    /** Lays one block of street in the top of the ground, or on the slip. Not under a building, and not in place of anything of somebody's. */
    private boolean pave(ServerLevel level, int x, int z, Palette palette) {
        if (keepOff.stream().anyMatch(k -> Math.abs(k.getX() - x) <= 3 && Math.abs(k.getZ() - z) <= 3)) return false;
        BlockPos top = new BlockPos(x, stand(level, x, z) - 1, z);
        BlockState now = level.getBlockState(top), street = palette.street();
        if (now == street || !now.getFluidState().isEmpty() && Placed.is(level, top)) return false;
        if (now.getFluidState().isEmpty() && !Raise.natural(level, top)) return false;
        for (int up = 1; up <= 3; up++) if (!level.getBlockState(top.above(up)).isAir() && !level.getBlockState(top.above(up)).canBeReplaced()) return false;
        // Reeds do not grow through a street.
        for (int up = 1; up <= 2; up++) {
            BlockState over = level.getBlockState(top.above(up));
            if (!over.isAir() && over.getFluidState().isEmpty() && !Placed.is(level, top.above(up))) level.setBlock(top.above(up), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
        return level.setBlock(top, street, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }
}

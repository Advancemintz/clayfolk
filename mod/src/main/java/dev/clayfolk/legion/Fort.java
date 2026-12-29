package dev.clayfolk.legion;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.clayfolk.under.Clays;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A fort of the Legion in the Kilnlands: a square of baked brick with a tower at each corner, a bottle kiln in the
 * middle, a pen for those who are to be baked, and a square where the standing ranks wait. Every one is the same.
 *
 * <p>The plan is worked out here, block by block, from where the fort stands and which way its gate looks. Nothing
 * of it is kept but how far the building has got.
 */
public final class Fort {
    static final Codec<Fort> CODEC = RecordCodecBuilder.create(i -> i.group(
            BlockPos.CODEC.fieldOf("at").forGetter(f -> f.at), Codec.INT.fieldOf("turns").forGetter(f -> f.turns),
            Codec.INT.optionalFieldOf("columns", 0).forGetter(f -> f.columns), Codec.BOOL.optionalFieldOf("garrisoned", false).forGetter(f -> f.garrisoned),
            Codec.LONG.optionalFieldOf("broken", -1L).forGetter(f -> f.broken), Codec.INT.optionalFieldOf("freed", 0).forGetter(f -> f.freed),
            Codec.INT.optionalFieldOf("held", 0).forGetter(f -> f.held)).apply(i, Fort::new));

    /** From the middle to the outside of the wall. */
    public static final int REACH = 15;
    /** How deep the ground under it is made good, and how high above the yard the land is cut away. */
    static final int DOWN = 12, UP = 17;
    static final int WALL = 6, TOWER = 9, KILN = 15;
    /** The pen, in the fort's own measure: from x to x and from z to z, and where its gate is. */
    static final int PEN_X0 = 6, PEN_X1 = 12, PEN_Z0 = -4, PEN_Z1 = 2, PEN_GATE_Z = -1;
    /** The square where the ranks stand. */
    static final int RANKS_X0 = -12, RANKS_X1 = -6, RANKS_Z0 = -5, RANKS_Z1 = 5;
    /** A level way before the gate, cut into the land or built out over it: this wide to each side, and this long. */
    static final int WAY_HALF = 2, WAY = 8, WAY_HIGH = 5;
    /** Columns in all: the square, and the way before the gate. */
    static final int SQUARE = (2 * REACH + 1) * (2 * REACH + 1), COLUMNS = SQUARE + (2 * WAY_HALF + 1) * WAY;
    /** What the plan says where the land is to be left as it is. */
    static final BlockState KEEP = Blocks.STRUCTURE_VOID.defaultBlockState();

    private static final BlockState AIR = Blocks.AIR.defaultBlockState(), BRICKS = Clays.UMBER.bricks.defaultBlockState(), TILES = Clays.UMBER.tiles.defaultBlockState(),
            BAKED = Clays.UMBER.baked.defaultBlockState(), RED = Blocks.DYED_TERRACOTTA.red().defaultBlockState(), UNDER = Blocks.TERRACOTTA.defaultBlockState(),
            MAGMA = Blocks.MAGMA_BLOCK.defaultBlockState(), BARS = Blocks.IRON_BARS.defaultBlockState(), POST = Clays.UMBER.brickWall.defaultBlockState(),
            LANTERN = Blocks.LANTERN.defaultBlockState(), HAY = Blocks.HAY_BLOCK.defaultBlockState(), FIRE = Blocks.CAMPFIRE.defaultBlockState(),
            GATE = Blocks.MANGROVE_FENCE_GATE.defaultBlockState().setValue(FenceGateBlock.FACING, Direction.EAST);

    /** The middle of the yard: the block of its floor. */
    public final BlockPos at;
    /** Quarter turns. With none the gate looks south. */
    public final int turns;
    /** How many columns stand. */
    int columns;
    boolean garrisoned;
    /** The game time at which its captain fell, or -1. */
    long broken;
    /** How many were let out of its pen, and how many it holds. */
    int freed, held;

    Fort(BlockPos at, int turns) {
        this(at, turns, 0, false, -1, 0, 0);
    }

    private Fort(BlockPos at, int turns, int columns, boolean garrisoned, long broken, int freed, int held) {
        this.at = at;
        this.turns = turns & 3;
        this.columns = columns;
        this.garrisoned = garrisoned;
        this.broken = broken;
        this.freed = freed;
        this.held = held;
    }

    /** What tells one fort from another, and its people from another's. Never 0. */
    public long key() {
        long k = at.asLong();
        return k == 0 ? 1 : k;
    }

    public boolean built() {
        return columns >= COLUMNS;
    }

    public boolean broken() {
        return broken >= 0;
    }

    public int freed() {
        return freed;
    }

    private Rotation rotation() {
        return Rotation.values()[turns];
    }

    /** A place in the fort's own measure, where the gate is at +z, as a place in the world. {@code dy} counts from the floor of the yard. */
    public BlockPos world(int lx, int dy, int lz) {
        return switch (turns) {
            case 1 -> at.offset(-lz, dy, lx);
            case 2 -> at.offset(-lx, dy, -lz);
            case 3 -> at.offset(lz, dy, -lx);
            default -> at.offset(lx, dy, lz);
        };
    }

    /** The place of the gate of the pen: its lower half. */
    public BlockPos penGate() {
        return world(PEN_X0, 1, PEN_GATE_Z);
    }

    /** Just outside the gate of the fort. */
    public BlockPos outside() {
        return world(0, 1, REACH + 6);
    }

    /** The n-th column, counted row by row, in the fort's own measure. */
    static int[] column(int n) {
        int side = 2 * REACH + 1;
        if (n >= SQUARE) return new int[] {(n - SQUARE) % (2 * WAY_HALF + 1) - WAY_HALF, REACH + 1 + (n - SQUARE) / (2 * WAY_HALF + 1)};
        return new int[] {n % side - REACH, n / side - REACH};
    }

    private static double kilnRadius(int dy) {
        return dy <= 5 ? 4.5 : dy <= 11 ? 4.5 - (dy - 5) * 0.33 : 2.5;
    }

    /**
     * What stands at a place of the fort, turned as the fort is. Null for the ground under it, which is only made good
     * where it is missing.
     */
    BlockState block(int lx, int dy, int lz) {
        BlockState s = plan(lx, dy, lz);
        return s == null || s == KEEP ? s : s.rotate(rotation());
    }

    private static BlockState plan(int lx, int dy, int lz) {
        if (dy < 0) return null;
        if (lz > REACH) return dy == 0 ? TILES : dy <= WAY_HIGH ? AIR : KEEP;
        int ax = Math.abs(lx), az = Math.abs(lz);
        double r = Math.hypot(lx, lz);
        boolean edge = ax == REACH || az == REACH;
        boolean ranks = lx >= RANKS_X0 && lx <= RANKS_X1 && lz >= RANKS_Z0 && lz <= RANKS_Z1;
        if (dy == 0) {
            if (r <= 3.2) return MAGMA;
            if (edge) return BRICKS;
            // A red line round the square where the ranks stand.
            if (ranks && (lx == RANKS_X0 || lx == RANKS_X1 || lz == RANKS_Z0 || lz == RANKS_Z1)) return RED;
            return TILES;
        }
        // The towers: five by five at each corner, hollow, with a floor to stand on.
        if (ax >= REACH - 4 && az >= REACH - 4) {
            boolean shell = ax == REACH || az == REACH || ax == REACH - 4 || az == REACH - 4;
            // A way in from the yard.
            boolean door = dy <= 2 && (ax == REACH - 4 && az == REACH - 2 || az == REACH - 4 && ax == REACH - 2);
            if (dy <= TOWER) return shell && !door ? BRICKS : dy == TOWER - 2 ? TILES : AIR;
            if (dy == TOWER + 1) return shell && (ax == REACH || az == REACH) && (lx + lz & 1) == 0 ? BRICKS : AIR;
            return AIR;
        }
        if (edge) {
            // The gate, three wide and four high.
            if (lz == REACH && ax <= 1 && dy <= 4) return AIR;
            if (dy <= WALL) return BRICKS;
            if (dy == WALL + 1) return (lx + lz & 1) == 0 ? BRICKS : AIR;
            return AIR;
        }
        // The bottle kiln: round, drawn in above the fire, with a mouth towards the gate.
        if (dy <= KILN && r <= kilnRadius(dy) + 0.001) {
            double rad = kilnRadius(dy);
            boolean shell = r > rad - 1.05;
            if (shell) {
                if (lx == 0 && lz > 0 && dy <= 2) return AIR;
                return dy % 4 == 2 ? RED : BAKED;
            }
            // A grate over the fire, and what smokes on it.
            if (dy == 9) return BARS;
            if (dy == 10 && lx == 0 && lz == 0) return HAY;
            if (dy == 11 && lx == 0 && lz == 0) return FIRE;
            return AIR;
        }
        // The pen: bars all round and over the top, and a gate towards the yard.
        if (lx >= PEN_X0 && lx <= PEN_X1 && lz >= PEN_Z0 && lz <= PEN_Z1) {
            boolean side = lx == PEN_X0 || lx == PEN_X1 || lz == PEN_Z0 || lz == PEN_Z1;
            if (dy == 4) return BARS;
            if (dy > 4) return AIR;
            if (lx == PEN_X0 && lz == PEN_GATE_Z) return dy == 1 ? GATE : dy == 2 ? AIR : BARS;
            return side ? BARS : AIR;
        }
        // Four lamps in the yard.
        if (ax == 8 && az == 8 && !(lx > 0 && lz < 0)) return dy <= 2 ? POST : dy == 3 ? LANTERN : AIR;
        return AIR;
    }

    /** The rest of what the ground under a fort is filled up with. */
    static BlockState under() {
        return UNDER;
    }
}

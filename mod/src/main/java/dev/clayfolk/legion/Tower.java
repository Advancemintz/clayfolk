package dev.clayfolk.legion;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.clayfolk.under.Clays;
import dev.clayfolk.under.Heat;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A drying tower of the Legion in the Slipmarsh: a chimney of baked brick with a fire at its foot that never goes
 * out by itself. Round it the slip is dried to dust, so that nobody new can rise there. The towns nearby are
 * marched on from it, until somebody puts the fire out.
 */
public final class Tower {
    static final Codec<Tower> CODEC = RecordCodecBuilder.create(i -> i.group(
            BlockPos.CODEC.fieldOf("at").forGetter(t -> t.at), Codec.INT.optionalFieldOf("columns", 0).forGetter(t -> t.columns),
            Codec.LONG.optionalFieldOf("found", 0L).forGetter(t -> t.found), Codec.LONG.optionalFieldOf("manned", -1L).forGetter(t -> t.manned),
            Codec.LONG.optionalFieldOf("out", -1L).forGetter(t -> t.out), Codec.LONG.optionalFieldOf("marched", -1L).forGetter(t -> t.marched)).apply(i, Tower::new));

    /** How far from the middle the ground is dried, how far the tower's wall is, and how high it stands. */
    public static final int DRY = 9, WALL = 2, HIGH = 13;
    /** How deep the slip is filled in. */
    static final int DOWN = 8, UP = HIGH + 1;
    static final int SIDE = 2 * DRY + 1, COLUMNS = SIDE * SIDE;

    private static final BlockState AIR = Blocks.AIR.defaultBlockState(), BRICKS = Clays.UMBER.bricks.defaultBlockState(), RED = Blocks.DYED_TERRACOTTA.red().defaultBlockState(),
            HAY = Blocks.HAY_BLOCK.defaultBlockState(), FIRE = Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.SIGNAL_FIRE, true);

    /** The block of the floor under the fire. */
    public final BlockPos at;
    int columns;
    /** The game times at which a player first came near, it last got its guards, its fire was put out, and it last sent a march. -1 for never. */
    long found, manned, out, marched;

    Tower(BlockPos at, long found) {
        this(at, 0, found, -1, -1, -1);
    }

    private Tower(BlockPos at, int columns, long found, long manned, long out, long marched) {
        this.at = at;
        this.columns = columns;
        this.found = found;
        this.manned = manned;
        this.out = out;
        this.marched = marched;
    }

    public long key() {
        long k = at.asLong();
        return k == 0 ? 1 : k;
    }

    public boolean built() {
        return columns >= COLUMNS;
    }

    /** Whether its fire was put out. A tower that is out is out for good. */
    public boolean out() {
        return out >= 0;
    }

    /** Where the fire burns. */
    public BlockPos fire() {
        return at.above();
    }

    /** Whether the fire burns as it was lit. Only asked of a tower that stands in loaded land. */
    public boolean burns(BlockGetter level) {
        return Heat.is(level.getBlockState(fire()));
    }

    static int[] column(int n) {
        return new int[] {n % SIDE - DRY, n / SIDE - DRY};
    }

    /** Whether a column is part of the tower itself and not of the ground round it. */
    static boolean tower(int lx, int lz) {
        return Math.abs(lx) <= WALL + 1 && Math.abs(lz) <= WALL + 1;
    }

    /**
     * What the tower has at a place counted from the block under its fire, or null where the ground is left to the
     * drying. Only asked for columns of the tower itself.
     */
    static BlockState block(int lx, int dy, int lz) {
        int ax = Math.abs(lx), az = Math.abs(lz), ring = Math.max(ax, az);
        if (dy < 0) return ring <= WALL ? BRICKS : null;
        if (dy == 0) return ring == 0 ? HAY : ring <= WALL ? BRICKS : null;
        if (ring == 0 && dy == 1) return FIRE;
        // The crown: one ring wider for two rows, the upper one with gaps.
        if (ring == WALL + 1) {
            if (ax == az) return AIR;
            if (dy == HIGH - 1) return BRICKS;
            if (dy == HIGH) return (ax + az) % 2 == 0 ? BRICKS : AIR;
            return dy > HIGH ? AIR : null;
        }
        if (dy > HIGH) return AIR;
        if (ring < WALL) return AIR;
        // The wall, with its corners cut, an arch in the middle of each side, and two red bands.
        if (ax == az) return dy <= 1 ? BRICKS : AIR;
        if ((ax == 0 || az == 0) && dy <= 2) return AIR;
        return dy == 5 || dy == 10 ? RED : BRICKS;
    }
}

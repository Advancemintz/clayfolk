package dev.clayfolk.under;

import dev.clayfolk.under.Lands.Land;
import dev.clayfolk.under.RawGlazeBlock.Colour;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.jspecify.annotations.Nullable;

/**
 * The pools of raw glaze in the halls of the caves. The land is cut into squares of {@link #SQUARE} blocks. In each, the
 * seed picks one spot, and {@link #TRIED} of every hundred squares are tried: if a hall lies under the spot, high enough
 * to stand in and with a roof of its own, a pool is set into its floor. A pool is a bowl of calcite, three to five
 * blocks from the middle to the rim, with raw glaze of one colour in it, two blocks deep in the middle.
 *
 * <p>About one spot in thirteen has such a hall under it, so about one square in eighteen has a pool: one to a stretch of land
 * some 400 blocks each way. The generator lays a pool with the land, so it is never laid over anything: land that was made
 * before there were pools has none. No pool is laid within reach of the {@link Lair}, under the Great Kiln, or where slip stands.
 */
public final class Grottos {
    private Grottos() {}

    /** The land is cut into squares this wide, with one spot in each. */
    public static final int SQUARE = 96;
    /** Of a hundred squares, this many are tried. */
    public static final int TRIED = 75;
    /** No pool lies lower than this, where the caves hold slip, and a hall has to be this high over a pool. */
    private static final int LOWEST = 16, HIGH = 6;
    /** The air that is kept free over a pool, and the ground that is left over that. */
    private static final int HEAD = 4, OVER = 6;
    /** How far the widest pool reaches from its middle, rim and all. */
    private static final int REACH = 8;

    /** One pool: the middle of its top layer of glaze, how far the glaze reaches from there, and its colour. */
    public record Pool(BlockPos at, double wide, Colour colour) {}

    private record Square(long seed, int i, int j) {}

    private static final Pool NONE = new Pool(BlockPos.ZERO, 0, Colour.GREEN);
    private static final ConcurrentHashMap<Square, Pool> KNOWN = new ConcurrentHashMap<>();
    private static final BlockState AIR = Blocks.AIR.defaultBlockState(), BOWL = Blocks.CALCITE.defaultBlockState();

    /** The pool of one square of the land, or null if it has none. Any thread may ask. */
    public static @Nullable Pool pool(Lands lands, int i, int j) {
        if (KNOWN.size() > 8192) KNOWN.clear();
        Pool pool = KNOWN.computeIfAbsent(new Square(lands.seed, i, j), s -> find(lands, i, j));
        return pool == NONE ? null : pool;
    }

    /** The pool nearest to a spot, looking this many squares to each side, or null. */
    public static @Nullable Pool nearest(Lands lands, int x, int z, int squares) {
        int i0 = Math.floorDiv(x, SQUARE), j0 = Math.floorDiv(z, SQUARE);
        Pool best = null;
        double near = Double.MAX_VALUE;
        for (int i = i0 - squares; i <= i0 + squares; i++) {
            for (int j = j0 - squares; j <= j0 + squares; j++) {
                Pool p = pool(lands, i, j);
                if (p == null) continue;
                double far = Math.hypot(p.at.getX() - x, p.at.getZ() - z);
                if (far < near) {
                    near = far;
                    best = p;
                }
            }
        }
        return best;
    }

    /** The same for a world. Null if it is not the land below. */
    public static @Nullable Pool nearest(ServerLevel level, BlockPos from, int squares) {
        return level.getChunkSource().getGenerator() instanceof UnderGenerator g && g.lands() != null ? nearest(g.lands(), from.getX(), from.getZ(), squares) : null;
    }

    private static double unit(long hash, int part) {
        return (hash >>> part * 12 & 0xFFF) / 4096.0;
    }

    private static Pool find(Lands lands, int i, int j) {
        long hash = lands.hash(950, i, j);
        if (unit(hash, 0) * 100 >= TRIED) return NONE;
        // The spot lies where the caves are worked out, every fourth block, so that what is found here is what the caves have there.
        int x = i * SQUARE + (12 + (int) (unit(hash, 1) * (SQUARE - 24)) & ~3), z = j * SQUARE + (12 + (int) (unit(hash, 2) * (SQUARE - 24)) & ~3);
        double wide = 3 + unit(hash, 3) * 2.4;
        if (lands.land(x, z) == Land.GREAT_KILN) return NONE;
        BlockPos lair = Lair.at(lands);
        if (lair != null && Math.hypot(lair.getX() - x, lair.getZ() - z) < Lair.RIM + REACH + 4) return NONE;
        // The lowest ground over the pool. Under shallow slip the caves stay further down.
        int roof = Integer.MAX_VALUE;
        for (int dx = -REACH; dx <= REACH; dx += 4) {
            for (int dz = -REACH; dz <= REACH; dz += 4) roof = Math.min(roof, UnderGenerator.roof(lands.height(x + dx, z + dz)));
        }
        int top = roof - OVER - HEAD;
        if (top <= LOWEST) return NONE;
        float[] hall = new float[roof / 4 + 2];
        for (int k = 0; k < hall.length; k++) hall[k] = UnderGenerator.hall(lands, x, k * 4, z);
        // From the ground down: the first hall that has a roof of its own, is high enough, and lies deep enough.
        int high = 0;
        boolean roofed = false;
        for (int y = roof; y >= LOWEST; y--) {
            float open = hall[y / 4] + (y % 4) / 4f * (hall[y / 4 + 1] - hall[y / 4]);
            if (open > UnderGenerator.HALL) {
                high++;
                continue;
            }
            if (high >= HIGH && roofed && y <= top) {
                Colour colour = Colour.values()[(int) (unit(hash, 4) * Colour.values().length)];
                return new Pool(new BlockPos(x, y, z), wide, colour);
            }
            high = 0;
            roofed = true;
        }
        return NONE;
    }

    /** Lays the part of each pool that is in this chunk. Called by the generator when it has made the land and its caves. */
    static void lay(Lands lands, ChunkAccess chunk, int x0, int z0, BlockPos.MutableBlockPos at) {
        for (int i = Math.floorDiv(x0 - REACH, SQUARE); i <= Math.floorDiv(x0 + 15 + REACH, SQUARE); i++) {
            for (int j = Math.floorDiv(z0 - REACH, SQUARE); j <= Math.floorDiv(z0 + 15 + REACH, SQUARE); j++) {
                Pool pool = pool(lands, i, j);
                if (pool != null) lay(lands, pool, chunk, x0, z0, at);
            }
        }
    }

    private static void lay(Lands lands, Pool pool, ChunkAccess chunk, int x0, int z0, BlockPos.MutableBlockPos at) {
        int mx = pool.at.getX(), y = pool.at.getY(), mz = pool.at.getZ();
        BlockState glaze = Glazing.RAW_GLAZE.defaultBlockState().setValue(RawGlazeBlock.COLOUR, pool.colour);
        for (int x = Math.max(x0, mx - REACH); x <= Math.min(x0 + 15, mx + REACH); x++) {
            for (int z = Math.max(z0, mz - REACH); z <= Math.min(z0 + 15, mz + REACH); z++) {
                // The edge is not quite round.
                double far = Math.hypot(x - mx, z - mz) + 0.7 * lands.noise(204, x / 3.0, z / 3.0);
                if (far > pool.wide + 1.6) continue;
                for (int up = 1; up <= HEAD; up++) chunk.setBlockState(at.set(x, y + up, z), AIR);
                if (far > pool.wide) {
                    // The rim, level with the glaze.
                    chunk.setBlockState(at.set(x, y, z), BOWL);
                    chunk.setBlockState(at.set(x, y - 1, z), BOWL);
                    continue;
                }
                boolean deep = far < pool.wide - 1.5;
                chunk.setBlockState(at.set(x, y, z), glaze);
                chunk.setBlockState(at.set(x, y - 1, z), deep ? glaze : BOWL);
                chunk.setBlockState(at.set(x, y - 2, z), BOWL);
            }
        }
    }
}

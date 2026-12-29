package dev.clayfolk.under;

import dev.clayfolk.under.Lands.Land;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.jspecify.annotations.Nullable;

/**
 * Where Old Crazing lies: one hollow in the Shardwastes, the same for a seed every time. It is a bowl with a flat floor,
 * pools of slip set into the floor, and broken walls of great pots standing round it. The generator lays it with the land,
 * so it is never laid over anything: land that was made before this was there has none, and Old Crazing lies on open ground.
 *
 * <p>It is on the side of the Great Kiln that faces the middle of the map, where the Shardwastes are widest and no heights cross them.
 */
public final class Lair {
    /** How far the flat floor reaches from the middle, and how far the slope round it. */
    public static final int FLOOR = 20, RIM = 30;
    /** How many pools there are, how far from the middle, and how wide. */
    public static final int POOLS = 5, POOLS_OUT = 12;
    public static final double POOL = 3.2;
    /** The floor lies this far under the lowest ground round it. */
    private static final int SUNK = 3;
    /** A place that has none: the seed has no Shardwastes wide enough where they should be. */
    private static final BlockPos NONE = new BlockPos(0, Integer.MIN_VALUE, 0);
    private static final ConcurrentHashMap<Long, BlockPos> KNOWN = new ConcurrentHashMap<>();

    private static final BlockState AIR = Blocks.AIR.defaultBlockState(), SLIP = Blocks.WATER.defaultBlockState(), SHARDS = UnderContent.SHARDS.defaultBlockState(),
            HARD = UnderContent.LEATHERHARD.defaultBlockState(), GROG = UnderContent.GROG.defaultBlockState();
    private static final BlockState[] WALLS = {Blocks.TERRACOTTA.defaultBlockState(), Blocks.DYED_TERRACOTTA.orange().defaultBlockState(), Blocks.DYED_TERRACOTTA.brown().defaultBlockState(),
            Blocks.DYED_TERRACOTTA.red().defaultBlockState()};

    private Lair() {}

    /** The middle of the lair's floor in this world: the block to stand on. Null if this is not the land below, or its seed has no room for a lair. */
    public static @Nullable BlockPos at(ServerLevel level) {
        return level.getChunkSource().getGenerator() instanceof UnderGenerator g && g.lands() != null ? at(g.lands()) : null;
    }

    /** The same, from the lands alone. Any thread may ask. */
    public static @Nullable BlockPos at(Lands lands) {
        BlockPos at = KNOWN.computeIfAbsent(lands.seed, seed -> find(lands));
        return at == NONE ? null : at;
    }

    private static BlockPos find(Lands lands) {
        double back = Math.atan2(-lands.kilnZ, -lands.kilnX);
        // The seed says which way to look first. From there the search goes round, and nearer and farther.
        double first = ((lands.hash(940, 0, 0) >>> 11) * 0x1.0p-53 - 0.5) * 2.0;
        for (int turn = 0; turn < 40; turn++) {
            double to = back + first + (turn % 2 == 0 ? 1 : -1) * (turn + 1) / 2 * 0.08;
            for (int far = 1700; far >= 1420; far -= 70) {
                for (int side = 0; side < 2; side++) {
                    int r = side == 0 ? far : 3400 - far;
                    int x = lands.kilnX + (int) Math.round(Math.cos(to) * r), z = lands.kilnZ + (int) Math.round(Math.sin(to) * r);
                    int low = fits(lands, x, z);
                    if (low > 0) return new BlockPos(x, low - SUNK, z);
                }
            }
        }
        return NONE;
    }

    /** The lowest ground round a spot if all of it is Shardwastes and not too steep to hollow out, or 0. */
    private static int fits(Lands lands, int x, int z) {
        int low = Integer.MAX_VALUE, high = 0;
        for (int dx = -RIM - 10; dx <= RIM + 10; dx += 5) {
            for (int dz = -RIM - 10; dz <= RIM + 10; dz += 5) {
                if (lands.land(x + dx, z + dz) != Land.SHARDWASTES) return 0;
                int h = lands.height(x + dx, z + dz);
                low = Math.min(low, h);
                high = Math.max(high, h);
            }
        }
        return high - low <= 16 && low - SUNK > Lands.SLIP + 2 ? low : 0;
    }

    /** Where the middle of a pool is. */
    public static BlockPos pool(Lands lands, int which) {
        BlockPos at = at(lands);
        double turn = (which + (lands.hash(941, 0, 0) >>> 11) * 0x1.0p-53) * Math.PI * 2 / POOLS;
        return new BlockPos(at.getX() + (int) Math.round(Math.cos(turn) * POOLS_OUT), at.getY(), at.getZ() + (int) Math.round(Math.sin(turn) * POOLS_OUT));
    }

    /** Lays the part of the lair that is in this chunk. Called by the generator when it has made the land. */
    static void lay(Lands lands, ChunkAccess chunk, int x0, int z0, BlockPos.MutableBlockPos at) {
        BlockPos mid = at(lands);
        if (mid == null || x0 + 15 < mid.getX() - RIM || x0 > mid.getX() + RIM || z0 + 15 < mid.getZ() - RIM || z0 > mid.getZ() + RIM) return;
        int floor = mid.getY();
        BlockPos[] pools = new BlockPos[POOLS];
        for (int i = 0; i < POOLS; i++) pools[i] = pool(lands, i);
        for (int x = x0; x < x0 + 16; x++) {
            for (int z = z0; z < z0 + 16; z++) {
                double far = Math.hypot(x - mid.getX(), z - mid.getZ());
                if (far > RIM) continue;
                int ground = lands.height(x, z);
                // Flat in the middle, and up to the ground as it was at the rim.
                int top = far <= FLOOR ? floor : floor + (int) Math.round((ground - floor) * Lands.smooth((far - FLOOR) / (RIM - FLOOR)));
                for (int y = top + 1; y <= ground + 28 && y < UnderGenerator.DEEP; y++) chunk.setBlockState(at.set(x, y, z), AIR);
                // Solid under the floor, so that no cave drains a pool.
                for (int y = top - 4; y < top; y++) chunk.setBlockState(at.set(x, y, z), HARD);
                chunk.setBlockState(at.set(x, top, z), (lands.hash(942, x, z) & 7) == 0 ? GROG : SHARDS);
                if (far > FLOOR) continue;
                for (BlockPos pool : pools) {
                    double in = Math.hypot(x - pool.getX(), z - pool.getZ());
                    if (in > POOL) continue;
                    chunk.setBlockState(at.set(x, top, z), SLIP);
                    if (in < POOL - 1.2) chunk.setBlockState(at.set(x, top - 1, z), SLIP);
                }
                // The walls of pots that broke here, between the pools and the slope.
                double round = Math.atan2(z - mid.getZ(), x - mid.getX()) + Math.PI;
                int rib = (int) (round / (Math.PI * 2) * 14) % 14;
                long hash = lands.hash(943, rib, 0);
                double out = FLOOR - 2.5 + (hash >>> 20 & 3) * 0.5, along = round / (Math.PI * 2) * 14 - rib;
                if (Math.abs(far - out) < 0.8 && along > 0.22 && along < 0.78 && (hash & 3) != 0) {
                    int tall = 2 + (int) (hash >>> 8 & 3) + (int) Math.round(3 * Math.sin(Math.PI * (along - 0.22) / 0.56));
                    BlockState wall = WALLS[(int) (hash >>> 12 & 3)];
                    for (int y = top + 1; y <= top + tall; y++) chunk.setBlockState(at.set(x, y, z), wall);
                }
            }
        }
    }
}

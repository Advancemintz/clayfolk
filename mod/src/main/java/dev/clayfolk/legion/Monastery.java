package dev.clayfolk.legion;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.clayfolk.city.Ground;
import dev.clayfolk.city.Placed;
import dev.clayfolk.under.Clays;
import dev.clayfolk.under.Lands;
import dev.clayfolk.under.UnderGenerator;
import java.util.List;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BellAttachType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The monastery of the Mended: one in a world, in the Shardwastes on the side towards the middle of the map. A
 * round wall of shards joined with gold, a great urn in the middle that was broken and put together again, with a
 * bell in it, and four small ones round it. It is put up when a player comes near, and never takes the place of
 * anything somebody placed.
 */
public final class Monastery {
    static final Codec<Monastery> CODEC = RecordCodecBuilder.create(i -> i.group(
            BlockPos.CODEC.fieldOf("at").forGetter(m -> m.at), Codec.INT.optionalFieldOf("columns", 0).forGetter(m -> m.columns)).apply(i, Monastery::new));

    /** From the middle to the outside of the wall, how high the wall is, and how high the great urn. */
    public static final int REACH = 11, WALL = 4, URN = 8;
    /** How far it keeps from the lair of Old Crazing. */
    public static final int APART = 250;
    static final int DOWN = 10, UP = 12, SIDE = 2 * REACH + 1, COLUMNS = SIDE * SIDE;
    /** How near a player must be for it to be put up and for its people to be there, and how many they are. */
    public static final int NEAR = 160, WAKE = 96, PEOPLE = 6;
    /** How wide the great urn is at each height, from its foot up, and a small one. */
    private static final int[] GREAT = {3, 4, 4, 4, 4, 3, 2, 2}, SMALL = {2, 2, 2, 1};
    /** Where the four small urns stand. */
    private static final int[][] CELLS = {{6, -5}, {-6, -5}, {7, 3}, {-7, 3}};

    private static final BlockState AIR = Blocks.AIR.defaultBlockState(), TILES = Clays.GROG.tiles.defaultBlockState(), BRICKS = Clays.GROG.bricks.defaultBlockState(),
            BAKED = Clays.GROG.baked.defaultBlockState(), LANTERN = Blocks.LANTERN.defaultBlockState(), POST = Clays.GROG.brickWall.defaultBlockState(),
            BELL = Blocks.BELL.defaultBlockState().setValue(BellBlock.ATTACHMENT, BellAttachType.FLOOR);

    /** Lane B's boss has a lair somewhere. Whoever knows where tells us, so that the Mended can say. */
    private static Function<ServerLevel, BlockPos> crazing = l -> null;

    /** The block of the floor in the middle. */
    public final BlockPos at;
    int columns;

    Monastery(BlockPos at) {
        this(at, 0);
    }

    private Monastery(BlockPos at, int columns) {
        this.at = at;
        this.columns = columns;
    }

    public boolean built() {
        return columns >= COLUMNS;
    }

    private static double unit(long hash) {
        return (hash >>> 11) * 0x1.0p-53;
    }

    /** Tells the Mended where Old Crazing lies. */
    public static void crazingLiesAt(Function<ServerLevel, BlockPos> where) {
        crazing = where;
    }

    /** What one of the Mended says about Old Crazing to someone standing here, or null if nobody knows where it lies. */
    static Component whereCrazingLies(ServerLevel level, BlockPos from) {
        if (dev.clayfolk.under.boss.Bosses.crazingSlain(level)) return Component.translatable("message.clayfolk.mended_rest");
        BlockPos lair = crazing.apply(level);
        return lair == null ? null : pointing("message.clayfolk.mended_crazing", from, lair);
    }

    /** What one of the Mended says about the Bottle Kiln to someone standing here, or null if this world has none. */
    static Component whereTheKilnWalks(ServerLevel level, BlockPos from) {
        if (Forts.kilnOut(level)) return Component.translatable("message.clayfolk.mended_kiln_out");
        BlockPos fort = level.getChunkSource().getGenerator() instanceof dev.clayfolk.under.UnderGenerator g && g.lands() != null ? Forts.kilnFort(g.lands()) : null;
        return fort == null ? null : pointing("message.clayfolk.mended_kiln", from, fort);
    }

    /** How far and which way, to the nearest ten blocks. */
    private static Component pointing(String key, BlockPos from, BlockPos to) {
        int dx = to.getX() - from.getX(), dz = to.getZ() - from.getZ();
        String way = Math.abs(dx) > Math.abs(dz) ? (dx > 0 ? "east" : "west") : (dz > 0 ? "south" : "north");
        return Component.translatable(key, (int) Math.round(Math.hypot(dx, dz) / 10) * 10, Component.translatable("message.clayfolk.way." + way));
    }

    /**
     * Where the monastery of a world stands, or null if the Shardwastes have no room for it. It is on the side of
     * the Great Kiln that looks to the middle of the map, so that whoever walks in from the wet lands comes by.
     */
    public static BlockPos site(Lands lands) {
        double home = Math.atan2(-lands.kilnZ, -lands.kilnX);
        BlockPos lair = dev.clayfolk.under.Lair.at(lands);
        for (int k = 0; k < 32; k++) {
            double turn = home + Math.toRadians((unit(lands.hash(0x3E4D, k, 0)) - 0.5) * 90), far = 1450 + unit(lands.hash(0x3E4E, k, 0)) * 500;
            int x = lands.kilnX + (int) Math.round(Math.cos(turn) * far), z = lands.kilnZ + (int) Math.round(Math.sin(turn) * far);
            int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
            // Not on top of Old Crazing, and not in earshot of it.
            boolean fits = lair == null || Math.hypot(lair.getX() - x, lair.getZ() - z) > APART;
            for (int dx = -REACH; dx <= REACH && fits; dx += REACH) {
                for (int dz = -REACH; dz <= REACH; dz += REACH) {
                    if (lands.land(x + dx, z + dz) != Lands.Land.SHARDWASTES) fits = false;
                    int h = lands.height(x + dx, z + dz);
                    low = Math.min(low, h);
                    high = Math.max(high, h);
                }
            }
            if (fits && high - low <= DOWN - 3) return new BlockPos(x, (low + high + 1) / 2, z);
        }
        return null;
    }

    public static Monastery of(ServerLevel level) {
        return Forts.save(level).monastery;
    }

    static void tick(ServerLevel level, LegionSave save, long now) {
        if (save.monastery == null) {
            if (now % 100 != 53 || !(level.getChunkSource().getGenerator() instanceof UnderGenerator g) || g.lands() == null) return;
            BlockPos site = site(g.lands());
            if (site == null) return;
            for (ServerPlayer p : level.players()) {
                if (!p.blockPosition().closerThan(site, NEAR)) continue;
                save.monastery = new Monastery(site);
                save.setDirty();
                break;
            }
            return;
        }
        Monastery m = save.monastery;
        boolean near = false, close = false;
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator()) continue;
            near |= p.blockPosition().closerThan(m.at, NEAR);
            close |= p.blockPosition().closerThan(m.at, WAKE);
        }
        if (!m.built()) {
            if (near && m.build(level, 30)) save.setDirty();
        } else if (close && now % 40 == 9 && Ground.loaded(level, m.at.getX(), m.at.getZ())) {
            m.people(level);
        }
    }

    /** Starts the monastery here, whatever the map says. For commands and tests. */
    public static Monastery found(ServerLevel level, BlockPos at) {
        LegionSave save = Forts.save(level);
        save.monastery = new Monastery(at);
        save.setDirty();
        return save.monastery;
    }

    /** Puts up all of it at once. For commands and tests: the land must be loaded. */
    public void raise(ServerLevel level) {
        while (!built()) if (!build(level, COLUMNS)) throw new IllegalStateException("the land under the monastery at " + at + " is not loaded");
        Forts.save(level).setDirty();
    }

    boolean build(ServerLevel level, int most) {
        int did = 0;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        while (did < most && columns < COLUMNS) {
            int lx = columns % SIDE - REACH, lz = columns / SIDE - REACH;
            if (!Ground.loaded(level, at.getX() + lx, at.getZ() + lz)) return did > 0;
            if (lx * lx + lz * lz <= REACH * REACH + REACH) {
                for (int dy = -DOWN; dy <= UP; dy++) {
                    p.setWithOffset(at, lx, dy, lz);
                    if (Placed.is(level, p)) continue;
                    BlockState now = level.getBlockState(p), want = block(lx, dy, lz);
                    if (want == null) {
                        if (now.isAir() || now.canBeReplaced() || !now.getFluidState().isEmpty()) level.setBlock(p, BAKED, Block.UPDATE_CLIENTS);
                    } else if (now != want) {
                        level.setBlock(p, want, Block.UPDATE_CLIENTS);
                    }
                }
            }
            columns++;
            did++;
        }
        if (did > 0 && built()) settle(level);
        return did > 0;
    }

    /** Lets the posts take the shape their neighbours give them. */
    private void settle(ServerLevel level) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int lx = -REACH; lx <= REACH; lx++) for (int lz = -REACH; lz <= REACH; lz++) for (int dy = 1; dy <= 3; dy++) {
            p.setWithOffset(at, lx, dy, lz);
            BlockState now = level.getBlockState(p);
            if (now.getBlock() != POST.getBlock() || Placed.is(level, p)) continue;
            BlockState shaped = Block.updateFromNeighbourShapes(now, level, p);
            if (shaped != now) level.setBlock(p, shaped, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
    }

    /** Shards or plain brick: most of a wall is shards joined with gold, and some of it was whole to begin with. */
    private static BlockState shards(int x, int y, int z) {
        long h = (x * 73856093L ^ y * 19349663L ^ z * 83492791L) * 0x9E3779B97F4A7C15L;
        return unit(h) < 0.72 ? LegionContent.MENDED_SHARDS.defaultBlockState() : BRICKS;
    }

    /** An urn: a ring that is as wide as {@code wide} says at each height, open at the top, with a way in on the side the gate is. */
    private static BlockState urn(int[] wide, int dx, int dy, int dz, int lx, int lz) {
        if (dy < 1 || dy > wide.length) return null;
        int r = wide[dy - 1];
        double far = Math.sqrt(dx * dx + dz * dz);
        if (far > r + 0.5) return null;
        // The way in: one wide and two high, in the side that looks to the gate.
        if (dx == 0 && dz > 0 && dy <= 2) return AIR;
        if (far > r - 0.5) return shards(lx, dy, lz);
        return AIR;
    }

    /** What the monastery has at a place, counted from the block of the floor in the middle, or null below the floor. The gate is at +z. */
    static BlockState block(int lx, int dy, int lz) {
        if (dy < 0) return null;
        double far = Math.sqrt(lx * lx + lz * lz);
        if (far > REACH + 0.5) return dy == 0 ? null : AIR;
        if (dy == 0) return lx == 0 || lz == 0 || Math.abs(far - 7) < 0.5 ? LegionContent.MENDED_SHARDS.defaultBlockState() : TILES;
        // The wall, with a gate three wide and three high.
        if (far > REACH - 0.5) {
            if (Math.abs(lx) <= 1 && lz > 0 && dy <= 3) return AIR;
            if (dy <= WALL) return shards(lx, dy, lz);
            return AIR;
        }
        BlockState great = urn(GREAT, lx, dy, lz, lx, lz);
        if (great != null) return lx == 0 && lz == 0 && dy == 1 ? BELL : great;
        for (int[] c : CELLS) {
            BlockState small = urn(SMALL, lx - c[0], dy, lz - c[1], lx, lz);
            if (small != null) return small;
        }
        // A lamp on a post to each side of the gate, inside, and two at the back.
        if (Math.abs(lx) == 3 && (lz == 8 || lz == -8)) return dy <= 2 ? POST : dy == 3 ? LANTERN : AIR;
        return AIR;
    }

    public List<Mended> people(ServerLevel level, boolean count) {
        return level.getEntitiesOfClass(Mended.class, new AABB(at).inflate(REACH + 24, 32, REACH + 24), Mended::isAlive);
    }

    /** Sees to it that its people are there. */
    public void people(ServerLevel level) {
        int have = people(level, true).size();
        double[][] spots = {{0, 6}, {3, -2}, {-4, 1}, {5, 6}, {-5, -7}, {2, -8}};
        for (int i = have; i < PEOPLE; i++) Mended.make(level, new Vec3(at.getX() + 0.5 + spots[i][0], at.getY() + 1, at.getZ() + 0.5 + spots[i][1]), at.above(), REACH + 6);
    }
}

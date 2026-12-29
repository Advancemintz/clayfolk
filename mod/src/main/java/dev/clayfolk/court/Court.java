package dev.clayfolk.court;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.clayfolk.city.Ground;
import dev.clayfolk.city.Placed;
import dev.clayfolk.under.Clays;
import dev.clayfolk.under.Lands;
import dev.clayfolk.under.UnderContent;
import dev.clayfolk.under.UnderGenerator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The Kaolin Court: one in a world, on the Kaolin Heights behind the Great Kiln. A round terrace of porcelain on the
 * highest ground about, a long hall of mirrors in the middle of it where the Empress stands, and four thin spires.
 * At the back a tongue of tiles juts out over the drop: what is flawed is swept off it. It is put up when a player
 * comes near, and never takes the place of anything somebody placed.
 */
public final class Court {
    static final Codec<Court> CODEC = RecordCodecBuilder.create(i -> i.group(
            BlockPos.CODEC.fieldOf("at").forGetter(c -> c.at), Codec.INT.optionalFieldOf("columns", 0).forGetter(c -> c.columns),
            Codec.BOOL.optionalFieldOf("peopled", false).forGetter(c -> c.peopled)).apply(i, Court::new));

    /** From the middle to the edge of what is built, and to the rim of the terrace. */
    public static final int REACH = 17, RIM = 14;
    /** The hall: how far it goes to each side, to the back and to the front, and how high its walls are. The roof lies on them. */
    public static final int HALL_SIDE = 6, HALL_BACK = -10, HALL_FRONT = 8, HALL_HIGH = 8;
    /** How high the two spires at the back are, and the two at the front. */
    public static final int SPIRE_BACK = 29, SPIRE_FRONT = 22;
    static final int DOWN = 22, UP = 30, SIDE = 2 * REACH + 1, COLUMNS = SIDE * SIDE;
    /** How near a player must be for it to be put up and for the Empress to be in her hall, and how many the Court is. */
    public static final int NEAR = 176, WAKE = 96, PEOPLE = 8;
    /** How far the ground under it may fall from its highest to its lowest. */
    static final int STEEP = 16;
    /** Where the four spires stand. */
    private static final int[][] SPIRES = {{10, -6, SPIRE_BACK}, {-10, -6, SPIRE_BACK}, {10, 5, SPIRE_FRONT}, {-10, 5, SPIRE_FRONT}};
    /** Where the Court stands about when it is first there: four in the hall, four on the terrace. */
    private static final double[][] SPOTS = {{-4, -5}, {4, -5}, {-4, 2}, {4, 2}, {-5, 10}, {4, 12}, {9, 0}, {-9, -1}};

    private static final BlockState AIR = Blocks.AIR.defaultBlockState(), TILES = Clays.KAOLIN.tiles.defaultBlockState(), BRICKS = Clays.KAOLIN.bricks.defaultBlockState(),
            BAKED = Clays.KAOLIN.baked.defaultBlockState(), POST = Clays.KAOLIN.brickWall.defaultBlockState(), LANTERN = Blocks.LANTERN.defaultBlockState(),
            HUNG = Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true), GLASS = Blocks.STAINED_GLASS.white().defaultBlockState(), ROD = Blocks.END_ROD.defaultBlockState();
    /** A sign for "leave what is there". */
    private static final BlockState KEEP = Blocks.STRUCTURE_VOID.defaultBlockState();

    /** The block of the floor in the middle. */
    public final BlockPos at;
    int columns;
    boolean peopled;

    Court(BlockPos at) {
        this(at, 0, false);
    }

    private Court(BlockPos at, int columns, boolean peopled) {
        this.at = at;
        this.columns = columns;
        this.peopled = peopled;
    }

    public boolean built() {
        return columns >= COLUMNS;
    }

    /** Where the Empress stands: in the middle of her hall, a little to the back. */
    public BlockPos hall() {
        return at.offset(0, 1, -2);
    }

    private static double unit(long hash) {
        return (hash >>> 11) * 0x1.0p-53;
    }

    static CourtSave save(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(CourtSave.TYPE);
    }

    public static Court of(ServerLevel level) {
        return save(level).court;
    }

    /** Whether a player has killed one of the Court in this world. */
    public static boolean harmed(ServerLevel level) {
        return save(level).harmed;
    }

    /** A player killed one of the Court. It is not forgotten. */
    static void harmed(ServerLevel level, ServerPlayer by) {
        CourtSave save = save(level);
        if (save.harmed) return;
        save.harmed = true;
        save.setDirty();
        if (save.court != null) Throne.harmed(level, save.court);
        by.sendSystemMessage(Component.translatable("message.clayfolk.court_broken"));
    }

    /** Something died. True if it was the Empress. */
    public static boolean fell(net.minecraft.world.entity.LivingEntity entity, ServerPlayer by) {
        return Throne.fell(entity, by);
    }

    /** How it went with the Empress: 0 while she waits, 1 if she yielded, 2 if she was broken. */
    public static int empress(ServerLevel level) {
        return save(level).empress;
    }

    /**
     * Where the Court of a world stands, or null if the Heights have no room for it. It is behind the Great Kiln,
     * far enough up the Heights that the Kiln is a glow below, on ground that is all Heights and not too steep.
     */
    public static BlockPos site(Lands lands) {
        double away = Math.atan2(lands.kilnZ, lands.kilnX);
        for (int k = 0; k < 48; k++) {
            double turn = away + Math.toRadians((unit(lands.hash(0x4C01, k, 0)) - 0.5) * 44), far = 900 + unit(lands.hash(0x4C02, k, 0)) * 900;
            int x = lands.kilnX + (int) Math.round(Math.cos(turn) * far), z = lands.kilnZ + (int) Math.round(Math.sin(turn) * far);
            int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
            boolean fits = true;
            for (int dx = -REACH; dx <= REACH && fits; dx += REACH) {
                for (int dz = -REACH; dz <= REACH; dz += REACH) {
                    if (lands.land(x + dx, z + dz) != Lands.Land.KAOLIN_HEIGHTS) fits = false;
                    int h = lands.height(x + dx, z + dz);
                    low = Math.min(low, h);
                    high = Math.max(high, h);
                }
            }
            // On the highest of it, so that nothing of the hall is under the ground.
            if (fits && high - low <= STEEP) return new BlockPos(x, high, z);
        }
        return null;
    }

    static void tick(ServerLevel level) {
        if (level.dimension() != UnderContent.UNDERCLAY) return;
        long now = level.getGameTime();
        CourtSave save = save(level);
        if (save.court == null) {
            if (now % 100 != 71 || !(level.getChunkSource().getGenerator() instanceof UnderGenerator g) || g.lands() == null) return;
            BlockPos site = site(g.lands());
            if (site == null) return;
            for (ServerPlayer p : level.players()) {
                if (!p.blockPosition().closerThan(site, NEAR)) continue;
                save.court = new Court(site);
                save.setDirty();
                break;
            }
            return;
        }
        Court c = save.court;
        boolean near = false, close = false;
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator()) continue;
            near |= p.blockPosition().closerThan(c.at, NEAR);
            close |= p.blockPosition().closerThan(c.at, WAKE);
        }
        if (!c.built()) {
            if (near && c.build(level, 40)) save.setDirty();
        } else if (close && now % 40 == 13 && Ground.loaded(level, c.at.getX(), c.at.getZ())) {
            c.people(level);
            Throne.see(level, save, c);
        }
    }

    /** Starts the Court here, whatever the map says. For commands and tests. */
    public static Court found(ServerLevel level, BlockPos at) {
        CourtSave save = save(level);
        save.court = new Court(at);
        save.setDirty();
        return save.court;
    }

    /** Puts up all of it at once. For commands and tests: the land must be loaded. */
    public void raise(ServerLevel level) {
        while (!built()) if (!build(level, COLUMNS)) throw new IllegalStateException("the land under the Court at " + at + " is not loaded");
        save(level).setDirty();
    }

    boolean build(ServerLevel level, int most) {
        int did = 0;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        while (did < most && columns < COLUMNS) {
            int lx = columns % SIDE - REACH, lz = columns / SIDE - REACH;
            if (!Ground.loaded(level, at.getX() + lx, at.getZ() + lz)) return did > 0;
            for (int dy = -DOWN; dy <= UP; dy++) {
                BlockState want = block(lx, dy, lz);
                if (want == KEEP) continue;
                p.setWithOffset(at, lx, dy, lz);
                if (Placed.is(level, p)) continue;
                BlockState now = level.getBlockState(p);
                if (want == null) {
                    // The foot it stands on: porcelain, wherever the ground does not reach.
                    if (now.isAir() || now.canBeReplaced() || !now.getFluidState().isEmpty()) level.setBlock(p, BAKED, Block.UPDATE_CLIENTS);
                } else if (now != want) {
                    level.setBlock(p, want, Block.UPDATE_CLIENTS);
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
        for (int lx = -REACH; lx <= REACH; lx++) for (int lz = -REACH; lz <= REACH; lz++) for (int dy = 1; dy <= UP; dy++) {
            p.setWithOffset(at, lx, dy, lz);
            BlockState now = level.getBlockState(p);
            if (now.getBlock() != POST.getBlock() || Placed.is(level, p)) continue;
            BlockState shaped = Block.updateFromNeighbourShapes(now, level, p);
            if (shaped != now) level.setBlock(p, shaped, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
    }

    /** A spire: thin, of porcelain, with slits of glass, a post on top of it and a light on the post. */
    private static BlockState spire(int dx, int dy, int dz, int high) {
        if (dy < 1 || dy > high || Math.abs(dx) > 1 || Math.abs(dz) > 1) return null;
        boolean middle = dx == 0 && dz == 0, corner = dx != 0 && dz != 0;
        if (dy == high) return middle ? ROD : AIR;
        if (dy > high - 4) return middle ? POST : AIR;
        // A foot that is a full three by three, and a ring of brick under the top.
        if (dy <= 2 || dy == high - 4) return BRICKS;
        if (corner) return AIR;
        return !middle && dy % 6 == 4 ? GLASS : BAKED;
    }

    /** The hall of mirrors: brick at the foot, at the top and in the pillars, and mirrors between. Null outside of it. */
    private static BlockState hall(int lx, int dy, int lz) {
        if (Math.abs(lx) > HALL_SIDE || lz < HALL_BACK || lz > HALL_FRONT || dy < 1 || dy > HALL_HIGH + 1) return null;
        boolean side = Math.abs(lx) == HALL_SIDE, end = lz == HALL_BACK || lz == HALL_FRONT;
        if (dy == HALL_HIGH + 1) {
            // The roof: glass, between beams of tile. The light in the hall is the cold light of the sky.
            return side || end || Math.abs(lx) == 3 || Math.floorMod(lz - HALL_BACK, 3) == 0 ? TILES : GLASS;
        }
        if (!side && !end) {
            // Inside: lamps hang from the roof, down both sides.
            return dy == HALL_HIGH && Math.abs(lx) == 3 && Math.floorMod(lz, 5) == 3 ? HUNG : AIR;
        }
        // The door, three wide and four high, in the front.
        if (lz == HALL_FRONT && Math.abs(lx) <= 1 && dy <= 4) return AIR;
        if (side && end) return BRICKS;
        // A pillar every third block along a wall.
        boolean pillar = side ? Math.floorMod(lz - HALL_BACK, 3) == 0 : Math.floorMod(lx, 3) == 0;
        if (pillar || dy == 1 || dy >= HALL_HIGH - 1) return BRICKS;
        return CourtContent.MIRROR.defaultBlockState();
    }

    /** What the Court has at a place, counted from the block of the floor in the middle. Null is its foot, and KEEP is what it leaves alone. The gate is at +z. */
    static BlockState block(int lx, int dy, int lz) {
        double far = Math.sqrt(lx * lx + lz * lz);
        if (far > RIM + 0.5) {
            // The steps down from the gate, one down for each block out.
            if (Math.abs(lx) <= 1 && lz > 0) {
                int floor = RIM - lz;
                return dy > floor + 4 ? KEEP : dy > floor ? AIR : dy == floor ? TILES : null;
            }
            // The tongue at the back, over the drop, with nothing under it.
            if (lx == 0 && lz < 0) return dy == 0 ? TILES : dy >= 1 && dy <= 3 ? AIR : KEEP;
            return KEEP;
        }
        if (dy < 0) return null;
        if (dy == 0) {
            if (Math.abs(lx) < HALL_SIDE && lz > HALL_BACK && lz < HALL_FRONT) return (lx + lz & 1) == 0 ? TILES : BAKED;
            return lx == 0 || Math.abs(far - 10) < 0.5 ? BRICKS : TILES;
        }
        BlockState hall = hall(lx, dy, lz);
        if (hall != null) return hall;
        for (int[] s : SPIRES) {
            BlockState spire = spire(lx - s[0], dy, lz - s[1], s[2]);
            if (spire != null) return spire;
        }
        // A low rail round the rim, open at the gate and at the tongue.
        if (far > RIM - 0.5) return dy == 1 && !(Math.abs(lx) <= 1 && lz > 0) && !(lx == 0 && lz < 0) ? POST : AIR;
        // A lamp on a post to each side of the way from the gate to the door.
        if (Math.abs(lx) == 3 && (lz == 11 || lz == -12)) return dy <= 2 ? POST : dy == 3 ? LANTERN : AIR;
        return AIR;
    }

    public List<Courtier> people(ServerLevel level, boolean count) {
        return level.getEntitiesOfClass(Courtier.class, new AABB(at).inflate(REACH + 24, 40, REACH + 24), Courtier::isAlive);
    }

    /** Sees to it that the Court is there, once. Whoever of it is broken does not come again. */
    public void people(ServerLevel level) {
        if (peopled) return;
        for (double[] s : SPOTS) Courtier.make(level, new Vec3(at.getX() + 0.5 + s[0], at.getY() + 1, at.getZ() + 0.5 + s[1]), at.above(), RIM - 1);
        peopled = true;
        save(level).setDirty();
    }
}

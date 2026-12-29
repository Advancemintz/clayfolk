package dev.clayfolk.legion;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.city.CoreView;
import dev.clayfolk.city.Ground;
import dev.clayfolk.city.Placed;
import dev.clayfolk.folk.SoldierMob;
import dev.clayfolk.towns.Town;
import dev.clayfolk.towns.Towns;
import dev.clayfolk.under.Lands;
import dev.clayfolk.under.UnderContent;
import dev.clayfolk.under.UnderGenerator;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The drying towers of the Legion in the Slipmarsh, and the marches that set out from them. Where towers stand
 * follows from the seed. A tower is put up when a player comes near. While its fire burns, the nearest town is
 * marched on every few days when a player is there to see it: some of the Legion walk in, each takes one of the
 * town's people, and leads them off. Strike one down and whoever they led is free and goes home.
 */
public final class Towers {
    /** The side of a square of the map that has one tower or none, and how many squares in a hundred have one. */
    public static final int CELL = 448, SHARE = 55;
    /** How near a player must be for a tower to be known, to be put up, and for its guards to be born. */
    public static final int KNOWN = 420, NEAR = 160, WAKE = 96;
    static final int PACE = 40;
    /** Who guards a tower, how far they go from it, and ticks until they are replaced: three days. */
    public static final int GUARDS = 3, POST = 16;
    public static final long REFILL = 72_000;
    /** How far a tower sends a march, how many go, and how far outside the town they come out of nowhere. */
    public static final int MARCH_FAR = 320, PARTY = 5, OUTSIDE = 26;
    /** Ticks from when a tower is known to its first march, between marches, and how long one stays in a town. */
    public static final long MARCH_FIRST = 12_000, MARCH_EVERY = 72_000, MARCH_LASTS = 2_400;
    /** How near a tower a player must come for the Unshaped to rise by it, how far from the tower it rises, and ticks until it rises again if it is lost. */
    public static final int RISES_AT = 40, RISES = 15;
    public static final long RISES_AGAIN = 6_000;
    /** What a town thinks of someone who brings one of its own back, and of who puts a tower out, counted as a deed. */
    static final int RESCUE = 2, PUT_OUT = 4, BEAT = 6;

    private Towers() {}

    private static double unit(long hash) {
        return (hash >>> 11) * 0x1.0p-53;
    }

    public static List<Tower> all(ServerLevel level) {
        return List.copyOf(Forts.save(level).towers);
    }

    /** Where the tower of a square of the map stands, or null if it has none: in the Slipmarsh, with slip or low ground all round. */
    public static BlockPos site(Lands lands, int cx, int cz) {
        if (unit(lands.hash(0x7031, cx, cz)) * 100 >= SHARE) return null;
        int room = CELL - 4 * Tower.DRY;
        int x = cx * CELL + 2 * Tower.DRY + (int) (unit(lands.hash(0x7032, cx, cz)) * room);
        int z = cz * CELL + 2 * Tower.DRY + (int) (unit(lands.hash(0x7033, cx, cz)) * room);
        int high = Integer.MIN_VALUE;
        for (int dx = -Tower.DRY; dx <= Tower.DRY; dx += Tower.DRY) {
            for (int dz = -Tower.DRY; dz <= Tower.DRY; dz += Tower.DRY) {
                if (lands.land(x + dx, z + dz) != Lands.Land.SLIPMARSH) return null;
                high = Math.max(high, lands.height(x + dx, z + dz));
            }
        }
        // On an island or in the shallows: never on a hill.
        if (high > Lands.SLIP + 3) return null;
        return new BlockPos(x, Math.max(lands.height(x, z), Lands.SLIP - 1), z);
    }

    /** The nearest place for a tower to this spot, within so many squares, or null. */
    public static BlockPos nearest(Lands lands, int x, int z, int squares) {
        BlockPos best = null;
        int cx = Math.floorDiv(x, CELL), cz = Math.floorDiv(z, CELL);
        for (int i = cx - squares; i <= cx + squares; i++) {
            for (int j = cz - squares; j <= cz + squares; j++) {
                BlockPos s = site(lands, i, j);
                if (s != null && (best == null || s.distToCenterSqr(x, s.getY(), z) < best.distToCenterSqr(x, best.getY(), z))) best = s;
            }
        }
        return best;
    }

    static void tick(ServerLevel level, LegionSave save, long now) {
        if (now % 40 == 11 && level.getChunkSource().getGenerator() instanceof UnderGenerator g && g.lands() != null) {
            for (ServerPlayer p : level.players()) find(level, save, g.lands(), p.blockPosition(), now);
        }
        // With the King broken the fire of every tower goes out, and nobody marches from one again.
        boolean ended = Legionary.out.test(level);
        for (Tower t : save.towers) {
            if (!t.built()) {
                if (near(level, t.at, NEAR) && build(level, t, PACE)) save.setDirty();
            } else if (now % 20 == 5 && near(level, t.at, WAKE) && Ground.loaded(level, t.at.getX(), t.at.getZ())) {
                if (ended && !t.out()) quench(level, save, t, now);
                watch(level, save, t, now);
            }
            if (now % 100 == 37 && !ended && !t.out() && now >= (t.marched < 0 ? t.found + MARCH_FIRST : t.marched + MARCH_EVERY) && march(level, t, now)) save.setDirty();
        }
    }

    private static boolean near(ServerLevel level, BlockPos at, int reach) {
        for (ServerPlayer p : level.players()) if (!p.isSpectator() && p.blockPosition().closerThan(at, reach)) return true;
        return false;
    }

    private static void find(ServerLevel level, LegionSave save, Lands lands, BlockPos by, long now) {
        int cx = Math.floorDiv(by.getX(), CELL), cz = Math.floorDiv(by.getZ(), CELL);
        for (int i = cx - 1; i <= cx + 1; i++) {
            for (int j = cz - 1; j <= cz + 1; j++) {
                BlockPos s = site(lands, i, j);
                if (s == null || !s.closerThan(by, KNOWN) || save.towers.stream().anyMatch(t -> t.at.equals(s))) continue;
                // The Legion does not build in a town, and a town that grew there first keeps its place.
                if (Clayfolk.towns().nearest(s.getX(), s.getZ(), 80) != null) continue;
                save.towers.add(new Tower(s, now));
                save.setDirty();
            }
        }
    }

    /** Starts a tower here, whatever the map says. For commands and tests. */
    public static Tower found(ServerLevel level, BlockPos at) {
        LegionSave save = Forts.save(level);
        Tower t = new Tower(at, level.getGameTime());
        save.towers.add(t);
        save.setDirty();
        return t;
    }

    /** Puts up all of a tower at once. For commands and tests: the land must be loaded. */
    public static void raise(ServerLevel level, Tower t) {
        while (!t.built()) if (!build(level, t, Tower.COLUMNS)) throw new IllegalStateException("the land under the tower at " + t.at + " is not loaded");
        Forts.save(level).setDirty();
    }

    static boolean build(ServerLevel level, Tower t, int most) {
        int did = 0;
        while (did < most && t.columns < Tower.COLUMNS) {
            int[] c = Tower.column(t.columns);
            if (!Ground.loaded(level, t.at.getX() + c[0], t.at.getZ() + c[1])) return did > 0;
            if (Tower.tower(c[0], c[1])) raise(level, t, c[0], c[1]);
            else dry(level, t, c[0], c[1]);
            t.columns++;
            did++;
        }
        return did > 0;
    }

    private static void raise(ServerLevel level, Tower t, int lx, int lz) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        boolean ground = false;
        for (int dy = Tower.UP; dy >= -Tower.DOWN; dy--) {
            at.setWithOffset(t.at, lx, dy, lz);
            if (Placed.is(level, at)) continue;
            BlockState now = level.getBlockState(at), want = Tower.block(lx, dy, lz);
            if (want == null) {
                dry(level, at, now, dy, !ground);
                ground = true;
            } else if (dy < 0) {
                // Under the tower only what is not ground already is made good.
                if (now.isAir() || now.canBeReplaced() || !now.getFluidState().isEmpty()) level.setBlock(at, want, Block.UPDATE_CLIENTS);
            } else if (now != want) {
                level.setBlock(at, want, Block.UPDATE_CLIENTS);
            }
        }
    }

    /** One column of the ground round a tower: what grew there is gone, and the slip is dust down to the bottom. */
    private static void dry(ServerLevel level, Tower t, int lx, int lz) {
        // The edge of the dry ground is not a ruled line.
        double far = Math.sqrt(lx * lx + lz * lz), edge = Tower.DRY - 1.5 * unit(BlockPos.asLong(t.at.getX() + lx, 0, t.at.getZ() + lz) * 0x9E3779B97F4A7C15L);
        if (far > edge) return;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        boolean top = true;
        for (int dy = 6; dy >= -Tower.DOWN; dy--) {
            at.setWithOffset(t.at, lx, dy, lz);
            if (Placed.is(level, at)) {
                top = false;
                continue;
            }
            BlockState now = level.getBlockState(at);
            boolean open = now.isAir() || now.canBeReplaced() || !now.getFluidState().isEmpty() || now.getCollisionShape(level, at).isEmpty();
            if (!open) {
                // The first ground from above. Soft ground is dust now; anything else is left.
                if (top && soft(now)) level.setBlock(at, UnderContent.BONEDRY.defaultBlockState(), Block.UPDATE_CLIENTS);
                return;
            }
            dry(level, at, now, dy, top);
            if (dy <= 0) top = false;
        }
    }

    private static void dry(ServerLevel level, BlockPos at, BlockState now, int dy, boolean top) {
        if (dy > 0) {
            if (!now.isAir()) level.setBlock(at, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        } else {
            level.setBlock(at, (top ? UnderContent.BONEDRY : UnderContent.LEATHERHARD).defaultBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    private static boolean soft(BlockState s) {
        return s.is(net.minecraft.world.level.block.Blocks.MUD) || s.is(UnderContent.MARL) || s.is(UnderContent.CLAY_TURF) || s.is(net.minecraft.world.level.block.Blocks.CLAY);
    }

    /** Those who guard a tower and are about. Those it sent on a march do not count. */
    public static List<Legionary> guards(ServerLevel level, Tower t) {
        return level.getEntitiesOfClass(Legionary.class, new AABB(t.at).inflate(POST + 24, 32, POST + 24), l -> l.isAlive() && l.fort() == t.key() && l.city() < 0);
    }

    /** Looks at a tower somebody is near: whether its fire still burns, and whether it has its guards. */
    /** The fire of a tower goes out by itself. Nobody did it, so nobody is thanked for it. */
    private static void quench(ServerLevel level, LegionSave save, Tower t, long now) {
        if (t.burns(level)) {
            level.setBlock(t.fire(), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
            level.playSound(null, t.at, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 2, 0.6f);
        }
        t.out = now;
        save.setDirty();
    }

    private static void watch(ServerLevel level, LegionSave save, Tower t, long now) {
        lair(level, save, t, now);
        if (t.out()) return;
        if (!t.burns(level)) {
            t.out = now;
            save.setDirty();
            level.playSound(null, t.at, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 2, 0.6f);
            ServerPlayer by = (ServerPlayer) level.getNearestPlayer(t.at.getX() + 0.5, t.at.getY(), t.at.getZ() + 0.5, 24, false);
            if (by != null) {
                CoreView.Brief town = Clayfolk.towns().nearestAlive(t.at.getX(), t.at.getZ());
                if (town != null) Clayfolk.towns().deed(by, town.id(), "guard", PUT_OUT);
                by.sendOverlayMessage(Component.translatable("message.clayfolk.tower_out"));
            }
            return;
        }
        if (t.manned >= 0 && (now - t.manned < REFILL || near(level, t.at, 48) || !guards(level, t).isEmpty())) return;
        man(level, t);
        save.setDirty();
    }

    /**
     * The Unshaped rises by the first tower a player comes close to, and by that tower only from then on. If it is
     * lost some other way than by being beaten, it rises there again.
     */
    private static void lair(ServerLevel level, LegionSave save, Tower t, long now) {
        if (save.beaten || save.lair != 0 && save.lair != t.key() || save.risen >= 0 && now - save.risen < RISES_AGAIN) return;
        if (!near(level, t.at, RISES_AT) || !level.getEntitiesOfClass(Unshaped.class, new AABB(t.at).inflate(Unshaped.ROAMS + 56, 64, Unshaped.ROAMS + 56)).isEmpty()) return;
        rise(level, t);
    }

    /** Lets the Unshaped rise by a tower, out of the slip if there is some. */
    public static Unshaped rise(ServerLevel level, Tower t) {
        LegionSave save = Forts.save(level);
        Vec3 best = null;
        for (int i = 0; i < 16; i++) {
            double turn = i * Math.PI / 8 + level.getRandom().nextDouble();
            int x = t.at.getX() + (int) Math.round(Math.cos(turn) * RISES), z = t.at.getZ() + (int) Math.round(Math.sin(turn) * RISES);
            if (!Ground.loaded(level, x, z)) continue;
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            boolean slip = !level.getFluidState(new BlockPos(x, y - 1, z)).isEmpty();
            if (best == null || slip) best = new Vec3(x + 0.5, y, z + 0.5);
            if (slip && level.getNearestPlayer(x, y, z, 6, false) == null) break;
        }
        if (best == null) return null;
        Unshaped u = Unshaped.rise(level, best, t.at);
        if (u == null) return null;
        save.lair = t.key();
        save.risen = level.getGameTime();
        save.setDirty();
        for (ServerPlayer p : level.players()) if (p.blockPosition().closerThan(t.at, 64)) p.sendOverlayMessage(Component.translatable("message.clayfolk.unshaped"));
        return u;
    }

    /** The Unshaped is beaten, once and for all. Every town hears who did it. */
    static void unshapedFell(ServerLevel level, Unshaped u, ServerPlayer by) {
        LegionSave save = Forts.save(level);
        save.beaten = true;
        save.setDirty();
        if (by == null) return;
        Clayfolk.towns().thank(by, -1, BEAT);
        by.sendOverlayMessage(Component.translatable("message.clayfolk.unshaped_fell"));
    }

    public static boolean unshapedBeaten(ServerLevel level) {
        return Forts.save(level).beaten;
    }

    /** Gives a tower its guards. */
    public static void man(ServerLevel level, Tower t) {
        int have = guards(level, t).size();
        double[][] posts = {{5, 0}, {-4, 4}, {-3, -5}};
        for (int i = have; i < GUARDS; i++) {
            // On top of whatever is there: an island can stand higher than the tower's floor.
            int x = t.at.getX() + (int) posts[i][0], z = t.at.getZ() + (int) posts[i][1];
            Vec3 at = new Vec3(x + 0.5, Math.max(t.at.getY() + 1, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z)), z + 0.5);
            Legionary.make(level, at, level.getRandom().nextFloat() * 360, t.key(), t.at.above(), POST, false, false);
        }
        t.manned = level.getGameTime();
    }

    /**
     * Sends some of the Legion from a tower to the nearest town, if a player is in that town to see it. They come
     * out of nowhere just outside it, on the side the tower is. True if a march set out.
     */
    public static boolean march(ServerLevel level, Tower t, long now) {
        if (waits(level, t) != null) return false;
        Towns towns = Clayfolk.towns();
        Town town = towns.nearest(t.at.getX(), t.at.getZ(), MARCH_FAR);
        int reach = town.reach();
        List<ServerPlayer> there = new ArrayList<>();
        for (ServerPlayer p : level.players()) if (!p.isSpectator() && town.around(p.getX(), p.getZ(), reach + 24)) there.add(p);
        BlockPos from = outside(level, town, t.at, reach);
        for (int i = 0; i < PARTY; i++) {
            Vec3 at = new Vec3(from.getX() + 0.5 + (i % 3 - 1) * 1.5, from.getY(), from.getZ() + 0.5 + (i / 3) * 1.5);
            Legionary l = Legionary.make(level, at, 0, t.key(), town.hearth, reach + OUTSIDE + 16, false, false);
            if (l != null) l.march(town.city, town.hearth, from, now + MARCH_LASTS);
        }
        t.marched = now;
        level.playSound(null, from, SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 64, 0.7f);
        for (ServerPlayer p : there) p.sendOverlayMessage(Component.translatable("message.clayfolk.march"));
        return true;
    }

    /** What a tower waits for before it can send a march, in words, or null if one could set out now. */
    public static String waits(ServerLevel level, Tower t) {
        Towns towns = Clayfolk.towns();
        if (!towns.running() || towns.level() != level) return "the towns below are not running";
        Town town = towns.nearest(t.at.getX(), t.at.getZ(), MARCH_FAR);
        if (town == null) return "no town within " + MARCH_FAR + " blocks";
        if (towns.people(town.city).isEmpty()) return "nobody lives in the town";
        int reach = town.reach();
        boolean there = false;
        for (ServerPlayer p : level.players()) there |= !p.isSpectator() && town.around(p.getX(), p.getZ(), reach + 24);
        if (!there) return "no player is in the town";
        if (outside(level, town, t.at, reach) == null) return "no loaded ground outside the town, " + (reach + OUTSIDE) + " blocks from its fire";
        return null;
    }

    /** Where a march comes out: outside the town towards the tower, on loaded ground, with no player right there. */
    private static BlockPos outside(ServerLevel level, Town town, BlockPos tower, int reach) {
        double dx = tower.getX() - town.hearth.getX(), dz = tower.getZ() - town.hearth.getZ(), far = Math.max(1, Math.hypot(dx, dz));
        for (int out = reach + OUTSIDE; out >= reach + 6; out -= 5) {
            int x = town.hearth.getX() + (int) Math.round(dx / far * out), z = town.hearth.getZ() + (int) Math.round(dz / far * out);
            if (!Ground.loaded(level, x, z)) continue;
            BlockPos at = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
            if (level.getNearestPlayer(at.getX(), at.getY(), at.getZ(), 10, false) == null) return at;
        }
        return null;
    }

    /** One who led someone off was struck down. Whoever they led is free, goes home, and the town has them again. */
    static void rescued(ServerLevel level, Captive c, int city, BlockPos home, DamageSource source) {
        c.release(home);
        Clayfolk.towns().home(city);
        ServerPlayer by = source.getEntity() instanceof ServerPlayer p ? p
                : source.getEntity() instanceof SoldierMob ? (ServerPlayer) level.getNearestPlayer(c.getX(), c.getY(), c.getZ(), 24, false) : null;
        if (by == null) return;
        Clayfolk.towns().deed(by, city, "return", RESCUE);
        by.sendOverlayMessage(Component.translatable("message.clayfolk.rescued"));
    }
}

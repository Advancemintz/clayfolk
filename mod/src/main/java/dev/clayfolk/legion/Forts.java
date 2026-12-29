package dev.clayfolk.legion;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.city.Faction;
import dev.clayfolk.city.Ground;
import dev.clayfolk.city.Placed;
import dev.clayfolk.folk.CompanionItem;
import dev.clayfolk.folk.Rider;
import dev.clayfolk.under.Clays;
import dev.clayfolk.under.Lands;
import dev.clayfolk.under.UnderContent;
import dev.clayfolk.under.UnderGenerator;
import dev.clayfolk.under.boss.Bosses;
import dev.clayfolk.under.boss.BottleKiln;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The forts of the Legion. Where they stand follows from the seed alone: the Kilnlands are cut into squares, and
 * some squares have a fort. A fort is put up when a player comes near, as seeps and veins are above, and its
 * garrison and those it holds are born when it stands. It never takes the place of anything somebody placed.
 */
public final class Forts {
    /** The side of a square of the map that has one fort or none, and how many squares in a hundred have one. */
    public static final int CELL = 448, SHARE = 60;
    /** How near a player must be for a fort to be put up, and for its people to be born. */
    public static final int NEAR = 176, WAKE = 112;
    /** Columns of a fort put up in one tick. */
    static final int PACE = 24;
    /** Who a fort has: those who walk about, those who stand in their rows, and those in the pen. */
    public static final int GUARDS = 6, RANKS = 8, HELD = 4;
    /** Ticks after its captain fell until a fort has people again: three days. */
    public static final long REFILL = 72_000;
    /** How much a town thinks of freeing one of its own, and of breaking a fort, counted as gifts. */
    static final int THANKS = 2, BROKEN_THANKS = 4;

    private Forts() {}

    static LegionSave save(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(LegionSave.TYPE);
    }

    public static List<Fort> all(ServerLevel level) {
        return List.copyOf(save(level).forts);
    }

    private static double unit(long hash) {
        return (hash >>> 11) * 0x1.0p-53;
    }

    /**
     * Where the fort of a square of the map stands, or null if it has none. The ground must be Kilnlands under all of
     * it, and not too steep. {@code y} is the floor of the yard.
     */
    public static BlockPos site(Lands lands, int cx, int cz) {
        if (unit(lands.hash(0x1E61, cx, cz)) * 100 >= SHARE) return null;
        int room = CELL - 4 * Fort.REACH;
        int x = cx * CELL + 2 * Fort.REACH + (int) (unit(lands.hash(0x1E62, cx, cz)) * room);
        int z = cz * CELL + 2 * Fort.REACH + (int) (unit(lands.hash(0x1E63, cx, cz)) * room);
        int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE, sum = 0, n = 0;
        for (int dx = -Fort.REACH; dx <= Fort.REACH; dx += Fort.REACH) {
            for (int dz = -Fort.REACH; dz <= Fort.REACH; dz += Fort.REACH) {
                if (lands.land(x + dx, z + dz) != Lands.Land.KILNLANDS) return null;
                int h = lands.height(x + dx, z + dz);
                low = Math.min(low, h);
                high = Math.max(high, h);
                sum += h;
                n++;
            }
        }
        if (high - low > Fort.DOWN - 2) return null;
        return new BlockPos(x, Math.round((float) sum / n), z);
    }

    /** Which way the gate of a fort here looks: away from the Great Kiln, towards whoever comes. */
    public static int turns(Lands lands, BlockPos at) {
        int dx = at.getX() - lands.kilnX, dz = at.getZ() - lands.kilnZ;
        if (Math.abs(dz) >= Math.abs(dx)) return dz >= 0 ? 0 : 2;
        return dx >= 0 ? 3 : 1;
    }

    /** The nearest place for a fort to this spot, within so many squares, or null. */
    /** How far the Bottle Kiln goes from the middle of its fort, and what every town thinks of whoever puts it out. */
    public static final int KILN_HOME = 26, KILN_THANKS = 6;
    private static Lands kilnOf;
    private static BlockPos kilnAt;

    /**
     * The one fort of a world where the Bottle Kiln walks: the fort nearest the Great Kiln. Null in a world that has
     * no fort within 1,300 blocks of it.
     */
    public static synchronized BlockPos kilnFort(Lands lands) {
        if (kilnOf != lands) {
            kilnAt = nearest(lands, lands.kilnX, lands.kilnZ, 3);
            kilnOf = lands;
        }
        return kilnAt;
    }

    /** Whether the Bottle Kiln of this world has been put out for good. */
    public static boolean kilnOut(ServerLevel level) {
        return level.dimension() == UnderContent.UNDERCLAY && save(level).kilnOut;
    }

    /** What the Bottle Kiln spits: one of the Legion who belongs to no fort. */
    static net.minecraft.world.entity.Mob spat(ServerLevel level) {
        return Legionary.loose(level);
    }

    private static Lands lands(ServerLevel level) {
        return level.getChunkSource().getGenerator() instanceof UnderGenerator g ? g.lands() : null;
    }

    /** Puts the Bottle Kiln before the kiln of its fort, if this is that fort and it is neither out nor about. */
    private static void kiln(ServerLevel level, Fort f, float out) {
        Lands lands = lands(level);
        if (lands == null || save(level).kilnOut || !f.at.equals(kilnFort(lands))) return;
        if (!level.getEntitiesOfClass(BottleKiln.class, new AABB(f.at).inflate(96), LivingEntity::isAlive).isEmpty()) return;
        BottleKiln k = Bosses.BOTTLE_KILN.create(level, net.minecraft.world.entity.EntitySpawnReason.EVENT);
        if (k == null) return;
        Vec3 at = stand(f, 0, 9);
        k.snapTo(at.x, at.y, at.z, out, 0);
        k.setYBodyRot(out);
        k.setYHeadRot(out);
        k.setHomeTo(f.at.above(), KILN_HOME);
        level.addFreshEntity(k);
    }

    /** The Bottle Kiln fell. If it was the one of the world, by its fort, it is out for good: the pen opens, and every town hears of it. */
    private static boolean kilnFell(BottleKiln k, ServerPlayer by) {
        if (!(k.level() instanceof ServerLevel level) || level.dimension() != UnderContent.UNDERCLAY) return false;
        Lands lands = lands(level);
        BlockPos at = lands == null ? null : kilnFort(lands);
        LegionSave save = save(level);
        // One from an egg, somewhere else, is nobody's business.
        if (at == null || save.kilnOut || at.distSqr(k.blockPosition()) > 128 * 128) return true;
        save.kilnOut = true;
        save.setDirty();
        for (Fort f : save.forts) {
            if (f.at.equals(at)) for (Captive c : held(level, f)) free(level, f, c, by);
        }
        if (by != null) {
            Clayfolk.towns().thank(by, -1, KILN_THANKS);
            by.sendSystemMessage(Component.translatable("message.clayfolk.kiln_out"));
        }
        return true;
    }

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

    static void tick(ServerLevel level) {
        if (level.dimension() != UnderContent.UNDERCLAY || level.players().isEmpty()) return;
        LegionSave save = save(level);
        long now = level.getGameTime();
        Towers.tick(level, save, now);
        Monastery.tick(level, save, now);
        if (now % 40 == 7 && level.getChunkSource().getGenerator() instanceof UnderGenerator g && g.lands() != null) {
            for (ServerPlayer p : level.players()) find(level, save, g.lands(), p.blockPosition());
        }
        // With the King broken no fort is manned again, and whoever is still in a pen is let out of it.
        boolean out = Legionary.out.test(level);
        for (Fort f : save.forts) {
            if (!f.built()) {
                if (near(level, f, NEAR) && build(level, f, PACE)) save.setDirty();
                continue;
            }
            if (now % 20 != 3) continue;
            if (out) {
                if (near(level, f, WAKE)) for (Captive c : held(level, f)) free(level, f, c, null);
                continue;
            }
            if (f.broken() && now - f.broken >= REFILL && !near(level, f, NEAR)) {
                f.broken = -1;
                f.garrisoned = false;
                save.setDirty();
            }
            if (!near(level, f, WAKE)) continue;
            if (!f.garrisoned && !f.broken()) {
                man(level, f);
                save.setDirty();
            }
            gate(level, f);
        }
    }

    private static boolean near(ServerLevel level, Fort f, int reach) {
        for (ServerPlayer p : level.players()) if (!p.isSpectator() && p.blockPosition().closerThan(f.at, reach)) return true;
        return false;
    }

    private static void find(ServerLevel level, LegionSave save, Lands lands, BlockPos by) {
        int cx = Math.floorDiv(by.getX(), CELL), cz = Math.floorDiv(by.getZ(), CELL);
        for (int i = cx - 1; i <= cx + 1; i++) {
            for (int j = cz - 1; j <= cz + 1; j++) {
                BlockPos s = site(lands, i, j);
                if (s == null || !s.closerThan(by, NEAR) || save.forts.stream().anyMatch(f -> f.at.equals(s))) continue;
                save.forts.add(new Fort(s, turns(lands, s)));
                save.setDirty();
            }
        }
    }

    /** Starts a fort here, whatever the map says. For commands and tests. */
    public static Fort found(ServerLevel level, BlockPos at, int turns) {
        LegionSave save = save(level);
        Fort f = new Fort(at, turns);
        save.forts.add(f);
        save.setDirty();
        return f;
    }

    /** Puts up some more columns of a fort. True if anything was done. */
    static boolean build(ServerLevel level, Fort f, int most) {
        int did = 0;
        while (did < most && f.columns < Fort.COLUMNS) {
            int[] c = Fort.column(f.columns);
            BlockPos foot = f.world(c[0], 0, c[1]);
            // The land is there before the fort is: a fort does not hang at the edge of what is loaded.
            if (!Ground.loaded(level, foot.getX(), foot.getZ())) return did > 0;
            column(level, f, c[0], c[1]);
            f.columns++;
            did++;
        }
        if (did > 0 && f.built()) settle(level, f);
        return did > 0;
    }

    private static void column(ServerLevel level, Fort f, int lx, int lz) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int dy = -Fort.DOWN; dy <= Fort.UP; dy++) {
            at.set(f.world(lx, dy, lz));
            if (Placed.is(level, at)) continue;
            BlockState now = level.getBlockState(at), want = f.block(lx, dy, lz);
            if (want == null) {
                // Under the yard only holes are filled.
                if (now.isAir() || now.canBeReplaced() || !now.getFluidState().isEmpty()) level.setBlock(at, Fort.under(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            } else if (want != Fort.KEEP && now != want) {
                level.setBlock(at, want, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
        }
    }

    /** Lets bars and posts take the shape their neighbours give them, once everything stands. */
    private static void settle(ServerLevel level, Fort f) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int lx = -Fort.REACH; lx <= Fort.REACH; lx++) {
            for (int lz = -Fort.REACH; lz <= Fort.REACH; lz++) {
                for (int dy = 1; dy <= Fort.KILN; dy++) {
                    at.set(f.world(lx, dy, lz));
                    BlockState now = level.getBlockState(at);
                    if (now.isAir() || now.isCollisionShapeFullBlock(level, at) || Placed.is(level, at)) continue;
                    BlockState shaped = Block.updateFromNeighbourShapes(now, level, at);
                    if (shaped != now) level.setBlock(at, shaped, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                }
            }
        }
    }

    /** Puts up all of a fort at once. For commands and tests: the land must be loaded. */
    public static void raise(ServerLevel level, Fort f) {
        while (!f.built()) if (!build(level, f, Fort.COLUMNS)) throw new IllegalStateException("the land under the fort at " + f.at + " is not loaded");
        save(level).setDirty();
    }

    private static Vec3 stand(Fort f, double lx, double lz) {
        BlockPos a = f.world(0, 1, 0), b = f.world(1, 1, 0), c = f.world(0, 1, 1);
        // Turned as the fort is, and in the middle of a block.
        return new Vec3(a.getX() + 0.5 + lx * (b.getX() - a.getX()) + lz * (c.getX() - a.getX()), a.getY(), a.getZ() + 0.5 + lx * (b.getZ() - a.getZ()) + lz * (c.getZ() - a.getZ()));
    }

    /** Those of a fort who are about. */
    public static List<Legionary> garrison(ServerLevel level, Fort f) {
        return level.getEntitiesOfClass(Legionary.class, new AABB(f.at).inflate(Legionary.POST + 24, 48, Legionary.POST + 24), l -> l.isAlive() && l.fort() == f.key());
    }

    public static List<Captive> held(ServerLevel level, Fort f) {
        return level.getEntitiesOfClass(Captive.class, new AABB(f.at).inflate(Fort.REACH + 8, 24, Fort.REACH + 8), c -> c.isAlive() && c.fort() == f.key() && !c.free());
    }

    /** Fills a fort up with its people: whoever of them is still about is counted. */
    static void man(ServerLevel level, Fort f) {
        List<Legionary> have = garrison(level, f);
        // Towards the gate, as the fort is turned.
        float out = f.turns * 90f;
        long key = f.key();
        kiln(level, f, out);
        if (have.stream().noneMatch(Legionary::captain)) Legionary.make(level, stand(f, 0, 6), out, key, f.at.above(), true, false);
        long guards = have.stream().filter(l -> !l.captain() && !l.standing()).count(), ranks = have.stream().filter(Legionary::standing).count();
        double[][] posts = {{-3, 11}, {3, 11}, {-4, -9}, {4, -9}, {9, 6}, {-9, 9}};
        for (int i = (int) guards; i < GUARDS; i++) Legionary.make(level, stand(f, posts[i % posts.length][0], posts[i % posts.length][1]), out, key, f.at.above(), false, false);
        // Two rows of four, all looking at the kiln.
        for (int i = (int) ranks; i < RANKS; i++) {
            Legionary.make(level, stand(f, Fort.RANKS_X0 + 2 + (i / 4) * 2, -3 + (i % 4) * 2), out - 90, key, f.at.above(), false, true);
        }
        int there = held(level, f).size();
        for (int i = there; i < HELD; i++) {
            Captive.make(level, stand(f, Fort.PEN_X0 + 2 + i % 2 * 2, Fort.PEN_Z0 + 2 + i / 2 * 2), key, (int) Math.floorMod(key * 31 + f.freed + i * 7L, Faction.values().length));
        }
        f.held = HELD;
        f.garrisoned = true;
    }

    /** Whoever opens the gate of the pen frees all who are in it. */
    private static void gate(ServerLevel level, Fort f) {
        BlockState gate = level.getBlockState(f.penGate());
        boolean open = gate.getBlock() instanceof FenceGateBlock ? gate.getValue(FenceGateBlock.OPEN) : gate.isAir();
        if (!open) return;
        List<Captive> in = held(level, f);
        if (in.isEmpty()) return;
        ServerPlayer by = (ServerPlayer) level.getNearestPlayer(f.penGate().getX() + 0.5, f.penGate().getY(), f.penGate().getZ() + 0.5, 12, false);
        for (Captive c : in) free(level, f, c, by);
    }

    /** A player turned to someone in a pen. */
    static void free(Captive c, ServerPlayer by) {
        ServerLevel level = by.level();
        free(level, save(level).byKey(c.fort()), c, by);
    }

    private static void free(ServerLevel level, Fort f, Captive c, ServerPlayer by) {
        if (c.free()) return;
        c.release(f == null ? c.blockPosition().offset(24, 0, 24) : f.outside().offset(f.outside().subtract(f.at).multiply(3)));
        if (f != null) {
            f.freed++;
            save(level).setDirty();
            // Everyone in the yard knows at once.
            for (Legionary l : garrison(level, f)) l.wake();
        }
        if (by == null) return;
        Clayfolk.towns().thank(by, c.getFaction(), THANKS);
        by.sendOverlayMessage(Component.translatable("message.clayfolk.captive_freed", Component.translatable("color.minecraft." + Faction.of(c.getFaction()).dye.getName())));
        // One in three would rather come along than walk home. That one came willingly.
        if (level.getRandom().nextInt(3) == 0) {
            ItemStack friend = CompanionItem.stack(new Rider(Rider.nameFor(c.look()), c.getFaction(), -1, Rider.MAX_HEALTH));
            by.getInventory().placeItemBackInInventory(friend, net.minecraft.util.Prediction.SERVER_ONLY);
            level.playSound(null, c.blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.NEUTRAL, 0.6f, 1.4f);
            c.discard();
        } else {
            c.spawnAtLocation(level, new ItemStack(Clays.UMBER.ball, 2 + level.getRandom().nextInt(3)));
        }
    }

    /** Somebody of the Legion fell. If it was the captain of a fort, the fort is broken, and the towns hear of it. */
    public static boolean fell(LivingEntity fell, ServerPlayer by) {
        if (fell instanceof BottleKiln k) return kilnFell(k, by);
        if (!(fell instanceof Legionary l) || !(fell.level() instanceof ServerLevel level)) return false;
        // Whoever strikes down one who marched on a town stood guard for it.
        if (l.city() >= 0 && by != null) Clayfolk.towns().deed(by, l.city(), "guard", 1);
        Fort f = l.fort() == 0 ? null : save(level).byKey(l.fort());
        if (f == null || !l.captain() || f.broken()) return true;
        f.broken = level.getGameTime();
        save(level).setDirty();
        level.playSound(null, f.at, SoundEvents.DECORATED_POT_SHATTER.value(), SoundSource.HOSTILE, 2, 0.5f);
        if (by != null) {
            Clayfolk.towns().thank(by, -1, BROKEN_THANKS);
            by.sendOverlayMessage(Component.translatable("message.clayfolk.fort_broken"));
        }
        return true;
    }
}

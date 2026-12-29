package dev.clayfolk.city;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/**
 * What is special about walls that cross the open country: they keep away from what players built,
 * have a gate wherever any friend walks, and crumble once nobody looks after them. Which cities they
 * join is up to the core.
 */
final class GreatWall {
    /** Blocks between a long wall and what a player built. */
    static final int AWAY = 5;
    /** How far a leg may wander off its line. */
    private static final int WIDE = 48;
    /** Ticks after which weather has been at a column of an abandoned wall once, on average. */
    static final int WEATHER = 3 * 24_000;
    /** A wall that ought to be in sight this near a player, but which the core does not know, is given up. */
    private static final int KNOWN = 96;

    private long last = -1;

    // ---- Where it goes ----

    /** Columns near a leg that are too close to what somebody built. */
    static LongSet built(ServerLevel level, Vec3 from, Vec3 to) {
        LongSet out = new LongOpenHashSet();
        int x0 = (int) Math.min(from.x, to.x) - WIDE, x1 = (int) Math.max(from.x, to.x) + WIDE, z0 = (int) Math.min(from.z, to.z) - WIDE, z1 = (int) Math.max(from.z, to.z) + WIDE;
        for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) {
            for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) {
                for (long k : Placed.columns(level, cx, cz)) {
                    int x = (int) (k >> 32), z = (int) k;
                    for (int dx = -AWAY; dx <= AWAY; dx++) for (int dz = -AWAY; dz <= AWAY; dz++) out.add(Wall.key(x + dx, z + dz));
                }
            }
        }
        return out;
    }

    /** Land that is the server's own, or nobody's. */
    static boolean forbidden(ServerLevel level, int x, int z) {
        if (!level.getWorldBorder().isWithinBounds(new BlockPos(x, 0, z))) return true;
        int keep = level.getServer() instanceof DedicatedServer d ? d.spawnProtectionRadius() : 0;
        BlockPos spawn = level.getRespawnData().pos();
        return keep > 0 && Math.max(Math.abs(x - spawn.getX()), Math.abs(z - spawn.getZ())) <= keep + 1;
    }

    /** Whether people of any friendly city walk here, whatever their colour. */
    static boolean crossed(Cities cities, int owner, Wall.Column c) {
        return crossed(cities.sites(), s -> cities.friends(s.city, owner), c);
    }

    static boolean crossed(Iterable<Site> sites, Predicate<Site> friend, Wall.Column c) {
        double x = c.pos().getX() + 0.5, z = c.pos().getZ() + 0.5;
        for (Site s : sites) {
            if (s.ruin || s.distanceTo(x, z) > 300 || !friend.test(s)) continue;
            for (Route r : s.routes.values()) if (r.passes(x, z)) return true;
        }
        return false;
    }

    // ---- When nobody looks after it ----

    /** Whether its city has no use for it any more: gone, moved, or no longer a friend of whom it was meant for. */
    static boolean abandoned(ServerLevel level, LongWall w, CoreView view) {
        List<CoreView.Brief> all = view.all();
        CoreView.Brief b = w.owner() < all.size() ? all.get(w.owner()) : null;
        if (b == null || !b.alive() || b.x() != w.line.get(2) || b.z() != w.line.get(3)) return true;
        // The core tells about every wall near a player.
        return view.longWalls().stream().noneMatch(o -> LongWall.line(o).equals(w.line))
                && w.stretches.stream().anyMatch(s -> level.players().stream().anyMatch(p -> Math.hypot(p.getX() - s.from.getX(), p.getZ() - s.from.getZ()) < KNOWN));
    }

    /** Whether there is somebody to build this. The core remembers the walls of cities that are gone. */
    static boolean wanted(CoreView view, CoreView.LongWall w) {
        return w.city() >= view.all().size() || view.all().get(w.city()).alive();
    }

    /** Abandoned walls near players lose a little now and then, from the top. */
    void weather(ServerLevel level, List<LongWall> built, long now) {
        long since = last < 0 || now < last ? 0 : Math.min(now - last, 200);
        last = now;
        if (since > 0) for (LongWall w : built) if (w.left) wear(level, w, (int) since, level.getRandom());
    }

    /** The same for one wall, for so many ticks. */
    static void wear(ServerLevel level, LongWall w, int ticks, RandomSource random) {
        for (LongWall.Stretch s : w.stretches) {
            for (Wall.Column c : new ArrayList<>(s.wall)) {
                if (random.nextInt(WEATHER) >= ticks || !Ground.loaded(level, c.pos().getX(), c.pos().getZ())) continue;
                // Whoever built on it may keep it.
                if (theirs(level, c)) continue;
                Wall.crumble(level, Wall.GREAT, c, random);
                Wall.settle(level, Wall.GREAT, c);
                if (Wall.gone(level, Wall.GREAT, c)) s.wall.remove(c);
            }
        }
    }

    private static boolean theirs(ServerLevel level, Wall.Column c) {
        for (int up = 0; up < 4; up++) if (Placed.is(level, c.pos().above(up))) return true;
        return false;
    }
}

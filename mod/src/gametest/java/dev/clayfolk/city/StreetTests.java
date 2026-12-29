package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;

/** How people get about in a city. Nothing here needs the world or the core. */
public final class StreetTests {
    static final BlockPos FIRE = new BlockPos(1000, 64, -500);
    static final long DAWN = 24_000 * 50;

    /** A town with a ring of houses, a street to each door, and one still going up. */
    static Site town(int houses) {
        Site s = WallTests.site(FIRE);
        for (int i = 0; i < houses; i++) {
            double a = Math.PI * 2 * i / Math.min(houses, 9), r = i < 9 ? 9 : 17;
            int turns = Math.abs(Math.cos(a)) > 0.7 ? Math.cos(a) > 0 ? 1 : 3 : Math.sin(a) > 0 ? 2 : 0;
            BlockPos at = FIRE.offset((int) Math.round(Math.cos(a) * r) - 1, 0, (int) Math.round(Math.sin(a) * r) - 1);
            Site.Building b = new Site.Building("hut", at, turns, Blueprint.get("hut").parts().size());
            if (s.buildings.stream().anyMatch(o -> o.corner.closerThan(at, 5))) continue;
            s.buildings.add(b);
        }
        for (Site.Building b : s.buildings) {
            Lane l = new Streets(List.of(), List.of(), Streets.of(s).houses).lane(Vec3.atBottomCenterOf(FIRE), b.door().at());
            List<BlockPos> way = new ArrayList<>();
            for (double d = l.length(); d > 2; d -= 0.5) {
                BlockPos p = BlockPos.containing(l.spot(d, 0, false));
                if (way.isEmpty() || !way.getLast().equals(p)) way.add(p);
            }
            s.streets.add(new Road(b.corner, way, 2));
        }
        return s;
    }

    static Scene scene(Site s, Streets map, long hiddenFrom, long hiddenUntil) {
        List<Scene.Door> doors = s.buildings.stream().map(Site.Building::door).toList();
        List<Vec3> pit = new ArrayList<>();
        for (int i = 0; i <= 30; i++) pit.add(Vec3.atBottomCenterOf(FIRE.offset(i * 2, 0, i / 2)));
        Vec3 work = s.buildings.get(3).door().at();
        return new Scene(1, 0, 2, FIRE, hiddenFrom, hiddenUntil, false, work, work, List.of(new Scene.Home(FIRE, Scene.Home.HERE, doors)), Map.of(0, new Route(pit, true, true)), null, 0, 0, Around.NOTHING, null, List.of()).on(map);
    }

    static double jump(Scene.Pose a, Scene.Pose b) {
        return Math.hypot(a.x() - b.x(), a.z() - b.z());
    }

    /** Whether someone who is at home everywhere else is in a house. Doors are just outside. */
    static boolean inside(Streets map, Scene.Pose p) {
        return map.houses.stream().anyMatch(h -> h.covers(p.x(), p.z(), -0.05));
    }

    @GameTest
    public void aMapSurvivesTheWire(GameTestHelper test) {
        Site s = town(16);
        s.streets.add(new Road(FIRE, List.of(FIRE, FIRE.offset(1, 3, 0), FIRE.offset(1, -1, 2), FIRE.offset(9, 0, 0), FIRE.offset(9, 0, -1)), 1));
        Streets map = Streets.of(s);
        byte[] body = map.write();
        Clayfolk.LOG.info("The map of a town with {} houses takes {} bytes", s.buildings.size(), body.length);
        test.assertTrue(Streets.read(body).same(map) && !map.empty(), "changed on the way");
        test.assertTrue(Streets.read(Streets.none().write()).same(Streets.none()), "something out of nothing");
        test.assertTrue(body.length < 40 * s.buildings.size() + 100, body.length + " bytes");
        test.succeed();
    }

    /** All day and all night, whatever they do: no leaps, not through houses, and not through the fire. */
    @GameTest(maxTicks = 100)
    public void nobodyLeapsOrWalksThroughHouses(GameTestHelper test) {
        Site s = town(16);
        Streets map = Streets.of(s);
        everyDay(test, map, scene(s, map, 0, 0), scene(s, Streets.read(map.write()), 0, 0));
        test.succeed();
    }

    /** {@code there} is the same on a client. */
    static void everyDay(GameTestHelper test, Streets map, Scene here, Scene there) {
        everyDay(test, map, here, there, 0.95);
    }

    /** What some of them did. */
    private record Days(int slept, int strolled, int turned, int street, int steps) {
        Days and(Days o) {
            return new Days(slept + o.slept, strolled + o.strolled, turned + o.turned, street + o.street, steps + o.steps);
        }
    }

    /**
     * {@code paved} is how much of their way has to be on a street. The people are shared out over all processors, as
     * this is most of the work of some tests.
     */
    static void everyDay(GameTestHelper test, Streets map, Scene here, Scene there, double paved) {
        int parts = 4;
        byte[] body = map.write();
        Days all = java.util.stream.IntStream.range(0, parts).parallel().mapToObj(k -> {
            Streets own = Streets.read(body);
            return days(test, own, own(here, own), own(there, Streets.read(body)), k, parts);
        }).reduce(new Days(0, 0, 0, 0, 0), Days::and);
        Clayfolk.LOG.info("People in town: {} ticks asleep, {} out on a walk, {} turns, {} of {} steps on a street", all.slept, all.strolled, all.turned, all.street, all.steps);
        test.assertTrue(all.slept > 10_000 && all.strolled > 1000 && all.turned > 200, "too little happened: " + all);
        test.assertTrue(all.street > all.steps * paved, "off the streets: " + all.street + " of " + all.steps);
    }

    /** Maps and walls remember ways as they are asked for, so everyone who looks at the same time needs their own. */
    private static Scene own(Scene c, Streets map) {
        return new Scene(c.city(), c.faction(), c.stage(), c.center(), c.hiddenFrom(), c.hiddenUntil(), c.raining(), c.work(), c.wall(), c.homes(), c.routes(), c.marchFrom(), c.marchStart(), c.marchEnd(),
                new Around(c.around().rounds, c.around().lines), c.detour(), c.bigs(), c.buckets(), c.mine(), c.works(), map);
    }

    private static Days days(GameTestHelper test, Streets map, Scene here, Scene there, int first, int each) {
        int[] jobs = {Soldier.REST, Soldier.DIG, Soldier.HAUL, Soldier.BUILD, Soldier.SCOUT};
        int slept = 0, strolled = 0, turned = 0, street = 0, steps = 0;
        java.util.Set<Long> paved = new java.util.HashSet<>();
        for (List<BlockPos> w : map.ways) for (BlockPos b : w) paved.add(Wall.key(b.getX(), b.getZ()));
        for (int i = first; i < 100; i += each) {
            Scene.Pose last = null, before = null;
            long from = DAWN - 9000, until = 0;
            for (int k = 0; k < 14; k++, from = until) {
                int job = from >= DAWN - 12_000 && from < DAWN ? Soldier.REST : jobs[(i + k) % jobs.length];
                until = job == Soldier.REST ? from < DAWN ? DAWN + 1 + i * 12 : from + 1200 : from + (job == Soldier.BUILD ? 600 : 3000);
                Soldier it = new Soldier(i, 1, job, job == Soldier.BUILD ? -1 : 0, job == Soldier.SCOUT ? 200 : 64, from, until);
                for (long now = from; now < until; now += 1) {
                    if (job == Soldier.REST && from < DAWN && now > from + 1000 && now < DAWN - 1500) continue;
                    Scene.Pose p = here.pose(it, now);
                    if (now % 50 == 0) test.assertTrue(p.equals(there.pose(it, now)), "a client sees " + there.pose(it, now) + " and not " + p);
                    boolean out = p.act() != Scene.Act.HIDDEN;
                    if (!out) slept++;
                    // 200 blocks out and back in 3000 ticks is fast.
                    double most = job == Soldier.SCOUT ? 0.25 : 0.4;
                    if (last != null && out && last.act() != Scene.Act.HIDDEN) {
                        double d = jump(p, last);
                        test.assertTrue(d < most, i + " leapt " + d + " in job " + job + " after " + (now - from) + " of " + (until - from) + ", from " + last + " to " + p);
                        // They face the way they go before they start.
                        if (d > 0.02 && now > from + 3 && before != null && jump(last, before) < 1e-6 && !Float.isNaN(last.face())) {
                            float went = Lane.yaw(p.x() - last.x(), p.z() - last.z());
                            if (Math.abs(net.minecraft.util.Mth.wrapDegrees(went - last.face())) < 50) turned++;
                            else turned -= 5;
                        }
                    }
                    before = last;
                    last = p;
                    if (!out) continue;
                    double off = Math.hypot(p.x() - FIRE.getX() - 0.5, p.z() - FIRE.getZ() - 0.5);
                    test.assertTrue(off > 0.8, i + " is in the fire, in job " + job + ": " + p);
                    if (off < 26) test.assertTrue(!inside(map, p), i + " is in a house, in job " + job + " after " + (now - from) + ": " + p);
                    if (job == Soldier.REST && off > 6) strolled++;
                    if (p.act() == Scene.Act.WALK && job != Soldier.SCOUT && job != Soldier.DIG && job != Soldier.HAUL && off > 5 && (job != Soldier.BUILD || Math.hypot(p.x() - here.work().x, p.z() - here.work().z) > 5)) { // builders go around the house
                        steps++;
                        if (beside(paved, p)) street++;
                    }
                }
            }
        }
        return new Days(slept, strolled, turned, street, steps);
    }

    /** Whether there is a street at most a block away. */
    private static boolean beside(java.util.Set<Long> paved, Scene.Pose p) {
        int x = (int) Math.floor(p.x()), z = (int) Math.floor(p.z());
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
            if (Math.hypot(x + dx + 0.5 - p.x(), z + dz + 0.5 - p.z()) < 1.1 && paved.contains(Wall.key(x + dx, z + dz))) return true;
        }
        return false;
    }

    /** Those who stand somewhere have room, and those who meet pass each other. */
    @GameTest(maxTicks = 100)
    public void everyoneHasRoom(GameTestHelper test) {
        Site s = town(16);
        Streets map = Streets.of(s);
        Scene scene = scene(s, map, 0, 0);
        int stood = 0, close = 0;
        for (long now = DAWN + 1000; now < DAWN + 9000; now += 500) {
            List<Scene.Pose> all = new ArrayList<>();
            for (int i = 0; i < 90; i++) {
                int job = i * 7 % 90 < 30 ? Soldier.DIG : Soldier.REST;
                long from = DAWN + 100 + i * 7, each = job == Soldier.DIG ? 2800 : 1200;
                from += (now - from) / each * each;
                Scene.Pose p = scene.pose(new Soldier(i, 1, job, 0, 64, from, from + each), now);
                if (p.act() == Scene.Act.IDLE || p.act() == Scene.Act.DIG) all.add(p);
            }
            for (int a = 0; a < all.size(); a++) {
                stood++;
                for (int b = 0; b < a; b++) if (jump(all.get(a), all.get(b)) < 0.24) close++;
            }
        }
        Clayfolk.LOG.info("Of {} who stood somewhere, {} were too close to another", stood, close);
        test.assertTrue(stood > 300 && close * 100 <= stood * 3, close + " of " + stood + " stand in each other");
        Lane l = map.lane(Vec3.atBottomCenterOf(FIRE), s.buildings.get(2).door().at());
        for (double d = 2; d < l.length(); d += 0.5) {
            Vec3 out = l.spot(d, Lane.ASIDE, false), back = l.spot(d, Lane.ASIDE, true), mid = l.spot(d, 0, false);
            test.assertTrue(!map.blocked(out.x, out.z) && !map.blocked(back.x, back.z), "pushed into a house at " + d);
            if (out.distanceTo(mid) > 0.3 && back.distanceTo(mid) > 0.3) test.assertTrue(out.distanceTo(back) > 0.5, "they bump into each other at " + d);
        }
        test.succeed();
    }

    /** When danger comes they run along the streets to their doors, not all at once, and nobody is left outside. */
    @GameTest
    public void everyoneRunsHome(GameTestHelper test) {
        Site s = town(16);
        Streets map = Streets.of(s);
        long alarm = DAWN + 3000;
        Scene scene = scene(s, map, alarm, alarm + 2000);
        int ran = 0;
        for (int i = 0; i < 100; i++) {
            Soldier it = new Soldier(i, 1, i % 4 == 0 ? Soldier.BUILD : Soldier.REST, -1, 8, alarm - 300, alarm + 900);
            Scene.Pose last = scene.pose(it, alarm - 1);
            for (long now = alarm; now < alarm + 125; now++) {
                Scene.Pose p = scene.pose(it, now);
                if (p.act() == Scene.Act.HIDDEN) break;
                test.assertTrue(jump(p, last) < 0.9, i + " leapt " + jump(p, last) + " after " + (now - alarm));
                test.assertTrue(!inside(map, p), i + " runs through a house: " + p);
                if (jump(p, last) > 0.05) ran++;
                last = p;
            }
            test.assertTrue(scene.pose(it, alarm + 125).act() == Scene.Act.HIDDEN, i + " is still outside");
        }
        test.assertTrue(ran > 1000, "nobody ran");
        test.succeed();
    }

    /** What it costs to know where 400 people are, every tick. */
    @GameTest
    public void fourHundredAreQuickToFind(GameTestHelper test) {
        Scene scene = scene(town(16), Streets.of(town(16)), 0, 0);
        List<Soldier> all = new ArrayList<>();
        int[] jobs = {Soldier.REST, Soldier.DIG, Soldier.HAUL, Soldier.BUILD, Soldier.REST};
        for (int i = 0; i < 400; i++) all.add(new Soldier(i, 1, jobs[i % 5], jobs[i % 5] == Soldier.BUILD ? -1 : 0, 64, DAWN + i, DAWN + i + 2400));
        long worst = 0;
        for (int round = 0; round < 6; round++) {
            long t = System.nanoTime();
            for (int now = 0; now < 200; now++) for (Soldier it : all) scene.pose(it, DAWN + 500 + round * 200 + now);
            worst = (System.nanoTime() - t) / 200_000;
        }
        Clayfolk.LOG.info("Finding 400 people takes {} us a tick", worst);
        test.assertTrue(worst < 5000, worst + " us");
        test.succeed();
    }
}

package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;

/** What people do at work and in their free time. Nothing here needs the world or the core. */
public final class LifeTests {
    private static final long DAWN = StreetTests.DAWN;

    /** The usual town with a store, a pond and two guards. */
    private static Works works(Site s, long wetFrom, long wetUntil) {
        Vec3 fire = Vec3.atBottomCenterOf(StreetTests.FIRE);
        return new Works(s.buildings.get(1).door().at(), fire.add(5.3, 0, 13), List.of(new Streets.Nook(fire.add(24, 0, 3), -90), new Streets.Nook(fire.add(24, 0, 1), -90)), Map.of(0, 3), List.of(), List.of(), null, null, wetFrom, wetUntil);
    }

    private static Scene scene(Site s, Streets map, long wetFrom, long wetUntil) {
        return StreetTests.scene(s, map, 0, 0).with(works(s, wetFrom, wetUntil));
    }

    private static double off(Scene.Pose p, Vec3 at) {
        return Math.hypot(p.x() - at.x, p.z() - at.z);
    }

    @GameTest
    public void whatTheyKnowSurvivesTheWire(GameTestHelper test) {
        Site s = StreetTests.town(16);
        for (Works w : List.of(Works.NONE, works(s, 5, Works.WET))) {
            FriendlyByteBuf b = new FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
            w.write(b);
            Works back = Works.read(b);
            test.assertTrue(back.toString().equals(w.toString()), back + " was " + w);
        }
        int[] high = {Works.high(0), Works.high(1), Works.high(32), Works.high(64), Works.high(1 << 20)};
        test.assertTrue(java.util.Arrays.equals(high, new int[] {0, 1, 2, 3, Works.HIGHEST}), java.util.Arrays.toString(high));
        test.succeed();
    }

    @GameTest(maxTicks = 100)
    public void nobodyLeapsAtWorkOrPlay(GameTestHelper test) {
        Site s = StreetTests.town(16);
        Streets map = Streets.of(s);
        StreetTests.everyDay(test, map, scene(s, map, 0, 0), scene(s, Streets.read(map.write()), 0, 0));
        test.succeed();
    }

    /** Clay goes from the pit to the heap, from there to the store, and bricks from the store to the house. */
    @GameTest
    public void workCanBeFollowed(GameTestHelper test) {
        Site s = StreetTests.town(16);
        Streets map = Streets.of(s);
        Scene c = scene(s, map, 0, 0);
        Vec3 heap = Works.heap(c.routes().get(0)), store = c.works().store();
        for (int i = 0; i < 40; i++) {
            int[] seen = new int[6];
            Soldier dig = new Soldier(i, 1, Soldier.DIG, 0, 64, DAWN, DAWN + 3000), haul = new Soldier(i, 1, Soldier.HAUL, 0, 64, DAWN, DAWN + 3000), build = new Soldier(i, 1, Soldier.BUILD, -1, 0, DAWN, DAWN + 2000);
            Scene.Pose last = null;
            for (long now = DAWN; now < DAWN + 3000; now++) {
                Scene.Pose d = c.pose(dig, now), h = c.pose(haul, now), b = c.pose(build, now);
                if (d.act() == Scene.Act.LIFT && off(d, heap) < 0.5) seen[0]++;
                if (h.act() == Scene.Act.LIFT && off(h, heap) < 1.2) seen[1]++;
                if (h.act() == Scene.Act.LIFT && off(h, store) < 1.2 && seen[1] > 0) seen[2]++;
                // From when they have it until they put it down.
                if (seen[1] > 0 && seen[2] == 0) test.assertTrue(h.carry() == Scene.Carry.CLAY, i + " lost the clay: " + h);
                if (b.act() == Scene.Act.LIFT && off(b, store) < 1.2 && b.carry() == Scene.Carry.BRICK) seen[3]++;
                if (b.act() == Scene.Act.LAY && seen[3] > 0) seen[4]++;
                if (last != null && last.act() == Scene.Act.LAY && b.act() != Scene.Act.LAY) seen[5]++;
                last = b;
            }
            test.assertTrue(seen[0] >= Life.LIFT * 2 && seen[1] == Life.LIFT && seen[2] == Life.LIFT, i + " at the pit: " + java.util.Arrays.toString(seen));
            test.assertTrue(seen[3] >= Life.LIFT && seen[4] > 300 && seen[5] >= 1, i + " at the house: " + java.util.Arrays.toString(seen));
        }
        test.succeed();
    }

    /** Morning, midday and evening look different, and most of those who talk have someone to talk to. */
    @GameTest
    public void theDayHasItsHours(GameTestHelper test) {
        Site s = StreetTests.town(16);
        Scene c = scene(s, Streets.of(s), 0, 0);
        List<Map<Scene.Act, Integer>> all = new ArrayList<>();
        int talks = 0, alone = 0;
        for (int[] hours : new int[][] {{800, 3600}, {4400, 8000}, {9200, 11_600}}) {
            Map<Scene.Act, Integer> seen = new EnumMap<>(Scene.Act.class);
            for (long now = DAWN + hours[0]; now < DAWN + hours[1]; now += 100) {
                List<Scene.Pose> talkers = new ArrayList<>();
                for (int i = 0; i < 100; i++) {
                    Scene.Pose p = c.pose(new Soldier(i, 1, Soldier.REST, -1, 0, DAWN - 9000, DAWN + 40_000), now);
                    seen.merge(p.act(), 1, Integer::sum);
                    if (p.act() == Scene.Act.TALK) talkers.add(p);
                }
                for (Scene.Pose p : talkers) {
                    talks++;
                    if (talkers.stream().noneMatch(o -> o != p && StreetTests.jump(o, p) < 1.3)) alone++;
                }
            }
            all.add(seen);
        }
        Clayfolk.LOG.info("What they do in the morning, at midday and in the evening: {}. {} of {} talk to nobody", all, alone, talks);
        test.assertTrue(all.get(0).getOrDefault(Scene.Act.SWEEP, 0) > 50 && !all.get(1).containsKey(Scene.Act.SWEEP) && !all.get(2).containsKey(Scene.Act.SWEEP), "sweeping: " + all);
        test.assertTrue(all.get(2).getOrDefault(Scene.Act.SIT, 0) > 600 && !all.get(0).containsKey(Scene.Act.SIT) && !all.get(1).containsKey(Scene.Act.SIT), "sitting: " + all);
        for (var seen : all) test.assertTrue(seen.getOrDefault(Scene.Act.TALK, 0) > 100 && seen.getOrDefault(Scene.Act.GUARD, 0) > 30, "talking or on guard: " + all);
        test.assertTrue(alone * 4 < talks, alone + " of " + talks + " talk to nobody");
        test.assertTrue(c.stalls().size() == 2, c.stalls().size() + " stalls");
        test.succeed();
    }

    /** Whenever it begins and ends, they go in without a leap, stay in while it lasts and come out again. */
    @GameTest(maxTicks = 100)
    public void nobodyIsOutInTheRain(GameTestHelper test) {
        // Shared out over all processors, each with a town of its own.
        int[] all = java.util.stream.IntStream.range(0, 24).parallel().mapToObj(k -> rain(test, k)).reduce(new int[2], (a, b) -> new int[] {a[0] + b[0], a[1] + b[1]});
        test.assertTrue(all[0] > 10_000 && all[1] > 10_000, all[0] + " in and " + all[1] + " out");
        test.succeed();
    }

    private static int[] rain(GameTestHelper test, int k) {
        Site s = StreetTests.town(16);
        Streets map = Streets.of(s);
        int indoors = 0, out = 0;
        long wet = DAWN - 3000 + k * 1100, dry = wet + 600 + k * 617 % 9000, end = DAWN + 60_000;
        Scene before = scene(s, map, wet, Works.WET), after = scene(s, map, wet, dry);
        for (int i = 0; i < 25; i++) {
            Soldier it = new Soldier(i + k, 1, Soldier.REST, -1, 0, i % 3 == 0 ? wet - 500 : DAWN - 9000, i % 5 == 0 ? dry + 4000 + i * 50 : end);
            boolean guard = it.hash(6) % 5 == 0;
            Scene.Pose last = null;
            for (long now = wet - 20; now < Math.min(it.until(), dry + 6000); now++) {
                // While it rains nobody knows when it will stop.
                Scene.Pose p = now < wet ? after.pose(it, now) : now < dry ? before.pose(it, now) : after.pose(it, now);
                boolean shown = p.act() != Scene.Act.HIDDEN;
                if (last != null && shown && last.act() != Scene.Act.HIDDEN) {
                    test.assertTrue(StreetTests.jump(p, last) < 0.6, i + " leapt at " + Math.floorMod(now, 24_000) + " from " + last + " to " + p + ", " + (now - wet) + " after it began and " + (now - dry) + " after it stopped, " + (now - it.since()) + " of " + (it.until() - it.since()));
                }
                if (now == dry) test.assertTrue(p.act() == before.pose(it, now).act(), i + " changed at once when it stopped: " + before.pose(it, now) + " to " + p);
                last = p;
                if (guard) continue;
                if (now > wet + 200 && now < dry) {
                    test.assertTrue(!shown, i + " is out in the rain after " + (now - wet) + ": " + p);
                    indoors++;
                }
                if (now > dry + 700 && shown) out++;
            }
        }
        return new int[] {indoors, out};
    }

    @GameTest
    public void fourHundredAreStillQuickToFind(GameTestHelper test) {
        Site s = StreetTests.town(16);
        Scene c = scene(s, Streets.of(s), 0, 0);
        List<Soldier> all = new ArrayList<>();
        int[] jobs = {Soldier.REST, Soldier.DIG, Soldier.HAUL, Soldier.BUILD, Soldier.REST};
        for (int i = 0; i < 400; i++) all.add(new Soldier(i, 1, jobs[i % 5], jobs[i % 5] == Soldier.BUILD ? -1 : 0, 64, DAWN + i, DAWN + i + 2400));
        long took = 0;
        for (int round = 0; round < 6; round++) {
            long t = System.nanoTime();
            for (int now = 0; now < 200; now++) for (Soldier it : all) c.pose(it, DAWN + 500 + round * 200 + now);
            took = (System.nanoTime() - t) / 200_000;
        }
        Clayfolk.LOG.info("Finding 400 people who are busy takes {} us a tick", took);
        test.assertTrue(took < 5000, took + " us");
        test.succeed();
    }
}

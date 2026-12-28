package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.net.Packets;
import dev.clayfolk.test.Steps;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** Envoys walking between rivals, as the game sees them. What comes of it is tested in the core. */
public final class EnvoyTests {
    private static final long WALK = 1000, STAY = 600;

    private static Trip trip(int answer, boolean back, Map<Integer, Route> ways) {
        return new Trip(Trip.What.ENVOYS, 3, 1, 6, 5000, WALK, STAY, answer, back, new Vec3(10, 0, 20), new Vec3(110, 0, 20), 4, ways, Cargo.NONE, List.of(7L, 8L));
    }

    @GameTest
    public void theyGoThereAndBack(GameTestHelper test) {
        for (boolean back : new boolean[] {false, true}) {
            Trip t = trip(-1, back, Map.of());
            double home = back ? 110 : 10, away = back ? 10 : 110;
            test.assertTrue(t.pose(0, 4999) == null && t.pose(0, 5001 + 2 * WALK + STAY) == null, "on show before or after");
            near(test, t.pose(0, 5000).x(), home, 3, "start");
            near(test, t.pose(0, 5000 + WALK / 2).x(), 60, 0.1, "half way");
            near(test, t.pose(0, 5000 + WALK + 10).x(), away, 3, "there");
            near(test, t.pose(0, 5000 + WALK * 3 / 2 + STAY).x(), 60, 0.1, "half way home");
            near(test, t.pose(0, 5000 + 2 * WALK + STAY).x(), home, 3, "home");
            // One behind the other on the way, and side by side while they talk.
            Scene.Pose a = t.pose(0, 5400), b = t.pose(1, 5400);
            near(test, Math.abs(a.x() - b.x()), 0.9, 0.01, "apart");
            test.assertTrue(Math.abs(b.x() - home) < Math.abs(a.x() - home) && a.act() == Scene.Act.WALK, "the second leads");
            a = t.pose(0, 6100);
            b = t.pose(1, 6100);
            test.assertTrue(a.act() == Scene.Act.IDLE && Math.abs(a.z() - b.z()) > 0.5, "not side by side");
            // Nobody jumps: a tick is a tenth of a block here.
            for (long now = 5000; now < 5000 + 2 * WALK + STAY; now++) near(test, t.pose(1, now).x(), t.pose(1, now + 1).x(), 0.2, "a jump at " + now);
        }
        test.assertTrue(trip(1, false, Map.of()).pose(0, 7000).carry() == Scene.Carry.FLAG && trip(1, false, Map.of()).pose(1, 7000).carry() == Scene.Carry.NONE && trip(0, false, Map.of()).pose(0, 7000).carry() == Scene.Carry.NONE, "wrong flag");
        // Where a leg is known they keep to it.
        Trip t = trip(1, true, Map.of(1, new Route(List.of(new Vec3(35, 70, 20), new Vec3(47, 71, 29), new Vec3(60, 72, 20)), true, true)));
        Trip read = Trip.read(Trip.write(List.of(t))).getFirst();
        Scene.Pose bent = read.pose(0, 5000 + WALK * 5 / 8);
        test.assertTrue(bent.z() > 26 && bent.y() > 70 && bent.equals(t.pose(0, 5000 + WALK * 5 / 8)), "off the path: " + bent);
        test.assertTrue(read.party().equals(t.party()) && read.answer() == 1 && read.city() == 3 && read.faction() == 1, "changed on the way: " + read);
        test.succeed();
    }

    /** They set out from a real city, are found a way, and can be killed far from home. */
    @GameTest(maxTicks = 1600, skyAccess = true)
    public void theySetOutAndCanBeStopped(GameTestHelper test) {
        Cities cities = Clayfolk.cities();
        if (Clayfolk.status() == null) {
            test.succeed();
            return;
        }
        test.assertTrue(Language.getInstance().has("message.clayfolk.envoys"), "no words for envoys");
        ServerPlayer p = Steps.survivor(test);
        Steps.visit(test, p);
        int[] from = {-1, 0};
        boolean[] asked = {false};
        test.onEachTick(() -> {
            p.setHealth(p.getMaxHealth());
            var camp = cities.nearestCamp(p.getX(), p.getZ(), 1000);
            if (!asked[0] && camp != null) {
                // Other tests need this camp too, and it is too small to spare anyone.
                cities.join(cities.cityAt(camp), 8);
                asked[0] = cities.envoys(p);
            }
            if (from[1] == 0) return;
            for (var e : cities.envoys().entrySet()) {
                Trip t = e.getValue();
                if (t.city() != from[0] || t.what() != Trip.What.ENVOYS) continue;
                p.teleportTo(e.getKey().x + 1, e.getKey().y, e.getKey().z);
                for (long who : t.party()) cities.touch(p, new Packets.Touch(t.city(), (int) (who >> 32), (int) who, true));
            }
        });
        test.succeedWhen(() -> {
            if (from[0] < 0) {
                var seen = cities.envoys().values().stream().filter(t -> t.what() == Trip.What.ENVOYS && !t.ways().isEmpty()).findFirst().orElse(null);
                test.assertTrue(seen != null, "nobody has set out on a known way: " + cities.describe());
                CoreView view = cities.seen();
                CoreView.Envoys e = view.envoys().stream().filter(x -> x.city() == seen.city() && x.what() == Trip.What.ENVOYS).findFirst().orElseThrow();
                test.assertTrue(seen.party().size() == 2 && view.all().get(e.to()).faction() != seen.faction(), "strange envoys " + e);
                var c = view.cities().get(e.city());
                test.assertTrue(c == null || c.soldiers().stream().filter(s -> s.job() == Soldier.ENVOY).count() == 2, "not counted at home");
                from[0] = seen.city();
                from[1] = 1;
            }
            test.assertTrue(cities.envoys().values().stream().noneMatch(t -> t.city() == from[0] && t.what() == Trip.What.ENVOYS), "still walking");
            Steps.leave(p); // nobody can lay a street under their feet
        });
    }

    private static void near(GameTestHelper test, double is, double want, double slack, String what) {
        test.assertTrue(Math.abs(is - want) <= slack, what + ": " + is + " instead of " + want);
    }
}

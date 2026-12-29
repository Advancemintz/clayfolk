package dev.clayfolk.city;

import com.google.gson.JsonParser;
import dev.clayfolk.Clayfolk;
import dev.clayfolk.test.Steps;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.LongStream;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** Allies, and the soldiers they send, as the game sees them. What comes of it is tested in the core. */
public final class AllianceTests {
    private static Trip trip(int people, boolean back) {
        return new Trip(Trip.What.AID, 3, 1, 6, 5000, 1000, 2000, -1, back, new Vec3(10, 0, 20), new Vec3(110, 0, 20), 4, Map.of(), Cargo.NONE, LongStream.range(0, people).boxed().toList());
    }

    /** Twelve of them fit by a fire without standing on each other. */
    @GameTest
    public void helpersStandInRows(GameTestHelper test) {
        for (boolean back : new boolean[] {false, true}) {
            Trip t = Trip.read(Trip.write(List.of(trip(12, back)))).getFirst();
            test.assertTrue(t.what() == Trip.What.AID && t.party().size() == 12, "changed on the way: " + t);
            double fire = back ? 10 : 110;
            for (int a = 0; a < 12; a++) {
                Scene.Pose p = t.pose(a, 7000);
                test.assertTrue(p.act() == Scene.Act.IDLE && Math.abs(p.x() - fire) > 1.5 && Math.abs(p.x() - fire) < 6 && Math.abs(p.z() - 20) < 3, a + " stands at " + p);
                test.assertTrue(p.carry() == (a == 0 ? Scene.Carry.FLAG : Scene.Carry.SWORD), a + " carries " + p.carry());
                for (int b = 0; b < a; b++) {
                    Scene.Pose o = t.pose(b, 7000);
                    test.assertTrue(Math.hypot(p.x() - o.x(), p.z() - o.z()) > 0.9, a + " stands on " + b);
                }
            }
        }
        test.succeed();
    }

    @GameTest(maxTicks = 1600, skyAccess = true)
    public void anAllySendsSoldiers(GameTestHelper test) {
        Cities cities = Clayfolk.cities();
        if (Clayfolk.status() == null) {
            test.succeed();
            return;
        }
        for (String m : List.of("message.clayfolk.allied", "message.clayfolk.alliance_over", "message.clayfolk.rescue", "message.clayfolk.helped", "screen.clayfolk.ally", "screen.clayfolk.allies", "chronicle.clayfolk.allied")) {
            test.assertTrue(Language.getInstance().has(m), "no words for " + m);
        }
        ServerPlayer p = Steps.survivor(test);
        Steps.visit(test, p);
        boolean[] asked = {false};
        Set<Integer> seen = new HashSet<>();
        test.onEachTick(() -> {
            p.setHealth(p.getMaxHealth());
            if (!asked[0] && cities.nearestCamp(p.getX(), p.getZ(), 1000) != null) asked[0] = cities.help(p);
            // Other tests keep the same cities busy, so ask the same ally again until somebody sets out.
            if (asked[0] && test.getTick() % 100 == 0 && cities.trips().stream().noneMatch(x -> x.what() == Trip.What.AID)) {
                cities.seen().truces().stream().filter(CoreView.Truce::ally).findFirst().ifPresent(t -> {
                    boolean a = test.getTick() % 200 == 0;
                    com.google.gson.JsonObject o = new com.google.gson.JsonObject();
                    o.addProperty("act", "rescue");
                    o.addProperty("from", a ? t.a() : t.b());
                    o.addProperty("to", a ? t.b() : t.a());
                    cities.send(o);
                });
            }
            // Go and look at them, wherever they are.
            cities.seen().truces().stream().filter(CoreView.Truce::ally).forEach(t -> {
                seen.add(t.a());
                seen.add(t.b());
            });
            if (asked[0]) seen.stream().map(cities::whereabouts).skip(test.getTick() / 100 % Math.max(1, seen.size())).findFirst().ifPresent(at -> p.teleportTo(at.getX() + 6, 120, at.getZ() + 6));
        });
        test.succeedWhen(() -> {
            test.assertTrue(asked[0], "nobody to ask for help");
            CoreView view = cities.seen();
            CoreView.Truce t = view.truces().stream().filter(CoreView.Truce::ally).findFirst().orElse(null);
            test.assertTrue(t != null, "no alliance yet");
            Trip on = cities.trips().stream().filter(x -> x.what() == Trip.What.AID).findFirst().orElse(null);
            test.assertTrue(on != null, "nobody comes: " + cities.describe());
            test.assertTrue(t.between(on.city(), on.about()) && on.party().size() > 1, "strange help " + on);
            int here = cities.site(t.a()) != null ? t.a() : t.b(), there = here == t.a() ? t.b() : t.a();
            test.assertTrue(cities.allies(here).size() == 1 && !cities.truces(here).contains(cities.allies(here).getFirst()), "both an ally and not");
            test.assertTrue(cities.describe().contains("allied with " + cities.allies(here).getFirst()), cities.describe());
            var home = view.cities().get(on.city());
            test.assertTrue(home == null || home.soldiers().stream().filter(s -> s.job() == Soldier.AID).count() == on.party().size(), "not counted at home");
            for (String kind : List.of("allied", "alliance_over")) tell(cities, "{\"kind\":\"" + kind + "\",\"city\":" + here + ",\"with\":" + there + "}");
            tell(cities, "{\"kind\":\"rescue\",\"city\":" + here + ",\"to\":" + there + ",\"against\":0,\"people\":5}");
            tell(cities, "{\"kind\":\"helped\",\"city\":" + here + ",\"from\":" + there + ",\"people\":5}");
            Steps.leave(p);
        });
    }

    private static void tell(Cities cities, String news) {
        cities.tell(JsonParser.parseString(news).getAsJsonObject());
    }
}

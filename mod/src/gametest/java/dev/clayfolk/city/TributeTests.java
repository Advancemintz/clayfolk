package dev.clayfolk.city;

import com.google.gson.JsonParser;
import com.google.gson.stream.JsonReader;
import dev.clayfolk.Clayfolk;
import dev.clayfolk.test.Steps;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** Envoys who bring clay for peace, as the game sees them. What comes of it is tested in the core. */
public final class TributeTests {
    private static Trip trip(int answer, int clay) {
        return new Trip(Trip.What.ENVOYS, 3, 1, 6, 5000, 1000, 2000, answer, false, new Vec3(10, 0, 20), new Vec3(110, 0, 20), 4, Map.of(), new Cargo(Cargo.Good.CLAY, clay), List.of(1L, 2L));
    }

    /** The flag in front and the clay behind, and back with whatever was not taken. */
    @GameTest
    public void theSecondEnvoyCarriesTheClay(GameTestHelper test) {
        carries(test, trip(-1, 128), 5500, Scene.Carry.FLAG, Scene.Carry.LOAD);
        carries(test, trip(1, 0), 8500, Scene.Carry.FLAG, Scene.Carry.NONE);
        carries(test, trip(0, 128), 8500, Scene.Carry.NONE, Scene.Carry.LOAD);
        carries(test, trip(-1, 0), 5500, Scene.Carry.FLAG, Scene.Carry.NONE);
        test.succeed();
    }

    private static void carries(GameTestHelper test, Trip sent, long now, Scene.Carry first, Scene.Carry second) {
        Trip t = Trip.read(Trip.write(List.of(sent))).getFirst();
        test.assertTrue(t.pose(0, now).carry() == first && t.pose(1, now).carry() == second, "carrying " + t.pose(0, now).carry() + " and " + t.pose(1, now).carry());
    }

    /** The second one would take the place of the first, wherever that is shown. */
    @GameTest
    public void noTextIsThereTwice(GameTestHelper test) throws IOException {
        Set<String> had = new HashSet<>();
        try (JsonReader in = new JsonReader(new InputStreamReader(Clayfolk.class.getResourceAsStream("/assets/clayfolk/lang/en_us.json"), StandardCharsets.UTF_8))) {
            in.beginObject();
            while (in.hasNext()) {
                String key = in.nextName();
                test.assertTrue(had.add(key), key + " is there twice");
                in.nextString();
            }
        }
        test.assertTrue(had.size() > 100, "only " + had.size() + " texts");
        test.succeed();
    }

    @GameTest(maxTicks = 1600, skyAccess = true)
    public void aCampOffersClay(GameTestHelper test) {
        Cities cities = Clayfolk.cities();
        if (Clayfolk.status() == null) {
            test.succeed();
            return;
        }
        for (String m : List.of("message.clayfolk.buys_peace", "message.clayfolk.paid", "chronicle.clayfolk.paid")) test.assertTrue(Language.getInstance().has(m), "no words for " + m);
        ServerPlayer p = Steps.survivor(test);
        // Not the camp other tests visit. Once they have stopped its envoys, it sends no others for days.
        CoreView.Brief[] us = {null};
        test.onEachTick(() -> {
            p.setHealth(p.getMaxHealth());
            if (us[0] == null) {
                BlockPos busy = cities.nearestCity(0, 0);
                if (busy == null) return;
                us[0] = cities.seen().all().stream().filter(b -> b.alive() && !cities.whereabouts(b.id()).closerThan(busy.atY(0), 100)).findFirst().orElse(null);
                if (us[0] == null) return;
                cities.join(us[0].id(), 8); // too small to spare anyone
            }
            BlockPos there = cities.whereabouts(us[0].id());
            p.teleportTo(there.getX() + 8, p.getY(), there.getZ() + 8);
            if (test.getTick() % 100 == 0) cities.seen().all().stream().filter(b -> b.alive() && !b.friend(us[0])).findFirst().ifPresent(b -> cities.offer(us[0].id(), b.id()));
        });
        test.succeedWhen(() -> {
            Trip t = us[0] == null ? null : cities.trips().stream().filter(x -> x.city() == us[0].id() && x.what() == Trip.What.ENVOYS && !x.load().empty()).findFirst().orElse(null);
            test.assertTrue(t != null, "nobody brings clay: " + cities.describe());
            test.assertTrue(t.load().good() == Cargo.Good.CLAY && t.load().count() % 64 == 0, "a strange load " + t.load());
            tell(cities, "{\"kind\":\"offer\",\"city\":" + t.city() + ",\"to\":" + t.about() + ",\"pieces\":128}");
            tell(cities, "{\"kind\":\"paid\",\"city\":" + t.city() + ",\"from\":" + t.about() + ",\"pieces\":128}");
            Steps.leave(p);
        });
    }

    private static void tell(Cities cities, String news) {
        cities.tell(JsonParser.parseString(news).getAsJsonObject());
    }
}

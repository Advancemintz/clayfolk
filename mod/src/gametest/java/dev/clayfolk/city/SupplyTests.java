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

/** Supply caravans, as the game shows them. What they do is tested in the core. */
public final class SupplyTests {
    private static Trip trip(int about, int answer, Cargo load, int people) {
        List<Long> party = new java.util.ArrayList<>();
        for (long i = 0; i < people; i++) party.add(i << 32);
        Trip t = new Trip(Trip.What.SUPPLY, 3, 1, about, 1000, 2000, 300, answer, false, new Vec3(0, 0, 0), new Vec3(200, 0, 0), 5, Map.of(), load, party);
        return Trip.read(Trip.write(List.of(t))).getFirst();
    }

    private static Scene.Carry has(Trip t, int who) {
        return t.pose(who, t.answer() < 0 ? 2000 : 4000).carry();
    }

    @GameTest
    public void theyCarryWhatTheyShould(GameTestHelper test) {
        Cargo wood = new Cargo(Cargo.Good.WOOD, 64);
        test.assertTrue(has(trip(3, -1, wood, 4), 0) == Scene.Carry.LOAD && has(trip(3, -1, wood, 4), 3) == Scene.Carry.SWORD, "no guard behind the load");
        test.assertTrue(has(trip(3, -1, wood, 2), 1) == Scene.Carry.LOAD, "two are too few for a guard");
        test.assertTrue(has(trip(3, -1, Cargo.NONE, 2), 0) == Scene.Carry.TOOL && has(trip(3, 1, Cargo.NONE, 2), 0) == Scene.Carry.NONE, "nothing to carry");
        test.assertTrue(has(trip(5, -1, Cargo.NONE, 2), 0) == Scene.Carry.SWORD, "help without swords");
        for (String s : List.of("aid", "aid.people", "aided")) test.assertTrue(Language.getInstance().has("message.clayfolk." + s), "no words for " + s);
        test.succeed();
    }

    /** The command, the core and the game together: one goes to an outpost, and everyone in it can be hit. */
    @GameTest(maxTicks = 2400, skyAccess = true)
    public void oneSetsOut(GameTestHelper test) {
        Cities cities = Clayfolk.cities();
        if (Clayfolk.status() == null) {
            test.succeed();
            return;
        }
        ServerPlayer p = Steps.survivor(test);
        Steps.visit(test, p);
        int[] city = {-1};
        long[] seen = {0, 0};
        test.onEachTick(() -> {
            p.setHealth(p.getMaxHealth());
            var camp = cities.nearestCamp(p.getX(), p.getZ(), 1000);
            if (city[0] < 0) {
                if (camp == null) return;
                city[0] = cities.cityAt(camp);
                cities.join(city[0], 12); // too small to spare anyone
                cities.outpost(p.getX(), p.getZ(), Cargo.Good.STONE);
            }
            if (seen[0] == 0 && test.getTick() % 40 == 0 && cities.seen().outposts().stream().anyMatch(o -> o.city() == city[0] && o.open())) cities.supply(p.getX(), p.getZ());
            for (var e : cities.envoys().entrySet()) {
                Trip t = e.getValue();
                if (t.city() != city[0] || t.what() != Trip.What.SUPPLY) continue;
                if (seen[0] == 0) seen[1] = t.party().size();
                seen[0] = Math.max(seen[0], t.left());
                p.teleportTo(e.getKey().x + 1, e.getKey().y, e.getKey().z);
                for (long who : t.party()) cities.touch(p, new Packets.Touch(t.city(), (int) (who >> 32), (int) who, true));
            }
        });
        test.succeedWhen(() -> {
            test.assertTrue(seen[1] >= 2, "nobody has set out: " + cities.seen().outposts() + cities.describe());
            test.assertTrue(cities.trips().stream().noneMatch(t -> t.city() == city[0] && t.what() == Trip.What.SUPPLY && t.left() == seen[0]), "still walking");
            Steps.leave(p);
        });
    }
}

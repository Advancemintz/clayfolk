package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.world.phys.Vec3;

/** Supply caravans, as the game sees them. Who goes and what comes of it is tested in the core. */
public final class SupplyTests {
    private static Trip trip(int to, Cargo load) {
        return new Trip(Trip.What.SUPPLY, 3, 1, to, 5000, 1000, 400, -1, false, new Vec3(10, 0, 20), new Vec3(110, 0, 20), 4, Map.of(), load, List.of(7L, 8L, 9L));
    }

    @GameTest
    public void everyoneCarriesSomeOfIt(GameTestHelper test) {
        for (Cargo.Good g : List.of(Cargo.Good.CLAY, Cargo.Good.STONE, Cargo.Good.WOOD)) {
            Trip t = trip(3, new Cargo(g, 192)), read = Trip.read(Trip.write(List.of(t))).getFirst();
            test.assertTrue(read.what() == Trip.What.SUPPLY && read.load().equals(t.load()) && read.party().equals(t.party()), "changed on the way: " + read);
            for (int who = 0; who < 3; who++) test.assertTrue(read.pose(who, 5500).carry() == Scene.Carry.LOAD, "nothing on their heads");
        }
        test.assertTrue(trip(6, Cargo.NONE).pose(0, 5500).carry() == Scene.Carry.NONE, "a load out of nowhere");
        // Back the way they came, having been there.
        Trip t = trip(3, Cargo.NONE);
        test.assertTrue(t.pose(0, 5900).x() > 90 && t.pose(0, 5000 + 1000 + 400 + 900).x() < 30, "they do not come home");
        for (String s : List.of("supplied", "gift", "relief", "outpost.card.supplied")) test.assertTrue(Language.getInstance().has("message.clayfolk." + s), "no words for " + s);
        test.succeed();
    }

    /**
     * Whether a real caravan of this city goes to this outpost of its own, and asks for one now and then until it
     * does. Used by {@link OutpostTests}, as all the tests share one camp, and it has only so many people.
     */
    static boolean setsOut(GameTestHelper test, int city, CoreView.Outpost post) {
        Cities cities = Clayfolk.cities();
        if (test.getTick() % 40 == 0) cities.supply(cities.site(city).center.getX(), cities.site(city).center.getZ());
        Vec3 end = cities.place(post.x(), post.z());
        for (Trip t : cities.trips()) {
            Vec3 to = t.back() ? t.a() : t.b();
            if (t.what() != Trip.What.SUPPLY || t.city() != city || Math.hypot(to.x - end.x, to.z - end.z) > 60) continue;
            test.assertTrue(t.about() == city && t.party().size() >= 2, "a strange caravan " + t);
            var c = cities.seen().cities().get(city);
            test.assertTrue(c == null || c.soldiers().stream().filter(s -> s.job() == Soldier.SUPPLY).count() >= t.party().size(), "not counted at home");
            return true;
        }
        return false;
    }
}

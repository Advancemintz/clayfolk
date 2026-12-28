package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.net.Packets;
import dev.clayfolk.test.Steps;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Caravans and robbers, as the game sees them. What comes of them is tested in the core. */
public final class TradeTests {
    private static Trip trip(Trip.What what, int answer, Cargo load) {
        return new Trip(what, 3, 1, 6, 5000, 1000, 400, answer, false, new Vec3(10, 0, 20), new Vec3(110, 0, 20), 4, Map.of(), load, List.of(7L, 8L, 9L));
    }

    @GameTest
    public void theyShowWhatTheyCarry(GameTestHelper test) {
        Cargo wood = new Cargo(Cargo.Good.WOOD, 1536);
        for (Trip t : List.of(trip(Trip.What.CARAVAN, 1, wood), trip(Trip.What.ROBBERS, -1, Cargo.NONE), trip(Trip.What.ENVOYS, -1, Cargo.NONE))) {
            Trip read = Trip.read(Trip.write(List.of(t))).getFirst();
            test.assertTrue(read.what() == t.what() && read.load().equals(t.load()) && read.about() == 6 && read.party().equals(t.party()), "changed on the way: " + read);
        }
        test.assertTrue(has(trip(Trip.What.CARAVAN, 1, wood), 0) == Scene.Carry.LOAD && has(trip(Trip.What.CARAVAN, 1, wood), 2) == Scene.Carry.LOAD, "nothing on their heads");
        test.assertTrue(has(trip(Trip.What.CARAVAN, 1, Cargo.NONE), 0) == Scene.Carry.NONE, "a load out of nowhere");
        test.assertTrue(has(trip(Trip.What.ROBBERS, -1, Cargo.NONE), 1) == Scene.Carry.SWORD, "robbers without swords");
        test.assertTrue(has(trip(Trip.What.ROBBERS, 1, wood), 0) == Scene.Carry.SWORD && has(trip(Trip.What.ROBBERS, 1, wood), 1) == Scene.Carry.LOAD, "nobody has the loot");
        for (Cargo.Good g : Cargo.Good.values()) {
            test.assertTrue(Language.getInstance().has("good.clayfolk." + g.name().toLowerCase(java.util.Locale.ROOT)), "no word for " + g);
        }
        for (String s : List.of("caravan", "traded", "robbed", "held_off")) test.assertTrue(Language.getInstance().has("message.clayfolk." + s), "no words for " + s);
        // What they drop never comes to more than there was, whatever it is.
        for (Cargo.Good g : Cargo.Good.values()) {
            for (int n = 0; n < 700; n += 7) {
                Cargo left = new Cargo(g, n);
                int items = 0, balls = 0;
                for (int people = 3; people > 0; people--) {
                    Cargo part = left.part(people);
                    for (ItemStack i : part.items()) if (i.is(Items.CLAY_BALL)) balls += i.getCount(); else items += i.getCount();
                    left = new Cargo(g, left.count() - part.count());
                }
                test.assertTrue(left.empty() && items * g.each + balls * 16 <= n, n + " " + g + " became " + items + " and " + balls);
            }
        }
        test.succeed();
    }

    private static Scene.Carry has(Trip t, int who) {
        return t.pose(who, 5500).carry();
    }

    /** A real caravan sets out, and drops all its clay when it is killed on the road. */
    @GameTest(maxTicks = 1600, skyAccess = true)
    public void aCaravanDropsItsLoad(GameTestHelper test) {
        Cities cities = Clayfolk.cities();
        if (Clayfolk.status() == null) {
            test.succeed();
            return;
        }
        ServerPlayer p = Steps.survivor(test);
        Steps.visit(test, p);
        int[] from = {-1};
        boolean[] asked = {false};
        Set<ItemEntity> dropped = new HashSet<>();
        test.onEachTick(() -> {
            p.setHealth(p.getMaxHealth());
            var camp = cities.nearestCamp(p.getX(), p.getZ(), 1000);
            if (!asked[0] && camp != null) {
                cities.join(cities.cityAt(camp), 12); // nobody leaves with a load from fewer than 15
                asked[0] = cities.caravan(p);
            }
            if (from[0] < 0) return;
            for (var e : cities.envoys().entrySet()) {
                Trip t = e.getValue();
                if (t.city() != from[0] || t.what() != Trip.What.CARAVAN) continue;
                p.teleportTo(e.getKey().x + 1, e.getKey().y, e.getKey().z);
                for (long who : t.party()) cities.touch(p, new Packets.Touch(t.city(), (int) (who >> 32), (int) who, true));
                dropped.addAll(p.level().getEntitiesOfClass(ItemEntity.class, new AABB(e.getKey(), e.getKey()).inflate(6), i -> i.getItem().is(Items.CLAY)));
            }
        });
        test.succeedWhen(() -> {
            if (from[0] < 0) {
                Trip t = cities.trips().stream().filter(x -> x.what() == Trip.What.CARAVAN && x.answer() < 0).findFirst().orElse(null);
                test.assertTrue(t != null, "no caravan has set out: " + cities.describe());
                test.assertTrue(t.party().size() == 3 && t.load().equals(new Cargo(Cargo.Good.CLAY, 192)), "a strange caravan " + t);
                var c = cities.seen().cities().get(t.city());
                test.assertTrue(c == null || c.soldiers().stream().filter(s -> s.job() == Soldier.TRADE).count() == 3, "not counted at home");
                from[0] = t.city();
                // Robbers walk between a city and nowhere in particular.
                test.assertTrue(cities.site(-1) == null && cities.pass(t.a(), -1, t.city()) != null, "no way for robbers");
            }
            test.assertTrue(cities.trips().stream().noneMatch(t -> t.city() == from[0] && t.what() == Trip.What.CARAVAN), "still walking");
            int clay = dropped.stream().mapToInt(i -> i.getItem().getCount()).sum();
            test.assertTrue(clay == 3, "dropped " + clay + " blocks of clay");
            Steps.leave(p);
        });
    }
}

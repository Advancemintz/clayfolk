package dev.clayfolk.test;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.city.Scene;
import dev.clayfolk.city.Trip;
import dev.clayfolk.client.ClientFolk;
import dev.clayfolk.folk.SoldierMob;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/** Watches a caravan go to market with clay, and come home with something else. */
public final class TradeClientTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext game) {
        if (!Play.wanted(getClass())) return;
        try (TestSingleplayerContext world = game.worldBuilder().create()) {
            game.getInput().resizeWindow(1600, 900);
            var server = world.getServer();
            server.runCommand("time set 1000");
            Play.awaitCamps(game, server);
            server.runCommand("execute as @p run clayfolk goto");
            server.runCommand("gamemode spectator @a");
            for (int i = 0; server.computeOnServer(s -> Clayfolk.cities().places().isEmpty()); i++) {
                if (i > 200) throw new AssertionError("no camp: " + server.computeOnServer(s -> Clayfolk.cities().describe()));
                game.waitTicks(5);
            }
            server.runCommand("clayfolk skip 6"); // a new camp cannot spare anyone
            game.waitTicks(20);
            // Only those who go. More people at the other end would build with what they are to pay with.
            server.runOnServer(s -> Clayfolk.cities().join(Clayfolk.cities().places().getFirst().city, 25));
            BlockPos camp = server.computeOnServer(s -> Clayfolk.cities().places().getFirst().center);
            server.runCommand("execute as @p at @s run clayfolk caravan");
            await(game, world, Trip.What.CARAVAN, "caravan-out");
            Trip t = trip(world, Trip.What.CARAVAN);
            watch(game, world, Trip.What.CARAVAN, "caravan-out", 0);
            watch(game, world, Trip.What.CARAVAN, "caravan-home", t.walk() + t.stay() + (long) (t.walk() * 0.3));
            Trip home = trip(world, Trip.What.CARAVAN);
            if (home.answer() != 1 || home.load().good() == t.load().good()) throw new AssertionError("came home with " + home.load());
            server.runOnServer(s -> Clayfolk.cities().skipTo(t.left() + 2 * t.walk() + t.stay() + 200));

            // The next one is not so lucky, or has to fight for it.
            server.runOnServer(s -> {
                int first = Clayfolk.cities().places().getFirst().city;
                Clayfolk.cities().seen().all().stream().filter(b -> b.alive() && b.id() != first).forEach(b -> Clayfolk.cities().join(b.id(), 25));
            });
            server.runCommand("tp @a " + camp.getX() + " 90 " + camp.getZ());
            game.waitTicks(20);
            server.runCommand("execute as @p at @s run clayfolk caravan");
            await(game, world, Trip.What.CARAVAN, "second caravan");
            server.runCommand("execute as @p at @s run clayfolk robbers");
            game.waitTicks(10);
            // They set out from the nearest rival's city. Nobody hears of them from further away.
            BlockPos lair = server.computeOnServer(s -> {
                var c = Clayfolk.cities();
                var me = c.seen().all().get(c.places().getFirst().city);
                var rival = c.seen().all().stream().filter(b -> b.alive() && !b.friend(me))
                        .min(java.util.Comparator.comparing((dev.clayfolk.city.CoreView.Brief b) -> b.stage() == 0).thenComparingDouble(b -> Math.hypot(b.x() - me.x(), b.z() - me.z()))).orElseThrow();
                return c.where(rival.id());
            });
            server.runCommand("tp @a " + lair.getX() + " 90 " + lair.getZ());
            for (int i = 0; server.computeOnServer(s -> trips(Trip.What.ROBBERS).isEmpty()); i++) {
                if (i > 40) throw new AssertionError("nobody goes to rob it: " + server.computeOnServer(s -> Clayfolk.cities().clock() + " " + Clayfolk.cities().seen().truces() + Clayfolk.cities().trips() + Clayfolk.cities().seen().all()));
                game.waitTicks(5);
            }
            Trip r = trip(world, Trip.What.ROBBERS);
            watch(game, world, Trip.What.ROBBERS, "robbers-out", r.walk() / 2);
            watch(game, world, Trip.What.ROBBERS, "robbers-after", r.walk() + r.stay() + 60);
            Trip after = trip(world, Trip.What.ROBBERS);
            if (after.answer() < 0 || after.answer() == 1 == after.load().count() <= 0) throw new AssertionError("no fight: " + after);
            Clayfolk.LOG.info("Robbers: won {}, {} of {} left, with {}", after.answer(), after.party().size(), r.party().size(), after.load());
            double pace = server.computeOnServer(s -> Clayfolk.cities().pace().mean());
            Clayfolk.LOG.info("Trade: {} ms a tick", pace);
        }
        Clayfolk.LOG.info("Trade client test passed");
    }

    private static List<Trip> trips(Trip.What what) {
        return Clayfolk.cities().trips().stream().filter(t -> t.what() == what).toList();
    }

    private static Trip trip(TestSingleplayerContext world, Trip.What what) {
        return world.getServer().computeOnServer(s -> trips(what).getFirst());
    }

    private static void await(ClientGameTestContext game, TestSingleplayerContext world, Trip.What what, String name) {
        for (int i = 0; game.computeOnClient(mc -> ClientFolk.travellers(what).size()) < Math.max(1, world.getServer().computeOnServer(s -> trips(what).stream().mapToInt(t -> t.party().size()).sum())); i++) {
            if (i > 200) throw new AssertionError(name + ": nobody to be seen: " + world.getServer().computeOnServer(s -> Clayfolk.cities().trips() + Clayfolk.cities().describe()));
            game.waitTicks(5);
        }
    }

    /** Lets time pass until they have been away for {@code after}, and goes along with them. */
    private static void watch(ClientGameTestContext game, TestSingleplayerContext world, Trip.What what, String name, long after) {
        var server = world.getServer();
        Trip t = trip(world, what);
        Vec3 to = server.computeOnServer(s -> {
            Scene.Pose p = t.pose(0, Math.max(Clayfolk.cities().clock(), t.left() + after));
            return new Vec3(p.x(), 0, p.z());
        });
        if (after > 0) {
            server.runCommand("tp @a " + to.x + " 90 " + to.z);
            server.runOnServer(s -> Clayfolk.cities().skipTo(t.left() + after));
        }
        await(game, world, what, name);
        game.waitTicks(100); // for the way to be found
        Scene.Pose p = server.computeOnServer(s -> trips(what).getFirst().pose(0, Clayfolk.cities().clock() + 60));
        BlockPos at = server.computeOnServer(s -> s.overworld().getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(p.x(), 0, p.z())));
        Vec3 way = t.b().subtract(t.a()).normalize();
        WallClientTest.shoot(game, world, at, 3.2, 1.3, Math.atan2(way.z, way.x) + 0.9, new Vec3(0, 0.2, 0), name);
        List<SoldierMob> shown = game.computeOnClient(mc -> ClientFolk.travellers(what));
        Trip now = trip(world, what);
        var item = now.load().good().item;
        long loads = shown.stream().filter(m -> m.getItemBySlot(EquipmentSlot.HEAD).is(item)).count(), swords = shown.stream().filter(m -> m.getMainHandItem().is(Items.STONE_SWORD)).count();
        int people = now.party().size(), armed = what == Trip.What.CARAVAN ? 0 : now.load().count() > 0 ? 1 : people;
        if (shown.size() != people || swords != armed || loads != people - armed) throw new AssertionError(name + ": " + shown.size() + " of " + people + " shown, " + swords + " swords and " + loads + " loads");
        Clayfolk.LOG.info("Travellers {}: {} carrying {}", name, p, trip(world, what).load());
    }
}

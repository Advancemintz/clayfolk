package dev.clayfolk.test;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.city.Cargo;
import dev.clayfolk.city.CoreView;
import dev.clayfolk.city.Scene;
import dev.clayfolk.city.Trip;
import dev.clayfolk.client.ClientFolk;
import dev.clayfolk.folk.SoldierMob;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/** Watches a supply caravan go out to an outpost, load up there, and bring the clay home. */
public final class SupplyClientTest implements FabricClientGameTest {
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
                if (i > 200) throw new AssertionError("no camp: " + describe(server));
                game.waitTicks(5);
            }
            server.runCommand("clayfolk skip 6"); // a new camp cannot spare anyone
            game.waitTicks(20);
            server.runOnServer(s -> Clayfolk.cities().seen().all().stream().filter(b -> b.alive()).forEach(b -> Clayfolk.cities().join(b.id(), 25)));
            BlockPos camp = server.computeOnServer(s -> Clayfolk.cities().places().getFirst().center);
            int city = server.computeOnServer(s -> Clayfolk.cities().cityAt(camp));
            server.runCommand("tp @a " + camp.getX() + " 90 " + camp.getZ());
            game.waitTicks(20);
            server.runCommand("execute as @p at @s run clayfolk outpost clay");
            for (int i = 0; server.computeOnServer(s -> post(city)) == null; i++) {
                if (i > 60) throw new AssertionError("no outpost: " + describe(server));
                game.waitTicks(5);
            }
            // Something for them to fetch. By then one may be out already, of its own accord.
            for (int i = 0; server.computeOnServer(s -> post(city).waiting()) < 64; i++) {
                if (i > 10) throw new AssertionError("nobody digs: " + describe(server));
                server.runOnServer(s -> Clayfolk.cities().skipTo(Clayfolk.cities().clock() + 6000));
                game.waitTicks(20);
            }
            server.runCommand("time set 1000"); // the next morning
            game.waitTicks(20);
            for (int i = 0; server.computeOnServer(s -> next(city)) == null; i++) {
                if (i > 60) throw new AssertionError("no caravan: " + describe(server));
                if (i % 10 == 0) server.runCommand("execute as @p at @s run clayfolk outpost supply");
                if (i % 10 == 9) server.runOnServer(s -> Clayfolk.cities().skipTo(Clayfolk.cities().clock() + 1000));
                game.waitTicks(10);
            }
            Trip t = server.computeOnServer(s -> next(city));
            if (t.about() != city || t.party().size() < 2) throw new AssertionError("a strange caravan " + t);
            watch(game, world, t, "supply-out", 0);
            watch(game, world, t, "supply-there", t.walk() + t.stay() / 2);
            Trip home = watch(game, world, t, "supply-home", t.walk() + t.stay() + (long) (t.walk() * 0.1));
            if (home.load().good() != Cargo.Good.CLAY || home.load().count() == 0) throw new AssertionError("they bring home " + home.load());
            long hauled = home.load().count();
            server.runOnServer(s -> Clayfolk.cities().skipTo(t.left() + 2 * t.walk() + t.stay() + 100));
            game.waitTicks(60);
            if (server.computeOnServer(s -> now(t)) != null) throw new AssertionError("not home: " + describe(server));
            Clayfolk.LOG.info("Supply caravan: {} people brought {} pieces home, {} ms a tick", home.party().size(), hauled, (double) server.computeOnServer(s -> Clayfolk.cities().pace().mean()));
        }
        Clayfolk.LOG.info("Supply client test passed");
    }

    private static String describe(TestServerContext server) {
        return server.computeOnServer(s -> Clayfolk.cities().clock() + " " + Clayfolk.cities().trips() + " " + Clayfolk.cities().seen().outposts() + Clayfolk.cities().describe());
    }

    private static CoreView.Outpost post(int city) {
        return Clayfolk.cities().seen().outposts().stream().filter(o -> o.city() == city && o.open() && o.ware() == Cargo.Good.CLAY).findFirst().orElse(null);
    }

    /** One that is still on its way there. */
    private static Trip next(int city) {
        long now = Clayfolk.cities().clock();
        return Clayfolk.cities().trips().stream().filter(t -> t.what() == Trip.What.SUPPLY && t.city() == city && now < t.left() + t.walk() / 2).findFirst().orElse(null);
    }

    private static Trip now(Trip t) {
        return Clayfolk.cities().trips().stream().filter(x -> x.what() == Trip.What.SUPPLY && x.city() == t.city() && x.left() == t.left()).findFirst().orElse(null);
    }

    /** Lets time pass until they have been away for {@code after}, and goes along with them. */
    private static Trip watch(ClientGameTestContext game, TestSingleplayerContext world, Trip t, String name, long after) {
        var server = world.getServer();
        Vec3 to = server.computeOnServer(s -> {
            Scene.Pose p = t.pose(0, Math.max(Clayfolk.cities().clock(), t.left() + after));
            return new Vec3(p.x(), 0, p.z());
        });
        server.runCommand("tp @a " + to.x + " 90 " + to.z);
        if (after > 0) server.runOnServer(s -> Clayfolk.cities().skipTo(t.left() + after));
        for (int i = 0; game.computeOnClient(mc -> ClientFolk.travellers(Trip.What.SUPPLY).size()) < t.party().size(); i++) {
            if (i > 200) throw new AssertionError(name + ": nobody to be seen: " + describe(server));
            game.waitTicks(5);
        }
        game.waitTicks(100); // for the way to be found
        Trip then = server.computeOnServer(s -> now(t));
        if (then == null) throw new AssertionError(name + ": lost sight of " + t + " " + describe(server));
        Scene.Pose p = server.computeOnServer(s -> now(t).pose(0, Clayfolk.cities().clock() + 60));
        BlockPos at = server.computeOnServer(s -> s.overworld().getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(p.x(), 0, p.z())));
        Vec3 way = t.b().subtract(t.a()).normalize();
        WallClientTest.shoot(game, world, at, 3.2, 1.3, Math.atan2(way.z, way.x) + 0.9, new Vec3(0, 0.2, 0), name);
        List<SoldierMob> shown = game.computeOnClient(mc -> ClientFolk.travellers(Trip.What.SUPPLY));
        long loads = shown.stream().filter(m -> m.getItemBySlot(EquipmentSlot.HEAD).is(then.load().good().item)).count();
        if (shown.size() < then.party().size() || then.load().count() > 0 && loads < then.party().size()) throw new AssertionError(name + ": " + shown.size() + " shown with " + loads + " loads, of " + then);
        Clayfolk.LOG.info("Travellers {}: {} with {}", name, p, then.load());
        return then;
    }
}

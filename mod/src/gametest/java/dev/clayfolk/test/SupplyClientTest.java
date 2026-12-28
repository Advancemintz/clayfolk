package dev.clayfolk.test;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.city.Scene;
import dev.clayfolk.city.Trip;
import dev.clayfolk.client.ClientFolk;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/** Supply caravans: to an outpost with food, home with stone, and to a neighbor in need. */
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
                if (i > 200) throw new AssertionError("no camp: " + describe(world));
                game.waitTicks(5);
            }
            server.runCommand("clayfolk skip 6"); // a new camp cannot spare anyone
            game.waitTicks(20);
            server.runOnServer(s -> Clayfolk.cities().seen().all().stream().filter(b -> b.alive()).forEach(b -> Clayfolk.cities().join(b.id(), 25)));
            BlockPos camp = server.computeOnServer(s -> Clayfolk.cities().places().getFirst().center);
            int city = server.computeOnServer(s -> Clayfolk.cities().cityAt(camp));
            server.runCommand("execute as @p at @s run clayfolk outpost stone");
            game.waitTicks(40);
            // What they dig is counted in the evening. By next morning one may leave without being asked, and that is as good.
            server.runOnServer(s -> Clayfolk.cities().skipTo((Clayfolk.cities().clock() / 24_000 + 1) * 24_000 - 100));
            game.waitTicks(20);
            Trip t = send(game, world, camp, city, "supply");
            watch(game, world, city, t, "supply-out", 100);
            watch(game, world, city, t, "supply-home", t.walk() + t.stay() + t.walk() / 3);
            Trip home = find(world, city, t);
            if (home == null || home.answer() != 1 || home.load().count() <= 0) throw new AssertionError("came home with nothing: " + home + describe(world));
            server.runOnServer(s -> Clayfolk.cities().skipTo(t.left() + 2 * t.walk() + t.stay() + 100));

            Trip aid = send(game, world, camp, city, "supply people");
            if (aid.about() == city) throw new AssertionError("that is no neighbor: " + aid);
            watch(game, world, city, aid, "supply-people", 200);
            Clayfolk.LOG.info("Supplies: {} brought {} home, {} went to help, {} ms a tick", t.party().size(), home.load(), aid.party().size(), (double) server.computeOnServer(s -> Clayfolk.cities().pace().mean()));
        }
        Clayfolk.LOG.info("Supply client test passed");
    }

    private static String describe(TestSingleplayerContext world) {
        return world.getServer().computeOnServer(s -> Clayfolk.cities().trips() + " " + Clayfolk.cities().seen().outposts() + Clayfolk.cities().describe());
    }

    private static List<Trip> trips(int city) {
        return Clayfolk.cities().trips().stream().filter(t -> t.what() == Trip.What.SUPPLY && t.city() == city).toList();
    }

    private static Trip find(TestSingleplayerContext world, int city, Trip like) {
        return world.getServer().computeOnServer(s -> trips(city).stream().filter(t -> t.left() == like.left()).findFirst().orElse(null));
    }

    /** Asks for one until it has set out. */
    private static Trip send(ClientGameTestContext game, TestSingleplayerContext world, BlockPos camp, int city, String command) {
        var server = world.getServer();
        server.runCommand("tp @a " + camp.getX() + " 90 " + camp.getZ());
        game.waitTicks(20);
        long now = server.computeOnServer(s -> Clayfolk.cities().clock());
        for (int i = 0; ; i++) {
            Trip t = server.computeOnServer(s -> trips(city).stream().filter(x -> x.left() >= now && x.about() == city == command.equals("supply")).findFirst().orElse(null));
            if (t != null) return t;
            if (i > 40) throw new AssertionError("nobody goes for " + command + ": " + describe(world));
            if (i % 8 == 0) server.runCommand("execute as @p at @s run clayfolk " + command);
            game.waitTicks(5);
        }
    }

    /** Goes along with them, once they have been away for {@code after}. */
    private static void watch(ClientGameTestContext game, TestSingleplayerContext world, int city, Trip t, String name, long after) {
        var server = world.getServer();
        Scene.Pose to = server.computeOnServer(s -> t.pose(0, t.left() + after));
        server.runCommand("tp @a " + to.x() + " 90 " + to.z());
        server.runOnServer(s -> Clayfolk.cities().skipTo(t.left() + after));
        for (int i = 0; game.computeOnClient(mc -> ClientFolk.travellers(Trip.What.SUPPLY).isEmpty()); i++) {
            if (i > 100) throw new AssertionError(name + ": nobody to be seen: " + describe(world));
            game.waitTicks(5);
        }
        game.waitTicks(100); // for the way to be found
        Trip now = find(world, city, t);
        if (now == null) throw new AssertionError(name + ": gone: " + describe(world));
        Scene.Pose p = server.computeOnServer(s -> now.pose(0, Clayfolk.cities().clock() + 60));
        BlockPos at = server.computeOnServer(s -> s.overworld().getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(p.x(), 0, p.z())));
        Vec3 way = t.b().subtract(t.a()).normalize();
        WallClientTest.shoot(game, world, at, 3.2, 1.3, Math.atan2(way.z, way.x) + 0.9, new Vec3(0, 0.2, 0), name);
    }
}

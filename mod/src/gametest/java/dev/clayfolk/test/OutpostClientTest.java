package dev.clayfolk.test;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.city.Site;
import dev.clayfolk.city.Trip;
import dev.clayfolk.client.ClientFolk;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** Watches outposts by day and by night, and raiders coming for one. */
public final class OutpostClientTest implements FabricClientGameTest {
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
            for (String ware : new String[] {"clay", "stone", "wood"}) {
                server.runCommand("tp @a " + camp.getX() + " 90 " + camp.getZ());
                game.waitTicks(20);
                server.runCommand("time set 3000");
                server.runCommand("execute as @p at @s run clayfolk outpost " + ware);
                Vec3 at = null;
                for (int i = 0; at == null; i++) {
                    if (i > 60) throw new AssertionError("no outpost for " + ware + ": " + describe(server));
                    game.waitTicks(5);
                    at = server.computeOnServer(s -> where(city, ware));
                }
                server.runCommand("tp @a " + at.x + " 90 " + at.z);
                Vec3 there = at;
                for (int i = 0; server.computeOnServer(s -> !up(there)); i++) {
                    if (i > 300) throw new AssertionError(ware + " is not up: " + describe(server));
                    game.waitTicks(5);
                }
                game.waitTicks(200); // for the streets and the heap
                look(game, world, there, "outpost-" + ware);
                if (game.computeOnClient(mc -> ClientFolk.travellers(Trip.What.CAMP).isEmpty())) throw new AssertionError("nobody at work: " + describe(server));
            }
            Vec3 clay = server.computeOnServer(s -> where(city, "clay"));
            server.runCommand("time set 15000");
            server.runCommand("tp @a " + clay.x + " 90 " + clay.z);
            game.waitTicks(60);
            look(game, world, clay, "outpost-night");

            // Raiders.
            server.runCommand("time set 25000");
            server.runCommand("tp @a " + camp.getX() + " 90 " + camp.getZ());
            game.waitTicks(20);
            // Someone may have been on their way here already.
            server.runCommand("clayfolk skip 1");
            game.waitTicks(20);
            // Nobody hears of them far from their way, so stand by each in turn.
            java.util.List<Vec3> all = server.computeOnServer(s -> Clayfolk.cities().seen().outposts().stream().map(o -> Clayfolk.cities().spot(o.x(), o.z())).toList());
            for (int i = 0; server.computeOnServer(s -> robbers() == null || robbers().answer() >= 0); i++) {
                if (i > 100) throw new AssertionError("nobody goes for it: " + describe(server));
                Vec3 by = all.get(i % all.size());
                server.runCommand("tp @a " + by.x + " 90 " + by.z);
                game.waitTicks(20);
                // They may be out on some other business, or have made peace, the first time.
                if (i % 3 != 0) continue;
                server.runCommand("execute as @p at @s run clayfolk outpost raid");
                // And they may have a long way to go.
                server.runOnServer(s -> Clayfolk.cities().skipTo(Clayfolk.cities().clock() + 500));
            }
            Trip r = server.computeOnServer(s -> robbers());
            Vec3 end = r.back() ? r.a() : r.b();
            server.runCommand("tp @a " + end.x + " 90 " + end.z);
            server.runOnServer(s -> Clayfolk.cities().skipTo(r.left() + r.walk() - 100));
            game.waitTicks(60);
            look(game, world, end, "outpost-raid");
            game.waitTicks(100);
            Trip after = server.computeOnServer(s -> robbers());
            if (after != null && after.answer() < 0) throw new AssertionError("no fight: " + after);
            Clayfolk.LOG.info("Outpost raid: {} of {} left, with {}", after == null ? 0 : after.party().size(), r.party().size(), after == null ? "nothing" : after.load());
            look(game, world, end, "outpost-after");
            Clayfolk.LOG.info("Outposts: {} ms a tick", (double) server.computeOnServer(s -> Clayfolk.cities().pace().mean()));
        }
        Clayfolk.LOG.info("Outpost client test passed");
    }

    private static String describe(TestServerContext server) {
        return server.computeOnServer(s -> Clayfolk.cities().trips() + " " + Clayfolk.cities().seen().outposts() + Clayfolk.cities().describe());
    }

    private static Trip robbers() {
        return Clayfolk.cities().trips().stream().filter(t -> t.what() == Trip.What.ROBBERS).findFirst().orElse(null);
    }

    private static Vec3 where(int city, String ware) {
        return Clayfolk.cities().seen().outposts().stream().filter(o -> o.city() == city && o.open() && o.ware().name().equalsIgnoreCase(ware)).findFirst()
                .map(o -> Clayfolk.cities().spot(o.x(), o.z())).orElse(null);
    }

    private static Site site(Vec3 near) {
        return Clayfolk.cities().outposts().stream().filter(s -> Math.hypot(s.center.getX() - near.x, s.center.getZ() - near.z) < 60).findFirst().orElse(null);
    }

    private static boolean up(Vec3 at) {
        Site s = site(at);
        return s != null && s.piecesUp() > 200;
    }

    private static void look(ClientGameTestContext game, TestSingleplayerContext world, Vec3 at, String name) {
        BlockPos fire = world.getServer().computeOnServer(s -> {
            Site x = site(at);
            return x != null ? x.center : s.overworld().getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(at));
        });
        WallClientTest.shoot(game, world, fire, 11, 7, Math.atan2(fire.getZ() - at.z, fire.getX() - at.x) + 0.7, new Vec3(0, 0.5, 0), name);
    }
}

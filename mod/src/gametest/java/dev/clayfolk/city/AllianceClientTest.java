package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.client.ClientFolk;
import dev.clayfolk.test.Play;
import dev.clayfolk.test.WallClientTest;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** Watches soldiers of an ally walk to a village and stand by its fire. */
public final class AllianceClientTest implements FabricClientGameTest {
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
            server.runCommand("clayfolk skip 6");
            game.waitTicks(20);
            server.runCommand("execute as @p at @s run clayfolk help");
            // They set out from their own city, where nobody is looking.
            for (int i = 0; server.computeOnServer(s -> Clayfolk.cities().seen().truces().stream().noneMatch(CoreView.Truce::ally)); i++) {
                if (i > 100) throw new AssertionError("no alliance: " + server.computeOnServer(s -> Clayfolk.cities().describe()));
                game.waitTicks(5);
            }
            var pact = server.computeOnServer(s -> Clayfolk.cities().seen().truces().stream().filter(CoreView.Truce::ally).findFirst().orElseThrow());
            BlockPos fire = server.computeOnServer(s -> Clayfolk.cities().places().getFirst().center);
            int host = server.computeOnServer(s -> Clayfolk.cities().places().getFirst().city), ally = pact.a() == host ? pact.b() : pact.a();
            BlockPos from = server.computeOnServer(s -> Clayfolk.cities().whereabouts(ally));
            server.runCommand("tp @a " + from.getX() + " 90 " + from.getZ());
            Trip t = await(game, world);
            for (double part : new double[] {0.5, 1}) {
                boolean there = part == 1;
                long when = t.left() + (long) (t.walk() * part) + (there ? 200 : 0);
                Vec3 to = server.computeOnServer(s -> {
                    Scene.Pose p = t.pose(0, when);
                    return new Vec3(p.x(), 0, p.z());
                });
                server.runCommand("tp @a " + to.x + " 90 " + to.z);
                server.runOnServer(s -> Clayfolk.cities().skipTo(when));
                await(game, world);
                game.waitTicks(120); // for the way to be found, and the village to be drawn
                int shown = game.computeOnClient(mc -> ClientFolk.travellers(Trip.What.AID).size());
                if (shown != t.party().size()) throw new AssertionError(shown + " of " + t.party().size() + " are shown");
                Scene.Pose p = server.computeOnServer(s -> aid().pose(0, Clayfolk.cities().clock() + 60));
                if (there && Math.hypot(p.x() - fire.getX(), p.z() - fire.getZ()) > 6) throw new AssertionError("they stand far from the fire: " + p);
                BlockPos at = server.computeOnServer(s -> s.overworld().getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(p.x(), 0, p.z())));
                Vec3 way = t.b().subtract(t.a()).normalize();
                WallClientTest.shoot(game, world, at, there ? 5 : 4, 2.2, Math.atan2(way.z, way.x) + 0.9, new Vec3(0, 0.2, 0), there ? "allies-there" : "allies-road");
            }
            // The core has heard that they are there.
            if (server.computeOnServer(s -> Clayfolk.cities().allies(host).size()) != 1) throw new AssertionError("no longer allies");
        }
        Clayfolk.LOG.info("Alliance client test passed");
    }

    private static Trip aid() {
        return Clayfolk.cities().trips().stream().filter(t -> t.what() == Trip.What.AID).findFirst().orElse(null);
    }

    private static Trip await(ClientGameTestContext game, TestSingleplayerContext world) {
        for (int i = 0; game.computeOnClient(mc -> ClientFolk.travellers(Trip.What.AID).isEmpty()); i++) {
            if (i > 200) throw new AssertionError("no soldiers to be seen: " + world.getServer().computeOnServer(s -> Clayfolk.cities().describe()));
            game.waitTicks(5);
        }
        return world.getServer().computeOnServer(s -> aid());
    }
}

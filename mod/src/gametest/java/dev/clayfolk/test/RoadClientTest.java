package dev.clayfolk.test;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.city.CoreView;
import dev.clayfolk.city.Road;
import dev.clayfolk.city.Site;
import java.util.Comparator;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** Takes pictures of each kind of street in a village, and of the road out of it. */
public final class RoadClientTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext game) {
        try (TestSingleplayerContext world = game.worldBuilder().create()) {
            game.getInput().resizeWindow(1600, 900);
            var server = world.getServer();
            server.runCommand("time set 1000");
            server.runCommand("execute as @p run clayfolk goto");
            for (int i = 0; server.computeOnServer(s -> Clayfolk.cities().places().isEmpty()); i++) {
                if (i > 200) throw new AssertionError("no camp: " + server.computeOnServer(s -> Clayfolk.cities().describe()));
                game.waitTicks(5);
            }
            Site site = server.computeOnServer(s -> Clayfolk.cities().places().getFirst());
            BlockPos c = site.center;
            server.runCommand("gamemode spectator @a");
            pictures(game, world, site, "camp");
            server.runCommand("clayfolk skip 6");
            game.waitTicks(100);
            pictures(game, world, site, "trail");
            for (String kind : new String[] {"gravel", "stone"}) {
                server.runCommand("execute as @p at @s run clayfolk streets " + kind);
                pictures(game, world, site, kind);
            }
            // Out along the road to the nearest neighbour.
            double way = server.computeOnServer(s -> {
                List<CoreView.Brief> all = Clayfolk.cities().seen().all().stream().filter(b -> b.alive() && b.stage() > 0).toList();
                CoreView.Brief me = Clayfolk.cities().seen().all().get(site.city);
                CoreView.Brief to = all.stream().filter(b -> b.id() != me.id()).min(Comparator.comparingDouble(b -> Math.hypot(b.x() - me.x(), b.z() - me.z()))).orElseThrow();
                return Math.atan2(to.z() - me.z(), to.x() - me.x());
            });
            WallClientTest.shoot(game, world, c, 12, 16, way + Math.PI, new Vec3(Math.cos(way) * 25, 0, Math.sin(way) * 25), "road-out");
            String said = server.computeOnServer(s -> Clayfolk.cities().describe());
            Clayfolk.LOG.info("Roads: {}", said);
            String streets = server.computeOnServer(s -> state(site));
            Clayfolk.LOG.info("Streets: {}", streets);
        }
        Clayfolk.LOG.info("Road client test passed");
    }

    private static String state(Site s) {
        return s.streets.stream().map(r -> r.way.size() + " blocks from " + (r.way.isEmpty() ? "nowhere" : r.way.getFirst().toShortString()) + (r.finished() ? " done" : " waiting") + " as " + r.tier).toList().toString();
    }

    private static void pictures(ClientGameTestContext game, TestSingleplayerContext world, Site site, String name) {
        for (int i = 0; !world.getServer().computeOnServer(s -> !site.streets.isEmpty() && site.streets.stream().allMatch(r -> r.finished() || r.way.stream().anyMatch(p -> !p.closerThan(site.center, 40)))
                && site.streets.getFirst().tier >= (name.equals("stone") ? Road.STONE : name.equals("gravel") ? Road.GRAVEL : Road.TRAIL)); i++) {
            if (i > 200) throw new AssertionError("the streets of the " + name + " never got finished: " + world.getServer().computeOnServer(s -> state(site)));
            game.waitTicks(5);
        }
        game.waitTicks(60);
        WallClientTest.shoot(game, world, site.center, 13, 11, 0.7, Vec3.ZERO, "streets-" + name);
        WallClientTest.shoot(game, world, site.center, 5, 2.2, 0.7, Vec3.ZERO, "streets-" + name + "-near");
    }
}

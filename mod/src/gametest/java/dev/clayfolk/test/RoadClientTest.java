package dev.clayfolk.test;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.city.CoreView;
import dev.clayfolk.city.Road;
import dev.clayfolk.city.Site;
import java.util.Comparator;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** Takes pictures of each kind of street in a village, and of the road out of it. */
public final class RoadClientTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext game) {
        if (!Play.wanted(getClass())) return;
        try (TestSingleplayerContext world = game.worldBuilder().create()) {
            game.getInput().resizeWindow(1600, 900);
            var server = world.getServer();
            server.runCommand("time set 1000");
            Play.awaitCamps(game, server);
            server.runCommand("execute as @p run clayfolk goto");
            for (int i = 0; server.computeOnServer(s -> Clayfolk.cities().places().isEmpty()); i++) {
                if (i > 200) throw new AssertionError("no camp: " + server.computeOnServer(s -> Clayfolk.cities().describe()));
                game.waitTicks(5);
            }
            Site site = server.computeOnServer(s -> Clayfolk.cities().places().getFirst());
            BlockPos c = site.center;
            server.runCommand("gamemode spectator @a");
            pictures(game, world, site, "camp");
            bridges(game, world, site, c);
            server.runCommand("clayfolk skip 6");
            game.waitTicks(100);
            pictures(game, world, site, "trail");
            for (String kind : new String[] {"gravel", "stone"}) {
                server.runCommand("execute as @p at @s run clayfolk streets " + kind);
                pictures(game, world, site, kind);
            }
            // Out along the road to the nearest neighbour.
            double way = server.computeOnServer(s -> {
                CoreView.Brief me = Clayfolk.cities().seen().all().get(site.city);
                // Roads go to friends only. With none about, any view will do.
                CoreView.Brief to = Clayfolk.cities().seen().all().stream().filter(b -> b.alive() && b.stage() > 0 && b.id() != me.id() && b.faction() == me.faction())
                        .min(Comparator.comparingDouble(b -> Math.hypot(b.x() - me.x(), b.z() - me.z()))).orElse(me);
                return Math.atan2(to.z() - me.z(), to.x() - me.x());
            });
            WallClientTest.shoot(game, world, c, 12, 16, way + Math.PI, new Vec3(Math.cos(way) * 25, 0, Math.sin(way) * 25), "road-out");
            truce(game, world, site);
            String said = server.computeOnServer(s -> Clayfolk.cities().describe());
            Clayfolk.LOG.info("Roads: {}", said);
            String streets = server.computeOnServer(s -> state(site));
            Clayfolk.LOG.info("Streets: {}", streets);
        }
        Clayfolk.LOG.info("Road client test passed");
    }

    /** Peace with a rival, and the road that comes of it. */
    private static void truce(ClientGameTestContext game, TestSingleplayerContext world, Site site) {
        var server = world.getServer();
        long before = server.computeOnServer(s -> underTruce(site));
        server.runCommand("execute as @p at @s run clayfolk truce");
        game.waitTicks(20);
        CoreView.Brief[] ends = server.computeOnServer(s -> {
            CoreView v = Clayfolk.cities().seen();
            var t = v.truces().stream().filter(x -> x.a() == site.city || x.b() == site.city).findFirst().orElseThrow(() -> new AssertionError("no truce"));
            return new CoreView.Brief[] {v.all().get(site.city), v.all().get(t.a() == site.city ? t.b() : t.a())};
        });
        double dx = ends[1].x() - ends[0].x(), dz = ends[1].z() - ends[0].z(), far = Math.hypot(dx, dz), way = Math.atan2(dz, dx);
        boolean due = ends[0].stage() > 0 && ends[1].stage() > 0 && far < 1000;
        Clayfolk.LOG.info("Truce with a rival {} blocks away, stages {} and {}, so a road: {}", (int) far, ends[0].stage(), ends[1].stage(), due);
        for (int i = 0; due && server.computeOnServer(s -> underTruce(site)) == before; i++) {
            if (i > 100) throw new AssertionError("no road to the rival was begun");
            game.waitTicks(5);
        }
        game.waitTicks(100);
        WallClientTest.shoot(game, world, site.center, 12, 16, way + Math.PI, new Vec3(Math.cos(way) * 25, 0, Math.sin(way) * 25), "road-truce");
    }

    private static long underTruce(Site site) {
        return Clayfolk.cities().truceRoads(site.city);
    }

    /** Each way of crossing water, side by side over one pond. */
    private static void bridges(ClientGameTestContext game, TestSingleplayerContext world, Site site, BlockPos c) {
        BlockPos pond = c.offset(0, 0, 34);
        world.getServer().runOnServer(s -> {
            var level = s.overworld();
            for (BlockPos p : BlockPos.betweenClosed(pond.offset(-9, -2, -5), pond.offset(9, -1, 5))) level.setBlockAndUpdate(p, net.minecraft.world.level.block.Blocks.WATER.defaultBlockState());
            for (int tier = Road.TRAIL; tier <= Road.STONE; tier++) Road.sample(level, pond.offset(tier * 5 - 10, 0, -9), 19, site.folk(), tier);
        });
        WallClientTest.shoot(game, world, pond, 11, 6, 0.5, Vec3.ZERO, "bridges");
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

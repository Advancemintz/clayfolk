package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.test.Play;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** Bridges between tree homes, for a look, and people on them. */
public final class BridgeClientTest implements FabricClientGameTest {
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
            server.runCommand("gamemode spectator @a");
            game.waitTicks(100);
            Site site = server.computeOnServer(s -> Clayfolk.cities().places().getFirst());
            BlockPos c = site.center;
            server.runOnServer(s -> {
                // Two pairs, one close together and one far apart.
                int[][] trees = {{-7, 14, 4}, {0, 14, 4}, {-6, -14, 5}, {6, -14, 4}};
                for (int[] t : trees) {
                    int x = c.getX() + t[0], z = c.getZ() + t[1];
                    BridgeTests.tree(s.overworld(), new BlockPos(x, Ground.top(s.overworld(), x, z), z), t[2]);
                }
                Clayfolk.cities().join(site.city, 40);
            });
            for (String kind : new String[] {"ladder", "stairs", "string", "ladder"}) server.runCommand("execute as @p at @s run clayfolk tree " + kind);
            server.runCommand("execute as @p at @s run clayfolk tree bridge");
            server.runCommand("execute as @p at @s run clayfolk tree bridge");
            List<Site.Building> bridges = server.computeOnServer(s -> site.buildings.stream().filter(b -> Bridge.is(b.plan)).toList());
            if (bridges.size() != 2 || bridges.stream().filter(b -> Bridge.of(b.plan).rope()).count() != 1) throw new AssertionError("wrong bridges: " + site.buildings.stream().map(b -> b.plan + b.corner).toList());
            for (Site.Building b : bridges) look(game, world, b, Bridge.of(b.plan).rope() ? "bridge-rope" : "bridge-plank");
            // Someone goes over in the course of a day.
            Vec3 on = null;
            for (int i = 0; i < 400 && on == null; i++) {
                on = server.computeOnServer(s -> {
                    Cities cities = Clayfolk.cities();
                    Scene scene = cities.scene(site, cities.seen().cities().get(site.city));
                    Vec3 at = cities.seen().cities().get(site.city).soldiers().stream().map(x -> scene.pose(x, cities.clock() + 40)).filter(p -> p.act() == Scene.Act.CROSS)
                            .map(p -> new Vec3(p.x(), p.y(), p.z())).findFirst().orElse(null);
                    if (at == null) cities.skipTo(cities.clock() + 100);
                    return at;
                });
                game.waitTicks(2);
            }
            if (on == null) throw new AssertionError("nobody went over");
            Vec3 at = on;
            Site.Building b = bridges.stream().min(java.util.Comparator.comparingDouble(x -> Vec3.atCenterOf(x.corner).distanceTo(at))).orElseThrow();
            look(game, world, b, "bridge-crossed");
            Clayfolk.LOG.info("Bridges: {}", bridges.stream().map(x -> x.plan).toList());
        }
        Clayfolk.LOG.info("Bridge client test passed");
    }

    private static void look(ClientGameTestContext game, TestSingleplayerContext world, Site.Building b, String name) {
        List<Vec3> way = Bridge.of(b.plan).way();
        Vec3 from = way.getFirst().scale(0.25), to = way.getLast().scale(0.25), mid = from.add(to).scale(0.5).add(Vec3.atLowerCornerOf(b.corner));
        Vec3 along = to.subtract(from).normalize(), side = new Vec3(-along.z, 0, along.x);
        // From the middle of the camp, where nothing is in the way.
        BlockPos fire = world.getServer().computeOnServer(s -> Clayfolk.cities().places().getFirst().center);
        if (side.dot(Vec3.atCenterOf(fire).subtract(mid)) < 0) side = side.scale(-1);
        Vec3 eye = mid.add(side.scale(2.2 + from.distanceTo(to) * 0.45)).add(0, 1.6, 0), d = mid.subtract(eye);
        double yaw = Math.toDegrees(Math.atan2(d.z, d.x)) - 90, pitch = -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z)));
        world.getServer().runCommand(String.format(Locale.ROOT, "tp @a %.2f %.2f %.2f %.1f %.1f", eye.x, eye.y - 1.62, eye.z, yaw, pitch));
        game.waitTicks(25);
        world.getConnection().waitForChunksRender();
        game.getInput().pressKey(o -> o.keyToggleGui);
        game.waitTicks(2);
        game.takeScreenshot(name);
        game.getInput().pressKey(o -> o.keyToggleGui);
        game.waitTicks(1);
    }
}

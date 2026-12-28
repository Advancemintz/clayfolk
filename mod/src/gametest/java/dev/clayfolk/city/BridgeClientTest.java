package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.test.Play;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** Takes pictures of bridges between trees, of planks and of rope, and of people on them. */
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
                if (i > 200) throw new AssertionError("no camp");
                game.waitTicks(5);
            }
            server.runCommand("gamemode spectator @a");
            game.waitTicks(100);
            Site site = server.computeOnServer(s -> Clayfolk.cities().places().getFirst());
            BlockPos c = site.center;
            server.runOnServer(s -> {
                // Around the fire, and closer together on one side.
                int[][] at = {{15, -7}, {15, 0}, {14, 7}, {3, 15}, {-9, 13}, {-15, 3}, {-13, -8}, {0, -15}};
                for (int k = 0; k < at.length; k++) {
                    int x = c.getX() + at[k][0], z = c.getZ() + at[k][1];
                    TreeTests.grow(s.overworld(), k % 2 == 0 ? "birch" : "oak", new BlockPos(x, Ground.top(s.overworld(), x, z), z));
                }
            });
            for (int i = 0; i < 8; i++) {
                server.runCommand("execute as @p at @s run clayfolk tree " + new String[] {"ladder", "stairs", "string", "lookout"}[i % 4]);
                game.waitTicks(3);
            }
            for (int i = 0; i < 8; i++) {
                server.runCommand("execute as @p at @s run clayfolk tree bridge");
                game.waitTicks(3);
            }
            List<Site.Building> bridges = server.computeOnServer(s -> site.buildings.stream().filter(b -> Bridges.is(b.plan)).toList());
            Clayfolk.LOG.info("Bridges in the ring: {}", bridges.stream().map(b -> b.plan).toList());
            if (bridges.stream().map(b -> Bridges.of(b.plan).rope()).distinct().count() < 2) throw new AssertionError("only one kind of bridge");
            for (int i = 0; i < bridges.size(); i++) look(game, world, bridges.get(i), 5, "bridge-" + i);

            // By day some of those who live there go across.
            server.runOnServer(s -> Clayfolk.cities().join(site.city, 40));
            server.runCommand("clayfolk skip 2");
            server.runCommand("time set 1000");
            int most = 0;
            java.util.Map<Scene.Act, Integer> did = new java.util.TreeMap<>();
            for (int i = 0; i < 100 && most < 2; i++) {
                server.runOnServer(s -> Clayfolk.cities().skipTo(Clayfolk.cities().clock() + 90));
                game.waitTicks(10);
                List<Vec3> out = server.computeOnServer(s -> {
                    Cities cities = Clayfolk.cities();
                    var city = cities.seen().cities().get(site.city);
                    List<Vec3> all = new ArrayList<>();
                    if (city == null) return all;
                    Scene scene = cities.scene(site, city);
                    for (Soldier x : city.soldiers()) {
                        Scene.Pose p = scene.pose(x, cities.clock() + 45);
                        did.merge(p.act(), 1, Integer::sum);
                        if (p.act() == Scene.Act.CROSS) all.add(new Vec3(p.x(), p.y(), p.z()));
                    }
                    return all;
                });
                if (out.size() <= most) continue;
                most = out.size();
                Vec3 p = out.getFirst();
                Site.Building b = bridges.stream().min(java.util.Comparator.comparingDouble(x -> mid(x).distanceToSqr(p))).orElseThrow();
                look(game, world, b, 3, "bridge-crossed-" + most);
            }
            if (most == 0) throw new AssertionError("nobody went across: " + did);
            Clayfolk.LOG.info("Bridge client test: {} on the way over at once", most);
        }
        Clayfolk.LOG.info("Bridge client test passed");
    }

    private static Vec3 mid(Site.Building b) {
        return Vec3.atLowerCornerOf(b.corner).add(b.blueprint().width() / 8.0, b.blueprint().height() / 8.0, b.blueprint().depth() / 8.0);
    }

    /** From the side, and a little above. */
    private static void look(ClientGameTestContext game, TestSingleplayerContext world, Site.Building b, double away, String name) {
        Bridges.Span s = Bridges.of(b.plan);
        Vec3 mid = mid(b), along = s.alongX() ? new Vec3(1, 0, 0) : new Vec3(0, 0, 1);
        Vec3 eye = mid.add(along.z * (away + s.length() / 10.0), 2.2, along.x * (away + s.length() / 10.0)).add(along.scale(1.5)), d = mid.subtract(eye);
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

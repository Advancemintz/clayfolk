package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.test.Play;
import java.util.Locale;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** Takes pictures of each kind of home in a tree, and of people going up at dusk. */
public final class TreeClientTest implements FabricClientGameTest {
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
                for (int k = 0; k < 8; k++) {
                    int x = c.getX() + (int) Math.round(Math.cos(k * Math.PI / 4 + 0.2) * 15), z = c.getZ() + (int) Math.round(Math.sin(k * Math.PI / 4 + 0.2) * 15);
                    TreeTests.grow(s.overworld(), k == 7 ? "dark_oak" : k % 3 == 2 ? "birch" : "oak", new BlockPos(x, Ground.top(s.overworld(), x, z), z));
                }
            });
            for (String kind : new String[] {"hollow", "ladder", "stairs", "string", "lookout"}) {
                server.runCommand("execute as @p at @s run clayfolk tree " + kind);
                game.waitTicks(10);
                Site.Building b = server.computeOnServer(s -> site.buildings.stream().filter(x -> x.plan.startsWith("tree/" + kind)).findFirst().orElse(null));
                if (b == null) throw new AssertionError("no tree took a " + kind);
                look(game, world, b, 2.6, "tree-" + kind);
                Play.found(game, server, "tree");
            }
            // Bent trees, in place of the others that are still free.
            for (String tree : new String[] {"acacia", "cherry", "mangrove", "azalea_tree"}) {
                Site.Building crown = server.computeOnServer(s -> {
                    var level = s.overworld();
                    for (int k = 0; k < 40; k++) {
                        int x = c.getX() + (int) Math.round(Math.cos(k * 0.7) * 19), z = c.getZ() + (int) Math.round(Math.sin(k * 0.7) * 19), y = Ground.top(level, x, z);
                        if (y == Ground.NONE || !Ground.clear(level, x, y, z, 8)) continue;
                        TreeTests.grow(level, tree, new BlockPos(x, y, z));
                        int had = site.buildings.size();
                        if (Builder.nest(level, site, TreeHome.Kind.CROWN)) return site.buildings.get(had);
                    }
                    return null;
                });
                if (crown == null) throw new AssertionError("no home on a crown of " + tree);
                fromAbove(game, world, crown, "tree-crown-" + tree);
            }
            // Dusk: those who live in trees go home.
            server.runCommand("clayfolk skip 3");
            server.runCommand("time set 11950");
            Site.Building b = server.computeOnServer(s -> site.buildings.stream().filter(x -> x.plan.startsWith("tree/stairs")).findFirst().orElseThrow());
            look(game, world, b, 5.5, "tree-dusk-0");
            int most = 0;
            for (int i = 0; i < 40; i++) {
                game.waitTicks(10);
                int up = server.computeOnServer(s -> {
                    Cities cities = Clayfolk.cities();
                    var city = cities.seen().cities().get(site.city);
                    Scene scene = cities.scene(site, city);
                    return (int) city.soldiers().stream().filter(x -> scene.pose(x, cities.clock()).act() == Scene.Act.CLIMB).count();
                });
                if (up <= most) continue;
                most = up;
                look(game, world, b, 3, "tree-dusk-" + up);
            }
            if (most == 0) throw new AssertionError("nobody climbed home");
            Clayfolk.LOG.info("Tree client test: {} on the way up at once", most);
        }
        Clayfolk.LOG.info("Tree client test passed");
    }

    /** Over the tops of the other trees, from in front of the deck. */
    private static void fromAbove(ClientGameTestContext game, TestSingleplayerContext world, Site.Building b, String name) {
        double up = TreeHome.of(b.plan).level() + 0.8;
        Vec3 mid = Vec3.atLowerCornerOf(b.corner).add(1.5, up, 1.5), out = new Vec3(b.doorX() - mid.x, 0, b.doorZ() - mid.z).normalize();
        Vec3 eye = mid.add(out.scale(3.6)).add(-out.z * 2.2, 2.2, out.x * 2.2), d = mid.subtract(eye);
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

    private static void look(ClientGameTestContext game, TestSingleplayerContext world, Site.Building b, double away, String name) {
        Vec3 door = new Vec3(b.doorX(), b.corner.getY(), b.doorZ()), mid = Vec3.atLowerCornerOf(b.corner).add(b.blueprint().blocksX(b.turns) / 2.0, 0, b.blueprint().blocksZ(b.turns) / 2.0);
        double high = b.blueprint().height() / 8.0 + 0.3;
        Vec3 out = door.subtract(mid).normalize(), side = new Vec3(-out.z, 0, out.x);
        Vec3 eye = mid.add(out.scale(away + high)).add(side.scale(1.8)).add(0, high + 1, 0), d = mid.add(0, high, 0).subtract(eye);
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

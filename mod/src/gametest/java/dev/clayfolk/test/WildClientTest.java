package dev.clayfolk.test;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.city.Site;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** The same camp in real terrain, with trees, hills and water. */
public final class WildClientTest implements FabricClientGameTest {
    private static final String[] SEEDS = System.getenv().getOrDefault("CLAYFOLK_SEEDS", "clay").split(",");

    @Override
    public void runTest(ClientGameTestContext game) {
        if (!Play.wanted(getClass())) return;
        for (String seed : SEEDS) {
            var builder = game.worldBuilder().setUseConsistentSettings(false).adjustSettings(w -> {
                w.setSeed(seed);
                w.setGameMode(net.minecraft.client.gui.screens.worldselection.WorldCreationUiState.SelectedGameMode.CREATIVE);
                w.setAllowCommands(true);
            });
            try (TestSingleplayerContext world = builder.create()) {
                game.getInput().resizeWindow(1600, 900);
                visit(game, world, seed);
            }
        }
        Clayfolk.LOG.info("Wild client test passed");
    }

    private static void visit(ClientGameTestContext game, TestSingleplayerContext world, String seed) {
        var server = world.getServer();
        server.runCommand("time set 1000");
        long start = System.nanoTime();
        Play.awaitCamps(game, server);
        server.runCommand("execute as @p run clayfolk goto");
        for (int i = 0; server.computeOnServer(s -> Clayfolk.cities().places().isEmpty()); i++) {
            if (i > 200) throw new AssertionError("no camp in seed " + seed + ": " + server.computeOnServer(s -> Clayfolk.cities().describe()));
            game.waitTicks(5);
        }
        Site site = server.computeOnServer(s -> Clayfolk.cities().places().getFirst());
        BlockPos c = site.center;
        Clayfolk.LOG.info("Seed {}: {} settled at {} after {} ms", seed, site.name(), c, (System.nanoTime() - start) / 1_000_000);
        server.runCommand("clayfolk skip 1");
        game.waitTicks(100);
        look(game, world, c, 5, "wild-camp-" + seed);
        server.runCommand("clayfolk skip 6");
        for (int i = 0; i < 12; i++) game.waitTicks(20);
        look(game, world, c, 11, "wild-village-" + seed);
        Clayfolk.LOG.info("Seed {}: {}", seed, server.computeOnServer(s -> Clayfolk.cities().describe()));
        double[] pace = server.computeOnServer(s -> Clayfolk.cities().pace());
        if (pace[0] > 5) throw new AssertionError("the clay people use " + pace[0] + " ms of every tick");
        int up = server.computeOnServer(s -> site.piecesUp());
        if (up < 100) throw new AssertionError("only " + up + " pieces were built in seed " + seed);
    }

    /** Looks at the fire from the clearest side, rather than from inside a tree. */
    private static void look(ClientGameTestContext game, TestSingleplayerContext world, BlockPos c, int away, String name) {
        Vec3 fire = Vec3.atBottomCenterOf(c).add(0, 0.3, 0);
        Vec3 eye = world.getServer().computeOnServer(s -> {
            Vec3 best = fire.add(0, 3, 1);
            double most = -1;
            for (int turn = 0; turn < 24; turn++) {
                for (int up = 1; up <= away; up++) {
                    Vec3 at = fire.add(Math.cos(turn * Math.PI / 12) * away, up, Math.sin(turn * Math.PI / 12) * away);
                    int open = 0;
                    for (int i = 1; i <= 20; i++) if (!s.overworld().getBlockState(BlockPos.containing(fire.lerp(at, i / 20.0))).isAir()) open--;
                    double score = open * 10 - Math.abs(up - away * 0.6) + 1000;
                    if (score > most) {
                        most = score;
                        best = at;
                    }
                }
            }
            return best;
        });
        Vec3 d = fire.subtract(eye);
        double yaw = Math.toDegrees(Math.atan2(d.z, d.x)) - 90, pitch = -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z)));
        world.getServer().runCommand("gamemode spectator @a");
        world.getServer().runCommand(String.format(java.util.Locale.ROOT, "tp @a %.2f %.2f %.2f %.1f %.1f", eye.x, eye.y - 1.62, eye.z, yaw, pitch));
        game.waitTicks(30);
        world.getConnection().waitForChunksRender();
        game.getInput().pressKey(o -> o.keyToggleGui);
        game.waitTicks(2);
        game.takeScreenshot(name);
        game.getInput().pressKey(o -> o.keyToggleGui);
        game.waitTicks(1);
    }
}

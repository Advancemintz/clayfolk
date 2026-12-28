package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.folk.Found;
import dev.clayfolk.test.Play;
import java.util.Locale;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.advancements.AdvancementsScreen;
import net.minecraft.core.BlockPos;

/** Finds the clay people for the first time, and looks at the advancements for it. */
public final class FoundClientTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext game) {
        if (!Play.wanted(getClass())) return;
        try (TestSingleplayerContext world = game.worldBuilder().create()) {
            game.getInput().resizeWindow(1280, 720);
            var server = world.getServer();
            server.runCommand("gamerule send_command_feedback false");
            server.runCommand("time set 2000");
            server.runCommand("gamemode creative @a");
            Play.awaitCamps(game, server);
            server.runCommand("execute as @p run clayfolk goto");
            for (int i = 0; server.computeOnServer(s -> Clayfolk.cities().places().isEmpty()); i++) {
                if (i > 200) throw new AssertionError("no camp");
                game.waitTicks(5);
            }
            BlockPos c = server.computeOnServer(s -> Clayfolk.cities().places().getFirst().center);
            server.runCommand(String.format(Locale.ROOT, "tp @a %d %d %d 180 20", c.getX(), c.getY() + 2, c.getZ() + 9));
            for (int i = 0; server.computeOnServer(s -> !Found.has(s.getPlayerList().getPlayers().getFirst(), "person")); i++) {
                if (i > 100) throw new AssertionError("they saw nobody");
                game.waitTicks(5);
            }
            game.waitTicks(12);
            game.takeScreenshot("found-toast");
            game.waitTicks(100);
            open(game);
            game.takeScreenshot("found-first");
            game.setScreen(() -> null);
            // Someone who has been everywhere.
            server.runCommand("advancement grant @p from clayfolk:clayfolk/root");
            game.waitTicks(20);
            game.computeOnClient(mc -> {
                mc.gui.toastManager().clear();
                return null;
            });
            open(game);
            game.takeScreenshot("found-all");
        }
        Clayfolk.LOG.info("Found client test passed");
    }

    private static void open(ClientGameTestContext game) {
        game.setScreen(() -> new AdvancementsScreen(net.minecraft.client.Minecraft.getInstance().getConnection().getAdvancements()));
        game.waitTicks(10);
        int[] mid = game.computeOnClient(mc -> new int[] {mc.getWindow().getScreenWidth() / 2, mc.getWindow().getScreenHeight() / 2});
        game.getInput().setCursorPos(mid[0], mid[1] - 200);
        game.waitTicks(5);
    }
}

package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.test.Play;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationGameRulesScreen;

/** The rules on their screen, and one that is changed in a running world and still holds when it is opened again. */
public final class WorldRulesClientTest implements FabricClientGameTest {
    private ClientGameTestContext game;

    @Override
    public void runTest(ClientGameTestContext context) {
        if (!Play.wanted(getClass())) return;
        game = context;
        TestSingleplayerContext save;
        try (TestSingleplayerContext world = game.worldBuilder().create()) {
            save = world;
            game.getInput().resizeWindow(1280, 720);
            TestServerContext server = world.getServer();
            server.runCommand("gamerule spawn_mobs false");
            Play.awaitCamps(game, server);
            server.runCommand("gamemode creative @a");
            server.runCommand("execute as @p run clayfolk goto");
            game.waitTicks(100);
            shape(server);
            check(shaping(server), "it does not shape an avatar");
            server.runCommand("gamerule clayfolk:clay_avatars false");
            server.runCommand("clayfolk skip 1");
            game.waitTicks(20);
            check(!shaping(server), "it still shapes its avatar");
            server.runCommand("gamerule clayfolk:clay_wars peaceful");
            server.runCommand("gamerule clayfolk:new_camps few");

            var rules = server.computeOnServer(s -> s.overworld().getGameRules());
            game.setScreen(() -> new WorldCreationGameRulesScreen(rules, x -> {}));
            game.waitTicks(5);
            game.getInput().typeChars("cla");
            game.waitTicks(5);
            game.takeScreenshot("rules-1");
            game.getInput().scroll(-30);
            game.waitTicks(5);
            game.takeScreenshot("rules-2");
            game.setScreen(() -> null);
        }
        try (TestSingleplayerContext world = save.getWorldSave().open()) {
            TestServerContext server = world.getServer();
            game.waitTicks(60);
            check(server.computeOnServer(s -> s.overworld().getGameRules().get(WorldRules.WARS)) == WorldRules.Wars.PEACEFUL, "the rule was not kept");
            shape(server);
            server.runCommand("clayfolk skip 1");
            game.waitTicks(20);
            check(!shaping(server), "the core was not told when the world was opened");
        }
        Clayfolk.LOG.info("World rules client test passed");
    }

    private void shape(TestServerContext server) {
        server.runCommand("execute as @p at @s run clayfolk giant shape");
        game.waitTicks(20);
    }

    private static boolean shaping(TestServerContext server) {
        return server.computeOnServer(s -> Clayfolk.cities().seen().cities().values().stream().anyMatch(c -> c.gems().shaping()));
    }

    private static void check(boolean ok, String problem) {
        if (!ok) throw new AssertionError(problem);
    }
}

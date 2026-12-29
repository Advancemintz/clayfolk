package dev.clayfolk.city;

import com.mojang.blaze3d.platform.InputConstants;
import dev.clayfolk.Clayfolk;
import dev.clayfolk.folk.Found;
import dev.clayfolk.test.Play;
import java.util.Locale;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.core.BlockPos;

/** Carries a notebook to a camp, and reads in it before and after. */
public final class NotesClientTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext game) {
        if (!Play.wanted(getClass())) return;
        try (TestSingleplayerContext world = game.worldBuilder().create()) {
            game.getInput().resizeWindow(1280, 720);
            var server = world.getServer();
            server.runCommand("gamerule send_command_feedback false");
            server.runCommand("time set 2000");
            server.runCommand("gamemode creative @a");
            server.runCommand("give @p clayfolk:notebook");
            game.waitTicks(20);
            game.takeScreenshot("notes-held");
            open(game);
            game.takeScreenshot("notes-new");
            game.setScreen(() -> null);
            Play.awaitCamps(game, server);
            server.runCommand("execute as @p run clayfolk goto");
            for (int i = 0; server.computeOnServer(s -> Clayfolk.cities().places().isEmpty()); i++) {
                if (i > 200) throw new AssertionError("no camp");
                game.waitTicks(5);
            }
            BlockPos c = server.computeOnServer(s -> Clayfolk.cities().places().getFirst().center);
            server.runCommand(String.format(Locale.ROOT, "tp @a %d %d %d 180 20", c.getX(), c.getY() + 2, c.getZ() + 9));
            Play.found(game, server, "smoke", "person");
            game.waitTicks(60);
            open(game);
            read(game, "notes-camp", 9);
            // Someone who has been everywhere.
            server.runOnServer(s -> Notes.CHAPTERS.forEach(x -> x.about().forEach(w -> Found.mark(s.getPlayerList().getPlayers().getFirst(), w))));
            game.waitTicks(20);
            game.computeOnClient(mc -> {
                mc.gui.toastManager().clear();
                return null;
            });
            open(game);
            read(game, "notes-full", 40);
        }
        Clayfolk.LOG.info("Notes client test passed");
    }

    private static void open(ClientGameTestContext game) {
        game.getInput().pressKey(o -> o.keyUse);
        for (int i = 0; !game.computeOnClient(mc -> mc.gui.screen() instanceof BookViewScreen); i++) {
            if (i > 20) throw new AssertionError("it does not open");
            game.waitTick();
        }
        game.waitTicks(3);
    }

    /** Turns every page, until the last one stays. */
    private static void read(ClientGameTestContext game, String name, int most) {
        int pages = game.computeOnClient(mc -> mc.player.getMainHandItem().get(net.minecraft.core.component.DataComponents.WRITTEN_BOOK_CONTENT).pages().size());
        if (pages < 2 || pages > most) throw new AssertionError(name + " has " + pages + " pages");
        for (int i = 0; i < pages; i++) {
            game.takeScreenshot(name + "-" + (char) ('a' + i));
            game.getInput().pressKey(InputConstants.KEY_PAGEDOWN);
            game.waitTicks(3);
        }
        game.setScreen(() -> null);
        game.waitTicks(3);
    }
}

package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.client.ClientFolk;
import dev.clayfolk.client.Loudness;
import dev.clayfolk.client.Murmur;
import dev.clayfolk.test.Play;
import java.util.Map;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.options.SoundOptionsScreen;
import net.minecraft.core.BlockPos;

/**
 * What a town sounds like, and how to turn it down. With ALSOFT_DRIVERS=null the sounds are really played, to
 * nobody, and the pictures have subtitles.
 */
public final class MurmurClientTest implements FabricClientGameTest {
    private ClientGameTestContext game;
    private TestServerContext server;

    @Override
    public void runTest(ClientGameTestContext context) {
        if (!Play.wanted(getClass())) return;
        game = context;
        for (Murmur.Kind k : Murmur.Kind.values()) check(game.computeOnClient(mc -> mc.getSoundManager().getSoundEvent(k.id()) != null), "the game does not know " + k.id());
        try (TestSingleplayerContext world = game.worldBuilder().create()) {
            game.getInput().resizeWindow(1280, 720);
            game.runOnClient(mc -> mc.options.showSubtitles().set(true));
            server = world.getServer();
            server.runCommand("gamerule send_command_feedback false");
            server.runCommand("gamerule spawn_mobs false");
            server.runCommand("time set 1000");
            Play.awaitCamps(game, server);
            server.runCommand("gamemode creative @a");
            server.runCommand("execute as @p run clayfolk goto");
            for (int i = 0; i < 120 && server.computeOnServer(s -> Clayfolk.cities().places().isEmpty()); i++) game.waitTicks(5);
            BlockPos c = server.computeOnServer(s -> Clayfolk.cities().places().getFirst().center);
            server.runCommand("clayfolk skip 25");
            server.runCommand("execute as @p at @s run clayfolk streets gravel");
            game.waitTicks(600);
            server.runCommand("execute as @p run tp @s " + c.getX() + " " + (c.getY() + 1) + " " + (c.getZ() + 4) + " 180 20");
            game.runOnClient(mc -> ClientFolk.crowd = 200);
            game.runOnClient(mc -> Murmur.forget());
            for (int hour = 2000; hour <= 11_000; hour += 1500) {
                server.runCommand("time set " + hour);
                game.waitTicks(160);
                if (hour == 5000) game.takeScreenshot("murmur-town");
            }
            Map<Murmur.Kind, Integer> heard = game.computeOnClient(mc -> Murmur.heard());
            int peak = game.computeOnClient(mc -> Murmur.peak()), about = game.computeOnClient(mc -> ClientFolk.all().size());
            Clayfolk.LOG.info("Audit sounds: in 1120 ticks {}, {} at once, with {} people about", heard, peak, about);
            check(about > 50 && heard.getOrDefault(Murmur.Kind.TALK, 0) > 10, "a town of " + about + " is silent: " + heard);
            check(peak <= Murmur.MOST, peak + " at once");
            // Some days nobody has anything to build. Whoever does is heard.
            server.runCommand("gamemode spectator @a");
            int seen = 0;
            for (int i = 0; i < 25 && seen < 5 && game.computeOnClient(mc -> Murmur.heard()).getOrDefault(Murmur.Kind.HAMMER, 0) == 0; i++) {
                if (i == 4) server.runCommand("execute positioned " + c.getX() + " " + c.getY() + " " + c.getZ() + " run clayfolk grow 2");
                net.minecraft.world.phys.Vec3 at = game.computeOnClient(mc -> ClientFolk.all().stream().filter(m -> m.act == Scene.Act.BUILD || m.act == Scene.Act.LAY).map(m -> m.position()).findFirst().orElse(null));
                if (at != null) {
                    seen++;
                    server.runCommand("execute as @p run tp @s " + at.x + " " + (at.y + 2) + " " + (at.z + 3) + " 180 30");
                }
                game.waitTicks(40);
            }
            Clayfolk.LOG.info("Audit hammers: someone was building {} times, and {}", seen, game.computeOnClient(mc -> Murmur.heard()));
            check(seen < 5 || game.computeOnClient(mc -> Murmur.heard()).containsKey(Murmur.Kind.HAMMER), "nobody was heard building");
            server.runCommand("gamemode creative @a");

            // The slider is where the others are, and at nothing there is nothing.
            game.setScreen(() -> new SoundOptionsScreen(null, net.minecraft.client.Minecraft.getInstance().options));
            game.waitTicks(5);
            for (int i = 0; i < 12; i++) game.getInput().scroll(-10);
            game.waitTicks(5);
            game.takeScreenshot("murmur-options");
            check(game.computeOnClient(mc -> mc.gui.screen().children().stream().anyMatch(x -> x instanceof net.minecraft.client.gui.components.OptionsList l && l.findOption(Loudness.OPTION) != null)), "no slider");
            game.runOnClient(mc -> Loudness.OPTION.set(0.0));
            game.setScreen(() -> null);
            game.runOnClient(mc -> {
                Murmur.forget();
                Loudness.OPTION.set(0.7);
                Loudness.load();
            });
            check(game.computeOnClient(mc -> Loudness.OPTION.get()) == 0, "it was not kept");
            game.waitTicks(200);
            check(game.computeOnClient(mc -> Murmur.heard()).isEmpty(), "still heard");
            game.runOnClient(mc -> {
                Loudness.OPTION.set(1.0);
                Loudness.save();
                ClientFolk.crowd = 0;
                mc.options.showSubtitles().set(false);
            });
        }
        Clayfolk.LOG.info("Murmur client test passed");
    }

    private static void check(boolean ok, String problem) {
        if (!ok) throw new AssertionError(problem);
    }
}

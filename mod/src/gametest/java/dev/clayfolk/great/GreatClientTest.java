package dev.clayfolk.great;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.test.Play;
import dev.clayfolk.under.UnderContent;
import java.util.Locale;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** Goes to the Great Kiln in a real game, waits for it to be put up, sets the four cones in its door, and takes pictures outside and in the hall. */
public final class GreatClientTest implements FabricClientGameTest {
    private ClientGameTestContext game;
    private TestSingleplayerContext world;
    private TestServerContext server;

    @Override
    public void runTest(ClientGameTestContext game) {
        if (!Play.wanted(getClass())) return;
        this.game = game;
        var builder = game.worldBuilder().setUseConsistentSettings(false).adjustSettings(w -> {
            w.setSeed(System.getenv().getOrDefault("CLAYFOLK_SEEDS", "clay").split(",")[0]);
            w.setGameMode(net.minecraft.client.gui.screens.worldselection.WorldCreationUiState.SelectedGameMode.CREATIVE);
            w.setAllowCommands(true);
        });
        try (TestSingleplayerContext world = builder.create()) {
            this.world = world;
            game.getInput().resizeWindow(1600, 900);
            game.runOnClient(mc -> mc.options.fovEffectScale().set(0.0));
            server = world.getServer();
            server.runCommand("gamerule send_command_feedback false");
            server.runCommand("time set 6000");
            server.runCommand("weather clear");
            server.runCommand("execute as @p run clayfolk below great");
            game.waitTicks(40);
            until(900, s -> Great.of(below(s)) != null && Great.of(below(s)).built(), "for the Great Kiln to be put up");
            Great g = server.computeOnServer(s -> Great.of(below(s)));
            Vec3 mid = Vec3.atBottomCenterOf(g.at.above());
            Clayfolk.LOG.info("Great Kiln client test: the Great Kiln at {}", g.at);
            eyes(mid.add(0, 1.7, Great.OUT + 9), mid.add(0, 2.5, Great.OUT));
            until(400, s -> g.legion(below(s)).size() >= Great.ALCOVES, "for the Legion in its wall");
            shot("great-kiln-door");
            eyes(mid.add(1.5, 2.2, Great.OUT + 3.2), mid.add(-2, 2.6, Great.OUT));
            shot("great-kiln-seats");
            server.runCommand("gamemode spectator @a");
            eyes(mid.add(30, 14, Great.OUT + 44), mid.add(0, 16, 0));
            shot("great-kiln");
            eyes(mid.add(-60, 50, -70), mid.add(0, 14, 0));
            shot("great-kiln-from-above");
            server.runCommand("time set 18000");
            game.waitTicks(20);
            eyes(mid.add(30, 16, Great.OUT + 50), mid.add(0, 20, 0));
            shot("great-kiln-by-night");
            server.runCommand("time set 6000");
            // The four cones, one after another, by the hand of whoever is there.
            server.runCommand("gamemode creative @a");
            eyes(mid.add(0, 1.7, Great.OUT + 5), mid.add(0, 3, Great.OUT));
            for (int k = 0; k < 4; k++) {
                int cone = k + 1;
                int[] s = Great.SEAT_AT[k];
                boolean went = server.computeOnServer(srv -> {
                    ServerPlayer p = srv.getPlayerList().getPlayers().getFirst();
                    return Great.seat(below(srv), g.at.offset(s[0], s[1], s[2]), cone, p);
                });
                if (!went) throw new AssertionError("cone " + cone + " did not go into its seat");
                game.waitTicks(10);
                if (k == 2) shot("great-kiln-three-cones");
            }
            if (!server.computeOnServer(s -> Great.open(below(s)))) throw new AssertionError("four cones did not open the door");
            game.waitTicks(10);
            shot("great-kiln-open");
            eyes(mid.add(0, 1.7, Great.HALL - 1.5), mid.add(0, 3, 0));
            shot("hall-from-the-door");
            server.runCommand("gamemode spectator @a");
            eyes(mid.add(-14, 9, 12), mid.add(6, 0, -4));
            shot("hall");
            eyes(mid.add(0, 1.2, 0), mid.add(3, 30, 3));
            shot("hall-cone-from-below");
            // One of those who stand in the wall, from close by.
            java.util.List<Double> who = server.computeOnServer(s -> g.legion(below(s)).stream().findFirst().map(x -> java.util.List.of(x.getX(), x.getY(), x.getZ())).orElseThrow());
            Vec3 w = new Vec3(who.get(0), who.get(1), who.get(2));
            Vec3 in = mid.subtract(w).multiply(1, 0, 1).normalize();
            eyes(w.add(in.scale(4.5)).add(0, 1.9, 0), w.add(0, 1.2, 0));
            shot("legion-in-the-wall");
            eyes(mid.add(5, 5, 5), mid.add(0, -0.5, 0));
            shot("hall-floor");
        }
        Clayfolk.LOG.info("GreatClientTest passed");
    }

    private static ServerLevel below(MinecraftServer s) {
        return s.getLevel(UnderContent.UNDERCLAY);
    }

    /** Puts the eyes at one place and looks at another. The game aims from the feet, so both are lowered by as much as the eyes are higher. */
    private void eyes(Vec3 from, Vec3 at) {
        server.runCommand(String.format(Locale.ROOT, "execute as @a at @s run tp @s %.2f %.2f %.2f facing %.2f %.2f %.2f", from.x, from.y - 1.62, from.z, at.x, at.y - 1.62, at.z));
        game.waitTicks(20);
        world.getConnection().waitForChunksRender();
    }

    private void shot(String name) {
        game.getInput().pressKey(o -> o.keyToggleGui);
        game.waitTicks(2);
        game.takeScreenshot(name);
        game.getInput().pressKey(o -> o.keyToggleGui);
        game.waitTicks(1);
    }

    private void until(int tries, java.util.function.Predicate<MinecraftServer> done, String what) {
        for (int i = 0; i < tries; i++) {
            if (server.computeOnServer(done::test)) return;
            game.waitTicks(5);
        }
        game.takeScreenshot("failed");
        throw new AssertionError("waited in vain " + what);
    }
}

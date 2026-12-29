package dev.clayfolk.court;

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
import net.minecraft.world.phys.Vec3;

/** Goes to the Kaolin Court in a real game, waits for it to be put up and for its people, and takes pictures outside and in the hall. */
public final class CourtClientTest implements FabricClientGameTest {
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
            server.runCommand("execute as @p run clayfolk below court");
            game.waitTicks(40);
            until(600, s -> Court.of(below(s)) != null && Court.of(below(s)).built(), "for the Court to be put up");
            Court c = server.computeOnServer(s -> Court.of(below(s)));
            // Its people are there for somebody who is near, not for a spectator.
            Vec3 mid = Vec3.atBottomCenterOf(c.at.above());
            eyes(mid.add(0, 1.7, Court.RIM - 2), mid.add(0, 1.6, 0));
            until(400, s -> c.people(below(s), true).size() >= Court.PEOPLE, "for the Court's people");
            until(400, s -> !Throne.here(below(s), c).isEmpty(), "for the Empress");
            Clayfolk.LOG.info("Court client test: the Court at {} has {} people", c.at, server.computeOnServer(s -> c.people(below(s), true).size()));
            game.waitTicks(40);
            shot("court-from-the-gate");
            server.runCommand("gamemode spectator @a");
            eyes(mid.add(14, 12, Court.REACH + 26), mid.add(0, 8, 0));
            shot("court");
            eyes(mid.add(-34, 30, -30), mid.add(0, 4, 0));
            shot("court-from-above");
            eyes(mid.add(40, 6, -60), mid.add(0, 10, 0));
            shot("court-on-the-heights");
            eyes(mid.add(0, 2.6, Court.HALL_FRONT - 1.5), mid.add(0, 2.2, Court.HALL_BACK));
            shot("hall-of-mirrors");
            eyes(mid.add(-4.2, 3.2, Court.HALL_BACK + 1.8), mid.add(3, 1.5, 4));
            shot("hall-from-the-back");
            // The Empress, where she waits.
            java.util.List<Double> she = server.computeOnServer(s -> Throne.here(below(s), c).stream().findFirst().map(x -> java.util.List.of(x.getX(), x.getY(), x.getZ())).orElseThrow());
            Vec3 e = new Vec3(she.get(0), she.get(1), she.get(2));
            eyes(e.add(1.2, 2.0, 5.5), e.add(0, 1.5, 0));
            shot("empress-in-her-hall");
            eyes(e.add(-1.6, 1.9, 2.6), e.add(0, 1.7, 0));
            shot("empress");
            // Whoever of the Court is nearest the door of the hall, from close by.
            Vec3 door = mid.add(0, 0, Court.HALL_FRONT + 2);
            java.util.List<Double> who = server.computeOnServer(s -> c.people(below(s), true).stream().min(java.util.Comparator.comparingDouble(x -> x.distanceToSqr(door)))
                    .map(x -> java.util.List.of(x.getX(), x.getY(), x.getZ())).orElseThrow());
            Vec3 w = new Vec3(who.get(0), who.get(1), who.get(2));
            Vec3 back = door.subtract(w).multiply(1, 0, 1);
            back = back.lengthSqr() < 0.3 ? new Vec3(0, 0, 1) : back.normalize();
            eyes(w.add(back.scale(2.4)).add(0, 2.0, 0), w.add(0, 1.4, 0));
            shot("courtier");
            eyes(mid.add(1.5, 2.2, -Court.RIM + 3), mid.add(0, 0.5, -Court.REACH));
            shot("the-tongue");
        }
        Clayfolk.LOG.info("CourtClientTest passed");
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

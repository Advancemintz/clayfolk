package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.test.Play;
import dev.clayfolk.test.WallClientTest;
import java.util.Locale;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** Goes to the nearest seep of a real world and looks at it, at the well under it, at those who come up, and at a city's breach. */
public final class SeepClientTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext game) {
        if (!Play.wanted(getClass())) return;
        // A world with real ground: a flat one is too shallow for a vein.
        var builder = game.worldBuilder().setUseConsistentSettings(false).adjustSettings(w -> {
            w.setSeed(System.getenv().getOrDefault("CLAYFOLK_SEEDS", "clay").split(",")[0]);
            w.setGameMode(net.minecraft.client.gui.screens.worldselection.WorldCreationUiState.SelectedGameMode.CREATIVE);
            w.setAllowCommands(true);
        });
        try (TestSingleplayerContext world = builder.create()) {
            game.getInput().resizeWindow(1600, 900);
            TestServerContext server = world.getServer();
            server.runCommand("time set 1000");
            server.runCommand("weather clear");
            Play.awaitCamps(game, server);
            BlockPos seep = server.computeOnServer(s -> Clayfolk.cities().nearestSeep(me(s).getX(), me(s).getZ(), 4000));
            if (seep == null) throw new AssertionError("no seep within 4,000 blocks of where the world starts");
            int far = server.computeOnServer(s -> (int) Math.hypot(seep.getX() - me(s).getX(), seep.getZ() - me(s).getZ()));
            Clayfolk.LOG.info("Seep client test: the nearest seep is {} blocks off, at {}", far, seep);
            // Someone who is really there: nothing is laid for one who only watches.
            server.runCommand("gamemode creative @a");
            server.runCommand(String.format(Locale.ROOT, "tp @a %d 140 %d", seep.getX() + 12, seep.getZ() + 12));
            for (int i = 0; server.computeOnServer(s -> Clayfolk.cities().laidSeeps().isEmpty()); i++) {
                if (i > 400) throw new AssertionError("the seep was not laid: " + server.computeOnServer(s -> Clayfolk.cities().seepState() + ", player at " + me(s).position()));
                game.waitTicks(5);
            }
            Seeps.Laid laid = server.computeOnServer(s -> Clayfolk.cities().laidSeeps().getFirst());
            Clayfolk.LOG.info("Seep client test: laid {}", laid);
            server.runCommand("gamemode spectator @a");
            WallClientTest.shoot(game, world, laid.top(), 7, 3.5, 0.8, Vec3.ZERO, "seep");
            server.runOnServer(s -> Wildlife.pack(s.overworld(), laid.top().offset(1, 0, 1), 3, laid.top()));
            game.waitTicks(20);
            WallClientTest.shoot(game, world, laid.top(), 3.5, 1.6, 2.2, Vec3.ZERO, "seep-strays");

            // Down in the well.
            server.runCommand("gamemode creative @a");
            server.runCommand("effect give @a minecraft:night_vision 600 0 true");
            BlockPos crack = laid.crack(), stand = crack.relative(laid.facing(), 6);
            server.runCommand(String.format(Locale.ROOT, "tp @a %.2f %d %.2f facing %.2f %.2f %.2f", stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5, crack.getX() + 0.5, crack.getY() + 0.8, crack.getZ() + 0.5));
            game.waitTicks(40);
            world.getConnection().waitForChunksRender();
            if (!server.computeOnServer(s -> s.overworld().noCollision(me(s)))) throw new AssertionError("a player does not fit in the well");
            shot(game, "seep-well");
            server.runCommand("effect clear @a");
            game.waitTicks(10);
            shot(game, "seep-well-dark");

            // A city that dug through.
            server.runCommand("execute as @p run clayfolk goto");
            server.runCommand("gamemode spectator @a");
            for (int i = 0; server.computeOnServer(s -> Clayfolk.cities().places().isEmpty()); i++) {
                if (i > 200) throw new AssertionError("no camp");
                game.waitTicks(5);
            }
            int city = server.computeOnServer(s -> Clayfolk.cities().places().getFirst().city);
            server.runOnServer(s -> Clayfolk.cities().join(city, 25));
            server.runCommand("execute as @p at @s run clayfolk mine");
            for (int i = 0; server.computeOnServer(s -> Clayfolk.cities().mouth(city) == null); i++) {
                if (i > 60) throw new AssertionError("no mine");
                game.waitTicks(5);
            }
            server.runOnServer(s -> Clayfolk.cities().cityAct("breach", city));
            for (int i = 0; server.computeOnServer(s -> Clayfolk.cities().laidSeeps().stream().noneMatch(Seeps.Laid::breach)); i++) {
                if (i > 100) throw new AssertionError("no breach: " + server.computeOnServer(s -> Clayfolk.cities().view().cities().get(city).tools().mine()));
                game.waitTicks(5);
            }
            Vec3 mouth = server.computeOnServer(s -> Clayfolk.cities().mouth(city));
            if (mouth == null) throw new AssertionError("the mine went away when it broke through");
            Seeps.Laid breach = server.computeOnServer(s -> Clayfolk.cities().laidSeeps().stream().filter(Seeps.Laid::breach).findFirst().orElseThrow());
            // From behind the mine, looking over it into the pit.
            double way = Math.atan2(-breach.facing().getStepZ(), -breach.facing().getStepX());
            WallClientTest.shoot(game, world, BlockPos.containing(mouth), 2.2, 1.5, way + Math.PI + 0.5, Vec3.ZERO, "seep-breach");
            WallClientTest.shoot(game, world, breach.top(), 1.3, 0.9, way + Math.PI, new Vec3(0, -0.6, 0), "seep-breach-near");
        }
        Clayfolk.LOG.info("Seep client test passed");
    }

    private static ServerPlayer me(net.minecraft.server.MinecraftServer s) {
        return s.getPlayerList().getPlayers().getFirst();
    }

    private static void shot(ClientGameTestContext game, String name) {
        game.getInput().pressKey(o -> o.keyToggleGui);
        game.waitTicks(2);
        game.takeScreenshot(name);
        game.getInput().pressKey(o -> o.keyToggleGui);
        game.waitTicks(1);
    }
}

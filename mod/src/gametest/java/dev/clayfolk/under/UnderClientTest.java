package dev.clayfolk.under;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.folk.Shrinking;
import dev.clayfolk.test.Play;
import dev.clayfolk.under.Lands.Land;
import java.util.Locale;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/** Goes down through a crack as a real player with nothing but the keys, looks at every land, and comes back. */
public final class UnderClientTest implements FabricClientGameTest {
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
            // Flying fast would bend the pictures.
            game.runOnClient(mc -> mc.options.fovEffectScale().set(0.0));
            server = world.getServer();
            server.runCommand("gamerule send_command_feedback false");
            server.runCommand("time set 6000");
            server.runCommand("weather clear");
            if (!server.computeOnServer(s -> s.getLevel(UnderContent.UNDERCLAY) != null)) throw new AssertionError("a real world has no Underclay");

            // A crack in a wall of stone, and a walk into it.
            BlockPos at = server.computeOnServer(s -> {
                ServerPlayer p = me(s);
                return s.overworld().getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.blockPosition().offset(6, 0, 6));
            });
            int x = at.getX(), y = at.getY(), z = at.getZ();
            server.runCommand(String.format("fill %d %d %d %d %d %d stone", x - 3, y - 1, z - 4, x + 3, y - 1, z + 1));
            server.runCommand(String.format("fill %d %d %d %d %d %d air", x - 3, y, z - 4, x + 3, y + 4, z));
            server.runCommand(String.format("fill %d %d %d %d %d %d stone", x - 3, y, z + 1, x + 3, y + 3, z + 1));
            server.runCommand(String.format("setblock %d %d %d clayfolk:crack[facing=north]", x, y, z + 1));
            server.runCommand("gamemode survival @a");
            server.runCommand(String.format(Locale.ROOT, "tp @a %.2f %d %.2f 0 15", x + 0.5, y, z - 1.5));
            game.waitTicks(20);
            world.getConnection().waitForChunksRender();
            shot("under-crack");

            // Too big.
            game.getInput().holdKeyFor(o -> o.keyUp, 40);
            game.waitTicks(5);
            if (!server.computeOnServer(s -> me(s).level() == s.overworld())) throw new AssertionError("walked through a crack at full size");
            shot("under-crack-too-big");

            // Small.
            // Drinking it is another test's business.
            server.runOnServer(s -> Shrinking.small(me(s), Shrinking.TIME));
            until(40, s -> Shrinking.small(me(s)), "to be small");
            server.runCommand(String.format(Locale.ROOT, "tp @a %.2f %d %.2f 0 0", x + 0.5, y, z - 0.6));
            game.waitTicks(10);
            shot("under-crack-small");
            int left = server.computeOnServer(s -> Shrinking.left(me(s)));
            game.getInput().holdKeyFor(o -> o.keyUp, 60);
            until(40, s -> Travel.below(me(s).level()), "to be below");
            game.waitTicks(40);
            world.getConnection().waitForChunksRender();
            if (server.computeOnServer(s -> Shrinking.small(me(s)))) throw new AssertionError("still small below");
            if (!game.computeOnClient(mc -> mc.player.getBbHeight() > 1.5f && mc.level.dimension() == UnderContent.UNDERCLAY)) throw new AssertionError("the player's own game has not noticed");
            shot("under-arrived");
            // Step back and turn round to see the root.
            Doors.Door door = server.computeOnServer(s -> Doors.of(s).all().iterator().next());
            Direction out = door.facing().getOpposite(), right = out.getClockWise();
            Vec3 light = Vec3.atBottomCenterOf(door.below()).add(right.getStepX() * 0.5, 0, right.getStepZ() * 0.5);
            look(light.add(out.getStepX() * 9, 0, out.getStepZ() * 9), 0, light.add(0, 3, 0));
            shot("under-root");
            look(light.add(out.getStepX() * 44 + right.getStepX() * 16, 0, out.getStepZ() * 44 + right.getStepZ() * 16), 4, light.add(0, 30, 0));
            shot("under-root-far");

            // Back through the light, by walking.
            look(light.add(out.getStepX() * 2, 0, out.getStepZ() * 2), 0, light.add(0, 1.6, 0));
            game.getInput().holdKeyFor(o -> o.keyUp, 40);
            until(40, s -> !Travel.below(me(s).level()), "to be back above");
            game.waitTicks(20);
            int now = server.computeOnServer(s -> Shrinking.left(me(s)));
            if (!server.computeOnServer(s -> Shrinking.small(me(s))) || now > left || now < left - 300) throw new AssertionError("came back with " + now + " ticks of being small, and went with " + left);
            world.getConnection().waitForChunksRender();
            shot("under-back");

            // Every land.
            server.runCommand("gamemode spectator @a");
            for (Land land : Land.values()) {
                BlockPos spot = server.computeOnServer(s -> find(s.getLevel(UnderContent.UNDERCLAY), land));
                if (spot == null) throw new AssertionError("no " + land + " anywhere");
                Clayfolk.LOG.info("Under client test: {} at {}", land, spot);
                for (int turn = 0; turn < 2; turn++) {
                    server.runCommand(String.format(Locale.ROOT, "execute in clayfolk:underclay run tp @a %d %d %d %d %d", spot.getX(), spot.getY() + (turn == 0 ? 14 : 40), spot.getZ(), turn * 135, turn == 0 ? 18 : 35));
                    game.waitTicks(60);
                    world.getConnection().waitForChunksRender();
                    shot("under-" + land.id() + (turn == 0 ? "" : "-high"));
                }
            }
            // And a cave.
            BlockPos cave = server.computeOnServer(s -> cave(s.getLevel(UnderContent.UNDERCLAY)));
            if (cave != null) {
                server.runCommand("gamemode creative @a");
                server.runCommand(String.format(Locale.ROOT, "execute in clayfolk:underclay run tp @a %d %d %d 40 10", cave.getX(), cave.getY(), cave.getZ()));
                server.runCommand("effect give @a minecraft:night_vision 60 0 true");
                game.waitTicks(60);
                world.getConnection().waitForChunksRender();
                shot("under-cave");
            }
        }
        Clayfolk.LOG.info("Under client test passed");
    }

    private static ServerPlayer me(net.minecraft.server.MinecraftServer s) {
        return s.getPlayerList().getPlayers().getFirst();
    }

    /** A place well inside a land, as near to where the world starts as there is one. */
    private static BlockPos find(ServerLevel below, Land land) {
        Lands lands = ((UnderGenerator) below.getChunkSource().getGenerator()).lands();
        double toKiln = Math.atan2(lands.kilnZ, lands.kilnX);
        for (int far = 0; far <= 7000; far += 40) {
            for (int side = 0; side <= 12; side++) {
                for (int sign = -1; sign <= 1; sign += 2) {
                    double a = toKiln + sign * side * 0.05;
                    int x = (int) (lands.kilnX - Math.cos(a) * (Lands.KILN_FAR - far)), z = (int) (lands.kilnZ - Math.sin(a) * (Lands.KILN_FAR - far));
                    boolean all = true;
                    for (int dx = -60; dx <= 60 && all; dx += 30) for (int dz = -60; dz <= 60 && all; dz += 30) all = lands.land(x + dx, z + dz) == land;
                    if (all) return new BlockPos(x, lands.height(x, z), z);
                }
            }
        }
        return null;
    }

    private static BlockPos cave(ServerLevel below) {
        Lands lands = ((UnderGenerator) below.getChunkSource().getGenerator()).lands();
        for (int x = 0; x < 200; x += 3) {
            for (int z = 0; z < 200; z += 3) {
                int top = lands.height(x, z);
                for (int y = 20; y < top - 12; y++) {
                    boolean room = true;
                    for (int d = 0; d < 14 && room; d++) room = below.getBlockState(new BlockPos(x + d, y + 1, z + d)).isAir() && below.getBlockState(new BlockPos(x, y, z)).isAir();
                    if (room) return new BlockPos(x, y, z);
                }
            }
        }
        return null;
    }

    /** Stands on the ground at this place, a little higher if asked, and looks at another. */
    private void look(Vec3 from, int higher, Vec3 at) {
        int y = server.computeOnServer(s -> me(s).level().getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(from.x), (int) Math.floor(from.z)));
        // In the world they are in, which is not always the one commands start from.
        server.runCommand(String.format(Locale.ROOT, "execute as @a at @s run tp @s %.2f %d %.2f facing %.2f %.2f %.2f", from.x, y + higher, from.z, at.x, at.y, at.z));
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

    private void until(int tries, java.util.function.Predicate<net.minecraft.server.MinecraftServer> done, String what) {
        for (int i = 0; i < tries; i++) {
            if (server.computeOnServer(done::test)) return;
            game.waitTicks(5);
        }
        String where = server.computeOnServer(s -> me(s).level().dimension().identifier() + " " + me(s).position() + ", on " + me(s).level().getBlockState(me(s).blockPosition().below()).getBlock() + ", in " + me(s).level().getBlockState(me(s).blockPosition()).getBlock());
        String around = server.computeOnServer(s -> {
            StringBuilder out = new StringBuilder(" doors " + Doors.of(s).all());
            BlockPos at = me(s).blockPosition();
            for (int y = at.getY() + 3; y >= at.getY() - 1; y--) {
                out.append(" y").append(y).append(':');
                for (int z = at.getZ() - 3; z <= at.getZ() + 1; z++) out.append(' ').append(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(me(s).level().getBlockState(new BlockPos(at.getX(), y, z)).getBlock()).getPath());
            }
            return out.toString();
        });
        throw new AssertionError("waited in vain " + what + ", at " + where + around);
    }
}

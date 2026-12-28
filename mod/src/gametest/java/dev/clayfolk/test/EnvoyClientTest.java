package dev.clayfolk.test;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.city.Scene;
import dev.clayfolk.city.Trip;
import dev.clayfolk.client.ClientFolk;
import dev.clayfolk.folk.SoldierMob;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** Watches envoys set out, walk across country, and talk at a rival's fire. Set CLAYFOLK_SEEDS to a seed for real terrain. */
public final class EnvoyClientTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext game) {
        if (!Play.wanted(getClass())) return;
        String seed = System.getenv("CLAYFOLK_SEEDS");
        var builder = game.worldBuilder();
        if (seed != null && !seed.isBlank()) builder.setUseConsistentSettings(false).adjustSettings(w -> {
            w.setSeed(seed.split(",")[0]);
            w.setGameMode(net.minecraft.client.gui.screens.worldselection.WorldCreationUiState.SelectedGameMode.CREATIVE);
            w.setAllowCommands(true);
        });
        try (TestSingleplayerContext world = builder.create()) {
            game.getInput().resizeWindow(1600, 900);
            var server = world.getServer();
            server.runCommand("time set 1000");
            Play.awaitCamps(game, server);
            server.runCommand("execute as @p run clayfolk goto");
            server.runCommand("gamemode spectator @a");
            for (int i = 0; server.computeOnServer(s -> Clayfolk.cities().places().isEmpty()); i++) {
                if (i > 200) throw new AssertionError("no camp: " + server.computeOnServer(s -> Clayfolk.cities().describe()));
                game.waitTicks(5);
            }
            server.runCommand("clayfolk skip 6"); // a new camp cannot spare anyone
            game.waitTicks(20);
            server.runCommand("execute as @p at @s run clayfolk envoys");
            for (int i = 0; game.computeOnClient(mc -> ClientFolk.envoys().size()) < 2; i++) {
                if (i > 100) throw new AssertionError("no envoys to be seen: " + server.computeOnServer(s -> Clayfolk.cities().describe()));
                game.waitTicks(5);
            }
            Trip t = trip(world);
            watch(game, world, "envoys-out", 0);
            watch(game, world, "envoys-road", (long) (t.walk() * 0.3));
            Scene.Pose there = watch(game, world, "envoys-talk", t.walk() + 20);
            if (there.act() != Scene.Act.IDLE) throw new AssertionError("not talking: " + there);
            double pace = server.computeOnServer(s -> Clayfolk.cities().pace().mean());
            Clayfolk.LOG.info("Envoys: {} of {} legs found, answer {}, {} ms a tick", trip(world).ways().size(), t.legs(), trip(world).answer(), pace);
        }
        Clayfolk.LOG.info("Envoy client test passed");
    }

    /** There may be caravans about as well. */
    private static Trip envoys() {
        return Clayfolk.cities().trips().stream().filter(t -> t.what() == Trip.What.ENVOYS).findFirst().orElseThrow();
    }

    private static Trip trip(TestSingleplayerContext world) {
        return world.getServer().computeOnServer(s -> envoys());
    }

    /** Lets time pass until they have walked for {@code after}, and goes along with them. */
    private static Scene.Pose watch(ClientGameTestContext game, TestSingleplayerContext world, String name, long after) {
        var server = world.getServer();
        Trip t = trip(world);
        // Be there first, or they would leave everyone's sight.
        Vec3 to = server.computeOnServer(s -> {
            Scene.Pose p = t.pose(0, Math.max(Clayfolk.cities().clock(), t.left() + after));
            return new Vec3(p.x(), 0, p.z());
        });
        if (after > 0) {
            server.runCommand("tp @a " + to.x + " 90 " + to.z);
            server.runOnServer(s -> Clayfolk.cities().skipTo(t.left() + after));
        }
        for (int i = 0; game.computeOnClient(mc -> ClientFolk.envoys().size()) < 2; i++) {
            if (i > 200) throw new AssertionError(name + ": envoys are not shown");
            game.waitTicks(5);
        }
        game.waitTicks(100); // for the way to be found
        if (name.equals("envoys-talk")) atTheFire(game, world);
        // Where they will be once the picture is taken.
        Scene.Pose p = server.computeOnServer(s -> envoys().pose(0, Clayfolk.cities().clock() + 60));
        BlockPos at = server.computeOnServer(s -> s.overworld().getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(p.x(), 0, p.z())));
        Vec3 way = t.b().subtract(t.a()).normalize();
        double side = Math.atan2(way.z, way.x) + 0.9;
        WallClientTest.shoot(game, world, at, 3.2, 1.3, side, new Vec3(0, 0.2, 0), name);
        List<SoldierMob> shown = game.computeOnClient(mc -> ClientFolk.envoys());
        if (shown.size() != 2) throw new AssertionError(name + ": " + shown.size() + " envoys are shown");
        long flags = shown.stream().filter(m -> !m.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD).isEmpty()).count();
        if (flags != (trip(world).answer() == 0 ? 0 : 1)) throw new AssertionError(name + ": " + flags + " flags");
        Map<Vec3, Trip> real = server.computeOnServer(s -> Clayfolk.cities().envoys());
        for (SoldierMob m : shown) {
            double off = real.keySet().stream().mapToDouble(v -> v.distanceTo(m.position())).min().orElse(99);
            if (off > 1.5) throw new AssertionError(name + ": drawn " + off + " blocks from where the server has them");
        }
        Clayfolk.LOG.info("Envoys {}: at {}, flags {}", name, p, flags);
        return p;
    }

    private static void atTheFire(ClientGameTestContext game, TestSingleplayerContext world) {
        var server = world.getServer();
        // The rival's city gets its place in the world only now that somebody is near.
        double off = 99;
        for (int i = 0; i < 60 && off > 4; i++) {
            game.waitTicks(5);
            off = server.computeOnServer(s -> {
                Scene.Pose p = envoys().pose(0, Clayfolk.cities().clock());
                return Clayfolk.cities().places().stream().mapToDouble(x -> Math.hypot(x.center.getX() + 0.5 - p.x(), x.center.getZ() + 0.5 - p.z())).min().orElse(99);
            });
        }
        if (off > 4) throw new AssertionError("they talk " + off + " blocks from the nearest fire");
    }
}

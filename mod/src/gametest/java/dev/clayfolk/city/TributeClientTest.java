package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.client.ClientFolk;
import dev.clayfolk.folk.SoldierMob;
import dev.clayfolk.test.Play;
import dev.clayfolk.test.WallClientTest;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/** Watches two envoys carry clay to a rival. */
public final class TributeClientTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext game) {
        if (!Play.wanted(getClass())) return;
        try (TestSingleplayerContext world = game.worldBuilder().create()) {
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
            server.runCommand("execute as @p at @s run clayfolk offer");
            await(game, world);
            Trip t = server.computeOnServer(s -> envoys());
            if (t == null || t.load().empty()) throw new AssertionError("they carry nothing: " + t);
            long when = t.left() + (long) (t.walk() * 0.3);
            Vec3 to = server.computeOnServer(s -> {
                Scene.Pose p = t.pose(0, when);
                return new Vec3(p.x(), 0, p.z());
            });
            server.runCommand("tp @a " + to.x + " 90 " + to.z);
            server.runOnServer(s -> Clayfolk.cities().skipTo(when));
            await(game, world);
            game.waitTicks(120); // for the way to be found
            List<SoldierMob> shown = game.computeOnClient(mc -> ClientFolk.envoys());
            for (var item : List.of(Items.CLAY, Items.BANNER.pick(net.minecraft.world.item.DyeColor.WHITE))) {
                if (shown.stream().filter(m -> m.getItemBySlot(EquipmentSlot.HEAD).is(item)).count() != 1) throw new AssertionError("nobody carries " + item);
            }
            Scene.Pose p = server.computeOnServer(s -> envoys().pose(0, Clayfolk.cities().clock() + 60));
            BlockPos at = server.computeOnServer(s -> s.overworld().getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(p.x(), 0, p.z())));
            Vec3 way = t.b().subtract(t.a()).normalize();
            WallClientTest.shoot(game, world, at, 3.2, 1.3, Math.atan2(way.z, way.x) + 0.9, new Vec3(0, 0.2, 0), "tribute-road");
        }
        Clayfolk.LOG.info("Tribute client test passed");
    }

    private static Trip envoys() {
        return Clayfolk.cities().trips().stream().filter(t -> t.what() == Trip.What.ENVOYS).findFirst().orElse(null);
    }

    private static void await(ClientGameTestContext game, TestSingleplayerContext world) {
        for (int i = 0; game.computeOnClient(mc -> ClientFolk.envoys().size()) < 2; i++) {
            if (i > 200) throw new AssertionError("no envoys to be seen: " + world.getServer().computeOnServer(s -> Clayfolk.cities().describe()));
            game.waitTicks(5);
        }
    }
}

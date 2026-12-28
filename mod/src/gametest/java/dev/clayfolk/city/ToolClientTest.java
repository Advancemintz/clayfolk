package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.client.ClientFolk;
import dev.clayfolk.test.Play;
import dev.clayfolk.test.WallClientTest;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.Vec3;

/** Looks at people with tools in their hands and on their heads, and at the tools nobody is using. */
public final class ToolClientTest implements FabricClientGameTest {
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
            server.runCommand("clayfolk skip 1");
            game.waitTicks(20);
            int city = server.computeOnServer(s -> Clayfolk.cities().places().getFirst().city);
            server.runOnServer(s -> Clayfolk.cities().join(city, 15));
            server.runCommand("execute as @p at @s run clayfolk tools");
            for (int i = 0; server.computeOnServer(s -> Clayfolk.cities().rack(city) == null); i++) {
                if (i > 60) throw new AssertionError("no tools laid out: " + server.computeOnServer(s -> Clayfolk.cities().view().cities().get(city).tools()));
                game.waitTicks(5);
            }
            Vec3 rack = server.computeOnServer(s -> Clayfolk.cities().rack(city));
            WallClientTest.shoot(game, world, BlockPos.containing(rack), 2.2, 1.6, 0.6, Vec3.ZERO, "tools-rack");
            follow(game, world, city, "tools-shovel", EquipmentSlot.MAINHAND, Tool.SHOVEL.item, p -> p.act() == Scene.Act.DIG && p.carry() == Scene.Carry.SHOVEL);
            follow(game, world, city, "tools-pot", EquipmentSlot.HEAD, Tool.POT.item, p -> p.carry() == Scene.Carry.FULL_POT);
            follow(game, world, city, "tools-trowel", EquipmentSlot.MAINHAND, Tool.TROWEL.item, p -> p.act() == Scene.Act.BUILD && p.carry() == Scene.Carry.TROWEL);
            double pace = server.computeOnServer(s -> Clayfolk.cities().pace().mean());
            Clayfolk.LOG.info("Tools: {} ms a tick", pace);
        }
        Clayfolk.LOG.info("Tool client test passed");
    }

    /** Waits until someone is about to do this for a while, and goes to look. */
    private static void follow(ClientGameTestContext game, TestSingleplayerContext world, int city, String name, EquipmentSlot slot, Item item, Predicate<Scene.Pose> what) {
        var server = world.getServer();
        for (int i = 0; i < 400; i++) {
            Vec3 at = server.computeOnServer(s -> {
                Cities cities = Clayfolk.cities();
                CoreView.City c = cities.view().cities().get(city);
                Site site = cities.site(city);
                if (c == null || site == null) return null;
                Scene scene = cities.scene(site, c);
                for (Soldier it : c.soldiers()) {
                    Scene.Pose soon = scene.pose(it, cities.clock() + 50);
                    if (it.until() > cities.clock() + 120 && what.test(scene.pose(it, cities.clock())) && what.test(soon)) return new Vec3(soon.x(), soon.y(), soon.z());
                }
                return null;
            });
            if (at == null) {
                server.runOnServer(s -> Clayfolk.cities().skipTo(Clayfolk.cities().clock() + 100));
                game.waitTicks(5);
                continue;
            }
            BlockPos on = server.computeOnServer(s -> s.overworld().getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(at.x, 0, at.z)));
            BlockPos to = Double.isNaN(at.y) ? on : BlockPos.containing(at.x, at.y + 0.2, at.z);
            WallClientTest.shoot(game, world, to, 2, 1.2, 0.9, new Vec3(0, 0.2, 0), name);
            boolean shown = game.computeOnClient(mc -> ClientFolk.all().stream().anyMatch(m -> m.getItemBySlot(slot).is(item)));
            if (!shown) throw new AssertionError(name + ": nobody shows it");
            return;
        }
        throw new AssertionError(name + ": nobody did that: " + server.computeOnServer(s -> Clayfolk.cities().view().cities().get(city).tools() + " " + Clayfolk.cities().describe()));
    }
}

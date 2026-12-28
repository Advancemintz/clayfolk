package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.client.ClientFolk;
import dev.clayfolk.test.Play;
import dev.clayfolk.test.WallClientTest;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.phys.Vec3;

/** Looks at a tiny mine, the smith at the anvil, someone who climbs out with ore, and tools of iron. */
public final class MineClientTest implements FabricClientGameTest {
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
                if (i > 200) throw new AssertionError("no camp");
                game.waitTicks(5);
            }
            int city = server.computeOnServer(s -> Clayfolk.cities().places().getFirst().city);
            server.runOnServer(s -> Clayfolk.cities().join(city, 25));
            server.runCommand("execute as @p at @s run clayfolk mine");
            for (int i = 0; server.computeOnServer(s -> Clayfolk.cities().mouth(city) == null); i++) {
                if (i > 60) throw new AssertionError("no mine: " + server.computeOnServer(s -> Clayfolk.cities().view().cities().get(city).tools()));
                game.waitTicks(5);
            }
            // The smith starts by himself, on whatever they lack.
            ToolClientTest.follow(game, world, city, "mine-smith", EquipmentSlot.MAINHAND, Fine.COPPER.ore, p -> p.act() == Scene.Act.BUILD && p.carry() == Scene.Carry.ORE);
            Vec3 mouth = server.computeOnServer(s -> Clayfolk.cities().mouth(city));
            WallClientTest.shoot(game, world, BlockPos.containing(mouth), 1.6, 1.3, 1.1, Vec3.ZERO, "mine-mouth");
            server.runOnServer(s -> Clayfolk.cities().cityAct("give", city, "pieces", 80 * 64));
            for (int i = 0; server.computeOnServer(s -> Clayfolk.cities().view().cities().get(city).stage() < 2); i++) {
                if (i > 200) throw new AssertionError("no village: " + server.computeOnServer(s -> Clayfolk.cities().describe()));
                server.runOnServer(s -> Clayfolk.cities().skipTo(Clayfolk.cities().clock() + 1000));
                game.waitTicks(5);
            }
            // It may have made room for a house meanwhile.
            await(game, world, "no mine any more", c -> c.mouth(city) != null);
            Vec3 here = server.computeOnServer(s -> Clayfolk.cities().mouth(city));
            WallClientTest.shoot(game, world, BlockPos.containing(here), 1.8, 1.3, 1.1, Vec3.ZERO, "mine-village");
            for (int i = 0; ; i++) {
                if (i > 600) throw new AssertionError("nobody came up: " + server.computeOnServer(s -> Clayfolk.cities().view().cities().get(city).tools().mine()));
                // Up to a moment before someone climbs out again.
                long next = server.computeOnServer(s -> {
                    Cities c = Clayfolk.cities();
                    return c.view().cities().get(city).soldiers().stream().filter(it -> it.job() == Soldier.BUILD && it.target() == Fine.DOWN).mapToLong(Soldier::until).min().orElse(0L);
                });
                long now = server.computeOnServer(s -> Clayfolk.cities().clock());
                if (next == 0 || next - now > 160) {
                    long to = next == 0 ? now + 500 : next - 150;
                    server.runOnServer(s -> Clayfolk.cities().skipTo(to));
                    game.waitTicks(5);
                    continue;
                }
                game.waitTicks(1);
                if (game.computeOnClient(mc -> ClientFolk.all().stream().anyMatch(m -> m.getMainHandItem().is(Fine.IRON.ore) || m.getMainHandItem().is(Fine.COPPER.ore)))) break;
            }
            game.takeScreenshot("mine-miner");
            server.runOnServer(s -> {
                for (Tool t : Tool.values()) Clayfolk.cities().cityAct("tools", city, "tool", t.id(), "count", 5, "grade", 3);
            });
            ToolClientTest.follow(game, world, city, "mine-iron-pot", EquipmentSlot.HEAD, Fine.IRON.item(Tool.POT), p -> p.carry() == Scene.Carry.FULL_POT);
            ToolClientTest.follow(game, world, city, "mine-iron-trowel", EquipmentSlot.MAINHAND, Fine.IRON.item(Tool.TROWEL), p -> p.act() == Scene.Act.BUILD && p.carry() == Scene.Carry.TROWEL);
            await(game, world, "no tools laid out", c -> c.rack(city) != null);
            Vec3 rack = server.computeOnServer(s -> Clayfolk.cities().rack(city));
            WallClientTest.shoot(game, world, BlockPos.containing(rack), 1.5, 1.9, 2.6, Vec3.ZERO, "mine-rack");
            if (rack.distanceTo(server.computeOnServer(s -> Clayfolk.cities().mouth(city))) < 1.2) throw new AssertionError("the tools lie in the mine");
            server.runOnServer(s -> Clayfolk.cities().cityAct("wake", city));
            await(game, world, "it did not get up", c -> c.lump(city) != null);
            for (boolean laden : new boolean[] {false, true}) {
                Vec3 fire = server.computeOnServer(s -> Vec3.atBottomCenterOf(Clayfolk.cities().site(city).center)), hole = server.computeOnServer(s -> Clayfolk.cities().mouth(city));
                Route way = server.computeOnServer(s -> Clayfolk.cities().mineWay(city));
                Vec3 half = Mine.along(way, fire, hole, 0.6), dir = Mine.along(way, fire, hole, 0.75).subtract(half);
                WallClientTest.shoot(game, world, BlockPos.containing(half), 1.7, 1, Math.atan2(dir.z, dir.x) + (laden ? Math.PI - 0.7 : Math.PI + 0.5), Vec3.ZERO, "wake-before");
                for (int i = 0; ; i++) {
                    if (i > 2000) throw new AssertionError("it never hops: laden " + laden);
                    boolean passes = server.computeOnServer(s -> {
                        Cities c = Clayfolk.cities();
                        Waker.Place now = Waker.place(c.clock());
                        return now.laden() == laden && !now.below() && now.up() > 0.05 && c.lump(city) != null && c.lump(city).distanceTo(half) < 0.7;
                    });
                    if (passes) break;
                    // Not at night, when it rests.
                    if (i % 100 == 0) server.runOnServer(s -> {
                        Cities c = Clayfolk.cities();
                        if (c.clock() % 24_000 > 11_000) c.skipTo((c.clock() / 24_000 + 1) * 24_000 + 1000);
                    });
                    game.waitTicks(1);
                }
                game.takeScreenshot(laden ? "wake-back" : "wake-out");
            }
            double pace = server.computeOnServer(s -> Clayfolk.cities().pace().mean());
            Clayfolk.LOG.info("Mines: {} ms a tick", pace);
        }
        Clayfolk.LOG.info("Mine client test passed");
    }

    private static void await(ClientGameTestContext game, TestSingleplayerContext world, String otherwise, java.util.function.Predicate<Cities> what) {
        for (int i = 0; !world.getServer().computeOnServer(s -> what.test(Clayfolk.cities())); i++) {
            if (i > 60) throw new AssertionError(otherwise);
            game.waitTicks(5);
        }
    }
}

package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.client.BigTools;
import dev.clayfolk.test.Play;
import dev.clayfolk.test.WallClientTest;
import java.util.List;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Display;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/** Gives them a shovel, an axe and a pickaxe, and goes along with the crews. */
public final class LoanClientTest implements FabricClientGameTest {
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
            game.waitTicks(10);
            server.runCommand("execute as @p at @s run clayfolk gear");
            Vec3 at = null;
            for (int i = 0; at == null; i++) {
                if (i > 60) throw new AssertionError("nothing planted: " + server.computeOnServer(s -> Clayfolk.cities().view().cities().get(city).tools()));
                game.waitTicks(5);
                at = server.computeOnServer(s -> Clayfolk.cities().lent().plantedAt(city, Loans.Kind.AXE));
            }
            WallClientTest.shoot(game, world, BlockPos.containing(at), 3, 1.6, 0.6, new Vec3(0, 0.3, 0), "gear-planted");
            follow(game, world, city, 0, "gear-out", p -> p.act() == Scene.Act.WALK, false);
            follow(game, world, city, 0, "gear-dig", p -> p.act() == Scene.Act.DIG, false);
            follow(game, world, city, 0, "gear-home", p -> p.act() == Scene.Act.WALK, true);
            double pace = server.computeOnServer(s -> Clayfolk.cities().pace().mean());
            Clayfolk.LOG.info("Loans: {} ms a tick", pace);
        }
        Clayfolk.LOG.info("Loan client test passed");
    }

    /** Waits until a crew is about to do this for a while, and goes to look. {@code late} for the second half of their trip. */
    private static void follow(ClientGameTestContext game, TestSingleplayerContext world, int city, int kind, String name, Predicate<Scene.Pose> what, boolean late) {
        var server = world.getServer();
        for (int i = 0; i < 600; i++) {
            Vec3[] at = server.computeOnServer(s -> {
                Cities cities = Clayfolk.cities();
                CoreView.City c = cities.view().cities().get(city);
                Site site = cities.site(city);
                if (c == null || site == null) return null;
                Scene scene = cities.scene(site, c);
                Vec3[] ends = new Vec3[2];
                for (Soldier it : c.soldiers()) {
                    Scene.Crew crew = Scene.Crew.of(it.tool());
                    if (crew == null || crew.kind() != kind || late != (cities.clock() - it.since() > it.until() - cities.clock())) continue;
                    Scene.Pose soon = scene.pose(it, cities.clock() + 50);
                    if (it.until() < cities.clock() + 150 || !what.test(scene.pose(it, cities.clock())) || !what.test(scene.pose(it, cities.clock() + 90))) continue;
                    if (crew.place() == 0) ends[0] = new Vec3(soon.x(), soon.y(), soon.z());
                    if (crew.place() == 3) ends[1] = new Vec3(soon.x(), soon.y(), soon.z());
                }
                return ends[0] == null || ends[1] == null ? null : ends;
            });
            if (at == null) {
                server.runOnServer(s -> Clayfolk.cities().skipTo(Clayfolk.cities().clock() + 60));
                game.waitTicks(5);
                continue;
            }
            Vec3 way = at[0].subtract(at[1]);
            // From the side.
            WallClientTest.shoot(game, world, BlockPos.containing(at[0].x, at[0].y + 0.2, at[0].z), 2.1, 1.1, Math.atan2(way.z, way.x) + 1.9, new Vec3(0, 0.3, 0), name);
            Item item = List.of(Items.IRON_SHOVEL, Items.IRON_AXE, Items.IRON_PICKAXE).get(kind);
            List<Display.ItemDisplay> shown = game.computeOnClient(mc -> BigTools.all());
            if (shown.stream().noneMatch(d -> d.getItemStack().is(item))) throw new AssertionError(name + ": nobody carries it: " + shown);
            return;
        }
        throw new AssertionError(name + ": nobody did that: " + server.computeOnServer(s -> Clayfolk.cities().view().cities().get(city).tools() + " " + Clayfolk.cities().describe()));
    }
}

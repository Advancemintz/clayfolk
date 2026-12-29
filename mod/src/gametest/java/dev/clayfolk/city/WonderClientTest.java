package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.test.Play;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/** Pictures of all four wonders, and a great city that gets its own with a player's help. */
public final class WonderClientTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext game) {
        if (!Play.wanted(getClass())) return;
        try (TestSingleplayerContext world = game.worldBuilder().create()) {
            game.getInput().resizeWindow(1600, 900);
            var server = world.getServer();
            server.runCommand("gamerule send_command_feedback false");
            server.runCommand("time set 2000");
            server.runCommand("gamemode spectator @a");
            Play.awaitCamps(game, server);
            server.runCommand("execute as @p run clayfolk goto");
            until(game, 200, () -> server.computeOnServer(s -> !Clayfolk.cities().places().isEmpty()), "a camp");
            Site site = server.computeOnServer(s -> Clayfolk.cities().places().getFirst());
            BlockPos c = site.center;

            for (Marvel m : Marvel.values()) {
                Site.Building b = server.computeOnServer(s -> stand(s.overworld(), c, m));
                if (b == null) throw new AssertionError("no room for a " + m.id());
                look(game, world, b, 1.1, 0.55, "wonder-" + m.id());
                look(game, world, b, 0.75, 1.3, "wonder-" + m.id() + "-above");
            }

            // The real one.
            server.runCommand("execute positioned " + c.getX() + " " + c.getY() + " " + c.getZ() + " run clayfolk grow 3");
            server.runCommand("tp @a " + c.getX() + " " + (c.getY() + 12) + " " + c.getZ() + " 0 80");
            until(game, 300, () -> city(world, site) != null && city(world, site).great(), "a great city");
            CoreView.Treasure t = city(world, site).treasure();
            ItemStack stack = new ItemStack(t.kind().gift, 64);
            int most = t.need() - t.have();
            server.runOnServer(s -> {
                for (int i = 0; i < most; i++) Clayfolk.cities().offer(s.getPlayerList().getPlayers().getFirst(), c, stack);
            });
            if (stack.getCount() != 64 - most) throw new AssertionError("they took " + (64 - stack.getCount()) + " of " + t);
            until(game, 100, () -> city(world, site).treasure().have() >= t.need(), "it was put away");
            server.runCommand("clayfolk skip 1");
            until(game, 200, () -> city(world, site).wonders().size() == 1, "they began on their own");
            server.runCommand("gamemode creative @a");
            game.waitTicks(20);
            server.runOnServer(s -> Clayfolk.cities().showCard(s.getPlayerList().getPlayers().getFirst(), c));
            game.waitTicks(10);
            game.takeScreenshot("wonder-screen");
            game.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE);
            server.runCommand("gamemode spectator @a");
            String here = "execute positioned " + c.getX() + " " + c.getY() + " " + c.getZ() + " run clayfolk wonder";
            server.runCommand(here);
            until(game, 800, () -> server.computeOnServer(s -> Wonders.of(site, t.kind()) != null && Wonders.of(site, t.kind()).finished()), "it stands");
            Site.Building b = server.computeOnServer(s -> Wonders.of(site, t.kind()));
            game.waitTicks(60);
            look(game, world, b, 2.6, 1.2, "wonder-city");
            Play.found(game, server, "wonder." + t.kind().id());
            if (t.kind() == Marvel.LIGHTHOUSE) {
                server.runCommand("time set 18000");
                look(game, world, b, 3, 0.8, "wonder-night");
            }
            if (t.kind() == Marvel.LIBRARY) {
                boolean book = server.computeOnServer(s -> {
                    var p = s.getPlayerList().getPlayers().getFirst();
                    return Clayfolk.cities().copy(p, b.corner, new ItemStack(Items.BOOK)) && p.getInventory().contains(new ItemStack(Items.WRITTEN_BOOK));
                });
                Clayfolk.LOG.info("Wonder client test: copied {}", book);
            }

            // One of the greatest, with all of them.
            for (Marvel m : Marvel.values()) if (m != t.kind()) server.runCommand(here + " " + m.id());
            until(game, 2400, () -> server.computeOnServer(s -> java.util.Arrays.stream(Marvel.values()).allMatch(m -> Wonders.of(site, m) != null && Wonders.of(site, m).finished())), "all four stand");
            server.runCommand("time set 2000");
            server.runCommand("tp @a " + (c.getX() + 50) + " " + (c.getY() + 45) + " " + (c.getZ() + 50) + " 135 38");
            game.waitTicks(60);
            world.getConnection().waitForChunksRender();
            game.getInput().pressKey(o -> o.keyToggleGui);
            game.waitTicks(2);
            game.takeScreenshot("wonder-all");
            game.getInput().pressKey(o -> o.keyToggleGui);
            server.runCommand("tp @a " + c.getX() + " " + (c.getY() + 12) + " " + c.getZ() + " 0 80");
            server.runCommand("gamemode creative @a");
            game.waitTicks(20);
            server.runOnServer(s -> Clayfolk.cities().showCard(s.getPlayerList().getPlayers().getFirst(), c));
            game.waitTicks(10);
            // Over the line about them, near the bottom right of the screen in the middle.
            int[] on = game.computeOnClient(mc -> new int[] {(mc.getWindow().getGuiScaledWidth() / 2 + 95) * mc.getWindow().getGuiScale(), (mc.getWindow().getGuiScaledHeight() / 2 + 91) * mc.getWindow().getGuiScale()});
            game.getInput().setCursorPos(on[0], on[1]);
            game.waitTicks(5);
            game.takeScreenshot("wonder-screen-all");
        }
        Clayfolk.LOG.info("Wonder client test passed");
    }

    private static CoreView.City city(TestSingleplayerContext world, Site site) {
        return world.getServer().computeOnServer(s -> Clayfolk.cities().seen().cities().get(site.city));
    }

    private static void until(ClientGameTestContext game, int tries, java.util.function.BooleanSupplier ok, String what) {
        for (int i = 0; !ok.getAsBoolean(); i++) {
            if (i > tries) throw new AssertionError("never happened: " + what);
            game.waitTicks(5);
        }
    }

    /** Puts one up somewhere near by, as its faction would. */
    private static Site.Building stand(ServerLevel level, BlockPos c, Marvel m) {
        int[] faction = {2, 0, 1, 3};
        for (int k = 0; k < 24; k++) {
            double a = k * 2.4 + m.ordinal() * 1.6;
            int x = c.getX() + (int) (Math.cos(a) * (40 + k * 2)), z = c.getZ() + (int) (Math.sin(a) * (40 + k * 2));
            if (!Ground.loaded(level, x, z)) continue;
            int y = Ground.top(level, x, z);
            if (y == Ground.NONE) continue;
            Site s = new Site(-7, faction[m.ordinal()], new BlockPos(x, y, z), 0, 0, List.of(), 0, false, "", Map.of(), List.of(), List.of(), List.of());
            Site.Building b = Builder.site(level, s, m.plan());
            if (b == null) continue;
            Builder.raise(level, s, b, b.blueprint().parts().size(), false, Long.MAX_VALUE);
            return b;
        }
        return null;
    }

    /** From in front, {@code away} times its height off and {@code up} times its height up. */
    private static void look(ClientGameTestContext game, TestSingleplayerContext world, Site.Building b, double away, double up, String name) {
        Vec3 mid = Vec3.atLowerCornerOf(b.corner).add(b.blueprint().blocksX(b.turns) / 2.0, 0, b.blueprint().blocksZ(b.turns) / 2.0);
        double high = Math.max(b.blueprint().height() / 4.0, 7), a = Math.toRadians(90 - b.turns * -90 + 32);
        Vec3 eye = mid.add(Math.cos(a) * high * away, high * up, Math.sin(a) * high * away), d = mid.add(0, b.blueprint().height() / 8.0, 0).subtract(eye);
        double yaw = Math.toDegrees(Math.atan2(d.z, d.x)) - 90, pitch = -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z)));
        world.getServer().runCommand(String.format(Locale.ROOT, "tp @a %.2f %.2f %.2f %.1f %.1f", eye.x, eye.y - 1.62, eye.z, yaw, pitch));
        game.waitTicks(30);
        world.getConnection().waitForChunksRender();
        game.getInput().pressKey(o -> o.keyToggleGui);
        game.waitTicks(2);
        game.takeScreenshot(name);
        game.getInput().pressKey(o -> o.keyToggleGui);
        game.waitTicks(1);
    }
}

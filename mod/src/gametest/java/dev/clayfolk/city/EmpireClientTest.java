package dev.clayfolk.city;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.InputConstants;
import dev.clayfolk.Clayfolk;
import dev.clayfolk.test.Play;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** What a city's screen says about whom it rules or answers to. */
public final class EmpireClientTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext game) {
        if (!Play.wanted(getClass())) return;
        try (TestSingleplayerContext world = game.worldBuilder().create()) {
            game.getInput().resizeWindow(1600, 900);
            var server = world.getServer();
            server.runCommand("gamerule send_command_feedback false");
            server.runCommand("time set 2000");
            server.runCommand("gamemode creative @a");
            Play.awaitCamps(game, server);
            server.runCommand("execute as @p run clayfolk goto");
            until(game, () -> server.computeOnServer(s -> !Clayfolk.cities().places().isEmpty()), "a camp");
            Site site = server.computeOnServer(s -> Clayfolk.cities().places().getFirst());
            BlockPos c = site.center;
            for (int i = 0; server.computeOnServer(s -> others(site.city).size()) < 3; i++) {
                if (i > 20) throw new AssertionError("too few rivals: " + server.computeOnServer(s -> Clayfolk.cities().describe()));
                server.runOnServer(s -> found(site.city));
                game.waitTicks(20);
            }
            List<Integer> others = server.computeOnServer(s -> others(site.city));

            others.subList(0, 2).forEach(o -> swear(world, o, site.city, 0));
            until(game, () -> server.computeOnServer(s -> Empires.subjects(Clayfolk.cities().seen(), site.city).size() > 1), "a capital");
            show(game, world, c, "empire-capital");
            until(game, () -> server.computeOnServer(s -> Clayfolk.cities().flag(site.city) != null), "a flag");
            flag(game, world, site, "empire-flag");
            // Friends hear more.
            server.runOnServer(s -> {
                JsonObject o = of("deed", site.city);
                o.addProperty("player", s.getPlayerList().getPlayers().getFirst().getUUID().toString());
                o.addProperty("deed", "gift");
                o.addProperty("weight", 60);
                Clayfolk.cities().send(o);
            });
            for (int unrest : new int[] {0, 45, 80}) {
                swear(world, site.city, others.get(2), unrest);
                until(game, () -> server.computeOnServer(s -> Clayfolk.cities().seen().cities().get(site.city).bond() instanceof CoreView.Bond b && b.unrest() == unrest), "unrest of " + unrest);
                show(game, world, c, "empire-unrest-" + unrest);
            }
            server.runOnServer(s -> Clayfolk.cities().showCard(s.getPlayerList().getPlayers().getFirst(), c));
            game.waitTicks(10);
            // Over the last line about it.
            int[] on = game.computeOnClient(mc -> new int[] {(mc.getWindow().getGuiScaledWidth() / 2 - 60) * mc.getWindow().getGuiScale(), (mc.getWindow().getGuiScaledHeight() / 2 + 39) * mc.getWindow().getGuiScale()});
            game.getInput().setCursorPos(on[0], on[1]);
            game.waitTicks(5);
            game.takeScreenshot("empire-side");
        }
        Clayfolk.LOG.info("Empire client test passed");
    }

    private static List<Integer> others(int us) {
        return Clayfolk.cities().seen().all().stream().filter(b -> b.alive() && b.id() != us).map(CoreView.Brief::id).toList();
    }

    private static JsonObject of(String act, int city) {
        JsonObject o = new JsonObject();
        o.addProperty("act", act);
        o.addProperty("city", city);
        return o;
    }

    /** One more camp, a little further off each time. */
    private static void found(int us) {
        CoreView.Brief b = Clayfolk.cities().seen().all().get(us);
        JsonObject o = of("found", us);
        o.addProperty("x", b.x() + 400 + 100 * others(us).size());
        o.addProperty("z", b.z());
        o.addProperty("count", 20);
        Clayfolk.cities().send(o);
    }

    private static void swear(TestSingleplayerContext world, int city, int to, int unrest) {
        world.getServer().runOnServer(s -> {
            JsonObject o = of("swear", city);
            o.addProperty("to", to);
            o.addProperty("unrest", unrest);
            Clayfolk.cities().send(o);
        });
    }

    private static void show(ClientGameTestContext game, TestSingleplayerContext world, BlockPos c, String name) {
        world.getServer().runCommand("tp @a " + c.getX() + " " + (c.getY() + 12) + " " + c.getZ() + " 0 80");
        game.waitTicks(10);
        world.getServer().runOnServer(s -> Clayfolk.cities().showCard(s.getPlayerList().getPlayers().getFirst(), c));
        game.waitTicks(10);
        game.takeScreenshot(name);
        game.getInput().pressKey(InputConstants.KEY_ESCAPE);
        game.waitTicks(5);
    }

    /** From the fire's side, a few steps off. */
    private static void flag(ClientGameTestContext game, TestSingleplayerContext world, Site site, String name) {
        Vec3 at = world.getServer().computeOnServer(s -> Clayfolk.cities().flag(site.city).position());
        Vec3 fire = Vec3.atBottomCenterOf(site.center), way = fire.subtract(at).normalize(), eye = at.add(way.yRot(0.7f).scale(3.5)).add(0, 1.2, 0), d = at.add(0, 0.7, 0).subtract(eye);
        double yaw = Math.toDegrees(Math.atan2(d.z, d.x)) - 90, pitch = -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z)));
        world.getServer().runCommand("gamemode spectator @a");
        world.getServer().runCommand(String.format(java.util.Locale.ROOT, "tp @a %.2f %.2f %.2f %.1f %.1f", eye.x, eye.y - 1.62, eye.z, yaw, pitch));
        game.waitTicks(30);
        world.getConnection().waitForChunksRender();
        game.takeScreenshot(name);
        world.getServer().runCommand("gamemode creative @a");
    }

    private static void until(ClientGameTestContext game, java.util.function.BooleanSupplier ok, String what) {
        for (int i = 0; !ok.getAsBoolean(); i++) {
            if (i > 200) throw new AssertionError("never happened: " + what);
            game.waitTicks(5);
        }
    }
}

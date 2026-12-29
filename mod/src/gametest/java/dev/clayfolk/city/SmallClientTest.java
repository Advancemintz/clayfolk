package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.folk.Shrinking;
import dev.clayfolk.test.Play;
import java.util.Locale;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** Drinks the potion, meets a camp at its own height, and walks in at somebody's door. */
public final class SmallClientTest implements FabricClientGameTest {
    private ClientGameTestContext game;
    private TestServerContext server;

    @Override
    public void runTest(ClientGameTestContext game) {
        if (!Play.wanted(getClass())) return;
        this.game = game;
        try (TestSingleplayerContext world = game.worldBuilder().create()) {
            game.getInput().resizeWindow(1280, 720);
            server = world.getServer();
            server.runCommand("gamerule send_command_feedback false");
            server.runCommand("gamerule spawn_mobs false");
            server.runCommand("time set 1000");
            Play.awaitCamps(game, server);
            server.runCommand("gamemode creative @a");
            server.runCommand("execute as @p run clayfolk goto");
            until(200, () -> !Clayfolk.cities().places().isEmpty(), "a camp");
            Site site = server.computeOnServer(s -> Clayfolk.cities().places().getFirst());
            server.runCommand("clayfolk skip 25");
            server.runCommand("execute as @p at @s run clayfolk streets gravel");
            until(400, () -> home(site) != null, "a hut that is finished");
            until(100, () -> known(site), "that they have met");
            server.runCommand("time set 3000");
            game.waitTicks(100);

            BlockPos c = site.center;
            server.runCommand("gamemode survival @a");
            server.runCommand(String.format(Locale.ROOT, "tp @a %d %d %d 180 20", c.getX() + 3, Math.max(c.getY(), top(c.offset(3, 0, 7))), c.getZ() + 7));
            server.runCommand("give @p clayfolk:shrinking_potion");
            game.waitTicks(20);
            game.takeScreenshot("small-before");
            game.getInput().holdKeyFor(o -> o.keyUse, 40);
            until(20, () -> Shrinking.small(me()), "it to work");
            game.waitTicks(10);
            if (!game.computeOnClient(mc -> mc.player.getBbHeight() < 0.5f && mc.player.getEyeHeight() < 0.45f)) throw new AssertionError("the player's own game has not noticed");
            game.takeScreenshot("small-after");
            until(20, () -> Clayfolk.cities().visitors().came(site, me()) >= 0, "them to notice");
            int came = server.computeOnServer(s -> Clayfolk.cities().visitors().came(site, me()));
            Clayfolk.LOG.info("Small client test: {} came to look", came);
            game.waitTicks(160);
            game.takeScreenshot("small-met");
            game.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
            game.waitTicks(3);
            game.takeScreenshot("small-met-behind");
            game.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));

            // In at the door, with nothing but the key for walking.
            Site.Building b = server.computeOnServer(s -> home(site));
            double w = b.blueprint().width() / 2.0, d = b.blueprint().depth();
            Vec3 out = spot(b, w, d + 6), in = spot(b, w, d / 2);
            boolean inside = false;
            // One of their cats may sit in the doorway for a while.
            for (int i = 0; i < 5 && !inside; i++) {
                face(new Vec3(out.x, Math.max(out.y, top(BlockPos.containing(out))), out.z), in, 0);
                game.waitTicks(10);
                if (i == 0) game.takeScreenshot("small-door");
                game.getInput().holdKey(o -> o.keyUp);
                for (int k = 0; k < 20 && !inside; k++) {
                    game.waitTicks(4);
                    inside = server.computeOnServer(s -> me().position().subtract(in).horizontalDistance() < 0.5);
                }
                game.getInput().releaseKey(o -> o.keyUp);
                if (!inside) game.waitTicks(100);
            }
            if (!inside) throw new AssertionError("no way in at the door, at " + server.computeOnServer(s -> me().position()));
            game.waitTicks(5);
            game.takeScreenshot("small-inside");
            until(10, () -> dev.clayfolk.folk.Found.has(me(), "guest"), "the advancement");
            face(server.computeOnServer(s -> me().position()), out, 5);
            game.waitTicks(5);
            game.takeScreenshot("small-looking-out");

            // It ends in there.
            server.runCommand("effect clear @a");
            until(20, () -> !Shrinking.small(me()), "the end of it");
            game.waitTicks(5);
            boolean fits = server.computeOnServer(s -> me().level().noCollision(me(), me().getBoundingBox().deflate(0.01)));
            if (!fits || !game.computeOnClient(mc -> mc.player.getBbHeight() > 1.7f)) throw new AssertionError("stuck at " + server.computeOnServer(s -> me().position()));
            game.takeScreenshot("small-no-more");

            // From the middle of a street.
            server.runCommand("effect give @a clayfolk:shrunk 600");
            until(20, () -> Shrinking.small(me()), "it to work again");
            Vec3 fire = Vec3.atBottomCenterOf(c);
            face(new Vec3(out.x, Math.max(out.y, top(BlockPos.containing(out))), out.z), fire, 0);
            game.waitTicks(60);
            game.takeScreenshot("small-street");
        }
        Clayfolk.LOG.info("Small client test passed");
    }

    private interface Check {
        boolean ok();
    }

    /** Asks every five ticks. */
    private void until(int most, Check what, String name) {
        for (int i = 0; !server.computeOnServer(s -> what.ok()); i++) {
            if (i > most) throw new AssertionError("waited for " + name + ", at " + server.computeOnServer(s -> me().position()));
            game.waitTicks(5);
        }
    }

    private static ServerPlayer me() {
        return Clayfolk.cities().level().players().getFirst();
    }

    private static boolean known(Site s) {
        CoreView.City c = Clayfolk.cities().view().cities().get(s.city);
        return c != null && c.relations().containsKey(me().getStringUUID());
    }

    private static Site.Building home(Site s) {
        return s.buildings.stream().filter(b -> b.finished() && b.kind().equals("hut")).findFirst().orElse(null);
    }

    private int top(BlockPos p) {
        return server.computeOnServer(s -> Ground.top(s.overworld(), p.getX(), p.getZ()));
    }

    /** A place in pieces from the corner of a building, as if its door faced south. */
    private static Vec3 spot(Site.Building b, double x, double z) {
        return b.blueprint().turned(new Vec3(x, 1, z), b.turns).scale(0.25).add(b.corner.getX(), b.corner.getY(), b.corner.getZ());
    }

    private void face(Vec3 from, Vec3 to, double pitch) {
        double yaw = Math.toDegrees(Math.atan2(to.z - from.z, to.x - from.x)) - 90;
        server.runCommand(String.format(Locale.ROOT, "tp @a %.3f %.3f %.3f %.1f %.1f", from.x, from.y, from.z, yaw, pitch));
        game.waitTicks(5);
    }
}

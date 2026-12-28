package dev.clayfolk.city;

import com.google.gson.JsonObject;
import dev.clayfolk.Clayfolk;
import dev.clayfolk.test.Play;
import dev.clayfolk.test.WallClientTest;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** A walled city at night: guards along the wall, and a gate that stays shut for a stranger but lets them out. Then fires that warn of an army. */
public final class NightClientTest implements FabricClientGameTest {
    private ClientGameTestContext game;
    private TestSingleplayerContext world;
    private Site site;

    @Override
    public void runTest(ClientGameTestContext context) {
        if (!Play.wanted(getClass())) return;
        game = context;
        try (TestSingleplayerContext w = game.worldBuilder().create()) {
            world = w;
            game.getInput().resizeWindow(1600, 900);
            var server = world.getServer();
            server.runCommand("gamerule spawn_mobs false");
            server.runCommand("time set 1000");
            Play.awaitCamps(game, server);
            server.runCommand("execute as @p run clayfolk goto");
            until(300, () -> !Clayfolk.cities().places().isEmpty(), "a camp");
            site = server.computeOnServer(s -> Clayfolk.cities().places().getFirst());
            server.runCommand("gamemode spectator @a");
            server.runOnServer(s -> Clayfolk.cities().join(site.city, 40));
            server.runCommand("execute as @p at @s run clayfolk wall stone");
            until(4000, () -> site.ring() != null && site.ring().finished(), "a wall");
            // The clay people's clock moves along with it.
            server.runCommand("time set 14000");
            game.waitTicks(20);
            until(3000, () -> Clayfolk.cities().night() && patrol() != null, "someone on patrol");
            Vec3 on = server.computeOnServer(s -> patrol());
            Vec3 in = Vec3.atBottomCenterOf(site.center).subtract(on).multiply(1, 0, 1).normalize();
            WallClientTest.shoot(game, world, BlockPos.containing(on), 4, 1.8, Math.atan2(in.z, in.x) + 0.5, new Vec3(0, 0.3, 0), "night-patrol");

            // A stranger at the gate.
            BlockPos gate = site.ring().columns.get(site.ring().gates().getFirst().columns.getFirst()).pos();
            Vec3 out = Vec3.atBottomCenterOf(gate).subtract(Vec3.atBottomCenterOf(site.center)).multiply(1, 0, 1).normalize();
            stand(gate, out.scale(2.2));
            game.waitTicks(45);
            game.takeScreenshot("night-gate");
            check(!open(), "the gate opened for a stranger at night");
            stand(gate, out.scale(-1.8));
            until(60, this::open, "the gate to open for someone who wants to leave");
            server.runCommand("time set 1000");
            stand(gate, out.scale(2.2));
            until(100, this::open, "the gate to open by day");
            fires();
        }
        Clayfolk.LOG.info("Night client test passed");
    }

    /** A long wall to a friend, and an army of a rival on its way here. */
    private void fires() {
        var server = world.getServer();
        // Now, as this moves the clay people's clock too.
        server.runCommand("time set 14000");
        // More camps, until there is a friend and a rival among them.
        for (int i = 0; i < 24 && !server.computeOnServer(s -> known(true) && known(false)); i++) {
            double way = i * 2.4, far = 320 + i * 25;
            server.runOnServer(s -> Clayfolk.cities().found(site.center.getX() + Math.cos(way) * far, site.center.getZ() + Math.sin(way) * far, 20, false));
            game.waitTicks(20);
        }
        server.runOnServer(s -> {
            Cities all = Clayfolk.cities();
            CoreView.Brief me = all.seen().all().get(site.city);
            JsonObject wall = act("wall"), raid = act("raid");
            wall.addProperty("city", site.city);
            wall.addProperty("tier", 4);
            wall.addProperty("to", nearest(me, true));
            all.send(wall);
            raid.addProperty("from", nearest(me, false));
            raid.addProperty("to", site.city);
            raid.addProperty("way", "gate");
            all.send(raid);
        });
        server.runCommand("gamemode spectator @a");
        until(4000, () -> site.ring() != null && site.ring().tier == 4 && site.ring().finished(), "a great wall");
        for (int i = 0; server.computeOnServer(s -> !Clayfolk.cities().seen().fires().contains(site.city)); i++) {
            check(i < 400, "nobody lit a fire: " + server.computeOnServer(s -> Clayfolk.cities().describe()));
            server.runOnServer(s -> Clayfolk.cities().skipTo(Clayfolk.cities().clock() + 200));
            game.waitTicks(5);
        }
        // The next city sees it a moment later.
        until(200, () -> Clayfolk.cities().seen().fires().size() >= 2, "it to be passed on");
        Vec3 on = server.computeOnServer(s -> SignalFires.towers(site).getFirst());
        Vec3 in = Vec3.atBottomCenterOf(site.center).subtract(on).multiply(1, 0, 1).normalize();
        WallClientTest.shoot(game, world, BlockPos.containing(on), 7, 4, Math.atan2(in.z, in.x) + 0.5, new Vec3(0, 1.5, 0), "signal-fire");
        check(server.computeOnServer(s -> Clayfolk.cities().seen().fires().contains(site.city)), "the fires went out too soon");
    }

    private boolean known(boolean friend) {
        CoreView.Brief me = Clayfolk.cities().seen().all().get(site.city);
        return Clayfolk.cities().seen().all().stream().anyMatch(b -> b.alive() && b.id() != me.id() && b.friend(me) == friend);
    }

    private static int nearest(CoreView.Brief me, boolean friend) {
        return Clayfolk.cities().seen().all().stream().filter(b -> b.alive() && b.id() != me.id() && b.friend(me) == friend)
                .min(java.util.Comparator.comparingDouble(b -> Math.hypot(b.x() - me.x(), b.z() - me.z()))).orElseThrow().id();
    }

    private static JsonObject act(String kind) {
        JsonObject o = new JsonObject();
        o.addProperty("act", kind);
        return o;
    }

    private boolean open() {
        return Boolean.TRUE.equals(site.ring().gates().getFirst().open);
    }

    private void stand(BlockPos gate, Vec3 off) {
        Vec3 at = Vec3.atBottomCenterOf(gate).add(off);
        double y = world.getServer().computeOnServer(s -> Ground.feet(s.overworld(), at.x, at.z, gate.getY() + 0.5));
        double yaw = Math.toDegrees(Math.atan2(-off.z, -off.x)) - 90;
        world.getServer().runCommand("gamemode adventure @a");
        world.getServer().runCommand(String.format(java.util.Locale.ROOT, "tp @a %.2f %.2f %.2f %.1f 25", at.x, y + 0.05, at.z, yaw));
        game.waitTicks(15);
    }

    /** Where someone on patrol is, once they are at the wall. */
    private Vec3 patrol() {
        CoreView.City c = Clayfolk.cities().seen().cities().get(site.city);
        Scene scene = Clayfolk.cities().scene(site, c);
        List<Vec3> all = c.soldiers().stream().map(x -> scene.pose(x, Clayfolk.cities().clock() + 40)).filter(p -> p.act() == Scene.Act.PATROL)
                .map(p -> new Vec3(p.x(), p.y(), p.z())).filter(v -> Walls.beat(site).stream().anyMatch(b -> b.distanceTo(v) < 2)).toList();
        return all.isEmpty() ? null : all.getFirst();
    }

    private static void check(boolean fine, String what) {
        if (!fine) throw new AssertionError(what);
    }

    private void until(int ticks, BooleanSupplier done, String what) {
        for (int i = 0; i < ticks; i += 5) {
            if (world.getServer().computeOnServer(s -> done.getAsBoolean())) return;
            game.waitTicks(5);
        }
        throw new AssertionError("waited too long for " + what + ": " + world.getServer().computeOnServer(s -> Clayfolk.cities().describe()));
    }
}

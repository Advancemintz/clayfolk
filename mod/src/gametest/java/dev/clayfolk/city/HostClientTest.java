package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.folk.GolemMob;
import dev.clayfolk.folk.SoldierMob;
import dev.clayfolk.test.Play;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/** A war from the first weapons to the answer, played out in a real game, with pictures. */
public final class HostClientTest implements FabricClientGameTest {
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
            until(200, () -> !Clayfolk.cities().places().isEmpty(), "a camp");
            site = server.computeOnServer(s -> Clayfolk.cities().places().getFirst());
            server.runCommand("gamemode spectator @a");
            server.runCommand("clayfolk skip 6");
            game.waitTicks(20);
            Vec3 fire = Vec3.atBottomCenterOf(site.center);

            // Getting ready. Only friends hear why.
            server.runOnServer(s -> cities().join(site.city, 40));
            server.runCommand("execute as @p at @s run clayfolk war rule");
            until(100, () -> city().campaign() != null, "a war to prepare");
            screen("war-secret");
            server.runOnServer(s -> cities().deed(player(s), site.city, "gift", 60));
            server.runCommand("clayfolk skip 2");
            until(100, () -> city().campaign() == null || city().campaign().armed() > 40, "weapons");
            if (server.computeOnServer(s -> city().campaign() == null)) throw new AssertionError("they gave up on it");
            until(40, () -> cities().director().arms().size(site.city) > 4, "a pile of them");
            Vec3 pile = server.computeOnServer(s -> cities().director().arms().at(site.city)), aside = fire.subtract(pile).multiply(1, 0, 1).normalize();
            view(pile.add(aside.scale(2.2)).add(0, 1.6, 0), pile, "war-weapons", 30);
            screen("war-plans");

            // The other way round: a bigger rival comes and says what it wants.
            server.runCommand("execute as @p at @s run clayfolk wall stone");
            until(300, () -> site.ring() != null && site.ring().finished(), "a wall");
            server.runOnServer(s -> cities().view().all().stream().filter(b -> b.alive() && b.id() != site.city).forEach(b -> {
                cities().join(b.id(), 120);
                // With one of these they walk at the head of their army.
                com.google.gson.JsonObject o = new com.google.gson.JsonObject();
                o.addProperty("act", "mould");
                o.addProperty("city", b.id());
                o.addProperty("kind", GolemMob.Kind.COLOSSUS.ordinal());
                cities().send(o);
            }));
            game.waitTicks(20);
            server.runCommand("execute as @p at @s run clayfolk demand rule");
            game.waitTicks(20);
            for (int i = 0; server.computeOnServer(s -> city().demand() == null); i++) {
                if (i > 200) throw new AssertionError("no army came");
                server.runOnServer(s -> cities().skipTo(cities().clock() + 200));
                game.waitTicks(12);
            }
            until(40, () -> host() != null, "an army to see");
            game.waitTicks(130);
            Vec3 mid = server.computeOnServer(s -> middle(host().army())), out = mid.subtract(fire).multiply(1, 0, 1).normalize();
            view(mid.add(-out.x * 6 - out.z * 3, 2.5, -out.z * 6 + out.x * 3), mid.add(0, 0.3, 0), "army-front", 10);
            view(mid.add(out.scale(9)).add(-out.z * 6, 6, out.x * 6), fire, "army-behind", 10);
            screen("army-screen");
            if (server.computeOnServer(s -> host().big() == null || host().big().kind() != GolemMob.Kind.COLOSSUS)) throw new AssertionError("their colossus stayed at home");
            view(fire.add(out.scale(-3)).add(0, 5, 0), mid.add(0, 3, 0), "army-colossus", 10);
            // Somebody by the fire makes them step back.
            double before = server.computeOnServer(s -> middle(host().army()).distanceTo(fire));
            server.runCommand("gamemode creative @a");
            view(fire.add(out.scale(4)).add(0, 1, 0), mid, "army-stand", 0);
            game.waitTicks(100);
            double after = server.computeOnServer(s -> middle(host().army()).distanceTo(fire));
            Play.found(game, server, "army", "stand");
            if (after < before + 1.5) throw new AssertionError("they do not mind: " + before + " and now " + after);
            until(300, () -> city() == null || city().demand() == null, "an answer");
            server.runCommand("gamemode spectator @a");
            view(mid.add(out.scale(9)).add(-out.z * 6, 6, out.x * 6), fire, "army-answer", 60);
            until(400, () -> host() == null && !site.siege, "the end of it");
            Clayfolk.LOG.info("Host: {} -> {}, {} now answers to {}", before, after, site.city, server.computeOnServer(s -> cities().view().all().get(site.city).liege()));
        }
        Clayfolk.LOG.info("Host client test passed");
    }

    private static Cities cities() {
        return Clayfolk.cities();
    }

    private CoreView.City city() {
        return cities().view().cities().get(site.city);
    }

    private Host host() {
        return cities().director().host(site.city);
    }

    private static ServerPlayer player(net.minecraft.server.MinecraftServer s) {
        return s.getPlayerList().getPlayers().getFirst();
    }

    private static Vec3 middle(List<SoldierMob> all) {
        return all.stream().map(SoldierMob::position).reduce(Vec3.ZERO, Vec3::add).scale(1.0 / Math.max(1, all.size()));
    }

    private void screen(String name) {
        world.getServer().runOnServer(s -> cities().showCard(player(s), site.center));
        game.waitTicks(10);
        game.takeScreenshot(name);
        game.setScreen(() -> null);
        game.waitTicks(5);
    }

    private void view(Vec3 eye, Vec3 to, String name, int wait) {
        double y = world.getServer().computeOnServer(s -> Math.max(eye.y, s.overworld().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(eye.x), (int) Math.floor(eye.z)) + 1.0));
        Vec3 d = to.subtract(eye.x, y, eye.z);
        double yaw = Math.toDegrees(Math.atan2(d.z, d.x)) - 90, pitch = -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z)));
        world.getServer().runCommand(String.format(java.util.Locale.ROOT, "tp @a %.2f %.2f %.2f %.1f %.1f", eye.x, y - (wait == 0 ? 0 : 1.62), eye.z, yaw, pitch));
        game.waitTicks(Math.max(wait, 5));
        game.takeScreenshot(name);
    }

    private void until(int fives, BooleanSupplier done, String what) {
        for (int i = 0; !world.getServer().computeOnServer(s -> done.getAsBoolean()); i++) {
            if (i > fives) throw new AssertionError("never got: " + what);
            game.waitTicks(5);
        }
    }
}

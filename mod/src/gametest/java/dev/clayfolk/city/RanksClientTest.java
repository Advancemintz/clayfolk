package dev.clayfolk.city;

import com.google.gson.JsonObject;
import dev.clayfolk.Clayfolk;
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

/** A city breaks away, and a player stands with the army that comes to bring it back. */
public final class RanksClientTest implements FabricClientGameTest {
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
            // Time to find clay, as nobody marches on a city without any.
            server.runCommand("clayfolk skip 6");
            game.waitTicks(20);
            Vec3 fire = Vec3.atBottomCenterOf(site.center);

            until(200, () -> others().stream().anyMatch(b -> b.faction() != site.faction), "a rival");
            int lord = server.computeOnServer(s -> {
                CoreView.Brief me = cities().view().all().get(site.city);
                return others().stream().filter(b -> b.faction() != site.faction).min(java.util.Comparator.comparingDouble(b -> Math.hypot(b.x() - me.x(), b.z() - me.z()))).orElseThrow().id();
            });
            server.runOnServer(s -> {
                cities().join(site.city, 60);
                cities().deed(player(s), lord, "gift", 60);
                cities().cityAct("swear", site.city, "to", lord);
                cities().cityAct("rebel", site.city);
            });
            until(100, () -> cities().view().all().get(site.city).liege() == site.city && city() != null, "freedom");
            server.runOnServer(s -> {
                for (int i = 0; i < 4; i++) cities().join(lord, 50);
                cities().cityAct("give", lord, "pieces", 40_000);
                JsonObject o = new JsonObject();
                o.addProperty("act", "raid");
                o.addProperty("from", lord);
                o.addProperty("to", site.city);
                o.addProperty("goal", "rule");
                cities().send(o);
            });
            for (int i = 0; server.computeOnServer(s -> city() == null || city().demand() == null); i++) {
                if (i > 200) throw new AssertionError("no army came: " + server.computeOnServer(s -> cities().view().all().get(lord) + " to " + cities().view().all().get(site.city)));
                server.runOnServer(s -> cities().skipTo(cities().clock() + 200));
                game.waitTicks(12);
            }
            if (!server.computeOnServer(s -> city().demand().back())) throw new AssertionError("an army like any other");
            until(40, () -> host() != null, "an army to see");
            game.waitTicks(130);
            if (server.computeOnServer(s -> city().demand() == null || city().demand().joined())) throw new AssertionError("somebody has joined them already");
            Vec3 mid = server.computeOnServer(s -> middle(host().army())), out = mid.subtract(fire).multiply(1, 0, 1).normalize();
            double before = server.computeOnServer(s -> middle(host().army()).distanceTo(fire));
            server.runCommand("gamemode creative @a");
            view(mid.add(out.scale(3)).add(0, 1, 0), fire, "ranks-joined", 0);
            until(40, () -> city().demand() != null && city().demand().joined(), "a place in the ranks");
            game.takeScreenshot("ranks-seen");
            double after = server.computeOnServer(s -> middle(host().army()).distanceTo(fire));
            if (after > before + 1) throw new AssertionError("they step back from a friend: " + before + " and now " + after);
            server.runCommand("gamemode spectator @a");
            view(mid.add(out.scale(6)).add(-out.z * 5, 4, out.x * 5), fire, "ranks-army", 10);
        }
        Clayfolk.LOG.info("Ranks client test passed");
    }

    private static Cities cities() {
        return Clayfolk.cities();
    }

    private List<CoreView.Brief> others() {
        return cities().view().all().stream().filter(b -> b.alive() && b.id() != site.city).toList();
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

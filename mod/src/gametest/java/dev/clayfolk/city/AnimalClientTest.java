package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.folk.SoldierMob;
import dev.clayfolk.test.Play;
import java.util.function.BooleanSupplier;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** A stable, a taming and a patrol in a real game, with pictures. */
public final class AnimalClientTest implements FabricClientGameTest {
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
            until(200, () -> !cities().places().isEmpty(), "a camp");
            site = server.computeOnServer(s -> cities().places().getFirst());
            server.runCommand("gamemode spectator @a");
            server.runOnServer(s -> cities().join(site.city, 60));
            server.runCommand("execute as @p at @s run clayfolk grow 5");
            until(100, () -> city() != null && city().stable().stalls() >= 9, "room for them");
            for (String k : new String[] {"cat", "rabbit", "frog", "fox", "spider", "bee", "axolotl", "silverfish"}) server.runCommand("execute as @p at @s run clayfolk animal " + k);
            until(100, () -> stables().out(site.city).size() >= 8, "a stable to see");
            game.waitTicks(60);
            Vec3 pen = server.computeOnServer(s -> stables().out(site.city).values().stream().filter(m -> !m.isVehicle()).map(Mob::position).reduce(Vec3.ZERO, Vec3::add)
                    .scale(1.0 / stables().out(site.city).values().stream().filter(m -> !m.isVehicle()).count()));
            Vec3 fire = Vec3.atBottomCenterOf(site.center), out = pen.subtract(fire).multiply(1, 0, 1).normalize();
            view(pen.add(out.scale(4)).add(0, 3, 0), pen, "stable", 20);
            server.runOnServer(s -> cities().showCard(s.getPlayerList().getPlayers().getFirst(), site.center));
            game.waitTicks(10);
            game.takeScreenshot("stable-screen");
            game.setScreen(() -> null);

            // The next guard rides one of them. The first set out on a chicken before there was a stable.
            server.runOnServer(s -> s.overworld().getEntitiesOfClass(SoldierMob.class, new AABB(site.center).inflate(60), m -> m.role == SoldierMob.Role.GUARD).forEach(SoldierMob::discard));
            until(300, () -> guard() != null && stables().keeper((Mob) guard().getVehicle()) != null, "a guard on something from the stable");
            Vec3 g = server.computeOnServer(s -> guard().position());
            view(g.add(2, 1.6, 2), g, "patrol", 5);
            Play.found(game, world.getServer(), "rider");

            server.runCommand("execute as @p at @s run clayfolk animal tame rabbit");
            until(200, () -> stables().tamer(site.city) != null, "someone with bait");
            game.waitTicks(100);
            Vec3 a = server.computeOnServer(s -> stables().wild(site.city).position());
            view(a.add(1.2, 4, 1.2), a, "taming-bait", 10);
            server.runOnServer(s -> cities().skipTo(cities().clock() + 4500));
            int[] looks = {0};
            until(600, () -> {
                SoldierMob who = stables().tamer(site.city);
                Mob wild = stables().wild(site.city);
                if (looks[0]++ % 60 == 0) Clayfolk.LOG.info("Taming: {} at {}, {} at {}, core {} at {}", who, who == null ? null : who.position(), wild, wild == null ? null : wild.position(), city().stable().taming(), cities().view().now());
                return who != null && who.isPassenger();
            }, "someone who gets on");
            Vec3 b = server.computeOnServer(s -> stables().wild(site.city).position());
            view(b.add(2.2, 1.6, 2.2), b, "taming-ride", 5);

            // Nothing is left when nobody is there, and saving in between changes nothing.
            server.runCommand("tp @a ~700 ~40 ~");
            game.waitTicks(100);
            server.runCommand("save-all flush");
            game.waitTicks(20);
            view(fire.add(0, 8, 12), fire, "stable-again", 5);
            until(200, () -> !stables().out(site.city).isEmpty(), "the stable again");
            game.waitTicks(200);
            int[] n = server.computeOnServer(s -> new int[] {s.overworld().getEntitiesOfClass(Mob.class, new AABB(site.center).inflate(60), Critter::kept).size(), city().stable().beasts().size() + (city().stable().taming() == null ? 0 : 1)});
            Clayfolk.LOG.info("Animals: {} in the world for {} in the core", n[0], n[1]);
            if (n[0] > n[1]) throw new AssertionError(n[0] + " animals for the " + n[1] + " they have");
        }
        Clayfolk.LOG.info("Animal client test passed");
    }

    private static Cities cities() {
        return Clayfolk.cities();
    }

    private static Stables stables() {
        return cities().director().stables();
    }

    private CoreView.City city() {
        return cities().view().cities().get(site.city);
    }

    private SoldierMob guard() {
        return cities().level().getEntitiesOfClass(SoldierMob.class, new AABB(site.center).inflate(40), m -> m.role == SoldierMob.Role.GUARD && m.getVehicle() instanceof Mob).stream().findFirst().orElse(null);
    }

    private void view(Vec3 eye, Vec3 to, String name, int wait) {
        double y = world.getServer().computeOnServer(s -> Math.max(eye.y, s.overworld().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(eye.x), (int) Math.floor(eye.z)) + 1.0));
        Vec3 d = to.subtract(eye.x, y, eye.z);
        double yaw = Math.toDegrees(Math.atan2(d.z, d.x)) - 90, pitch = -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z)));
        world.getServer().runCommand(String.format(java.util.Locale.ROOT, "tp @a %.2f %.2f %.2f %.1f %.1f", eye.x, y - 1.62, eye.z, yaw, pitch));
        game.waitTicks(Math.max(wait, 5));
        game.takeScreenshot(name);
    }

    private void until(int tries, BooleanSupplier done, String what) {
        for (int i = 0; i < tries; i++) {
            if (world.getServer().computeOnServer(s -> done.getAsBoolean())) return;
            game.waitTicks(5);
        }
        throw new AssertionError("never saw " + what);
    }
}

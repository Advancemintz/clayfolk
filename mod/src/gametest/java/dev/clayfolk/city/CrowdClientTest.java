package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.client.ClientFolk;
import dev.clayfolk.folk.GolemMob;
import dev.clayfolk.test.Play;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/** People around a new wonder, and around an avatar that comes home with a load. */
public final class CrowdClientTest implements FabricClientGameTest {
    private ClientGameTestContext game;
    private TestSingleplayerContext world;

    @Override
    public void runTest(ClientGameTestContext context) {
        if (!Play.wanted(getClass())) return;
        game = context;
        try (TestSingleplayerContext w = game.worldBuilder().create()) {
            world = w;
            game.getInput().resizeWindow(1280, 720);
            run("gamerule send_command_feedback false");
            run("gamerule spawn_mobs false");
            run("gamemode spectator @a");
            run("time set 2000");
            Play.awaitCamps(game, world.getServer());
            run("execute as @p run clayfolk goto");
            waitFor(600, () -> cities(x -> !x.places().isEmpty()), "a camp");
            Site site = cities(x -> x.places().getFirst());
            BlockPos c = site.center;
            tp(c.getX() + 0.5, c.getY() + 12, c.getZ() + 0.5, 0, 80);
            run("execute at @p run clayfolk grow 2");
            waitFor(4000, () -> cities(x -> site.piecesUp() >= x.seen().cities().get(site.city).shown() && Works.store(site) != null), "the houses");
            load(site);
            run("execute positioned " + c.getX() + " " + c.getY() + " " + c.getZ() + " run clayfolk wonder library");
            waitFor(4000, () -> cities(x -> Wonders.of(site, Marvel.LIBRARY) != null && Wonders.of(site, Marvel.LIBRARY).finished()), "the library");
            waitFor(2000, () -> cities(x -> !site.sights.isEmpty()), "its altar, and word of it");
            wonder(site);
        }
        Clayfolk.LOG.info("Crowd client test passed");
    }

    private void wonder(Site site) {
        Sight it = cities(x -> site.sights.getFirst());
        for (long left; (left = it.day() + 3000 - cities(Cities::clock)) > 0; ) {
            run("time add " + Math.min(left, 12_000));
            game.waitTicks(30);
        }
        Site.Building b = cities(x -> Wonders.of(site, Marvel.LIBRARY));
        Vec3 door = b.door().at();
        double dx = door.x - it.at().x, dz = door.z - it.at().z, off = Math.hypot(dx, dz);
        look(it.at().add(dx / off * 9, 7, dz / off * 9), it.at().add(dx / off * 4, 0, dz / off * 4));
        long most = 0;
        for (int i = 0; i < 60 && most < 12; i++) {
            game.waitTicks(20);
            most = Math.max(most, gazing());
        }
        picture("crowd-wonder");
        Clayfolk.LOG.info("Audit crowd: {} look at the library", most);
        if (most < 5) throw new AssertionError("only " + most + " came to see it");
        // From close by, one of those on this side.
        double[] who = game.computeOnClient(mc -> ClientFolk.all().stream().filter(m -> m.act == Scene.Act.GAZE || m.act == Scene.Act.POINT)
                .min(java.util.Comparator.comparingDouble(m -> m.position().distanceToSqr(door))).map(m -> new double[] {m.getX(), m.getY(), m.getZ()}).orElse(null));
        if (who == null) return;
        Vec3 p = new Vec3(who[0], who[1], who[2]), way = p.subtract(it.at()).multiply(1, 0, 1).normalize();
        look(p.add(way.scale(3)).add(way.z * 1.5, 1.2, -way.x * 1.5), p.add(way.scale(-2)).add(0, 1, 0));
        picture("crowd-wonder-near");
    }

    /** A real avatar on a short trip, with more in its pockets than it could dig meanwhile. */
    private void load(Site site) {
        BlockPos c = site.center;
        run("time add " + Math.floorMod(3000 - cities(Cities::clock), 24_000L));
        run("gamerule clayfolk:avatar_digging 0"); // it has no work of its own
        game.waitTicks(40);
        AvatarWork.Job job = cities(x -> {
            CoreView.City v = x.seen().cities().get(site.city);
            Road r = site.streets.stream().max(java.util.Comparator.comparingInt(o -> o.way.size())).orElseThrow();
            Vec3 from = Vec3.atBottomCenterOf(r.way.stream().max(java.util.Comparator.comparingDouble(p -> Math.min(20, Math.sqrt(p.distSqr(c))))).orElseThrow());
            GolemMob m = GolemMob.send(x.level(), from, GolemMob.Kind.AVATAR, v.faction(), site.city, 200, 200);
            AvatarWork.Job j = x.labour().start(m, AvatarWork.Want.STONE, 64, 3, Vec3.atBottomCenterOf(c), null, List.of(BlockPos.containing(from)), List.of());
            j.load.put(net.minecraft.world.item.Items.COBBLESTONE, 64 * 12);
            j.load.put(net.minecraft.world.item.Items.OAK_LOG, 64 * 4);
            x.labour().called(m);
            return j;
        });
        waitFor(400, () -> cities(x -> x.escort().of(site.city) != null && !x.escort().of(site.city).children.isEmpty()), "children came");
        waitFor(300, () -> cities(x -> job.over || x.escort().of(site.city).children.stream().anyMatch(m -> m.position().distanceTo(job.m.position()) < 2.5)), "they caught up");
        around(job, "crowd-avatar");
        waitFor(900, () -> cities(x -> x.escort().of(site.city) == null || x.escort().of(site.city).haulers.stream().anyMatch(m -> !m.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD).isEmpty())), "someone took its load");
        around(job, "crowd-haulers");
        int[] carried = {0};
        waitFor(1200, () -> cities(x -> {
            Escort.Party p = x.escort().of(site.city);
            if (p != null) carried[0] = Math.max(carried[0], p.carried);
            return p == null;
        }), "it was all put away");
        Clayfolk.LOG.info("Audit load: {} loads reached the store", carried[0]);
        cities(x -> {
            job.m.discard();
            return 0;
        });
        if (carried[0] == 0) throw new AssertionError("nothing reached the store");
    }

    private void around(AvatarWork.Job job, String name) {
        Vec3 p = cities(x -> job.m.position());
        look(p.add(2.2, 5, 2.2), p.add(0, 0.6, 0));
        picture(name);
    }

    private long gazing() {
        return game.computeOnClient(mc -> ClientFolk.all().stream().filter(m -> m.act == Scene.Act.GAZE || m.act == Scene.Act.POINT).count());
    }

    private void look(Vec3 from, Vec3 to) {
        Vec3 d = to.subtract(from);
        tp(from.x, from.y - 1.62, from.z, (float) Math.toDegrees(Math.atan2(-d.x, d.z)), (float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance())));
        world.getConnection().waitForChunksRender();
        game.waitTicks(3);
    }

    private <T> T cities(Function<Cities, T> f) {
        return world.getServer().computeOnServer(s -> f.apply(Clayfolk.cities()));
    }

    private void run(String command) {
        world.getServer().runCommand(command);
    }

    private void tp(double x, double y, double z, float yaw, float pitch) {
        run("tp @a " + x + " " + y + " " + z + " " + yaw + " " + pitch);
        game.waitTicks(3);
    }

    private void waitFor(int ticks, BooleanSupplier ready, String what) {
        for (int i = 0; i < ticks; i += 5) {
            if (ready.getAsBoolean()) return;
            game.waitTicks(5);
        }
        game.takeScreenshot("failed");
        throw new AssertionError("never happened: " + what);
    }

    private void picture(String name) {
        game.getInput().pressKey(o -> o.keyToggleGui);
        game.waitTicks(2);
        game.takeScreenshot(name);
        game.getInput().pressKey(o -> o.keyToggleGui);
        game.waitTicks(1);
    }
}

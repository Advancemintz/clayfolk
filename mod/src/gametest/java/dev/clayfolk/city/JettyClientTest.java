package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.client.Boats;
import dev.clayfolk.client.ClientFolk;
import dev.clayfolk.client.Murmur;
import dev.clayfolk.test.Play;
import java.util.function.Function;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** A town that grows up beside a river gets a jetty and boats, and so does one at a coast. */
public final class JettyClientTest implements FabricClientGameTest {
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
            run("gamerule advance_weather false");
            run("gamemode spectator @a");
            run("time set 1000");
            Play.awaitCamps(game, world.getServer());
            run("execute as @p run clayfolk goto");
            for (int i = 0; i < 120 && cities(x -> x.places().isEmpty()); i++) game.waitTicks(5);
            Site site = cities(x -> x.places().getFirst());
            BlockPos c = site.center;
            tp(c.getX() + 0.5, c.getY() + 12, c.getZ() + 12, 180, 50);
            game.waitTicks(40);
            water(c, 17, 30);
            run("execute at @p run clayfolk grow 2");
            for (int i = 0; i < 40 && !cities(x -> Jetty.in(site) != null && Jetty.in(site).finished()); i++) game.waitTicks(100);
            check(cities(x -> Jetty.in(site) != null && Jetty.in(site).finished()), "no jetty at the river");
            for (int i = 0; i < 30 && cities(x -> x.scene(site, x.seen().cities().get(site.city)).works().harbour() == null); i++) game.waitTicks(100);
            usual(site);
            see(site, "river");
            run("fill " + at(c, 31, -2, -47) + " " + at(c, 47, -1, 47) + " water");
            // The old one is in the way of looking for a new place.
            cities(x -> {
                Site.Building b = Jetty.in(site);
                for (int i = 0; i < b.done; i++) Builder.remove(x.level(), Repair.cell(b, i));
                site.buildings.remove(b);
                return 0;
            });
            for (int i = 0; i < 40 && !cities(x -> Jetty.in(site) != null && Jetty.in(site).finished()); i++) game.waitTicks(100);
            check(cities(x -> Jetty.in(site) != null && Jetty.in(site).finished()), "no jetty at the coast");
            see(site, "coast");
            // Their clock follows the time of day, but not more than half a day at once.
            for (long left; (left = 18_000 - Math.floorMod(cities(Cities::clock), 24_000L)) > 0; ) {
                run("time add " + Math.min(left, 10_000));
                game.waitTicks(30);
            }
            game.waitTicks(100);
            long night = Math.floorMod(cities(Cities::clock), 24_000L);
            check(night >= 18_000 && night < 19_000, "it is " + night + " for them");
            check(count(true) == 2 && count(false) == 0 && doing(Scene.Act.ROW) == 0, count(true) + " boats, " + count(false) + " lines and " + doing(Scene.Act.ROW) + " at the oars at night");
            picture("boats-night");
            game.runOnClient(mc -> ClientFolk.crowd = 0);
        }
        Clayfolk.LOG.info("Jetty client test passed");
    }

    /** How often anyone is there on a day like any other. */
    private void usual(Site site) {
        run("time set 1000");
        java.util.Map<Scene.Act, Integer> did = new java.util.TreeMap<>();
        java.util.Map<Integer, Integer> rests = new java.util.TreeMap<>(), keeps = new java.util.TreeMap<>();
        for (int i = 0; i < 50; i++) {
            game.waitTicks(i % 5 == 0 ? 60 : 20);
            if (i % 5 == 4) run("time add 900");
            cities(x -> {
                CoreView.City c = x.seen().cities().get(site.city);
                Scene scene = x.scene(site, c);
                for (Soldier s : c.soldiers()) {
                    if (s.job() == Soldier.REST && scene.works().duty(s) >= 0) keeps.merge(scene.works().duty(s), 1, Integer::sum);
                    if (s.job() == Soldier.REST) rests.merge((int) (s.until() - s.since()) / 300 * 300, 1, Integer::sum);
                    did.merge(scene.pose(s, x.clock()).act(), 1, Integer::sum);
                }
                return 0;
            });
        }
        int fish = did.getOrDefault(Scene.Act.ANGLE, 0) + did.getOrDefault(Scene.Act.CAST, 0) + did.getOrDefault(Scene.Act.ROW, 0);
        Clayfolk.LOG.info("Audit usual day: {} of {} people in 50 looks, rests: {}, places kept: {}", did, cities(x -> x.seen().cities().get(site.city).soldiers().size()), rests, keeps);
        check(fish > 50 && did.containsKey(Scene.Act.ROW), "hardly anyone fishes on a usual day: " + did);
    }

    private void water(BlockPos c, int from, int to) {
        run("fill " + at(c, from, 0, -47) + " " + at(c, to, 8, 47) + " air");
        run("fill " + at(c, from, -2, -47) + " " + at(c, to, -1, 47) + " water");
    }

    private static String at(BlockPos c, int x, int y, int z) {
        return (c.getX() + x) + " " + (c.getY() + y) + " " + (c.getZ() + z);
    }

    private void see(Site site, String name) {
        // They look at the water again only now and then.
        for (int i = 0; i < 30 && cities(x -> x.scene(site, x.seen().cities().get(site.city)).works().harbour() == null); i++) game.waitTicks(100);
        run("time set 1000");
        game.runOnClient(mc -> ClientFolk.crowd = 60);
        game.waitTicks(40);
        Harbour h = cities(x -> x.scene(site, x.seen().cities().get(site.city)).works().harbour());
        check(h != null && h.used(0) && h.used(1), "nowhere to go by boat: " + h);
        int[] o = Jetty.OUT[h.turns()];
        // From beside it, a little above the water, looking at its end.
        Vec3 end = h.shore().add(o[0] * 4, 0, o[1] * 4);
        for (int i = 0; i < 90 && !fishing(); i++) {
            look(end.add(o[0] * 5 - o[1] * 6, 5, o[1] * 5 + o[0] * 6), end);
            game.waitTicks(60);
        }
        Clayfolk.LOG.info("Audit {}: {} boats at {}, {} lines, {} row, {} fish from a boat and {} from the jetty", name, count(true), game.computeOnClient(mc -> Boats.boats()), count(false), doing(Scene.Act.ROW), doing(Scene.Act.CAST), doing(Scene.Act.ANGLE));
        check(fishing(), "hardly anyone fishes");
        picture("boats-" + name);
        look(end.add(o[0] * 1.5 - o[1] * 1.8, 1, o[1] * 1.5 + o[0] * 1.8), end.add(-o[0] * 0.4, 0.2, -o[1] * 0.4));
        picture("boats-" + name + "-anglers");
        Vec3 boat = game.computeOnClient(mc -> Boats.boats().getFirst());
        look(boat.add(1.2, 0.9, 1.2), boat.add(0, 0.2, 0));
        picture("boats-" + name + "-near");
        check(count(true) == 2, count(true) + " boats");
        // Close enough to hear them.
        game.runOnClient(mc -> Murmur.forget());
        for (int i = 0; i < 60 && doing(Scene.Act.ROW) == 0; i++) game.waitTicks(20);
        if (doing(Scene.Act.ROW) == 0) return;
        Vec3 now = game.computeOnClient(mc -> ClientFolk.all().stream().filter(m -> m.act == Scene.Act.ROW).findFirst().orElseThrow().position());
        look(now.add(1.3, 1, 1.3), now.add(0, 0.2, 0));
        picture("boats-" + name + "-rowing");
        for (int i = 0; i < 10 && doing(Scene.Act.ROW) > 0; i++) game.waitTicks(10);
        check(game.computeOnClient(mc -> Murmur.heard()).containsKey(Murmur.Kind.ROW), "no oars are heard");
    }

    /** From both boats, and at least two from the jetty. */
    private boolean fishing() {
        return doing(Scene.Act.CAST) == 2 && doing(Scene.Act.ANGLE) >= 2 && count(false) >= 4;
    }

    private void look(Vec3 from, Vec3 to) {
        Vec3 d = to.subtract(from);
        // Its eyes are higher than its feet.
        tp(from.x, from.y - 1.62, from.z, (float) Math.toDegrees(Math.atan2(-d.x, d.z)), (float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance())));
        world.getConnection().waitForChunksRender();
    }

    private int count(boolean boats) {
        return game.computeOnClient(mc -> Boats.count(boats));
    }

    private long doing(Scene.Act act) {
        return game.computeOnClient(mc -> ClientFolk.all().stream().filter(m -> m.act == act).count());
    }

    private <T> T cities(Function<Cities, T> f) {
        return world.getServer().computeOnServer(s -> f.apply(Clayfolk.cities()));
    }

    private void run(String command) {
        world.getServer().runCommand(command);
    }

    private void tp(double x, double y, double z, float yaw, float pitch) {
        run(String.format(java.util.Locale.ROOT, "tp @p %f %f %f %f %f", x, y, z, yaw, pitch));
        game.waitTicks(5);
    }

    private void picture(String name) {
        game.getInput().pressKey(o -> o.keyToggleGui);
        game.waitTicks(2);
        game.takeScreenshot(name);
        game.getInput().pressKey(o -> o.keyToggleGui);
        game.waitTicks(1);
    }

    private static void check(boolean ok, String problem) {
        if (!ok) throw new AssertionError(problem);
    }
}

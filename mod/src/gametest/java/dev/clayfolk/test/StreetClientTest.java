package dev.clayfolk.test;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.city.CoreView;
import dev.clayfolk.city.Scene;
import dev.clayfolk.city.Site;
import dev.clayfolk.city.Soldier;
import dev.clayfolk.client.ClientFolk;
import dev.clayfolk.net.Packets;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;

/**
 * A town through the day, and what it costs to draw 400 people. Set
 * CLAYFOLK_ONLY=StreetClientTest and compare the "Audit" lines of two versions.
 */
public final class StreetClientTest extends Play {
    @Override
    public void runTest(ClientGameTestContext context) {
        if (!wanted(getClass())) return;
        game = context;
        try (TestSingleplayerContext w = game.worldBuilder().create()) {
            world = w;
            game.getInput().resizeWindow(1280, 720);
            run("gamerule send_command_feedback false");
            run("gamerule spawn_mobs false");
            run("gamemode spectator @a");
            run("time set 1000");
            awaitCamps(game, world.getServer());
            run("execute as @p run clayfolk goto");
            waitFor(600, () -> cities(x -> !x.places().isEmpty()), "a camp appeared");
            Site site = cities(x -> x.places().getFirst());
            BlockPos c = site.center;
            tp(c.getX() + 0.5, c.getY() + 12, c.getZ() + 12, 180, 50);
            run("execute at @p run clayfolk grow 1");
            for (int i = 0; i < 30 && !cities(x -> {
                CoreView.City v = x.seen().cities().get(site.city);
                return site.piecesUp() >= v.shown() && site.streets.size() > site.buildings.size() / 2;
            }); i++) game.waitTicks(100);
            run("execute at @p run clayfolk streets gravel");
            game.waitTicks(200);
            // Above a street, seven blocks from the fire.
            BlockPos eye = cities(x -> site.streets.stream().flatMap(r -> r.way.stream()).min(java.util.Comparator.comparingDouble(b -> Math.abs(Math.sqrt(b.distSqr(c)) - 7))).orElseThrow());
            float yaw = (float) Math.toDegrees(Math.atan2(eye.getX() - c.getX(), c.getZ() - eye.getZ()));
            game.runOnClient(mc -> ClientFolk.crowd = 120);
            for (int[] time : new int[][] {{1200, 1}, {5600, 2}, {10_200, 3}, {12_350, 4}}) {
                String name = List.of("morning", "noon", "evening", "dusk").get(time[1] - 1);
                tp(c.getX() + 0.5, c.getY() + 9, c.getZ() + 13, 180, 42);
                world.getConnection().waitForChunksRender();
                hour(time[0]);
                game.waitTicks(40);
                picture("streets-" + name);
                tp(eye.getX() + 0.5, eye.getY() + 0.9, eye.getZ() + 0.5, yaw, 28);
                game.waitTicks(20);
                picture("streets-" + name + "-near");
                switch (time[1]) {
                    case 1 -> watch(Scene.Act.SWEEP, Scene.Act.LIFT);
                    case 2 -> {
                        stall(site);
                        watch(Scene.Act.DIG, Scene.Act.LAY, Scene.Act.TALK, Scene.Act.GUARD);
                    }
                    case 3 -> watch(Scene.Act.SIT);
                    default -> {}
                }
            }
            game.runOnClient(mc -> ClientFolk.crowd = 0);
            game.waitTicks(3);
            drawn();
            rain(site);
            pit(site);
            crowd(c);
        }
        Clayfolk.LOG.info("Street client test passed");
    }

    private void stall(Site site) {
        var stall = game.computeOnClient(mc -> scene(site).stalls().getFirst());
        double a = Math.toRadians(stall.face()), ax = -Math.sin(a), az = Math.cos(a);
        tp(stall.table().x + ax * 1.5 + az * 0.6, stall.table().y - 0.9, stall.table().z + az * 1.5 - ax * 0.6, stall.face() + 180 + 22, 22);
        game.waitTicks(20);
        picture("streets-stall");
        check(game.computeOnClient(mc -> dev.clayfolk.client.Props.count(true)) > 0, "no stall is shown");
    }

    /** The heap of clay beside a pit, and those who bring it there and take it away. */
    private void pit(Site site) {
        // Not every day do they have a pit with more in it than was taken home at once.
        boolean lies = false;
        for (int day = 0; day < 8 && !lies; day++) {
            hour(5000);
            for (int i = 0; i < 6 && !lies; i++) {
                game.waitTicks(50);
                lies = game.computeOnClient(mc -> scene(site).works().heaps().keySet().stream().anyMatch(k -> inReach(scene(site), k)));
            }
            String had = cities(x -> x.seen().cities().get(site.city).holdings() + ", ways to " + x.scene(site, x.seen().cities().get(site.city)).routes().keySet());
            Clayfolk.LOG.info("Audit pits: {}, heaps at {}", had, game.computeOnClient(mc -> scene(site).works().heaps()));
        }
        if (!lies) {
            Clayfolk.LOG.warn("No clay lay at a pit in reach for eight days, so there is no picture of one. LifeTests looks at the heaps.");
            return;
        }
        double[] at = game.computeOnClient(mc -> {
            Scene c = scene(site);
            return c.works().heaps().keySet().stream().filter(k -> inReach(c, k)).findFirst().map(i -> {
                var r = c.routes().get(i);
                var h = dev.clayfolk.city.Works.heap(r);
                return new double[] {h.x, h.y, h.z, r.end().x, r.end().z, i};
            }).orElse(null);
        });
        double dx = at[0] - at[3], dz = at[2] - at[4], off = Math.hypot(dx, dz);
        tp(at[0] + dx / off * 1.8, at[1] - 0.7, at[2] + dz / off * 1.8, (float) Math.toDegrees(Math.atan2(dx, -dz)), 25);
        world.getConnection().waitForChunksRender();
        waitFor(200, () -> game.computeOnClient(mc -> dev.clayfolk.client.Props.count(false)) > 0, "a heap was shown");
        for (int i = 0; i < 40 && game.computeOnClient(mc -> ClientFolk.all().stream().noneMatch(m -> m.act == Scene.Act.LIFT && Math.hypot(m.getX() - at[0], m.getZ() - at[2]) < 1.5)); i++) game.waitTicks(10);
        picture("streets-pit");
    }

    /** A town is only told to those within 160 blocks of it, and some pits are further out. */
    private static boolean inReach(Scene c, int pit) {
        var r = c.routes().get(pit);
        return r != null && Math.hypot(r.end().x - c.center().getX(), r.end().z - c.center().getZ()) < 140;
    }

    /** From close by, whoever is seen to do it first. */
    private void watch(Scene.Act... acts) {
        for (Scene.Act act : acts) {
            boolean seen = false;
            for (int i = 0; i < 25 && !seen; i++) {
                double[] at = game.computeOnClient(mc -> ClientFolk.all().stream().filter(m -> m.act == act && (act != Scene.Act.TALK || m.speaks)).findFirst().map(m -> new double[] {m.getX(), m.getY(), m.getZ(), m.yBodyRot}).orElse(null));
                seen = at != null;
                if (!seen) {
                    game.waitTicks(20);
                    continue;
                }
                double yaw = Math.toRadians(at[3] + 40);
                tp(at[0] - Math.sin(yaw) * 1.3, at[1] - 1.05, at[2] + Math.cos(yaw) * 1.3, (float) at[3] + 220, 20);
                game.waitTicks(5);
                picture("moves-" + act.name().toLowerCase(java.util.Locale.ROOT));
            }
            Clayfolk.LOG.info("Audit moves: {} was {} at {}, among {}", act, seen ? "seen" : "not seen", clock(),
                    game.computeOnClient(mc -> ClientFolk.all().stream().collect(java.util.stream.Collectors.groupingBy(m -> m.act, java.util.TreeMap::new, java.util.stream.Collectors.counting()))));
        }
    }

    private static Scene scene(Site site) {
        return ClientFolk.known().keySet().stream().map(Packets.Seen::scene).filter(c -> c.city() == site.city).findFirst().orElseThrow();
    }

    /** Those who have nothing to do go indoors, and come out again. */
    private void rain(Site site) {
        BlockPos c = site.center;
        hour(3000);
        tp(c.getX() + 0.5, c.getY() + 9, c.getZ() + 13, 180, 42);
        game.runOnClient(mc -> ClientFolk.crowd = 0);
        game.waitTicks(100);
        run("weather rain");
        game.waitTicks(500);
        int out = game.computeOnClient(mc -> ClientFolk.known().entrySet().stream().filter(e -> e.getKey().scene().city() == site.city).mapToInt(e -> (int) e.getKey().soldiers().stream()
                .filter(s -> s.job() == Soldier.REST && s.hash(6) % 5 != 0 && s.until() - mc.level.getGameTime() - e.getValue() > 800 && mc.level.getGameTime() + e.getValue() - s.since() > 600
                        && e.getKey().scene().pose(s, mc.level.getGameTime() + e.getValue()).act() != Scene.Act.HIDDEN).count()).sum());
        picture("streets-rain");
        check(game.computeOnClient(mc -> scene(site).works().wetUntil() == Long.MAX_VALUE), "nobody noticed the rain");
        check(out == 0, out + " with nothing to do are out in the rain");
        run("weather clear");
        game.waitTicks(100);
    }

    /** Their clock follows the world's, but it can be some minutes ahead. */
    private void hour(int time) {
        run("time add " + Math.floorMod(time - clock(), 24_000L));
        game.waitTicks(30);
        check(clock() >= time && clock() < time + 200, "it is " + clock() + " for them and not " + time);
        // Not while they hide from someone.
        waitFor(3000, () -> game.computeOnClient(mc -> ClientFolk.known().entrySet().stream().noneMatch(e -> e.getKey().scene().hiddenUntil() > mc.level.getGameTime() + e.getValue())), "they came out again");
    }

    private long clock() {
        return game.computeOnClient(mc -> Math.floorMod(mc.level.getGameTime() + ClientFolk.known().values().iterator().next(), 24_000L));
    }

    /** Every picture is where the server says. */
    private void drawn() {
        int[] n = game.computeOnClient(mc -> {
            int right = 0, wrong = 0;
            for (Map.Entry<Packets.Seen, Long> e : ClientFolk.known().entrySet()) for (Soldier s : e.getKey().soldiers()) {
                var m = ClientFolk.picture(e.getKey().scene().city(), s.key());
                if (m == null) continue;
                long now = mc.level.getGameTime() + e.getValue();
                boolean near = false;
                for (long at = now - 1; at <= now; at++) {
                    Scene.Pose p = e.getKey().scene().pose(s, at);
                    near |= Math.hypot(p.x() - m.getX(), p.z() - m.getZ()) < 0.7;
                }
                if (near) right++;
                else wrong++;
            }
            return new int[] {right, wrong};
        });
        check(n[1] == 0, n[1] + " of " + (n[0] + n[1]) + " are drawn in the wrong place");
    }

    /** The orders of a few people, given to 400, on this client only. */
    private void crowd(BlockPos c) {
        hour(4000);
        tp(c.getX() + 0.5, c.getY() + 9, c.getZ() + 13, 180, 42);
        game.waitTicks(60);
        double none = frame();
        // Some of them live around fires that are out of sight, so more until 400 can be seen.
        for (int n = 400; n <= 4000 && game.computeOnClient(mc -> ClientFolk.shown()) < 400; n += 200) {
            int most = n;
            game.runOnClient(mc -> ClientFolk.crowd = most);
            game.waitTicks(3);
        }
        game.waitTicks(40);
        double all = frame();
        long tick = game.computeOnClient(mc -> {
            long t = System.nanoTime();
            long clock = 0;
            for (int i = 0; i < 100; i++) for (Map.Entry<Packets.Seen, Long> e : ClientFolk.known().entrySet()) {
                List<Soldier> who = e.getKey().soldiers();
                for (int k = 0; k < 400; k++) clock += e.getKey().scene().pose(who.get(k % who.size()), mc.level.getGameTime() + e.getValue() + i).act().ordinal();
            }
            return (System.nanoTime() - t) / 100_000 + clock / Long.MAX_VALUE;
        });
        Clayfolk.LOG.info("Audit crowd: {} ms a frame with those who live there, {} ms with {} on show, {} us a tick to find 400", none, all, game.computeOnClient(mc -> ClientFolk.shown()), tick);
        picture("streets-crowd");
        game.runOnClient(mc -> ClientFolk.crowd = 0);
    }

    private double frame() {
        long[] times = new long[120];
        for (int i = 0; i < times.length; i++) {
            times[i] = game.computeOnClient(mc -> mc.getFrameTimeNs());
            game.waitTick();
        }
        Arrays.sort(times);
        return Math.round(times[times.length / 2] / 1e4) / 100.0;
    }
}

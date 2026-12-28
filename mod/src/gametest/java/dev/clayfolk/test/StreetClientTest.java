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
            for (int[] time : new int[][] {{1200, 1}, {6000, 2}, {11_700, 3}, {12_350, 4}}) {
                String name = List.of("morning", "noon", "evening", "dusk").get(time[1] - 1);
                tp(c.getX() + 0.5, c.getY() + 9, c.getZ() + 13, 180, 42);
                world.getConnection().waitForChunksRender();
                hour(time[0]);
                game.waitTicks(40);
                picture("streets-" + name);
                tp(eye.getX() + 0.5, eye.getY() + 0.9, eye.getZ() + 0.5, yaw, 28);
                game.waitTicks(20);
                picture("streets-" + name + "-near");
            }
            game.runOnClient(mc -> ClientFolk.crowd = 0);
            game.waitTicks(3);
            drawn();
            crowd(c);
        }
        Clayfolk.LOG.info("Street client test passed");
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

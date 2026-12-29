package dev.clayfolk.test;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.city.Bodies;
import dev.clayfolk.city.CoreView;
import dev.clayfolk.city.Scene;
import dev.clayfolk.city.Site;
import dev.clayfolk.city.Soldier;
import dev.clayfolk.client.ClientFolk;
import dev.clayfolk.folk.SoldierMob;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;

/**
 * 600 people of a town in real land, first as pictures and then as real mobs: what a frame and a server tick cost, and
 * whether they get to where they work. Only runs when asked for with CLAYFOLK_ONLY. CLAYFOLK_SEEDS picks the land.
 */
public final class RealClientTest extends Play {
    private static final int PEOPLE = 700;
    private static long began, spent;
    private static int counted;

    @Override
    public void runTest(ClientGameTestContext context) {
        if (System.getenv("CLAYFOLK_ONLY") == null || !wanted(getClass())) return;
        game = context;
        ClientTickEvents.START_LEVEL_TICK.register(l -> began = System.nanoTime());
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (mc.level == null) return;
            spent += System.nanoTime() - began;
            counted++;
        });
        String seeds = System.getenv("CLAYFOLK_SEEDS");
        for (String seed : (seeds == null ? "hills" : seeds).split(",")) town(seed);
        Clayfolk.LOG.info("Real client test passed");
    }

    private void town(String seed) {
        try (TestSingleplayerContext w = game.worldBuilder().setUseConsistentSettings(false).adjustSettings(s -> {
            s.setSeed(seed);
            s.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE);
            s.setAllowCommands(true);
        }).create()) {
            world = w;
            // Without a graphics card a big picture takes so long that nothing else would show in the times.
            game.getInput().resizeWindow(320, 180);
            run("gamerule send_command_feedback false");
            run("gamemode spectator @a");
            run("time set 2000");
            awaitCamps(game, w.getServer());
            BlockPos at = cities(x -> x.largest(1)).getFirst();
            tp(at.getX(), 150, at.getZ(), 0, 90);
            waitFor(900, () -> cities(x -> x.places().stream().anyMatch(s -> s.center.distSqr(at.atY(s.center.getY())) < 48 * 48)), "a camp appeared");
            Site site = cities(x -> x.places().stream().filter(s -> s.center.distSqr(at.atY(s.center.getY())) < 48 * 48).findFirst().orElseThrow());
            BlockPos c = site.center;
            tp(c.getX(), c.getY() + 40, c.getZ() + 1, 180, 85);
            run("execute at @p run clayfolk grow 1");
            for (int i = 0; i < 30 && !cities(x -> site.piecesUp() >= x.seen().cities().get(site.city).shown() && site.streets.size() > site.buildings.size() / 2); i++) game.waitTicks(100);
            run("time set 3000");
            game.waitTicks(200);
            tp(c.getX() + 0.5, c.getY() + 12, c.getZ() + 16, 180, 40);
            w.getConnection().waitForChunksRender();
            game.waitTicks(60);
            measure(seed, "few people, pictures");
            Bodies.crowd = PEOPLE;
            game.waitTicks(100);
            measure(seed, "pictures");
            photo("real-" + seed + "-pictures");
            run("gamerule clayfolk:real_people true");
            game.waitTicks(300);
            measure(seed, "real");
            photo("real-" + seed + "-mobs");
            tp(c.getX() + 0.5, c.getY() + 2, c.getZ() + 7, 180, 15);
            game.waitTicks(20);
            photo("real-" + seed + "-near");
            int real = game.computeOnClient(mc -> ClientFolk.real());
            check(real > PEOPLE / 3, "only " + real + " real people reached the client");
            double worst = 0;
            int many = 0;
            for (int i = 0; i < 8; i++) {
                double bad = cities(x -> astray(x.scene(site, x.seen().cities().get(site.city)), site.city, x.seen().cities().get(site.city), x.clock()));
                worst = Math.max(worst, bad);
                if (bad > 0.05) many++;
                check(bad < 0.25, Math.round(bad * 100) + "% are not where they mean to be");
                game.waitTicks(150);
            }
            Clayfolk.LOG.info("Audit real: {}% astray at worst, {} times many, {} jumps", Math.round(worst * 100), many, (Object) cities(x -> x.bodies().jumps));
            check(many <= 2, "too many are often not where they mean to be");
        } finally {
            Bodies.crowd = 0;
        }
    }

    private void photo(String name) {
        game.getInput().resizeWindow(1280, 720);
        game.waitTicks(4);
        picture(name);
        game.getInput().resizeWindow(320, 180);
        game.waitTicks(4);
    }

    /** The part of them that is far from where their work wants them. */
    private static double astray(Scene scene, int city, CoreView.City c, long clock) {
        List<Double> off = new ArrayList<>();
        List<String> worst = new ArrayList<>();
        int walking = 0, held = 0, climbing = 0, own = 0, ownFar = 0;
        for (Soldier it : Bodies.people(c.soldiers(), clock)) {
            SoldierMob m = Clayfolk.cities().bodies().of(city, it.key());
            if (m == null || m.isRemoved()) continue;
            Scene.Pose p = scene.pose(it, clock);
            if (p.act() == Scene.Act.HIDDEN) continue;
            double d = Math.hypot(p.x() - m.getX(), p.z() - m.getZ());
            off.add(d);
            if (it.generation() != 77) {
                own++;
                if (d > 2) ownFar++;
            }
            if (m.feet().stuck() > 20) held++;
            if (Math.hypot(m.getX() - m.xo, m.getZ() - m.zo) > 0.01) walking++;
            if (m.feet().scrambling()) climbing++;
            if (d > 2 && worst.size() < 6) worst.add(String.format(Locale.ROOT, "job %d %s at %.1f %.1f %.1f, wants %.1f %.1f %.1f, stuck %d, on ground %s in %s", it.job(), p.act(), m.getX(), m.getY(), m.getZ(), p.x(), p.y(), p.z(),
                    m.feet().stuck(), m.onGround(), m.level().getBlockState(m.blockPosition()).getBlock()));
        }
        double[] d = off.stream().mapToDouble(x -> x).sorted().toArray();
        if (d.length == 0) return 1;
        Clayfolk.LOG.info(String.format(Locale.ROOT, "Audit real: %d bodies, %d walking: half within %.2f, 90%% %.2f, 99%% %.2f, furthest %.2f, %d held up, %d climbing, %d of the %d who really live there are far off, ways to %s; %s", d.length, walking, d[d.length / 2], d[d.length * 9 / 10], d[d.length * 99 / 100], d[d.length - 1], held, climbing, ownFar, own, scene.routes().keySet(), worst));
        return Arrays.stream(d).filter(x -> x > 2).count() / (double) d.length;
    }

    private void measure(String seed, String what) {
        double[] frames = new double[200];
        spent = 0;
        counted = 0;
        for (int i = 0; i < frames.length; i++) {
            frames[i] = game.computeOnClient(mc -> mc.getFrameTimeNs() / 1e6);
            game.waitTick();
        }
        double[] server = world.getServer().computeOnServer(s -> Arrays.stream(s.getTickTimesNanos()).mapToDouble(t -> t / 1e6).sorted().toArray());
        Arrays.sort(frames);
        Clayfolk.LOG.info(String.format(Locale.ROOT, "Audit real: %s, %s: a frame %.2f ms, 95%% under %.2f; a client tick %.2f; a server tick %.2f ms, slowest %.2f; %d on show, %d real, %d fps", seed, what, frames[frames.length / 2], frames[frames.length * 95 / 100],
                spent / 1e6 / Math.max(1, counted), server[server.length / 2], server[server.length - 1], game.computeOnClient(mc -> ClientFolk.shown()), game.computeOnClient(mc -> ClientFolk.real()), game.computeOnClient(mc -> mc.getFps())));
    }
}

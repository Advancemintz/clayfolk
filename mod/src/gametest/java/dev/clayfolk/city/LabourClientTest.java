package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.folk.GolemMob;
import dev.clayfolk.test.Play;
import java.util.List;
import java.util.function.Function;
import java.util.function.BooleanSupplier;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** An avatar at work in real land, and the holes it made while the player was gone. CLAYFOLK_SEEDS picks the land. */
public final class LabourClientTest implements FabricClientGameTest {
    private ClientGameTestContext game;
    private TestSingleplayerContext world;

    @Override
    public void runTest(ClientGameTestContext game) {
        if (!Play.wanted(getClass())) return;
        this.game = game;
        String seeds = System.getenv("CLAYFOLK_SEEDS");
        for (String seed : (seeds == null || seeds.isBlank() ? "hills" : seeds).split(",")) work(seed);
        Clayfolk.LOG.info("Labour client test passed");
    }

    private <T> T cities(Function<Cities, T> f) {
        return world.getServer().computeOnServer(s -> f.apply(Clayfolk.cities()));
    }

    private void run(String command) {
        world.getServer().runCommand(command);
    }

    private void waitFor(int ticks, BooleanSupplier ready, String what) {
        for (int i = 0; i < ticks; i += 10) {
            if (ready.getAsBoolean()) return;
            game.waitTicks(10);
        }
        throw new AssertionError(what + " did not happen in " + ticks + " ticks");
    }

    private void work(String seed) {
        try (TestSingleplayerContext w = game.worldBuilder().setUseConsistentSettings(false).adjustSettings(s -> {
            s.setSeed(seed);
            s.setGameMode(WorldCreationUiState.SelectedGameMode.CREATIVE);
            s.setAllowCommands(true);
        }).create()) {
            world = w;
            game.getInput().resizeWindow(1280, 720);
            run("time set 500");
            run("gamerule send_command_feedback false");
            Play.awaitCamps(game, w.getServer());
            run("execute as @p run clayfolk goto");
            waitFor(1500, () -> cities(x -> !x.places().isEmpty()), "a camp");
            Site site = cities(x -> x.places().getFirst());
            BlockPos c = site.center;
            run("tp @a " + c.getX() + " " + (c.getY() + 12) + " " + c.getZ() + " 0 -90"); // the sky is quick to draw
            run("effect give @a night_vision infinite 0 true");
            run("execute at @p run clayfolk grow 3");
            run("execute at @p run clayfolk giant avatar");
            waitFor(2000, () -> cities(x -> x.labour().job(site.city) != null), "work for the avatar");
            AvatarWork.Job job = cities(x -> x.labour().job(site.city));
            String last = "";
            int broken = 0;
            boolean shown = false;
            for (int i = 0; i < 700 && !job.over && job.broken < 90; i++) {
                game.waitTicks(10);
                String now = cities(x -> job.toString());
                if (i % 20 == 0) Clayfolk.LOG.info("Labour {}: {}", seed, last = now);
                broken = job.broken;
                if (!shown && broken >= 60) {
                    shown = true;
                    if (job.dig != null) look(cities(x -> List.copyOf(job.dig.way)), job.m, "labour-" + seed + "-at-work");
                    run("gamemode creative @a");
                    run("tp @a " + c.getX() + " " + (c.getY() + 12) + " " + c.getZ() + " 0 -90");
                }
            }
            Clayfolk.LOG.info("Labour {}: over {} after {} blocks. {}", seed, job.over, broken, last);
            if (broken < 5) throw new AssertionError("it dug " + broken + " blocks: " + last);
            // Six days with nobody near, and all the clay they can store.
            world.getServer().runOnServer(x -> Clayfolk.cities().cityAct("give", site.city, "pieces", 64 * 600));
            run("tp @a " + (c.getX() + 1500) + " 200 " + c.getZ());
            run("gamemode spectator @a");
            game.waitTicks(200);
            for (int i = 0; i < 6; i++) {
                run("clayfolk skip 1");
                game.waitTicks(40);
            }
            run("tp @a " + c.getX() + " " + (c.getY() + 40) + " " + c.getZ() + " 0 -90");
            waitFor(600, () -> cities(x -> x.seen().cities().get(site.city) != null && x.seen().cities().get(site.city).labour() != null), "the city came back");
            int owed = owed(site);
            Clayfolk.LOG.info("Labour {}: owed {} of {}", seed, owed, cities(x -> x.seen().cities().get(site.city).labour()));
            if (owed == 0) throw new AssertionError("it did nothing while the player was away");
            waitFor(6000, () -> owed(site) < owed, "the holes were made");
            game.waitTicks(800);
            List<BlockPos> way = cities(x -> x.labour().digs().stream().filter(d -> d.city == site.city).max(java.util.Comparator.comparingInt(d -> d.way.size())).map(d -> List.copyOf(d.way)).orElse(List.of()));
            Clayfolk.LOG.info("Labour {}: owed {} now, {} long. {}", seed, owed(site), way.size(), cities(Cities::pace).parts());
            if (way.size() > 3) look(way, null, "labour-" + seed + "-after");
        }
    }

    private int owed(Site site) {
        return cities(x -> x.seen().cities().get(site.city).labour().owed().stream().mapToInt(n -> n).sum());
    }

    /** From outside, from the middle, and at the end, or at the one who digs there. */
    private void look(List<BlockPos> way, GolemMob m, String name) {
        run("gamemode spectator @a");
        BlockPos a = way.getFirst(), b = way.get(way.size() / 2), z = way.get(Math.max(0, way.size() - 5));
        Vec3 first = Vec3.atBottomCenterOf(a), on = Vec3.atBottomCenterOf(way.get(Math.min(way.size() - 1, 3)));
        Vec3 back = first.subtract(on).multiply(1, 0, 1).normalize().scale(5);
        shot(first.add(back).add(1.5, 3.5, 1.5), first.add(on).scale(0.5), name + "-1");
        shot(Vec3.atBottomCenterOf(b).add(0, 1.5, 0), Vec3.atBottomCenterOf(way.get(Math.min(way.size() - 1, way.size() / 2 + 3))).add(0, 0.8, 0), name + "-2");
        shot(Vec3.atBottomCenterOf(z).add(0, 1.5, 0), m != null ? m.position().add(0, 1, 0) : Vec3.atBottomCenterOf(way.getLast()).add(0, 0.8, 0), name + "-3");
    }

    private void shot(Vec3 eye, Vec3 at, String name) {
        Vec3 d = at.subtract(eye);
        double yaw = Math.toDegrees(Math.atan2(d.z, d.x)) - 90, pitch = -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z)));
        run(String.format(java.util.Locale.ROOT, "tp @a %.2f %.2f %.2f %.1f %.1f", eye.x, eye.y - 1.62, eye.z, yaw, pitch));
        game.waitTicks(20);
        world.getConnection().waitForChunksRender();
        game.getInput().pressKey(o -> o.keyToggleGui);
        game.waitTicks(2);
        game.takeScreenshot(name);
        game.getInput().pressKey(o -> o.keyToggleGui);
    }
}

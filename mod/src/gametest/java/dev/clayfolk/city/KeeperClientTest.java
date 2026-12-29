package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.client.ClientFolk;
import dev.clayfolk.test.Play;
import java.util.function.Function;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** Whether somebody is at the stalls and at the gates of a real town, where many have work all day. */
public final class KeeperClientTest implements FabricClientGameTest {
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
            run("execute at @p run clayfolk grow 2");
            game.waitTicks(200);
            run("execute at @p run clayfolk wall fence");
            for (int i = 0; i < 80 && !cities(x -> !scene(x, site).works().posts().isEmpty() && free(x, site) > 60); i++) game.waitTicks(100);
            kept(site);
            game.runOnClient(mc -> ClientFolk.crowd = 60);
            run("time set 2000");
            game.waitTicks(1000);
            Streets.Stall stall = cities(x -> scene(x, site).stalls().getFirst());
            Vec3 at = stall.table(), from = stall.seller().subtract(at).multiply(1, 0, 1).normalize();
            look(at.subtract(from.scale(1.6)).add(0, 0.9, 0), at.add(0, 0.2, 0));
            picture("keeper-stall");
            // From the inside, at one where somebody is.
            for (int i = 0; i < 40 && guard() == null; i++) game.waitTicks(40);
            Vec3 post = guard();
            check(post != null, "nobody is at a gate");
            Vec3 in = Vec3.atBottomCenterOf(c).subtract(post).multiply(1, 0, 1).normalize();
            look(post.add(in.scale(1.9)).add(in.z * 0.7, 0.9, -in.x * 0.7), post.add(0, 0.3, 0));
            picture("keeper-gate");
            game.runOnClient(mc -> ClientFolk.crowd = 0);
        }
        Clayfolk.LOG.info("Keeper client test passed");
    }

    private Vec3 guard() {
        return game.computeOnClient(mc -> ClientFolk.all().stream().filter(m -> m.act == Scene.Act.GUARD).findFirst().map(m -> m.position()).orElse(null));
    }

    /** How often somebody is there by day, and how often it would be so if they went by their numbers. */
    private void kept(Site site) {
        run("time set 1000");
        game.waitTicks(1300);
        int[] all = new int[7];
        for (int i = 0; i < 48; i++) {
            game.waitTicks(20);
            // They need a while after time has jumped.
            if (i % 12 == 11) run("time add 1500");
            if (i % 12 < 6) continue;
            int[] now = cities(x -> {
                Scene scene = scene(x, site), old = scene.with(scene.works().byNumber());
                int[] n = new int[] {0, 0, 0, 0, scene.stalls().size(), scene.works().posts().size(), free(x, site)};
                for (Soldier s : x.seen().cities().get(site.city).soldiers()) for (int k = 0; k < 2; k++) {
                    Scene.Pose p = (k == 0 ? scene : old).pose(s, x.clock());
                    if (p.act() == Scene.Act.GUARD) n[k * 2 + 1]++;
                    if (p.act() == Scene.Act.TALK && scene.stalls().stream().anyMatch(b -> Math.hypot(b.seller().x - p.x(), b.seller().z - p.z()) < 0.1)) n[k * 2]++;
                }
                return n;
            });
            for (int k = 0; k < all.length; k++) all[k] += now[k];
        }
        Clayfolk.LOG.info("Audit kept: {} of {} stalls and {} of {} posts at gates. By number it would be {} and {}. On average {} of {} have nothing to do", all[0], all[4], all[1], all[5], all[2], all[3], all[6] / 24,
                cities(x -> x.seen().cities().get(site.city).soldiers().size()));
        check(all[0] * 3 > all[4] && all[1] * 3 > all[5], "hardly anyone keeps the stalls and gates");
    }

    private static Scene scene(Cities x, Site site) {
        return x.scene(site, x.seen().cities().get(site.city));
    }

    private static int free(Cities x, Site site) {
        return (int) x.seen().cities().get(site.city).soldiers().stream().filter(s -> s.job() == Soldier.REST).count();
    }

    private void look(Vec3 from, Vec3 to) {
        Vec3 d = to.subtract(from);
        // Its eyes are higher than its feet.
        tp(from.x, from.y - 1.62, from.z, (float) Math.toDegrees(Math.atan2(-d.x, d.z)), (float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance())));
        world.getConnection().waitForChunksRender();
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

package dev.clayfolk.test;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.city.CoreView;
import dev.clayfolk.city.Site;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;

/** A camp is made a great city, and builds all of it in a real world. */
public final class DistrictClientTest extends Play {
    @Override
    public void runTest(ClientGameTestContext context) {
        if (!wanted(getClass())) return;
        game = context;
        // Flat ground, or real terrain with CLAYFOLK_SEEDS.
        String seeds = System.getenv("CLAYFOLK_SEEDS");
        for (String seed : seeds == null ? new String[] {""} : seeds.split(",")) great(seed);
        Clayfolk.LOG.info("District client test passed");
    }

    private void great(String seed) {
        var builder = game.worldBuilder();
        if (!seed.isEmpty()) {
            builder = builder.setUseConsistentSettings(false).adjustSettings(w -> {
                w.setSeed(seed);
                w.setGameMode(net.minecraft.client.gui.screens.worldselection.WorldCreationUiState.SelectedGameMode.CREATIVE);
                w.setAllowCommands(true);
            });
        }
        try (TestSingleplayerContext w = builder.create()) {
            world = w;
            game.getInput().resizeWindow(1280, 720);
            run("gamerule send_command_feedback false");
            run("gamemode spectator @a");
            run("time set 2000");
            awaitCamps(game, world.getServer());
            BlockPos at = cities(x -> x.largest(1)).getFirst();
            tp(at.getX(), seed.isEmpty() ? 10 : 150, at.getZ(), 0, 90);
            waitFor(900, () -> cities(x -> x.places().stream().anyMatch(s -> near(s, at))), "a camp appeared");
            Site site = cities(x -> x.places().stream().filter(s -> near(s, at)).findFirst().orElseThrow());
            BlockPos c = site.center;
            Clayfolk.LOG.info("Audit seed {} at {}", seed, c);
            tp(c.getX(), c.getY() + 40, c.getZ() + 1, 180, 85);
            run("execute at @p run clayfolk grow 4");
            run("execute at @p run clayfolk wall great");
            long t = System.nanoTime();
            for (int i = 0; i < 20 && !cities(x -> {
                CoreView.City v = x.seen().cities().get(site.city);
                return v != null && v.great() && site.piecesUp() >= v.shown() && site.quarters.size() >= 4;
            }); i++) {
                game.waitTicks(200);
                Clayfolk.LOG.info("Audit growing: {}", (Object) cities(x -> {
                    CoreView.City v = x.seen().cities().get(site.city);
                    return site.piecesUp() + " pieces, " + site.quarters.size() + " districts, " + site.streets.size() + " streets, wanted " + (v == null ? "?" : v.shown() + " " + v.wall());
                }));
            }
            run("clayfolk skip 2");
            game.waitTicks(40);
            run("execute at @p run clayfolk wall great");
            for (int i = 0; i < 15 && !cities(x -> site.edge() != site.ring() && site.edge().finished()); i++) {
                game.waitTicks(100);
                Clayfolk.LOG.info("Audit wall: {}", (Object) cities(x -> "districts " + site.quarters.stream().map(q -> (int) Math.sqrt(q.distSqr(site.center))).toList() + " out, inner " + site.ring().done + " of " + site.ring().columns.size() + ", outer " + (site.edge() == site.ring() ? "none"
                        : site.edge().done + " of " + site.edge().columns.size()) + ", " + x.seen().cities().get(site.city).wall()));
            }
            waitFor(200, () -> cities(x -> site.edge() != site.ring() && site.edge().finished()), "the second wall was built");
            game.waitTicks(400);
            Clayfolk.LOG.info("Audit ways: {}", (Object) cities(x -> {
                CoreView.City v = x.seen().cities().get(site.city);
                return x.scene(site, v).homes().size() + " places to live, fires at heights " + site.fires().stream().map(f -> f.getY()).toList() + ", wall " + site.edge().columns.size() + " long, " + v.shown() + " pieces wanted";
            }));
            Clayfolk.LOG.info("Audit districts: {} pieces in {} buildings, {} districts, {} s, {}", cities(x -> site.piecesUp()), site.buildings.size(), site.quarters.size(),
                    (System.nanoTime() - t) / 1_000_000_000, (Object) cities(x -> x.describe().substring(x.describe().lastIndexOf("Game time"))));
            shot(c, 0, 62, 78, 40, "great-1-all" + seed);
            BlockPos q = site.quarters.getFirst();
            shot(q, 0, 10, 15, 35, "great-2-district" + seed);
            shot(q, 0, 3, 6, 25, "great-3-people" + seed);
            // A quiet minute, to see what it costs to keep.
            run("clayfolk skip 1");
            game.waitTicks(600);
            Clayfolk.LOG.info("Audit whole server tick: {} ms", (Object) world.getServer().computeOnServer(x -> x.getAverageTickTimeNanos() / 1e6));
            String cost = cities(x -> x.describe().substring(x.describe().lastIndexOf("Game time")));
            Clayfolk.LOG.info("Audit districts later: {}", cost);
        }
    }

    private void shot(BlockPos c, int dx, int up, int south, int pitch, String name) {
        run("time set 3000");
        tp(c.getX() + 0.5 + dx, c.getY() + up, c.getZ() + south + 0.5, 180, pitch);
        game.waitTicks(30);
        world.getConnection().waitForChunksRender();
        game.waitTicks(20);
        picture(name);
    }

    private static boolean near(Site s, BlockPos at) {
        return !s.ruin && Math.hypot(s.center.getX() - at.getX(), s.center.getZ() - at.getZ()) < 45;
    }
}

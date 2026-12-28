package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.test.Play;
import dev.clayfolk.test.WallClientTest;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Pictures of walls with a shape of their own, on flat land, at a river, on a hill and at a cliff. */
public final class OutlineClientTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext game) {
        if (!Play.wanted(getClass())) return;
        try (TestSingleplayerContext world = game.worldBuilder().create()) {
            game.getInput().resizeWindow(1600, 900);
            var server = world.getServer();
            server.runCommand("time set 4000");
            server.runCommand("gamemode spectator @a");
            String[] kinds = {"flat", "river", "hill", "cliff"};
            for (int i = 0; i < kinds.length; i++) {
                String kind = kinds[i];
                int x = 3000 + i * 300;
                BlockPos at = server.computeOnServer(s -> {
                    ServerLevel level = s.overworld();
                    BlockPos p = OutlineTests.meadow(level, x, 3000);
                    if (kind.equals("river")) OutlineTests.river(level, p);
                    if (kind.equals("cliff")) OutlineTests.cliff(level, p);
                    if (kind.equals("hill")) OutlineTests.hills(level, p, 7);
                    Site site = WallTests.site(p);
                    Walls walls = new Walls(Clayfolk.cities());
                    for (int t = 0; site.ring() == null || !site.ring().finished(); t++) {
                        if (t > 3000) throw new AssertionError("no wall: " + kind);
                        walls.work(level, site, WallTests.city(Wall.GREAT, 100), t);
                    }
                    OutlineTests.last = site.ring();
                    Clayfolk.LOG.info("Photographing the wall on {}: {} columns, {} blocks of shore", kind, site.ring().columns.size(), site.ring().shore().size());
                    return p;
                });
                game.waitTicks(40);
                WallClientTest.shoot(game, world, at, 30, 38, 0.9, Vec3.ZERO, "outline-" + kind);
                if (kind.equals("hill")) {
                    // Where it goes up most.
                    for (int k = 0; k < 2; k++) {
                        int nth = k + 1;
                        BlockPos steep = server.computeOnServer(l -> StepTests.steepest(OutlineTests.last, nth));
                        Vec3 off = Vec3.atLowerCornerOf(steep.subtract(at)).multiply(1, 0, 1).normalize();
                        WallClientTest.shoot(game, world, steep, 9, 5, Math.atan2(off.z, off.x) + 0.6, Vec3.ZERO, "steps-" + k);
                    }
                }
                WallClientTest.shoot(game, world, at, 34, 6, kind.equals("river") ? 0.7 : 0.35, new Vec3(18, 1, kind.equals("river") ? 20 : 4), "outline-" + kind + "-near");
            }
        }
        try (TestSingleplayerContext world = game.worldBuilder().setUseConsistentSettings(false).adjustSettings(w -> {
            w.setSeed("clay walls");
            w.setGameMode(net.minecraft.client.gui.screens.worldselection.WorldCreationUiState.SelectedGameMode.CREATIVE);
        }).create()) {
            var server = world.getServer();
            server.runCommand("time set 4000");
            server.runCommand("gamemode spectator @a");
            // The same wherever cities could be in the country as it is.
            int[] sum = new int[6];
            BlockPos best = null;
            for (int i = 0; i < 24; i++) {
                int x = 400 + i % 6 * 170, z = -900 + i / 6 * 170;
                int[] got = new int[1];
                BlockPos at = server.computeOnServer(s -> {
                    ServerLevel level = s.overworld();
                    BlockPos p = WallTests.country(level, x, z, OutlineTests.REACH + 16);
                    for (int r = 0; r < 40 && p.getY() == Ground.NONE; r += 4) p = new BlockPos(x + r, Ground.top(level, x + r, z), z);
                    if (p.getY() == Ground.NONE) return null;
                    WallTests.country(level, p.getX(), z, OutlineTests.REACH + 16);
                    Site site = WallTests.site(p);
                    Walls walls = new Walls(Clayfolk.cities());
                    double slowest = 0;
                    int turns = 0;
                    for (; site.ring() == null || !site.ring().finished(); turns++) {
                        if (turns > 3000) throw new AssertionError("no wall at " + p);
                        long t = System.nanoTime();
                        walls.work(level, site, WallTests.city(Wall.GREAT, 100), turns);
                        slowest = Math.max(slowest, (System.nanoTime() - t) / 1e6);
                    }
                    Ring ring = site.ring();
                    BlockPos out = OutlineTests.escape(level, site);
                    long holes = OutlineTests.holes(ring), steps = ring.columns.stream().filter(c -> ring.columns.stream().anyMatch(o -> o.pos().atY(0).distManhattan(c.pos().atY(0)) == 1 && Math.abs(o.pos().getY() - c.pos().getY()) > 2)).count();
                    Clayfolk.LOG.info("Natural country at {}: {} columns, {} of shore, {} gates, {} holes, {} steep, way out {}, {} turns, slowest {} ms", p.toShortString(), ring.columns.size(), ring.shore().size(), ring.gates().size(), holes, steps, out == null ? "none" : out.subtract(p).toShortString(), turns, slowest);
                    sum[0]++;
                    if (holes > 0) sum[1]++;
                    if (out != null) sum[2]++;
                    if (!ring.shore().isEmpty()) sum[3]++;
                    got[0] = holes == 0 ? ring.shore().size() : 0;
                    return p;
                });
                if (at == null || got[0] < sum[4]) continue;
                sum[4] = got[0];
                best = at;
            }
            Clayfolk.LOG.info("Of {} walls in natural country {} have holes, {} a way out, and {} use a shore or cliff", sum[0], sum[1], sum[2], sum[3]);
            if (sum[0] < 10 || sum[1] + sum[2] > 0 || sum[3] < sum[0] / 3) throw new AssertionError("walls in natural country: " + java.util.Arrays.toString(sum));
            game.waitTicks(40);
            WallClientTest.shoot(game, world, best, 30, 38, 0.9, Vec3.ZERO, "outline-natural");
            WallClientTest.shoot(game, world, best, 34, 10, 3.6, Vec3.ZERO, "outline-natural-near");
        }
        Clayfolk.LOG.info("Outline client test passed");
    }
}

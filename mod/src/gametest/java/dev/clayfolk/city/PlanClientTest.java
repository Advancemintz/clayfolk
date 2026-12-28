package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.mini.MiniContent;
import dev.clayfolk.test.Play;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.renderer.v1.Renderer;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableMesh;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.Heightmap;

/** Pictures of old and new buildings side by side, and what each costs to draw. */
public final class PlanClientTest implements FabricClientGameTest {
    private static final String[] KINDS = {"hut", "workshop", "tower"};

    @Override
    public void runTest(ClientGameTestContext game) {
        if (!Play.wanted(getClass())) return;
        try (TestSingleplayerContext world = game.worldBuilder().create()) {
            game.getInput().resizeWindow(1600, 900);
            var server = world.getServer();
            server.runCommand("time set noon");
            server.runCommand("gamemode spectator @a");
            BlockPos at = server.computeOnServer(s -> s.overworld().getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, new BlockPos(8, 0, 8)));
            // One row for each faction: old and new of each kind.
            server.runOnServer(s -> {
                for (int f = 0; f < 4; f++) {
                    Site site = new Site(1, f, at, 0, 0, List.of(), 0, false, "", Map.of(), List.of(), List.of(), List.of());
                    for (int k = 0; k < 6; k++) {
                        String plan = k % 2 == 0 ? KINDS[k / 2] : Blueprint.newest(KINDS[k / 2]);
                        Builder.raise(s.overworld(), site, new Site.Building(plan, at.offset(k * 4, 0, -f * 8), 0, 0), 10000, false, Long.MAX_VALUE);
                    }
                }
            });
            for (int f = 0; f < 4; f++) {
                String name = Faction.of(f).style().name().toLowerCase(Locale.ROOT);
                view(game, world, at.getX() + 5, at.getY() + 2.5, at.getZ() - f * 8 + 6.3, 180, 18, "plans-" + name);
                view(game, world, at.getX() + 20.5, at.getY() + 4.5, at.getZ() - f * 8 + 5.5, 155, 16, "plans-tower-" + name);
            }
            // And a tent, a home and a workshop of each colour.
            server.runOnServer(s -> {
                for (int f = 0; f < 16; f++) {
                    Site site = new Site(1, f, at, 0, 0, List.of(), 0, false, "", Map.of(), List.of(), List.of(), List.of());
                    BlockPos to = at.offset(f % 8 * 7, 0, 60 - f / 8 * 9);
                    int side = 0;
                    for (String plan : List.of("tent", Blueprint.newest("hut"))) Builder.raise(s.overworld(), site, new Site.Building(plan, to.offset(side++ * 3, 0, 0), 0, 0), 10000, false, Long.MAX_VALUE);
                }
            });
            view(game, world, at.getX() + 13, at.getY() + 5.5, at.getZ() + 68, 180, 30, "plans-colours-1");
            view(game, world, at.getX() + 41, at.getY() + 5.5, at.getZ() + 68, 180, 30, "plans-colours-2");
            view(game, world, at.getX() + 5.3, at.getY() + 0.7, at.getZ() + 3.6, 165, 5, "plans-door");
            view(game, world, at.getX() + 7.8, at.getY() + 1.2, at.getZ() + 2.6, 115, 22, "plans-roof");
            for (int k = 0; k < 3; k++) {
                int was = faces(game, at.offset(k * 8, 0, 0), KINDS[k]), now = faces(game, at.offset(k * 8 + 4, 0, 0), Blueprint.newest(KINDS[k]));
                if (now > was * 3) throw new AssertionError("a new " + KINDS[k] + " draws " + now + " faces, and an old one " + was);
            }
        }
        Clayfolk.LOG.info("Plan client test passed");
    }

    private static int faces(ClientGameTestContext game, BlockPos corner, String plan) {
        return game.computeOnClient(mc -> {
            Blueprint b = Blueprint.get(plan);
            var state = MiniContent.MINI_BLOCK.defaultBlockState();
            var model = mc.getModelManager().getBlockStateModelSet().get(state);
            int[] faces = {0};
            long best = Long.MAX_VALUE;
            for (int round = 0; round < 60; round++) {
                MutableMesh mesh = Renderer.get().mutableMesh();
                long t = System.nanoTime();
                for (BlockPos p : BlockPos.betweenClosed(corner, corner.offset(b.blocksX(0) - 1, b.height() / 4, b.blocksZ(0) - 1))) {
                    if (mc.level.getBlockState(p).is(MiniContent.MINI_BLOCK)) model.emitQuads(mesh.emitter(), mc.level, p.immutable(), state, RandomSource.create(1), side -> false);
                }
                best = Math.min(best, System.nanoTime() - t);
                faces[0] = 0;
                mesh.forEach(q -> faces[0]++);
            }
            Clayfolk.LOG.info("Drawing a {}: {} pieces, {} faces, {} us to work out", plan, b.parts().size(), faces[0], best / 1000);
            return faces[0];
        });
    }

    private static void view(ClientGameTestContext game, TestSingleplayerContext world, double x, double y, double z, float yaw, float pitch, String name) {
        world.getServer().runCommand(String.format(Locale.ROOT, "tp @a %.2f %.2f %.2f %.1f %.1f", x, y - 1.62, z, yaw, pitch));
        game.waitTicks(25);
        world.getConnection().waitForChunksRender();
        game.getInput().pressKey(o -> o.keyToggleGui);
        game.waitTicks(2);
        game.takeScreenshot(name);
        game.getInput().pressKey(o -> o.keyToggleGui);
        game.waitTicks(1);
    }
}

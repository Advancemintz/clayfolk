package dev.clayfolk.test;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.mini.Cell;
import dev.clayfolk.mini.MiniBlockEntity;
import dev.clayfolk.mini.MiniContent;
import dev.clayfolk.mini.Piece;
import dev.clayfolk.mini.PieceGrid;
import dev.clayfolk.mini.PieceItem;
import dev.clayfolk.mini.SampleVillage;
import dev.clayfolk.mini.Shape;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.renderer.v1.Renderer;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableMesh;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

/** Plays the real game: builds, chisels, saves, reloads and takes pictures. */
public final class MiniClientTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext game) {
        if (!Play.wanted(getClass())) return;
        var save = game.worldBuilder().create();
        BlockPos corner;
        int built;
        try (TestSingleplayerContext world = save) {
            game.getInput().resizeWindow(1600, 900);
            world.getConnection().waitForChunksRender();
            corner = world.getServer().computeOnServer(s ->
                    s.overworld().getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, new BlockPos(8, 0, 8)));
            world.getServer().runCommand("time set noon");
            view(game, world, corner, -5, 7, -5, -45, 32, "empty-field");
            double empty = frameTime(game);
            built = world.getServer().computeOnServer(s -> SampleVillage.build(s.overworld(), corner));
            check(built > 3000, "the village has only " + built + " pieces");
            view(game, world, corner, -5, 7, -5, -45, 32, "village");
            Clayfolk.LOG.info("Frame time: {} ms empty field, {} ms with the village", empty, frameTime(game));
            view(game, world, corner, 3.4, 0, 0.2, 20, 8, "street");
            check(countOnClient(game, corner) == built, "the client sees " + countOnClient(game, corner) + " of " + built);
            measure(game, corner);
            useTools(game, world, corner);
            built = world.getServer().computeOnServer(s -> count(s.overworld(), corner));
        }
        // Open the same world again: everything must still be there.
        try (TestSingleplayerContext world = save.getWorldSave().open()) {
            world.getConnection().waitForChunksRender();
            int after = world.getServer().computeOnServer(s -> count(s.overworld(), corner));
            check(after == built, "saved " + built + " pieces, loaded " + after);
            view(game, world, corner, 17, 6, 17, 135, 28, "after-reload");
            check(countOnClient(game, corner) == built, "the client lost pieces after reloading");
        }
        Clayfolk.LOG.info("Mini block client test passed with {} pieces", built);
    }

    private static void view(ClientGameTestContext game, TestSingleplayerContext world, BlockPos c, double x, double y, double z, float yaw, float pitch, String name) {
        world.getServer().runCommand("gamemode spectator @a");
        world.getServer().runCommand("tp @a " + (c.getX() + x) + " " + (c.getY() + y) + " " + (c.getZ() + z) + " " + yaw + " " + pitch);
        game.waitTicks(20);
        world.getConnection().waitForChunksRender();
        game.getInput().pressKey(o -> o.keyToggleGui);
        game.waitTicks(2);
        game.takeScreenshot(name);
        game.getInput().pressKey(o -> o.keyToggleGui);
    }

    /** Takes a real swing with the chisel, then places a piece by hand. */
    private static void useTools(ClientGameTestContext game, TestSingleplayerContext world, BlockPos corner) {
        BlockPos stand = corner.offset(-4, 0, -4);
        BlockPos target = stand.offset(0, 1, 2);
        Piece clay = new Piece(Blocks.CLAY, Shape.CUBE);
        world.getServer().runOnServer(s -> {
            for (int i = 0; i < 48; i++) PieceItem.place(s.overworld(), new Cell(target, i % 4, i / 4 % 4, 1 + i / 16), clay);
            showMaterials(s.overworld(), stand);
            var player = s.getPlayerList().getPlayers().getFirst();
            player.getInventory().clearContent();
            player.getInventory().setItem(0, MiniContent.CHISEL.getDefaultInstance());
            player.getInventory().setItem(1, PieceItem.stack(clay, 10));
            player.getInventory().setItem(2, PieceItem.stack(new Piece(Blocks.OAK_PLANKS, Shape.SLAB), 20));
            player.getInventory().setItem(3, PieceItem.stack(new Piece(Blocks.OAK_LOG, Shape.POST), 30));
            player.getInventory().setItem(4, PieceItem.stack(new Piece(Blocks.GRASS_BLOCK, Shape.CUBE), 64));
            player.getInventory().setItem(5, Blocks.CLAY.asItem().getDefaultInstance());
            player.getInventory().setItem(6, PieceItem.stack(new Piece(Blocks.BRICKS, Shape.STAIR_NORTH), 12));
            player.getInventory().setItem(7, PieceItem.stack(new Piece(Blocks.GLASS, Shape.PANE_NORTH), 8));
            player.getInventory().setItem(8, PieceItem.stack(new Piece(Blocks.SPRUCE_PLANKS, Shape.DOOR_NORTH), 2));
        });
        world.getServer().runCommand("gamemode survival @a");
        world.getServer().runCommand("tp @a " + (stand.getX() + 0.5) + " " + stand.getY() + " " + (stand.getZ() + 0.5) + " 0 2");
        game.waitTicks(20);
        game.getInput().pressKey(o -> o.keyHotbarSlots[5]);
        game.waitTicks(3);
        check(outline(game).equals(grid(game, target).shape().bounds()), "with a block in hand the outline shows " + outline(game));
        game.takeScreenshot("outline-all");
        game.getInput().pressKey(o -> o.keyHotbarSlots[0]);
        game.waitTicks(3);
        AABB one = outline(game);
        check(Math.abs(one.getXsize() - 0.25) + Math.abs(one.getYsize() - 0.25) + Math.abs(one.getZsize() - 0.25) < 1e-6, "with the chisel the outline shows " + one);
        game.takeScreenshot("outline-one");
        game.getInput().pressKey(o -> o.keyAttack);
        game.waitTicks(10);
        int left = grid(world, target).count();
        check(left == 47, "one swing of the chisel should leave 47 pieces, not " + left);
        check(grid(world, target).get((int) (one.minX * 4), (int) (one.minY * 4), (int) (one.minZ * 4)) == null, "it took another piece than the outline showed");
        check(grid(game, target).count() == 47, "the client did not see the chisel");
        game.getInput().holdKeyFor(o -> o.keyAttack, 10);
        game.waitTicks(10);
        left = grid(world, target).count();
        check(left == 45 || left == 44, "holding the chisel for half a second left " + left + " of 47");
        game.getInput().pressKey(o -> o.keyHotbarSlots[1]);
        game.getInput().lookAt(6, 2);
        game.waitTicks(2);
        game.takeScreenshot("by-hand");
        game.getInput().pressKey(o -> o.keyUse);
        game.waitTicks(10);
        int placed = grid(world, target).count();
        check(placed == left + 1, "placing by hand made " + left + " pieces into " + placed);
        game.getInput().lookAt(70, 12);
        game.waitTicks(5);
        game.takeScreenshot("materials");
    }

    /** What is really about to be drawn around the block aimed at, inside that block. */
    private static AABB outline(ClientGameTestContext game) {
        return game.computeOnClient(mc -> {
            var state = mc.gameRenderer.gameRenderState().levelRenderState.blockOutlineRenderState;
            if (state == null) throw new AssertionError("no outline");
            return state.shape().bounds();
        });
    }

    /** A row of tinted, see-through and layered materials in every shape. */
    private static void showMaterials(net.minecraft.world.level.Level level, BlockPos stand) {
        Block[] kinds = {Blocks.GRASS_BLOCK, Blocks.OAK_LEAVES, Blocks.GLASS, Blocks.TINTED_GLASS, Blocks.ICE, Blocks.SLIME_BLOCK};
        for (int k = 0; k < kinds.length; k++) {
            for (Shape.Kind kind : Shape.Kind.values()) {
                Shape shape = java.util.Arrays.stream(Shape.values()).filter(s -> s.kind == kind).findFirst().orElseThrow();
                int n = kind.ordinal();
                for (int i = 0; i < 4; i++) {
                    PieceItem.place(level, new Cell(stand.offset(-2, n / 4, k / 2), n % 4, i / 2, k % 2 * 2 + i % 2), new Piece(kinds[k], shape));
                }
            }
        }
    }

    private static PieceGrid grid(TestSingleplayerContext world, BlockPos pos) {
        return world.getServer().computeOnServer(s -> ((MiniBlockEntity) s.overworld().getBlockEntity(pos)).grid());
    }

    private static PieceGrid grid(ClientGameTestContext game, BlockPos pos) {
        return game.computeOnClient(mc -> ((MiniBlockEntity) mc.level.getBlockEntity(pos)).grid());
    }

    private static int count(net.minecraft.world.level.Level level, BlockPos corner) {
        int n = 0;
        for (BlockPos p : BlockPos.betweenClosed(corner.offset(-1, 0, -1), corner.offset(13, 6, 13))) {
            if (level.getBlockEntity(p) instanceof MiniBlockEntity m) n += m.grid().count();
        }
        return n;
    }

    private static int countOnClient(ClientGameTestContext game, BlockPos corner) {
        return game.computeOnClient(mc -> count(mc.level, corner));
    }

    /** Faces drawn, and time to work them out, which do not depend on the graphics card. */
    private static void measure(ClientGameTestContext game, BlockPos corner) {
        game.runOnClient(mc -> {
            var state = MiniContent.MINI_BLOCK.defaultBlockState();
            var model = mc.getModelManager().getBlockStateModelSet().get(state);
            int blocks = 0;
            int[] faces = {0};
            long best = Long.MAX_VALUE;
            for (int round = 0; round < 40; round++) {
                blocks = 0;
                MutableMesh mesh = Renderer.get().mutableMesh();
                long t = System.nanoTime();
                for (BlockPos p : BlockPos.betweenClosed(corner.offset(-1, 0, -1), corner.offset(13, 6, 13))) {
                    if (!mc.level.getBlockState(p).is(MiniContent.MINI_BLOCK)) continue;
                    model.emitQuads(mesh.emitter(), mc.level, p.immutable(), state, RandomSource.create(1), side -> false);
                    blocks++;
                }
                best = Math.min(best, System.nanoTime() - t);
                faces[0] = 0;
                mesh.forEach(q -> faces[0]++);
            }
            Clayfolk.LOG.info("Village drawing: {} blocks, {} pieces, {} faces instead of {}, {} us to work out",
                    blocks, count(mc.level, corner), faces[0], count(mc.level, corner) * 6, best / 1000);
        });
    }

    /** Middle of 200 frame times for the current view, in milliseconds. */
    private static double frameTime(ClientGameTestContext game) {
        long[] times = new long[200];
        for (int i = 0; i < times.length; i++) {
            times[i] = game.computeOnClient(mc -> mc.getFrameTimeNs());
            game.waitTick();
        }
        java.util.Arrays.sort(times);
        return Math.round(times[times.length / 2] / 1e4) / 100.0;
    }

    private static void check(boolean ok, String problem) {
        if (!ok) throw new AssertionError(problem);
    }
}

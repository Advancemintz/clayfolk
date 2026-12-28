package dev.clayfolk.test;

import dev.clayfolk.mini.Cell;
import dev.clayfolk.mini.MiniBlockEntity;
import dev.clayfolk.mini.MiniContent;
import dev.clayfolk.mini.Piece;
import dev.clayfolk.mini.PieceGrid;
import dev.clayfolk.mini.PieceItem;
import dev.clayfolk.mini.Shape;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Rules for mini blocks, checked on a real server. */
public final class MiniTests {
    private static final Piece STONE = new Piece(Blocks.COBBLESTONE, Shape.CUBE);
    private static final BlockPos AT = new BlockPos(2, 2, 2);

    private static PieceGrid everyCellDifferent() {
        PieceGrid g = PieceGrid.EMPTY;
        Block[] blocks = net.minecraft.core.registries.BuiltInRegistries.BLOCK.stream().filter(Piece::canBeMadeFrom).limit(64).toArray(Block[]::new);
        for (int i = 0; i < 64; i++) g = g.with(i % 4, i / 16, i / 4 % 4, new Piece(blocks[i], Shape.values()[i % 3]));
        return g;
    }

    @GameTest
    public void savesAndLoadsSixtyFourDifferentPieces(GameTestHelper test) {
        PieceGrid grid = everyCellDifferent();
        MiniBlockEntity mini = put(test, grid);
        var registries = test.getLevel().registryAccess();
        CompoundTag tag = mini.saveWithFullMetadata(registries);
        BlockEntity loaded = BlockEntity.loadStatic(mini.getBlockPos(), mini.getBlockState(), tag, registries);
        test.assertTrue(loaded instanceof MiniBlockEntity m && m.grid().equals(grid), "pieces changed when saved: " + tag);
        test.assertTrue(grid.count() == 64, "expected 64 pieces");
        test.succeed();
    }

    @GameTest
    public void aMissingMaterialBecomesClay(GameTestHelper test) {
        MiniBlockEntity mini = put(test, PieceGrid.EMPTY.with(1, 2, 3, STONE));
        var registries = test.getLevel().registryAccess();
        CompoundTag tag = mini.saveWithFullMetadata(registries);
        tag.getCompoundOrEmpty("pieces").getListOrEmpty("palette").getCompoundOrEmpty(0).putString("material", "goneaway:marble");
        BlockEntity loaded = BlockEntity.loadStatic(mini.getBlockPos(), mini.getBlockState(), tag, registries);
        Piece p = ((MiniBlockEntity) loaded).grid().get(1, 2, 3);
        test.assertTrue(p != null && p.material() == Blocks.CLAY, "got " + p);
        test.succeed();
    }

    @GameTest
    public void placingUsesUpPiecesAndBreakingReturnsThem(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        Player player = test.makeMockPlayer(GameType.SURVIVAL);
        ItemStack stack = PieceItem.stack(STONE, 64);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        test.setBlock(AT, Blocks.STONE);
        BlockPos floor = test.absolutePos(AT);
        // Two on the floor, then one on top of the first.
        use(player, floor, new Vec3(0.1, 1, 0.1), Direction.UP);
        use(player, floor, new Vec3(0.9, 1, 0.9), Direction.UP);
        use(player, floor.above(), new Vec3(0.1, 0.25, 0.1), Direction.UP);
        test.assertTrue(stack.getCount() == 61, "stack has " + stack.getCount());
        MiniBlockEntity mini = (MiniBlockEntity) level.getBlockEntity(floor.above());
        PieceGrid g = mini.grid();
        test.assertTrue(g.count() == 3 && g.get(0, 0, 0) != null && g.get(3, 0, 3) != null && g.get(0, 1, 0) != null, "wrong cells");
        // The side of an edge piece leads into the next block over.
        use(player, floor.above(), new Vec3(1, 0.1, 0.9), Direction.EAST);
        test.assertTrue(level.getBlockEntity(floor.above().east()) instanceof MiniBlockEntity e && e.grid().get(0, 0, 3) != null, "did not reach next block");
        int back = Block.getDrops(mini.getBlockState(), level, mini.getBlockPos(), mini, player, ItemStack.EMPTY).stream().mapToInt(ItemStack::getCount).sum();
        test.assertTrue(back == 3, "breaking returned " + back);
        test.succeed();
    }

    private static void use(Player player, BlockPos pos, Vec3 inside, Direction face) {
        BlockHitResult hit = new BlockHitResult(Vec3.atLowerCornerOf(pos).add(inside), face, pos, false);
        player.getMainHandItem().useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
    }

    @GameTest
    public void chiselSplitsAndRejoinsBlocksExactly(GameTestHelper test) {
        Player player = test.makeMockPlayer(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(MiniContent.CHISEL));
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.COBBLESTONE));
        ItemStack chisel = player.getMainHandItem();
        chisel.use(test.getLevel(), player, InteractionHand.MAIN_HAND);
        ItemStack off = player.getOffhandItem();
        test.assertTrue(off.getCount() == 64 && PieceItem.piece(off).equals(STONE), "split gave " + off);
        chisel.use(test.getLevel(), player, InteractionHand.MAIN_HAND);
        off = player.getOffhandItem();
        test.assertTrue(off.getCount() == 64 && PieceItem.piece(off).shape() == Shape.SLAB, "reshape gave " + off);
        player.setShiftKeyDown(true);
        chisel.use(test.getLevel(), player, InteractionHand.MAIN_HAND);
        off = player.getOffhandItem();
        test.assertTrue(off.is(Items.COBBLESTONE) && off.getCount() == 1, "rejoin gave " + off);
        player.setItemInHand(InteractionHand.OFF_HAND, PieceItem.stack(STONE, 63));
        chisel.use(test.getLevel(), player, InteractionHand.MAIN_HAND);
        test.assertTrue(player.getOffhandItem().getCount() == 63, "63 pieces must not make a block");
        test.succeed();
    }

    @GameTest
    public void takingTheLastPieceRemovesTheBlock(GameTestHelper test) {
        MiniBlockEntity mini = put(test, PieceGrid.EMPTY.with(0, 0, 0, STONE));
        mini.setGrid(mini.grid().with(0, 0, 0, null));
        test.assertTrue(test.getLevel().getBlockState(test.absolutePos(AT)).isAir(), "block should be gone");
        test.succeed();
    }

    @GameTest
    public void collisionMatchesThePieces(GameTestHelper test) {
        PieceGrid full = PieceGrid.EMPTY;
        for (int i = 0; i < 64; i++) full = full.with(i % 4, i / 16, i / 4 % 4, STONE);
        test.assertTrue(full.shape().toAabbs().size() == 1, "a full grid should be one box");
        PieceGrid random = everyCellDifferent();
        double volume = random.shape().toAabbs().stream().mapToDouble(b -> b.getXsize() * b.getYsize() * b.getZsize()).sum();
        double expected = random.pieces().stream().mapToDouble(p -> {
            return p.shape().boxes.stream().mapToDouble(s -> (s.x1() - s.x0()) * (s.y1() - s.y0()) * (s.z1() - s.z0()) / 64.0).sum();
        }).sum();
        test.assertTrue(Math.abs(volume - expected) < 1e-6, "shape volume " + volume + ", pieces " + expected);
        test.succeed();
    }

    /** Shapes are saved by name and sent by place in the list. */
    @GameTest
    public void shapesKeepTheirPlaces(GameTestHelper test) {
        String all = java.util.Arrays.stream(Shape.values()).map(Shape::getSerializedName).collect(java.util.stream.Collectors.joining(" "));
        test.assertTrue(all.equals("cube slab post stair_north stair_east stair_south stair_west eave_north eave_east eave_south eave_west"
                + " pane_north pane_east door_north door_east door_south door_west"), all);
        test.succeed();
    }

    @GameTest
    public void shapesTurn(GameTestHelper test) {
        for (Shape s : Shape.values()) {
            test.assertTrue(s.turned(4) == s && s.turned(1).turned(3) == s, s + " does not come round");
            for (Shape.Box b : s.boxes) {
                // North is -z and east is +x, so (x, z) goes to (1 - z, x).
                Shape.Box want = new Shape.Box(1 - b.z1(), b.y0(), b.x0(), 1 - b.z0(), b.y1(), b.x1());
                test.assertTrue(s.turned(1).boxes.stream().anyMatch(o -> near(o, want)), s + " turned is " + s.turned(1).boxes);
            }
        }
        test.assertTrue(Shape.STAIR_NORTH.boxes.contains(new Shape.Box(0, 0, 0, 1, 1, 0.5f)), "stairs north are not high in the north");
        test.succeed();
    }

    private static boolean near(Shape.Box a, Shape.Box b) {
        return Math.abs(a.x0() - b.x0()) + Math.abs(a.y0() - b.y0()) + Math.abs(a.z0() - b.z0())
                + Math.abs(a.x1() - b.x1()) + Math.abs(a.y1() - b.y1()) + Math.abs(a.z1() - b.z1()) < 1e-5;
    }

    /** Stairs rise away from whoever puts them down, and hang if put under something. */
    @GameTest
    public void piecesFaceWhoeverPlacesThem(GameTestHelper test) {
        Player player = test.makeMockPlayer(GameType.SURVIVAL);
        BlockPos at = test.absolutePos(AT);
        test.setBlock(AT, Blocks.STONE);
        float[] yaws = {180, 270, 0, 90};
        Shape[] up = {Shape.STAIR_NORTH, Shape.STAIR_EAST, Shape.STAIR_SOUTH, Shape.STAIR_WEST};
        Shape[] under = {Shape.EAVE_NORTH, Shape.EAVE_EAST, Shape.EAVE_SOUTH, Shape.EAVE_WEST};
        for (int i = 0; i < 4; i++) {
            player.setYRot(yaws[i]);
            for (Direction side : new Direction[] {Direction.UP, Direction.DOWN}) {
                Vec3 spot = Vec3.atCenterOf(at).add(i * 0.25 - 0.375, side.getStepY() * 0.5, 0.1);
                player.setItemInHand(InteractionHand.MAIN_HAND, PieceItem.stack(STONE.withShape(Shape.EAVE_SOUTH), 1));
                test.assertTrue(PieceItem.piece(player.getMainHandItem()).shape() == Shape.STAIR_NORTH, "carried stairs should all be alike");
                player.getMainHandItem().useOn(new net.minecraft.world.item.context.UseOnContext(player, InteractionHand.MAIN_HAND, new BlockHitResult(spot, side, at, false)));
                Cell cell = Cell.beside(test.getLevel(), new BlockHitResult(spot, side, at, false));
                Piece got = test.getLevel().getBlockEntity(cell.block()) instanceof MiniBlockEntity m ? m.grid().get(cell.x(), cell.y(), cell.z()) : null;
                Shape want = side == Direction.UP ? up[i] : under[i];
                test.assertTrue(got != null && got.shape() == want, "looking " + player.getDirection() + " on " + side + " gave " + got + ", not " + want);
            }
        }
        test.succeed();
    }

    /** A block of stairs should not cost much more to bump into than a block of cubes. */
    @GameTest
    public void rowsOfStairsAreJoined(GameTestHelper test) {
        PieceGrid roof = PieceGrid.EMPTY;
        for (int i = 0; i < 16; i++) roof = roof.with(i % 4, i / 4, i / 4, STONE.withShape(Shape.STAIR_SOUTH));
        int boxes = roof.shape().toAabbs().size();
        test.assertTrue(boxes <= 8, "four rows of stairs make " + boxes + " boxes");
        test.succeed();
    }

    @GameTest(maxTicks = 100)
    public void waterDoesNotWashPiecesAway(GameTestHelper test) {
        MiniBlockEntity mini = put(test, PieceGrid.EMPTY.with(0, 0, 0, STONE));
        test.setBlock(AT.below(), Blocks.STONE);
        test.setBlock(AT.east(), Blocks.WATER);
        test.runAfterDelay(40, () -> {
            test.assertTrue(!mini.isRemoved() && mini.grid().count() == 1, "water removed the pieces");
            test.setBlock(AT.east(), Blocks.AIR);
            test.succeed();
        });
    }

    @GameTest
    public void chiselCanBeCrafted(GameTestHelper test) {
        var key = net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.RECIPE, MiniContent.id("chisel"));
        test.assertTrue(test.getLevel().getServer().getRecipeManager().byKey(key).isPresent(), "no chisel recipe");
        test.succeed();
    }

    @GameTest
    public void onlySensibleBlocksMakePieces(GameTestHelper test) {
        for (Block b : new Block[] {Blocks.CHEST, Blocks.TORCH, Blocks.BEDROCK, Blocks.AIR, Blocks.WATER, MiniContent.MINI_BLOCK}) {
            test.assertTrue(!Piece.canBeMadeFrom(b), "should refuse " + b);
        }
        for (Block b : new Block[] {Blocks.CLAY, Blocks.OAK_LOG, Blocks.GLASS, Blocks.OBSIDIAN}) {
            test.assertTrue(Piece.canBeMadeFrom(b), "should allow " + b);
        }
        test.succeed();
    }

    private static MiniBlockEntity put(GameTestHelper test, PieceGrid grid) {
        test.setBlock(AT, MiniContent.MINI_BLOCK);
        MiniBlockEntity mini = test.getBlockEntity(AT, MiniBlockEntity.class);
        mini.setGrid(grid);
        return mini;
    }
}

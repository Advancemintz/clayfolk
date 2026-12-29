package dev.clayfolk.under;

import dev.clayfolk.under.Clays.Clay;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;

/** The four clays as things to build with, and soft clay that bakes where it stands. */
public final class ClayTests {
    private static final net.minecraft.tags.TagKey<Item> STAIRS = net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM, net.minecraft.resources.Identifier.withDefaultNamespace("stairs")),
            SLABS = net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM, net.minecraft.resources.Identifier.withDefaultNamespace("slabs"));

    /** What a crafting table makes of these, row by row, with null for an empty place. */
    static ItemStack crafted(ServerLevel level, int wide, ItemLike... grid) {
        List<ItemStack> in = new ArrayList<>();
        for (ItemLike i : grid) in.add(i == null ? ItemStack.EMPTY : new ItemStack(i));
        CraftingInput input = CraftingInput.of(wide, grid.length / wide, in);
        return level.recipeAccess().getRecipeFor(RecipeType.CRAFTING, input, level).map(r -> r.value().assemble(input)).orElse(ItemStack.EMPTY);
    }

    private static ItemLike[] of(ItemLike what, int many) {
        ItemLike[] out = new ItemLike[many];
        java.util.Arrays.fill(out, what);
        return out;
    }

    private static boolean gives(ItemStack got, ItemLike what, int count) {
        return got.is(what.asItem()) && got.getCount() == count;
    }

    private static List<ItemStack> dug(ServerLevel level, BlockState state, ItemStack tool) {
        return Block.getDrops(state, level, BlockPos.ZERO, null, null, tool);
    }

    @GameTest
    public void everyClayGivesBlocksBricksTilesAndTheirShapes(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        test.assertTrue(Clays.ALL.size() == 4, "not four clays");
        ItemStack pick = new ItemStack(Items.DIAMOND_PICKAXE);
        for (Clay c : Clays.ALL) {
            String n = c.name;
            test.assertTrue(gives(crafted(level, 2, of(c.ball, 4)), c.raw, 1), "four balls of " + n + " make no block");
            test.assertTrue(gives(crafted(level, 2, of(c.brick, 4)), c.bricks, 1), "four bricks of " + n + " make no bricks");
            test.assertTrue(gives(crafted(level, 2, of(c.tile, 4)), c.tiles, 1), "four tiles of " + n + " make no tiles");
            test.assertTrue(gives(crafted(level, 2, c.ball, c.ball), c.rawTile, 2), "two balls of " + n + " side by side make no raw tiles");
            test.assertTrue(crafted(level, 2, of(c.rawTile, 4)).isEmpty(), "raw tiles of " + n + " build something before they are baked");
            for (Block[] set : new Block[][] {{c.bricks, c.brickStairs, c.brickSlab, c.brickWall}, {c.tiles, c.tileStairs, c.tileSlab, c.tileWall}}) {
                Block full = set[0], stairs = set[1], slab = set[2], wall = set[3];
                test.assertTrue(gives(crafted(level, 3, full, null, null, full, full, null, full, full, full), stairs, 4), "no stairs of " + full);
                test.assertTrue(gives(crafted(level, 3, of(full, 3)), slab, 6), "no slabs of " + full);
                test.assertTrue(gives(crafted(level, 3, of(full, 6)), wall, 6), "no wall of " + full);
                List<Item> cut = level.recipeAccess().getRecipes().stream().filter(r -> r.value().getType() == RecipeType.STONECUTTING)
                        .map(r -> (net.minecraft.world.item.crafting.StonecutterRecipe) r.value()).filter(r -> r.matches(new SingleRecipeInput(new ItemStack(full)), level))
                        .map(r -> r.assemble(new SingleRecipeInput(new ItemStack(full))).getItem()).toList();
                test.assertTrue(cut.size() == 3 && cut.contains(stairs.asItem()) && cut.contains(slab.asItem()) && cut.contains(wall.asItem()), "a stonecutter makes " + cut + " of " + full);
                test.assertTrue(stairs.defaultBlockState().is(BlockTags.STAIRS) && slab.defaultBlockState().is(BlockTags.SLABS) && wall.defaultBlockState().is(BlockTags.WALLS), "the game does not know the shapes of " + full);
                test.assertTrue(new ItemStack(stairs).is(STAIRS) && new ItemStack(slab).is(SLABS) && new ItemStack(wall).is(ItemTags.WALLS), "the game does not know the shapes of " + full + " in the hand");
                List<ItemStack> two = dug(level, slab.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.DOUBLE), pick);
                test.assertTrue(two.size() == 1 && gives(two.getFirst(), slab, 2), "two slabs on each other drop " + two);
            }
            // Whatever is baked needs a pick, and comes off whole.
            for (Block b : c.hard()) {
                BlockState s = b.defaultBlockState();
                test.assertTrue(s.is(BlockTags.MINEABLE_WITH_PICKAXE) && s.requiresCorrectToolForDrops(), b + " needs no pick");
                List<ItemStack> got = dug(level, s, pick);
                test.assertTrue(got.size() == 1 && gives(got.getFirst(), b, 1), b + " drops " + got);
                test.assertTrue(dug(level, s, ItemStack.EMPTY).size() == 1 && !ItemStack.EMPTY.isCorrectToolForDrops(s), b + " comes off by hand");
            }
            test.assertTrue(c.baked.defaultDestroyTime() > c.raw.defaultDestroyTime() && c.bricks.getExplosionResistance() > c.raw.getExplosionResistance(), "baked " + n + " is no harder than soft");
        }
        // Soft umber comes apart into four balls under any shovel.
        List<ItemStack> balls = dug(level, UnderContent.UMBER.defaultBlockState(), new ItemStack(Items.WOODEN_SHOVEL));
        test.assertTrue(balls.size() == 1 && gives(balls.getFirst(), UnderContent.UMBER_BALL, 4), "umber drops " + balls);
        test.assertTrue(Clays.GROG.bricks.getExplosionResistance() > Clays.UMBER.bricks.getExplosionResistance() * 1.5f, "grog bricks stand a blast no better than umber");
        test.succeed();
    }

    @GameTest
    public void softClayBakesBesideHeatAndNowhereElse(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        for (int x = 0; x < 8; x++) for (int z = 0; z < 8; z++) test.setBlock(x, 1, z, Blocks.STONE);
        // One row for each clay: beside lava, fire, a lit campfire, magma, and then beside nothing, an unlit campfire and water.
        BlockState[] hot = {Blocks.LAVA.defaultBlockState(), Blocks.FIRE.defaultBlockState(), Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, true), Blocks.MAGMA_BLOCK.defaultBlockState()};
        BlockState[] cold = {Blocks.AIR.defaultBlockState(), Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, false), Blocks.GLASS.defaultBlockState()};
        List<BlockPos> bake = new ArrayList<>(), stay = new ArrayList<>();
        int z = 0;
        for (Clay c : Clays.ALL) {
            for (int i = 0; i < hot.length + cold.length; i++) {
                BlockState beside = i < hot.length ? hot[i] : cold[i - hot.length];
                BlockPos at = new BlockPos(i, 3 + (z % 2) * 2, z);
                // Fire needs something under it, and lava something round it.
                test.setBlock(at.below(), Blocks.NETHERRACK);
                test.setBlock(at.above(), c.raw);
                test.setBlock(at, beside);
                test.assertTrue(Heat.is(beside) == i < hot.length, beside + " is hot, or is not");
                (i < hot.length ? bake : stay).add(at.above());
            }
            z += 2;
        }
        // The game would come by every minute or so. Forty times is long enough for all of them.
        for (int turn = 0; turn < 40; turn++) {
            for (BlockPos at : bake) test.getBlockState(at).randomTick(level, test.absolutePos(at), level.getRandom());
            for (BlockPos at : stay) test.getBlockState(at).randomTick(level, test.absolutePos(at), level.getRandom());
        }
        int row = 0;
        for (Clay c : Clays.ALL) {
            for (BlockPos at : bake.subList(row * hot.length, (row + 1) * hot.length)) test.assertTrue(test.getBlockState(at).is(c.baked), c.name + " beside " + test.getBlockState(at.below()) + " is still " + test.getBlockState(at));
            for (BlockPos at : stay.subList(row * cold.length, (row + 1) * cold.length)) test.assertTrue(test.getBlockState(at).is(c.raw), c.name + " baked beside " + test.getBlockState(at.below()));
            test.assertTrue(c.raw.defaultBlockState().isRandomlyTicking() && !c.baked.defaultBlockState().isRandomlyTicking(), "the game does not come by " + c.name + ", or comes by it baked");
            row++;
        }
        test.succeed();
    }
}

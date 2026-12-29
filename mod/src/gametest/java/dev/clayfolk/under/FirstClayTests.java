package dev.clayfolk.under;

import dev.clayfolk.test.Steps;
import dev.clayfolk.under.Clays.Clay;
import dev.clayfolk.under.beast.Slipworm;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/** First clay: a ball and a soft block, which only a loop of kaolin gets out, and which nothing bakes. */
public final class FirstClayTests {
    /** Breaks a block of first clay as a player in survival does, with this in the hand, and says how many balls lie there afterwards. */
    private static int balls(GameTestHelper test, ServerPlayer p, BlockPos at, ItemStack tool) {
        test.setBlock(at, Clays.FIRST.raw);
        BlockPos real = test.absolutePos(at);
        p.setItemInHand(InteractionHand.MAIN_HAND, tool.copy());
        test.assertTrue(p.gameMode.destroyBlock(real), "could not break first clay");
        int count = 0;
        for (ItemEntity e : test.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(real).inflate(1.5))) {
            if (e.getItem().is(Clays.FIRST.ball)) count += e.getItem().getCount();
            e.discard();
        }
        return count;
    }

    @GameTest
    public void firstClayIsABallAndABlockAndNothingElse(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        Clay first = Clays.FIRST;
        test.assertTrue(first.tier == 5 && first.raw == UnderContent.FIRST_CLAY && first.ball == UnderContent.FIRST_CLAY_BALL, "first clay is not the fifth clay");
        test.assertTrue(!Clays.ALL.contains(first) && Clays.of("first_clay") == first, "first clay is one of the clays that are built with, or has no name");
        test.assertTrue(first.baked == null && first.bricks == null && first.tiles == null && first.brick == null && first.tile == null && first.rawTile == null && first.loop == null && first.hard().isEmpty(),
                "something is baked or built of first clay");
        ItemStack block = ClayTests.crafted(level, 2, first.ball, first.ball, first.ball, first.ball);
        test.assertTrue(block.is(first.raw.asItem()) && block.getCount() == 1, "four balls of first clay make " + block);
        test.assertTrue(ClayTests.crafted(level, 2, first.ball, first.ball).isEmpty(), "two balls of first clay make a tile");
        test.assertTrue(new ItemStack(first.ball).getRarity() == Rarity.RARE && new ItemStack(first.raw).getRarity() == Rarity.RARE, "first clay does not show as rare");

        // Nothing bakes it: not fire beside it, not a kiln, not a furnace.
        BlockState soft = first.raw.defaultBlockState();
        test.assertTrue(Clays.baked(first.raw) == null && !soft.isRandomlyTicking(), "first clay bakes where it stands");
        for (ItemStack in : List.of(new ItemStack(first.raw), new ItemStack(first.ball))) {
            test.assertTrue(!Baking.takes(in), "a kiln takes " + in);
            test.assertTrue(level.recipeAccess().getRecipeFor(RecipeType.SMELTING, new SingleRecipeInput(in), level).isEmpty(), "a furnace takes " + in);
        }
        // A slipworm on it leaves plain clay, so that nobody farms it.
        test.assertTrue(Slipworm.leaves(soft) == Items.CLAY_BALL, "a slipworm on first clay leaves " + Slipworm.leaves(soft));
        test.assertTrue(soft.getLightEmission() > 0 && soft.isSolidRender(), "first clay gives no light, or is no whole block");
        test.succeed();
    }

    @GameTest
    public void onlyALoopOfKaolinGetsFirstClayOut(GameTestHelper test) {
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) test.setBlock(x, 1, z, Blocks.STONE);
        ServerPlayer p = Steps.survivor(test);
        BlockPos at = new BlockPos(2, 2, 2);
        p.teleportTo(test.absolutePos(at).getX() + 0.5, test.absolutePos(at).getY(), test.absolutePos(at).getZ() - 1.5);
        BlockState soft = Clays.FIRST.raw.defaultBlockState();
        for (Clay with : Clays.ALL) {
            ItemStack loop = new ItemStack(with.loop);
            boolean kaolin = with == Clays.KAOLIN;
            test.assertTrue(loop.isCorrectToolForDrops(soft) == kaolin, "a loop of " + with.name + " and a block of first clay");
            test.assertTrue(loop.getDestroySpeed(soft) >= 6, "a loop of " + with.name + " is slow in first clay");
            int got = balls(test, p, at, loop);
            test.assertTrue(got == (kaolin ? 4 : 0), "a loop of " + with.name + " got " + got + " balls out of a block of first clay");
        }
        for (ItemStack other : List.of(ItemStack.EMPTY, new ItemStack(Items.NETHERITE_SHOVEL), new ItemStack(Items.NETHERITE_PICKAXE))) {
            int got = balls(test, p, at, other);
            test.assertTrue(got == 0, other + " got " + got + " balls out of a block of first clay");
        }
        Steps.leave(p);
        test.succeed();
    }
}

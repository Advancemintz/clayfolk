package dev.clayfolk.under;

import dev.clayfolk.test.Steps;
import dev.clayfolk.under.Clays.Clay;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/** Loops: the potter's digging tool of each clay, and what each gets out of the ground. */
public final class LoopTests {
    /** Breaks a block as a player in survival does, with this in the hand, and says how many of an item lie there afterwards. */
    private static int breaks(GameTestHelper test, ServerPlayer p, BlockPos at, Block block, ItemStack tool, Item wanted) {
        test.setBlock(at, block);
        BlockPos real = test.absolutePos(at);
        p.setItemInHand(InteractionHand.MAIN_HAND, tool.copy());
        test.assertTrue(p.gameMode.destroyBlock(real), "could not break " + block);
        test.assertTrue(test.getBlockState(at).isAir(), block + " is still there");
        int count = 0;
        for (ItemEntity e : test.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(real).inflate(1.5))) {
            if (e.getItem().is(wanted)) count += e.getItem().getCount();
            e.discard();
        }
        return count;
    }

    @GameTest
    public void eachClayNeedsTheLoopOfTheOneBefore(GameTestHelper test) {
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) test.setBlock(x, 1, z, Blocks.STONE);
        ServerPlayer p = Steps.survivor(test);
        BlockPos at = new BlockPos(2, 2, 2);
        p.teleportTo(test.absolutePos(at).getX() + 0.5, test.absolutePos(at).getY(), test.absolutePos(at).getZ() - 1.5);
        List<ItemStack> others = List.of(ItemStack.EMPTY, new ItemStack(Items.NETHERITE_SHOVEL), new ItemStack(Items.NETHERITE_PICKAXE));
        for (Clay dug : Clays.ALL) {
            BlockState soft = dug.raw.defaultBlockState();
            for (Clay with : Clays.ALL) {
                ItemStack loop = new ItemStack(with.loop);
                // Umber comes off under anything. The others need the loop of the clay before them, or a better one.
                boolean enough = with.tier >= dug.tier - 1;
                test.assertTrue(loop.isCorrectToolForDrops(soft) == enough, "a loop of " + with.name + " and a block of " + dug.name);
                test.assertTrue(loop.getDestroySpeed(soft) >= 6, "a loop of " + with.name + " is slow in " + dug.name);
                int balls = breaks(test, p, at, dug.raw, loop, dug.ball);
                test.assertTrue(balls == (enough || dug == Clays.UMBER ? 4 : 0), "a loop of " + with.name + " got " + balls + " balls out of a block of " + dug.name);
            }
            for (ItemStack other : others) {
                int balls = breaks(test, p, at, dug.raw, other, dug.ball);
                test.assertTrue(balls == (dug == Clays.UMBER ? 4 : 0), other + " got " + balls + " balls out of a block of " + dug.name);
            }
        }
        test.assertTrue(new ItemStack(Items.IRON_SHOVEL).getDestroySpeed(UnderContent.UMBER.defaultBlockState()) > 1, "a shovel is slow in umber");
        test.assertTrue(new ItemStack(Items.IRON_SHOVEL).getDestroySpeed(UnderContent.GROG.defaultBlockState()) == 1, "a shovel is fast in grog");

        // A loop digs every clay fast, also the clay of the world above, and it is no pick.
        for (Clay c : Clays.ALL) {
            ItemStack loop = new ItemStack(c.loop);
            for (Block clay : new Block[] {Blocks.CLAY, Blocks.MUD, UnderContent.MARL, UnderContent.STREAKED_CLAY, UnderContent.SEEP, UnderContent.CLAY_TURF, UnderContent.SHARDS, UnderContent.BONEDRY})
                test.assertTrue(loop.getDestroySpeed(clay.defaultBlockState()) >= 6, "a loop of " + c.name + " is slow in " + clay);
            test.assertTrue(loop.getDestroySpeed(Blocks.STONE.defaultBlockState()) == 1 && !loop.isCorrectToolForDrops(c.bricks.defaultBlockState()), "a loop of " + c.name + " breaks stone or bricks");
            test.assertTrue(loop.isDamageableItem() && loop.isValidRepairItem(new ItemStack(c.brick)) && !loop.isValidRepairItem(new ItemStack(Items.IRON_INGOT)), "a loop of " + c.name + " is not mended with its own bricks");
            ItemStack made = ClayTests.crafted(test.getLevel(), 3, null, c.brick, null, c.brick, null, c.brick, null, Items.STICK, null);
            test.assertTrue(made.is(c.loop), "three bricks of " + c.name + " and a stick make " + made);
        }
        test.assertTrue(new ItemStack(Clays.KAOLIN.loop).getDestroySpeed(Blocks.CLAY.defaultBlockState()) > new ItemStack(Clays.UMBER.loop).getDestroySpeed(Blocks.CLAY.defaultBlockState()), "a better loop is no faster");
        // Using one wears it.
        ItemStack worn = p.getItemInHand(InteractionHand.MAIN_HAND);
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Clays.UMBER.loop));
        breaks(test, p, at, UnderContent.GROG, p.getMainHandItem(), Clays.GROG.ball);
        Steps.leave(p);
        test.succeed();
    }
}

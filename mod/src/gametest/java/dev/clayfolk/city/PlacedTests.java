package dev.clayfolk.city;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Blocks that players put down are remembered, and every dye has a faction. */
public final class PlacedTests {
    @GameTest
    public void playersBlocksAreRemembered(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        // High up, away from the other tests' floors.
        BlockPos at = test.absolutePos(new BlockPos(3, 60, 3));
        level.setBlockAndUpdate(at.below(), Blocks.STONE.defaultBlockState());
        test.assertTrue(!Placed.near(level, at, 5), "a stone nobody placed counts as built");
        var p = test.makeMockPlayer(GameType.SURVIVAL);
        ItemStack stack = new ItemStack(Items.COBBLESTONE, 2);
        p.setItemInHand(InteractionHand.MAIN_HAND, stack);
        var hit = new BlockHitResult(Vec3.atCenterOf(at.below()).add(0, 0.5, 0), Direction.UP, at.below(), false);
        ((BlockItem) Items.COBBLESTONE).place(new BlockPlaceContext(p, InteractionHand.MAIN_HAND, stack, hit));
        test.assertTrue(level.getBlockState(at).is(Blocks.COBBLESTONE) && Placed.is(level, at), "a placed block was forgotten");
        test.assertTrue(!Placed.is(level, at.below()), "the stone below counts too");
        test.assertTrue(Placed.near(level, at.offset(5, 0, 5), 5) && !Placed.near(level, at.offset(7, 0, 0), 5), "wrong distance");
        test.assertTrue(!Placed.near(level, at, 5, at::equals), "what is ours counts as somebody's");
        level.removeBlock(at, false);
        test.assertTrue(!Placed.near(level, at, 5), "it is still there after it was blown up");
        level.setBlockAndUpdate(at, Blocks.TORCH.defaultBlockState());
        test.assertTrue(Placed.near(level, at.offset(3, 0, 0), 5), "a torch does not look built");
        level.removeBlock(at, false);
        level.removeBlock(at.below(), false);
        test.succeed();
    }

    @GameTest
    public void everyDyeHasAFaction(GameTestHelper test) {
        for (DyeColor d : DyeColor.values()) {
            Faction f = Faction.of(d);
            test.assertTrue(Faction.of(f.ordinal()) == f, "lost " + f);
            for (char c : "wrlfcb".toCharArray()) test.assertTrue(f.material(c) != Blocks.AIR, f + " has no " + c);
        }
        test.assertTrue(Faction.values().length == 16 && Faction.of(DyeColor.BROWN).style() == Faction.Style.MUD, "in the wrong order");
        test.succeed();
    }
}

package dev.clayfolk.test;

import dev.clayfolk.city.Faction;
import dev.clayfolk.folk.CompanionItem;
import dev.clayfolk.folk.FolkContent;
import dev.clayfolk.folk.Rider;
import dev.clayfolk.folk.SoldierMob;
import dev.clayfolk.folk.TradeMatEntity;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Rules for the little people themselves. These hold with the core missing too. */
public final class FolkTests {
    private static final BlockPos AT = new BlockPos(2, 2, 2);

    private static Vec3 floor(GameTestHelper test) {
        test.setBlock(AT.below(), Blocks.STONE);
        return Vec3.atBottomCenterOf(test.absolutePos(AT));
    }

    @GameTest
    public void aFallenStrayLeavesClay(GameTestHelper test) {
        SoldierMob m = SoldierMob.send(test.getLevel(), floor(test), SoldierMob.Role.STRAY, -1, -1, false);
        test.assertTrue(m != null, "no stray appeared");
        m.hurtServer(test.getLevel(), test.getLevel().damageSources().generic(), 100);
        test.succeedWhen(() -> test.assertItemEntityPresent(Items.CLAY_BALL, AT, 2));
    }

    @GameTest
    public void aFallenCompanionIsNeverLost(GameTestHelper test) {
        Rider rider = new Rider("Dab", Faction.MUD.ordinal(), -1, 7);
        SoldierMob m = SoldierMob.companion(test.getLevel(), floor(test), rider, java.util.UUID.randomUUID());
        test.assertTrue(m.rider().equals(rider), "changed when put down: " + m.rider());
        m.hurtServer(test.getLevel(), test.getLevel().damageSources().generic(), 100);
        test.succeedWhen(() -> {
            test.assertItemEntityPresent(FolkContent.COMPANION, AT, 2);
            test.assertTrue(test.getEntities(net.minecraft.world.entity.EntityTypes.ITEM).stream()
                    .anyMatch(i -> CompanionItem.rider(i.getItem()).equals(rider.withHealth(0))), "the wrong companion was left behind");
        });
    }

    @GameTest
    public void aTradeMatSurvivesSaving(GameTestHelper test) {
        floor(test);
        test.setBlock(AT, FolkContent.TRADE_MAT);
        TradeMatEntity mat = (TradeMatEntity) test.getLevel().getBlockEntity(test.absolutePos(AT));
        mat.lay(3, new ItemStack(Items.BRICK, 6), new ItemStack(Items.COAL, 2));
        var registries = test.getLevel().registryAccess();
        CompoundTag tag = mat.saveWithFullMetadata(registries);
        TradeMatEntity again = (TradeMatEntity) BlockEntity.loadStatic(mat.getBlockPos(), mat.getBlockState(), tag, registries);
        test.assertTrue(again.city() == 3 && !again.done() && ItemStack.matches(again.offer(), mat.offer()) && ItemStack.matches(again.want(), mat.want()), "saved as " + tag);
        test.succeed();
    }
}

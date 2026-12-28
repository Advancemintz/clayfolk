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
import net.minecraft.server.level.ServerPlayer;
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

    /** One that is walled in does not leave its owner waiting for ever. */
    @GameTest(maxTicks = 400)
    public void aStuckCompanionComesBack(GameTestHelper test) {
        BlockPos in = AT.offset(3, 0, 3);
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) for (int y = -1; y < 3; y++) if (dx != 0 || dz != 0 || y != 0) test.setBlock(in.offset(dx, y, dz), Blocks.STONE);
        ServerPlayer p = test.makeMockServerPlayerInLevel();
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        Vec3 at = floor(test);
        p.teleportTo(at.x, at.y, at.z);
        SoldierMob.companion(test.getLevel(), Vec3.atBottomCenterOf(test.absolutePos(in)), new Rider("Dab", 1, -1, 7), p.getUUID());
        // Nobody sends this player's movements, so it would never be standing on anything.
        test.onEachTick(() -> p.setOnGround(true));
        test.succeedWhen(() -> {
            test.assertTrue(p.getMainHandItem().is(FolkContent.COMPANION), "still in there");
            Steps.leave(p);
        });
    }

    /** Setting one down works even if another has walked into the way. */
    @GameTest
    public void strayInTheWay(GameTestHelper test) {
        ServerPlayer p = test.makeMockServerPlayerInLevel();
        Vec3 at = floor(test);
        p.teleportTo(at.x, at.y, at.z);
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        SoldierMob one = SoldierMob.send(test.getLevel(), at, SoldierMob.Role.STRAY, -1, -1, false);
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, CompanionItem.stack(new Rider("Dab", -1, -1, Rider.MAX_HEALTH)));
        p.setShiftKeyDown(true);
        p.interactOn(one, net.minecraft.world.InteractionHand.MAIN_HAND, Vec3.ZERO);
        test.assertTrue(p.getMainHandItem().isEmpty(), "it is still in the hand");
        test.assertTrue(test.getLevel().getEntitiesOfClass(SoldierMob.class, one.getBoundingBox().inflate(1), m -> m != one).size() == 1, "nobody was set down");
        Steps.leave(p);
        test.succeed();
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

    /** Up a slab, through a doorway, round lava and past water, to the other end. */
    @GameTest(maxTicks = 900, padding = 12)
    public void aSoldierFindsItsWay(GameTestHelper test) {
        for (int x = 0; x < 8; x++) for (int z = 0; z < 8; z++) test.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
        for (int z = 0; z < 8; z++) if (z != 6) for (int y = 2; y < 5; y++) test.setBlock(new BlockPos(2, y, z), Blocks.STONE); // a wall with one gap
        test.setBlock(new BlockPos(2, 4, 6), Blocks.STONE);
        var door = Blocks.OAK_DOOR.defaultBlockState().setValue(net.minecraft.world.level.block.DoorBlock.FACING, net.minecraft.core.Direction.EAST)
                .setValue(net.minecraft.world.level.block.DoorBlock.OPEN, true); // they cannot open one themselves
        test.setBlock(new BlockPos(2, 2, 6), door);
        test.setBlock(new BlockPos(2, 3, 6), door.setValue(net.minecraft.world.level.block.DoorBlock.HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
        test.setBlock(new BlockPos(3, 2, 6), Blocks.STONE_SLAB);
        for (int z = 0; z < 7; z++) test.setBlock(new BlockPos(4, 1, z), Blocks.LAVA); // one block of floor left
        test.setBlock(new BlockPos(6, 1, 7), Blocks.WATER);
        BlockPos goal = test.absolutePos(new BlockPos(7, 2, 1));
        SoldierMob m = SoldierMob.send(test.getLevel(), Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(0, 2, 1))), SoldierMob.Role.STRAY, -1, -1, false);
        m.setPersistenceRequired(); // or it despawns, being far from the player another test brings in
        StringBuilder trail = new StringBuilder();
        test.onEachTick(() -> {
            if (m.tickCount % 40 == 0 && trail.length() < 400) trail.append(test.relativePos(m.blockPosition()).toShortString()).append(m.getNavigation().getPath() == null ? " lost; " : m.getNavigation().getPath().canReach() ? " ok; " : " partial; ");
            if (m.isAlive() && m.tickCount % 10 == 0) m.getNavigation().moveTo(goal.getX() + 0.5, goal.getY(), goal.getZ() + 0.5, 1.2);
        });
        test.succeedWhen(() -> {
            test.assertTrue(m.isAlive(), "it died on the way at " + test.relativePos(m.blockPosition()));
            test.assertTrue(m.position().distanceTo(Vec3.atBottomCenterOf(goal)) < 1.7, "it is stuck at " + test.relativePos(m.blockPosition()) + " with " + m.getNavigation().getPath() + ", start " + trail);
        });
    }

    @GameTest
    public void aFallenRiderTakesItsMount(GameTestHelper test) {
        SoldierMob m = SoldierMob.send(test.getLevel(), floor(test), SoldierMob.Role.GUARD, 0, -1, false);
        var c = test.spawn(net.minecraft.world.entity.EntityTypes.CHICKEN, AT);
        m.startRiding(c);
        m.hurtServer(test.getLevel(), test.getLevel().damageSources().generic(), 100);
        test.succeedWhen(() -> test.assertTrue(c.isRemoved() && !m.isAlive(), "the chicken stayed"));
    }

    /** Old worlds keep their four factions, and every dye has one. */
    @GameTest
    public void everyFactionHasItsDye(GameTestHelper test) {
        var dyes = dev.clayfolk.city.Stain.DYES;
        test.assertTrue(java.util.Set.copyOf(dyes).size() == net.minecraft.world.item.DyeColor.VALUES.size(), "not every dye once: " + dyes);
        test.assertTrue(dyes.subList(0, 4).equals(java.util.List.of(net.minecraft.world.item.DyeColor.RED, net.minecraft.world.item.DyeColor.ORANGE,
                net.minecraft.world.item.DyeColor.BROWN, net.minecraft.world.item.DyeColor.WHITE)), "the first four changed: " + dyes);
        for (int a = -1; a < dyes.size(); a++) for (int b = a + 1; b < dyes.size(); b++) {
            int x = dev.clayfolk.city.Stain.color(a), y = dev.clayfolk.city.Stain.color(b), far = 0;
            for (int shift = 0; shift < 24; shift += 8) far += Math.abs((x >> shift & 255) - (y >> shift & 255));
            test.assertTrue(far > 40, a + " and " + b + " look alike");
        }
        test.assertTrue(dev.clayfolk.city.Stain.dye(-1) == null && dev.clayfolk.city.Stain.pale(3) && !dev.clayfolk.city.Stain.pale(0), "strays or white are wrong");
        test.succeed();
    }
}

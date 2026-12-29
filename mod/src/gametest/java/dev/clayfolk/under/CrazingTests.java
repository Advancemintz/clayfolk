package dev.clayfolk.under;

import dev.clayfolk.folk.FolkContent;
import dev.clayfolk.folk.SoldierMob;
import dev.clayfolk.under.beast.Beasts;
import dev.clayfolk.under.beast.Slipworm;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownLingeringPotion;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownSplashPotion;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.phys.Vec3;

/** The rule for fighting the baked: hot, then wet, then cracked. Tried on a golem of iron, which stands for anything baked. */
public final class CrazingTests {
    private static void floor(GameTestHelper test) {
        for (int x = 0; x < 7; x++) for (int z = 0; z < 7; z++) test.setBlock(x, 1, z, Blocks.STONE);
    }

    /** Something that keeps the rule and does nothing else. */
    private static IronGolem baked(GameTestHelper test, int x, int z) {
        IronGolem mob = test.spawnWithNoFreeWill(EntityTypes.IRON_GOLEM, new BlockPos(x, 2, z));
        test.onEachTick(() -> Crazing.tick(mob));
        return mob;
    }

    private static String state(LivingEntity mob) {
        return Crazing.crazed(mob) ? "crazed" : Crazing.hot(mob) ? "hot" : "cold";
    }

    @GameTest(maxTicks = 400)
    public void fireMakesItHotAndItCoolsByItself(GameTestHelper test) {
        floor(test);
        ServerLevel level = test.getLevel();
        IronGolem mob = baked(test, 3, 3);
        DamageSource blow = level.damageSources().generic(), fire = level.damageSources().onFire();
        test.assertTrue(!Crazing.hot(mob) && !Crazing.crazed(mob), "a new one is " + state(mob));
        test.assertTrue(Crazing.harm(mob, blow, 4) == 4, "a blow to a cold one does " + Crazing.harm(mob, blow, 4));
        // Water on a cold one does nothing.
        test.assertTrue(!Crazing.douse(mob) && !Crazing.crazed(mob), "water crazed a cold one");
        mob.igniteForTicks(30);
        test.runAfterDelay(5, () -> {
            test.assertTrue(Crazing.hot(mob), "one that burns is " + state(mob));
            test.assertTrue(Crazing.harm(mob, fire, 4) == 0, "fire harms the baked");
            test.assertTrue(Crazing.harm(mob, blow, 4) == 4, "a blow to a hot one does " + Crazing.harm(mob, blow, 4));
        });
        // The fire is out after 30 ticks. It is hot for fifteen seconds more, and then no longer.
        test.runAfterDelay(30 + Crazing.HOT - 20, () -> test.assertTrue(Crazing.hot(mob) && !mob.isOnFire(), "it cooled too soon: " + state(mob)));
        test.runAfterDelay(30 + Crazing.HOT + 20, () -> {
            test.assertTrue(!Crazing.hot(mob) && !Crazing.crazed(mob), "it never cooled: " + state(mob));
            test.assertTrue(!Crazing.douse(mob), "water crazed one that had cooled");
            test.succeed();
        });
    }

    @GameTest(maxTicks = 400)
    public void waterOnAHotOneCrazesItForAWhile(GameTestHelper test) {
        floor(test);
        ServerLevel level = test.getLevel();
        IronGolem mob = baked(test, 3, 3);
        DamageSource blow = level.damageSources().generic();
        Crazing.heat(mob);
        test.assertTrue(Crazing.hot(mob), "heated, it is " + state(mob));
        // A bucket poured where it stands.
        test.runAfterDelay(5, () -> test.setBlock(3, 2, 3, Blocks.WATER));
        test.runAfterDelay(25, () -> {
            test.assertTrue(Crazing.crazed(mob) && !Crazing.hot(mob), "a hot one in water is " + state(mob));
            test.assertTrue(Crazing.harm(mob, blow, 4) == 4 * Crazing.HARM, "a blow to a crazed one does " + Crazing.harm(mob, blow, 4));
            // Fire does not get to it while the cracks are open.
            Crazing.heat(mob);
            test.assertTrue(Crazing.crazed(mob), "heat closed the cracks");
            float before = mob.getHealth();
            mob.hurtServer(level, blow, Crazing.harm(mob, blow, 5));
            test.assertTrue(before - mob.getHealth() >= 5 * Crazing.HARM - 0.01f, "the blow took only " + (before - mob.getHealth()));
        });
        test.runAfterDelay(5 + Crazing.CRAZED - 10, () -> test.assertTrue(Crazing.crazed(mob), "the cracks closed too soon"));
        test.runAfterDelay(25 + Crazing.CRAZED + 10, () -> {
            // It still stands in the water, and is whole and cold.
            test.assertTrue(!Crazing.crazed(mob) && !Crazing.hot(mob), "after the time it is " + state(mob));
            test.assertTrue(Crazing.harm(mob, blow, 4) == 4, "a blow to a mended one does " + Crazing.harm(mob, blow, 4));
            test.succeed();
        });
    }

    @GameTest(maxTicks = 200)
    public void aBottleOfWaterCrazesTheHotOnesNearIt(GameTestHelper test) {
        floor(test);
        ServerLevel level = test.getLevel();
        IronGolem hot = baked(test, 1, 1), cold = baked(test, 5, 1), lingered = baked(test, 3, 5);
        Crazing.heat(hot);
        Vec3 over = test.absoluteVec(new Vec3(3.5, 4, 1.0));
        level.addFreshEntity(new ThrownSplashPotion(level, over.x, over.y, over.z, PotionContents.createItemStack(Items.SPLASH_POTION, Potions.WATER)));
        test.runAfterDelay(30, () -> {
            test.assertTrue(Crazing.crazed(hot), "a hot one under a bottle of water is " + state(hot));
            test.assertTrue(!Crazing.crazed(cold) && !Crazing.hot(cold), "a cold one under a bottle of water is " + state(cold));
            test.assertTrue(!Crazing.crazed(lingered), "the bottle reached too far");
            // A lingering bottle of water does the same, and one of anything else does not.
            Crazing.heat(lingered);
            Crazing.heat(cold);
            Vec3 there = test.absoluteVec(new Vec3(3.5, 4, 6.2));
            level.addFreshEntity(new ThrownLingeringPotion(level, there.x, there.y, there.z, PotionContents.createItemStack(Items.LINGERING_POTION, Potions.WATER)));
            Vec3 here = test.absoluteVec(new Vec3(5.2, 4, 1.5));
            level.addFreshEntity(new ThrownSplashPotion(level, here.x, here.y, here.z, PotionContents.createItemStack(Items.SPLASH_POTION, Potions.SWIFTNESS)));
        });
        test.runAfterDelay(60, () -> {
            test.assertTrue(Crazing.crazed(lingered), "a hot one under a lingering bottle of water is " + state(lingered));
            test.assertTrue(Crazing.hot(cold), "a bottle of something else left it " + state(cold));
            test.succeed();
        });
    }

    @GameTest(maxTicks = 200)
    public void aHotBlockBesideItMakesItHot(GameTestHelper test) {
        floor(test);
        IronGolem byFire = baked(test, 2, 2), byCold = baked(test, 2, 5), far = baked(test, 5, 5);
        test.setBlock(3, 2, 1, Blocks.CAMPFIRE);
        test.setBlock(3, 2, 6, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, false));
        test.runAfterDelay(25, () -> {
            test.assertTrue(Crazing.hot(byFire), "one that stands by a fire is " + state(byFire));
            test.assertTrue(!Crazing.hot(byCold), "one that stands by a fire that is out is " + state(byCold));
            test.assertTrue(!Crazing.hot(far), "one that stands by nothing is " + state(far));
            // Magma underfoot is as good.
            test.setBlock(5, 1, 5, Blocks.MAGMA_BLOCK);
        });
        test.runAfterDelay(50, () -> {
            test.assertTrue(Crazing.hot(far), "one that stands on magma is " + state(far));
            test.succeed();
        });
    }

    @GameTest(maxTicks = 100)
    public void theSoftAreNeverCrazed(GameTestHelper test) {
        floor(test);
        ServerLevel level = test.getLevel();
        Slipworm worm = test.spawnWithNoFreeWill(Beasts.SLIPWORM, new BlockPos(2, 2, 2));
        SoldierMob soft = test.spawnWithNoFreeWill(FolkContent.SOLDIER, new BlockPos(4, 2, 4));
        DamageSource blow = level.damageSources().generic(), fire = level.damageSources().onFire();
        test.assertTrue(Crazing.soft(worm) && Crazing.soft(soft), "a worm or an unbaked clay person is not soft");
        for (LivingEntity mob : new LivingEntity[] {worm, soft}) {
            Crazing.heat(mob);
            mob.igniteForTicks(40);
            test.onEachTick(() -> Crazing.tick(mob));
        }
        test.runAfterDelay(10, () -> {
            for (LivingEntity mob : new LivingEntity[] {worm, soft}) {
                test.assertTrue(!Crazing.hot(mob) && !Crazing.crazed(mob), mob.getType() + " in fire is " + state(mob));
                test.assertTrue(!Crazing.douse(mob) && !Crazing.crazed(mob), "water crazed " + mob.getType());
                test.assertTrue(Crazing.harm(mob, blow, 4) == 4 && Crazing.harm(mob, fire, 4) == 4, "the rule changes what harms " + mob.getType());
            }
            test.succeed();
        });
    }
}

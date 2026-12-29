package dev.clayfolk.under;

import dev.clayfolk.test.Steps;
import dev.clayfolk.under.beast.Beasts;
import dev.clayfolk.under.boss.Bosses;
import dev.clayfolk.under.boss.BottleKiln;
import java.util.List;
import java.util.function.Function;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownSplashPotion;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The Bottle Kiln: nothing harms it while its fire burns, water puts the fire out for a while, and it spits what it is told to. */
public final class BottleKilnTests {
    /** A floor with walls of glass round it, high enough for a kiln. */
    private static void pen(GameTestHelper test) {
        for (int x = 0; x < 8; x++) {
            for (int z = 0; z < 8; z++) {
                test.setBlock(x, 1, z, Blocks.STONE);
                if (x == 0 || x == 7 || z == 0 || z == 7) for (int y = 2; y < 7; y++) test.setBlock(x, y, z, Blocks.GLASS);
            }
        }
    }

    private static AABB box(GameTestHelper test) {
        return AABB.encapsulatingFullBlocks(test.absolutePos(new BlockPos(-2, 0, -2)), test.absolutePos(new BlockPos(10, 9, 10)));
    }

    // Every step waits for what it asks. The time is long because at the start of a whole run the bottles can hang in the air a while before the world lets them fall.
    @GameTest(maxTicks = 1200)
    public void waterPutsItsFireOutAndOnlyThenDoBlowsHarmIt(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        pen(test);
        BottleKiln kiln = test.spawn(Bosses.BOTTLE_KILN, new Vec3(4, 2, 4));
        ServerPlayer p = Steps.survivor(test);
        p.snapTo(test.absoluteVec(new Vec3(1.5, 2, 1.5)));
        p.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.RESISTANCE, 2000, 4));
        float whole = kiln.getHealth();
        test.assertTrue(kiln.lit() && whole == 200, "a new kiln does not burn, or has " + whole + " health");
        // While it burns, nothing harms it: not a blow, not fire, not an arrow.
        test.assertTrue(!kiln.hurtServer(level, level.damageSources().playerAttack(p), 50) && !kiln.hurtServer(level, level.damageSources().inFire(), 50) && !kiln.hurtServer(level, level.damageSources().lava(), 50)
                && kiln.getHealth() == whole, "it was harmed while its fire burned");
        test.assertTrue(kiln.getTarget() == p, "it does not know who struck it");
        // From here it stands still, so that it is where the bottles fall and where the water is put.
        kiln.setNoAi(true);
        // A bottle of something else does nothing.
        ThrownSplashPotion other = new ThrownSplashPotion(level, kiln.getX(), kiln.getY() + 5, kiln.getZ(), PotionContents.createItemStack(Items.SPLASH_POTION, Potions.SWIFTNESS));
        level.addFreshEntity(other);
        int[] step = {0}, wait = {0};
        test.onEachTick(() -> {
            switch (step[0]) {
                case 0 -> {
                    if (other.isAlive()) return;
                    test.assertTrue(kiln.lit(), "a bottle of something else put its fire out");
                    level.addFreshEntity(new ThrownSplashPotion(level, kiln.getX() + 1.5, kiln.getY() + 5, kiln.getZ(), PotionContents.createItemStack(Items.SPLASH_POTION, Potions.WATER)));
                    step[0] = 1;
                }
                case 1 -> {
                    // A bottle of water that breaks beside it puts its fire out.
                    if (kiln.lit()) return;
                    test.assertTrue(kiln.outFor > BottleKiln.OUT - 5 && kiln.outFor <= BottleKiln.OUT, "its fire is out for " + kiln.outFor);
                    // Now blows harm it, as they harm anything. Fire still does not.
                    test.assertTrue(!kiln.hurtServer(level, level.damageSources().inFire(), 50) && kiln.getHealth() == whole, "fire harmed a kiln");
                    test.assertTrue(kiln.hurtServer(level, level.damageSources().playerAttack(p), 20) && kiln.getHealth() < whole && kiln.getHealth() > whole - 20.01f, "a blow did not harm it with its fire out: " + kiln.getHealth());
                    // What is saved of it is that its fire is out, and for how long.
                    TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
                    kiln.saveWithoutId(out);
                    CompoundTag saved = out.buildResult();
                    BottleKiln again = Bosses.BOTTLE_KILN.create(level, EntitySpawnReason.LOAD);
                    again.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), saved));
                    test.assertTrue(!again.lit() && again.outFor == kiln.outFor && again.getHealth() == kiln.getHealth(), "it forgot that its fire was out");
                    kiln.outFor = 5;
                    step[0] = 2;
                }
                case 2 -> {
                    // It lights itself again.
                    if (!kiln.lit()) return;
                    float now = kiln.getHealth();
                    test.assertTrue(!kiln.hurtServer(level, level.damageSources().playerAttack(p), 50) && kiln.getHealth() == now, "it was harmed when it burned again");
                    // Standing in water puts it out as well, and it does not light while it stands there.
                    level.setBlockAndUpdate(kiln.blockPosition(), Blocks.WATER.defaultBlockState());
                    step[0] = 3;
                }
                case 3 -> {
                    if (kiln.lit()) return;
                    kiln.outFor = 1;
                    step[0] = 4;
                }
                default -> {
                    if (++wait[0] < 26) return;
                    test.assertTrue(!kiln.lit() || !kiln.isInWater(), "it burns though it stands in water");
                    // Struck down with its fire out, it leaves the ember cone.
                    if (kiln.lit()) kiln.doused(level);
                    kiln.hurtServer(level, level.damageSources().playerAttack(p), 1000);
                    test.assertTrue(!kiln.isAlive(), "it did not fall");
                    int cones = level.getEntitiesOfClass(ItemEntity.class, box(test), e -> e.getItem().is(Cones.EMBER)).stream().mapToInt(e -> e.getItem().getCount()).sum();
                    test.assertTrue(cones == 1, "it left " + cones + " ember cones");
                    level.getEntitiesOfClass(ItemEntity.class, box(test)).forEach(ItemEntity::discard);
                    Steps.leave(p);
                    test.succeed();
                }
            }
        });
    }

    /** It spits nothing until somebody has said what. Then one at a time, no more than four about, and none with its fire out. */
    @GameTest(maxTicks = 400)
    public void itSpitsWhatItIsToldToAndNothingUntilThen(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        pen(test);
        Function<ServerLevel, Mob> before = BottleKiln.spits();
        BottleKiln.spits(null);
        BottleKiln kiln = test.spawn(Bosses.BOTTLE_KILN, new Vec3(4, 2, 4));
        kiln.setNoAi(true);
        int[] step = {0}, made = {0}, wait = {0};
        kiln.spitsIn = 3;
        test.onEachTick(() -> {
            List<Mob> spat = level.getEntitiesOfClass(Mob.class, box(test), m -> m.isAlive() && m.entityTags().contains(BottleKiln.SPAT));
            switch (step[0]) {
                case 0 -> {
                    if (kiln.spitsIn < BottleKiln.SPITS - 10 || kiln.spitsIn > BottleKiln.SPITS - 5) return;
                    test.assertTrue(spat.isEmpty() && kiln.spat(level) == 0, "it spat something though nobody said what");
                    // A sherdling stands in for the Legion here.
                    BottleKiln.spits(l -> {
                        made[0]++;
                        Mob one = Beasts.SHERDLING.create(l, EntitySpawnReason.EVENT);
                        // Or it would be gone at once, as a wild one is with no player near.
                        one.setPersistenceRequired();
                        return one;
                    });
                    kiln.spitsIn = 2;
                    step[0] = 1;
                }
                case 1 -> {
                    if (spat.isEmpty()) return;
                    test.assertTrue(spat.size() == 1 && made[0] == 1 && spat.get(0).distanceTo(kiln) < 4 && kiln.spitsIn > BottleKiln.SPITS - 5, "it spat " + spat.size() + " at once");
                    // With its fire out it spits nothing.
                    kiln.doused(level);
                    kiln.spitsIn = 2;
                    step[0] = 2;
                }
                case 2 -> {
                    if (++wait[0] >= 20) step[0] = 22;
                }
                case 22 -> {
                    test.assertTrue(spat.size() == 1 && made[0] == 1 && !kiln.lit(), "it spat with its fire out");
                    kiln.outFor = 1;
                    step[0] = 23;
                }
                default -> {
                    // Alight again, it goes on, up to four that are about. Then no more until one is gone.
                    if (!kiln.lit()) return;
                    if (spat.size() < BottleKiln.MOST) {
                        if (kiln.spitsIn > 2) kiln.spitsIn = 2;
                        return;
                    }
                    if (step[0] == 23) {
                        kiln.spitsIn = 2;
                        step[0] = 24;
                        wait[0] = 0;
                        return;
                    }
                    if (++wait[0] < 16) return;
                    test.assertTrue(spat.size() == BottleKiln.MOST && made[0] == BottleKiln.MOST && kiln.spat(level) == BottleKiln.MOST, "there are " + spat.size() + " that it spat, and " + made[0] + " were made");
                    spat.forEach(Mob::discard);
                    BottleKiln.spits(before);
                    test.succeed();
                }
            }
        });
    }

    @GameTest(maxTicks = 400)
    public void itTramplesAPlayerAndSetsThemAlight(GameTestHelper test) {
        pen(test);
        BottleKiln kiln = test.spawn(Bosses.BOTTLE_KILN, new Vec3(5, 2, 5));
        ServerPlayer p = Steps.survivor(test);
        p.snapTo(test.absoluteVec(new Vec3(1.5, 2, 1.5)));
        float whole = p.getHealth();
        boolean[] hit = {false};
        test.onEachTick(() -> {
            p.doTick();
            if (p.getLastDamageSource() != null && p.getLastDamageSource().getEntity() == kiln) hit[0] = true;
            if (p.getHealth() < whole) p.setHealth(whole);
            if (hit[0] && kiln.getTarget() == p && p.getRemainingFireTicks() > 0) {
                Steps.leave(p);
                test.succeed();
            }
        });
    }
}

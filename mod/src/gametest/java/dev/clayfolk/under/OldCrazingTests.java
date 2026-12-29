package dev.clayfolk.under;

import dev.clayfolk.test.Steps;
import dev.clayfolk.under.boss.Bosses;
import dev.clayfolk.under.boss.OldCrazing;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Old Crazing: its body, the rule that only slip takes a length for good, how it ends, and where it lies. */
public final class OldCrazingTests {
    /** A floor with walls of glass round it. */
    private static void pen(GameTestHelper test) {
        for (int x = 0; x < 8; x++) {
            for (int z = 0; z < 8; z++) {
                test.setBlock(x, 1, z, Blocks.STONE);
                if (x == 0 || x == 7 || z == 0 || z == 7) for (int y = 2; y < 5; y++) test.setBlock(x, y, z, Blocks.GLASS);
            }
        }
    }

    private static OldCrazing boss(GameTestHelper test) {
        pen(test);
        OldCrazing boss = test.spawn(Bosses.OLD_CRAZING, new Vec3(4, 2, 4));
        return boss;
    }

    /** A blow as from a player who stands at this place of the test. */
    private static DamageSource blow(GameTestHelper test, ServerPlayer p) {
        return test.getLevel().damageSources().playerAttack(p);
    }

    @GameTest(maxTicks = 400)
    public void aLengthThatIsStruckDownGetsUpAndOnlySlipTakesIt(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        OldCrazing boss = boss(test);
        ServerPlayer p = Steps.survivor(test);
        p.snapTo(test.absoluteVec(new Vec3(1.5, 2, 1.5)));
        p.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.RESISTANCE, 2000, 4));
        int[] step = {0};
        OldCrazing.Part[] one = {null};
        test.onEachTick(() -> {
            List<OldCrazing.Part> body = boss.body();
            switch (step[0]) {
                case 0 -> {
                    // It grows its body by itself.
                    if (body.size() < OldCrazing.PARTS) return;
                    test.assertTrue(boss.left() == OldCrazing.PARTS && body.stream().allMatch(b -> b.head() == boss && b.isAlive() && !b.heap()), "the body is not whole");
                    test.assertTrue(boss.shown() > 0.99f, "the bar of a whole one shows " + boss.shown());
                    // Nothing harms the head while it has a body.
                    float whole = boss.getHealth();
                    test.assertTrue(!boss.hurtServer(level, blow(test, p), 30) && boss.getHealth() == whole, "the head was harmed while it had a body");
                    // A length is struck down. It lies there, alive.
                    one[0] = body.get(3);
                    one[0].hurtServer(level, blow(test, p), 1000);
                    test.assertTrue(one[0].isAlive() && one[0].heap() && one[0].risesIn == OldCrazing.DOWN && boss.left() == OldCrazing.PARTS, "a length that was struck down is not a heap that will get up");
                    step[0] = 1;
                }
                case 1 -> {
                    // The bar has gone down by one length of what all eight had.
                    if (boss.shown() > 0.99f) return;
                    float all = boss.getMaxHealth() + OldCrazing.PARTS * one[0].getMaxHealth();
                    test.assertTrue(Math.abs(boss.shown() - (all - one[0].getMaxHealth()) / all) < 0.01f, "with one length down the bar shows " + boss.shown());
                    // More blows do not harm a heap. They move it.
                    Vec3 was = one[0].position();
                    test.assertTrue(!one[0].hurtServer(level, blow(test, p), 1000) && one[0].isAlive() && one[0].getDeltaMovement().horizontalDistance() > 0.3, "a blow did not move the heap");
                    Vec3 away = was.subtract(p.position()).multiply(1, 0, 1).normalize();
                    test.assertTrue(one[0].getDeltaMovement().multiply(1, 0, 1).normalize().dot(away) > 0.9, "the heap did not go away from the blow");
                    one[0].setDeltaMovement(Vec3.ZERO);
                    // After its time it gets up.
                    one[0].risesIn = 3;
                    step[0] = 2;
                }
                case 2 -> {
                    if (one[0].heap()) return;
                    test.assertTrue(one[0].isAlive() && one[0].getHealth() == one[0].getMaxHealth() && boss.left() == OldCrazing.PARTS, "the length did not get up whole");
                    // Water does nothing to one that stands.
                    one[0].doused(level);
                    test.assertTrue(one[0].isAlive(), "water took a length that stood");
                    // And one that comes to rest in a pool does not drown there, to be taken in with nobody near.
                    test.assertTrue(one[0].canBreatheUnderwater() && boss.canBreatheUnderwater(), "it can drown");
                    // Down again, and into water.
                    one[0].hurtServer(level, blow(test, p), 1000);
                    test.assertTrue(one[0].heap(), "it did not go down a second time");
                    level.setBlockAndUpdate(one[0].blockPosition(), Blocks.WATER.defaultBlockState());
                    step[0] = 3;
                }
                case 3 -> {
                    if (one[0].isAlive()) return;
                    test.assertTrue(boss.left() == OldCrazing.PARTS - 1 && !boss.body().contains(one[0]), "water did not take the length for good");
                    step[0] = 4;
                }
                default -> {
                    // No new one grows in its place.
                    if (++step[0] < 40) return;
                    test.assertTrue(boss.body().size() == OldCrazing.PARTS - 1 && boss.isAlive(), "the body is " + boss.body().size() + " lengths long");
                    // Left alone it is whole again, but for what water took.
                    OldCrazing.Part other = boss.body().get(0), hurt = boss.body().get(1);
                    other.hurtServer(level, blow(test, p), 1000);
                    hurt.hurtServer(level, blow(test, p), 4);
                    test.assertTrue(other.heap() && hurt.getHealth() < hurt.getMaxHealth(), "the lengths were not struck");
                    boss.goHome(level);
                    test.assertTrue(!other.heap() && hurt.getHealth() == hurt.getMaxHealth() && boss.getTarget() == null && boss.left() == OldCrazing.PARTS - 1, "left alone, it is not whole again but for what water took");
                    Steps.leave(p);
                    test.succeed();
                }
            }
        });
    }

    @GameTest(maxTicks = 400)
    public void withNoBodyLeftTheHeadFallsAndSlipEndsItAndItLeavesTheShardCone(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        OldCrazing boss = boss(test);
        ServerPlayer p = Steps.survivor(test);
        p.snapTo(test.absoluteVec(new Vec3(1.5, 2, 1.5)));
        p.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.RESISTANCE, 2000, 4));
        AABB box = AABB.encapsulatingFullBlocks(test.absolutePos(new BlockPos(-2, 0, -2)), test.absolutePos(new BlockPos(10, 8, 10)));
        int[] step = {0};
        test.onEachTick(() -> {
            switch (step[0]) {
                case 0 -> {
                    if (boss.body().size() < OldCrazing.PARTS) return;
                    // A bottle of water on each heap does what a pool does.
                    for (OldCrazing.Part part : boss.body()) {
                        part.hurtServer(level, blow(test, p), 1000);
                        part.doused(level);
                        test.assertTrue(!part.isAlive(), "a bottle of water did not take a heap");
                    }
                    test.assertTrue(boss.left() == 0 && boss.body().isEmpty(), boss.left() + " lengths are left");
                    step[0] = 1;
                }
                case 1 -> {
                    // Now the head can be harmed.
                    float whole = boss.getHealth();
                    test.assertTrue(boss.hurtServer(level, blow(test, p), 10) && boss.getHealth() < whole, "the head cannot be harmed though it has no body");
                    step[0] = 2;
                }
                case 2 -> {
                    if (++step[0] < 30) return;
                    step[0] = 30;
                }
                case 30 -> {
                    // Struck down, it lies as its lengths did, and gets up.
                    boss.hurtServer(level, blow(test, p), 1000);
                    test.assertTrue(boss.isAlive() && boss.heap() && boss.risesIn == OldCrazing.DOWN, "the head that was struck down is not a heap");
                    test.assertTrue(level.getEntitiesOfClass(ItemEntity.class, box).isEmpty(), "a head that will get up left something");
                    boss.risesIn = 3;
                    step[0] = 31;
                }
                case 31 -> {
                    if (boss.heap()) return;
                    test.assertTrue(boss.isAlive() && boss.getHealth() == boss.getMaxHealth() && boss.left() == 0 && boss.body().isEmpty(), "the head did not get up whole, with no body");
                    step[0] = 32;
                }
                default -> {
                    if (++step[0] < 60) return;
                    boss.hurtServer(level, blow(test, p), 1000);
                    test.assertTrue(boss.heap() && boss.isAlive(), "the head did not go down a second time");
                    boss.doused(level);
                    test.assertTrue(!boss.isAlive(), "water did not end it");
                    int cones = level.getEntitiesOfClass(ItemEntity.class, box, e -> e.getItem().is(Cones.SHARD)).stream().mapToInt(e -> e.getItem().getCount()).sum();
                    test.assertTrue(cones == 1, "it left " + cones + " shard cones");
                    level.getEntitiesOfClass(ItemEntity.class, box).forEach(ItemEntity::discard);
                    Steps.leave(p);
                    test.succeed();
                }
            }
        });
    }

    @GameTest(maxTicks = 400)
    public void itComesForAPlayerAndItsBodyCuts(GameTestHelper test) {
        OldCrazing boss = boss(test);
        ServerPlayer p = Steps.survivor(test);
        p.snapTo(test.absoluteVec(new Vec3(1.5, 2, 1.5)));
        float whole = p.getHealth();
        boolean[] bitten = {false}, cut = {false};
        test.onEachTick(() -> {
            // A pretend player does not live through its ticks by itself, and would never be over a blow.
            p.doTick();
            if (p.getHealth() < whole && p.getLastDamageSource() != null && p.getLastDamageSource().getEntity() == boss) {
                // A bite is the head's, and is the harder. A cut comes from a length of body, and counts as the head's doing.
                if (whole - p.getHealth() > OldCrazing.Part.CUTS + 0.5f) bitten[0] = true;
                else cut[0] = true;
                p.setHealth(whole);
            }
            // Whoever stands against its body is cut.
            if (bitten[0] && !cut[0] && boss.body().size() == OldCrazing.PARTS && p.hurtTime == 0) {
                Vec3 by = boss.body().get(4).position();
                p.snapTo(by.x + 0.6, by.y, by.z);
            }
            if (boss.getTarget() == p && bitten[0] && cut[0] && boss.body().size() == OldCrazing.PARTS) {
                // The body keeps together behind the head.
                for (OldCrazing.Part part : boss.body()) test.assertTrue(part.distanceTo(boss) < 14, "a length is " + part.distanceTo(boss) + " from the head");
                Steps.leave(p);
                test.succeed();
            }
        });
    }

    @GameTest
    public void itKnowsHowLongItIsWhenTheWorldIsOpenedAgain(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        OldCrazing boss = Bosses.OLD_CRAZING.create(level, EntitySpawnReason.EVENT);
        TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
        boss.saveWithoutId(out);
        CompoundTag saved = out.buildResult();
        test.assertTrue(saved.getIntOr("lengths", -1) == OldCrazing.PARTS && saved.getIntOr("rises_in", -1) == 0, "a whole one is saved as " + saved);
        saved.putInt("lengths", 2);
        saved.putInt("rises_in", 120);
        OldCrazing again = Bosses.OLD_CRAZING.create(level, EntitySpawnReason.LOAD);
        again.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), saved));
        test.assertTrue(again.left() == 2 && again.heap() && again.risesIn == 120, "one with two lengths that lay in a heap came back with " + again.left() + ", heap " + again.heap());
        // The lengths themselves are never saved: the head makes them anew.
        test.assertTrue(!Bosses.PART.canSerialize() && Bosses.OLD_CRAZING.canSerialize(), "the wrong ones are saved");
        test.succeed();
    }

    /** The lair is one place, in the Shardwastes, with pools in its floor. Old Crazing wakes there once. */
    @GameTest(maxTicks = 1200)
    public void theLairIsOnePlaceWithPoolsAndItWakesThereOnce(GameTestHelper test) {
        ServerLevel below = Below.open(test.getLevel().getServer());
        Lands lands = ((UnderGenerator) below.getChunkSource().getGenerator()).lands();
        BlockPos lair = Bosses.lair(below);
        test.assertTrue(lair != null && lair.equals(Lair.at(lands)) && lair.equals(Lair.at(new Lands(below.getSeed()))), "the lair is not one place: " + lair);
        test.assertTrue(Bosses.lair(test.getLevel()) == null, "there is a lair in the world above");
        for (int dx = -Lair.RIM; dx <= Lair.RIM; dx += 6) {
            for (int dz = -Lair.RIM; dz <= Lair.RIM; dz += 6) test.assertTrue(lands.land(lair.getX() + dx, lair.getZ() + dz) == Lands.Land.SHARDWASTES, "the lair is not all in the Shardwastes");
        }
        double far = Math.hypot(lair.getX() - lands.kilnX, lair.getZ() - lands.kilnZ);
        test.assertTrue(far > 1400 && far < 2000, "the lair is " + far + " from the Great Kiln");
        int cx = lair.getX() >> 4, cz = lair.getZ() >> 4, wide = 3;
        for (int x = -wide; x <= wide; x++) for (int z = -wide; z <= wide; z++) below.setChunkForced(cx + x, cz + z, true);
        boolean[] done = {false};
        test.onEachTick(() -> {
            if (done[0]) return;
            for (int x = -wide; x <= wide; x++) for (int z = -wide; z <= wide; z++) if (!below.isPositionEntityTicking(new BlockPos((cx + x << 4) + 8, 0, (cz + z << 4) + 8))) return;
            done[0] = true;
            // A flat floor to stand on, open to the sky.
            int floor = 0, water = 0;
            BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
            for (int dx = -Lair.FLOOR; dx <= Lair.FLOOR; dx++) {
                for (int dz = -Lair.FLOOR; dz <= Lair.FLOOR; dz++) {
                    if (Math.hypot(dx, dz) > Lair.FLOOR) continue;
                    at.set(lair.getX() + dx, lair.getY(), lair.getZ() + dz);
                    var on = below.getBlockState(at);
                    boolean slip = on.is(Blocks.WATER);
                    test.assertTrue(slip || on.is(UnderContent.SHARDS) || on.is(UnderContent.GROG), "the floor of the lair is " + on + " at " + at);
                    test.assertTrue(!below.getBlockState(at.below()).isAir() && !below.getBlockState(at.below(2)).isAir(), "there is nothing under the floor at " + at);
                    if (slip) water++;
                    else floor++;
                    // Over a pool there is nothing. Over the floor there is nothing or a wall.
                    if (slip || Math.hypot(dx, dz) < Lair.FLOOR - 5) test.assertTrue(below.getBlockState(at.above()).isAir() && below.getBlockState(at.above(2)).isAir(), "something stands in the lair at " + at);
                }
            }
            for (int i = 0; i < Lair.POOLS; i++) {
                BlockPos pool = Lair.pool(lands, i);
                test.assertTrue(below.getBlockState(pool).is(Blocks.WATER) && below.getBlockState(pool.below()).is(Blocks.WATER) && !below.getBlockState(pool.below(2)).isAir(), "pool " + i + " is not a pool");
                test.assertTrue(below.getFluidState(pool).isSource(), "pool " + i + " is not still");
            }
            dev.clayfolk.Clayfolk.LOG.info("Old Crazing tests: the lair is at {}, {} from the Great Kiln, with {} blocks of floor and {} of slip", lair, (int) far, floor, water);
            test.assertTrue(water >= Lair.POOLS * 20 && water < floor / 4, water + " blocks of slip to " + floor + " of floor");
            // It wakes once.
            boolean woke = Bosses.crazingWoke(below);
            test.assertTrue(!woke && !Bosses.crazingSlain(below), "it woke before anybody came");
            test.assertTrue(Bosses.wake(below, lair), "it did not wake");
            List<OldCrazing> there = below.getEntitiesOfClass(OldCrazing.class, new AABB(lair).inflate(8));
            test.assertTrue(there.size() == 1 && there.get(0).blockPosition().equals(lair.above()) && Bosses.crazingWoke(below), "it is not in its lair");
            test.assertTrue(!Bosses.wake(below, lair) && below.getEntitiesOfClass(OldCrazing.class, new AABB(lair).inflate(8)).size() == 1, "it woke twice");
            there.get(0).discard();
            for (int x = -wide; x <= wide; x++) for (int z = -wide; z <= wide; z++) below.setChunkForced(cx + x, cz + z, false);
            test.succeed();
        });
    }
}

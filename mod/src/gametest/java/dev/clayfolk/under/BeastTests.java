package dev.clayfolk.under;

import dev.clayfolk.folk.FolkContent;
import dev.clayfolk.test.Steps;
import dev.clayfolk.under.beast.Beast;
import dev.clayfolk.under.beast.Beasts;
import dev.clayfolk.under.beast.ClayPigeon;
import dev.clayfolk.under.beast.MarshHound;
import dev.clayfolk.under.beast.Potbelly;
import dev.clayfolk.under.beast.Slipworm;
import dev.clayfolk.under.beast.Urnback;
import dev.clayfolk.under.beast.WildLump;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.navigation.FlyingPathNavigation;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;

/** The soft animals: what each does, and that the land does not fill with them. */
public final class BeastTests {
    /** A floor with walls of glass round it, so that nothing walks out of the test. */
    private static void pen(GameTestHelper test, BlockState floor) {
        for (int x = 0; x < 8; x++) {
            for (int z = 0; z < 8; z++) {
                test.setBlock(x, 1, z, floor);
                if (x == 0 || x == 7 || z == 0 || z == 7) for (int y = 2; y < 6; y++) test.setBlock(x, y, z, Blocks.GLASS);
            }
        }
    }

    private static List<ItemEntity> lying(GameTestHelper test, Item what) {
        return test.getLevel().getEntitiesOfClass(ItemEntity.class, AABB.encapsulatingFullBlocks(test.absolutePos(new BlockPos(0, 1, 0)), test.absolutePos(new BlockPos(8, 6, 8))), e -> e.isAlive() && e.getItem().is(what));
    }

    private static int count(List<ItemEntity> items) {
        return items.stream().mapToInt(e -> e.getItem().getCount()).sum();
    }

    /** What a mob is after the world has been saved and opened again. */
    @SuppressWarnings("unchecked")
    private static <T extends Mob> T again(ServerLevel level, T mob) {
        TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
        mob.saveWithoutId(out);
        CompoundTag saved = out.buildResult();
        T fresh = (T) mob.getType().create(level, EntitySpawnReason.LOAD);
        fresh.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), saved));
        return fresh;
    }

    @GameTest(maxTicks = 200)
    public void aSlipwormLeavesBallsWhereThereIsClayToEat(GameTestHelper test) {
        pen(test, Blocks.CLAY.defaultBlockState());
        test.assertTrue(Slipworm.leaves(Blocks.MUD.defaultBlockState()) == Items.CLAY_BALL && Slipworm.leaves(Clays.UMBER.raw.defaultBlockState()) == Clays.UMBER.ball
                && Slipworm.leaves(Clays.KAOLIN.raw.defaultBlockState()) == Clays.KAOLIN.ball && Slipworm.leaves(Blocks.STONE.defaultBlockState()) == null, "a worm leaves the wrong ball somewhere");
        Slipworm worm = test.spawnWithNoFreeWill(Beasts.SLIPWORM, new BlockPos(3, 2, 3)), young = test.spawnWithNoFreeWill(Beasts.SLIPWORM, new BlockPos(5, 2, 5));
        test.assertTrue(worm.ballIn >= Slipworm.LEAST && worm.ballIn < Slipworm.MOST, "a new worm leaves a ball in " + worm.ballIn + " ticks");
        young.setBaby(true);
        worm.ballIn = young.ballIn = 5;
        test.assertTrue(worm.isFood(new ItemStack(Items.MUD)) && !worm.isFood(new ItemStack(Items.WHEAT)), "a worm eats the wrong things");
        test.runAfterDelay(20, () -> {
            test.assertTrue(count(lying(test, Items.CLAY_BALL)) == 1, "a worm on clay left " + count(lying(test, Items.CLAY_BALL)) + " balls");
            test.assertTrue(worm.ballIn >= Slipworm.LEAST - 20, "the worm will leave the next one at once");
            // On stone it leaves nothing, and tries again when it may be on clay.
            lying(test, Items.CLAY_BALL).forEach(ItemEntity::discard);
            for (int x = 1; x < 7; x++) for (int z = 1; z < 7; z++) test.setBlock(x, 1, z, Blocks.STONE);
            worm.ballIn = 5;
            Slipworm kept = again(test.getLevel(), worm);
            test.assertTrue(kept.ballIn == 5, "a worm forgot when its next ball is due: " + kept.ballIn);
            test.runAfterDelay(20, () -> {
                test.assertTrue(lying(test, Items.CLAY_BALL).isEmpty() && worm.ballIn > 20, "a worm on stone left a ball");
                // Two that are fed have young, and all three are somebody's from then on.
                Slipworm wild = Beasts.SLIPWORM.create(test.getLevel(), EntitySpawnReason.NATURAL);
                test.assertTrue(!wild.kept(), "a wild worm is kept");
                wild.setInLove(null);
                Mob child = wild.getBreedOffspring(test.getLevel(), wild);
                test.assertTrue(wild.kept() && child instanceof Slipworm && ((Beast) child).kept(), "fed worms and their young are not kept");
                test.succeed();
            });
        });
    }

    @GameTest(maxTicks = 200)
    public void aPotbellyGivesItsWaterAndFillsAgain(GameTestHelper test) {
        pen(test, Blocks.STONE.defaultBlockState());
        Potbelly pot = test.spawnWithNoFreeWill(Beasts.POTBELLY, new BlockPos(3, 2, 3)), young = test.spawnWithNoFreeWill(Beasts.POTBELLY, new BlockPos(5, 2, 5));
        young.setBaby(true);
        ServerPlayer p = Steps.survivor(test);
        p.snapTo(test.absoluteVec(new net.minecraft.world.phys.Vec3(2.5, 2, 2.5)));
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BUCKET));
        test.assertTrue(pot.full(), "a new potbelly is empty");
        young.mobInteract(p, InteractionHand.MAIN_HAND);
        test.assertTrue(p.getMainHandItem().is(Items.BUCKET) && young.full(), "a young one gave water");
        pot.mobInteract(p, InteractionHand.MAIN_HAND);
        test.assertTrue(p.getMainHandItem().is(Items.WATER_BUCKET) && !pot.full() && pot.fullIn == Potbelly.REFILL, "a bucket held to a potbelly came back as " + p.getMainHandItem());
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BUCKET));
        pot.mobInteract(p, InteractionHand.MAIN_HAND);
        test.assertTrue(p.getMainHandItem().is(Items.BUCKET), "an empty potbelly gave water");
        Potbelly kept = again(test.getLevel(), pot);
        test.assertTrue(!kept.full() && kept.fullIn == Potbelly.REFILL, "a potbelly forgot that it is empty");
        test.assertTrue(again(test.getLevel(), young).full(), "a full one came back empty");
        // Reed is what it eats.
        Potbelly wild = Beasts.POTBELLY.create(test.getLevel(), EntitySpawnReason.NATURAL);
        wild.snapTo(pot.position());
        test.assertTrue(!wild.kept(), "a wild potbelly is kept");
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(UnderContent.REED_ITEM, 2));
        wild.mobInteract(p, InteractionHand.MAIN_HAND);
        test.assertTrue(wild.isInLove() && wild.kept() && p.getMainHandItem().getCount() == 1, "a potbelly did not take the reed");
        pot.fullIn = 10;
        test.runAfterDelay(15, () -> {
            test.assertTrue(pot.full(), "a potbelly did not fill again");
            Steps.leave(p);
            test.succeed();
        });
    }

    @GameTest(maxTicks = 100)
    public void anUrnbackIsTamedLoadedAndRidden(GameTestHelper test) {
        pen(test, Blocks.STONE.defaultBlockState());
        ServerLevel level = test.getLevel();
        Urnback urn = test.spawnWithNoFreeWill(Beasts.URNBACK, new BlockPos(3, 2, 3));
        ServerPlayer p = Steps.survivor(test);
        p.snapTo(test.absoluteVec(new net.minecraft.world.phys.Vec3(2.5, 2, 5.5)));
        test.assertTrue(urn.getAttributeValue(Attributes.MOVEMENT_SPEED) < 0.175 && urn.getMaxHealth() == 30 && urn.getAttributeValue(Attributes.ARMOR) > 0, "an urnback is not slow and strong");
        Urnback wild = Beasts.URNBACK.create(level, EntitySpawnReason.NATURAL);
        wild.snapTo(urn.position());
        test.assertTrue(!urn.isTamed() && !wild.kept(), "a wild urnback is somebody's");
        wild.fedFood(p, new ItemStack(UnderContent.REED_ITEM));
        test.assertTrue(wild.kept(), "an urnback that was fed is not kept");
        // Reed makes it trust the hand. A chest means nothing to a wild one.
        int temper = urn.getTemper();
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(UnderContent.REED_ITEM, 3));
        urn.mobInteract(p, InteractionHand.MAIN_HAND);
        test.assertTrue(urn.getTemper() > temper && p.getMainHandItem().getCount() == 2, "reed did nothing for a wild urnback");
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.CHEST));
        urn.mobInteract(p, InteractionHand.MAIN_HAND);
        test.assertTrue(!urn.hasChest(), "a wild urnback took a chest");
        urn.tameWithName(p);
        test.assertTrue(urn.isTamed() && urn.kept(), "it is not tame");
        urn.mobInteract(p, InteractionHand.MAIN_HAND);
        test.assertTrue(urn.hasChest() && p.getMainHandItem().isEmpty(), "a tame urnback took no chest");
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SADDLE));
        p.interactOn(urn, InteractionHand.MAIN_HAND, urn.position());
        test.assertTrue(urn.isSaddled(), "a tame urnback took no saddle");
        test.assertTrue(urn.getSlot(500) != null && urn.getSlot(500).set(new ItemStack(Items.DIAMOND, 3)), "nothing can be put in its chest");
        Urnback kept = again(level, urn);
        test.assertTrue(kept.isTamed() && kept.hasChest() && kept.isSaddled(), "an urnback forgot whose it is or what it carries");
        // With an empty hand one gets on, and steers.
        urn.mobInteract(p, InteractionHand.MAIN_HAND);
        test.assertTrue(p.getVehicle() == urn && urn.getControllingPassenger() == p, "the player does not ride it");
        test.assertTrue(p.getY() > urn.getY() + 0.7, "the rider sits at " + (p.getY() - urn.getY()) + " over its feet");
        p.stopRiding();
        // What it carried lies where it died.
        urn.hurtServer(level, level.damageSources().genericKill(), 1000);
        test.runAfterDelay(30, () -> {
            test.assertTrue(count(lying(test, Items.DIAMOND)) == 3 && count(lying(test, Items.CHEST)) == 1 && count(lying(test, Items.SADDLE)) == 1, "a dead urnback left " + count(lying(test, Items.DIAMOND)) + " diamonds, "
                    + count(lying(test, Items.CHEST)) + " chests, " + count(lying(test, Items.SADDLE)) + " saddles");
            test.assertTrue(count(lying(test, Items.CLAY_BALL)) >= 2, "no clay was left of it");
            Steps.leave(p);
            test.succeed();
        });
    }

    @GameTest(maxTicks = 100)
    public void aClayPigeonFliesAndFallsApartAtOneHit(GameTestHelper test) {
        pen(test, Blocks.STONE.defaultBlockState());
        ServerLevel level = test.getLevel();
        ClayPigeon bird = test.spawnWithNoFreeWill(Beasts.PIGEON, new BlockPos(3, 2, 3)), high = test.spawnWithNoFreeWill(Beasts.PIGEON, new BlockPos(5, 6, 5));
        test.assertTrue(bird.getNavigation() instanceof FlyingPathNavigation && bird.getMaxHealth() == 1, "a pigeon does not fly, or is tough");
        test.assertTrue(!high.causeFallDamage(30, 1, level.damageSources().fall()) && high.isAlive(), "a pigeon was hurt by a fall");
        bird.hurtServer(level, level.damageSources().generic(), 1);
        test.assertTrue(bird.isDeadOrDying(), "a pigeon lived through a hit");
        test.runAfterDelay(80, () -> {
            test.assertTrue(high.isAlive() && high.onGround(), "the other pigeon did not come down alive: it is at " + high.position());
            test.succeed();
        });
    }

    @GameTest(maxTicks = 900)
    public void houndsHuntPotbelliesUntilTheyHaveHadEnough(GameTestHelper test) {
        pen(test, Blocks.STONE.defaultBlockState());
        ServerLevel level = test.getLevel();
        MarshHound a = test.spawn(Beasts.HOUND, new BlockPos(1, 2, 1)), b = test.spawn(Beasts.HOUND, new BlockPos(2, 2, 1));
        Potbelly first = test.spawn(Beasts.POTBELLY, new BlockPos(6, 2, 6));
        test.assertTrue(MarshHound.hunts(first) && !MarshHound.hunts(a), "hounds hunt the wrong ones");
        var stray = FolkContent.SOLDIER.create(level, EntitySpawnReason.MOB_SUMMONED);
        test.assertTrue(!MarshHound.hunts(stray), "a hound hunts clay people who are nobody's companion");
        stray.role = dev.clayfolk.folk.SoldierMob.Role.COMPANION;
        test.assertTrue(MarshHound.hunts(stray), "a hound does not hunt a companion that walks about");
        boolean[] later = {false};
        Potbelly[] second = {null};
        int[] since = {0};
        test.onEachTick(() -> {
            if (!later[0]) {
                if (first.isAlive()) return;
                // One kill is enough for the pack, whoever made it.
                test.assertTrue(a.sated > MarshHound.SATED - 20 && b.sated > MarshHound.SATED - 20, "after the kill the hounds are sated for " + a.sated + " and " + b.sated);
                test.assertTrue(again(level, a).sated == a.sated, "a hound forgot that it has eaten");
                second[0] = test.spawn(Beasts.POTBELLY, new BlockPos(6, 2, 6));
                later[0] = true;
                return;
            }
            if (++since[0] < 200) {
                test.assertTrue(second[0].isAlive() && a.getTarget() != second[0] && b.getTarget() != second[0], "sated hounds hunt on");
                return;
            }
            // A hound that is hit goes for whoever did it, and so does the other.
            if (since[0] == 200) {
                ServerPlayer p = Steps.survivor(test);
                p.snapTo(test.absoluteVec(new net.minecraft.world.phys.Vec3(4, 2, 4)));
                test.assertTrue(a.getTarget() == null, "a hound goes for a player who has done nothing");
                a.hurtServer(level, level.damageSources().playerAttack(p), 1);
                return;
            }
            if (since[0] == 240) {
                ServerPlayer p = level.getEntitiesOfClass(ServerPlayer.class, AABB.encapsulatingFullBlocks(test.absolutePos(new BlockPos(0, 0, 0)), test.absolutePos(new BlockPos(8, 8, 8)))).stream().findFirst().orElse(null);
                test.assertTrue(p != null && a.getTarget() == p && b.getTarget() == p, "the pack does not turn on someone who hits one of it");
                Steps.leave(p);
                test.succeed();
            }
        });
    }

    @GameTest(maxTicks = 900)
    public void aLumpCreepsToWarmthAndSwallowsWhatLiesAbout(GameTestHelper test) {
        pen(test, Blocks.STONE.defaultBlockState());
        ServerLevel level = test.getLevel();
        test.setBlock(1, 2, 1, Blocks.CAMPFIRE);
        WildLump lump = test.spawn(Beasts.LUMP, new BlockPos(6, 2, 6));
        WildLump wild = Beasts.LUMP.create(level, EntitySpawnReason.NATURAL);
        test.assertTrue(!lump.warm() && lump.empty() && !wild.kept(), "a new lump is warm, full or somebody's");
        wild.swallow(new ItemStack(Items.STICK));
        test.assertTrue(wild.kept(), "a lump with somebody's things in it is not kept");
        int[] step = {0};
        ItemEntity[] thrown = {null};
        test.onEachTick(() -> {
            if (step[0] == 0 && lump.warm()) {
                test.assertTrue(lump.distanceToSqr(test.absoluteVec(new net.minecraft.world.phys.Vec3(1.5, 2, 1.5))) < 9, "a lump is warm far from the fire");
                test.assertTrue(lump.getHealth() == lump.getMaxHealth() && !lump.isOnFire(), "the fire hurt it");
                thrown[0] = test.spawnItem(Items.EMERALD, new net.minecraft.world.phys.Vec3(5.5, 2.2, 5.5));
                thrown[0].setItem(new ItemStack(Items.EMERALD, 5));
                thrown[0].setNoPickUpDelay();
                step[0] = 1;
            } else if (step[0] == 1 && !thrown[0].isAlive()) {
                test.assertTrue(!lump.empty() && lump.belly.get(0).is(Items.EMERALD) && lump.belly.get(0).getCount() == 5, "the emeralds are gone and not in the lump");
                WildLump kept = again(level, lump);
                test.assertTrue(kept.belly.get(0).is(Items.EMERALD) && kept.belly.get(0).getCount() == 5, "a lump forgot what it swallowed");
                // More than it has room for stays outside.
                for (int i = 1; i < WildLump.BELLY; i++) lump.swallow(new ItemStack(Items.STICK, 64));
                ItemStack more = new ItemStack(Items.GOLD_NUGGET, 4), same = new ItemStack(Items.EMERALD, 64);
                test.assertTrue(!lump.swallow(more) && more.getCount() == 4 && lump.swallow(same) && same.getCount() == 5, "a full lump took " + (4 - more.getCount()) + " nuggets and left " + same.getCount() + " emeralds");
                // Gold may finish it: one ingot is taken each time.
                ServerPlayer p = Steps.survivor(test);
                p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.GOLD_INGOT, 64));
                for (int i = 0; i < 64 && lump.isAlive(); i++) lump.interact(p, InteractionHand.MAIN_HAND, lump.position());
                int used = 64 - p.getMainHandItem().getCount();
                test.assertTrue(!lump.isAlive() && used >= 1, "sixty-four ingots of gold did not finish a lump");
                Steps.leave(p);
                step[0] = 2;
            } else if (step[0] >= 2 && ++step[0] == 12) {
                test.assertTrue(count(lying(test, FolkContent.WAKING_LUMP)) == 1, "a finished lump left " + count(lying(test, FolkContent.WAKING_LUMP)) + " waking lumps");
                test.assertTrue(count(lying(test, Items.EMERALD)) == 64 && count(lying(test, Items.STICK)) == 64 * (WildLump.BELLY - 1), "what it had swallowed did not all come out: " + count(lying(test, Items.EMERALD)) + " emeralds");
                test.succeed();
            }
        });
    }

    @GameTest
    public void aWildBeastFarFromEveryoneIsGoneAndOneThatIsKeptStays(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        ServerPlayer p = Steps.survivor(test);
        var here = test.absoluteVec(new net.minecraft.world.phys.Vec3(4, 2, 4));
        p.snapTo(here);
        for (EntityType<? extends Mob> type : Beasts.ALL) {
            // None of these is put into the world: where they are is all that counts.
            Mob near = type.create(level, EntitySpawnReason.NATURAL), far = type.create(level, EntitySpawnReason.NATURAL), kept = type.create(level, EntitySpawnReason.NATURAL), named = type.create(level, EntitySpawnReason.NATURAL);
            near.snapTo(here.x + Beasts.FAR - 30, here.y, here.z);
            for (Mob m : new Mob[] {far, kept, named}) m.snapTo(here.x + 100000, here.y, here.z);
            kept.setPersistenceRequired();
            named.setCustomName(net.minecraft.network.chat.Component.literal("Dot"));
            for (Mob m : new Mob[] {near, far, kept, named}) m.checkDespawn();
            test.assertTrue(!near.isRemoved() && far.isRemoved() && !kept.isRemoved() && !named.isRemoved(), type + ": near " + !near.isRemoved() + ", far " + !far.isRemoved() + ", kept " + !kept.isRemoved() + ", named " + !named.isRemoved());
            test.assertTrue(near instanceof Beast b && !b.kept() && ((Beast) kept).kept(), type + " does not know whether it is kept");
        }
        Urnback tame = Beasts.URNBACK.create(level, EntitySpawnReason.NATURAL);
        tame.snapTo(here.x + 100000, here.y, here.z);
        tame.setTamed(true);
        tame.checkDespawn();
        test.assertTrue(!tame.isRemoved(), "a tame urnback far away is gone");
        Steps.leave(p);
        test.succeed();
    }

    /**
     * The count the plan asks for. Somebody stands in wet land for eight hours, with a try every ten seconds: there are never
     * more wild beasts about than the most and one herd, and never more than a full meadow and one herd close together.
     */
    @GameTest(maxTicks = 1200)
    public void theLandDoesNotFillWithBeasts(GameTestHelper test) {
        ServerLevel below = Below.open(test.getLevel().getServer());
        Lands lands = ((UnderGenerator) below.getChunkSource().getGenerator()).lands();
        // Wet land that is not under the slip, far from where anything else is tried.
        BlockPos found = null;
        search:
        for (int x = 40000; x < 60000; x += 160) {
            for (int z = 40000; z < 44000; z += 160) {
                boolean good = true;
                for (int dx = -64; dx <= 64 && good; dx += 16) {
                    for (int dz = -64; dz <= 64 && good; dz += 16) {
                        Lands.Land land = lands.land(x + dx, z + dz);
                        good = (land == Lands.Land.SLIPMARSH || land == Lands.Land.COIL_DOWNS) && lands.height(x + dx, z + dz) > Lands.SLIP;
                    }
                }
                if (good) {
                    found = new BlockPos(x, 0, z);
                    break search;
                }
            }
        }
        test.assertTrue(found != null, "no wet land above the slip to try this on");
        BlockPos mid = found;
        int cx = mid.getX() >> 4, cz = mid.getZ() >> 4, wide = 5;
        for (int x = -wide; x <= wide; x++) for (int z = -wide; z <= wide; z++) below.setChunkForced(cx + x, cz + z, true);
        AABB all = new AABB(mid).inflate(Beasts.FAR, 512, Beasts.FAR);
        boolean[] done = {false};
        test.onEachTick(() -> {
            if (done[0]) return;
            for (int x = -wide; x <= wide; x++) for (int z = -wide; z <= wide; z++) if (!below.isPositionEntityTicking(new BlockPos((cx + x << 4) + 8, 0, (cz + z << 4) + 8))) return;
            done[0] = true;
            RandomSource random = RandomSource.create(7);
            int born = 0, most = 0, herds = 0, close = 0;
            for (int i = 0; i < 2880; i++) {
                int before = Beasts.wild(below, all);
                int n = Beasts.around(below, mid.getX() + 0.5, mid.getZ() + 0.5, random);
                test.assertTrue(n <= Beasts.LARGEST, "a herd of " + n);
                test.assertTrue(n == 0 || before < Beasts.MOST, "a herd was born with " + before + " beasts about");
                born += n;
                if (n > 0) herds++;
                most = Math.max(most, before + n);
            }
            List<Mob> beasts = below.getEntitiesOfClass(Mob.class, all, m -> m instanceof Beast);
            // No three by three chunks hold more than a full meadow and one herd.
            for (int x = -80; x <= 32; x += 8) {
                for (int z = -80; z <= 32; z += 8) {
                    AABB part = new AABB(mid.getX() + x, -64, mid.getZ() + z, mid.getX() + x + 48, 512, mid.getZ() + z + 48);
                    close = Math.max(close, (int) beasts.stream().filter(m -> part.contains(m.position())).count());
                }
            }
            String said = born + " born in " + herds + " herds, " + beasts.size() + " there, at most " + most + " at once, at most " + close + " in three by three chunks";
            dev.clayfolk.Clayfolk.LOG.info("Beast tests: after eight hours of tries: {}", said);
            test.assertTrue(beasts.size() == born && born >= Beasts.MOST && most <= Beasts.MOST - 1 + Beasts.LARGEST && close <= Beasts.ROOM - 1 + Beasts.LARGEST, "after eight hours of tries: " + said);
            java.util.Set<EntityType<?>> kinds = new java.util.HashSet<>();
            for (Mob m : beasts) {
                BlockPos at = m.blockPosition();
                kinds.add(m.getType());
                double far = Math.sqrt(m.distanceToSqr(mid.getX() + 0.5, m.getY(), mid.getZ() + 0.5));
                test.assertTrue(far > Beasts.NEAREST - 6 && far < Beasts.FARTHEST + 6, m + " was born " + far + " blocks away");
                test.assertTrue(Beasts.LIVES.containsKey(below.getBiome(at).unwrapKey().orElseThrow()), m + " was born in " + below.getBiome(at).unwrapKey());
                test.assertTrue(below.getFluidState(at).isEmpty() && below.getBlockState(at.below()).isFaceSturdy(below, at.below(), net.minecraft.core.Direction.UP), m + " was born in the slip or on nothing");
                test.assertTrue(m instanceof Beast b && !b.kept(), m + " was born as somebody's");
            }
            test.assertTrue(kinds.size() >= 3, "only " + kinds + " were born");
            // Kept ones do not count, so a farm does not empty the land around it.
            beasts.get(0).setPersistenceRequired();
            test.assertTrue(Beasts.wild(below, all) == born - 1, "a kept beast is counted as wild");
            // Nothing is born on what somebody has built, or in the slip.
            BlockPos free = beasts.get(1).blockPosition();
            beasts.forEach(Mob::discard);
            test.assertTrue(Beasts.fits(below, Beasts.SLIPWORM, free), "a worm does not fit where one just stood");
            below.setBlock(free, net.minecraft.world.level.block.Blocks.WATER.defaultBlockState(), 3);
            test.assertTrue(!Beasts.fits(below, Beasts.SLIPWORM, free) && !Beasts.fits(below, Beasts.SLIPWORM, free.above()), "a worm is born in water or on it");
            below.setBlock(free, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
            for (int x = -wide; x <= wide; x++) for (int z = -wide; z <= wide; z++) below.setChunkForced(cx + x, cz + z, false);
            // Every land that is wet has all six, and no other land has any.
            int wet = 0;
            for (var lives : Beasts.LIVES.entrySet()) {
                if (Beasts.DRY.contains(lives.getKey())) continue;
                wet++;
                test.assertTrue(lives.getValue().stream().map(Beasts.Herd::type).distinct().count() == 6 && lives.getValue().stream().allMatch(h -> Beasts.SOFT.contains(h.type()) && h.most() <= Beasts.LARGEST && h.least() >= 1), "a wet land lacks an animal");
            }
            test.assertTrue(wet == 2 && Beasts.LIVES.size() == 5, "beasts live in " + Beasts.LIVES.keySet());
            test.succeed();
        });
    }
}

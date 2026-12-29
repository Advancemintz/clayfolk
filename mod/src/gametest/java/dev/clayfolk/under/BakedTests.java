package dev.clayfolk.under;

import dev.clayfolk.folk.FolkContent;
import dev.clayfolk.folk.SoldierMob;
import dev.clayfolk.test.Steps;
import dev.clayfolk.towns.TownContent;
import dev.clayfolk.under.beast.Baked;
import dev.clayfolk.under.beast.Beast;
import dev.clayfolk.under.beast.Beasts;
import dev.clayfolk.under.beast.Crackhound;
import dev.clayfolk.under.beast.Gargoyle;
import dev.clayfolk.under.beast.KilnOx;
import dev.clayfolk.under.beast.Sherdling;
import dev.clayfolk.under.beast.Steam;
import dev.clayfolk.under.beast.Steamer;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownSplashPotion;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The baked animals and the sherdling: what each does, whom they go for, and that crazing is how they are fought. */
public final class BakedTests {
    /** A floor with walls of glass round it, so that nothing walks out of the test. */
    private static void pen(GameTestHelper test, BlockState floor, int high) {
        for (int x = 0; x < 8; x++) {
            for (int z = 0; z < 8; z++) {
                test.setBlock(x, 1, z, floor);
                if (x == 0 || x == 7 || z == 0 || z == 7) for (int y = 2; y < 2 + high; y++) test.setBlock(x, y, z, Blocks.GLASS);
            }
        }
    }

    private static ServerPlayer player(GameTestHelper test, double x, double z) {
        ServerPlayer p = Steps.survivor(test);
        p.snapTo(test.absoluteVec(new Vec3(x, 2, z)));
        return p;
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

    private static int lying(GameTestHelper test, net.minecraft.world.item.Item what) {
        return test.getLevel().getEntitiesOfClass(ItemEntity.class, AABB.encapsulatingFullBlocks(test.absolutePos(new BlockPos(-2, 0, -2)), test.absolutePos(new BlockPos(10, 8, 10))), e -> e.isAlive() && e.getItem().is(what))
                .stream().mapToInt(e -> e.getItem().getCount()).sum();
    }

    @GameTest
    public void theBakedGoForPeopleAndTheSoftDoNot(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        ServerPlayer p = player(test, 4, 4);
        Crackhound hound = Beasts.CRACKHOUND.create(level, EntitySpawnReason.NATURAL);
        SoldierMob stray = FolkContent.SOLDIER.create(level, EntitySpawnReason.MOB_SUMMONED), friend = FolkContent.SOLDIER.create(level, EntitySpawnReason.MOB_SUMMONED);
        friend.role = SoldierMob.Role.COMPANION;
        test.assertTrue(Baked.prey(hound, p, level) && Baked.prey(hound, friend, level), "a baked animal does not go for a player or a companion");
        test.assertTrue(!Baked.prey(hound, stray, level) && !Baked.prey(hound, Beasts.POTBELLY.create(level, EntitySpawnReason.NATURAL), level) && !Baked.prey(hound, hound, level), "a baked animal goes for the wrong ones");
        // The people of towns are whom they are after. Nothing can hurt those yet, and so they are left be.
        var dweller = TownContent.DWELLER.create(level, EntitySpawnReason.EVENT);
        boolean safe = dweller.isInvulnerableTo(level, level.damageSources().mobAttack(hound));
        test.assertTrue(Baked.prey(hound, dweller, level) == !safe, "what a baked animal thinks of the people of towns does not go by whether they can be hurt");
        for (EntityType<? extends Mob> type : Beasts.ALL) {
            Mob m = type.create(level, EntitySpawnReason.NATURAL);
            boolean hard = Beasts.BAKED.contains(type) || type == Beasts.SHERDLING;
            test.assertTrue(m instanceof Beast b && b.baked() == hard && !b.kept(), type + " does not know whether it is baked");
            test.assertTrue(Crazing.soft(m) == !hard, type + " is soft: " + Crazing.soft(m));
        }
        test.assertTrue(Beasts.BAKED.size() == 4 && Beasts.SOFT.size() == 6, "there are not four baked animals and six soft ones");
        Steps.leave(p);
        test.succeed();
    }

    @GameTest(maxTicks = 300)
    public void aPackOfCrackhoundsTurnsOnAPlayerAndCrazingBreaksThem(GameTestHelper test) {
        pen(test, Blocks.STONE.defaultBlockState(), 4);
        ServerLevel level = test.getLevel();
        Crackhound a = test.spawn(Beasts.CRACKHOUND, new BlockPos(1, 2, 1)), b = test.spawn(Beasts.CRACKHOUND, new BlockPos(2, 2, 1));
        Crackhound sound = test.spawnWithNoFreeWill(Beasts.CRACKHOUND, new BlockPos(5, 2, 2)), still = test.spawnWithNoFreeWill(Beasts.CRACKHOUND, new BlockPos(6, 2, 2));
        ServerPlayer p = player(test, 5.5, 5.5);
        float whole = p.getHealth();
        DamageSource blow = level.damageSources().playerAttack(p);
        // Fire does a baked animal no harm, but it is hot from it.
        a.igniteForTicks(100);
        float before = a.getHealth();
        boolean[] crazed = {false};
        test.onEachTick(() -> {
            p.getFoodData().setFoodLevel(10);
            long t = test.getTick();
            if (t == 30) {
                test.assertTrue(a.getHealth() == before && Crazing.hot(a), "a burning crackhound has " + a.getHealth() + " of " + before + " and is hot: " + Crazing.hot(a));
                // The same blow, to one that is whole and to one that water has cracked.
                sound.hurtServer(level, blow, 4);
                float took = sound.getMaxHealth() - sound.getHealth();
                Crazing.heat(still);
                test.assertTrue(Crazing.douse(still) && Crazing.crazed(still), "water did not craze a hot crackhound");
                still.hurtServer(level, blow, 4);
                float cracked = still.getMaxHealth() - still.getHealth();
                test.assertTrue(took > 0 && cracked >= took * 2.5f, "a blow took " + took + " from a whole one and " + cracked + " from a crazed one");
                crazed[0] = true;
            }
            // Both of the pack are after the player, who has done nothing to them, and one has bitten.
            if (crazed[0] && p.getHealth() < whole && a.getTarget() == p && b.getTarget() == p) {
                Steps.leave(p);
                test.succeed();
            }
        });
    }

    @GameTest(maxTicks = 600)
    public void aSteamerSpitsSteamFromFarOffAndWaterAloneCracksIt(GameTestHelper test) {
        pen(test, Blocks.STONE.defaultBlockState(), 4);
        ServerLevel level = test.getLevel();
        Steamer steamer = test.spawn(Beasts.STEAMER, new BlockPos(1, 2, 1));
        steamer.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        ServerPlayer p = player(test, 6.5, 6.5);
        float whole = p.getHealth();
        int[] step = {0};
        SoldierMob[] friend = {null};
        test.onEachTick(() -> {
            if (step[0] == 0 && p.getHealth() < whole) {
                test.assertTrue(p.distanceTo(steamer) > 5, "the steamer hurt a player from " + p.distanceTo(steamer) + " blocks");
                test.assertTrue(p.getLastDamageSource() != null && p.getLastDamageSource().getDirectEntity() instanceof Steam, "it was not steam that hurt the player: " + p.getLastDamageSource());
                // It boils, so it is hot with no fire near, and a bottle of water is enough.
                test.assertTrue(Crazing.hot(steamer), "a steamer is not hot");
                Vec3 over = steamer.position().add(0, 2, 0);
                level.addFreshEntity(new ThrownSplashPotion(level, over.x, over.y, over.z, PotionContents.createItemStack(Items.SPLASH_POTION, Potions.WATER)));
                Steps.leave(p);
                step[0] = 1;
            } else if (step[0] == 1 && Crazing.crazed(steamer)) {
                // Steam dries someone of unbaked clay, and they are slow for a while.
                friend[0] = test.spawn(FolkContent.SOLDIER, new BlockPos(6, 2, 6));
                friend[0].role = SoldierMob.Role.COMPANION;
                friend[0].getAttribute(Attributes.MAX_HEALTH).setBaseValue(40);
                friend[0].setHealth(40);
                step[0] = 2;
            } else if (step[0] == 2 && friend[0].hasEffect(MobEffects.SLOWNESS)) {
                test.succeed();
            }
        });
    }

    @GameTest(maxTicks = 500)
    public void aKilnOxWalksWhereItIsToldAndGoesOnlyForThoseWhoHitIt(GameTestHelper test) {
        pen(test, Blocks.STONE.defaultBlockState(), 4);
        ServerLevel level = test.getLevel();
        KilnOx ox = test.spawn(Beasts.KILN_OX, new BlockPos(2, 2, 2));
        ServerPlayer p = player(test, 5.5, 2.5);
        KilnOx wild = Beasts.KILN_OX.create(level, EntitySpawnReason.NATURAL);
        test.assertTrue(!wild.kept() && wild.walksTo() == null && !wild.arrived(), "a wild ox is somebody's or has somewhere to go");
        wild.walkTo(BlockPos.ZERO);
        test.assertTrue(wild.kept(), "an ox that was told where to walk is not kept");
        wild.walkTo(null);
        test.assertTrue(!wild.kept(), "an ox that was let go is still kept");
        test.assertTrue(ox.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) >= 1 && !ox.isPushable() && ox.getMaxHealth() >= 60 && ox.getAttributeValue(Attributes.MOVEMENT_SPEED) < 0.2, "a kiln ox is not slow and hard to stop");
        BlockPos to = test.absolutePos(new BlockPos(5, 2, 5));
        int[] step = {0};
        test.onEachTick(() -> {
            p.getFoodData().setFoodLevel(10);
            long t = test.getTick();
            if (step[0] == 0 && t == 60) {
                test.assertTrue(ox.getTarget() == null && p.getHealth() == p.getMaxHealth(), "a kiln ox went for a player who did nothing");
                ox.walkTo(to);
                test.assertTrue(to.equals(ox.walksTo()), "an ox does not know where it was told to walk");
                test.assertTrue(to.equals(again(level, ox).walksTo()), "an ox forgot where it was told to walk");
                step[0] = 1;
            } else if (step[0] == 1 && ox.arrived()) {
                test.assertTrue(ox.distanceToSqr(Vec3.atBottomCenterOf(to)) <= KilnOx.NEAR * KilnOx.NEAR + 1, "the ox says it has arrived at " + ox.position());
                ox.walkTo(null);
                // Only now is it given a reason. The blow does not knock it back: a crackhound struck the same way is.
                Crackhound light = Beasts.CRACKHOUND.create(level, EntitySpawnReason.NATURAL);
                light.snapTo(ox.position());
                light.hurtServer(level, level.damageSources().playerAttack(p), 2);
                Vec3 was = ox.getDeltaMovement();
                ox.hurtServer(level, level.damageSources().playerAttack(p), 2);
                test.assertTrue(light.getDeltaMovement().horizontalDistance() > 0.2 && ox.getDeltaMovement().subtract(was).horizontalDistance() < 0.01, "a blow knocked a kiln ox back");
                step[0] = 2;
            } else if (step[0] == 2 && ox.getTarget() == p && p.getHealth() < p.getMaxHealth()) {
                Steps.leave(p);
                test.succeed();
            }
        });
    }

    @GameTest(maxTicks = 600)
    public void aGargoyleComesDownOnAPlayerFromAbove(GameTestHelper test) {
        pen(test, Blocks.STONE.defaultBlockState(), 1);
        Gargoyle bird = test.spawn(Beasts.GARGOYLE, new BlockPos(2, 2, 2));
        ServerPlayer p = player(test, 5.5, 5.5);
        float whole = p.getHealth();
        double[] highest = {0};
        test.onEachTick(() -> {
            p.getFoodData().setFoodLevel(10);
            highest[0] = Math.max(highest[0], bird.getY() - p.getY());
            if (p.getHealth() < whole) {
                // The test has a roof, or it would have hung higher.
                test.assertTrue(highest[0] > 3, "the gargoyle struck without having been higher than " + highest[0] + " over the player");
                test.assertTrue(p.getLastDamageSource() != null && p.getLastDamageSource().getEntity() == bird, "it was not the gargoyle that hurt the player");
                test.assertTrue(!bird.causeFallDamage(30, 1, test.getLevel().damageSources().fall()), "a gargoyle is hurt by a fall");
                Steps.leave(p);
                test.succeed();
            }
        });
    }

    @GameTest(maxTicks = 300)
    public void aSherdlingFallsIntoAHeapAndGetsUpAgainUnlessWaterTakesIt(GameTestHelper test) {
        pen(test, Blocks.STONE.defaultBlockState(), 4);
        ServerLevel level = test.getLevel();
        Sherdling one = test.spawnWithNoFreeWill(Beasts.SHERDLING, new BlockPos(2, 2, 2)), two = test.spawnWithNoFreeWill(Beasts.SHERDLING, new BlockPos(5, 2, 5));
        DamageSource blow = level.damageSources().generic();
        float tall = one.getBbHeight();
        test.assertTrue(!one.heap() && tall > 1.5, "a new sherdling lies in a heap");
        one.hurtServer(level, blow, 1000);
        two.hurtServer(level, blow, 1000);
        test.assertTrue(one.isAlive() && one.heap() && one.risesIn == Sherdling.RISES && one.getBbHeight() < 0.5, "struck down, a sherdling is alive: " + one.isAlive() + ", a heap: " + one.heap() + ", " + one.getBbHeight() + " high");
        // A blow to a heap only moves it.
        Vec3 from = one.position().add(-1, 0, 0);
        test.assertTrue(!one.hurtServer(level, new DamageSource(blow.typeHolder(), from), 1000) && one.isAlive() && one.heap(), "a blow ended a heap");
        test.assertTrue(one.getDeltaMovement().x > 0.3, "a blow from the west did not move the heap east: " + one.getDeltaMovement());
        Sherdling kept = again(level, one);
        test.assertTrue(kept.heap() && kept.risesIn == one.risesIn, "a heap that was saved is no heap");
        one.risesIn = 20;
        two.risesIn = 200;
        test.runAfterDelay(40, () -> {
            test.assertTrue(one.isAlive() && !one.heap() && one.getHealth() == one.getMaxHealth() && one.getBbHeight() == tall, "the heap did not get up whole");
            test.assertTrue(two.heap(), "the other heap got up early");
            test.assertTrue(lying(test, UnderContent.SHARDS_ITEM) + lying(test, Clays.GROG.ball) == 0, "a heap that got up left something");
            // A bucket poured on the other one.
            test.setBlock(BlockPos.containing(test.relativeVec(two.position())), Blocks.WATER);
            // And a bottle of water for the first, once it lies again.
            one.hurtServer(level, blow, 1000);
            Vec3 over = one.position().add(0, 2, 0);
            level.addFreshEntity(new ThrownSplashPotion(level, over.x, over.y, over.z, PotionContents.createItemStack(Items.SPLASH_POTION, Potions.WATER)));
        });
        test.runAfterDelay(90, () -> {
            test.assertTrue(!two.isAlive(), "water did not take in the heap that lay in it");
            test.assertTrue(!one.isAlive(), "a bottle of water did not take in a heap");
            int left = lying(test, UnderContent.SHARDS_ITEM) + lying(test, Clays.GROG.ball);
            test.assertTrue(left >= 2 && left <= 4, "two sherdlings left " + left + " shards and balls of grog");
            test.succeed();
        });
    }

    @GameTest(maxTicks = 200)
    public void aSherdlingCutsAPlayer(GameTestHelper test) {
        pen(test, Blocks.STONE.defaultBlockState(), 4);
        Sherdling one = test.spawn(Beasts.SHERDLING, new BlockPos(2, 2, 2));
        ServerPlayer p = player(test, 5.5, 5.5);
        float whole = p.getHealth();
        test.onEachTick(() -> {
            p.getFoodData().setFoodLevel(10);
            if (p.getHealth() < whole) {
                test.assertTrue(one.getTarget() == p, "something else hurt the player");
                // Struck down, it lets go.
                one.hurtServer(test.getLevel(), test.getLevel().damageSources().playerAttack(p), 1000);
                test.assertTrue(one.heap() && one.getTarget() == null, "a heap is still after someone");
                Steps.leave(p);
                test.succeed();
            }
        });
    }

    /** Somebody stands in the Kilnlands for eight hours of tries: there are never more wild beasts about than the dry lands allow, and none where it is to be quiet. */
    @GameTest(maxTicks = 1200)
    public void theDryLandsHaveFewAndNoneNearABedOrATown(GameTestHelper test) {
        ServerLevel below = Below.open(test.getLevel().getServer());
        Lands lands = ((UnderGenerator) below.getChunkSource().getGenerator()).lands();
        // Kilnlands all round, on the side of the Kiln that faces the middle of the map.
        BlockPos found = null;
        double back = Math.atan2(-lands.kilnZ, -lands.kilnX);
        search:
        for (int far = 500; far < 1200; far += 60) {
            for (double turn = -0.6; turn <= 0.6; turn += 0.15) {
                int x = lands.kilnX + (int) (Math.cos(back + turn) * far), z = lands.kilnZ + (int) (Math.sin(back + turn) * far);
                boolean good = true;
                for (int dx = -80; dx <= 80 && good; dx += 16) for (int dz = -80; dz <= 80 && good; dz += 16) good = lands.land(x + dx, z + dz) == Lands.Land.KILNLANDS;
                if (good) {
                    found = new BlockPos(x, 0, z);
                    break search;
                }
            }
        }
        test.assertTrue(found != null, "no Kilnlands to try this in");
        BlockPos mid = found;
        int cx = mid.getX() >> 4, cz = mid.getZ() >> 4, wide = 5;
        for (int x = -wide; x <= wide; x++) for (int z = -wide; z <= wide; z++) below.setChunkForced(cx + x, cz + z, true);
        AABB all = new AABB(mid).inflate(Beasts.FAR, 512, Beasts.FAR);
        boolean[] done = {false};
        test.onEachTick(() -> {
            if (done[0]) return;
            for (int x = -wide; x <= wide; x++) for (int z = -wide; z <= wide; z++) if (!below.isPositionEntityTicking(new BlockPos((cx + x << 4) + 8, 0, (cz + z << 4) + 8))) return;
            done[0] = true;
            var random = net.minecraft.util.RandomSource.create(11);
            int largest = 4, born = 0, most = 0, close = 0;
            for (int i = 0; i < 2880; i++) {
                int before = Beasts.wild(below, all);
                int n = Beasts.around(below, mid.getX() + 0.5, mid.getZ() + 0.5, random);
                test.assertTrue(n <= largest, "a herd of " + n);
                test.assertTrue(n == 0 || before < Beasts.DRY_MOST, "a herd was born with " + before + " beasts about");
                born += n;
                most = Math.max(most, before + n);
            }
            List<Mob> beasts = below.getEntitiesOfClass(Mob.class, all, m -> m instanceof Beast);
            for (int x = -80; x <= 32; x += 8) {
                for (int z = -80; z <= 32; z += 8) {
                    AABB part = new AABB(mid.getX() + x, -64, mid.getZ() + z, mid.getX() + x + 48, 512, mid.getZ() + z + 48);
                    close = Math.max(close, (int) beasts.stream().filter(m -> part.contains(m.position())).count());
                }
            }
            String said = born + " born, " + beasts.size() + " there, at most " + most + " at once, at most " + close + " in three by three chunks";
            dev.clayfolk.Clayfolk.LOG.info("Baked tests: after eight hours of tries in the Kilnlands: {}", said);
            test.assertTrue(beasts.size() == born && born >= Beasts.DRY_MOST && most <= Beasts.DRY_MOST - 1 + largest && close <= Beasts.DRY_ROOM - 1 + largest, "after eight hours of tries: " + said);
            java.util.Set<EntityType<?>> kinds = new java.util.HashSet<>();
            for (Mob m : beasts) {
                kinds.add(m.getType());
                test.assertTrue(Beasts.BAKED.contains(m.getType()) && !((Beast) m).kept(), m + " was born in the Kilnlands");
                test.assertTrue(below.getBlockState(m.blockPosition().below()).isFaceSturdy(below, m.blockPosition().below(), net.minecraft.core.Direction.UP), m + " was born on nothing");
            }
            beasts.forEach(Mob::discard);
            // Which herd comes first is chance. Over a few more rounds all four kinds turn up.
            for (int round = 0; round < 6; round++) {
                for (int i = 0; i < 400; i++) Beasts.around(below, mid.getX() + 0.5, mid.getZ() + 0.5, random);
                for (Mob m : below.getEntitiesOfClass(Mob.class, all, m -> m instanceof Beast)) {
                    kinds.add(m.getType());
                    m.discard();
                }
            }
            test.assertTrue(kinds.size() == 4, "only " + kinds + " were born");

            // A bed where the player stands: from then on nothing is born within its quiet.
            BlockPos bed = new BlockPos(mid.getX(), lands.height(mid.getX(), mid.getZ()) + 1, mid.getZ());
            test.assertTrue(!Beasts.quiet(below, bed) && !Beasts.quiet(below, bed.east(Beasts.QUIET - 2)), "it is quiet where there is no bed and no town");
            below.setBlock(bed, Blocks.BED.red().defaultBlockState().setValue(net.minecraft.world.level.block.BedBlock.PART, net.minecraft.world.level.block.state.properties.BedPart.HEAD), 3);
            test.assertTrue(Beasts.quiet(below, bed.east(Beasts.QUIET - 2)) && !Beasts.quiet(below, bed.east(Beasts.QUIET + 4)), "a bed does not make it quiet for " + Beasts.QUIET + " blocks and no more");
            int near = 0;
            for (int i = 0; i < 1500; i++) Beasts.around(below, mid.getX() + 0.5, mid.getZ() + 0.5, random);
            for (Mob m : below.getEntitiesOfClass(Mob.class, all, m -> m instanceof Beast)) {
                if (m.blockPosition().closerThan(bed, Beasts.QUIET - 5)) near++;
                m.discard();
            }
            test.assertTrue(near == 0, near + " were born near a bed");
            below.setBlock(bed, Blocks.AIR.defaultBlockState(), 3);
            test.assertTrue(!Beasts.quiet(below, bed), "it is still quiet where the bed was");

            // A town's fire does the same. The town is only on the list for as long as it takes to ask.
            var towns = dev.clayfolk.Clayfolk.towns().towns();
            String fire = "{\"city\":77000,\"hearth\":[" + bed.getX() + "," + bed.getY() + "," + bed.getZ() + "],\"style\":0,\"slot\":0,\"lots\":[]}";
            var town = dev.clayfolk.towns.Town.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, com.google.gson.JsonParser.parseString(fire)).getOrThrow();
            towns.add(town);
            boolean quiet = Beasts.quiet(below, bed.east(Beasts.QUIET - 2)), beyond = Beasts.quiet(below, bed.east(Beasts.QUIET + 4)), above = Beasts.quiet(test.getLevel(), bed);
            towns.remove(town);
            test.assertTrue(quiet && !beyond, "a town's fire does not make it quiet for " + Beasts.QUIET + " blocks and no more");
            test.assertTrue(!above, "a town below makes it quiet in the world above");

            // Where a player wakes is as good as a bed.
            ServerPlayer p = Steps.survivor(test);
            p.setRespawnPosition(new ServerPlayer.RespawnConfig(net.minecraft.world.level.storage.LevelData.RespawnData.of(below.dimension(), bed, 0, 0), true), false);
            boolean wakes = Beasts.quiet(below, bed.east(Beasts.QUIET - 2));
            Steps.leave(p);
            test.assertTrue(wakes && !Beasts.quiet(below, bed), "where a player wakes is not quiet, or stays so when they have left");

            for (int x = -wide; x <= wide; x++) for (int z = -wide; z <= wide; z++) below.setChunkForced(cx + x, cz + z, false);
            // The other dry lands have theirs, and the wet lands none of these.
            test.assertTrue(Beasts.LIVES.get(UnderBiomes.key("shardwastes")).stream().map(Beasts.Herd::type).collect(java.util.stream.Collectors.toSet()).equals(java.util.Set.of(Beasts.SHERDLING, Beasts.CRACKHOUND)), "the Shardwastes have the wrong animals");
            test.assertTrue(Beasts.LIVES.get(UnderBiomes.key("bonedry_flats")).stream().allMatch(h -> h.type() == Beasts.SHERDLING), "the Bonedry Flats have more than sherdlings");
            test.assertTrue(Beasts.LIVES.get(UnderBiomes.key("kilnlands")).stream().map(Beasts.Herd::type).collect(java.util.stream.Collectors.toSet()).equals(java.util.Set.copyOf(Beasts.BAKED)), "the Kilnlands do not have the four baked animals");
            for (var land : Beasts.LIVES.entrySet()) {
                boolean dry = Beasts.DRY.contains(land.getKey());
                test.assertTrue(land.getValue().stream().allMatch(h -> Beasts.SOFT.contains(h.type()) != dry && h.most() <= (dry ? largest : Beasts.LARGEST)), land.getKey() + " has animals of the wrong kind, or too large a herd");
            }
            test.succeed();
        });
    }
}

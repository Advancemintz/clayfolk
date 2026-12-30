package dev.clayfolk.under;

import dev.clayfolk.test.Steps;
import dev.clayfolk.under.beast.Beasts;
import dev.clayfolk.under.boss.Bosses;
import dev.clayfolk.under.boss.GlazeRun;
import dev.clayfolk.under.boss.KilnKing;
import dev.clayfolk.under.boss.VentBlock;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownSplashPotion;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The vents in the floor of the King's hall, and the Kiln King: baked, crazed, overbaked, and broken. */
public final class KilnKingTests {
    /** The middle of the pen, which is the middle of the King's hall, and how far the hall reaches. */
    private static final BlockPos MIDDLE = new BlockPos(4, 2, 4);
    private static final int REACH = 4;
    /** Where the four vents of a pen are. */
    private static final BlockPos[] VENTS = {new BlockPos(2, 1, 2), new BlockPos(5, 1, 2), new BlockPos(2, 1, 5), new BlockPos(5, 1, 5)};

    /** A floor with walls of glass, high enough for the King, and vents in the floor at these places. */
    private static void pen(GameTestHelper test, BlockPos... vents) {
        for (int x = 0; x < 8; x++) {
            for (int z = 0; z < 8; z++) {
                test.setBlock(x, 1, z, Blocks.STONE);
                if (x == 0 || x == 7 || z == 0 || z == 7) for (int y = 2; y < 9; y++) test.setBlock(x, y, z, Blocks.GLASS);
            }
        }
        for (BlockPos at : vents) test.setBlock(at, Bosses.VENT);
    }

    private static AABB box(GameTestHelper test) {
        return AABB.encapsulatingFullBlocks(test.absolutePos(new BlockPos(0, 1, 0)), test.absolutePos(new BlockPos(7, 9, 7)));
    }

    /** The King in the middle of his hall. He stands still, so that things are where the test puts them. */
    private static KilnKing king(GameTestHelper test) {
        KilnKing king = test.spawn(Bosses.KILN_KING, new Vec3(4.5, 2, 4.5));
        king.setHomeTo(test.absolutePos(MIDDLE), REACH);
        king.setNoAi(true);
        return king;
    }

    /**
     * He calls nobody in this test. In a running game the Great Kiln has said whom he calls, and they would come and
     * fight. He reckons anew when he crazes, so this says it every tick.
     */
    private static void callsNobody(GameTestHelper test, KilnKing king) {
        test.onEachTick(() -> king.callsIn = 100000);
    }

    /** A player in the hall, whom nothing fells. */
    private static ServerPlayer player(GameTestHelper test, double x, double z) {
        ServerPlayer p = Steps.survivor(test);
        p.snapTo(test.absoluteVec(new Vec3(x, 2, z)));
        p.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 4000, 4));
        return p;
    }

    private static boolean blow(ServerLevel level, KilnKing king, ServerPlayer by, float harm) {
        king.damageCooldownTime = 0;
        return king.hurtServer(level, level.damageSources().playerAttack(by), harm);
    }

    private static int out(GameTestHelper test, BlockPos... vents) {
        int n = 0;
        for (BlockPos at : vents) if (!VentBlock.lit(test.getBlockState(at))) n++;
        return n;
    }

    private static int lying(GameTestHelper test, Item what) {
        return test.getLevel().getEntitiesOfClass(ItemEntity.class, box(test).inflate(2), e -> e.isAlive() && e.getItem().is(what)).stream().mapToInt(e -> e.getItem().getCount()).sum();
    }

    private static void clear(GameTestHelper test, ServerPlayer p) {
        Steps.leave(p);
        test.getLevel().getEntities((Entity) null, box(test).inflate(3), e -> e instanceof KilnKing || e instanceof GlazeRun || e instanceof ItemEntity || e instanceof Pig || e.entityTags().contains(KilnKing.CALLED_TAG)).forEach(Entity::discard);
    }

    /** The King as he is after the world has been saved and opened again. */
    private static KilnKing again(ServerLevel level, KilnKing king) {
        KilnKing fresh = Bosses.KILN_KING.create(level, EntitySpawnReason.LOAD);
        fresh.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), saved(level, king)));
        return fresh;
    }

    private static CompoundTag saved(ServerLevel level, KilnKing king) {
        TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
        king.saveWithoutId(out);
        return out.buildResult();
    }

    @GameTest(maxTicks = 1200)
    public void aLitVentBurnsWhoeverStandsOnItAndWaterPutsItOut(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        pen(test);
        BlockPos vent = new BlockPos(3, 1, 3), over = vent.above(), abs = test.absolutePos(vent);
        test.setBlock(vent, Bosses.VENT);
        BlockState put = test.getBlockState(vent);
        // As it is put down it does not burn, and it is not hot. Nobody digs it by hand and no piston moves it.
        test.assertTrue(!VentBlock.lit(put) && !Heat.is(put) && put.getLightEmission() == 0, "a new vent burns");
        test.assertTrue(put.getDestroySpeed(level, abs) < 0 && put.getPistonPushReaction() == PushReaction.IMMOVEABLE && !put.isRandomlyTicking(), "a vent can be dug or pushed, or the game looks after one that is out");
        test.assertTrue(new ItemStack(Bosses.VENT_ITEM).is(Bosses.VENT.asItem()), "the vent is no item");
        // Lit, it is hot, it glows, and what finds its own way goes round it.
        test.assertTrue(VentBlock.light(level, abs) && VentBlock.lit(test.getBlockState(vent)) && Heat.is(test.getBlockState(vent)) && test.getBlockState(vent).getLightEmission() >= 12, "a vent that was lit is not hot or does not glow");
        test.assertTrue(!VentBlock.light(level, abs.above()), "something that is no vent was lit");
        // A pig is shut in on top of it.
        for (BlockPos side : new BlockPos[] {over.north(), over.south(), over.east(), over.west()}) test.setBlock(side, Blocks.GLASS);
        Pig pig = test.spawn(EntityTypes.PIG, new Vec3(3.5, 2, 3.5));
        test.assertTrue(WalkNodeEvaluator.getPathTypeStatic(pig, abs.above()) == PathType.FIRE, "to whoever finds a way, a lit vent is " + WalkNodeEvaluator.getPathTypeStatic(pig, abs.above()));
        ServerPlayer p = player(test, 5.5, 3.5);
        int[] step = {0}, wait = {0};
        ThrownSplashPotion[] other = {null};
        test.onEachTick(() -> {
            switch (step[0]) {
                case 0 -> {
                    // It burns the pig, and sets it alight.
                    if (pig.getHealth() >= pig.getMaxHealth() || pig.getRemainingFireTicks() <= 0) return;
                    pig.discard();
                    // Water on it puts it out, and while water is on it nobody lights it.
                    test.setBlock(over, Blocks.WATER);
                    step[0] = 1;
                }
                case 1 -> {
                    if (VentBlock.lit(test.getBlockState(vent))) return;
                    test.assertTrue(VentBlock.wet(level, abs) && !VentBlock.light(level, abs) && !VentBlock.lit(test.getBlockState(vent)), "a vent was lit under water");
                    test.setBlock(over, Blocks.AIR);
                    // Water against its side does the same.
                    test.setBlock(vent.east(), Blocks.AIR);
                    test.assertTrue(VentBlock.light(level, abs), "a vent that is dry again was not lit");
                    test.setBlock(vent.east(), Blocks.WATER);
                    step[0] = 2;
                }
                case 2 -> {
                    if (VentBlock.lit(test.getBlockState(vent))) return;
                    test.setBlock(vent.east(), Blocks.STONE);
                    test.assertTrue(VentBlock.light(level, abs), "a vent that is dry again was not lit");
                    // A bottle of something else does nothing. A bottle of water that breaks by it puts it out.
                    other[0] = new ThrownSplashPotion(level, abs.getX() + 0.5, abs.getY() + 3, abs.getZ() + 0.5, PotionContents.createItemStack(Items.SPLASH_POTION, Potions.SWIFTNESS));
                    level.addFreshEntity(other[0]);
                    step[0] = 3;
                }
                case 3 -> {
                    if (other[0].isAlive()) return;
                    test.assertTrue(VentBlock.lit(test.getBlockState(vent)), "a bottle of something else put a vent out");
                    level.addFreshEntity(new ThrownSplashPotion(level, abs.getX() + 2, abs.getY() + 3, abs.getZ() + 0.5, PotionContents.createItemStack(Items.SPLASH_POTION, Potions.WATER)));
                    step[0] = 4;
                }
                case 4 -> {
                    if (VentBlock.lit(test.getBlockState(vent))) return;
                    // Left alone it does not light itself.
                    wait[0] = 0;
                    step[0] = 5;
                }
                case 5 -> {
                    if (++wait[0] < 40) return;
                    test.assertTrue(!VentBlock.lit(test.getBlockState(vent)), "a vent lit itself");
                    // The Sponge, squeezed out over it.
                    VentBlock.light(level, abs);
                    p.snapTo(abs.getX() + 1.5, abs.getY() + 1, abs.getZ() + 0.5, 0, 90);
                    Tools.squeeze(level, p);
                    test.assertTrue(!VentBlock.lit(test.getBlockState(vent)), "water from the Sponge left a vent burning");
                    // Rain that falls on it.
                    VentBlock.light(level, abs);
                    Bosses.VENT.handlePrecipitation(test.getBlockState(vent), level, abs, Biome.Precipitation.RAIN);
                    test.assertTrue(!VentBlock.lit(test.getBlockState(vent)), "rain left a vent burning");
                    // Water about a point puts out what is near it, and not what is far.
                    test.setBlock(6, 1, 6, Bosses.VENT);
                    VentBlock.light(level, abs);
                    VentBlock.light(level, test.absolutePos(new BlockPos(6, 1, 6)));
                    int n = VentBlock.doused(level, Vec3.atCenterOf(abs), 2);
                    test.assertTrue(n == 1 && !VentBlock.lit(test.getBlockState(vent)) && VentBlock.lit(test.getBlockState(new BlockPos(6, 1, 6))), "water about one vent put out " + n);
                    test.assertTrue(VentBlock.putOut(level, test.absolutePos(new BlockPos(6, 1, 6))) && !VentBlock.putOut(level, test.absolutePos(new BlockPos(6, 1, 6))), "a vent was put out twice");
                    clear(test, p);
                    test.succeed();
                }
                default -> {}
            }
        });
    }

    @GameTest(maxTicks = 600)
    public void nothingHarmsHimUntilEnoughOfHisVentsAreOut(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        pen(test, VENTS);
        KilnKing king = king(test);
        callsNobody(test, king);
        ServerPlayer p = player(test, 2.5, 3.5);
        BlockPos[] abs = new BlockPos[4];
        for (int i = 0; i < 4; i++) abs[i] = test.absolutePos(VENTS[i]);
        test.assertTrue(king.getMaxHealth() == 300 && king.part() == KilnKing.BAKED && king.cracks() == 0 && king.hall().equals(test.absolutePos(MIDDLE)) && king.reach() == REACH, "a new King is not whole");
        int[] step = {0}, wait = {0};
        test.onEachTick(() -> {
            switch (step[0]) {
                case 0 -> {
                    // He finds the vents of his hall and lights them all.
                    if (king.vents().size() < 4 || out(test, VENTS) > 0 || king.getTarget() == null) return;
                    test.assertTrue(king.getTarget() == p, "he does not know who is in his hall");
                    test.assertTrue(king.vents().size() == 4 && king.burning() == 4 && king.enough() == 3, "he reckons with " + king.vents().size() + " vents, of which " + king.enough() + " have to be out");
                    // Nothing harms him: not a blow, not an arrow, not fire, not a fall.
                    Arrow arrow = EntityTypes.ARROW.create(level, EntitySpawnReason.TRIGGERED);
                    boolean any = blow(level, king, p, 50) | king.hurtServer(level, level.damageSources().arrow(arrow, p), 20) | king.hurtServer(level, level.damageSources().inFire(), 20) | king.hurtServer(level, level.damageSources().fall(), 20)
                            | king.hurtServer(level, level.damageSources().explosion(null, null), 50);
                    test.assertTrue(!any && king.getHealth() == 300, "a baked King was harmed: " + king.getHealth());
                    // One vent out: a crack, and he is still baked.
                    VentBlock.putOut(level, abs[0]);
                    step[0] = 1;
                }
                case 1 -> {
                    if (king.cracks() < 1) return;
                    test.assertTrue(king.cracks() == 1 && king.part() == KilnKing.BAKED && king.burning() == 3 && !blow(level, king, p, 50), "with one vent out he has " + king.cracks() + " cracks in part " + king.part());
                    // He lights it again when it is time. It is a race.
                    test.assertTrue(king.lightsIn > KilnKing.RELIGHTS - 30 && king.lightsIn <= KilnKing.RELIGHTS, "he lights a vent again in " + king.lightsIn);
                    king.lightsIn = 3;
                    step[0] = 2;
                }
                case 2 -> {
                    if (out(test, VENTS) > 0 || king.cracks() > 0) return;
                    // One that water stands against he does not light. The water is in the floor, where it does not run.
                    test.setBlock(VENTS[1].east(), Blocks.WATER);
                    step[0] = 3;
                    wait[0] = 0;
                }
                case 3 -> {
                    if (VentBlock.lit(test.getBlockState(VENTS[1]))) return;
                    if (wait[0] == 0) king.lightsIn = 3;
                    if (++wait[0] < 20) return;
                    test.assertTrue(!VentBlock.lit(test.getBlockState(VENTS[1])) && king.part() == KilnKing.BAKED && king.cracks() == 1, "he lit a vent under water");
                    // Two out, and then three: enough.
                    VentBlock.putOut(level, abs[0]);
                    step[0] = 4;
                }
                case 4 -> {
                    if (king.cracks() < 2) return;
                    test.assertTrue(king.part() == KilnKing.BAKED && !blow(level, king, p, 50), "with two of four out he is in part " + king.part());
                    VentBlock.putOut(level, abs[2]);
                    step[0] = 5;
                }
                case 5 -> {
                    if (king.part() == KilnKing.BAKED) return;
                    test.assertTrue(king.part() == KilnKing.CRAZED && king.cracks() == KilnKing.CRACKS && king.getHealth() == 300, "with three of four out he is in part " + king.part());
                    // Now blows harm him. Fire still does not.
                    test.assertTrue(!king.hurtServer(level, level.damageSources().inFire(), 20) && !king.hurtServer(level, level.damageSources().lava(), 20) && king.getHealth() == 300, "fire harmed the King");
                    test.assertTrue(blow(level, king, p, 20) && king.getHealth() < 300 && king.getHealth() > 280, "a blow of 20 left a crazed King " + king.getHealth());
                    // A blow from outside his hall does nothing.
                    float had = king.getHealth();
                    Vec3 stood = p.position();
                    p.snapTo(stood.add(0, 12, 0));
                    test.assertTrue(!blow(level, king, p, 20) && king.getHealth() == had, "a blow from outside his hall harmed him");
                    p.snapTo(stood);
                    // What is kept: which part it is.
                    KilnKing fresh = again(level, king);
                    test.assertTrue(fresh.part() == KilnKing.CRAZED && fresh.cracks() == KilnKing.CRACKS && fresh.getHealth() == had, "a crazed King was opened again in part " + fresh.part());
                    fresh.discard();
                    // His cracks do not close again, whatever is lit.
                    test.setBlock(VENTS[1].east(), Blocks.STONE);
                    for (BlockPos at : abs) VentBlock.light(level, at);
                    wait[0] = 0;
                    step[0] = 6;
                }
                case 6 -> {
                    if (++wait[0] < 20) return;
                    test.assertTrue(out(test, VENTS) == 0 && king.part() == KilnKing.CRAZED && blow(level, king, p, 20), "with his vents lit again he is in part " + king.part());
                    clear(test, p);
                    test.succeed();
                }
                default -> {}
            }
        });
    }

    @GameTest(maxTicks = 600)
    public void crazedHeCallsWhoeverHeIsToldToAndNobodyUntilThen(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        // A hall with no vent in it.
        pen(test);
        KilnKing king = king(test);
        AABB mine = box(test);
        int[] step = {0}, made = {0}, wait = {0};
        ServerPlayer[] p = {null};
        // A sherdling stands in for the Legion here. Whatever another King elsewhere calls, he calls as he did.
        BiFunction<ServerLevel, BlockPos, Mob> before = KilnKing.calls();
        BiFunction<ServerLevel, BlockPos, Mob> here = (l, at) -> {
            if (!mine.contains(Vec3.atCenterOf(at))) return before == null ? null : before.apply(l, at);
            made[0]++;
            Mob one = Beasts.SHERDLING.create(l, EntitySpawnReason.EVENT);
            one.setPersistenceRequired();
            return one;
        };
        test.onEachTick(() -> {
            switch (step[0]) {
                case 0 -> {
                    // With nobody to fight he is baked, vents or none.
                    if (++wait[0] < 20) return;
                    test.assertTrue(king.part() == KilnKing.BAKED && king.vents().isEmpty(), "alone in a hall with no vent he is in part " + king.part());
                    p[0] = player(test, 2.5, 3.5);
                    step[0] = 1;
                }
                case 1 -> {
                    // Somebody comes, and there is no fire under him: he is crazed.
                    if (king.part() == KilnKing.BAKED) return;
                    test.assertTrue(king.part() == KilnKing.CRAZED && king.getTarget() == p[0], "in a hall with no vent he is in part " + king.part());
                    // Until somebody says whom, he calls nobody.
                    KilnKing.calls(null);
                    king.call(level);
                    test.assertTrue(KilnKing.calls() == null && king.called(level) == 0, "he called somebody though nobody said whom");
                    // Two come at a call, by the wall of his hall, and they are after whoever he is after.
                    KilnKing.calls(here);
                    king.call(level);
                    List<Mob> came = level.getEntitiesOfClass(Mob.class, mine, m -> m.isAlive() && m.entityTags().contains(KilnKing.CALLED_TAG));
                    test.assertTrue(came.size() == KilnKing.CALLED && made[0] == KilnKing.CALLED && king.called(level) == KilnKing.CALLED, made[0] + " were made at a call and " + came.size() + " came");
                    for (Mob one : came) {
                        double far = Math.sqrt(one.distanceToSqr(Vec3.atBottomCenterOf(king.hall())));
                        test.assertTrue(far > REACH - KilnKing.WALL - 1.5 && far < REACH && one.getTarget() == p[0] && Math.abs(one.getY() - king.hall().getY()) < 0.1, "one that he called stands " + far + " from the middle, after " + one.getTarget());
                    }
                    // Six at the most are about. Then no more until one is gone.
                    king.call(level);
                    king.call(level);
                    test.assertTrue(king.called(level) == KilnKing.MOST && made[0] == KilnKing.MOST, "after three calls " + king.called(level) + " are about");
                    king.call(level);
                    test.assertTrue(king.called(level) == KilnKing.MOST && made[0] == KilnKing.MOST, "he called more than " + KilnKing.MOST);
                    level.getEntitiesOfClass(Mob.class, mine, m -> m.entityTags().contains(KilnKing.CALLED_TAG)).forEach(Mob::discard);
                    // He calls by himself when it is time.
                    king.callsIn = 3;
                    step[0] = 2;
                }
                case 2 -> {
                    if (king.called(level) == 0) return;
                    test.assertTrue(king.called(level) == KilnKing.CALLED && made[0] == KilnKing.MOST + KilnKing.CALLED && king.callsIn > KilnKing.CALLS - 20, king.called(level) + " came when it was time, and the next come in " + king.callsIn);
                    KilnKing.calls(before);
                    clear(test, p[0]);
                    test.succeed();
                }
                default -> {}
            }
        });
    }

    @GameTest(maxTicks = 800)
    public void overbakedHeHeatsTheHallAndGlazeRunsAcrossTheFloor(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos[] vents = {new BlockPos(5, 1, 2), new BlockPos(2, 1, 5)};
        pen(test, vents);
        KilnKing king = king(test);
        callsNobody(test, king);
        // A pig shut in by the wall, and the player with it.
        BlockPos cell = new BlockPos(2, 2, 2);
        for (BlockPos side : new BlockPos[] {cell.north(), cell.south(), cell.east(), cell.west()}) test.setBlock(side, Blocks.GLASS);
        Pig pig = test.spawn(EntityTypes.PIG, new Vec3(2.5, 2, 2.5));
        ServerPlayer p = player(test, 2.5, 2.5);
        double speed = king.getAttributeValue(Attributes.MOVEMENT_SPEED), harm = king.getAttributeValue(Attributes.ATTACK_DAMAGE);
        int[] step = {0}, wait = {0};
        test.onEachTick(() -> {
            List<GlazeRun> pools = level.getEntitiesOfClass(GlazeRun.class, box(test));
            switch (step[0]) {
                case 0 -> {
                    if (king.vents().size() < 2 || out(test, vents) > 0) return;
                    test.assertTrue(king.enough() == 2, "of two vents " + king.enough() + " have to be out");
                    for (BlockPos at : vents) VentBlock.putOut(level, test.absolutePos(at));
                    step[0] = 1;
                }
                case 1 -> {
                    if (king.part() != KilnKing.CRAZED) return;
                    // Crazed, no glaze runs from him, and his vents stay as they are.
                    test.assertTrue(pools.isEmpty() && out(test, vents) == 2, "glaze runs from a King who is only crazed");
                    // A third of his health is left: he is overbaked.
                    test.assertTrue(blow(level, king, p, 100) && king.part() == KilnKing.CRAZED && king.getHealth() > 300 * KilnKing.OVERBAKES, "a blow of 100 left him " + king.getHealth() + " in part " + king.part());
                    test.assertTrue(blow(level, king, p, 120) && king.getHealth() <= 300 * KilnKing.OVERBAKES && king.part() == KilnKing.OVERBAKED, "with " + king.getHealth() + " left he is in part " + king.part());
                    // He heats the hall: every vent burns again. He is slower, and his blows are harder.
                    test.assertTrue(out(test, vents) == 0, "an overbaked King left a vent out");
                    test.assertTrue(Math.abs(king.getAttributeValue(Attributes.MOVEMENT_SPEED) - speed * (1 - KilnKing.SLOWER)) < 1.0E-6 && king.getAttributeValue(Attributes.ATTACK_DAMAGE) == harm + KilnKing.HARDER,
                            "overbaked he goes at " + king.getAttributeValue(Attributes.MOVEMENT_SPEED) + " and strikes for " + king.getAttributeValue(Attributes.ATTACK_DAMAGE));
                    KilnKing fresh = again(level, king);
                    test.assertTrue(fresh.part() == KilnKing.OVERBAKED && fresh.getAttributeValue(Attributes.ATTACK_DAMAGE) == harm + KilnKing.HARDER, "an overbaked King was opened again in part " + fresh.part());
                    fresh.discard();
                    // A vent that is put out he lights again, sooner than before.
                    VentBlock.putOut(level, test.absolutePos(vents[0]));
                    step[0] = 2;
                }
                case 2 -> {
                    // Glaze lies where he stands. It is no block, and the floor under it is as it was.
                    if (pools.isEmpty()) return;
                    GlazeRun pool = pools.get(0);
                    test.assertTrue(pool.distanceToSqr(king) < 1 && Math.abs(pool.getY() - king.getY()) < 0.1, "glaze lies at " + pool.position() + ", he stands at " + king.position());
                    test.assertTrue(level.getBlockState(pool.blockPosition()).isAir() && level.getBlockState(pool.blockPosition().below()).is(Blocks.STONE), "glaze changed the floor");
                    test.assertTrue(!pool.getType().canSerialize() && !pool.hurtServer(level, level.damageSources().playerAttack(p), 10), "glaze is kept in saves, or can be struck");
                    test.assertTrue(pig.getHealth() == pig.getMaxHealth(), "the pig was harmed before glaze reached it");
                    test.assertTrue(king.lightsIn <= KilnKing.HEATS, "overbaked he lights a vent again in " + king.lightsIn);
                    // A row of it runs at whoever he is after.
                    king.runsIn = 2;
                    step[0] = 3;
                }
                case 3 -> {
                    // It harms the pig, which stands in it, and slows it.
                    if (pig.getHealth() >= pig.getMaxHealth() || !pig.hasEffect(MobEffects.SLOWNESS)) return;
                    test.assertTrue(pools.stream().anyMatch(g -> g.getBoundingBox().intersects(pig.getBoundingBox().inflate(0, 0.3, 0))), "the pig was harmed and stands in no glaze");
                    test.assertTrue(pools.stream().allMatch(g -> king.isWithinHome(g.blockPosition().below())), "glaze ran out of his hall");
                    step[0] = 4;
                }
                case 4 -> {
                    if (out(test, vents) > 0) return;
                    // Left with nobody to fight he is whole again: baked, his vents lit, the glaze gone.
                    p.snapTo(p.position().add(0, 12, 0));
                    king.rested = KilnKing.RESTS - 30;
                    step[0] = 5;
                }
                case 5 -> {
                    if (king.part() != KilnKing.BAKED) return;
                    test.assertTrue(king.getHealth() == 300 && king.cracks() == 0 && out(test, vents) == 0 && Math.abs(king.getAttributeValue(Attributes.MOVEMENT_SPEED) - speed) < 1.0E-6 && king.getAttributeValue(Attributes.ATTACK_DAMAGE) == harm,
                            "rested he has " + king.getHealth() + " health and " + king.cracks() + " cracks");
                    wait[0] = 0;
                    step[0] = 6;
                }
                case 6 -> {
                    if (++wait[0] < 3) return;
                    test.assertTrue(pools.isEmpty(), "glaze lies in the hall of a King who has rested");
                    clear(test, p);
                    test.succeed();
                }
                default -> {}
            }
        });
    }

    /** Counts when this King breaks, and keeps who struck him last. Whatever follows the breaking of another King elsewhere follows as it did. */
    private static BiConsumer<KilnKing, ServerPlayer> heard(KilnKing mine, BiConsumer<KilnKing, ServerPlayer> before, int[] told, ServerPlayer[] who) {
        return (k, by) -> {
            if (k != mine) {
                if (before != null) before.accept(k, by);
                return;
            }
            told[0]++;
            who[0] = by;
        };
    }

    @GameTest(maxTicks = 600)
    public void whenHeBreaksHisFireGoesOutAndHeLeavesHisCrown(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        pen(test, VENTS);
        KilnKing king = king(test);
        callsNobody(test, king);
        ServerPlayer p = player(test, 2.5, 3.5);
        int[] step = {0}, told = {0};
        ServerPlayer[] who = {null};
        test.onEachTick(() -> {
            switch (step[0]) {
                case 0 -> {
                    if (king.vents().size() < 4 || out(test, VENTS) > 0) return;
                    for (int i = 0; i < 3; i++) VentBlock.putOut(level, test.absolutePos(VENTS[i]));
                    step[0] = 1;
                }
                case 1 -> {
                    if (king.part() != KilnKing.CRAZED) return;
                    step[0] = 2;
                    BiConsumer<KilnKing, ServerPlayer> before = KilnKing.broken();
                    KilnKing.broken(heard(king, before, told, who));
                    test.assertTrue(blow(level, king, p, 5000) && king.isDeadOrDying(), "a blow that fells anything left him " + king.getHealth());
                    KilnKing.broken(before);
                    test.assertTrue(told[0] == 1 && who[0] == p, "when he broke, what follows was called " + told[0] + " times, with " + who[0]);
                    // His fire goes out with him.
                    test.assertTrue(out(test, VENTS) == 4, "when he broke " + (4 - out(test, VENTS)) + " vents went on burning");
                    test.assertTrue(saved(level, king).getBooleanOr("told", false), "it is not kept that what follows his breaking was called");
                }
                case 2 -> {
                    // He leaves his crown.
                    if (!king.isRemoved() || lying(test, Bosses.KILN_CROWN) == 0) return;
                    test.assertTrue(lying(test, Bosses.KILN_CROWN) == 1 && told[0] == 1, "he left " + lying(test, Bosses.KILN_CROWN) + " crowns, and what follows was called " + told[0] + " times");
                    // One that no player ever struck: nobody is named.
                    KilnKing other = king(test);
                    other.callsIn = 100000;
                    BiConsumer<KilnKing, ServerPlayer> before = KilnKing.broken();
                    who[0] = p;
                    KilnKing.broken(heard(other, before, told, who));
                    other.kill(level);
                    KilnKing.broken(before);
                    test.assertTrue(other.isDeadOrDying() && told[0] == 2 && who[0] == null, "one that nobody struck broke, and what follows was called " + told[0] + " times, with " + who[0]);
                    // It is worn as a helmet, guards a little, does not wear out, and is nothing to those who love gold.
                    ItemStack crown = new ItemStack(Bosses.KILN_CROWN);
                    test.assertTrue(crown.get(DataComponents.EQUIPPABLE).slot() == EquipmentSlot.HEAD && !crown.isDamageableItem() && crown.getMaxStackSize() == 1 && !crown.is(ItemTags.PIGLIN_LOVED), "the crown is no helmet, or wears out");
                    p.setItemSlot(EquipmentSlot.HEAD, crown);
                    p.doTick();
                    test.assertTrue(p.getArmorValue() == Bosses.CROWN_GUARDS, "the crown guards " + p.getArmorValue());
                    clear(test, p);
                    test.succeed();
                }
                default -> {}
            }
        });
    }

    @GameTest(maxTicks = 1200)
    public void heComesForWhoeverIsInHisHallAndHisStampThrowsThoseOnTheGround(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        pen(test);
        KilnKing king = test.spawn(Bosses.KILN_KING, new Vec3(5, 2, 5));
        // This hall holds the whole pen, corners and all: he pushes whoever he walks into.
        king.setHomeTo(test.absolutePos(MIDDLE), REACH + 2);
        // He does not stamp until the test says so, and calls nobody: with no vent he is crazed at once, and whoever came would strike the player too.
        king.stampsIn = 100000;
        callsNobody(test, king);
        ServerPlayer p = Steps.survivor(test);
        p.snapTo(test.absoluteVec(new Vec3(2.5, 2, 2.5)));
        float whole = p.getHealth();
        int[] step = {0}, wait = {0};
        RuntimeException[] failed = {null};
        test.onEachTick(() -> {
            // What failed first is what the test says, not what the next tick made of it.
            if (failed[0] != null) throw failed[0];
            try {
            p.doTick();
            boolean struck = p.getLastDamageSource() != null && p.getLastDamageSource().getEntity() == king;
            test.assertTrue(test.getTick() < 1150, "stuck at step " + step[0] + ": he is at " + king.position() + " after " + king.getTarget() + ", the player at " + p.position() + " with " + p.getHealth());
            switch (step[0]) {
                case 0 -> {
                    // He walks up to the player and strikes.
                    if (!struck || p.getHealth() >= whole) return;
                    test.assertTrue(king.getTarget() == p && king.isWithinHome(king.blockPosition()), "he struck from " + king.position());
                    p.setHealth(whole);
                    // In the air nobody is thrown.
                    king.setNoAi(true);
                    p.setOnGround(false);
                    king.stampsIn = 2;
                    step[0] = 1;
                }
                case 1 -> {
                    if (!king.lifting()) return;
                    wait[0] = 0;
                    step[0] = 2;
                }
                case 2 -> {
                    // His arms are up for a second before they come down.
                    if (king.lifting()) {
                        wait[0]++;
                        p.setHealth(whole);
                        p.setOnGround(false);
                        return;
                    }
                    test.assertTrue(wait[0] >= KilnKing.LIFTS - 2 && p.getHealth() == whole, "his arms were up for " + wait[0] + " ticks, and one in the air has " + p.getHealth() + " of " + whole);
                    test.assertTrue(king.stampsIn > KilnKing.STAMPS - 5, "he stamps again in " + king.stampsIn);
                    wait[0] = 0;
                    step[0] = 3;
                }
                case 3 -> {
                    // Long enough for the game to let the player be hurt again.
                    if (++wait[0] < 30) return;
                    p.setOnGround(true);
                    p.setDeltaMovement(Vec3.ZERO);
                    king.stampsIn = 2;
                    step[0] = 4;
                }
                case 4 -> {
                    if (king.lifting()) step[0] = 5;
                }
                case 5 -> {
                    if (king.lifting()) {
                        p.setOnGround(true);
                        return;
                    }
                    // On the ground, within reach: harmed and thrown.
                    test.assertTrue(p.getHealth() < whole && p.getDeltaMovement().y > 0.3, "one on the ground has " + p.getHealth() + " of " + whole + " and is thrown " + p.getDeltaMovement() + ", last harmed by " + (p.getLastDamageSource() == null ? null : p.getLastDamageSource().getEntity()) + ", " + Math.sqrt(p.distanceToSqr(king)) + " from him");
                    clear(test, p);
                    test.succeed();
                }
                default -> {}
            }
            } catch (RuntimeException e) {
                failed[0] = e;
                throw e;
            }
        });
    }
}

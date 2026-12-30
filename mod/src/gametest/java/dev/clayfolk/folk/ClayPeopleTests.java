package dev.clayfolk.folk;

import com.mojang.serialization.JsonOps;
import dev.clayfolk.under.Baking;
import dev.clayfolk.under.Clays;
import dev.clayfolk.under.Glaze;
import dev.clayfolk.under.KilnEntity;
import io.netty.buffer.Unpooled;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Clay people of umber and of grog, and what a kiln makes of anyone. */
public class ClayPeopleTests {
    private static ItemStack craft(GameTestHelper test, int wide, ItemStack... in) {
        CraftingInput input = CraftingInput.of(wide, in.length / wide, List.of(in));
        return test.getLevel().recipeAccess().getRecipeFor(RecipeType.CRAFTING, input, test.getLevel()).map(r -> r.value().assemble(input)).orElse(ItemStack.EMPTY);
    }

    /** A ball of a clay over a block of it makes someone of that clay, with a name of their own, as it does with the clay of the world above. */
    @GameTest
    public void aPersonOfUmberOrGrogIsMadeLikeOneOfClay(GameTestHelper test) {
        ServerPlayer p = test.makeMockServerPlayerInLevel();
        ItemStack[][] ways = {{new ItemStack(Items.CLAY_BALL), new ItemStack(Items.CLAY)}, {new ItemStack(Clays.UMBER.ball), new ItemStack(Clays.UMBER.raw)}, {new ItemStack(Clays.GROG.ball), new ItemStack(Clays.GROG.raw)},
                {new ItemStack(Clays.IRONCLAY.ball), new ItemStack(Clays.IRONCLAY.raw)}, {new ItemStack(Clays.KAOLIN.ball), new ItemStack(Clays.KAOLIN.raw)}};
        for (int clay = 0; clay < ways.length; clay++) {
            ItemStack made = craft(test, 1, ways[clay]);
            test.assertTrue(made.is(FolkContent.COMPANION), "clay " + clay + " made " + made);
            made.onCraftedBy(p, 1);
            Rider r = CompanionItem.rider(made);
            test.assertTrue(r.clay() == clay && !r.baked() && r.health() == (clay == 0 ? 10 : clay == Rider.KAOLIN ? 8 : 15) && r.health() == r.most() && r.faction() == -1 && r.city() == -1, "clay " + clay + " made " + r);
        }
        test.assertTrue(craft(test, 1, new ItemStack(Clays.UMBER.ball), new ItemStack(Items.CLAY)).isEmpty(), "a ball of umber on plain clay made someone");

        // Kept as an item, sent to a client, and read from a world of before there were clays.
        Rider grog = new Rider("Dab", 3, -1, 12, true, new BlockPos(1, 2, 3), Rider.GROG, true);
        test.assertTrue(Rider.CODEC.parse(JsonOps.INSTANCE, Rider.CODEC.encodeStart(JsonOps.INSTANCE, grog).getOrThrow()).getOrThrow().equals(grog), "what they are made of is forgotten in an item");
        FriendlyByteBuf wire = new FriendlyByteBuf(Unpooled.buffer());
        Rider.STREAM_CODEC.encode(wire, grog);
        test.assertTrue(Rider.STREAM_CODEC.decode(wire).equals(grog), "what they are made of does not reach a client");
        var old = com.google.gson.JsonParser.parseString("{\"name\":\"Dab\",\"faction\":3,\"city\":-1,\"health\":7}");
        test.assertTrue(Rider.CODEC.parse(JsonOps.INSTANCE, old).getOrThrow().equals(new Rider("Dab", 3, -1, 7)), "someone from an older world is not of plain clay");
        // Staining keeps the clay, and being shaped again in another makes them whole.
        Rider umber = new Rider("Dab", -1, -1, 4).withClay(Rider.UMBER);
        Rider red = CompanionItem.rider(craft(test, 2, new ItemStack(Items.DYE.pick(DyeColor.RED)), CompanionItem.stack(umber.withHealth(9))));
        test.assertTrue(red.clay() == Rider.UMBER && red.faction() == 0 && red.health() == 9 && umber.health() == 15, "stained, someone of umber is " + red);
        test.succeed();
    }

    /** A firing bakes whoever is in the kiln. Baked, they cannot be mended with clay, stained, crowned or baked again. */
    @GameTest
    public void theKilnBakesAPersonOnceAndForGood(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = new BlockPos(1, 2, 1);
        test.setBlock(at.below(), Blocks.STONE);
        test.setBlock(at, Baking.KILN);
        KilnEntity kiln = (KilnEntity) level.getBlockEntity(test.absolutePos(at));
        Rider soft = new Rider("Dab", 2, -1, 7).withClay(Rider.UMBER).withHealth(7);
        test.assertTrue(Baking.takes(CompanionItem.stack(soft)), "a kiln does not take a clay person");
        test.assertTrue(!Baking.takes(CompanionItem.stack(soft.withHealth(0))), "a kiln takes someone who is out cold");
        kiln.setItem(KilnEntity.IN, CompanionItem.stack(soft));
        kiln.setItem(KilnEntity.FUEL, new ItemStack(Items.COAL, 8));
        for (int i = 0; i < 200; i++) kiln.tick(level, kiln.getBlockPos(), level.getBlockState(kiln.getBlockPos()));
        test.assertTrue(kiln.getItem(KilnEntity.OUT).isEmpty() && !CompanionItem.rider(kiln.getItem(KilnEntity.IN)).baked(), "someone was baked as fast as in a furnace");
        for (int i = 0; i < Baking.FIRING; i++) kiln.tick(level, kiln.getBlockPos(), level.getBlockState(kiln.getBlockPos()));
        ItemStack out = kiln.getItem(KilnEntity.OUT);
        Rider baked = CompanionItem.rider(out);
        test.assertTrue(out.is(FolkContent.COMPANION) && kiln.getItem(KilnEntity.IN).isEmpty(), "after a firing the kiln holds " + kiln.getItem(KilnEntity.IN) + " and " + out);
        test.assertTrue(baked.equals(soft.fired()) && baked.baked() && baked.clay() == Rider.UMBER && baked.health() == 7 && baked.name().equals("Dab"), "out of the kiln came " + baked);
        test.assertTrue(!Baking.takes(out), "a kiln takes someone who is baked already");

        ServerPlayer p = test.makeMockServerPlayerInLevel();
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        // Wet clay does not stick to baked clay. It does to soft clay, of whatever kind.
        p.setItemInHand(InteractionHand.MAIN_HAND, out.copy());
        p.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.CLAY_BALL, 3));
        p.getMainHandItem().use(level, p, InteractionHand.MAIN_HAND);
        test.assertTrue(CompanionItem.rider(p.getMainHandItem()).health() == 7 && p.getOffhandItem().getCount() == 3, "a ball of clay mended someone baked");
        p.setItemInHand(InteractionHand.MAIN_HAND, CompanionItem.stack(soft));
        p.getMainHandItem().use(level, p, InteractionHand.MAIN_HAND);
        p.getMainHandItem().use(level, p, InteractionHand.MAIN_HAND);
        test.assertTrue(CompanionItem.rider(p.getMainHandItem()).health() == 15 && p.getOffhandItem().getCount() == 1, "two balls of clay left someone of umber at " + CompanionItem.rider(p.getMainHandItem()).health());
        // Nothing changes them any more.
        test.assertTrue(craft(test, 2, new ItemStack(Items.DYE.pick(DyeColor.RED)), out.copy()).isEmpty(), "someone baked was stained");
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(FolkContent.CHAMPION_CLAY));
        p.setItemInHand(InteractionHand.OFF_HAND, out.copy());
        p.getMainHandItem().use(level, p, InteractionHand.MAIN_HAND);
        test.assertTrue(!CompanionItem.rider(p.getOffhandItem()).champion() && p.getMainHandItem().getCount() == 1, "someone baked was made a champion");
        // A night's rest is what there is for them, also for one who is out cold. Soft clay closes up a little every minute.
        Rider out0 = baked.withHealth(0);
        test.assertTrue(out0.rested(1200, 13_000) == out0 && out0.rested(2400, 23_999).health() == 0, "someone baked got better during the day");
        test.assertTrue(out0.rested(77, 48_000).equals(baked.whole()) && baked.whole().health() == 15 && baked.whole().baked(), "at dawn, someone baked who was out cold is " + out0.rested(77, 48_000));
        test.assertTrue(soft.rested(1200, 13_000).health() == 8 && soft.rested(1201, 0).health() == 7 && soft.whole().rested(1200, 0).health() == 15, "soft clay rests as " + soft.rested(1200, 13_000));
        p.discard();
        test.succeed();
    }

    /**
     * Ironclay hits twice as hard and walks slower. Kaolin is fast, thin until it is baked, and fights with a bow from
     * far off. A glaze goes on someone baked in two steps, dipped and then fired, once in a life, and each does its one thing.
     */
    @GameTest(maxTicks = 200)
    public void ironclayKaolinAndTheSixGlazes(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        Vec3 at = Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(2, 2, 2)));
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) test.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
        SoldierMob clay = SoldierMob.companion(level, at, new Rider("Pip", -1, -1, 10), null);
        SoldierMob iron = SoldierMob.companion(level, at, new Rider("Wedge", -1, -1, 10).withClay(Rider.IRONCLAY), null);
        SoldierMob white = SoldierMob.companion(level, at, new Rider("Glint", -1, -1, 10).withClay(Rider.KAOLIN), null);
        SoldierMob porcelain = SoldierMob.companion(level, at, new Rider("Bisque", -1, -1, 10).withClay(Rider.KAOLIN).fired(), null);
        test.assertTrue(iron.getMaxHealth() == 15 && iron.getAttributeValue(Attributes.ATTACK_DAMAGE) == 2 * clay.getAttributeValue(Attributes.ATTACK_DAMAGE)
                && iron.getAttributeValue(Attributes.MOVEMENT_SPEED) < clay.getAttributeValue(Attributes.MOVEMENT_SPEED), "someone of ironclay hits for " + iron.getAttributeValue(Attributes.ATTACK_DAMAGE));
        test.assertTrue(white.getMaxHealth() == 8 && porcelain.getMaxHealth() == 12 && porcelain.getHealth() == 12 && white.getAttributeValue(Attributes.MOVEMENT_SPEED) > clay.getAttributeValue(Attributes.MOVEMENT_SPEED)
                && white.getMainHandItem().is(Items.BOW) && iron.getMainHandItem().is(Items.STICK), "someone of kaolin has " + white.getMaxHealth() + ", baked " + porcelain.getMaxHealth() + ", and holds " + white.getMainHandItem());
        test.assertTrue(white.rider().clay() == Rider.KAOLIN && white.rider().health() == 8 && porcelain.rider().equals(new Rider("Bisque", -1, -1, 8).withClay(Rider.KAOLIN).fired()), "picked up again, porcelain is " + porcelain.rider());
        // Half hurt, someone of kaolin comes out of the kiln half hurt.
        test.assertTrue(new Rider("Nib", -1, -1, 8).withClay(Rider.KAOLIN).withHealth(4).fired().health() == 6, "kaolin at 4 of 8 was baked to " + new Rider("Nib", -1, -1, 8).withClay(Rider.KAOLIN).withHealth(4).fired().health());

        // A glaze: only on someone baked, dipped first, which does nothing, then fired on for good.
        Rider soft = new Rider("Dab", 2, -1, 10), baked = soft.fired();
        test.assertTrue(!soft.takesGlaze() && baked.takesGlaze() && baked.glazed() == null, "who takes a glaze is wrong");
        Rider dipped = baked.dipped(Glaze.COBALT);
        test.assertTrue(dipped.dippedIn() == Glaze.COBALT && dipped.glazed() == null && !dipped.takesGlaze() && dipped.fires() && !baked.fires() && soft.fires(), "dipped, they are " + dipped);
        Rider glazed = dipped.fired();
        test.assertTrue(glazed.glazed() == Glaze.COBALT && glazed.dippedIn() == null && glazed.baked() && !glazed.fires() && !glazed.takesGlaze() && glazed.health() == 10, "fired again, they are " + glazed);
        test.assertTrue(Rider.CODEC.parse(JsonOps.INSTANCE, Rider.CODEC.encodeStart(JsonOps.INSTANCE, dipped).getOrThrow()).getOrThrow().equals(dipped)
                && Rider.CODEC.parse(JsonOps.INSTANCE, Rider.CODEC.encodeStart(JsonOps.INSTANCE, glazed).getOrThrow()).getOrThrow().equals(glazed), "a glaze is forgotten in an item");
        // Dipping is done in a crafting grid, with a jar of the glaze.
        ItemStack out = craft(test, 2, CompanionItem.stack(baked), new ItemStack(Glaze.COBALT.jar()));
        test.assertTrue(out.is(FolkContent.COMPANION) && CompanionItem.rider(out).equals(dipped), "a baked one and a jar of cobalt made " + (out.isEmpty() ? "nothing" : CompanionItem.rider(out).toString()));
        test.assertTrue(craft(test, 2, CompanionItem.stack(soft), new ItemStack(Glaze.COBALT.jar())).isEmpty() && craft(test, 2, CompanionItem.stack(dipped), new ItemStack(Glaze.ASH.jar())).isEmpty()
                && craft(test, 2, CompanionItem.stack(glazed), new ItemStack(Glaze.ASH.jar())).isEmpty() && craft(test, 3, CompanionItem.stack(baked), new ItemStack(Glaze.ASH.jar()), new ItemStack(Glaze.ASH.jar())).isEmpty(),
                "someone soft, dipped or glazed was dipped, or two jars were taken");
        // The kiln takes the dipped one, and not the one who is only baked.
        ItemStack held = CompanionItem.stack(dipped);
        test.assertTrue(dev.clayfolk.under.Baking.takes(held) && !dev.clayfolk.under.Baking.takes(CompanionItem.stack(baked)) && !dev.clayfolk.under.Baking.takes(CompanionItem.stack(glazed)), "the kiln takes the wrong people");
        // Set down and picked up, the glaze and the dip are kept, and a dip does nothing.
        SoldierMob dull = SoldierMob.companion(level, at, baked.dipped(Glaze.TENMOKU), null);
        test.assertTrue(dull.glazed() == null && dull.rider().dippedIn() == Glaze.TENMOKU && !dull.fireImmune(), "someone only dipped is " + dull.rider());

        Rider base = new Rider("Coil", -1, -1, 10).fired();
        SoldierMob celadon = SoldierMob.companion(level, at, base.dipped(Glaze.CELADON).fired().withHealth(4), null);
        SoldierMob tenmoku = SoldierMob.companion(level, at, base.dipped(Glaze.TENMOKU).fired(), null);
        SoldierMob cobalt = SoldierMob.companion(level, at, base.dipped(Glaze.COBALT).fired(), null);
        SoldierMob ash = SoldierMob.companion(level, at, base.dipped(Glaze.ASH).fired(), null);
        SoldierMob crackle = SoldierMob.companion(level, at, base.dipped(Glaze.CRACKLE).fired(), null);
        SoldierMob lustre = SoldierMob.companion(level, at, base.dipped(Glaze.LUSTRE).fired(), null);
        test.assertTrue(celadon.rider().glazed() == Glaze.CELADON && lustre.rider().glazed() == Glaze.LUSTRE && lustre.rider().baked(), "set down, a glaze is lost: " + celadon.rider());
        // Tenmoku: fire is nothing to them, and what they hit burns.
        test.assertTrue(tenmoku.fireImmune() && !tenmoku.hurtServer(level, level.damageSources().onFire(), 4) && tenmoku.getHealth() == 10 && !clay.fireImmune(), "fire hurt tenmoku");
        net.minecraft.world.entity.animal.pig.Pig pig = test.spawn(net.minecraft.world.entity.EntityTypes.PIG, new BlockPos(3, 2, 3));
        tenmoku.doHurtTarget(level, pig);
        test.assertTrue(pig.isOnFire(), "what tenmoku hit does not burn");
        pig.clearFire();
        // Ash: beasts take no notice of them.
        test.assertTrue(!ash.canBeSeenAsEnemy() && clay.canBeSeenAsEnemy(), "an ash glaze hides nobody");
        // Crackle: half of a blast, and a quarter of every blow goes back to whoever dealt it.
        net.minecraft.world.entity.monster.zombie.Zombie zombie = test.spawn(net.minecraft.world.entity.EntityTypes.ZOMBIE, new BlockPos(1, 2, 3));
        zombie.setNoAi(true);
        float before = zombie.getHealth();
        crackle.hurtServer(level, level.damageSources().mobAttack(zombie), 8);
        test.assertTrue(crackle.getHealth() == 4 && before - zombie.getHealth() > 0, "a blow of 8 left crackle at " + crackle.getHealth() + " and gave back " + (before - zombie.getHealth()));
        SoldierMob blasted = SoldierMob.companion(level, at, base.dipped(Glaze.CRACKLE).fired(), null);
        blasted.hurtServer(level, level.damageSources().explosion(null, null), 8);
        test.assertTrue(blasted.getHealth() == 7, "a blast of 8 left crackle at " + blasted.getHealth());
        blasted.discard();
        // Lustre: what they strike down leaves what it leaves once more.
        net.minecraft.world.entity.animal.cow.Cow cow = test.spawn(net.minecraft.world.entity.EntityTypes.COW, new BlockPos(3, 2, 1));
        Vec3 fell = cow.position();
        cow.hurtServer(level, level.damageSources().mobAttack(lustre), 500);
        // Counted at once: later the water carries what lies there, and a zombie may take it up.
        int left = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(fell, fell).inflate(4), i -> i.getItem().is(Items.BEEF)).stream().mapToInt(i -> i.getItem().getCount()).sum();
        // A cow leaves one to three beef. Twice over, that is two at the least.
        test.assertTrue(left >= 2, "struck down by lustre, a cow left " + left);
        // Cobalt: with a foe close, a shout that stuns, and then not again for a while.
        cobalt.fight(zombie);
        int[] stage = {0};
        test.onEachTick(() -> {
            test.assertTrue(test.getTick() < 190, stage[0] == 0 ? "cobalt did not shout at a foe beside them" : "in water, celadon is at " + celadon.getHealth() + " of " + celadon.getMaxHealth() + ", wet " + celadon.isInWaterOrRain());
            if (stage[0] == 0) {
                if (!zombie.hasEffect(net.minecraft.world.effect.MobEffects.SLOWNESS)) return;
                test.assertTrue(zombie.hasEffect(net.minecraft.world.effect.MobEffects.WEAKNESS) && !clay.hasEffect(net.minecraft.world.effect.MobEffects.SLOWNESS), "the shout stunned the wrong ones");
                // Celadon: water heals them.
                test.setBlock(new BlockPos(2, 2, 2), Blocks.WATER);
                stage[0] = 1;
            } else if (stage[0] == 1) {
                // Held where the water is: the others push, and water carries.
                celadon.snapTo(at.x, at.y, at.z);
                if (celadon.getHealth() < 6) return;
                for (SoldierMob m : List.of(clay, iron, white, porcelain, dull, celadon, tenmoku, cobalt, ash, crackle, lustre)) m.discard();
                test.succeed();
            }
        });
    }

    /** Umber is sturdy, grog shrugs off blasts and falls, and whoever is baked is harder to hurt. */
    @GameTest
    public void whatTheyAreMadeOfTells(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        Vec3 at = Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(1, 2, 1)));
        test.setBlock(new BlockPos(1, 1, 1), Blocks.STONE);
        SoldierMob clay = SoldierMob.companion(level, at, new Rider("Pip", -1, -1, 10), null);
        SoldierMob umber = SoldierMob.companion(level, at, new Rider("Ewer", -1, -1, 10).withClay(Rider.UMBER), null);
        SoldierMob grog = SoldierMob.companion(level, at, new Rider("Tam", -1, -1, 10).withClay(Rider.GROG), null);
        SoldierMob baked = SoldierMob.companion(level, at, new Rider("Wick", -1, -1, 10).fired(), null);
        test.assertTrue(clay.getMaxHealth() == 10 && umber.getMaxHealth() == 15 && umber.getHealth() == 15 && grog.getMaxHealth() == 15, "someone of umber has " + umber.getHealth() + " of " + umber.getMaxHealth());
        test.assertTrue(umber.clay() == Rider.UMBER && !umber.baked() && baked.baked() && baked.clay() == Rider.CLAY, "what they are made of is lost when they are set down");
        test.assertTrue(umber.rider().equals(new Rider("Ewer", -1, -1, 10).withClay(Rider.UMBER)) && baked.rider().baked(), "picked up again, someone of umber is " + umber.rider());
        test.assertTrue(baked.getAttributeValue(Attributes.ATTACK_DAMAGE) > clay.getAttributeValue(Attributes.ATTACK_DAMAGE), "someone baked hits no harder");
        clay.hurtServer(level, level.damageSources().generic(), 4);
        baked.hurtServer(level, level.damageSources().generic(), 4);
        test.assertTrue(clay.getHealth() == 6 && baked.getHealth() == 7, "hit for 4, clay is at " + clay.getHealth() + " and baked clay at " + baked.getHealth());
        umber.hurtServer(level, level.damageSources().explosion(null, null), 8);
        grog.hurtServer(level, level.damageSources().explosion(null, null), 8);
        test.assertTrue(umber.getHealth() == 7 && grog.getHealth() == 11, "a blast of 8 left umber at " + umber.getHealth() + " and grog at " + grog.getHealth());
        // Another one, as nobody is hurt twice in a moment.
        SoldierMob faller = SoldierMob.companion(level, at, new Rider("Ochre", -1, -1, 10).withClay(Rider.GROG), null);
        faller.hurtServer(level, level.damageSources().fall(), 6);
        test.assertTrue(faller.getHealth() == 12, "a fall of 6 left grog at " + faller.getHealth());
        faller.discard();
        // Set free, they stay what they are.
        SoldierMob stray = SoldierMob.free(level, at, new Rider("Bodge", 1, -1, 10).withClay(Rider.GROG).fired());
        test.assertTrue(stray.clay() == Rider.GROG && stray.baked() && stray.rider().baked(), "set free, someone baked of grog is " + stray.rider());
        for (SoldierMob m : List.of(clay, umber, grog, baked, stray)) m.discard();
        test.succeed();
    }
}

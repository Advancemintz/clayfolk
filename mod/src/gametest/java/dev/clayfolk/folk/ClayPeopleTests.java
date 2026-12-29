package dev.clayfolk.folk;

import com.mojang.serialization.JsonOps;
import dev.clayfolk.under.Baking;
import dev.clayfolk.under.Clays;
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
        ItemStack[][] ways = {{new ItemStack(Items.CLAY_BALL), new ItemStack(Items.CLAY)}, {new ItemStack(Clays.UMBER.ball), new ItemStack(Clays.UMBER.raw)}, {new ItemStack(Clays.GROG.ball), new ItemStack(Clays.GROG.raw)}};
        for (int clay = 0; clay < ways.length; clay++) {
            ItemStack made = craft(test, 1, ways[clay]);
            test.assertTrue(made.is(FolkContent.COMPANION), "clay " + clay + " made " + made);
            made.onCraftedBy(p, 1);
            Rider r = CompanionItem.rider(made);
            test.assertTrue(r.clay() == clay && !r.baked() && r.health() == (clay == 0 ? 10 : 15) && r.health() == r.most() && r.faction() == -1 && r.city() == -1, "clay " + clay + " made " + r);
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

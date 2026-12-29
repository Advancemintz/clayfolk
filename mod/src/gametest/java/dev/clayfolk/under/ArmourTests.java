package dev.clayfolk.under;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;

/** Armour of baked tiles: as good as iron, quicker to wear, cracked to look at when worn, mended with a ball, and of grog kind to those who fall. */
public final class ArmourTests {
    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    private static final Item[] IRON = {Items.IRON_HELMET, Items.IRON_CHESTPLATE, Items.IRON_LEGGINGS, Items.IRON_BOOTS};

    /** Someone who stands still, in these pieces. */
    private static Husk wearer(GameTestHelper test, BlockPos at, Armour.Set set, int pieces) {
        test.setBlock(at.below(), Blocks.STONE);
        Husk h = test.spawnWithNoFreeWill(EntityTypes.HUSK, at);
        for (EquipmentSlot slot : SLOTS) h.setItemSlot(slot, ItemStack.EMPTY);
        for (int i = 0; i < pieces; i++) h.setItemSlot(SLOTS[i], new ItemStack(set.piece(Armour.PIECES[i])));
        return h;
    }

    private static ItemStack grid(ServerLevel level, ItemStack... in) {
        List<ItemStack> all = new ArrayList<>(List.of(in));
        while (all.size() < 9) all.add(ItemStack.EMPTY);
        CraftingInput input = CraftingInput.of(3, 3, all);
        return level.recipeAccess().getRecipeFor(RecipeType.CRAFTING, input, level).map(r -> r.value().assemble(input)).orElse(ItemStack.EMPTY);
    }

    private static ItemStack worn(Item piece, float share) {
        ItemStack s = new ItemStack(piece);
        s.setDamageValue(Math.round(s.getMaxDamage() * share));
        return s;
    }

    @GameTest
    public void clayArmourIsMadeOfTilesGuardsLikeIronAndWearsFaster(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        for (Armour.Set set : Armour.ALL) {
            ItemLike t = set.clay.tile;
            test.assertTrue(ClayTests.crafted(level, 3, t, t, t, t, null, t).is(set.piece(ArmorType.HELMET)), "five tiles make no helmet of " + set.clay.name);
            test.assertTrue(ClayTests.crafted(level, 3, t, null, t, t, t, t, t, t, t).is(set.piece(ArmorType.CHESTPLATE)), "eight tiles make no chestplate of " + set.clay.name);
            test.assertTrue(ClayTests.crafted(level, 3, t, t, t, t, null, t, t, null, t).is(set.piece(ArmorType.LEGGINGS)), "seven tiles make no leggings of " + set.clay.name);
            test.assertTrue(ClayTests.crafted(level, 3, t, null, t, t, null, t).is(set.piece(ArmorType.BOOTS)), "four tiles make no boots of " + set.clay.name);
            // Tiles that were never in a kiln make nothing.
            ItemLike raw = set.clay.rawTile;
            test.assertTrue(ClayTests.crafted(level, 3, raw, null, raw, raw, null, raw).isEmpty(), "raw tiles make boots");

            for (int i = 0; i < 4; i++) {
                ItemStack iron = new ItemStack(IRON[i]), clay = new ItemStack(set.piece(Armour.PIECES[i]));
                test.assertTrue(clay.getMaxDamage() < iron.getMaxDamage() && clay.getMaxDamage() * 2 > iron.getMaxDamage(), clay + " lasts " + clay.getMaxDamage() + ", iron " + iron.getMaxDamage());
                test.assertTrue(clay.isValidRepairItem(new ItemStack(set.clay.ball)) && !clay.isValidRepairItem(new ItemStack(Items.IRON_INGOT)), "an anvil does not mend " + clay + " with its own clay");
                test.assertTrue(clay.is(ItemTags.ARMOR_ENCHANTABLE) && clay.is(ItemTags.DURABILITY_ENCHANTABLE), clay + " cannot be enchanted like armour");
            }
            test.assertTrue(new ItemStack(set.piece(ArmorType.BOOTS)).is(ItemTags.FOOT_ARMOR) && new ItemStack(set.piece(ArmorType.HELMET)).is(ItemTags.HEAD_ARMOR), "the game does not know these for boots and a helmet");
        }
        // The same blow hurts the same through clay as through iron.
        List<Husk> inClay = new ArrayList<>();
        for (Armour.Set set : Armour.ALL) inClay.add(wearer(test, new BlockPos(1, 2, 1), set, 4));
        Husk inIron = wearer(test, new BlockPos(3, 2, 1), Armour.UMBER, 0);
        for (int i = 0; i < 4; i++) inIron.setItemSlot(SLOTS[i], new ItemStack(IRON[i]));
        test.runAfterDelay(3, () -> {
            inIron.hurtServer(level, level.damageSources().generic(), 8);
            float iron = inIron.getMaxHealth() - inIron.getHealth();
            for (Husk h : inClay) {
                test.assertTrue(h.getAttributeValue(Attributes.ARMOR) == inIron.getAttributeValue(Attributes.ARMOR) && h.getAttributeValue(Attributes.ARMOR) >= 15,
                        "clay guards " + h.getAttributeValue(Attributes.ARMOR) + ", iron " + inIron.getAttributeValue(Attributes.ARMOR));
                h.hurtServer(level, level.damageSources().generic(), 8);
                float clay = h.getMaxHealth() - h.getHealth();
                test.assertTrue(iron > 1 && Math.abs(clay - iron) < 0.01f, "a blow took " + clay + " through clay and " + iron + " through iron");
                h.discard();
            }
            inIron.discard();
            test.succeed();
        });
    }

    @GameTest(maxTicks = 100)
    public void cracksShowOnWhatIsWornAsItWears(GameTestHelper test) {
        Husk h = wearer(test, new BlockPos(1, 2, 1), Armour.UMBER, 4);
        Husk g = wearer(test, new BlockPos(3, 2, 1), Armour.GROG, 4);
        // The helmet is new, the chestplate a third worn, the leggings two thirds, the boots nearly gone.
        float[] wear = {0, 0.34f, 0.67f, 0.99f};
        String[] look = {"", "_cracked", "_crazed", "_crazed"};
        for (Husk who : new Husk[] {h, g}) for (int i = 0; i < 4; i++) who.getItemBySlot(SLOTS[i]).setDamageValue(Math.round(who.getItemBySlot(SLOTS[i]).getMaxDamage() * wear[i]));
        test.runAfterDelay(5, () -> {
            for (Husk who : new Husk[] {h, g}) {
                String clay = who == h ? "umber" : "grog";
                for (int i = 0; i < 4; i++) {
                    ItemStack piece = who.getItemBySlot(SLOTS[i]);
                    ResourceKey<?> shown = piece.get(DataComponents.EQUIPPABLE).assetId().orElseThrow();
                    test.assertTrue(shown.identifier().toString().equals("clayfolk:" + clay + look[i]), piece + " worn to " + wear[i] + " shows as " + shown.identifier());
                    test.assertTrue(ClayArmourItem.look(piece) == (i < 3 ? i : 2), "the look of " + piece + " is " + ClayArmourItem.look(piece));
                    test.assertTrue(shown.registryKey().equals(Registries.ITEM) == false, "a look is no item");
                }
                // Mended, it looks whole again.
                who.getItemBySlot(SLOTS[2]).setDamageValue(0);
            }
            test.runAfterDelay(5, () -> {
                for (Husk who : new Husk[] {h, g}) {
                    String shown = who.getItemBySlot(SLOTS[2]).get(DataComponents.EQUIPPABLE).assetId().orElseThrow().identifier().toString();
                    test.assertTrue(shown.equals(who == h ? "clayfolk:umber" : "clayfolk:grog"), "mended leggings still show as " + shown);
                }
                test.succeed();
            });
        });
    }

    @GameTest
    public void aBallOfItsOwnClayMendsAPieceInTheGrid(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        Item umber = Armour.UMBER.piece(ArmorType.CHESTPLATE), grog = Armour.GROG.piece(ArmorType.CHESTPLATE);
        ItemStack uBall = new ItemStack(Clays.UMBER.ball), gBall = new ItemStack(Clays.GROG.ball);
        int uMax = new ItemStack(umber).getMaxDamage(), gMax = new ItemStack(grog).getMaxDamage();

        // A ball of umber mends half a piece, a ball of grog a quarter.
        ItemStack out = grid(level, worn(umber, 0.75f), uBall);
        test.assertTrue(out.is(umber) && out.getDamageValue() == Math.round(uMax * 0.75f) - Math.round(uMax * 0.5f), "one ball left umber at " + out.getDamageValue() + " of " + uMax);
        out = grid(level, worn(umber, 0.75f), uBall, uBall);
        test.assertTrue(out.is(umber) && out.getDamageValue() == 0, "two balls did not make umber whole");
        out = grid(level, worn(grog, 0.75f), gBall);
        test.assertTrue(out.is(grog) && out.getDamageValue() == Math.round(gMax * 0.75f) - Math.round(gMax * 0.25f), "one ball left grog at " + out.getDamageValue() + " of " + gMax);
        out = grid(level, gBall, ItemStack.EMPTY, gBall, ItemStack.EMPTY, worn(grog, 0.75f), ItemStack.EMPTY, gBall);
        test.assertTrue(out.is(grog) && out.getDamageValue() == 0, "three balls did not make grog whole");

        // No ball is wasted, and nothing else mends.
        test.assertTrue(grid(level, worn(umber, 0.3f), uBall, uBall).isEmpty(), "a second ball was taken for nothing");
        test.assertTrue(grid(level, new ItemStack(umber), uBall).isEmpty(), "a whole piece took a ball");
        test.assertTrue(grid(level, worn(umber, 0.5f), gBall).isEmpty() && grid(level, worn(grog, 0.5f), uBall).isEmpty(), "the wrong clay mends");
        test.assertTrue(grid(level, worn(umber, 0.5f), new ItemStack(Items.CLAY_BALL)).isEmpty(), "plain clay mends");
        test.assertTrue(grid(level, worn(umber, 0.5f), uBall, new ItemStack(Items.STICK)).isEmpty(), "a stick in the grid did not matter");
        test.assertTrue(grid(level, worn(umber, 0.5f), worn(Armour.UMBER.piece(ArmorType.BOOTS), 0.5f), uBall).isEmpty(), "two pieces were mended as one");
        test.assertTrue(grid(level, worn(Items.IRON_CHESTPLATE, 0.5f), uBall).isEmpty(), "a ball mends iron");

        // The piece keeps its name and what is enchanted on it.
        ItemStack fine = worn(grog, 0.5f);
        fine.set(DataComponents.CUSTOM_NAME, Component.literal("Old Faithful"));
        fine.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.PROTECTION), 3);
        out = grid(level, fine, gBall, gBall);
        test.assertTrue(out.getDamageValue() == 0 && Component.literal("Old Faithful").equals(out.get(DataComponents.CUSTOM_NAME)) && out.getEnchantments().equals(fine.getEnchantments()) && !out.getEnchantments().isEmpty(),
                "a mended piece lost its name or its enchantment: " + out.getComponentsPatch());
        test.assertTrue(fine.getDamageValue() > 0, "mending changed the piece that went in");
        test.succeed();
    }

    @GameTest
    public void grogTakesHalfOffBlastsAndFallsAndNothingElse(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        // Umber and grog guard alike, so the difference is grog's own. Each stands in four pieces, so many of them of grog.
        String[] harms = {"blast", "fall", "blow", "fire"};
        Husk[][] all = new Husk[harms.length][5];
        for (int h = 0; h < harms.length; h++) {
            for (int pieces = 0; pieces <= 4; pieces++) {
                all[h][pieces] = wearer(test, new BlockPos(1 + h, 2, 1 + pieces), Armour.UMBER, 4);
                for (int i = 0; i < pieces; i++) all[h][pieces].setItemSlot(SLOTS[i], new ItemStack(Armour.GROG.piece(Armour.PIECES[i])));
            }
        }
        test.runAfterDelay(3, () -> {
            for (int h = 0; h < harms.length; h++) {
                float[] lost = new float[5];
                for (int pieces = 0; pieces <= 4; pieces++) {
                    Husk who = all[h][pieces];
                    switch (harms[h]) {
                        case "blast" -> who.hurtServer(level, level.damageSources().explosion(null, null), 14);
                        case "fall" -> who.causeFallDamage(15, 1, level.damageSources().fall());
                        case "blow" -> who.hurtServer(level, level.damageSources().generic(), 14);
                        default -> who.hurtServer(level, level.damageSources().lava(), 14);
                    }
                    lost[pieces] = who.getMaxHealth() - who.getHealth();
                    float want = h < 2 ? lost[0] * (1 - 0.125f * pieces) : lost[0];
                    test.assertTrue(lost[0] > 3 && lost[0] < 19 && Math.abs(lost[pieces] - want) < 0.01f, "a " + harms[h] + " took " + lost[0] + " without grog and " + lost[pieces] + " with " + pieces + " pieces of it");
                    who.discard();
                }
                test.assertTrue(h >= 2 == (lost[4] == lost[0]) && (h >= 2 || Math.abs(lost[4] * 2 - lost[0]) < 0.01f), "all four pieces and a " + harms[h] + ": " + lost[0] + " and " + lost[4]);
            }
            // A real blast, the same way off from both.
            Husk plain = wearer(test, new BlockPos(1, 2, 2), Armour.UMBER, 4), grog = wearer(test, new BlockPos(5, 2, 2), Armour.GROG, 4);
            test.runAfterDelay(3, () -> {
                var mid = test.absoluteVec(new net.minecraft.world.phys.Vec3(3.5, 2.5, 2.5));
                level.explode(null, mid.x, mid.y, mid.z, 3, Level.ExplosionInteraction.NONE);
                float a = plain.getMaxHealth() - plain.getHealth(), b = grog.getMaxHealth() - grog.getHealth();
                test.assertTrue(a > 1 && a < 19 && Math.abs(b * 2 - a) < 0.05f, "a real blast took " + a + " through umber and " + b + " through grog");
                plain.discard();
                grog.discard();
                test.succeed();
            });
        });
    }
}

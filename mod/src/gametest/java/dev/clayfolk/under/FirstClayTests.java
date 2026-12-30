package dev.clayfolk.under;

import dev.clayfolk.test.Steps;
import dev.clayfolk.under.Clays.Clay;
import dev.clayfolk.under.beast.Slipworm;
import java.util.List;
import java.util.ArrayList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/** First clay: a ball and a soft block, which only a loop of kaolin gets out, and which nothing bakes. */
public final class FirstClayTests {
    /** Breaks a block of first clay as a player in survival does, with this in the hand, and says how many balls lie there afterwards. */
    private static int balls(GameTestHelper test, ServerPlayer p, BlockPos at, ItemStack tool) {
        test.setBlock(at, Clays.FIRST.raw);
        BlockPos real = test.absolutePos(at);
        p.setItemInHand(InteractionHand.MAIN_HAND, tool.copy());
        test.assertTrue(p.gameMode.destroyBlock(real), "could not break first clay");
        int count = 0;
        for (ItemEntity e : test.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(real).inflate(1.5))) {
            if (e.getItem().is(Clays.FIRST.ball)) count += e.getItem().getCount();
            e.discard();
        }
        return count;
    }

    @GameTest
    public void firstClayIsABallAndABlockAndNothingElse(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        Clay first = Clays.FIRST;
        test.assertTrue(first.tier == 5 && first.raw == UnderContent.FIRST_CLAY && first.ball == UnderContent.FIRST_CLAY_BALL, "first clay is not the fifth clay");
        test.assertTrue(!Clays.ALL.contains(first) && Clays.of("first_clay") == first, "first clay is one of the clays that are built with, or has no name");
        test.assertTrue(first.baked == null && first.bricks == null && first.tiles == null && first.brick == null && first.tile == null && first.rawTile == null && first.loop == null && first.hard().isEmpty(),
                "something is baked or built of first clay");
        ItemStack block = ClayTests.crafted(level, 2, first.ball, first.ball, first.ball, first.ball);
        test.assertTrue(block.is(first.raw.asItem()) && block.getCount() == 1, "four balls of first clay make " + block);
        test.assertTrue(ClayTests.crafted(level, 2, first.ball, first.ball).isEmpty(), "two balls of first clay make a tile");
        test.assertTrue(new ItemStack(first.ball).getRarity() == Rarity.RARE && new ItemStack(first.raw).getRarity() == Rarity.RARE, "first clay does not show as rare");

        // Nothing bakes it: not fire beside it, not a kiln, not a furnace.
        BlockState soft = first.raw.defaultBlockState();
        test.assertTrue(Clays.baked(first.raw) == null && !soft.isRandomlyTicking(), "first clay bakes where it stands");
        for (ItemStack in : List.of(new ItemStack(first.raw), new ItemStack(first.ball))) {
            test.assertTrue(!Baking.takes(in), "a kiln takes " + in);
            test.assertTrue(level.recipeAccess().getRecipeFor(RecipeType.SMELTING, new SingleRecipeInput(in), level).isEmpty(), "a furnace takes " + in);
        }
        // A slipworm on it leaves plain clay, so that nobody farms it.
        test.assertTrue(Slipworm.leaves(soft) == Items.CLAY_BALL, "a slipworm on first clay leaves " + Slipworm.leaves(soft));
        test.assertTrue(soft.getLightEmission() > 0 && soft.isSolidRender(), "first clay gives no light, or is no whole block");
        test.succeed();
    }

    @GameTest
    public void onlyALoopOfKaolinGetsFirstClayOut(GameTestHelper test) {
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) test.setBlock(x, 1, z, Blocks.STONE);
        ServerPlayer p = Steps.survivor(test);
        BlockPos at = new BlockPos(2, 2, 2);
        p.teleportTo(test.absolutePos(at).getX() + 0.5, test.absolutePos(at).getY(), test.absolutePos(at).getZ() - 1.5);
        BlockState soft = Clays.FIRST.raw.defaultBlockState();
        for (Clay with : Clays.ALL) {
            ItemStack loop = new ItemStack(with.loop);
            boolean kaolin = with == Clays.KAOLIN;
            test.assertTrue(loop.isCorrectToolForDrops(soft) == kaolin, "a loop of " + with.name + " and a block of first clay");
            test.assertTrue(loop.getDestroySpeed(soft) >= 6, "a loop of " + with.name + " is slow in first clay");
            int got = balls(test, p, at, loop);
            test.assertTrue(got == (kaolin ? 4 : 0), "a loop of " + with.name + " got " + got + " balls out of a block of first clay");
        }
        for (ItemStack other : List.of(ItemStack.EMPTY, new ItemStack(Items.NETHERITE_SHOVEL), new ItemStack(Items.NETHERITE_PICKAXE))) {
            int got = balls(test, p, at, other);
            test.assertTrue(got == 0, other + " got " + got + " balls out of a block of first clay");
        }
        Steps.leave(p);
        test.succeed();
    }

    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    private static final Item[] DIAMOND = {Items.DIAMOND_HELMET, Items.DIAMOND_CHESTPLATE, Items.DIAMOND_LEGGINGS, Items.DIAMOND_BOOTS};
    private static final Item[] NETHERITE = {Items.NETHERITE_HELMET, Items.NETHERITE_CHESTPLATE, Items.NETHERITE_LEGGINGS, Items.NETHERITE_BOOTS};

    private static ItemStack grid(ServerLevel level, ItemStack... in) {
        List<ItemStack> all = new ArrayList<>(List.of(in));
        while (all.size() < 9) all.add(ItemStack.EMPTY);
        CraftingInput input = CraftingInput.of(3, 3, all);
        return level.recipeAccess().getRecipeFor(RecipeType.CRAFTING, input, level).map(r -> r.value().assemble(input)).orElse(ItemStack.EMPTY);
    }

    private static Husk wearer(GameTestHelper test, BlockPos at, Item[] pieces) {
        test.setBlock(at.below(), Blocks.STONE);
        Husk h = test.spawnWithNoFreeWill(EntityTypes.HUSK, at);
        for (int i = 0; i < 4; i++) h.setItemSlot(SLOTS[i], pieces == null ? ItemStack.EMPTY : new ItemStack(pieces[i]));
        return h;
    }

    @GameTest
    public void armourOfFirstClayIsWorkedOverIronclayAndGuardsJustUnderNetherite(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        Armour.Set first = Armour.FIRST;
        ItemStack ball = new ItemStack(Clays.FIRST.ball);
        test.assertTrue(!Armour.ALL.contains(first) && first.clay == Clays.FIRST && first.mendsItself && Armour.ALL.stream().noneMatch(s -> s.mendsItself), "first clay is among the armour of tiles, or another mends itself");
        Item[] mine = new Item[4];
        for (int i = 0; i < 4; i++) {
            ArmorType type = Armour.PIECES[i];
            mine[i] = first.piece(type);
            // A piece of ironclay and four balls, wherever they lie. Not three and not five, and not over another clay.
            ItemStack under = new ItemStack(Armour.IRONCLAY.piece(type));
            ItemStack made = grid(level, ball, ball, under, ball, ball);
            test.assertTrue(made.is(mine[i]) && made.getCount() == 1 && made.getDamageValue() == 0, "ironclay and four balls of first clay make " + made);
            test.assertTrue(grid(level, under, ball, ball, ball).isEmpty() && grid(level, under, ball, ball, ball, ball, ball).isEmpty(), "three or five balls make a piece");
            test.assertTrue(grid(level, new ItemStack(Armour.PORCELAIN.piece(type)), ball, ball, ball, ball).isEmpty() && grid(level, new ItemStack(DIAMOND[i]), ball, ball, ball, ball).isEmpty()
                    && grid(level, made, ball, ball, ball, ball).isEmpty(), "first clay goes over something that is not ironclay");
            // What the ironclay had on it is kept: its wear, its name, its glaze.
            ItemStack old = Glazed.glazed(under, Glaze.CELADON);
            old.setDamageValue(7);
            old.set(DataComponents.CUSTOM_NAME, Component.literal("Mine"));
            ItemStack kept = grid(level, ball, old, ball, ball, ball);
            test.assertTrue(kept.is(mine[i]) && kept.getDamageValue() == 7 && kept.getHoverName().getString().equals("Mine") && Glazed.of(kept) == Glaze.CELADON, "a worn, named, glazed piece of ironclay made " + kept + " " + kept.getComponentsPatch());

            // Between diamond and netherite in how long it lasts.
            ItemStack piece = new ItemStack(mine[i]), diamond = new ItemStack(DIAMOND[i]), netherite = new ItemStack(NETHERITE[i]);
            test.assertTrue(piece.getMaxDamage() > diamond.getMaxDamage() && piece.getMaxDamage() < netherite.getMaxDamage(), piece + " lasts " + piece.getMaxDamage());
            test.assertTrue(piece.isValidRepairItem(ball) && piece.is(ItemTags.ARMOR_ENCHANTABLE) && piece.is(ItemTags.DURABILITY_ENCHANTABLE), piece + " is not mended with its clay, or cannot be enchanted");
            // A ball mends a quarter of it in the grid, as with ironclay.
            ItemStack worn = piece.copy();
            worn.setDamageValue(piece.getMaxDamage() / 2);
            ItemStack mended = grid(level, worn, ball);
            test.assertTrue(mended.is(mine[i]) && mended.getDamageValue() == piece.getMaxDamage() / 2 - MendRecipe.mends(piece) && Math.abs(MendRecipe.mends(piece) - piece.getMaxDamage() / 4f) <= 1, "a ball mended " + worn + " to " + mended);
            // It looks cracked as it wears, as the others do.
            worn.setDamageValue(piece.getMaxDamage() * 9 / 10);
            test.assertTrue(ClayArmourItem.look(piece) == 0 && ClayArmourItem.look(worn) == 2, "a piece that is nearly gone looks whole");
            // It takes glaze as the others: dipped in a jar, and fired in a kiln.
            ItemStack dipped = grid(level, piece, new ItemStack(Glaze.TENMOKU.jar()));
            test.assertTrue(Glazed.dipped(dipped) == Glaze.TENMOKU && Baking.takes(dipped) && !Baking.takes(piece) && Glazed.of(Glazed.fire(dipped)) == Glaze.TENMOKU, "a piece of first clay does not take glaze: " + dipped);
        }
        test.assertTrue(new ItemStack(mine[0]).is(ItemTags.HEAD_ARMOR) && new ItemStack(mine[3]).is(ItemTags.FOOT_ARMOR), "the game does not know these for a helmet and boots");

        // It guards as diamond and netherite do, with a toughness between theirs. It is not heavy, and takes nothing off a push.
        Husk bare = wearer(test, new BlockPos(1, 2, 1), null), inFirst = wearer(test, new BlockPos(3, 2, 1), mine), inDiamond = wearer(test, new BlockPos(5, 2, 1), DIAMOND), inNetherite = wearer(test, new BlockPos(1, 2, 3), NETHERITE);
        test.runAfterDelay(3, () -> {
            double guards = inFirst.getAttributeValue(Attributes.ARMOR), tough = inFirst.getAttributeValue(Attributes.ARMOR_TOUGHNESS);
            test.assertTrue(guards == inDiamond.getAttributeValue(Attributes.ARMOR) && guards == inNetherite.getAttributeValue(Attributes.ARMOR) && guards == 20 + bare.getAttributeValue(Attributes.ARMOR), "first clay guards " + guards);
            test.assertTrue(tough == 10 && tough > inDiamond.getAttributeValue(Attributes.ARMOR_TOUGHNESS) && tough < inNetherite.getAttributeValue(Attributes.ARMOR_TOUGHNESS), "its toughness is " + tough);
            test.assertTrue(inFirst.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) == bare.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) && inFirst.getAttributeValue(Attributes.MOVEMENT_SPEED) == bare.getAttributeValue(Attributes.MOVEMENT_SPEED),
                    "first clay is heavy, or firm");
            // The same heavy blow: more gets through than through netherite, and less than through diamond.
            float[] took = new float[3];
            int n = 0;
            for (Husk h : List.of(inFirst, inDiamond, inNetherite)) {
                h.hurtServer(level, level.damageSources().mobAttack(bare), 18);
                took[n++] = h.getMaxHealth() - h.getHealth();
            }
            test.assertTrue(took[0] > took[2] && took[0] < took[1] && took[0] > 1, "a blow of 18 took " + took[0] + " through first clay, " + took[1] + " through diamond, " + took[2] + " through netherite");
            for (Husk h : List.of(bare, inFirst, inDiamond, inNetherite)) h.discard();
            test.succeed();
        });
    }

    /** The wear of each of the four pieces somebody has on. */
    private static int[] wear(ServerPlayer p) {
        int[] wear = new int[4];
        for (int i = 0; i < 4; i++) wear[i] = p.getItemBySlot(SLOTS[i]).getDamageValue();
        return wear;
    }

    @GameTest(maxTicks = 1000)
    public void armourOfFirstClayMendsItselfOnClayAndMudAndInSlipAndNowhereElse(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        // A row of floors to stand on. The last is stone with water over it: slip is water.
        List<Block> floors = List.of(Blocks.STONE, Blocks.CLAY, Blocks.MUD, Clays.UMBER.raw, Clays.GROG.raw, Clays.IRONCLAY.raw, Clays.KAOLIN.raw, Clays.FIRST.raw, UnderContent.SHARDS, Clays.UMBER.baked);
        for (int x = 0; x < 8; x++) for (int z = 0; z < 8; z++) test.setBlock(x, 1, z, Blocks.STONE);
        for (int i = 0; i < floors.size(); i++) test.setBlock(i % 5 + 1, 1, i / 5 * 2 + 1, floors.get(i));
        // The pool is sunk into the floor, so that the water stays where it is.
        test.setBlock(6, 1, 6, Blocks.WATER);
        for (Block b : floors) test.assertTrue(b.defaultBlockState().is(Armour.MENDS_ON) == (b != Blocks.STONE && b != UnderContent.SHARDS && b != Clays.UMBER.baked), b + " is on the wrong side of what first clay mends on");
        test.assertTrue(Blocks.WATER.defaultBlockState().is(Armour.MENDS_ON) && !Blocks.DIRT.defaultBlockState().is(Armour.MENDS_ON) && !Blocks.TERRACOTTA.defaultBlockState().is(Armour.MENDS_ON), "slip does not mend, or earth does");
        ServerPlayer p = Steps.survivor(test);
        Runnable dress = () -> {
            for (int i = 0; i < 4; i++) {
                ItemStack piece = new ItemStack(Armour.FIRST.piece(Armour.PIECES[i]));
                piece.setDamageValue(100);
                p.setItemSlot(SLOTS[i], piece);
            }
            // One in the pack, and one in the hand: only what is worn mends.
            ItemStack spare = new ItemStack(Armour.FIRST.piece(ArmorType.HELMET));
            spare.setDamageValue(100);
            p.getInventory().setItem(20, spare.copy());
            p.setItemInHand(InteractionHand.MAIN_HAND, spare);
        };
        dress.run();
        int[] step = {0}, wait = {0};
        RuntimeException[] failed = {null};
        test.onEachTick(() -> {
            // What failed first is what the test says, not what the next tick made of it.
            if (failed[0] != null) throw failed[0];
            try {
                int i = step[0];
                if (i > floors.size() + 1) return;
                if (wait[0] == 0) {
                    dress.run();
                    if (i < floors.size()) {
                        BlockPos on = new BlockPos(i % 5 + 1, 1, i / 5 * 2 + 1);
                        // Mud is lower than a whole block. The player stands on top of whatever it is.
                        double top = level.getBlockState(test.absolutePos(on)).getCollisionShape(level, test.absolutePos(on)).max(net.minecraft.core.Direction.Axis.Y);
                        p.snapTo(test.absoluteVec(new Vec3(on.getX() + 0.5, 1 + top, on.getZ() + 0.5)));
                    } else if (i == floors.size()) {
                        p.snapTo(test.absoluteVec(new Vec3(6.5, 1.1, 6.5)));
                    } else {
                        // In the air over clay, two blocks up: nothing.
                        p.snapTo(test.absoluteVec(new Vec3(2.5, 4, 1.5)));
                    }
                }
                // Somebody who is only put in a place does not know the ground under them by themselves.
                p.setOnGround(i <= floors.size());
                p.setDeltaMovement(Vec3.ZERO);
                Vec3 at = p.position();
                p.doTick();
                p.snapTo(at);
                if (++wait[0] < 60) return;
                wait[0] = 0;
                step[0]++;
                int[] wear = wear(p);
                boolean mends = i == floors.size() || i < floors.size() && floors.get(i).defaultBlockState().is(Armour.MENDS_ON);
                String where = i < floors.size() ? floors.get(i).toString() : i == floors.size() ? "slip" : "the air over clay";
                test.assertTrue(Armour.onClay(p) == mends, "on " + where + " somebody is" + (mends ? " not" : "") + " on clay");
                // A point in a second for each piece: three in sixty ticks.
                for (int w : wear) test.assertTrue(mends ? w == 97 : w == 100, "after three seconds on " + where + " the pieces have " + java.util.Arrays.toString(wear) + " wear of 100");
                test.assertTrue(p.getInventory().getItem(20).getDamageValue() == 100 && p.getMainHandItem().getDamageValue() == 100, "a piece that is not worn mended on " + where);
                if (i == 1) {
                    // A whole piece stays whole, and armour of another clay does not mend itself.
                    ItemStack whole = new ItemStack(Armour.FIRST.piece(ArmorType.BOOTS)), other = new ItemStack(Armour.IRONCLAY.piece(ArmorType.CHESTPLATE));
                    other.setDamageValue(50);
                    Armour.mend(whole, level, p, EquipmentSlot.FEET);
                    test.assertTrue(whole.getDamageValue() == 0, "a whole piece has " + whole.getDamageValue() + " wear");
                    p.setItemSlot(EquipmentSlot.CHEST, other);
                    for (int t = 0; t < 40; t++) {
                        p.doTick();
                        p.snapTo(at);
                        p.setOnGround(true);
                    }
                    test.assertTrue(p.getItemBySlot(EquipmentSlot.CHEST).getDamageValue() == 50, "ironclay mended itself on clay");
                }
                if (step[0] > floors.size() + 1) {
                    Steps.leave(p);
                    test.succeed();
                }
            } catch (RuntimeException e) {
                failed[0] = e;
                throw e;
            }
        });
    }
}

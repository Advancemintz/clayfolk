package dev.clayfolk.under;

import dev.clayfolk.test.Steps;
import dev.clayfolk.under.beast.Beasts;
import dev.clayfolk.under.beast.Crackhound;
import dev.clayfolk.under.beast.MarshHound;
import dev.clayfolk.under.boss.BottleKiln;
import dev.clayfolk.under.boss.Bosses;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.equine.Donkey;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.phys.Vec3;

/** The Wire, that does more harm to clay, and the Sponge, that takes up water and is squeezed out over what is in front. */
public final class PotterToolTests {
    private static void floor(GameTestHelper test) {
        for (int x = 0; x < 8; x++) for (int z = 0; z < 8; z++) test.setBlock(x, 1, z, Blocks.STONE);
    }

    private static ItemStack made(GameTestHelper test, int wide, int high, ItemStack... of) {
        ServerLevel level = test.getLevel();
        CraftingInput grid = CraftingInput.of(wide, high, java.util.List.of(of));
        return level.recipeAccess().getRecipeFor(RecipeType.CRAFTING, grid, level).map(r -> r.value().assemble(grid)).orElse(ItemStack.EMPTY);
    }

    @GameTest(maxTicks = 100)
    public void theWireDoesTwiceTheHarmToClay(GameTestHelper test) {
        floor(test);
        ServerLevel level = test.getLevel();
        ItemStack stick = new ItemStack(Items.STICK);
        test.assertTrue(made(test, 3, 1, stick, new ItemStack(Items.IRON_INGOT), stick).is(Tools.WIRE), "two sticks and an ingot between them make no Wire");
        // Somebody strikes two animals as like each other as can be, one of clay and one not. Neither wears armour.
        Husk h = test.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(3, 2, 3));
        h.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Tools.WIRE));
        MarshHound clay = test.spawnWithNoFreeWill(Beasts.HOUND, new BlockPos(1, 2, 1));
        Donkey flesh = test.spawnWithNoFreeWill(EntityTypes.DONKEY, new BlockPos(6, 2, 6));
        test.assertTrue(Tools.ofClay(clay) && !Tools.ofClay(flesh) && !Tools.ofClay(h), "what is of clay is told wrong");
        test.runAfterDelay(2, () -> {
            float clayHad = clay.getHealth(), fleshHad = flesh.getHealth();
            h.doHurtTarget(level, flesh);
            h.doHurtTarget(level, clay);
            float toFlesh = fleshHad - flesh.getHealth(), toClay = clayHad - clay.getHealth();
            // A husk's blow is 3, and the Wire adds 3 as a thin sword of iron.
            test.assertTrue(Math.abs(toFlesh - 6) < 0.01f, "a blow with the Wire to a donkey did " + toFlesh);
            test.assertTrue(Math.abs(toClay - toFlesh * Tools.MORE) < 0.01f, "a blow with the Wire to a marsh hound did " + toClay + ", and to a donkey " + toFlesh);
            // With an iron sword there is nothing between them.
            h.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
            clay.setHealth(clay.getMaxHealth());
        });
        test.runAfterDelay(30, () -> {
            float clayHad = clay.getHealth(), fleshHad = flesh.getHealth();
            h.doHurtTarget(level, flesh);
            h.doHurtTarget(level, clay);
            test.assertTrue(clayHad - clay.getHealth() == fleshHad - flesh.getHealth() && clayHad - clay.getHealth() > 6, "an iron sword did " + (clayHad - clay.getHealth()) + " to clay and "
                    + (fleshHad - flesh.getHealth()) + " to a donkey");
            test.succeed();
        });
    }

    @GameTest
    public void theSpongeTakesUpWaterAndWetsWhatIsBeforeYou(GameTestHelper test) {
        floor(test);
        ServerLevel level = test.getLevel();
        ItemStack wool = new ItemStack(Blocks.WOOL.white()), grey = new ItemStack(Blocks.WOOL.gray());
        test.assertTrue(made(test, 2, 2, wool, grey, wool, wool).is(Tools.SPONGE), "four blocks of wool make no Sponge");
        // A block of water in the floor, and things to wet to one side.
        BlockPos pool = new BlockPos(1, 1, 3), fire = new BlockPos(5, 2, 1), camp = new BlockPos(3, 2, 0), farFire = new BlockPos(4, 2, 7);
        test.setBlock(pool, Blocks.WATER);
        for (BlockPos f : new BlockPos[] {fire, farFire}) {
            test.setBlock(f.below(), Blocks.NETHERRACK);
            test.setBlock(f, Blocks.FIRE);
        }
        test.setBlock(camp, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, true));
        Crackhound hot = test.spawnWithNoFreeWill(Beasts.CRACKHOUND, new BlockPos(4, 2, 2)), far = test.spawnWithNoFreeWill(Beasts.CRACKHOUND, new BlockPos(1, 2, 7));
        Pig burns = test.spawnWithNoFreeWill(EntityTypes.PIG, new BlockPos(3, 2, 2));
        BottleKiln kiln = test.spawnWithNoFreeWill(Bosses.BOTTLE_KILN, new BlockPos(5, 2, 3));
        ServerPlayer p = Steps.survivor(test);
        p.snapTo(test.absoluteVec(new Vec3(1.5, 2, 1.5)));
        p.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.RESISTANCE, 2000, 4));
        ItemStack sponge = new ItemStack(Tools.SPONGE);
        p.setItemInHand(InteractionHand.MAIN_HAND, sponge);
        Vec3 ahead = test.absoluteVec(new Vec3(5.5, 3.62, 1.5)), water = test.absoluteVec(new Vec3(1.5, 1.9, 3.5));
        test.runAfterDelay(5, () -> {
            Crazing.heat(hot);
            Crazing.heat(far);
            burns.igniteForSeconds(30);
            test.assertTrue(Crazing.hot(hot) && burns.isOnFire() && kiln.lit(), "the things to wet are not hot");
            // Dry, it does nothing.
            p.lookAt(EntityAnchorArgument.Anchor.EYES, ahead);
            test.assertTrue(sponge.use(level, p, InteractionHand.MAIN_HAND) == InteractionResult.PASS && Crazing.hot(hot) && Tools.soaked(sponge) == 0, "a dry Sponge did something");
            // Used on water it takes the block up, as a bucket does.
            p.lookAt(EntityAnchorArgument.Anchor.EYES, water);
            sponge.use(level, p, InteractionHand.MAIN_HAND);
            test.assertTrue(test.getBlockState(pool).isAir() && Tools.soaked(sponge) == Tools.SQUEEZES, "from a block of water it holds " + Tools.soaked(sponge) + ", and the block is "
                    + test.getBlockState(pool));
            // Squeezed out over what is in front: the hot one is crazed, what burns is out, the kiln's fire is out. What is far off is as it was.
            p.lookAt(EntityAnchorArgument.Anchor.EYES, ahead);
            test.assertTrue(sponge.use(level, p, InteractionHand.MAIN_HAND) instanceof InteractionResult.Success, "a wet Sponge was not squeezed");
            test.assertTrue(Crazing.crazed(hot), "water from the Sponge did not craze a hot one");
            test.assertTrue(!burns.isOnFire(), "water from the Sponge left a pig burning");
            test.assertTrue(!kiln.lit(), "water from the Sponge left the Bottle Kiln's fire burning");
            test.assertTrue(test.getBlockState(fire).isAir() && !test.getBlockState(camp).getValue(CampfireBlock.LIT), "a fire or a campfire still burns");
            test.assertTrue(Crazing.hot(far) && test.getBlockState(farFire).is(Blocks.FIRE), "the water reached too far");
            test.assertTrue(Tools.soaked(sponge) == Tools.SQUEEZES - 1, "after one squeeze it holds " + Tools.soaked(sponge));
            // It holds no more than it holds, and when it is squeezed dry it is dry.
            for (int i = 1; i < Tools.SQUEEZES; i++) sponge.use(level, p, InteractionHand.MAIN_HAND);
            test.assertTrue(Tools.soaked(sponge) == 0 && !sponge.has(Tools.SOAKED), "squeezed dry, it holds " + Tools.soaked(sponge));
            test.assertTrue(sponge.use(level, p, InteractionHand.MAIN_HAND) == InteractionResult.PASS, "a Sponge squeezed dry was squeezed again");
            // Somebody else can be made to squeeze one: a companion, say. That counts whom it reached.
            Crazing.heat(far);
            p.snapTo(test.absoluteVec(new Vec3(1.5, 2, 4.5)));
            p.lookAt(EntityAnchorArgument.Anchor.EYES, far.getEyePosition());
            test.assertTrue(Tools.squeeze(level, p) == 1 && Crazing.crazed(far), "squeezed by a call, it did not craze the one in front");
            Steps.leave(p);
            test.succeed();
        });
    }
}

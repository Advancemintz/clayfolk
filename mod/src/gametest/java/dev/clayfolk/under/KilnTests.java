package dev.clayfolk.under;

import dev.clayfolk.test.Steps;
import dev.clayfolk.under.Clays.Clay;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/** The kiln: slow, fuelled, and it bakes all that is in it at once. */
public final class KilnTests {
    private static KilnEntity kiln(GameTestHelper test, BlockPos at) {
        test.setBlock(at.below(), Blocks.STONE);
        test.setBlock(at, Baking.KILN);
        return (KilnEntity) test.getLevel().getBlockEntity(test.absolutePos(at));
    }

    /** Lets this much time pass for one kiln. */
    private static void run(GameTestHelper test, KilnEntity kiln, int ticks) {
        ServerLevel level = test.getLevel();
        for (int i = 0; i < ticks; i++) kiln.tick(level, kiln.getBlockPos(), level.getBlockState(kiln.getBlockPos()));
    }

    private static boolean holds(KilnEntity kiln, int slot, ItemLike what, int count) {
        ItemStack s = kiln.getItem(slot);
        return count == 0 ? s.isEmpty() : s.is(what.asItem()) && s.getCount() == count;
    }

    /** What one firing makes of this, with fuel enough. */
    private static ItemStack fired(GameTestHelper test, KilnEntity kiln, ItemStack in) {
        kiln.clearContent();
        kiln.setItem(KilnEntity.IN, in);
        kiln.setItem(KilnEntity.FUEL, new ItemStack(Items.COAL, 8));
        run(test, kiln, Baking.FIRING + 2);
        return kiln.getItem(KilnEntity.OUT);
    }

    @GameTest
    public void aFiringIsSlowBurnsFuelAndBakesAllThatIsInTheKiln(GameTestHelper test) {
        BlockPos at = new BlockPos(1, 2, 1);
        KilnEntity kiln = kiln(test, at);
        Clay umber = Clays.UMBER;
        // Nothing happens without fuel, or with fuel and nothing to bake.
        kiln.setItem(KilnEntity.IN, new ItemStack(umber.rawTile, 16));
        run(test, kiln, 100);
        test.assertTrue(!kiln.lit() && holds(kiln, KilnEntity.IN, umber.rawTile, 16) && kiln.data.get(2) == 0, "a kiln fired without fuel");
        kiln.setItem(KilnEntity.IN, new ItemStack(Items.COBBLESTONE, 4));
        kiln.setItem(KilnEntity.FUEL, new ItemStack(Items.COAL, 3));
        run(test, kiln, 100);
        test.assertTrue(!kiln.lit() && holds(kiln, KilnEntity.FUEL, Items.COAL, 3), "a kiln burned fuel for something it does not bake");

        // Sixteen raw tiles and three pieces of coal.
        kiln.setItem(KilnEntity.IN, new ItemStack(umber.rawTile, 16));
        run(test, kiln, 1);
        BlockState lit = test.getBlockState(at);
        test.assertTrue(kiln.lit() && lit.getValue(KilnBlock.LIT) && lit.getLightEmission() == 13 && Heat.is(lit), "a kiln with fuel and tiles is not lit, gives no light or no heat");
        test.assertTrue(holds(kiln, KilnEntity.FUEL, Items.COAL, 2), "lighting it took no coal");
        // Ten seconds are enough for a furnace.
        run(test, kiln, 200);
        test.assertTrue(holds(kiln, KilnEntity.OUT, umber.tile, 0) && holds(kiln, KilnEntity.IN, umber.rawTile, 16), "a kiln was as quick as a furnace");
        run(test, kiln, Baking.FIRING - 202);
        test.assertTrue(holds(kiln, KilnEntity.OUT, umber.tile, 0), "a firing was over a tick early");
        run(test, kiln, 1);
        test.assertTrue(holds(kiln, KilnEntity.OUT, umber.tile, 16) && holds(kiln, KilnEntity.IN, umber.rawTile, 0), "after " + Baking.FIRING + " ticks the kiln holds " + kiln.getItem(KilnEntity.OUT) + " and " + kiln.getItem(KilnEntity.IN));
        // Three minutes are more than two pieces of coal last, and less than three.
        test.assertTrue(holds(kiln, KilnEntity.FUEL, Items.COAL, 0) && kiln.lit(), "a firing took other than three pieces of coal: " + kiln.getItem(KilnEntity.FUEL));
        // With nothing left to bake it burns out and lights nothing new.
        kiln.setItem(KilnEntity.FUEL, new ItemStack(Items.COAL, 2));
        run(test, kiln, 2000);
        test.assertTrue(!kiln.lit() && !test.getBlockState(at).getValue(KilnBlock.LIT) && test.getBlockState(at).getLightEmission() == 0 && !Heat.is(test.getBlockState(at)), "an empty kiln stays lit");
        test.assertTrue(holds(kiln, KilnEntity.FUEL, Items.COAL, 2), "an empty kiln burned coal");

        // A fire that goes out halfway lets the kiln cool. More fuel takes it up from where it has cooled to.
        kiln.clearContent();
        kiln.setItem(KilnEntity.IN, new ItemStack(umber.ball, 5));
        kiln.setItem(KilnEntity.FUEL, new ItemStack(Items.COAL, 1));
        run(test, kiln, 1700);
        int cooled = kiln.data.get(2);
        test.assertTrue(!kiln.lit() && cooled > 1300 && cooled < 1600, "a kiln whose fire went out stands at " + cooled);
        kiln.setItem(KilnEntity.FUEL, new ItemStack(Items.COAL, 4));
        run(test, kiln, Baking.FIRING - cooled - 1);
        test.assertTrue(holds(kiln, KilnEntity.OUT, umber.brick, 0), "a relit kiln was done early");
        run(test, kiln, 2);
        test.assertTrue(holds(kiln, KilnEntity.OUT, umber.brick, 5), "a relit kiln was not done in time");

        // No room for what would come out: no fire. Room for some: those are baked and the rest waits.
        kiln.clearContent();
        kiln.setItem(KilnEntity.IN, new ItemStack(umber.ball, 5));
        kiln.setItem(KilnEntity.FUEL, new ItemStack(Items.COAL, 4));
        kiln.setItem(KilnEntity.OUT, new ItemStack(Items.BRICK, 1));
        // The last fire may still burn, but it bakes nothing, and no new coal is lit.
        run(test, kiln, 2000);
        test.assertTrue(!kiln.lit() && kiln.data.get(2) == 0 && holds(kiln, KilnEntity.FUEL, Items.COAL, 4), "a kiln fired with no room for what comes out");
        kiln.setItem(KilnEntity.OUT, new ItemStack(umber.brick, 61));
        run(test, kiln, Baking.FIRING + 1);
        test.assertTrue(holds(kiln, KilnEntity.OUT, umber.brick, 64) && holds(kiln, KilnEntity.IN, umber.ball, 2), "a kiln with room for three baked " + kiln.getItem(KilnEntity.OUT) + " and kept " + kiln.getItem(KilnEntity.IN));

        // What it bakes: all a furnace does for clay, and what a furnace cannot.
        test.assertTrue(fired(test, kiln, new ItemStack(Items.CLAY, 3)).is(Items.TERRACOTTA) && fired(test, kiln, new ItemStack(Items.CLAY_BALL, 3)).is(Items.BRICK), "a kiln does not bake plain clay");
        ServerLevel level = test.getLevel();
        for (Clay c : Clays.ALL) {
            test.assertTrue(holds(kiln, KilnEntity.OUT, c.baked, fired(test, kiln, new ItemStack(c.raw, 64)).getCount()) && kiln.getItem(KilnEntity.OUT).getCount() == 64, "a kiln does not bake a stack of " + c.name);
            test.assertTrue(fired(test, kiln, new ItemStack(c.ball, 7)).is(c.brick), "a kiln bakes no bricks of " + c.name);
            test.assertTrue(fired(test, kiln, new ItemStack(c.rawTile, 7)).is(c.tile), "a kiln bakes no tiles of " + c.name);
            for (ItemLike in : new ItemLike[] {c.raw, c.ball, c.rawTile}) {
                test.assertTrue(Baking.takes(new ItemStack(in)), "the kiln's screen does not know " + in);
                boolean smelts = level.recipeAccess().getRecipeFor(RecipeType.SMELTING, new SingleRecipeInput(new ItemStack(in)), level).isPresent();
                test.assertTrue(smelts == (c == Clays.UMBER && in != c.rawTile), "a furnace and " + in);
            }
        }
        test.assertTrue(!Baking.takes(new ItemStack(Items.COBBLESTONE)) && !Baking.takes(ItemStack.EMPTY), "the kiln's screen takes anything");

        // Made of eight umber bricks round a furnace. Broken, it drops itself and what was in it.
        ItemLike b = umber.brick;
        test.assertTrue(ClayTests.crafted(level, 3, b, b, b, b, Items.FURNACE, b, b, b, b).is(Baking.KILN_ITEM), "eight umber bricks round a furnace make no kiln");
        kiln.clearContent();
        kiln.setItem(KilnEntity.IN, new ItemStack(umber.ball, 5));
        ServerPlayer p = Steps.survivor(test);
        p.teleportTo(test.absolutePos(at).getX() + 0.5, test.absolutePos(at).getY(), test.absolutePos(at).getZ() - 1.5);
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_PICKAXE));
        p.gameMode.destroyBlock(test.absolutePos(at));
        List<ItemEntity> lying = level.getEntitiesOfClass(ItemEntity.class, new AABB(test.absolutePos(at)).inflate(2));
        test.assertTrue(lying.stream().anyMatch(e -> e.getItem().is(Baking.KILN_ITEM)) && lying.stream().anyMatch(e -> e.getItem().is(umber.ball) && e.getItem().getCount() == 5), "a broken kiln left " + lying.stream().map(ItemEntity::getItem).toList());
        lying.forEach(ItemEntity::discard);
        Steps.leave(p);
        test.succeed();
    }

    @GameTest
    public void aKilnKeepsItsFiringWhenTheWorldIsSaved(GameTestHelper test) {
        BlockPos at = new BlockPos(1, 2, 1);
        KilnEntity kiln = kiln(test, at);
        kiln.setItem(KilnEntity.IN, new ItemStack(Clays.GROG.ball, 9));
        kiln.setItem(KilnEntity.FUEL, new ItemStack(Items.COAL, 5));
        run(test, kiln, 777);
        var saved = kiln.saveWithFullMetadata(test.getLevel().registryAccess());
        BlockEntity again = BlockEntity.loadStatic(kiln.getBlockPos(), test.getBlockState(at), saved, test.getLevel().registryAccess());
        test.assertTrue(again instanceof KilnEntity, "a saved kiln came back as " + again);
        KilnEntity k = (KilnEntity) again;
        for (int i = 0; i < 4; i++) test.assertTrue(k.data.get(i) == kiln.data.get(i) && k.data.get(i) > 0, "a kiln forgot how far it was: " + i + " is " + k.data.get(i) + " and was " + kiln.data.get(i));
        test.assertTrue(holds(k, KilnEntity.IN, Clays.GROG.ball, 9) && holds(k, KilnEntity.FUEL, Items.COAL, 4), "a kiln forgot what was in it");
        test.succeed();
    }

    /** As with a furnace: what is to be baked goes in from above, fuel from the side, and what is done comes out below. */
    @GameTest(maxTicks = 200)
    public void hoppersFillAndEmptyAKiln(GameTestHelper test) {
        BlockPos at = new BlockPos(2, 3, 2);
        test.setBlock(at, Baking.KILN);
        KilnEntity kiln = (KilnEntity) test.getLevel().getBlockEntity(test.absolutePos(at));
        // Coal is fuel too, but from above it is something to bake, and nobody bakes coal: it lies where the clay should, as in a furnace.
        test.assertTrue(kiln.getSlotsForFace(Direction.UP).length == 1 && kiln.getSlotsForFace(Direction.UP)[0] == KilnEntity.IN, "from above something else than what is to be baked");
        test.assertTrue(!kiln.canPlaceItemThroughFace(KilnEntity.FUEL, new ItemStack(Clays.UMBER.ball), Direction.NORTH) && kiln.canPlaceItemThroughFace(KilnEntity.FUEL, new ItemStack(Items.COAL), Direction.NORTH),
                "the side takes other things than fuel");
        test.assertTrue(!kiln.canPlaceItem(KilnEntity.OUT, new ItemStack(Clays.UMBER.brick)), "something can be put where baked things come out");
        test.assertTrue(!kiln.canTakeItemThroughFace(KilnEntity.FUEL, new ItemStack(Items.COAL), Direction.DOWN) && kiln.canTakeItemThroughFace(KilnEntity.FUEL, new ItemStack(Items.BUCKET), Direction.DOWN),
                "a hopper below takes the fuel, or leaves the empty bucket");

        test.setBlock(at.above(), Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.DOWN));
        test.setBlock(at.north(), Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.SOUTH));
        test.setBlock(at.below(), Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.DOWN));
        test.setBlock(at.below(2), Blocks.STONE);
        ((HopperBlockEntity) test.getLevel().getBlockEntity(test.absolutePos(at.above()))).setItem(0, new ItemStack(Clays.UMBER.rawTile, 3));
        ((HopperBlockEntity) test.getLevel().getBlockEntity(test.absolutePos(at.north()))).setItem(0, new ItemStack(Items.COAL, 2));
        kiln.setItem(KilnEntity.OUT, new ItemStack(Clays.UMBER.tile, 2));
        HopperBlockEntity below = (HopperBlockEntity) test.getLevel().getBlockEntity(test.absolutePos(at.below()));
        test.runAfterDelay(60, () -> {
            test.assertTrue(holds(kiln, KilnEntity.IN, Clays.UMBER.rawTile, 3), "the hopper above did not fill the kiln: " + kiln.getItem(KilnEntity.IN));
            // One piece is burning.
            test.assertTrue(kiln.lit() && holds(kiln, KilnEntity.FUEL, Items.COAL, 1), "the hopper at the side brought no fuel: " + kiln.getItem(KilnEntity.FUEL));
            test.assertTrue(kiln.getItem(KilnEntity.OUT).isEmpty() && below.getItem(0).is(Clays.UMBER.tile) && below.getItem(0).getCount() == 2, "the hopper below did not empty the kiln: " + below.getItem(0));
            test.assertTrue(below.getItem(1).isEmpty(), "the hopper below took something else: " + below.getItem(1));
            test.succeed();
        });
    }

    /** Something that is no recipe: a kiln asks whoever was told to it, bakes one at a time, and needs the place for baked things empty. */
    @GameTest
    public void aKilnBakesWhatAGuestBringsOneAtATime(GameTestHelper test) {
        Component mark = Component.literal("kiln test guest");
        BlockPos[] where = new BlockPos[1];
        Baking.guest(new Baking.Guest() {
            @Override
            public boolean takes(ItemStack in) {
                return in.is(Items.ARMOR_STAND) && mark.equals(in.get(DataComponents.CUSTOM_NAME));
            }

            @Override
            public ItemStack bake(ItemStack in, ServerLevel level, BlockPos pos) {
                where[0] = pos;
                ItemStack out = new ItemStack(Items.TOTEM_OF_UNDYING);
                out.set(DataComponents.CUSTOM_NAME, in.get(DataComponents.CUSTOM_NAME));
                return out;
            }
        });
        KilnEntity kiln = kiln(test, new BlockPos(1, 2, 1));
        ItemStack guest = new ItemStack(Items.ARMOR_STAND, 2), plain = new ItemStack(Items.ARMOR_STAND);
        guest.set(DataComponents.CUSTOM_NAME, mark);
        test.assertTrue(Baking.takes(guest) && !Baking.takes(plain), "the kiln's screen does not know its guest, or knows a stranger");
        kiln.setItem(KilnEntity.IN, plain);
        kiln.setItem(KilnEntity.FUEL, new ItemStack(Items.COAL, 16));
        run(test, kiln, 50);
        test.assertTrue(!kiln.lit(), "a kiln lit a fire for a stranger");
        kiln.setItem(KilnEntity.IN, guest);
        run(test, kiln, Baking.FIRING - 1);
        test.assertTrue(kiln.lit() && kiln.getItem(KilnEntity.OUT).isEmpty() && where[0] == null, "a guest was done early");
        run(test, kiln, 1);
        ItemStack out = kiln.getItem(KilnEntity.OUT);
        test.assertTrue(out.is(Items.TOTEM_OF_UNDYING) && out.getCount() == 1 && mark.equals(out.get(DataComponents.CUSTOM_NAME)), "a guest came out as " + out);
        test.assertTrue(kiln.getBlockPos().equals(where[0]), "the guest was not told which kiln");
        test.assertTrue(kiln.getItem(KilnEntity.IN).getCount() == 1, "both went in at once");
        // The second waits until the first is taken out.
        int coal = kiln.getItem(KilnEntity.FUEL).getCount();
        run(test, kiln, Baking.FIRING + 2000);
        test.assertTrue(kiln.getItem(KilnEntity.IN).getCount() == 1 && kiln.getItem(KilnEntity.FUEL).getCount() == coal, "the second did not wait");
        kiln.setItem(KilnEntity.OUT, ItemStack.EMPTY);
        run(test, kiln, Baking.FIRING + 1);
        test.assertTrue(kiln.getItem(KilnEntity.IN).isEmpty() && kiln.getItem(KilnEntity.OUT).is(Items.TOTEM_OF_UNDYING), "the second was not baked");
        test.succeed();
    }

    /** Shift and a click send a thing where it belongs. */
    @GameTest
    public void theScreenSortsWhatIsPutIn(GameTestHelper test) {
        KilnEntity kiln = kiln(test, new BlockPos(1, 2, 1));
        ServerPlayer p = Steps.survivor(test);
        p.getInventory().setItem(9, new ItemStack(Clays.KAOLIN.rawTile, 4));
        p.getInventory().setItem(10, new ItemStack(Items.CHARCOAL, 4));
        p.getInventory().setItem(11, new ItemStack(Items.COBBLESTONE, 4));
        kiln.setItem(KilnEntity.OUT, new ItemStack(Clays.KAOLIN.tile, 2));
        KilnMenu menu = new KilnMenu(1, p.getInventory(), kiln, kiln.data);
        // The pack's own rows come after the kiln's three places, in the order of the pack.
        menu.quickMoveStack(p, 3);
        menu.quickMoveStack(p, 4);
        menu.quickMoveStack(p, 5);
        menu.quickMoveStack(p, KilnEntity.OUT);
        test.assertTrue(holds(kiln, KilnEntity.IN, Clays.KAOLIN.rawTile, 4) && holds(kiln, KilnEntity.FUEL, Items.CHARCOAL, 4), "the kiln holds " + kiln.getItem(KilnEntity.IN) + " and " + kiln.getItem(KilnEntity.FUEL));
        test.assertTrue(p.getInventory().countItem(Items.COBBLESTONE) == 4 && p.getInventory().getItem(11).isEmpty(), "cobblestone did not go to the belt");
        test.assertTrue(p.getInventory().countItem(Clays.KAOLIN.tile.asItem()) == 2 && kiln.getItem(KilnEntity.OUT).isEmpty(), "what was baked did not go to the pack");
        test.assertTrue(!menu.getSlot(KilnEntity.OUT).mayPlace(new ItemStack(Clays.KAOLIN.tile)) && !menu.getSlot(KilnEntity.FUEL).mayPlace(new ItemStack(Items.COBBLESTONE)), "the wrong things can be put in");
        test.assertTrue(!menu.lit() && menu.fired() == 0, "an unlit kiln shows a fire");
        run(test, kiln, 900);
        test.assertTrue(menu.lit() && Math.abs(menu.fired() - 0.25f) < 0.01f && menu.secondsLeft() == 135 && menu.fuelLeft() > 0.4f && menu.fuelLeft() < 0.5f, "the screen shows " + menu.fired() + ", " + menu.secondsLeft() + " s, fuel " + menu.fuelLeft());
        Steps.leave(p);
        test.succeed();
    }
}

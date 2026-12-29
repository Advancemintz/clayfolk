package dev.clayfolk.under;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CookingFuel;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.level.storage.loot.providers.number.ints.ResolvableInt;

/**
 * What is in a kiln and how far its firing is. A firing takes minutes and burns fuel all the while, and at its end
 * everything that lies in the kiln is baked at once. Hoppers fill and empty it as they do a furnace: what is to be
 * baked from above, fuel from the side, and what is done out below.
 */
public final class KilnEntity extends BaseContainerBlockEntity implements WorldlyContainer {
    public static final int IN = 0, FUEL = 1, OUT = 2;
    private static final int[] FROM_ABOVE = {IN}, FROM_BELOW = {OUT, FUEL}, FROM_THE_SIDE = {FUEL};

    private NonNullList<ItemStack> items = NonNullList.withSize(3, ItemStack.EMPTY);
    /** Ticks the fire still burns, and how long the piece of fuel it burns lasts in all. */
    private int burning, burns;
    /** Ticks of this firing that are done, and how many it takes. */
    private int fired, firing = Baking.FIRING;
    private final RecipeManager.CachedCheck<SingleRecipeInput, BakingRecipe> recipes = RecipeManager.createCheck(Baking.TYPE);
    /** For the screen, in a furnace's order. */
    final ContainerData data = new ContainerData() {
        @Override
        public int get(int i) {
            return switch (i) {
                case 0 -> burning;
                case 1 -> burns;
                case 2 -> fired;
                default -> firing;
            };
        }

        @Override
        public void set(int i, int value) {
            switch (i) {
                case 0 -> burning = value;
                case 1 -> burns = value;
                case 2 -> fired = value;
                default -> firing = value;
            }
        }

        @Override
        public int getCount() {
            return 4;
        }
    };

    public KilnEntity(BlockPos pos, BlockState state) {
        super(Baking.KILN_ENTITY, pos, state);
    }

    /** What one firing makes of what lies in the kiln and how long it takes, or null if the kiln has no use for it. */
    private Load load(ServerLevel level) {
        ItemStack in = items.get(IN);
        if (in.isEmpty()) return null;
        Baking.Guest guest = Baking.guestFor(in);
        if (guest != null) return new Load(guest, null, Baking.FIRING);
        SingleRecipeInput input = new SingleRecipeInput(in);
        return recipes.getRecipeFor(input, level).map(r -> new Load(null, r.value().assemble(input), r.value().cookingTime())).orElse(null);
    }

    private record Load(Baking.Guest guest, ItemStack each, int time) {}

    /** How many of what lies in the kiln the place for baked things has room for. A guest goes in alone and needs it empty. */
    private int room(Load load) {
        ItemStack in = items.get(IN), out = items.get(OUT);
        if (load.guest != null) return out.isEmpty() ? 1 : 0;
        if (load.each.isEmpty()) return 0;
        if (!out.isEmpty() && !ItemStack.isSameItemSameComponents(out, load.each)) return 0;
        int free = Math.min(getMaxStackSize(), load.each.getMaxStackSize()) - out.getCount();
        return Math.min(in.getCount(), free / load.each.getCount());
    }

    public void tick(ServerLevel level, BlockPos pos, BlockState state) {
        boolean was = burning > 0, changed = false;
        if (burning > 0) burning--;
        Load load = load(level);
        int room = load == null ? 0 : room(load);
        if (room > 0) {
            if (firing != load.time) {
                firing = load.time;
                changed = true;
            }
            if (burning == 0) changed |= stoke(level, pos);
            if (burning > 0 && ++fired >= firing) {
                bake(level, pos, load, room);
                fired = 0;
                changed = true;
            }
        } else if (load == null || burning == 0) {
            // Nothing to bake. A firing that stood still for want of room goes on once there is room.
            changed |= fired > 0;
            fired = 0;
        }
        // A fire that went out halfway lets the kiln cool, twice as fast as it heated.
        if (room > 0 && burning == 0 && fired > 0) fired = Math.max(0, fired - 2);
        if (was != burning > 0) {
            changed = true;
            state = state.setValue(KilnBlock.LIT, burning > 0);
            level.setBlockAndUpdate(pos, state);
        }
        if (changed) setChanged(level, pos, state);
    }

    /** Lights the next piece of fuel, if there is one. */
    private boolean stoke(ServerLevel level, BlockPos pos) {
        ItemStack fuel = items.get(FUEL);
        if (fuel.isEmpty()) return false;
        int time = ResolvableInt.getFromItem(fuel, DataComponents.COOKING_FUEL, CookingFuel::burnTime, getLootContext(level), 0);
        if (time <= 0) return false;
        burning = burns = time;
        ItemStackTemplate left = fuel.getItem().getCraftingRemainder();
        fuel.shrink(1);
        if (left != null) {
            if (fuel.isEmpty()) items.set(FUEL, left.create());
            else Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), left.create());
        }
        return true;
    }

    private void bake(ServerLevel level, BlockPos pos, Load load, int many) {
        ItemStack in = items.get(IN);
        if (load.guest != null) {
            ItemStack baked = load.guest.bake(in.copyWithCount(1), level, pos);
            if (baked.isEmpty()) return;
            items.set(OUT, baked);
            in.shrink(1);
            return;
        }
        ItemStack out = items.get(OUT);
        if (out.isEmpty()) items.set(OUT, load.each.copyWithCount(load.each.getCount() * many));
        else out.grow(load.each.getCount() * many);
        in.shrink(many);
    }

    public boolean lit() {
        return burning > 0;
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        items = NonNullList.withSize(getContainerSize(), ItemStack.EMPTY);
        ContainerHelper.loadAllItems(in, items);
        burning = in.getIntOr("burning", 0);
        burns = in.getIntOr("burns", 0);
        fired = in.getIntOr("fired", 0);
        firing = in.getIntOr("firing", Baking.FIRING);
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        ContainerHelper.saveAllItems(out, items);
        out.putInt("burning", burning);
        out.putInt("burns", burns);
        out.putInt("fired", fired);
        out.putInt("firing", firing);
    }

    @Override
    protected Component getDefaultName() {
        return Component.translatable("container.clayfolk.kiln");
    }

    @Override
    protected AbstractContainerMenu createMenu(int id, Inventory inventory) {
        return new KilnMenu(id, inventory, this, data);
    }

    @Override
    public int getContainerSize() {
        return items.size();
    }

    @Override
    protected NonNullList<ItemStack> getItems() {
        return items;
    }

    @Override
    protected void setItems(NonNullList<ItemStack> items) {
        this.items = items;
    }

    /** Putting something else in starts the firing again. */
    @Override
    public void setItem(int slot, ItemStack stack) {
        boolean same = !stack.isEmpty() && ItemStack.isSameItemSameComponents(items.get(slot), stack);
        items.set(slot, stack);
        stack.limitSize(getMaxStackSize(stack));
        if (slot == IN && !same) {
            fired = 0;
            setChanged();
        }
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        if (slot == OUT) return false;
        if (slot == IN) return true;
        return stack.has(DataComponents.COOKING_FUEL) || stack.is(Items.BUCKET) && !items.get(FUEL).is(Items.BUCKET);
    }

    @Override
    public int[] getSlotsForFace(Direction side) {
        return side == Direction.DOWN ? FROM_BELOW : side == Direction.UP ? FROM_ABOVE : FROM_THE_SIDE;
    }

    @Override
    public boolean canPlaceItemThroughFace(int slot, ItemStack stack, Direction side) {
        return canPlaceItem(slot, stack);
    }

    /** Out below comes what is baked, and an empty bucket that held the fuel. */
    @Override
    public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction side) {
        return side != Direction.DOWN || slot != FUEL || stack.is(Items.BUCKET);
    }
}

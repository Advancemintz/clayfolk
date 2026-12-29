package dev.clayfolk.under;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** A kiln as a player sees it when they open it: laid out like a furnace. */
public final class KilnMenu extends AbstractContainerMenu {
    private final Container kiln;
    private final ContainerData data;

    /** In the player's own game, where the kiln itself is not. */
    public KilnMenu(int id, Inventory inventory) {
        this(id, inventory, new SimpleContainer(3), new SimpleContainerData(4));
    }

    public KilnMenu(int id, Inventory inventory, Container kiln, ContainerData data) {
        super(Baking.MENU, id);
        checkContainerSize(kiln, 3);
        checkContainerDataCount(data, 4);
        this.kiln = kiln;
        this.data = data;
        addSlot(new Slot(kiln, KilnEntity.IN, 56, 17, Slot.Section.INPUT));
        addSlot(new Slot(kiln, KilnEntity.FUEL, 56, 53, Slot.Section.FUEL) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return fuel(stack) || stack.is(Items.BUCKET);
            }

            @Override
            public int getMaxStackSize(ItemStack stack) {
                return stack.is(Items.BUCKET) ? 1 : super.getMaxStackSize(stack);
            }
        });
        addSlot(new Slot(kiln, KilnEntity.OUT, 116, 35, Slot.Section.RESULT) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return false;
            }
        });
        addStandardInventorySlots(inventory, 8, 84);
        addDataSlots(data);
    }

    private static boolean fuel(ItemStack stack) {
        return stack.has(DataComponents.COOKING_FUEL);
    }

    @Override
    public boolean stillValid(Player player) {
        return kiln.stillValid(player);
    }

    /** With shift held: out of the kiln into the pack, and from the pack to where a thing belongs. */
    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (slot == null || !slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem(), before = stack.copy();
        if (index < 3) {
            if (!moveItemStackTo(stack, 3, 39, index == KilnEntity.OUT)) return ItemStack.EMPTY;
        } else if (Baking.takes(stack)) {
            if (!moveItemStackTo(stack, KilnEntity.IN, KilnEntity.IN + 1, false)) return ItemStack.EMPTY;
        } else if (fuel(stack)) {
            if (!moveItemStackTo(stack, KilnEntity.FUEL, KilnEntity.FUEL + 1, false)) return ItemStack.EMPTY;
        } else if (index < 30) {
            if (!moveItemStackTo(stack, 30, 39, false)) return ItemStack.EMPTY;
        } else if (!moveItemStackTo(stack, 3, 30, false)) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        if (stack.getCount() == before.getCount()) return ItemStack.EMPTY;
        slot.onTake(player, stack);
        return before;
    }

    /** How far the firing is, from 0 to 1. */
    public float fired() {
        int done = data.get(2), all = data.get(3);
        return all == 0 || done == 0 ? 0 : Math.clamp((float) done / all, 0, 1);
    }

    /** How much of the piece of fuel that burns is left, from 0 to 1. */
    public float fuelLeft() {
        int all = data.get(1);
        return Math.clamp((float) data.get(0) / (all == 0 ? 200 : all), 0, 1);
    }

    public boolean lit() {
        return data.get(0) > 0;
    }

    /** Seconds until the firing is done, if the fire keeps burning. */
    public int secondsLeft() {
        return Math.max(0, data.get(3) - data.get(2) + 19) / 20;
    }
}

package dev.clayfolk.city;

import dev.clayfolk.folk.FolkContent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Tools of fired clay, in the order of {@code Tool} in clay-core. */
public enum Tool {
    SHOVEL(FolkContent.CLAY_SHOVEL), POT(FolkContent.CLAY_POT), TROWEL(FolkContent.CLAY_TROWEL);

    public final Item item;

    Tool(Item item) {
        this.item = item;
    }

    String id() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    /** What the item is, or null. */
    static Tool of(ItemStack stack) {
        for (Tool t : values()) if (stack.is(t.item)) return t;
        return null;
    }

    /** As the core tells what someone holds, where 0 is nothing. */
    static Tool held(int n) {
        return n > 0 && n <= values().length ? values()[n - 1] : null;
    }
}

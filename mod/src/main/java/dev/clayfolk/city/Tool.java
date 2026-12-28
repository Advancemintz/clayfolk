package dev.clayfolk.city;

import dev.clayfolk.folk.FolkContent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Their tools, in the order of {@code Tool} in clay-core. The items here are those of fired clay, and {@link Fine} has the better ones. */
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

    /** As the core tells what someone holds, where 0 is nothing. Whatever it is made of. */
    static Tool held(int n) {
        return n > 0 && n <= values().length ? values()[n - 1] : Fine.kind(n);
    }
}

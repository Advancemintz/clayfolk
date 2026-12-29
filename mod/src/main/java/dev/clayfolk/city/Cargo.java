package dev.clayfolk.city;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** What travellers carry between them, counted as the core does. */
public record Cargo(Good good, int count) {
    public static final Cargo NONE = new Cargo(Good.CLAY, 0);

    /** The order of Good in clay-core. {@code each} of them make one {@code item}. */
    public enum Good {
        CLAY(Items.CLAY, 64), STONE(Items.COBBLESTONE, 64), WOOD(Items.OAK_LOG, 64), GUNPOWDER(Items.GUNPOWDER, 1), GLOWSTONE(Items.GLOWSTONE, 1),
        BOOKS(Items.BOOK, 1), GOLD(Items.GOLD_INGOT, 1), COPPER(Items.COPPER_INGOT, 1), UMBER(dev.clayfolk.under.UnderContent.UMBER_BALL, 1);

        public final Item item;
        final int each;

        Good(Item item, int each) {
            this.item = item;
            this.each = each;
        }

        static Good of(String name) {
            return valueOf(name.toUpperCase(java.util.Locale.ROOT));
        }
    }

    boolean empty() {
        return count <= 0;
    }

    /** What one of {@code people} drops, as the core works it out. */
    Cargo part(int people) {
        return new Cargo(good, (count + people - 1) / Math.max(1, people));
    }

    /** For someone to pick up. Loose clay comes in balls, and less than a block of anything else is lost. */
    List<ItemStack> items() {
        List<ItemStack> out = new ArrayList<>();
        for (int n = count / good.each; n > 0; n -= 64) out.add(new ItemStack(good.item, Math.min(n, 64)));
        int balls = good == Good.CLAY ? count % good.each / 16 : 0;
        if (balls > 0) out.add(new ItemStack(Items.CLAY_BALL, balls));
        return out;
    }

    /** Such as "8 stone", in blocks where there are blocks. */
    Component text() {
        return Component.translatable("good.clayfolk." + good.name().toLowerCase(java.util.Locale.ROOT), Math.max(1, count / good.each));
    }
}

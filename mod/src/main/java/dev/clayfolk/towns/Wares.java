package dev.clayfolk.towns;

import dev.clayfolk.under.UnderContent;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * What the Soft lay out on the mats of their stalls. They have clay of every kind and nothing that grows in the sun,
 * so they sell the one for the other. Which goods a town has goes by the style of its faction, as above.
 */
public final class Wares {
    public record Swap(ItemStack give, ItemStack want) {}

    private static final List<List<Swap>> SOFT = new ArrayList<>();

    static {
        for (int i = 0; i < 4; i++) SOFT.add(new ArrayList<>());
        add(0, UnderContent.UMBER_BALL, 4, Items.CLAY_BALL, 8);
        add(0, UnderContent.UMBER_BRICK, 4, Items.BREAD, 1);
        add(0, Items.DECORATED_POT, 1, Items.STICK, 8);
        add(1, UnderContent.UMBER_BALL, 3, Items.POPPY, 1);
        add(1, UnderContent.STREAKED_CLAY_ITEM, 4, Items.SUGAR, 2);
        add(1, Items.LANTERN, 1, Items.COAL, 2);
        add(2, UnderContent.UMBER_BALL, 4, Items.WHEAT, 3);
        add(2, Items.MUD_BRICKS, 8, Items.STRING, 2);
        add(2, Items.BRICK, 8, Items.APPLE, 1);
        add(3, UnderContent.UMBER_BALL, 6, Items.HONEY_BOTTLE, 1);
        add(3, Items.FLOWER_POT, 2, Items.DANDELION, 1);
        // What only a potter with a kiln can make: a loop to dig grog with, and tiles.
        for (int style = 0; style < 4; style++) add(style, dev.clayfolk.under.Clays.UMBER.loop, 1, Items.CLAY_BALL, 12);
        add(0, dev.clayfolk.under.Clays.UMBER.tile, 8, Items.CARROT, 2);
        add(2, dev.clayfolk.under.Clays.UMBER.tile, 8, Items.OAK_SAPLING, 1);
        add(3, UnderContent.UMBER_BRICK, 6, Items.WOOL.pick(net.minecraft.world.item.DyeColor.WHITE), 1);
    }

    private Wares() {}

    /** More for the stalls of factions of one style. Later clays and tools are added to the list this way. */
    public static void add(int style, Item give, int giveCount, Item want, int wantCount) {
        SOFT.get(style & 3).add(new Swap(new ItemStack(give, giveCount), new ItemStack(want, wantCount)));
    }

    static List<Swap> of(int style) {
        return SOFT.get(style & 3);
    }

    static Swap pick(int style, RandomSource random) {
        List<Swap> all = of(style);
        return all.get(random.nextInt(all.size()));
    }
}

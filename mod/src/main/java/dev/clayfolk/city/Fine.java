package dev.clayfolk.city;

import dev.clayfolk.folk.FolkContent;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** What their tiny tools can be made of, in the order of the grades in clay-core. */
public enum Fine {
    CLAY(Items.CLAY_BALL), FLINT(Items.FLINT), COPPER(Items.RAW_COPPER), IRON(Items.RAW_IRON);

    /** The core counts on from here for flint, copper and iron, after the crews that carry something big. */
    private static final int HELD = 16;
    /** The core's numbers for someone in the mine and for the smith, who makes a pick or, below that, each {@link Tool}. */
    static final int DOWN = -11, SMITH = -12, FIRE = -16;
    /** As the grade of what a miner brings up. */
    private static final int CRYSTAL = 4;

    /** As it comes out of the ground. */
    public final Item ore;
    /** Null for clay. */
    public final Item pick;
    private final Map<Tool, Item> tools = new EnumMap<>(Tool.class);

    Fine(Item ore) {
        this.ore = ore;
        pick = FolkContent.TINY.get(id() + "_pick");
        for (Tool t : Tool.values()) {
            Item i = ordinal() == 0 ? t.item : FolkContent.TINY.get(id() + "_" + t.id());
            if (i != null) tools.put(t, i);
        }
    }

    String id() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    /** Null if nobody can make one, as with a pot of flint. */
    public Item item(Tool t) {
        return tools.get(t);
    }

    static Fine at(int grade) {
        return values()[Math.clamp(grade, 0, 3)];
    }

    /** What the tool in someone's hand is made of, by {@link Soldier#tool}. */
    public static Fine held(int tool) {
        return tool < HELD ? CLAY : at((tool - HELD) / Tool.values().length + 1);
    }

    /** Which kind of tool that is, or null. */
    static Tool kind(int tool) {
        return tool < HELD || tool >= HELD + 9 ? null : Tool.values()[(tool - HELD) % Tool.values().length];
    }

    /** For {@link Soldier#tool}, as the core has it. */
    int number(Tool t) {
        return this == CLAY ? t.ordinal() + 1 : HELD + (ordinal() - 1) * Tool.values().length + t.ordinal();
    }

    /** What the item is made of, or null if it is no tool of theirs. */
    static Fine of(ItemStack stack) {
        for (Fine f : values()) for (Item i : f.tools.values()) if (stack.is(i)) return f;
        return null;
    }

    private static boolean smith(Soldier s) {
        return s.job() == Soldier.BUILD && s.target() <= SMITH && s.target() >= SMITH - Tool.values().length;
    }

    /** What a miner, a smith or anyone else has in hand, if it is a tool or ore. */
    public static Item shown(Scene.Carry c, Soldier s) {
        boolean down = s.job() == Soldier.BUILD && s.target() == DOWN;
        Fine f = smith(s) ? at(s.load()) : held(s.tool());
        return switch (c) {
            case SHOVEL -> f.item(Tool.SHOVEL);
            case TROWEL -> f.item(Tool.TROWEL);
            case POT, FULL_POT -> f.tools.getOrDefault(Tool.POT, Tool.POT.item);
            case PICK -> down ? s.load() < 10 ? Items.STICK : at(s.load() / 10).pick : f.pick;
            case ORE -> s.target() == FIRE || down && s.load() % 10 == CRYSTAL ? Items.AMETHYST_SHARD : at(down ? s.load() % 10 : s.load()).ore;
            default -> null;
        };
    }
}

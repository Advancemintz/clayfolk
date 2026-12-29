package dev.clayfolk.under;

import java.util.function.Consumer;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import org.jspecify.annotations.Nullable;

/**
 * The six glazes. Something baked can be dipped in one and fired again, and has that glaze's one power for good.
 * Each is kept in a jar: {@link #jar} is the jar of a glaze, and {@link #of(ItemStack)} the glaze of a jar.
 *
 * <p>Their order is kept in saves, as {@link #number}: add new ones at the end only.
 */
public enum Glaze {
    /** Pale green. Water heals instead of harms. */
    CELADON("celadon", 0xA9C9A4),
    /** Black-brown. Burns what it hits, and fire does nothing to it. */
    TENMOKU("tenmoku", 0x3A2416),
    /** Deep blue. A shout that stuns. */
    COBALT("cobalt", 0x1F3F9E),
    /** Grey-green. Beasts take no notice of it. */
    ASH("ash", 0x8A9478),
    /** White with fine cracks. Half the harm from blasts, and some goes back. */
    CRACKLE("crackle", 0xECE6D6),
    /** A gold sheen. Better trades and more loot. */
    LUSTRE("lustre", 0xD9A93A);

    /** A jar of one glaze. It says what the glaze does. */
    private static final class Jar extends Item {
        private final String key;

        Jar(String key, Properties properties) {
            super(properties);
            this.key = key;
        }

        @Override
        @SuppressWarnings("deprecation")
        public void appendHoverText(ItemStack jar, TooltipContext context, TooltipDisplay display, Consumer<Component> lines, TooltipFlag flag) {
            lines.accept(Component.translatable("item.clayfolk.glaze_jar." + key).withStyle(ChatFormatting.BLUE));
            lines.accept(Component.translatable("item.clayfolk.glaze_jar.use").withStyle(ChatFormatting.GRAY));
        }
    }

    /** Its name in ids and in the names of texts. */
    public final String key;
    /** Its colour, as red, green and blue. */
    public final int color;
    private final Item jar;

    Glaze(String key, int color) {
        this.key = key;
        this.color = color;
        jar = UnderContent.item(key + "_glaze_jar", p -> new Jar(key, p), new Item.Properties().stacksTo(16));
    }

    /** What is saved for it: 1 and up. 0 is no glaze. */
    public int number() {
        return ordinal() + 1;
    }

    /** The glaze of a saved number, or null for 0 and for a number nobody knows. */
    public static @Nullable Glaze of(int number) {
        return number >= 1 && number <= values().length ? values()[number - 1] : null;
    }

    /** The jar this glaze is kept in. */
    public Item jar() {
        return jar;
    }

    /** The glaze that is in this jar, or null for anything that is no jar of glaze. */
    public static @Nullable Glaze of(ItemStack jar) {
        if (jar.isEmpty()) return null;
        for (Glaze g : values()) if (jar.is(g.jar)) return g;
        return null;
    }

    /** Loads this class, which registers the jars, and puts them where those who play without rules find them. */
    static void register() {
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(out -> {
            for (Glaze g : values()) out.accept(g.jar);
        });
    }
}

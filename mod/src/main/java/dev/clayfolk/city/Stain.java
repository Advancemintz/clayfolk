package dev.clayfolk.city;

import java.util.List;
import net.minecraft.world.item.DyeColor;

/** The dye each faction stains its clay with, in the order of balance.toml. Everything of theirs has this colour. */
public final class Stain {
    /** The first four are the factions there have always been. */
    public static final List<DyeColor> DYES = List.of(DyeColor.RED, DyeColor.ORANGE, DyeColor.BROWN, DyeColor.WHITE, DyeColor.MAGENTA, DyeColor.LIGHT_BLUE,
            DyeColor.YELLOW, DyeColor.LIME, DyeColor.PINK, DyeColor.GRAY, DyeColor.LIGHT_GRAY, DyeColor.CYAN, DyeColor.PURPLE, DyeColor.BLUE, DyeColor.GREEN, DyeColor.BLACK);
    /** Plain clay, for strays. */
    public static final int CLAY = 0xA1A6B3;
    /** Percent of the dye that shows. The rest is still clay. */
    private static final int STRENGTH = 84;

    private Stain() {}

    /** Null for strays, whose clay is plain. */
    public static DyeColor dye(int faction) {
        return faction < 0 ? null : DYES.get(faction % DYES.size());
    }

    /** What clay looks like once this faction has stained it. */
    public static int color(int faction) {
        if (faction < 0) return CLAY;
        int dye = switch (dye(faction)) {
            case RED -> 0xB02E26;
            case ORANGE -> 0xF08020;
            case BROWN -> 0x7D4E2D;
            case WHITE -> 0xFFFFFA;
            case MAGENTA -> 0xC74EBD;
            case LIGHT_BLUE -> 0x3AB3DA;
            case YELLOW -> 0xFED83D;
            case LIME -> 0x80C71F;
            case PINK -> 0xF79BB8;
            case GRAY -> 0x44494C;
            // Warmer than plain clay, so that nobody takes them for strays.
            case LIGHT_GRAY -> 0xBDB7A4;
            case CYAN -> 0x169C9C;
            case PURPLE -> 0x8932B8;
            case BLUE -> 0x3038AA;
            case GREEN -> 0x52701A;
            case BLACK -> 0x141416;
        };
        return mix(dye, 16) | mix(dye, 8) | mix(dye, 0);
    }

    private static int mix(int dye, int shift) {
        return ((dye >> shift & 255) * STRENGTH + (CLAY >> shift & 255) * (100 - STRENGTH)) / 100 << shift;
    }

    /** Whether writing on this colour has to be dark. */
    public static boolean pale(int faction) {
        int c = color(faction);
        return 0.3 * (c >> 16 & 255) + 0.59 * (c >> 8 & 255) + 0.11 * (c & 255) > 150;
    }
}

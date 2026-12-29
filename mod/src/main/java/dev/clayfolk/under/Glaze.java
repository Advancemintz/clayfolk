package dev.clayfolk.under;

import org.jspecify.annotations.Nullable;

/**
 * The six glazes. Something baked can be dipped in one and fired again, and has that glaze's one power for good.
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

    /** Its name in ids and in the names of texts. */
    public final String key;
    /** Its colour, as red, green and blue. */
    public final int color;

    Glaze(String key, int color) {
        this.key = key;
        this.color = color;
    }

    /** What is saved for it: 1 and up. 0 is no glaze. */
    public int number() {
        return ordinal() + 1;
    }

    /** The glaze of a saved number, or null for 0 and for a number nobody knows. */
    public static @Nullable Glaze of(int number) {
        return number >= 1 && number <= values().length ? values()[number - 1] : null;
    }
}

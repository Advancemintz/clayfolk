package dev.clayfolk.city;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;

/**
 * One for each of Minecraft's dyes, in the same order as in balance.toml, which must never change.
 * Every fourth one builds and fights in the same style.
 */
public enum Faction {
    RED("Red", DyeColor.RED, 0xB02E26, "Kiln", "Ember", "Hearth", "Cinder", "Mortar"),
    ORANGE("Orange", DyeColor.ORANGE, 0xF9801D, "Saffa", "Tali", "Oru", "Zesta", "Marro"),
    BROWN("Brown", DyeColor.BROWN, 0x835432, "Glub", "Mire", "Squel", "Bog", "Mudge"),
    WHITE("White", DyeColor.WHITE, 0xF9FFFE, "Ching", "Celes", "Pearl", "Vell", "Lumin"),
    BLACK("Black", DyeColor.BLACK, 0x1D1D21, "Soot", "Raven", "Coal", "Dusk", "Grim"),
    YELLOW("Yellow", DyeColor.YELLOW, 0xFED83D, "Sol", "Amba", "Honey", "Maize", "Lemo"),
    GREEN("Green", DyeColor.GREEN, 0x5E7C16, "Moss", "Fern", "Thorn", "Sedge", "Ivy"),
    // Warmer than the dye, or nobody could tell them from strays.
    LIGHT_GRAY("Light gray", DyeColor.LIGHT_GRAY, 0xC0B9A3, "Ash", "Mist", "Pebble", "Dove", "Haze"),
    PURPLE("Purple", DyeColor.PURPLE, 0x8932B8, "Regal", "Plum", "Royal", "Violet", "Crown"),
    PINK("Pink", DyeColor.PINK, 0xF38BAA, "Rosa", "Peony", "Blush", "Lychee", "Petal"),
    GRAY("Gray", DyeColor.GRAY, 0x474F52, "Slate", "Iron", "Gravel", "Tarn", "Murk"),
    LIGHT_BLUE("Light blue", DyeColor.LIGHT_BLUE, 0x3AB3DA, "Sky", "Zeph", "Azur", "Breeze", "Cirr"),
    BLUE("Blue", DyeColor.BLUE, 0x3C44AA, "Cobalt", "Deep", "Lazul", "Anchor", "Harbor"),
    MAGENTA("Magenta", DyeColor.MAGENTA, 0xC74EBD, "Fuchs", "Mirage", "Dahli", "Jest", "Carni"),
    LIME("Lime", DyeColor.LIME, 0x80C71F, "Hop", "Croak", "Sprig", "Nettle", "Gecko"),
    CYAN("Cyan", DyeColor.CYAN, 0x169C9C, "Coral", "Tide", "Lagoon", "Reef", "Teal");

    /** How they build. There are four ways for all the colours, see style in config.rs. */
    public enum Style {
        BRICK("bricks", "_concrete_powder", "spruce_log", "spruce_planks", "cobblestone"),
        TERRACOTTA("terracotta", "_concrete_powder", "acacia_log", "acacia_planks", "smooth_sandstone"),
        MUD("packed_mud", "_concrete_powder", "mangrove_log", "mangrove_planks", "mud_bricks"),
        PORCELAIN("white_concrete", "_concrete_powder", "birch_log", "birch_planks", "smooth_quartz");

        private final String walls, roof, logs, planks, base;

        Style(String walls, String roof, String logs, String planks, String base) {
            this.walls = walls;
            this.roof = roof;
            this.logs = logs;
            this.planks = planks;
            this.base = base;
        }
    }

    /** Unfired clay, for strays. */
    public static final int STRAY_COLOR = 0x9FA7B5;

    public final String title;
    public final DyeColor dye;
    /** Clay stained with their dye. */
    public final int color;
    private final String[] starts;

    Faction(String title, DyeColor dye, int color, String... starts) {
        this.title = title;
        this.dye = dye;
        this.starts = starts;
        this.color = stain(color);
    }

    /** Mostly the dye, with some of the clay showing through. */
    private static int stain(int dye) {
        int out = 0;
        for (int shift = 0; shift < 24; shift += 8) out |= ((dye >> shift & 255) * 5 + (STRAY_COLOR >> shift & 255)) / 6 << shift;
        return out;
    }

    public Style style() {
        return Style.values()[ordinal() % Style.values().length];
    }

    /** Bright enough for dark writing. */
    public boolean pale() {
        return ((color >> 16 & 255) * 3 + (color >> 8 & 255) * 6 + (color & 255)) / 10 > 160;
    }

    /** The one with this dye. */
    public static Faction of(DyeColor dye) {
        for (Faction f : values()) if (f.dye == dye) return f;
        throw new IllegalArgumentException("no faction for " + dye);
    }

    public static Faction of(int i) {
        return values()[Math.floorMod(i, values().length)];
    }

    /** What a letter in a building plan is made of. */
    public Block material(char c) {
        return switch (c) {
            case 'w' -> block(style().walls);
            case 'r' -> block(dye.getName() + style().roof);
            case 'l' -> block(style().logs);
            case 'f', 'p', 's' -> block(style().planks);
            case 'c' -> block(dye.getName() + "_wool");
            case 'b' -> block(style().base);
            case 'e' -> block("coarse_dirt");
            case 'g' -> block("glass");
            case 'y' -> block("clay");
            case 'o' -> block("smooth_sandstone");
            case 'k' -> block("black_concrete");
            case 'i' -> block("white_concrete");
            case 'h' -> block("terracotta");
            case 'x' -> block("red_concrete");
            case 'n' -> block("blue_concrete");
            case 'q' -> block("white_wool");
            case 'G' -> block("gold_block");
            case 'C' -> block("copper_block");
            case 'L' -> block("glowstone");
            case 'B' -> block("bookshelf");
            default -> block("clay");
        };
    }

    private static Block block(String id) {
        return BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(id));
    }

    /** A name for a city, always the same for the same number. */
    public String cityName(int id) {
        String[][] ends = {{"hold", "wall", "stead", "gate", "ford"}, {"bad", "mira", "dune", "zar", "souk"},
                {"wick", "sump", "hollow", "splat", "fen"}, {"ware", "glaze", "isle", "aine", "court"}};
        int h = id * 7 + 3;
        return starts[Math.floorMod(h, 5)] + ends[style().ordinal()][Math.floorMod(h / 5 + id, 5)];
    }
}

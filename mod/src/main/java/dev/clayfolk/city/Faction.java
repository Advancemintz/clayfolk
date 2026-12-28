package dev.clayfolk.city;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;

/** The four factions, in the same order as in balance.toml, and what they build with. */
public enum Faction {
    BRICK("Brick", 0xB5543C, "bricks", "deepslate_tiles", "spruce_log", "spruce_planks", "red_wool", "cobblestone"),
    TERRACOTTA("Terracotta", 0xD98046, "terracotta", "orange_terracotta", "acacia_log", "acacia_planks", "orange_wool", "smooth_sandstone"),
    MUD("Mud", 0x7A5C43, "packed_mud", "mud_bricks", "mangrove_log", "mangrove_planks", "green_wool", "mud_bricks"),
    PORCELAIN("Porcelain", 0xE9EDF2, "white_concrete", "blue_terracotta", "birch_log", "birch_planks", "light_blue_wool", "smooth_quartz");

    /** Unfired clay, for strays. */
    public static final int STRAY_COLOR = 0x9FA7B5;

    public final String title;
    public final int color;
    private final String[] materials;

    Faction(String title, int color, String... materials) {
        this.title = title;
        this.color = color;
        this.materials = materials;
    }

    public static Faction of(int i) {
        return values()[Math.floorMod(i, values().length)];
    }

    /** What a letter in a building plan is made of. */
    public Block material(char c) {
        return switch (c) {
            case 'w' -> block(materials[0]);
            case 'r' -> block(materials[1]);
            case 'l' -> block(materials[2]);
            case 'f', 'p', 's' -> block(materials[3]);
            case 'c' -> block(materials[4]);
            case 'b' -> block(materials[5]);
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
        String[][] starts = {{"Kiln", "Ember", "Hearth", "Cinder", "Mortar"}, {"Saffa", "Tali", "Oru", "Zesta", "Marro"},
                {"Glub", "Mire", "Squel", "Bog", "Mudge"}, {"Ching", "Celes", "Pearl", "Vell", "Lumin"}};
        String[][] ends = {{"hold", "wall", "stead", "gate", "ford"}, {"bad", "mira", "dune", "zar", "souk"},
                {"wick", "sump", "hollow", "splat", "fen"}, {"ware", "glaze", "isle", "aine", "court"}};
        int h = id * 7 + 3;
        return starts[ordinal()][Math.floorMod(h, 5)] + ends[ordinal()][Math.floorMod(h / 5 + id, 5)];
    }
}

package dev.clayfolk.under;

import static dev.clayfolk.mini.MiniContent.id;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ToolMaterial;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.sounds.BlockSoundSet;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

/** The clays that only lie below, and what each of them gives to build with. */
public final class Clays {
    /** One clay and everything that is made of it. */
    public static final class Clay {
        public final String name;
        /** 1 for umber, and one more for each clay further in. */
        public final int tier;
        /** Soft, as dug, and the same baked hard. Of first clay there is the soft block and the ball, and everything else here is null. */
        public final Block raw, baked;
        public final Block bricks, brickStairs, brickSlab, brickWall, tiles, tileStairs, tileSlab, tileWall;
        /** A ball, a baked ball, a ball rolled flat, and that baked: only a kiln does the last. */
        public final Item ball, brick, rawTile, tile;
        /** The potter's digging tool of this clay. It digs every clay fast, and is what gets the next one out of the ground in one piece. */
        public final Item loop;

        private Clay(String name, int tier, Block raw, Block baked, Block bricks, Item ball, Item brick) {
            this.name = name;
            this.tier = tier;
            this.raw = raw;
            this.baked = baked;
            this.bricks = bricks;
            this.ball = ball;
            this.brick = brick;
            rawTile = UnderContent.item("raw_" + name + "_tile", Item::new);
            tile = UnderContent.item(name + "_tile", Item::new);
            tiles = UnderContent.block(name + "_tiles", Block::new, BlockBehaviour.Properties.ofFullCopy(bricks));
            brickStairs = UnderContent.block(name + "_brick_stairs", p -> new StairBlock(bricks.defaultBlockState(), p), BlockBehaviour.Properties.ofFullCopy(bricks));
            brickSlab = UnderContent.block(name + "_brick_slab", SlabBlock::new, BlockBehaviour.Properties.ofFullCopy(bricks));
            brickWall = UnderContent.block(name + "_brick_wall", WallBlock::new, BlockBehaviour.Properties.ofFullCopy(bricks).forceSolidOn());
            tileStairs = UnderContent.block(name + "_tile_stairs", p -> new StairBlock(tiles.defaultBlockState(), p), BlockBehaviour.Properties.ofFullCopy(tiles));
            tileSlab = UnderContent.block(name + "_tile_slab", SlabBlock::new, BlockBehaviour.Properties.ofFullCopy(tiles));
            tileWall = UnderContent.block(name + "_tile_wall", WallBlock::new, BlockBehaviour.Properties.ofFullCopy(tiles).forceSolidOn());
            for (Block b : made()) UnderContent.item(b);
            // What a loop is too weak for is in a tag of its own, as with picks.
            ToolMaterial material = new ToolMaterial(blocks("incorrect_for_" + name + "_loop"), DURABILITY[tier - 1], SPEED[tier - 1], 0, 12, items("repairs_" + name + "_loop"));
            loop = UnderContent.item(name + "_loop", Item::new, new Item.Properties().tool(material, LOOP_DIGS, 1.5f, -3, 0));
        }

        /** A clay of which there is the soft block and the ball, and nothing else: nobody bakes it or builds with it. */
        private Clay(String name, int tier, Block raw, Item ball) {
            this.name = name;
            this.tier = tier;
            this.raw = raw;
            this.ball = ball;
            baked = bricks = brickStairs = brickSlab = brickWall = tiles = tileStairs = tileSlab = tileWall = null;
            brick = rawTile = tile = loop = null;
        }

        /** The blocks that only exist because somebody made them, but for those that were there before the others. */
        private List<Block> made() {
            return List.of(tiles, brickStairs, brickSlab, brickWall, tileStairs, tileSlab, tileWall);
        }

        /** Every block that is built with, baked ones first. */
        public List<Block> hard() {
            return baked == null ? List.of() : List.of(baked, bricks, brickStairs, brickSlab, brickWall, tiles, tileStairs, tileSlab, tileWall);
        }
    }

    /** Every clay, soft or wet, of this world or the one above. */
    public static final TagKey<Block> LOOP_DIGS = blocks("mineable/loop");
    /** How long a loop of each clay lasts and how fast it digs. Kaolin is thin and sharp. */
    private static final int[] DURABILITY = {160, 320, 640, 420};
    private static final float[] SPEED = {6, 7, 8, 10};

    public static final Clay UMBER = new Clay("umber", 1, UnderContent.UMBER, UnderContent.BAKED_UMBER, UnderContent.UMBER_BRICKS, UnderContent.UMBER_BALL, UnderContent.UMBER_BRICK);
    /** Baked grog shrugs off blasts. */
    public static final Clay GROG = further("grog", 2, UnderContent.GROG, MapColor.TERRACOTTA_LIGHT_GRAY, 1.5f, 2.2f, 12, BlockSoundSets.TUFF_BRICKS);
    public static final Clay IRONCLAY = further("ironclay", 3, UnderContent.IRONCLAY, MapColor.TERRACOTTA_RED, 2.5f, 3, 9, BlockSoundSets.DEEPSLATE_BRICKS);
    /** Baked kaolin is porcelain: thin, and it rings. */
    public static final Clay KAOLIN = further("kaolin", 4, UnderContent.KAOLIN, MapColor.QUARTZ, 1.2f, 1.5f, 5, BlockSoundSets.CALCITE);

    /**
     * First clay, from the First Pool: tier 5, a ball and a soft block of four balls. Nothing is baked or built of it, and
     * there is no loop of it. A block of it gives its balls only to a loop of kaolin.
     */
    public static final Clay FIRST = new Clay("first_clay", 5, UnderContent.FIRST_CLAY, UnderContent.FIRST_CLAY_BALL);

    /**
     * The four clays that are built with. First clay is not one of them: whatever goes through this list gives a clay
     * bricks, tiles and a loop, and lets a slipworm leave balls of it, and a world has a handful of first clay.
     */
    public static final List<Clay> ALL = List.of(UMBER, GROG, IRONCLAY, KAOLIN);
    private static final Map<Block, Block> BAKED = new IdentityHashMap<>();

    static {
        for (Clay c : ALL) BAKED.put(c.raw, c.baked);
    }

    private Clays() {}

    /** Loads this class, which registers all of it. */
    static void register() {}

    /** What a soft block bakes to, or null. */
    public static Block baked(Block raw) {
        return BAKED.get(raw);
    }

    /** The clay of this name, first clay too, or null. */
    public static Clay of(String name) {
        for (Clay c : ALL) if (c.name.equals(name)) return c;
        return FIRST.name.equals(name) ? FIRST : null;
    }

    private static TagKey<Block> blocks(String name) {
        return TagKey.create(Registries.BLOCK, id(name));
    }

    private static TagKey<Item> items(String name) {
        return TagKey.create(Registries.ITEM, id(name));
    }

    private static Clay further(String name, int tier, Block raw, MapColor color, float bakedStrength, float brickStrength, float blast, ResourceKey<BlockSoundSet> sound) {
        Block baked = UnderContent.block("baked_" + name, Block::new, BlockBehaviour.Properties.of().mapColor(color).requiresCorrectToolForDrops().strength(bakedStrength, blast * 0.7f).sound(sound));
        Block bricks = UnderContent.block(name + "_bricks", Block::new, BlockBehaviour.Properties.of().mapColor(color).requiresCorrectToolForDrops().strength(brickStrength, blast).sound(sound));
        UnderContent.item(baked);
        UnderContent.item(bricks);
        return new Clay(name, tier, raw, baked, bricks, UnderContent.item(name + "_ball", Item::new), UnderContent.item(name + "_brick", Item::new));
    }
}

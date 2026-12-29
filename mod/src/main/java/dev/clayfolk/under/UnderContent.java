package dev.clayfolk.under;

import static dev.clayfolk.mini.MiniContent.id;

import java.util.function.Function;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

/** Registers what the land under the map is made of, and the way down to it. */
public final class UnderContent {
    /** The land under the map. */
    public static final ResourceKey<Level> UNDERCLAY = ResourceKey.create(Registries.DIMENSION, id("underclay"));

    /** The first of the clays that only lie below. Soft, like clay. */
    public static final Block UMBER = block("umber", RawClayBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_BROWN).randomTicks().strength(0.6f).sound(BlockSoundSets.GRAVEL));
    /** Baked in a furnace, as clay is to terracotta. */
    public static final Block BAKED_UMBER = block("baked_umber", Block::new, BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_ORANGE).requiresCorrectToolForDrops().strength(1.25f, 4.2f).sound(BlockSoundSets.STONE));
    public static final Block UMBER_BRICKS = block("umber_bricks", Block::new, BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_RED).requiresCorrectToolForDrops().strength(2, 6).sound(BlockSoundSets.STONE));
    /** Clay with umber in it, as a vein has halfway down. */
    public static final Block STREAKED_CLAY = block("streaked_clay", Block::new, BlockBehaviour.Properties.of().mapColor(MapColor.CLAY).strength(0.6f).sound(BlockSoundSets.GRAVEL));
    /** The top of a vein: wet in any weather, and it steams. */
    public static final Block SEEP = block("seep", SeepBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.CLAY).strength(0.6f).sound(BlockSoundSets.MUD));
    /** The door, from above. Nothing breaks it. */
    public static final Block CRACK = block("crack", CrackBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_BROWN).strength(-1, 3600000).sound(BlockSoundSets.STONE)
            .noOcclusion().lightLevel(s -> 7).pushReaction(PushReaction.IMMOVEABLE).noLootTable().isSuffocating((s, l, p) -> false).isViewBlocking((s, l, p, box) -> false));
    /** The same door from below, where a piece is a block: an opening to walk into. */
    public static final Block CRACK_LIGHT = block("crack_light", CrackLightBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_ORANGE).strength(-1, 3600000).sound(BlockSoundSets.STONE)
            .noCollision().lightLevel(s -> 12).pushReaction(PushReaction.IMMOVEABLE).noLootTable());
    /** What the land below is made of under its skin. It is no clay that anybody can use. */
    public static final Block MARL = block("marl", Block::new, BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_LIGHT_GRAY).strength(1.1f, 2).sound(BlockSoundSets.PACKED_MUD));
    /** What grows there in place of wood: clay that wound itself up. */
    public static final Block COILED_CLAY = block("coiled_clay", RotatedPillarBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_GREEN).strength(1, 2).sound(BlockSoundSets.PACKED_MUD));
    /** The green-grey skin of the downs. */
    public static final Block CLAY_TURF = block("clay_turf", Block::new, BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_LIGHT_GREEN).strength(0.7f).sound(BlockSoundSets.PACKED_MUD));
    /** Clay that has dried firm, as the steppe is. */
    public static final Block LEATHERHARD = block("leatherhard", Block::new, BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_YELLOW).strength(1.4f, 3).sound(BlockSoundSets.PACKED_MUD));
    /** Clay with no water left in it at all. Pale, and it breaks easily. */
    public static final Block BONEDRY = block("bonedry", Block::new, BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_WHITE).strength(0.4f).sound(BlockSoundSets.GRAVEL));
    /** Broken pots, as far as anyone can see. */
    public static final Block SHARDS = block("shards", Block::new, BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_ORANGE).strength(0.8f).sound(BlockSoundSets.GRAVEL));
    /** The clays of the lands further in. Soft like umber, but each only comes off in one piece under the loop made of the one before. */
    public static final Block GROG = block("grog", RawClayBlock::new, BlockBehaviour.Properties.of().randomTicks().mapColor(MapColor.TERRACOTTA_GRAY).requiresCorrectToolForDrops().strength(0.8f).sound(BlockSoundSets.GRAVEL));
    public static final Block IRONCLAY = block("ironclay", RawClayBlock::new, BlockBehaviour.Properties.of().randomTicks().mapColor(MapColor.TERRACOTTA_RED).requiresCorrectToolForDrops().strength(1.2f).sound(BlockSoundSets.PACKED_MUD));
    public static final Block KAOLIN = block("kaolin", RawClayBlock::new, BlockBehaviour.Properties.of().randomTicks().mapColor(MapColor.SNOW).requiresCorrectToolForDrops().strength(0.7f).sound(BlockSoundSets.CALCITE));
    /** The clay of the First Pool, which has been everyone. Dark, with lights in it that move. It is never baked, and comes off in one piece only under a loop of kaolin. */
    public static final Block FIRST_CLAY = block("first_clay", Block::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK).requiresCorrectToolForDrops().strength(1.0f).sound(BlockSoundSets.MUD).lightLevel(s -> 4));
    /** What a crack sends down from the roof of the world to the ground. At its foot is the door. */
    public static final Block TAPROOT = block("taproot", RotatedPillarBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_BROWN).strength(2, 3).sound(BlockSoundSets.WOOD));
    /** Stands in shallow slip. */
    public static final Block REED = block("clay_reed", ReedBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_LIGHT_GREEN).instabreak().noCollision().sound(BlockSoundSets.WET_GRASS)
            .pushReaction(PushReaction.POPPED).replaceable());

    public static final Item UMBER_BALL = item("umber_ball", Item::new);
    public static final Item UMBER_BRICK = item("umber_brick", Item::new);
    public static final Item UMBER_ITEM = item(UMBER), BAKED_UMBER_ITEM = item(BAKED_UMBER), UMBER_BRICKS_ITEM = item(UMBER_BRICKS), STREAKED_CLAY_ITEM = item(STREAKED_CLAY),
            SEEP_ITEM = item(SEEP), CRACK_ITEM = item(CRACK), MARL_ITEM = item(MARL), COILED_CLAY_ITEM = item(COILED_CLAY), REED_ITEM = item(REED),
            CLAY_TURF_ITEM = item(CLAY_TURF), LEATHERHARD_ITEM = item(LEATHERHARD), BONEDRY_ITEM = item(BONEDRY), SHARDS_ITEM = item(SHARDS), GROG_ITEM = item(GROG), IRONCLAY_ITEM = item(IRONCLAY),
            KAOLIN_ITEM = item(KAOLIN), TAPROOT_ITEM = item(TAPROOT);
    /** There is a handful of it in a world, and the game shows it so. */
    public static final Item FIRST_CLAY_ITEM = item(FIRST_CLAY, new Item.Properties().rarity(Rarity.RARE));
    public static final Item FIRST_CLAY_BALL = item("first_clay_ball", Item::new, new Item.Properties().rarity(Rarity.RARE));

    private UnderContent() {}

    public static void register() {
        Registry.register(BuiltInRegistries.CHUNK_GENERATOR, id("underclay"), UnderGenerator.CODEC);
        Registry.register(BuiltInRegistries.BIOME_SOURCE, id("underclay"), UnderBiomes.CODEC);
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.NATURAL_BLOCKS).register(out -> {
            for (Item i : new Item[] {UMBER_ITEM, GROG_ITEM, IRONCLAY_ITEM, KAOLIN_ITEM, FIRST_CLAY_ITEM, STREAKED_CLAY_ITEM, SEEP_ITEM, MARL_ITEM, CLAY_TURF_ITEM, LEATHERHARD_ITEM, BONEDRY_ITEM, SHARDS_ITEM,
                    COILED_CLAY_ITEM, REED_ITEM, TAPROOT_ITEM, CRACK_ITEM}) out.accept(i);
        });
        Clays.register();
        Baking.register();
        Armour.register();
        Glaze.register();
        Glazing.register();
        Glazed.register();
        Tools.register();
        Cones.register();
        Crazing.register();
        dev.clayfolk.under.beast.Beasts.register();
        dev.clayfolk.under.boss.Bosses.register();
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.BUILDING_BLOCKS).register(out -> {
            for (Clays.Clay c : Clays.ALL) for (Block b : c.hard()) out.accept(b);
        });
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(out -> {
            for (Clays.Clay c : Clays.ALL) for (Item i : new Item[] {c.ball, c.brick, c.rawTile, c.tile}) out.accept(i);
            out.accept(Clays.FIRST.ball);
        });
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(out -> {
            for (Clays.Clay c : Clays.ALL) out.accept(c.loop);
        });
        Travel.register();
    }

    public static Block block(String name, Function<BlockBehaviour.Properties, Block> make, BlockBehaviour.Properties properties) {
        return Registry.register(BuiltInRegistries.BLOCK, id(name), make.apply(properties.setId(ResourceKey.create(Registries.BLOCK, id(name)))));
    }

    static Item item(String name, Function<Item.Properties, Item> make) {
        return item(name, make, new Item.Properties());
    }

    public static Item item(String name, Function<Item.Properties, Item> make, Item.Properties properties) {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id(name));
        return Registry.register(BuiltInRegistries.ITEM, key, make.apply(properties.setId(key)));
    }

    public static Item item(Block block) {
        return item(block, new Item.Properties());
    }

    static Item item(Block block, Item.Properties properties) {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, BuiltInRegistries.BLOCK.getKey(block));
        return Registry.register(BuiltInRegistries.ITEM, key, new BlockItem(block, properties.setId(key).useBlockDescriptionPrefix()));
    }
}

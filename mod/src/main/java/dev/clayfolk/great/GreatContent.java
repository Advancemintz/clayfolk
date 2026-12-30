package dev.clayfolk.great;

import dev.clayfolk.mini.MiniContent;
import java.util.function.Function;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RedstoneTorchBlock;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

/**
 * What the Great Kiln is built of. Its brick, its floor and its door were fired harder than anything a hand can break,
 * so the only way in is the door, and the only way through the floor is to break him first.
 */
public final class GreatContent {
    /** Embers that glow while the King's fire burns, and are ash once it is out. */
    static final class Embers extends Block {
        static final BooleanProperty LIT = RedstoneTorchBlock.LIT;

        Embers(Properties properties) {
            super(properties);
            registerDefaultState(stateDefinition.any().setValue(LIT, true));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(LIT);
        }
    }

    /** Nothing breaks it and nothing pushes it. */
    private static BlockBehaviour.Properties hard(MapColor color) {
        return BlockBehaviour.Properties.of().mapColor(color).strength(-1, 3_600_000).noLootTable().pushReaction(PushReaction.IMMOVEABLE).sound(BlockSoundSets.NETHER_BRICKS);
    }

    /** The brick of its walls. */
    public static final Block BRICK = block("great_kiln_brick", Block::new, hard(MapColor.TERRACOTTA_RED));
    /** Its floor, baked hard over the First Pool. */
    public static final Block FLOOR = block("great_kiln_floor", Block::new, hard(MapColor.TERRACOTTA_BROWN));
    /** The floor over the pool once his fire is out: it has cracked, and can be dug. */
    public static final Block CRACKED = block("cracked_kiln_floor", Block::new,
            BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_BROWN).strength(1.2f, 4).noLootTable().sound(BlockSoundSets.DECORATED_POT));
    /** The door he sealed from inside. */
    public static final Block DOOR = block("great_kiln_door", Block::new, hard(MapColor.TERRACOTTA_ORANGE));
    /** A seat for one of the four cones, by the door. */
    public static final Block SEAT = block("cone_seat", ConeSeatBlock::new, hard(MapColor.TERRACOTTA_RED));
    public static final Block EMBERS = block("great_kiln_embers", Embers::new,
            hard(MapColor.FIRE).lightLevel(s -> s.getValue(Embers.LIT) ? 15 : 3).emissiveRendering(s -> s.getValue(Embers.LIT)));

    public static final Item BRICK_ITEM = item("great_kiln_brick", BRICK), FLOOR_ITEM = item("great_kiln_floor", FLOOR), CRACKED_ITEM = item("cracked_kiln_floor", CRACKED),
            DOOR_ITEM = item("great_kiln_door", DOOR), SEAT_ITEM = item("cone_seat", SEAT), EMBERS_ITEM = item("great_kiln_embers", EMBERS);

    private static final ResourceKey<net.minecraft.world.entity.EntityType<?>> HAND_KEY = ResourceKey.create(Registries.ENTITY_TYPE, MiniContent.id("hand"));
    /** One of those who open the First Pool, or who rise from it. As tall as a player. */
    public static final net.minecraft.world.entity.EntityType<Hand> HAND = Registry.register(BuiltInRegistries.ENTITY_TYPE, HAND_KEY,
            net.minecraft.world.entity.EntityType.Builder.of(Hand::new, net.minecraft.world.entity.MobCategory.MISC).sized(0.6f, 1.8f).eyeHeight(1.62f).clientTrackingRange(8).noLootTable().build(HAND_KEY));

    private static Block block(String name, Function<BlockBehaviour.Properties, Block> make, BlockBehaviour.Properties properties) {
        ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, MiniContent.id(name));
        return Registry.register(BuiltInRegistries.BLOCK, key, make.apply(properties.setId(key)));
    }

    private static Item item(String name, Block block) {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, MiniContent.id(name));
        return Registry.register(BuiltInRegistries.ITEM, key, new BlockItem(block, new Item.Properties().setId(key).useBlockDescriptionPrefix()));
    }

    private GreatContent() {}

    public static void register() {
        // For whoever builds in creative. Nobody comes by them otherwise.
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.OP_BLOCKS).register(out -> {
            for (Item i : new Item[] {BRICK_ITEM, FLOOR_ITEM, CRACKED_ITEM, DOOR_ITEM, SEAT_ITEM, EMBERS_ITEM}) out.accept(i);
        });
        net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry.register(HAND, Hand.attributes());
        ServerTickEvents.END_LEVEL_TICK.register(Great::tick);
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTickCount() % 200 == 61) Pool.count(server);
        });
        // With the King broken, the fire is out in every one of the Legion, wherever they are.
        dev.clayfolk.legion.Legionary.out = Great::ended;
        dev.clayfolk.under.beast.Baked.out(Great::ended);
        Hall.register();
    }
}

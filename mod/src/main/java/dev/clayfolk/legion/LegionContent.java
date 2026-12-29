package dev.clayfolk.legion;

import dev.clayfolk.mini.MiniContent;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

/** What the Legion adds to the game: its people, and those it holds. */
public final class LegionContent {
    private static final ResourceKey<EntityType<?>> LEGIONARY_KEY = ResourceKey.create(Registries.ENTITY_TYPE, MiniContent.id("legionary"));
    private static final ResourceKey<EntityType<?>> CAPTIVE_KEY = ResourceKey.create(Registries.ENTITY_TYPE, MiniContent.id("captive"));
    /** As tall as a player. Fire does them no harm, by the rule of the baked, but they can stand in it and get hot. */
    public static final EntityType<Legionary> LEGIONARY = Registry.register(BuiltInRegistries.ENTITY_TYPE, LEGIONARY_KEY,
            EntityType.Builder.of(Legionary::new, MobCategory.MONSTER).sized(0.6f, 1.8f).eyeHeight(1.62f).clientTrackingRange(8).noLootTable().build(LEGIONARY_KEY));
    public static final EntityType<Captive> CAPTIVE = Registry.register(BuiltInRegistries.ENTITY_TYPE, CAPTIVE_KEY,
            EntityType.Builder.of(Captive::new, MobCategory.MISC).sized(0.6f, 1.8f).eyeHeight(1.62f).clientTrackingRange(8).noLootTable().build(CAPTIVE_KEY));

    private static final ResourceKey<EntityType<?>> UNSHAPED_KEY = ResourceKey.create(Registries.ENTITY_TYPE, MiniContent.id("unshaped"));
    /** A heap as wide as three people are tall. */
    public static final EntityType<Unshaped> UNSHAPED = Registry.register(BuiltInRegistries.ENTITY_TYPE, UNSHAPED_KEY,
            EntityType.Builder.of(Unshaped::new, MobCategory.MONSTER).sized(3f, 2.4f).eyeHeight(1.8f).clientTrackingRange(10).noLootTable().build(UNSHAPED_KEY));

    private static final ResourceKey<EntityType<?>> MENDED_KEY = ResourceKey.create(Registries.ENTITY_TYPE, MiniContent.id("mended"));
    public static final EntityType<Mended> MENDED = Registry.register(BuiltInRegistries.ENTITY_TYPE, MENDED_KEY,
            EntityType.Builder.of(Mended::new, MobCategory.MISC).sized(0.6f, 1.8f).eyeHeight(1.62f).fireImmune().clientTrackingRange(8).noLootTable().build(MENDED_KEY));

    private static final ResourceKey<Block> SHARDS_KEY = ResourceKey.create(Registries.BLOCK, MiniContent.id("mended_shards"));
    /** Broken pot, joined again with gold. What the Mended build with. */
    public static final Block MENDED_SHARDS = Registry.register(BuiltInRegistries.BLOCK, SHARDS_KEY,
            new Block(BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_WHITE).strength(1.5f, 3).sound(BlockSoundSets.DECORATED_POT).setId(SHARDS_KEY)));
    private static final ResourceKey<Item> SHARDS_ITEM_KEY = ResourceKey.create(Registries.ITEM, MiniContent.id("mended_shards"));
    public static final Item MENDED_SHARDS_ITEM = Registry.register(BuiltInRegistries.ITEM, SHARDS_ITEM_KEY,
            new BlockItem(MENDED_SHARDS, new Item.Properties().setId(SHARDS_ITEM_KEY).useBlockDescriptionPrefix()));

    private LegionContent() {}

    public static void register() {
        FabricDefaultAttributeRegistry.register(LEGIONARY, Legionary.attributes());
        FabricDefaultAttributeRegistry.register(CAPTIVE, Captive.attributes());
        FabricDefaultAttributeRegistry.register(UNSHAPED, Unshaped.attributes());
        FabricDefaultAttributeRegistry.register(MENDED, Mended.attributes());
        // The Mended say where Old Crazing lies.
        Monastery.crazingLiesAt(dev.clayfolk.under.Lair::at);
        // The Bottle Kiln spits Legion.
        dev.clayfolk.under.boss.BottleKiln.spits(Forts::spat);
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.BUILDING_BLOCKS).register(out -> out.accept(MENDED_SHARDS_ITEM));
        ServerTickEvents.END_LEVEL_TICK.register(Forts::tick);
    }
}

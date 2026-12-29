package dev.clayfolk.court;

import dev.clayfolk.mini.MiniContent;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

/** What the Kaolin Court adds to the game: its people, and the mirrors of its hall. */
public final class CourtContent {
    private static final ResourceKey<EntityType<?>> COURTIER_KEY = ResourceKey.create(Registries.ENTITY_TYPE, MiniContent.id("courtier"));
    /** Thinner than a player and a little taller. */
    public static final EntityType<Courtier> COURTIER = Registry.register(BuiltInRegistries.ENTITY_TYPE, COURTIER_KEY,
            EntityType.Builder.of(Courtier::new, MobCategory.MISC).sized(0.5f, 2.0f).eyeHeight(1.8f).clientTrackingRange(8).noLootTable().build(COURTIER_KEY));

    private static final ResourceKey<Block> MIRROR_KEY = ResourceKey.create(Registries.BLOCK, MiniContent.id("court_mirror"));
    /** A mirror of the Court: porcelain glazed until it shows whoever stands before it. It breaks like glass. */
    public static final Block MIRROR = Registry.register(BuiltInRegistries.BLOCK, MIRROR_KEY,
            new Block(BlockBehaviour.Properties.of().mapColor(MapColor.QUARTZ).strength(0.4f).sound(BlockSoundSets.GLASS).setId(MIRROR_KEY)));
    private static final ResourceKey<Item> MIRROR_ITEM_KEY = ResourceKey.create(Registries.ITEM, MiniContent.id("court_mirror"));
    public static final Item MIRROR_ITEM = Registry.register(BuiltInRegistries.ITEM, MIRROR_ITEM_KEY,
            new BlockItem(MIRROR, new Item.Properties().setId(MIRROR_ITEM_KEY).useBlockDescriptionPrefix()));

    private CourtContent() {}

    public static void register() {
        FabricDefaultAttributeRegistry.register(COURTIER, Courtier.attributes());
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.BUILDING_BLOCKS).register(out -> out.accept(MIRROR_ITEM));
        ServerTickEvents.END_LEVEL_TICK.register(Court::tick);
        Throne.register();
        dev.clayfolk.city.WorldRules.acts = Acts::count;
    }
}

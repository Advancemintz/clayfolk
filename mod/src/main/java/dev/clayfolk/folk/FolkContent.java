package dev.clayfolk.folk;

import static dev.clayfolk.mini.MiniContent.id;

import java.util.Set;
import java.util.function.Function;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;

/** Registers the soldiers and the things they use. */
public final class FolkContent {
    public static final DataComponentType<Rider> RIDER = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, id("rider"),
            DataComponentType.<Rider>builder().persistent(Rider.CODEC).networkSynchronized(Rider.STREAM_CODEC).build());

    public static final DataComponentType<Letter> LETTER_DATA = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, id("letter"),
            DataComponentType.<Letter>builder().persistent(Letter.CODEC).networkSynchronized(Letter.STREAM_CODEC).build());

    public static final Block HEARTH = block("hearth", HearthBlock::new, BlockBehaviour.Properties.of()
            .strength(1).sound(BlockSoundSets.STONE).noOcclusion().lightLevel(s -> 12).pushReaction(PushReaction.IMMOVEABLE));
    public static final Block TRADE_MAT = block("trade_mat", TradeMatBlock::new, BlockBehaviour.Properties.of()
            .strength(0.2f).sound(BlockSoundSets.WOOL).noOcclusion().noCollision().pushReaction(PushReaction.IMMOVEABLE));
    public static final BlockEntityType<TradeMatEntity> TRADE_MAT_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,
            id("trade_mat"), new BlockEntityType<>(TradeMatEntity::new, Set.of(TRADE_MAT)));

    public static final Item COMPANION = item("companion", CompanionItem::new, new Item.Properties().stacksTo(1)
            .component(RIDER, new Rider("Pip", -1, -1, Rider.MAX_HEALTH)));
    public static final Item LETTER = item("letter", LetterItem::new, new Item.Properties().stacksTo(1));
    /** Made by the clay people, see {@code Tool}. */
    public static final Item CLAY_SHOVEL = item("clay_shovel", Item::new, new Item.Properties());
    public static final Item CLAY_POT = item("clay_pot", Item::new, new Item.Properties());
    public static final Item CLAY_TROWEL = item("clay_trowel", Item::new, new Item.Properties());
    /** The better ones they make from what they dig up, see {@code Fine}. */
    public static final java.util.Map<String, Item> TINY = tiny("flint_shovel", "flint_trowel", "flint_pick", "copper_shovel", "copper_pot", "copper_trowel", "copper_pick", "iron_shovel", "iron_pot", "iron_trowel", "iron_pick");
    /** Worn in the rain. */
    public static final Item LEAF_HAT = item("leaf_hat", Item::new, new Item.Properties());

    public static final EntityType<SoldierMob> SOLDIER = entity("soldier", EntityType.Builder.of(SoldierMob::new, MobCategory.CREATURE)
            .sized(0.3f, 0.48f).eyeHeight(0.4f).nameTagOffset(0.1f).vehicleAttachment(new net.minecraft.world.phys.Vec3(0, 0.12, 0))
            .clientTrackingRange(5).updateInterval(2).noLootTable());
    public static final EntityType<GolemMob> BRUTE = entity("brute", EntityType.Builder.of(GolemMob::new, MobCategory.MISC)
            .sized(0.6f, 1).eyeHeight(0.85f).clientTrackingRange(6).updateInterval(3).noLootTable().noSave());
    public static final EntityType<GolemMob> GOLEM = entity("golem", EntityType.Builder.of(GolemMob::new, MobCategory.MISC)
            .sized(1.4f, 3).eyeHeight(2.6f).clientTrackingRange(8).updateInterval(3).noLootTable().noSave());
    /** As tall as a player. */
    public static final EntityType<GolemMob> AVATAR = entity("avatar", EntityType.Builder.of(GolemMob::new, MobCategory.MISC)
            .sized(0.6f, 1.8f).eyeHeight(1.62f).clientTrackingRange(8).updateInterval(2).noLootTable().noSave());
    public static final EntityType<GolemMob> COLOSSUS = entity("colossus", EntityType.Builder.of(GolemMob::new, MobCategory.MISC)
            .sized(3, 8).eyeHeight(6.8f).clientTrackingRange(12).updateInterval(2).noLootTable().noSave());
    public static final EntityType<ClayBoulder> CLAY_BOULDER = entity("clay_boulder", EntityType.Builder.<ClayBoulder>of(ClayBoulder::new, MobCategory.MISC)
            .sized(0.8f, 0.8f).clientTrackingRange(8).updateInterval(5).noLootTable().noSave());
    public static final EntityType<ThrownRider> THROWN_RIDER = entity("thrown_soldier", EntityType.Builder.<ThrownRider>of(ThrownRider::new, MobCategory.MISC)
            .sized(0.3f, 0.3f).clientTrackingRange(4).updateInterval(5).noLootTable());
    public static final EntityType<TinyArrow> TINY_ARROW = entity("tiny_arrow", EntityType.Builder.<TinyArrow>of(TinyArrow::new, MobCategory.MISC)
            .sized(0.15f, 0.15f).clientTrackingRange(4).updateInterval(5).noLootTable().noSave());

    private FolkContent() {}

    public static void register() {
        Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, id("stain"), StainRecipe.SERIALIZER);
        FabricDefaultAttributeRegistry.register(SOLDIER, SoldierMob.attributes());
        for (GolemMob.Kind k : GolemMob.Kind.values()) FabricDefaultAttributeRegistry.register(k.type(), k.attributes());
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(out -> out.accept(COMPANION));
    }

    private static Block block(String name, Function<BlockBehaviour.Properties, Block> make, BlockBehaviour.Properties properties) {
        return Registry.register(BuiltInRegistries.BLOCK, id(name), make.apply(properties.setId(ResourceKey.create(Registries.BLOCK, id(name)))));
    }

    private static java.util.Map<String, Item> tiny(String... names) {
        java.util.Map<String, Item> out = new java.util.LinkedHashMap<>();
        for (String n : names) out.put(n, item("tiny_" + n, Item::new, new Item.Properties()));
        return java.util.Collections.unmodifiableMap(out);
    }

    private static Item item(String name, Function<Item.Properties, Item> make, Item.Properties properties) {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id(name));
        return Registry.register(BuiltInRegistries.ITEM, key, make.apply(properties.setId(key)));
    }

    private static <T extends Entity> EntityType<T> entity(String name, EntityType.Builder<T> builder) {
        ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, id(name));
        return Registry.register(BuiltInRegistries.ENTITY_TYPE, key, builder.build(key));
    }
}

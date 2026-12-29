package dev.clayfolk.towns;

import dev.clayfolk.mini.MiniContent;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;

/** What the towns below add to the game. */
public final class TownContent {
    private static final ResourceKey<EntityType<?>> DWELLER_KEY = ResourceKey.create(Registries.ENTITY_TYPE, MiniContent.id("dweller"));
    /** As tall as a player, and never saved. */
    public static final EntityType<Dweller> DWELLER = Registry.register(BuiltInRegistries.ENTITY_TYPE, DWELLER_KEY,
            EntityType.Builder.of(Dweller::new, MobCategory.MISC).sized(0.6f, 1.8f).eyeHeight(1.62f).clientTrackingRange(8).updateInterval(2).noLootTable().noSave().build(DWELLER_KEY));

    private TownContent() {}

    public static void register() {
        FabricDefaultAttributeRegistry.register(DWELLER, Dweller.attributes());
    }
}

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

/** What the Legion adds to the game: its people, and those it holds. */
public final class LegionContent {
    private static final ResourceKey<EntityType<?>> LEGIONARY_KEY = ResourceKey.create(Registries.ENTITY_TYPE, MiniContent.id("legionary"));
    private static final ResourceKey<EntityType<?>> CAPTIVE_KEY = ResourceKey.create(Registries.ENTITY_TYPE, MiniContent.id("captive"));
    /** As tall as a player, and baked, so fire is nothing to them. */
    public static final EntityType<Legionary> LEGIONARY = Registry.register(BuiltInRegistries.ENTITY_TYPE, LEGIONARY_KEY,
            EntityType.Builder.of(Legionary::new, MobCategory.MONSTER).sized(0.6f, 1.8f).eyeHeight(1.62f).fireImmune().clientTrackingRange(8).noLootTable().build(LEGIONARY_KEY));
    public static final EntityType<Captive> CAPTIVE = Registry.register(BuiltInRegistries.ENTITY_TYPE, CAPTIVE_KEY,
            EntityType.Builder.of(Captive::new, MobCategory.MISC).sized(0.6f, 1.8f).eyeHeight(1.62f).clientTrackingRange(8).noLootTable().build(CAPTIVE_KEY));

    private LegionContent() {}

    public static void register() {
        FabricDefaultAttributeRegistry.register(LEGIONARY, Legionary.attributes());
        FabricDefaultAttributeRegistry.register(CAPTIVE, Captive.attributes());
        ServerTickEvents.END_LEVEL_TICK.register(Forts::tick);
    }
}

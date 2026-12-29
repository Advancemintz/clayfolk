package dev.clayfolk.under.boss;

import static dev.clayfolk.mini.MiniContent.id;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.clayfolk.under.Lair;
import dev.clayfolk.under.UnderContent;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.equipment.EquipmentAsset;
import net.minecraft.world.item.equipment.EquipmentAssets;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.sounds.SoundEvents;
import net.fabricmc.fabric.api.registry.LandPathTypeRegistry;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import org.jspecify.annotations.Nullable;

/**
 * The bosses of the land below as mobs, and when they wake. Old Crazing lies in the {@link Lair} and wakes by itself.
 * The Bottle Kiln is only a mob here: whoever builds the Legion's forts puts it in one. So is the Empress of Kaolin:
 * whoever builds her court puts her in her hall. So is the Kiln King, with the vents for the floor of his hall:
 * whoever builds the Great Kiln puts him in it.
 */
public final class Bosses {
    private Bosses() {}

    /** Old Crazing wakes when a player comes this near the middle of its lair. */
    public static final int WAKES = 28;
    /** How much the King's crown guards, where a helmet of leather guards 1 and one of iron 2. */
    public static final int CROWN_GUARDS = 1;
    /** Ticks between two looks at who is near the lair. */
    private static final int LOOK = 40;

    public static final EntityType<OldCrazing> OLD_CRAZING = entity("old_crazing", EntityType.Builder.of(OldCrazing::new, MobCategory.MONSTER).sized(1.3f, 1.4f).eyeHeight(0.9f).clientTrackingRange(10));
    public static final EntityType<OldCrazing.Part> PART = entity("old_crazing_part", EntityType.Builder.of(OldCrazing.Part::new, MobCategory.MISC).sized(1.1f, 1.1f).eyeHeight(0.6f).noSave().noSummon().clientTrackingRange(10));
    public static final EntityType<BottleKiln> BOTTLE_KILN = entity("bottle_kiln", EntityType.Builder.of(BottleKiln::new, MobCategory.MONSTER).sized(2.0f, 3.6f).eyeHeight(1.6f).fireImmune().clientTrackingRange(10));
    public static final EntityType<Empress> EMPRESS = entity("empress", EntityType.Builder.of(Empress::new, MobCategory.MONSTER).sized(0.8f, 2.6f).eyeHeight(2.25f).fireImmune().clientTrackingRange(10));
    public static final EntityType<Empress.Likeness> LIKENESS = entity("empress_likeness", EntityType.Builder.of(Empress.Likeness::new, MobCategory.MISC).sized(0.8f, 2.6f).eyeHeight(2.25f).fireImmune().noSave().noSummon().clientTrackingRange(10));
    public static final EntityType<KilnKing> KILN_KING = entity("kiln_king", EntityType.Builder.of(KilnKing::new, MobCategory.MONSTER).sized(2.4f, 5.6f).eyeHeight(4.9f).fireImmune().clientTrackingRange(10));
    /** Glaze that has run from the King onto the floor. It is no block. */
    public static final EntityType<GlazeRun> GLAZE_RUN = entity("glaze_run", EntityType.Builder.<GlazeRun>of(GlazeRun::new, MobCategory.MISC).sized(2.6f, 0.2f).fireImmune().noSave().clientTrackingRange(8).updateInterval(20));
    /** A vent in the floor of the King's hall. Lit, it is hot and burns whoever stands on it. Nobody digs it out in survival, and no piston moves it. */
    public static final Block VENT = UnderContent.block("floor_vent", VentBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_ORANGE).strength(-1, 3600000).sound(BlockSoundSets.DEEPSLATE_BRICKS)
            .lightLevel(s -> s.getValue(VentBlock.LIT) ? 13 : 0).pushReaction(PushReaction.IMMOVEABLE).noLootTable().isValidSpawn((s, l, p, t) -> false));
    public static final Item VENT_ITEM = UnderContent.item(VENT);
    /** What the King leaves: worn as a helmet, and it does little. */
    public static final ResourceKey<EquipmentAsset> CROWN_WORN = ResourceKey.create(EquipmentAssets.ROOT_ID, id("kiln_crown"));
    public static final Item KILN_CROWN = UnderContent.item("kiln_crown", Item::new, new Item.Properties().stacksTo(1).rarity(Rarity.EPIC).fireResistant()
            .component(DataComponents.EQUIPPABLE, Equippable.builder(EquipmentSlot.HEAD).setAsset(CROWN_WORN).setEquipSound(BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.DECORATED_POT_INSERT)).build())
            .attributes(ItemAttributeModifiers.builder().add(Attributes.ARMOR, new AttributeModifier(id("armor.kiln_crown"), CROWN_GUARDS, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.HEAD).build()));
    public static final Item OLD_CRAZING_EGG = UnderContent.item("old_crazing_spawn_egg", SpawnEggItem::new, new Item.Properties().spawns(OLD_CRAZING));
    public static final Item BOTTLE_KILN_EGG = UnderContent.item("bottle_kiln_spawn_egg", SpawnEggItem::new, new Item.Properties().spawns(BOTTLE_KILN));
    public static final Item EMPRESS_EGG = UnderContent.item("empress_spawn_egg", SpawnEggItem::new, new Item.Properties().spawns(EMPRESS));
    public static final Item KILN_KING_EGG = UnderContent.item("kiln_king_spawn_egg", SpawnEggItem::new, new Item.Properties().spawns(KILN_KING));

    private static <T extends Entity> EntityType<T> entity(String name, EntityType.Builder<T> builder) {
        ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, id(name));
        return Registry.register(BuiltInRegistries.ENTITY_TYPE, key, builder.build(key));
    }

    /** What a world remembers of its bosses. A world from before there were any has seen none of them. */
    private static final class Seen extends SavedData {
        static final Codec<Seen> CODEC = RecordCodecBuilder.create(i -> i.group(Codec.BOOL.optionalFieldOf("crazing_woke", false).forGetter(s -> s.woke),
                Codec.BOOL.optionalFieldOf("crazing_slain", false).forGetter(s -> s.slain)).apply(i, Seen::new));
        static final SavedDataType<Seen> TYPE = new SavedDataType<>(id("bosses"), Seen::new, CODEC, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);
        boolean woke, slain;

        Seen() {}

        Seen(boolean woke, boolean slain) {
            this.woke = woke;
            this.slain = slain;
        }
    }

    public static void register() {
        FabricDefaultAttributeRegistry.register(OLD_CRAZING, OldCrazing.attributes());
        FabricDefaultAttributeRegistry.register(PART, OldCrazing.partAttributes());
        FabricDefaultAttributeRegistry.register(BOTTLE_KILN, BottleKiln.attributes());
        FabricDefaultAttributeRegistry.register(EMPRESS, Empress.attributes());
        FabricDefaultAttributeRegistry.register(LIKENESS, Empress.likenessAttributes());
        FabricDefaultAttributeRegistry.register(KILN_KING, KilnKing.attributes());
        // Whoever finds a way for itself goes round a vent that burns, if it can.
        LandPathTypeRegistry.register(VENT, (state, neighbour) -> state.getValue(VentBlock.LIT) ? PathType.FIRE : null);
        ServerTickEvents.END_LEVEL_TICK.register(Bosses::tick);
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.SPAWN_EGGS).register(out -> {
            out.accept(OLD_CRAZING_EGG);
            out.accept(BOTTLE_KILN_EGG);
            out.accept(EMPRESS_EGG);
            out.accept(KILN_KING_EGG);
        });
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(out -> out.accept(VENT_ITEM));
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(out -> out.accept(KILN_CROWN));
    }

    /** Where Old Crazing lies in this world: the middle of the floor of its lair. Null if this is not the land below. */
    public static @Nullable BlockPos lair(ServerLevel level) {
        return Lair.at(level);
    }

    /** Whether Old Crazing has been laid to rest in this world. */
    public static boolean crazingSlain(ServerLevel level) {
        return level.dimension() == UnderContent.UNDERCLAY && level.getDataStorage().computeIfAbsent(Seen.TYPE).slain;
    }

    /** Whether somebody has come near enough to wake it. */
    public static boolean crazingWoke(ServerLevel level) {
        return level.dimension() == UnderContent.UNDERCLAY && level.getDataStorage().computeIfAbsent(Seen.TYPE).woke;
    }

    static void slain(ServerLevel level) {
        if (level.dimension() != UnderContent.UNDERCLAY) return;
        Seen seen = level.getDataStorage().computeIfAbsent(Seen.TYPE);
        seen.woke = seen.slain = true;
        seen.setDirty();
    }

    private static void tick(ServerLevel level) {
        if (level.dimension() != UnderContent.UNDERCLAY || level.getGameTime() % LOOK != 0 || level.players().isEmpty()) return;
        BlockPos lair = Lair.at(level);
        if (lair == null) return;
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || p.distanceToSqr(lair.getX() + 0.5, p.getY(), lair.getZ() + 0.5) > WAKES * WAKES || Math.abs(p.getY() - lair.getY()) > 24) continue;
            wake(level, lair);
            return;
        }
    }

    /** Puts Old Crazing in its lair, once in the life of a world. Says whether it did. */
    public static boolean wake(ServerLevel level, BlockPos lair) {
        Seen seen = level.getDataStorage().computeIfAbsent(Seen.TYPE);
        if (seen.woke || !level.isLoaded(lair)) return false;
        // The first free block over the floor: on land from before there was a lair, that is the ground.
        BlockPos.MutableBlockPos at = lair.above().mutable();
        for (int i = 0; i < 40 && !level.getBlockState(at).getCollisionShape(level, at).isEmpty(); i++) at.move(0, 1, 0);
        OldCrazing boss = OLD_CRAZING.create(level, EntitySpawnReason.EVENT);
        if (boss == null) return false;
        boss.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.getRandom().nextFloat() * 360, 0);
        if (!level.addFreshEntity(boss)) return false;
        seen.woke = true;
        seen.setDirty();
        return true;
    }
}

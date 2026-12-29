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
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import org.jspecify.annotations.Nullable;

/**
 * The bosses of the land below as mobs, and when they wake. Old Crazing lies in the {@link Lair} and wakes by itself.
 * The Bottle Kiln is only a mob here: whoever builds the Legion's forts puts it in one. So is the Empress of Kaolin:
 * whoever builds her court puts her in her hall.
 */
public final class Bosses {
    private Bosses() {}

    /** Old Crazing wakes when a player comes this near the middle of its lair. */
    public static final int WAKES = 28;
    /** Ticks between two looks at who is near the lair. */
    private static final int LOOK = 40;

    public static final EntityType<OldCrazing> OLD_CRAZING = entity("old_crazing", EntityType.Builder.of(OldCrazing::new, MobCategory.MONSTER).sized(1.3f, 1.4f).eyeHeight(0.9f).clientTrackingRange(10));
    public static final EntityType<OldCrazing.Part> PART = entity("old_crazing_part", EntityType.Builder.of(OldCrazing.Part::new, MobCategory.MISC).sized(1.1f, 1.1f).eyeHeight(0.6f).noSave().noSummon().clientTrackingRange(10));
    public static final EntityType<BottleKiln> BOTTLE_KILN = entity("bottle_kiln", EntityType.Builder.of(BottleKiln::new, MobCategory.MONSTER).sized(2.0f, 3.6f).eyeHeight(1.6f).fireImmune().clientTrackingRange(10));
    public static final EntityType<Empress> EMPRESS = entity("empress", EntityType.Builder.of(Empress::new, MobCategory.MONSTER).sized(0.8f, 2.6f).eyeHeight(2.25f).fireImmune().clientTrackingRange(10));
    public static final EntityType<Empress.Likeness> LIKENESS = entity("empress_likeness", EntityType.Builder.of(Empress.Likeness::new, MobCategory.MISC).sized(0.8f, 2.6f).eyeHeight(2.25f).fireImmune().noSave().noSummon().clientTrackingRange(10));
    public static final Item OLD_CRAZING_EGG = UnderContent.item("old_crazing_spawn_egg", SpawnEggItem::new, new Item.Properties().spawns(OLD_CRAZING));
    public static final Item BOTTLE_KILN_EGG = UnderContent.item("bottle_kiln_spawn_egg", SpawnEggItem::new, new Item.Properties().spawns(BOTTLE_KILN));
    public static final Item EMPRESS_EGG = UnderContent.item("empress_spawn_egg", SpawnEggItem::new, new Item.Properties().spawns(EMPRESS));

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
        ServerTickEvents.END_LEVEL_TICK.register(Bosses::tick);
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.SPAWN_EGGS).register(out -> {
            out.accept(OLD_CRAZING_EGG);
            out.accept(BOTTLE_KILN_EGG);
            out.accept(EMPRESS_EGG);
        });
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

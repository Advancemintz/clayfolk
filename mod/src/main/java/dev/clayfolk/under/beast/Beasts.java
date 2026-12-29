package dev.clayfolk.under.beast;

import static dev.clayfolk.mini.MiniContent.id;

import dev.clayfolk.city.Placed;
import dev.clayfolk.under.UnderBiomes;
import dev.clayfolk.under.UnderContent;
import dev.clayfolk.under.UnderGenerator;
import java.util.List;
import java.util.Map;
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
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

/**
 * The animals of the land below, soft and baked, and the rule by which they come to be.
 *
 * <p>Nothing here looks at the whole world. Every ten seconds, for each player below, one spot is tried between
 * {@link #NEAREST} and {@link #FARTHEST} blocks away. A herd is born there only if the land is wet, the spot is free,
 * nobody has built near it, fewer than {@link #ROOM} wild beasts live within {@link #AROUND} blocks of it, and fewer
 * than {@link #MOST} within {@link #FAR} blocks of that player. A wild beast that is farther than that from every player is gone.
 *
 * <p>So a player never has more than MOST - 1 and one herd of wild beasts within FAR blocks: twenty-nine in the sixteen by
 * sixteen chunks around them, which is one beast to nine chunks, and a server never has more than that for each player below.
 * Beasts that somebody feeds, tames, names or gives things to are theirs: they stay, and are not counted.
 *
 * <p>The dry lands have the baked animals and the sherdlings, which go for people. There the numbers are smaller:
 * {@link #DRY_ROOM} near a spot and {@link #DRY_MOST} about a player, so fifteen at the very most. And none is born within
 * {@link #QUIET} blocks of a bed, of where a player wakes, or of a town's fire, so that a player can sleep and stand in a town.
 */
public final class Beasts {
    private Beasts() {}

    /** Ticks between two tries for one player. */
    public static final int EVERY = 200;
    /** A herd is born no nearer to a player than this, and no farther. */
    public static final int NEAREST = 24, FARTHEST = 64;
    /** Beasts are counted this far to each side of a spot before a herd is born there. */
    public static final int AROUND = 56;
    /** With this many wild beasts that near, no herd is born: they do not all crowd onto one meadow. */
    public static final int ROOM = 8;
    /** With this many wild beasts within {@link #FAR} of a player, none is born for that player. */
    public static final int MOST = 24;
    /** A wild beast farther than this from every player is gone. */
    public static final int FAR = 128;
    /** The largest herd there is. */
    public static final int LARGEST = 6;
    /** Nobody's building within this many blocks of where a beast is born. */
    private static final int CLEAR = 6;
    /** The same limits as {@link #ROOM} and {@link #MOST}, for the lands whose animals go for people. */
    public static final int DRY_ROOM = 5, DRY_MOST = 12;
    /** Nothing that goes for people is born this near a bed, a place where a player wakes, or a town's fire. */
    public static final int QUIET = 48;

    public static final EntityType<Slipworm> SLIPWORM = type("slipworm", Slipworm::new, 0.5f, 0.3f, 0.2f);
    public static final EntityType<Potbelly> POTBELLY = type("potbelly", Potbelly::new, 0.9f, 0.95f, 0.7f);
    public static final EntityType<Urnback> URNBACK = entity("urnback", EntityType.Builder.of(Urnback::new, MobCategory.CREATURE).sized(1.4f, 1.5f).eyeHeight(0.6f).passengerAttachments(1.42f).clientTrackingRange(10));
    public static final EntityType<ClayPigeon> PIGEON = type("clay_pigeon", ClayPigeon::new, 0.45f, 0.4f, 0.3f);
    public static final EntityType<MarshHound> HOUND = type("marsh_hound", MarshHound::new, 0.7f, 1.0f, 0.85f);
    public static final EntityType<WildLump> LUMP = type("wild_lump", WildLump::new, 0.8f, 0.65f, 0.45f);
    public static final EntityType<Crackhound> CRACKHOUND = hard("crackhound", Crackhound::new, 0.7f, 1.0f, 0.85f);
    public static final EntityType<Steamer> STEAMER = hard("steamer", Steamer::new, 0.9f, 0.95f, 0.7f);
    public static final EntityType<KilnOx> KILN_OX = entity("kiln_ox", EntityType.Builder.of(KilnOx::new, MobCategory.CREATURE).sized(1.4f, 1.5f).eyeHeight(0.6f).clientTrackingRange(10));
    public static final EntityType<Gargoyle> GARGOYLE = hard("gargoyle", Gargoyle::new, 1.1f, 1.0f, 0.7f);
    public static final EntityType<Sherdling> SHERDLING = hard("sherdling", Sherdling::new, 0.6f, 1.7f, 1.45f);
    /** What a steamer spits. */
    public static final EntityType<Steam> STEAM = entity("steam", EntityType.Builder.<Steam>of(Steam::new, MobCategory.MISC).sized(0.3f, 0.3f).noSave().clientTrackingRange(6).updateInterval(2));
    /** The soft ones, born the natural way. */
    public static final List<EntityType<? extends Mob>> SOFT = List.of(SLIPWORM, POTBELLY, URNBACK, PIGEON, HOUND, LUMP);
    /** The King's: every one of them was a soft one once. */
    public static final List<EntityType<? extends Mob>> BAKED = List.of(CRACKHOUND, STEAMER, KILN_OX, GARGOYLE);
    public static final List<EntityType<? extends Mob>> ALL = List.of(SLIPWORM, POTBELLY, URNBACK, PIGEON, HOUND, LUMP, CRACKHOUND, STEAMER, KILN_OX, GARGOYLE, SHERDLING);

    /** An egg for each, for those who play without rules. */
    public static final Map<EntityType<? extends Mob>, Item> EGGS = eggs();

    private static Map<EntityType<? extends Mob>, Item> eggs() {
        Map<EntityType<? extends Mob>, Item> eggs = new java.util.LinkedHashMap<>();
        for (EntityType<? extends Mob> type : ALL) {
            String name = BuiltInRegistries.ENTITY_TYPE.getKey(type).getPath();
            eggs.put(type, UnderContent.item(name + "_spawn_egg", SpawnEggItem::new, new Item.Properties().spawns(type)));
        }
        return eggs;
    }

    /** One kind of herd in a land: how often it is the one that is born, against the others there, and how many it has. */
    public record Herd(EntityType<? extends Mob> type, int weight, int least, int most) {}

    /** What lives where. */
    public static final Map<ResourceKey<Biome>, List<Herd>> LIVES = Map.of(
            UnderBiomes.key("slipmarsh"), List.of(new Herd(SLIPWORM, 30, 2, 3), new Herd(POTBELLY, 25, 3, 5), new Herd(LUMP, 15, 1, 1), new Herd(HOUND, 10, 2, 3), new Herd(PIGEON, 12, 3, 5), new Herd(URNBACK, 8, 1, 2)),
            UnderBiomes.key("coil_downs"), List.of(new Herd(PIGEON, 28, 4, 6), new Herd(POTBELLY, 25, 3, 5), new Herd(URNBACK, 18, 1, 2), new Herd(SLIPWORM, 12, 2, 3), new Herd(HOUND, 10, 2, 3), new Herd(LUMP, 7, 1, 1)),
            UnderBiomes.key("bonedry_flats"), List.of(new Herd(SHERDLING, 100, 1, 2)),
            UnderBiomes.key("shardwastes"), List.of(new Herd(SHERDLING, 60, 1, 3), new Herd(CRACKHOUND, 40, 3, 4)),
            UnderBiomes.key("kilnlands"), List.of(new Herd(CRACKHOUND, 35, 3, 4), new Herd(STEAMER, 25, 1, 2), new Herd(KILN_OX, 20, 1, 2), new Herd(GARGOYLE, 20, 1, 2)));
    /** The lands whose animals go for people. */
    public static final java.util.Set<ResourceKey<Biome>> DRY = java.util.Set.of(UnderBiomes.key("bonedry_flats"), UnderBiomes.key("shardwastes"), UnderBiomes.key("kilnlands"));

    private static <T extends Mob> EntityType<T> type(String name, EntityType.EntityFactory<T> make, float wide, float high, float eyes) {
        return entity(name, EntityType.Builder.of(make, MobCategory.CREATURE).sized(wide, high).eyeHeight(eyes).clientTrackingRange(8));
    }

    /** One that goes for people. */
    private static <T extends Mob> EntityType<T> hard(String name, EntityType.EntityFactory<T> make, float wide, float high, float eyes) {
        return entity(name, EntityType.Builder.of(make, MobCategory.MONSTER).sized(wide, high).eyeHeight(eyes).clientTrackingRange(8));
    }

    private static <T extends net.minecraft.world.entity.Entity> EntityType<T> entity(String name, EntityType.Builder<T> builder) {
        ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, id(name));
        return Registry.register(BuiltInRegistries.ENTITY_TYPE, key, builder.build(key));
    }

    public static void register() {
        FabricDefaultAttributeRegistry.register(SLIPWORM, Slipworm.attributes());
        FabricDefaultAttributeRegistry.register(POTBELLY, Potbelly.attributes());
        FabricDefaultAttributeRegistry.register(URNBACK, Urnback.attributes());
        FabricDefaultAttributeRegistry.register(PIGEON, ClayPigeon.attributes());
        FabricDefaultAttributeRegistry.register(HOUND, MarshHound.attributes());
        FabricDefaultAttributeRegistry.register(LUMP, WildLump.attributes());
        FabricDefaultAttributeRegistry.register(CRACKHOUND, Crackhound.attributes());
        FabricDefaultAttributeRegistry.register(STEAMER, Steamer.attributes());
        FabricDefaultAttributeRegistry.register(KILN_OX, KilnOx.attributes());
        FabricDefaultAttributeRegistry.register(GARGOYLE, Gargoyle.attributes());
        FabricDefaultAttributeRegistry.register(SHERDLING, Sherdling.attributes());
        ServerTickEvents.END_LEVEL_TICK.register(Beasts::tick);
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.SPAWN_EGGS).register(out -> EGGS.values().forEach(out::accept));
    }

    /** How many wild beasts are in this box. */
    public static int wild(ServerLevel level, AABB box) {
        return level.getEntitiesOfClass(Mob.class, box, m -> m instanceof Beast b && m.isAlive() && !b.kept()).size();
    }

    private static void tick(ServerLevel level) {
        if (level.dimension() != UnderContent.UNDERCLAY || level.players().isEmpty() || !level.getGameRules().get(GameRules.SPAWN_MOBS)) return;
        long now = level.getGameTime();
        RandomSource random = level.getRandom();
        for (ServerPlayer p : level.players()) {
            // Each player has a tick of their own, so the work is spread out.
            if ((now + p.getId() * 37L) % EVERY != 0 || p.isSpectator()) continue;
            around(level, p.getX(), p.getZ(), random);
        }
    }

    /** One try for somebody who stands here: a herd somewhere round them, unless they have enough beasts about already. Says how many were born. */
    public static int around(ServerLevel level, double x, double z, RandomSource random) {
        int about = wild(level, new AABB(x - FAR, level.getMinY(), z - FAR, x + FAR, level.getMaxY() + 1, z + FAR));
        if (about >= MOST) return 0;
        double turn = random.nextDouble() * Math.PI * 2, far = NEAREST + random.nextDouble() * (FARTHEST - NEAREST);
        return tryAt(level, BlockPos.containing(x + Math.cos(turn) * far, 0, z + Math.sin(turn) * far), random, about);
    }

    /** Lets a herd be born round this spot on the map if the rules allow it, and says how many were. {@code about} is how many wild beasts the player it is for has about already. */
    public static int tryAt(ServerLevel level, BlockPos spot, RandomSource random, int about) {
        if (!level.isLoaded(spot)) return 0;
        BlockPos at = ground(level, spot.getX(), spot.getZ());
        ResourceKey<Biome> land = level.getBiome(at).unwrapKey().orElse(null);
        List<Herd> lives = land == null ? null : LIVES.get(land);
        if (lives == null || level.hasNearbyAlivePlayer(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, NEAREST)) return 0;
        boolean dry = DRY.contains(land);
        if (dry && about >= DRY_MOST) return 0;
        AABB box = new AABB(at).inflate(AROUND, 512, AROUND);
        if (wild(level, box) >= (dry ? DRY_ROOM : ROOM)) return 0;
        if (dry && quiet(level, at)) return 0;
        int all = 0;
        for (Herd h : lives) all += h.weight;
        int pick = random.nextInt(all);
        Herd herd = lives.get(0);
        for (Herd h : lives) {
            if (pick < h.weight) {
                herd = h;
                break;
            }
            pick -= h.weight;
        }
        int many = herd.least + random.nextInt(herd.most - herd.least + 1), born = 0;
        for (int i = 0; i < many * 3 && born < many; i++) {
            BlockPos here = ground(level, at.getX() + random.nextInt(9) - 4, at.getZ() + random.nextInt(9) - 4);
            if (!fits(level, herd.type, here)) continue;
            Mob mob = herd.type.create(level, EntitySpawnReason.NATURAL);
            if (mob == null) return born;
            mob.snapTo(here.getX() + 0.5, here.getY(), here.getZ() + 0.5, random.nextFloat() * 360, 0);
            mob.finalizeSpawn(level, level.getCurrentDifficultyAt(here), EntitySpawnReason.NATURAL, null);
            if (level.addFreshEntity(mob)) born++;
        }
        return born;
    }

    /**
     * Whether nothing that goes for people may be born here: a bed, a place where a player wakes, or a town's fire is within {@link #QUIET} blocks.
     * The towns themselves say where they are.
     */
    public static boolean quiet(ServerLevel level, BlockPos at) {
        if (level.dimension() == UnderContent.UNDERCLAY && dev.clayfolk.Clayfolk.towns().nearest(at.getX() + 0.5, at.getZ() + 0.5, QUIET) != null) return true;
        for (ServerPlayer p : level.getServer().getPlayerList().getPlayers()) {
            ServerPlayer.RespawnConfig wakes = p.getRespawnConfig();
            if (wakes != null && wakes.respawnData().dimension() == level.dimension() && wakes.respawnData().pos().closerThan(at, QUIET)) return true;
        }
        return level.getPoiManager().getInRange(kind -> kind.is(PoiTypes.HOME), at, QUIET, PoiManager.Occupancy.ANY).findAny().isPresent();
    }

    /**
     * The first free block over the ground, as the land was made. The game's own map of heights is no help below: it knows only its own blocks.
     * Where somebody has dug or built since, {@link #fits} says no.
     */
    private static BlockPos ground(ServerLevel level, int x, int z) {
        if (level.getChunkSource().getGenerator() instanceof UnderGenerator g && g.lands() != null) return new BlockPos(x, g.lands().height(x, z) + 1, z);
        return new BlockPos(x, level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z), z);
    }

    /** Whether one of these can be born here: on firm, dry ground that is loaded, with room for it, and not where somebody has built. */
    public static boolean fits(ServerLevel level, EntityType<?> type, BlockPos at) {
        if (!level.isLoaded(at) || !level.getWorldBorder().isWithinBounds(at)) return false;
        BlockState below = level.getBlockState(at.below());
        if (!below.isFaceSturdy(level, at.below(), net.minecraft.core.Direction.UP) || !level.getFluidState(at).isEmpty()) return false;
        if (!level.noCollision(type.getSpawnAABB(at.getX() + 0.5, at.getY(), at.getZ() + 0.5))) return false;
        return !Placed.near(level, at, CLEAR);
    }
}

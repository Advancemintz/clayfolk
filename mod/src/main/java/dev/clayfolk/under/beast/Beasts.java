package dev.clayfolk.under.beast;

import static dev.clayfolk.mini.MiniContent.id;

import dev.clayfolk.city.Placed;
import dev.clayfolk.under.Grottos;
import dev.clayfolk.under.Lair;
import dev.clayfolk.under.Lands;
import dev.clayfolk.under.UnderBiomes;
import dev.clayfolk.under.UnderContent;
import dev.clayfolk.under.UnderGenerator;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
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
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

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
 *
 * <p>The caves have four animals of their own, and those are counted by themselves. For each player below there is a second
 * try every ten seconds, at the floor of a cave under a spot as far away as the others are: a cave is ground that is open
 * {@link #DEEP} blocks or more under the land. A few are born there if fewer than {@link #GROTTO_ROOM} animals of the caves
 * live within {@link #AROUND} blocks of it and fewer than {@link #GROTTO_MOST} within {@link #FAR} blocks of that player.
 * So a player never has more than GROTTO_MOST - 1 and {@link #GROTTO_LARGEST} of them about: ten, on top of the others.
 * In the Shardwastes one try in three is for sherd crabs on the ground itself, under the same count.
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
    public static final EntityType<GlazeBeetle> BEETLE = type("glaze_beetle", GlazeBeetle::new, 0.6f, 0.4f, 0.25f);
    public static final EntityType<KilnMoth> MOTH = entity("kiln_moth", EntityType.Builder.of(KilnMoth::new, MobCategory.CREATURE).sized(0.5f, 0.4f).eyeHeight(0.2f).fireImmune().clientTrackingRange(8));
    public static final EntityType<SherdCrab> CRAB = type("sherd_crab", SherdCrab::new, 0.6f, 0.5f, 0.3f);
    public static final EntityType<LurkingJar> JAR = hard("lurking_jar", LurkingJar::new, 0.85f, 1.25f, 0.9f);
    /** What a steamer spits. */
    public static final EntityType<Steam> STEAM = entity("steam", EntityType.Builder.<Steam>of(Steam::new, MobCategory.MISC).sized(0.3f, 0.3f).noSave().clientTrackingRange(6).updateInterval(2));
    /** The soft ones, born the natural way. */
    public static final List<EntityType<? extends Mob>> SOFT = List.of(SLIPWORM, POTBELLY, URNBACK, PIGEON, HOUND, LUMP);
    /** The King's: every one of them was a soft one once. */
    public static final List<EntityType<? extends Mob>> BAKED = List.of(CRACKHOUND, STEAMER, KILN_OX, GARGOYLE);
    /** Those of the caves. */
    public static final List<EntityType<? extends Mob>> GROTTO = List.of(BEETLE, MOTH, CRAB, JAR);
    public static final List<EntityType<? extends Mob>> ALL = List.of(SLIPWORM, POTBELLY, URNBACK, PIGEON, HOUND, LUMP, CRACKHOUND, STEAMER, KILN_OX, GARGOYLE, SHERDLING, BEETLE, MOTH, CRAB, JAR);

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
    /** What lives in the caves under every land. Near a pool of glaze it is beetles more often than not. */
    public static final List<Herd> CAVES = List.of(new Herd(BEETLE, 30, 1, 3), new Herd(MOTH, 25, 2, 3), new Herd(CRAB, 25, 1, 2), new Herd(JAR, 20, 1, 1));
    /** The crabs that walk the Shardwastes in the open. */
    private static final Herd CRABS = new Herd(CRAB, 1, 1, 2);
    /** With this many animals of the caves within {@link #AROUND} of a spot none is born there, and with this many within {@link #FAR} of a player none for that player. */
    public static final int GROTTO_ROOM = 4, GROTTO_MOST = 8;
    /** The most of them that are born at once. */
    public static final int GROTTO_LARGEST = 3;
    /** Open ground is a cave when it lies this far under the land or deeper. */
    public static final int DEEP = 5;
    /** Beetles are born more often when a pool of glaze is within this many blocks. */
    public static final int POOL_NEAR = 32;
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
        FabricDefaultAttributeRegistry.register(BEETLE, GlazeBeetle.attributes());
        FabricDefaultAttributeRegistry.register(MOTH, KilnMoth.attributes());
        FabricDefaultAttributeRegistry.register(CRAB, SherdCrab.attributes());
        FabricDefaultAttributeRegistry.register(JAR, LurkingJar.attributes());
        ServerTickEvents.END_LEVEL_TICK.register(Beasts::tick);
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.SPAWN_EGGS).register(out -> EGGS.values().forEach(out::accept));
    }

    /** How many wild beasts are in this box. Those of the caves are not among them. */
    public static int wild(ServerLevel level, AABB box) {
        return level.getEntitiesOfClass(Mob.class, box, m -> m instanceof Beast b && m.isAlive() && !b.kept() && !b.grotto() && !Baked.cold(m)).size();
    }

    /** Whether the King's fire made this kind: the baked animals and the sherdling. */
    public static boolean fired(EntityType<?> type) {
        return BAKED.contains(type) || type == SHERDLING;
    }

    /** How many wild animals of the caves are in this box. */
    public static int grotto(ServerLevel level, AABB box) {
        return level.getEntitiesOfClass(Mob.class, box, m -> m instanceof Beast b && m.isAlive() && !b.kept() && b.grotto()).size();
    }

    /** The nearest block of this kind, {@code reach} blocks each way and {@code up} blocks up and down, or null. */
    public static @Nullable BlockPos nearest(Level level, BlockPos from, int reach, int up, Predicate<BlockState> is) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        BlockPos best = null;
        double far = Double.MAX_VALUE;
        for (int y = -up; y <= up; y++) {
            for (int x = -reach; x <= reach; x++) {
                for (int z = -reach; z <= reach; z++) {
                    double d = x * x + y * y + z * z;
                    if (d >= far) continue;
                    p.set(from.getX() + x, from.getY() + y, from.getZ() + z);
                    if (level.isLoaded(p) && is.test(level.getBlockState(p))) {
                        far = d;
                        best = p.immutable();
                    }
                }
            }
        }
        return best;
    }

    private static void tick(ServerLevel level) {
        if (level.dimension() != UnderContent.UNDERCLAY || level.players().isEmpty() || !level.getGameRules().get(GameRules.SPAWN_MOBS)) return;
        long now = level.getGameTime();
        RandomSource random = level.getRandom();
        for (ServerPlayer p : level.players()) {
            // Each player has a tick of their own, so the work is spread out.
            if ((now + p.getId() * 37L) % EVERY != 0 || p.isSpectator()) continue;
            around(level, p.getX(), p.getZ(), random);
            under(level, p.getX(), p.getZ(), random);
        }
    }

    /** One try for the caves, for somebody who stands here. Says how many were born. */
    public static int under(ServerLevel level, double x, double z, RandomSource random) {
        if (grotto(level, new AABB(x - FAR, level.getMinY(), z - FAR, x + FAR, level.getMaxY() + 1, z + FAR)) >= GROTTO_MOST) return 0;
        double turn = random.nextDouble() * Math.PI * 2, far = NEAREST + random.nextDouble() * (FARTHEST - NEAREST);
        return tryUnder(level, BlockPos.containing(x + Math.cos(turn) * far, 0, z + Math.sin(turn) * far), random);
    }

    /** Lets animals of the caves be born under this spot on the map, or crabs on it in the Shardwastes, if the rules allow it. Says how many were. */
    public static int tryUnder(ServerLevel level, BlockPos spot, RandomSource random) {
        if (!level.isLoaded(spot) || !(level.getChunkSource().getGenerator() instanceof UnderGenerator g) || g.lands() == null) return 0;
        Lands lands = g.lands();
        int x = spot.getX(), z = spot.getZ(), top = lands.height(x, z);
        // Old Crazing has its lair to itself, and so has the King.
        BlockPos lair = Lair.at(lands);
        if (lair != null && Math.hypot(lair.getX() - x, lair.getZ() - z) < Lair.RIM + 8) return 0;
        Lands.Land land = lands.land(x, z);
        if (land == Lands.Land.GREAT_KILN) return 0;
        boolean open = land == Lands.Land.SHARDWASTES && random.nextInt(3) == 0;
        BlockPos at = open ? new BlockPos(x, top + 1, z) : floor(level, x, z, top - DEEP, level.getMinY() + 1, random);
        if (at == null || level.hasNearbyAlivePlayer(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, NEAREST)) return 0;
        if (grotto(level, new AABB(at).inflate(AROUND, 512, AROUND)) >= GROTTO_ROOM) return 0;
        Herd herd = CRABS;
        if (!open) {
            Grottos.Pool pool = Grottos.nearest(lands, x, z, 1);
            boolean glaze = pool != null && pool.at().closerThan(at, POOL_NEAR);
            int all = 0;
            for (Herd h : CAVES) all += h.weight * (glaze && h.type == BEETLE ? 4 : 1);
            int pick = random.nextInt(all);
            for (Herd h : CAVES) {
                herd = h;
                pick -= h.weight * (glaze && h.type == BEETLE ? 4 : 1);
                if (pick < 0) break;
            }
        }
        // The jar goes for people. It keeps away from beds and towns, and from a world at peace.
        if (herd.type == JAR && (level.getDifficulty() == net.minecraft.world.Difficulty.PEACEFUL || quiet(level, at))) return 0;
        int many = herd.least + random.nextInt(herd.most - herd.least + 1), born = 0;
        for (int i = 0; i < many * 3 && born < many; i++) {
            int hx = at.getX() + random.nextInt(7) - 3, hz = at.getZ() + random.nextInt(7) - 3;
            BlockPos here = open ? new BlockPos(hx, lands.height(hx, hz) + 1, hz) : floor(level, hx, hz, Math.min(at.getY() + 2, lands.height(hx, hz) - DEEP), at.getY() - 3, random);
            if (here == null || !fits(level, herd.type, here)) continue;
            Mob mob = herd.type.create(level, EntitySpawnReason.NATURAL);
            if (mob == null) return born;
            mob.snapTo(here.getX() + 0.5, here.getY(), here.getZ() + 0.5, random.nextFloat() * 360, 0);
            mob.finalizeSpawn(level, level.getCurrentDifficultyAt(here), EntitySpawnReason.NATURAL, null);
            if (level.addFreshEntity(mob)) born++;
        }
        return born;
    }

    /** A free block with firm ground under it in this column, between these heights. One of them, if there are more. */
    private static @Nullable BlockPos floor(ServerLevel level, int x, int z, int from, int to, RandomSource random) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, from, z);
        if (!level.isLoaded(p)) return null;
        BlockPos found = null;
        int seen = 0;
        boolean free = level.getBlockState(p).isAir();
        for (int y = from - 1; y >= to - 1; y--) {
            p.setY(y);
            BlockState s = level.getBlockState(p);
            boolean air = s.isAir();
            if (free && !air && s.isFaceSturdy(level, p, net.minecraft.core.Direction.UP) && random.nextInt(++seen) == 0) found = new BlockPos(x, y + 1, z);
            free = air;
        }
        return found;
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
        // Where the King's fire is out, no more of his are born.
        if (fired(herd.type) && Baked.fireOut(level)) return 0;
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

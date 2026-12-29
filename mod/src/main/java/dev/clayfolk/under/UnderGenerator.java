package dev.clayfolk.under;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.clayfolk.under.Lands.Land;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.levelgen.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.structure.StructureSet;

/**
 * Makes the land under the map. {@link Lands} says what lies where and how high. This fills it in: what each land
 * is made of, the caves under all of them, what stands on them, the one {@link Lair}, and the pools of the {@link Grottos}. Everything is worked out from the spot and the
 * seed alone, so a chunk never has to look at its neighbours, and any thread may make any chunk.
 */
public final class UnderGenerator extends ChunkGenerator {
    public static final MapCodec<UnderGenerator> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(BiomeSource.CODEC.fieldOf("biome_source").forGetter(g -> g.biomeSource)).apply(i, i.stable(UnderGenerator::new)));
    /** The land goes from 0 up to this. */
    static final int DEEP = 320;
    /** Caves stay this far under the ground where slip could run into them, and their floors hold slip below this. */
    private static final int COVER = 6, POOLS = 12;

    private static final BlockState AIR = Blocks.AIR.defaultBlockState(), SLIP = Blocks.WATER.defaultBlockState(), BEDROCK = Blocks.BEDROCK.defaultBlockState(), MUD = Blocks.MUD.defaultBlockState(),
            MARL = UnderContent.MARL.defaultBlockState(), UMBER = UnderContent.UMBER.defaultBlockState(), TURF = UnderContent.CLAY_TURF.defaultBlockState(),
            LEATHERHARD = UnderContent.LEATHERHARD.defaultBlockState(), BONEDRY = UnderContent.BONEDRY.defaultBlockState(), SHARDS = UnderContent.SHARDS.defaultBlockState(),
            GROG = UnderContent.GROG.defaultBlockState(), IRONCLAY = UnderContent.IRONCLAY.defaultBlockState(), KAOLIN = UnderContent.KAOLIN.defaultBlockState(),
            REED = UnderContent.REED.defaultBlockState(), COIL = UnderContent.COILED_CLAY.defaultBlockState(), TERRACOTTA = Blocks.TERRACOTTA.defaultBlockState(),
            ORANGE = Blocks.DYED_TERRACOTTA.orange().defaultBlockState(), RED = Blocks.DYED_TERRACOTTA.red().defaultBlockState(), BROWN = Blocks.DYED_TERRACOTTA.brown().defaultBlockState(),
            WHITE = Blocks.DYED_TERRACOTTA.white().defaultBlockState(), CALCITE = Blocks.CALCITE.defaultBlockState(), SNOW = Blocks.SNOW_BLOCK.defaultBlockState(),
            MAGMA = Blocks.MAGMA_BLOCK.defaultBlockState(), YELLOW = Blocks.DYED_TERRACOTTA.yellow().defaultBlockState(), LIGHT_GRAY = Blocks.DYED_TERRACOTTA.lightGray().defaultBlockState();
    /** What broken pots are made of. */
    private static final BlockState[] POTS = {TERRACOTTA, ORANGE, BROWN, RED, YELLOW, LIGHT_GRAY};

    private volatile Lands lands = new Lands(0);

    public UnderGenerator(BiomeSource biomes) {
        super(biomes);
    }

    @Override
    protected MapCodec<? extends ChunkGenerator> codec() {
        return CODEC;
    }

    /** This is where the seed is first known. */
    @Override
    public ChunkGeneratorStructureState createState(HolderLookup<StructureSet> sets, RandomState random, long seed) {
        lands = new Lands(seed);
        if (biomeSource instanceof UnderBiomes b) b.lands = lands;
        return super.createState(sets, random, seed);
    }

    public Lands lands() {
        return lands;
    }

    @Override
    public CompletableFuture<ChunkAccess> buildTerrain(ChunkAccess chunk, Blender blender, RandomState random, StructureManager structures, WorldGenRegion region, Set<Holder<Biome>> biomes) {
        Lands lands = this.lands;
        int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ();
        int[] top = new int[256];
        Land[] land = new Land[256];
        int highest = 0;
        for (int i = 0; i < 256; i++) {
            top[i] = lands.height(x0 + (i & 15), z0 + (i >> 4));
            land[i] = lands.land(x0 + (i & 15), z0 + (i >> 4));
            highest = Math.max(highest, top[i]);
        }
        Caves caves = new Caves(lands, x0, z0, highest);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int i = 0; i < 256; i++) {
            int x = x0 + (i & 15), z = z0 + (i >> 4), h = top[i];
            int roof = roof(h);
            for (int y = 0; y <= h; y++) {
                BlockState s;
                if (y < 5 && (y == 0 || (lands.hash(900 + y, x, z) & 7) < 6 - y)) s = BEDROCK;
                else if (y > 5 && y <= roof && caves.open(i & 15, y, i >> 4)) s = y < POOLS ? SLIP : AIR;
                else s = made(lands, land[i], x, y, z, h);
                if (s != AIR) chunk.setBlockState(at.set(x, y, z), s);
            }
            for (int y = h + 1; y < Lands.SLIP; y++) chunk.setBlockState(at.set(x, y, z), SLIP);
            if (land[i] == Land.SLIPMARSH || land[i] == Land.COIL_DOWNS) reed(lands, chunk, at, land[i], x, z, h);
        }
        stands(lands, chunk, x0, z0, at);
        Lair.lay(lands, chunk, x0, z0, at);
        Grottos.lay(lands, chunk, x0, z0, at);
        return CompletableFuture.completedFuture(chunk);
    }

    /** How high caves come under ground of this height. Where slip stands on the ground or near it, no cave comes up to it. */
    static int roof(int ground) {
        return ground <= Lands.SLIP + 2 ? ground - COVER : ground;
    }

    /** A hall is where this is more than {@link #HALL}. The caves work it out every fourth block and fill in between. */
    static float hall(Lands lands, double x, double y, double z) {
        return (float) (lands.noise(202, x / 74, y / 36, z / 74) + 0.25 * lands.noise(203, x / 19, y / 14, z / 19));
    }

    static final float HALL = 0.5f;

    /** What the ground is made of at a spot that is not a cave. */
    private static BlockState made(Lands lands, Land land, int x, int y, int z, int h) {
        int d = h - y;
        return switch (land) {
            case SLIPMARSH -> blob(lands, 100, x, y, z, 9, 0.50) && d < 14 ? UMBER : d < 3 ? MUD : MARL;
            case COIL_DOWNS -> blob(lands, 100, x, y, z, 9, 0.56) && d > 0 && d < 18 ? UMBER : d == 0 ? h < Lands.SLIP ? MUD : TURF : MARL;
            case LEATHERHARD_STEPPE -> {
                if (d > 1 && d < 16 && blob(lands, 101, x, y, z, 7, 0.68)) yield GROG;
                if (d >= 30) yield MARL;
                // Bands, which the canyons show.
                int band = Math.floorMod(y + (int) Math.round(2 * lands.noise(33, x / 60.0, z / 60.0)), 9);
                yield d > 0 && band == 0 ? BROWN : d > 0 && band == 4 ? YELLOW : LEATHERHARD;
            }
            case BONEDRY_FLATS -> d < 4 ? BONEDRY : d < 9 ? LEATHERHARD : MARL;
            case SHARDWASTES -> d > 0 && d < 12 && blob(lands, 101, x, y, z, 8, 0.52) ? GROG : d < 5 ? SHARDS : d < 10 ? LEATHERHARD : MARL;
            case KILNLANDS -> {
                if (d > 2 && d < 24 && blob(lands, 102, x, y, z, 7, 0.60)) yield IRONCLAY;
                // A red line under each terrace.
                yield d < 3 ? Math.floorMod(y, 5) == 3 && d > 0 ? RED : ORANGE : d < 40 && Math.floorMod(y, 11) == 0 ? BROWN : TERRACOTTA;
            }
            case KAOLIN_HEIGHTS -> {
                if (d > 1 && d < 30 && blob(lands, 103, x, y, z, 6, 0.66)) yield KAOLIN;
                if (d == 0 && h > 150) yield SNOW;
                yield Math.floorMod(y + (int) Math.round(3 * lands.noise(73, x / 40.0, z / 40.0)), 6) == 0 ? WHITE : CALCITE;
            }
            case GREAT_KILN -> d == 0 && lands.noise(81, x / 6.0, z / 6.0) > 0.45 ? MAGMA : d < 4 ? RED : TERRACOTTA;
        };
    }

    /** Whether a lump of something lies here. Lumps are about as wide as {@code size}, and rarer the higher {@code over} is. */
    private static boolean blob(Lands lands, int channel, int x, int y, int z, double size, double over) {
        return lands.noise(channel, x / size, y / size, z / size) > over;
    }

    /** Reeds where the ground is just above the slip, thick in the marsh and thin on the downs. */
    private static void reed(Lands lands, ChunkAccess chunk, BlockPos.MutableBlockPos at, Land land, int x, int z, int h) {
        if (h < Lands.SLIP - 1 || h > Lands.SLIP + 30) return;
        double thick = land == Land.SLIPMARSH ? 0.22 + 0.3 * lands.noise(13, x / 24.0, z / 24.0) : 0.03 + 0.05 * lands.noise(13, x / 24.0, z / 24.0);
        if ((lands.hash(901, x, z) >>> 40) / (double) (1 << 24) >= thick) return;
        BlockState on = chunk.getBlockState(at.set(x, h, z));
        if (on == MUD || on == TURF || on == UMBER || on == MARL) chunk.setBlockState(at.set(x, h + 1, z), REED);
    }

    /** How wide the squares are that one thing stands in, for each kind of thing. */
    private static final int TREES = 11, BIG_POTS = 44, SPIRES = 21;

    /** What stands on the land: coil trees, great broken pots and spires. Only the part that is in this chunk. */
    private static void stands(Lands lands, ChunkAccess chunk, int x0, int z0, BlockPos.MutableBlockPos at) {
        for (int i = Math.floorDiv(x0 - 6, TREES); i <= Math.floorDiv(x0 + 21, TREES); i++) {
            for (int j = Math.floorDiv(z0 - 6, TREES); j <= Math.floorDiv(z0 + 21, TREES); j++) tree(lands, chunk, x0, z0, at, i, j);
        }
        for (int i = Math.floorDiv(x0 - 16, BIG_POTS); i <= Math.floorDiv(x0 + 31, BIG_POTS); i++) {
            for (int j = Math.floorDiv(z0 - 16, BIG_POTS); j <= Math.floorDiv(z0 + 31, BIG_POTS); j++) pot(lands, chunk, x0, z0, at, i, j);
        }
        for (int i = Math.floorDiv(x0 - 5, SPIRES); i <= Math.floorDiv(x0 + 20, SPIRES); i++) {
            for (int j = Math.floorDiv(z0 - 5, SPIRES); j <= Math.floorDiv(z0 + 20, SPIRES); j++) spire(lands, chunk, x0, z0, at, i, j);
        }
    }

    private static double unit(long hash, int part) {
        return (hash >>> part * 12 & 0xFFF) / 4096.0;
    }

    private static void put(ChunkAccess chunk, int x0, int z0, BlockPos.MutableBlockPos at, int x, int y, int z, BlockState s) {
        if (x < x0 || x > x0 + 15 || z < z0 || z > z0 + 15 || y < 1 || y >= DEEP) return;
        chunk.setBlockState(at.set(x, y, z), s);
    }

    /**
     * A coil tree: a stem of coiled clay with a pot of it on top, open to the sky. Woods where the land says so,
     * and one here and there elsewhere on the downs.
     */
    private static void tree(Lands lands, ChunkAccess chunk, int x0, int z0, BlockPos.MutableBlockPos at, int i, int j) {
        long hash = lands.hash(910, i, j);
        int x = i * TREES + 2 + (int) (unit(hash, 0) * (TREES - 4)), z = j * TREES + 2 + (int) (unit(hash, 1) * (TREES - 4));
        if (lands.land(x, z) != Land.COIL_DOWNS) return;
        int h = lands.height(x, z);
        double wood = lands.noise(22, x / 150.0, z / 150.0);
        if (h < Lands.SLIP || unit(hash, 2) > (wood > 0.05 ? 0.8 : 0.12)) return;
        // No tree on a slope.
        if (Math.abs(lands.height(x + 2, z) - h) > 2 || Math.abs(lands.height(x, z + 2) - h) > 2) return;
        int stem = 3 + (int) (unit(hash, 3) * 6), wide = 1 + (int) (unit(hash, 4) * 2.4);
        BlockState up = COIL.setValue(RotatedPillarBlock.AXIS, Direction.Axis.Y);
        for (int y = h + 1; y <= h + stem; y++) put(chunk, x0, z0, at, x, y, z, up);
        // The pot: rings that widen and close again.
        int tall = wide * 2 + 1;
        for (int k = 0; k < tall; k++) {
            double r = 0.6 + wide * Math.sin(Math.PI * (k + 0.6) / (tall + 0.4));
            int reach = (int) Math.ceil(r);
            for (int dx = -reach; dx <= reach; dx++) {
                for (int dz = -reach; dz <= reach; dz++) {
                    double far = Math.sqrt(dx * dx + dz * dz);
                    // Solid at the bottom, a wall above.
                    if (far <= r && (k == 0 || far > r - 1.05)) put(chunk, x0, z0, at, x + dx, h + stem + 1 + k, z + dz, COIL);
                }
            }
        }
    }

    /** One of the great pots of the Shardwastes, half in the ground and broken open. */
    private static void pot(Lands lands, ChunkAccess chunk, int x0, int z0, BlockPos.MutableBlockPos at, int i, int j) {
        long hash = lands.hash(920, i, j);
        if (unit(hash, 0) > 0.55) return;
        double r = 4 + unit(hash, 1) * 9;
        int x = i * BIG_POTS + 14 + (int) (unit(hash, 2) * (BIG_POTS - 28)), z = j * BIG_POTS + 14 + (int) (unit(hash, 3) * (BIG_POTS - 28));
        if (lands.land(x, z) != Land.SHARDWASTES) return;
        // How deep it sits, and the slant it broke along.
        double y = lands.height(x, z) + r * (unit(hash, 4) * 0.9 - 0.45);
        long more = lands.hash(921, i, j);
        double turn = unit(more, 0) * Math.PI * 2, tilt = 0.3 + unit(more, 1) * 0.9, cut = (unit(more, 2) - 0.35) * r;
        double nx = Math.cos(turn) * Math.sin(tilt), ny = Math.cos(tilt), nz = Math.sin(turn) * Math.sin(tilt);
        BlockState clay = POTS[(int) (unit(more, 3) * POTS.length)];
        int reach = (int) Math.ceil(r);
        for (int px = Math.max(x0, x - reach); px <= Math.min(x0 + 15, x + reach); px++) {
            for (int pz = Math.max(z0, z - reach); pz <= Math.min(z0 + 15, z + reach); pz++) {
                int ground = lands.height(px, pz);
                for (int py = Math.max(ground - 2, (int) (y - reach)); py <= y + reach; py++) {
                    double dx = px - x, dy = (py - y) * 0.85, dz = pz - z, far = Math.sqrt(dx * dx + dy * dy + dz * dz);
                    if (far > r || far < r - 1.3 || dx * nx + (py - y) * ny + dz * nz > cut) continue;
                    put(chunk, x0, z0, at, px, py, pz, clay);
                }
            }
        }
    }

    /** A thin white spire of the Heights. */
    private static void spire(Lands lands, ChunkAccess chunk, int x0, int z0, BlockPos.MutableBlockPos at, int i, int j) {
        long hash = lands.hash(930, i, j);
        if (unit(hash, 0) > 0.3) return;
        int x = i * SPIRES + 4 + (int) (unit(hash, 1) * (SPIRES - 8)), z = j * SPIRES + 4 + (int) (unit(hash, 2) * (SPIRES - 8));
        if (lands.land(x, z) != Land.KAOLIN_HEIGHTS) return;
        int h = lands.height(x, z), tall = 12 + (int) (unit(hash, 3) * 34);
        double wide = 1.2 + unit(hash, 4) * 1.6;
        for (int k = -3; k <= tall; k++) {
            double r = wide * (1 - Math.max(0, k) / (double) tall) + 0.35;
            int reach = (int) Math.ceil(r);
            for (int dx = -reach; dx <= reach; dx++) {
                for (int dz = -reach; dz <= reach; dz++) {
                    if (dx * dx + dz * dz <= r * r) put(chunk, x0, z0, at, x + dx, h + k, z + dz, k % 7 == 6 ? CALCITE : WHITE);
                }
            }
        }
    }

    /**
     * The caves of one chunk: winding tunnels, and halls where the land is thick enough. Worked out every fourth
     * block and filled in between, which is close enough for anything this wide and many times as quick.
     */
    private static final class Caves {
        private static final int STEP = 4;
        private final float[] tunnelA, tunnelB, hall;
        private final int layers;

        Caves(Lands lands, int x0, int z0, int highest) {
            layers = highest / STEP + 2;
            tunnelA = new float[25 * layers];
            tunnelB = new float[25 * layers];
            hall = new float[25 * layers];
            for (int i = 0; i < 5; i++) {
                for (int j = 0; j < 5; j++) {
                    for (int k = 0; k < layers; k++) {
                        double x = x0 + i * STEP, y = k * STEP, z = z0 + j * STEP;
                        int at = (i * 5 + j) * layers + k;
                        tunnelA[at] = (float) lands.noise(200, x / 52, y / 30, z / 52);
                        tunnelB[at] = (float) lands.noise(201, x / 52, y / 30, z / 52);
                        hall[at] = UnderGenerator.hall(lands, x, y, z);
                    }
                }
            }
        }

        private float at(float[] of, int x, int y, int z) {
            int i = x / STEP, j = z / STEP, k = y / STEP;
            float u = (x % STEP) / (float) STEP, w = (z % STEP) / (float) STEP, v = (y % STEP) / (float) STEP;
            int a = (i * 5 + j) * layers + k, b = a + 5 * layers, c = a + layers, d = b + layers;
            float low = lerp(w, lerp(u, of[a], of[b]), lerp(u, of[c], of[d]));
            float high = lerp(w, lerp(u, of[a + 1], of[b + 1]), lerp(u, of[c + 1], of[d + 1]));
            return lerp(v, low, high);
        }

        private static float lerp(float t, float a, float b) {
            return a + t * (b - a);
        }

        /** With x and z counted from the chunk's corner. */
        boolean open(int x, int y, int z) {
            float a = at(tunnelA, x, y, z), b = at(tunnelB, x, y, z);
            return a * a + b * b < 0.0052f || at(hall, x, y, z) > HALL;
        }
    }

    @Override
    public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor level, RandomState random) {
        int h = lands.height(x, z), low = level.getMinY();
        NoiseColumn column = new NoiseColumn(low, Math.max(h, Lands.SLIP) - low + 1);
        for (int y = Math.max(low, 0); y <= h; y++) column.setSolid(y);
        for (int y = h + 1; y < Lands.SLIP; y++) column.setFluid(y, SLIP);
        return column;
    }

    @Override
    public void addDebugScreenInfo(BiConsumer<String, String> fact, RandomState random, BlockPos feet, SamplerContext context) {
        fact.accept("Underclay", lands.land(feet.getX(), feet.getZ()).id() + ", the Great Kiln is at " + lands.kilnX + " " + lands.kilnZ);
    }

    @Override
    public void spawnOriginalMobs(WorldGenRegion region) {}

    @Override
    public int getGenDepth() {
        return DEEP;
    }

    @Override
    public int getSeaLevel() {
        return Lands.SLIP;
    }

    @Override
    public int getMinY() {
        return 0;
    }
}

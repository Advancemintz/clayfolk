package dev.clayfolk.under;

import java.util.Locale;

/**
 * Which land lies where under the map, and how high the ground is. It depends on the seed and on nothing else, so
 * it can be asked from any thread and gives the same answer every time.
 *
 * <p>The Great Kiln stands far from where a world starts. Around it the lands lie in rings, drier and more baked
 * the nearer they are. Everything else is wet: marsh and downs, without end.
 */
public final class Lands {
    public enum Land {
        SLIPMARSH, COIL_DOWNS, LEATHERHARD_STEPPE, BONEDRY_FLATS, SHARDWASTES, KILNLANDS, KAOLIN_HEIGHTS, GREAT_KILN;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** The slip stands up to just under this, as the sea does above. */
    public static final int SLIP = 63;
    /** The lowest and highest the ground gets. */
    public static final int LOW = 40, HIGH = 230;
    /** Blocks from the middle of the map to the Great Kiln. */
    public static final int KILN_FAR = 6000;
    /** Where each ring ends, from the Great Kiln outward, and what lies in it. Beyond the last all is wet. */
    private static final int[] RINGS = {260, 1300, 2100, 2600, 3400};
    private static final Land[] ALL = Land.values();
    private static final Land[] IN_RING = {Land.GREAT_KILN, Land.KILNLANDS, Land.SHARDWASTES, Land.BONEDRY_FLATS, Land.LEATHERHARD_STEPPE};
    /** Lands run into each other over twice this many blocks. */
    private static final double BLEND = 70;
    /** The Kaolin Heights are a wedge behind the Great Kiln, this many degrees to each side, between these distances. */
    private static final double WEDGE = 38, WEDGE_NEAR = 420, WEDGE_FAR = 3100;

    final long seed;
    public final int kilnX, kilnZ;
    /** Which way the Kiln lies from the middle. */
    private final double ahead;

    public Lands(long seed) {
        this.seed = seed;
        ahead = unit(mix(seed, 0x4B11, 0)) * Math.PI * 2;
        kilnX = (int) Math.round(Math.cos(ahead) * KILN_FAR);
        kilnZ = (int) Math.round(Math.sin(ahead) * KILN_FAR);
    }

    /** What was worked out last, for each thread by itself: the same spots are asked for many times over. */
    private static final class Cache {
        final long[] key = new long[4096];
        final int[] value = new int[4096];
        Lands of;
    }

    private static final ThreadLocal<Cache> CACHE = ThreadLocal.withInitial(Cache::new);

    /** The height, and in the lowest four bits the land. */
    private int at(int x, int z) {
        Cache c = CACHE.get();
        if (c.of != this) {
            c.of = this;
            java.util.Arrays.fill(c.key, Long.MIN_VALUE);
        }
        long k = (long) x << 32 | z & 0xFFFFFFFFL;
        int slot = (int) (k * 0x9E3779B97F4A7C15L >>> 52);
        if (c.key[slot] != k) {
            c.key[slot] = k;
            c.value[slot] = work(x, z);
        }
        return c.value[slot];
    }

    public Land land(int x, int z) {
        return ALL[at(x, z) & 15];
    }

    /** The topmost solid block of the ground. */
    public int height(int x, int z) {
        return at(x, z) >> 4;
    }

    private int work(int x, int z) {
        double dx = x - kilnX, dz = z - kilnZ;
        double r = Math.sqrt(dx * dx + dz * dz) + 130 * noise(1, x / 420.0, z / 420.0) + 30 * noise(2, x / 90.0, z / 90.0);
        // The ring, and the next one out if this is where they meet.
        int ring = 0;
        while (ring < RINGS.length && r >= RINGS[ring]) ring++;
        Land a = ring < RINGS.length ? IN_RING[ring] : null, b = null;
        double f = 0;
        if (ring < RINGS.length && RINGS[ring] - r < BLEND) {
            b = ring + 1 < RINGS.length ? IN_RING[ring + 1] : null;
            f = smooth(0.5 - (RINGS[ring] - r) / (2 * BLEND));
            if (ring + 1 == RINGS.length) f = Math.max(f, 1e-9); // the far side is wet
        } else if (ring > 0 && r - RINGS[ring - 1] < BLEND) {
            b = a;
            a = IN_RING[ring - 1];
            f = smooth(0.5 + (r - RINGS[ring - 1]) / (2 * BLEND));
        }
        boolean wetA = a == null && (ring == RINGS.length), wetB = f > 0 && b == null;
        // Wet land is marsh or downs.
        double marsh = 0;
        if (wetA || wetB) marsh = smooth(0.5 - (noise(3, x / 700.0, z / 700.0) + 0.3 * noise(4, x / 180.0, z / 180.0)) / 0.24);
        Land wet = marsh > 0.5 ? Land.SLIPMARSH : Land.COIL_DOWNS;
        Land first = wetA ? wet : a, second = wetB ? wet : b;
        Land land = f > 0.5 && second != null ? second : first;
        // The Heights lie over the rings they cross.
        double wedge = wedge(dx, dz, r);
        if (wedge > 0.5) land = Land.KAOLIN_HEIGHTS;
        double h = wetA ? wet(x, z, marsh) : ground(a, x, z);
        if (f > 0) h += f * ((wetB ? wet(x, z, marsh) : ground(b, x, z)) - h);
        if (wedge > 0) h += wedge * (ground(Land.KAOLIN_HEIGHTS, x, z) - h);
        return (int) Math.floor(Math.clamp(h, LOW, HIGH)) << 4 | land.ordinal();
    }

    /** How much a spot belongs to the Kaolin Heights, from 0 to 1. */
    private double wedge(double dx, double dz, double r) {
        if (r < WEDGE_NEAR - BLEND || r > WEDGE_FAR + BLEND) return 0;
        double off = Math.abs(Math.toDegrees(Math.atan2(dz, dx) - ahead) + 7 * noise(5, dx / 260.0, dz / 260.0)) % 360;
        if (off > 180) off = 360 - off;
        double side = smooth(0.5 + (WEDGE - off) / 10);
        return side == 0 ? 0 : side * smooth(0.5 + (r - WEDGE_NEAR) / (2 * BLEND)) * smooth(0.5 + (WEDGE_FAR - r) / (2 * BLEND));
    }

    private double wet(int x, int z, double marsh) {
        double h = marsh < 1 ? ground(Land.COIL_DOWNS, x, z) : 0;
        return marsh > 0 ? h + marsh * (ground(Land.SLIPMARSH, x, z) - h) : h;
    }

    /** How high one land would be here if it were all there is. */
    private double ground(Land land, int x, int z) {
        return switch (land) {
            case SLIPMARSH -> {
                // About half of it under shallow slip, and channels that run through it.
                double h = SLIP + 0.1 + 3.0 * noise(10, x / 46.0, z / 46.0) + 1.2 * noise(11, x / 15.0, z / 15.0);
                double channel = Math.abs(noise(12, x / 170.0, z / 170.0));
                yield channel < 0.08 ? h - (0.08 - channel) / 0.08 * 6 : h;
            }
            case COIL_DOWNS -> SLIP + 7 + 13 * noise(20, x / 280.0, z / 280.0) + 5 * noise(21, x / 85.0, z / 85.0) + coil(x, z);
            case LEATHERHARD_STEPPE -> {
                // A plateau, cut by canyons with steep sides.
                double h = 88 + 5 * noise(30, x / 210.0, z / 210.0) + 1.5 * noise(31, x / 40.0, z / 40.0);
                double canyon = Math.abs(noise(32, x / 190.0, z / 190.0));
                yield h - smooth((0.13 - canyon) / 0.07) * 24;
            }
            case BONEDRY_FLATS -> 80 + 1.3 * noise(40, x / 70.0, z / 70.0);
            case SHARDWASTES -> 77 + 9 * Math.abs(noise(50, x / 75.0, z / 75.0)) + 3 * noise(51, x / 24.0, z / 24.0) + 6 * noise(52, x / 300.0, z / 300.0);
            case KILNLANDS -> {
                // Terraces: flat steps five blocks apart, with short slopes between.
                double h = 88 + 24 * noise(60, x / 260.0, z / 260.0) + 4 * noise(61, x / 70.0, z / 70.0);
                double step = Math.floor(h / 5), part = h / 5 - step;
                yield (step + smooth((part - 0.4) / 0.2)) * 5;
            }
            case KAOLIN_HEIGHTS -> {
                double h = 118 + 62 * Math.abs(noise(70, x / 230.0, z / 230.0)) + 18 * noise(71, x / 60.0, z / 60.0);
                double step = Math.floor(h / 9), part = h / 9 - step;
                yield (step + smooth((part - 0.3) / 0.4)) * 9 + 2 * noise(72, x / 20.0, z / 20.0);
            }
            case GREAT_KILN -> 92 + 1.5 * noise(80, x / 50.0, z / 50.0);
        };
    }

    /**
     * The mounds of the downs. Each is a coil: a ridge that winds round it from foot to top. One to a square of
     * this many blocks, where there is one at all.
     */
    private static final int COIL = 112;

    private double coil(int x, int z) {
        double best = 0;
        int cx = Math.floorDiv(x, COIL), cz = Math.floorDiv(z, COIL);
        for (int i = cx - 1; i <= cx + 1; i++) {
            for (int j = cz - 1; j <= cz + 1; j++) {
                long cell = mix(seed, i * 0x9E3779B97F4A7C15L + j, 0xC011);
                if (unit(cell) < 0.35) continue;
                double mx = (i + 0.2 + 0.6 * unit(mix(cell, 1, 0))) * COIL, mz = (j + 0.2 + 0.6 * unit(mix(cell, 2, 0))) * COIL;
                double wide = 26 + 22 * unit(mix(cell, 3, 0)), tall = 9 + 15 * unit(mix(cell, 4, 0));
                double d = Math.hypot(x - mx, z - mz);
                if (d >= wide) continue;
                double in = 1 - d / wide, turn = Math.atan2(z - mz, x - mx) + (unit(mix(cell, 5, 0)) < 0.5 ? 1 : -1) * d * 0.55;
                best = Math.max(best, tall * in * in * (3 - 2 * in) + 1.7 * in * Math.max(0, Math.cos(turn)));
            }
        }
        return best;
    }

    /** From 0 below 0 to 1 above 1, with no kink at either end. */
    static double smooth(double t) {
        return t <= 0 ? 0 : t >= 1 ? 1 : t * t * (3 - 2 * t);
    }

    // Noise of our own, so that the land does not change when the game's does.

    private static long mix(long a, long b, long c) {
        long z = a + b * 0x9E3779B97F4A7C15L + c * 0xD6E8FEB86659FD93L;
        z = (z ^ z >>> 30) * 0xBF58476D1CE4E5B9L;
        z = (z ^ z >>> 27) * 0x94D049BB133111EBL;
        return z ^ z >>> 31;
    }

    /** From 0 to 1. */
    private static double unit(long hash) {
        return (hash >>> 11) * 0x1.0p-53;
    }

    private double corner(int channel, int ix, int iz, double fx, double fz) {
        long h = mix(seed + channel, ix, iz);
        double angle = unit(h) * Math.PI * 2;
        return Math.cos(angle) * fx + Math.sin(angle) * fz;
    }

    /** Smooth, from about -1 to 1, and 0 on average. Each channel is a different one. */
    public double noise(int channel, double x, double z) {
        int ix = (int) Math.floor(x), iz = (int) Math.floor(z);
        double fx = x - ix, fz = z - iz, u = fade(fx), v = fade(fz);
        double a = corner(channel, ix, iz, fx, fz), b = corner(channel, ix + 1, iz, fx - 1, fz);
        double c = corner(channel, ix, iz + 1, fx, fz - 1), d = corner(channel, ix + 1, iz + 1, fx - 1, fz - 1);
        return (a + u * (b - a) + v * (c + u * (d - c) - (a + u * (b - a)))) * 1.5;
    }

    private static final double[][] EDGES = {{1, 1, 0}, {-1, 1, 0}, {1, -1, 0}, {-1, -1, 0}, {1, 0, 1}, {-1, 0, 1}, {1, 0, -1}, {-1, 0, -1}, {0, 1, 1}, {0, -1, 1}, {0, 1, -1}, {0, -1, -1}};

    private double corner(int channel, int ix, int iy, int iz, double fx, double fy, double fz) {
        double[] g = EDGES[(int) Long.remainderUnsigned(mix(seed + channel, ix * 0x632BE59BD9B4E019L + iy, iz), 12)];
        return g[0] * fx + g[1] * fy + g[2] * fz;
    }

    /** The same in three directions, for what is under the ground. */
    public double noise(int channel, double x, double y, double z) {
        int ix = (int) Math.floor(x), iy = (int) Math.floor(y), iz = (int) Math.floor(z);
        double fx = x - ix, fy = y - iy, fz = z - iz, u = fade(fx), v = fade(fy), w = fade(fz);
        double low = lerp(v, lerp(u, corner(channel, ix, iy, iz, fx, fy, fz), corner(channel, ix + 1, iy, iz, fx - 1, fy, fz)),
                lerp(u, corner(channel, ix, iy + 1, iz, fx, fy - 1, fz), corner(channel, ix + 1, iy + 1, iz, fx - 1, fy - 1, fz)));
        double high = lerp(v, lerp(u, corner(channel, ix, iy, iz + 1, fx, fy, fz - 1), corner(channel, ix + 1, iy, iz + 1, fx - 1, fy, fz - 1)),
                lerp(u, corner(channel, ix, iy + 1, iz + 1, fx, fy - 1, fz - 1), corner(channel, ix + 1, iy + 1, iz + 1, fx - 1, fy - 1, fz - 1)));
        return lerp(w, low, high);
    }

    private static double lerp(double t, double a, double b) {
        return a + t * (b - a);
    }

    private static double fade(double t) {
        return t * t * t * (t * (t * 6 - 15) + 10);
    }

    /** A number that is always the same for a spot, for what is scattered over the land. */
    public long hash(int channel, int x, int z) {
        return mix(seed + channel, x, z);
    }
}

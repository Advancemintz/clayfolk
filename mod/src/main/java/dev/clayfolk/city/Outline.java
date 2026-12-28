package dev.clayfolk.city;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/**
 * The shape of a wall around a city: how far out it is each way from the
 * middle, with straight lines between. It starts to the east and goes on
 * towards the south.
 */
record Outline(double x, double z, List<Float> r) {
    /** Enough to walk around by, and few enough to send. */
    static final int COARSE = 32;
    /** Enough to build by. */
    static final int FINE = 64;

    /** A round one, with everything within {@code r} inside. */
    static Outline circle(double x, double z, double r) {
        double[] all = new double[COARSE];
        Arrays.fill(all, r / Math.cos(Math.PI / COARSE));
        return of(x, z, all);
    }

    static Outline of(double x, double z, double[] r) {
        List<Float> all = new ArrayList<>(r.length);
        for (double v : r) all.add((float) v);
        return new Outline(x, z, List.copyOf(all));
    }

    /** Close around a line of blocks, with a block to spare. */
    static Outline around(BlockPos center, List<BlockPos> line) {
        double x = center.getX() + 0.5, z = center.getZ() + 0.5;
        double[] far = new double[COARSE], out = new double[COARSE];
        for (BlockPos p : line) {
            double dx = p.getX() + 0.5 - x, dz = p.getZ() + 0.5 - z, off = Math.hypot(dx, dz);
            int k = (int) (turn(dx, dz) / (Math.PI * 2) * COARSE) % COARSE;
            // The lines to both corners of this part have to stay outside it.
            for (int c : new int[] {k, (k + 1) % COARSE}) far[c] = Math.max(far[c], off);
        }
        for (int k = 0; k < COARSE; k++) {
            double r = far[k];
            // Nothing here: go on from what there is on both sides.
            for (int i = 1; r == 0 && i < COARSE; i++) r = Math.max(far[(k + i) % COARSE], far[Math.floorMod(k - i, COARSE)]);
            out[k] = (r + 1) / Math.cos(Math.PI / COARSE);
        }
        return of(x, z, out);
    }

    /** From 0 to a whole turn. */
    static double turn(double dx, double dz) {
        double a = Math.atan2(dz, dx);
        return a < 0 ? a + Math.PI * 2 : a;
    }

    int corners() {
        return r.size();
    }

    double most() {
        double out = 0;
        for (float v : r) out = Math.max(out, v);
        return out;
    }

    double angle(int k) {
        return Math.PI * 2 * k / r.size();
    }

    /** How far out it is this way. */
    double at(double angle) {
        int n = r.size();
        double step = Math.PI * 2 / n, a = angle / step;
        int k = (int) Math.floor(a);
        double t = (a - k) * step, p = r.get(Math.floorMod(k, n)), q = r.get(Math.floorMod(k + 1, n));
        return p * q * Math.sin(step) / (p * Math.sin(t) + q * Math.sin(step - t));
    }

    double at(double px, double pz) {
        return at(turn(px - x, pz - z));
    }

    /** Blocks to the middle. */
    double off(double px, double pz) {
        return Math.hypot(px - x, pz - z);
    }

    /** Whether a place is inside, at least {@code by} from it. */
    boolean in(double px, double pz, double by) {
        return off(px, pz) < at(px, pz) - by;
    }

    boolean in(Vec3 p) {
        return in(p.x, p.z, 0);
    }

    Vec3 corner(int k, double wider) {
        double a = angle(k), d = r.get(Math.floorMod(k, r.size())) + wider;
        return new Vec3(x + Math.cos(a) * d, 0, z + Math.sin(a) * d);
    }

    /** The spot on it this way. */
    Vec3 spot(double angle, double wider) {
        double d = at(angle) + wider;
        return new Vec3(x + Math.cos(angle) * d, 0, z + Math.sin(angle) * d);
    }

    /** Whether it sticks out at this corner, and does not only bend in. */
    boolean juts(int k) {
        Vec3 a = corner(k - 1, 0), b = corner(k, 0), c = corner(k + 1, 0);
        return (b.x - a.x) * (c.z - b.z) - (b.z - a.z) * (c.x - b.x) > 1e-6;
    }

    /** Where a straight line first and last crosses it, from 0 to 1. Null if it does not. */
    double[] crossed(Vec3 a, Vec3 b) {
        // Most are nowhere near.
        double dx = b.x - a.x, dz = b.z - a.z, len = dx * dx + dz * dz, most = most();
        double near = len == 0 ? 0 : Math.clamp(((x - a.x) * dx + (z - a.z) * dz) / len, 0, 1);
        if (off(a.x + dx * near, a.z + dz * near) > most) return null;
        double first = 2, last = -1;
        Vec3 p = corner(r.size() - 1, 0);
        for (int k = 0; k < r.size(); k++) {
            Vec3 q = corner(k, 0);
            double ex = q.x - p.x, ez = q.z - p.z, det = dx * ez - dz * ex;
            if (Math.abs(det) > 1e-9) {
                double t = ((p.x - a.x) * ez - (p.z - a.z) * ex) / det, u = ((p.x - a.x) * dz - (p.z - a.z) * dx) / det;
                if (t >= 0 && t <= 1 && u >= -1e-6 && u <= 1 + 1e-6) {
                    first = Math.min(first, t);
                    last = Math.max(last, t);
                }
            }
            p = q;
        }
        return last < 0 ? null : new double[] {first, last};
    }

    /** Blocks from a place to the nearest part of the line itself. */
    double from(double px, double pz) {
        int n = r.size(), k = (int) (turn(px - x, pz - z) / (Math.PI * 2) * n);
        double best = Double.MAX_VALUE;
        for (int i = -n / 8; i <= n / 8; i++) {
            Vec3 a = corner(k + i, 0), b = corner(k + i + 1, 0);
            double dx = b.x - a.x, dz = b.z - a.z, t = Math.clamp(((px - a.x) * dx + (pz - a.z) * dz) / (dx * dx + dz * dz), 0, 1);
            best = Math.min(best, Math.hypot(px - a.x - dx * t, pz - a.z - dz * t));
        }
        return best;
    }

    // ---- Shapes ----

    /** Where a wall is to go, and which of its corners are sharp enough for a tower. */
    record Shape(double[] r, List<Integer> corners) {}

    /**
     * A shape of its own for each number, never closer than {@code need} any
     * way, and rarely as far out as {@code need + spread}. Its sides are
     * straight, and some of them bulge.
     */
    static Shape shape(long number, double[] need, double spread) {
        int n = need.length;
        // Numbers next to each other would begin alike.
        Random random = new Random(number * 0x9E3779B97F4A7C15L ^ 0x5DEECE66DL);
        random.nextInt();
        int sides = 5 + random.nextInt(4);
        double from = random.nextDouble() * n;
        int[] at = new int[sides];
        double[] out = new double[sides], bulge = new double[sides];
        for (int i = 0; i < sides; i++) {
            at[i] = Math.floorMod((int) Math.round(from + (i + random.nextDouble() * 0.5 - 0.25) * n / sides), n);
            out[i] = need[at[i]] + random.nextDouble() * spread * 0.6;
            bulge[i] = random.nextInt(3) == 0 ? spread * (0.25 + random.nextDouble() * 0.35) : 0;
        }
        double[] r = new double[n];
        // Straight sides are moved out until nothing is in their way.
        for (int turn = 0; turn < 6; turn++) {
            for (int i = 0; i < sides; i++) {
                int j = (i + 1) % sides, len = Math.floorMod(at[j] - at[i], n);
                double most = 0;
                for (int k = 0; k <= len; k++) {
                    int a = (at[i] + k) % n;
                    r[a] = chord(out[i], out[j], k, len, n);
                    most = Math.max(most, need[a] - r[a]);
                }
                if (bulge[i] > 0 || most <= 0) continue;
                out[i] = Math.min(out[i] + most, need[at[i]] + spread);
                out[j] = Math.min(out[j] + most, need[at[j]] + spread);
            }
        }
        for (int i = 0; i < sides; i++) {
            int j = (i + 1) % sides, len = Math.floorMod(at[j] - at[i], n);
            for (int k = 0; k < len; k++) {
                int a = (at[i] + k) % n;
                r[a] = Math.max(need[a], chord(out[i], out[j], k, len, n) + bulge[i] * Math.sin(Math.PI * k / len));
            }
        }
        List<Integer> corners = new ArrayList<>();
        for (int a : at) corners.add(a);
        return new Shape(r, corners);
    }

    /** How far out a straight line between two corners is, {@code k} of {@code len} steps along. */
    private static double chord(double a, double b, int k, int len, int n) {
        if (len == 0) return Math.max(a, b);
        double step = Math.PI * 2 / n, t = k * step, all = len * step;
        return a * b * Math.sin(all) / (a * Math.sin(t) + b * Math.sin(all - t));
    }
}

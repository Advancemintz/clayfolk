package dev.clayfolk.city;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** A walked path as points on the ground, found once and shared by everyone who uses it. */
public final class Route {
    private static final int MOST_STEPS = 14_000;

    private final List<Vec3> points;
    private final double[] at;
    /** False if part of the way was not loaded, so it is worth trying again. */
    final boolean complete;

    Route(List<Vec3> points, boolean complete) {
        this.points = points;
        this.complete = complete;
        at = new double[points.size()];
        for (int i = 1; i < at.length; i++) at[i] = at[i - 1] + points.get(i).distanceTo(points.get(i - 1));
    }

    List<Vec3> points() {
        return points;
    }

    public Vec3 end() {
        return points.getLast();
    }

    /** Whether anyone on this path would walk over this spot. */
    boolean passes(double x, double z) {
        for (int i = 1; i < points.size(); i++) {
            Vec3 a = points.get(i - 1), b = points.get(i);
            if (Math.min(a.x, b.x) > x + 1 || Math.max(a.x, b.x) < x - 1 || Math.min(a.z, b.z) > z + 1 || Math.max(a.z, b.z) < z - 1) continue;
            double dx = b.x - a.x, dz = b.z - a.z, len = dx * dx + dz * dz;
            double t = len == 0 ? 0 : Math.clamp(((x - a.x) * dx + (z - a.z) * dz) / len, 0, 1);
            if (Math.hypot(a.x + dx * t - x, a.z + dz * t - z) < 0.8) return true;
        }
        return false;
    }

    /** The place a fraction of the way along. */
    public Vec3 along(double f) {
        double want = Math.clamp(f, 0, 1) * at[at.length - 1];
        int lo = 0, hi = at.length - 1;
        while (hi - lo > 1) {
            int mid = lo + hi >>> 1;
            if (at[mid] <= want) lo = mid;
            else hi = mid;
        }
        if (at.length == 1 || at[hi] == at[lo]) return points.get(lo);
        return points.get(lo).lerp(points.get(hi), (want - at[lo]) / (at[hi] - at[lo]));
    }

    /** Finds a way around water, trees and cliffs. Falls back to a straight line. */
    static Route find(Level level, BlockPos from, int toX, int toZ) {
        record Node(long key, double cost, double guess) {}
        Map<Long, Double> best = new HashMap<>();
        Map<Long, Long> back = new HashMap<>();
        Map<Long, Integer> heights = new HashMap<>();
        PriorityQueue<Node> open = new PriorityQueue<>((a, b) -> Double.compare(a.cost + a.guess, b.cost + b.guess));
        long start = key(from.getX(), from.getZ()), goal = key(toX, toZ);
        heights.put(start, from.getY());
        best.put(start, 0.0);
        open.add(new Node(start, 0, 0));
        boolean unloaded = !Ground.loaded(level, toX, toZ);
        for (int steps = 0; !unloaded && !open.isEmpty() && steps < MOST_STEPS; steps++) {
            Node n = open.poll();
            if (n.cost > best.get(n.key)) continue;
            if (n.key == goal) return trace(back, heights, goal);
            int x = (int) (n.key >> 32), z = (int) n.key, y = heights.get(n.key);
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dz == 0) continue;
                    int nx = x + dx, nz = z + dz;
                    long k = key(nx, nz);
                    Integer h = heights.get(k);
                    if (h == null) {
                        h = Ground.loaded(level, nx, nz) ? walkable(level, nx, nz) : Ground.NONE;
                        heights.put(k, h);
                    }
                    if (h == Ground.NONE) continue;
                    double cost = n.cost + (dx != 0 && dz != 0 ? 1.414 : 1) + Math.abs(h - y) * 3 + (wet(level, nx, h, nz) ? 5 : 0);
                    if (cost < best.getOrDefault(k, Double.MAX_VALUE)) {
                        best.put(k, cost);
                        back.put(k, n.key);
                        open.add(new Node(k, cost, Math.hypot(toX - nx, toZ - nz)));
                    }
                }
            }
        }
        return straight(level, from, toX, toZ, unloaded);
    }

    private static boolean wet(Level level, int x, int y, int z) {
        return !level.getFluidState(new BlockPos(x, y - 1, z)).isEmpty();
    }

    /** Ground, or the top of water, which they cross on lily pads. Trunks and builds block the way. */
    private static int walkable(Level level, int x, int z) {
        int y = Ground.top(level, x, z);
        if (y == Ground.NONE) return level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, x, z);
        return Ground.clear(level, x, y, z, 1) ? y : Ground.NONE;
    }

    private static Route trace(Map<Long, Long> back, Map<Long, Integer> heights, long goal) {
        List<Vec3> points = new ArrayList<>();
        for (Long k = goal; k != null; k = back.get(k)) points.add(new Vec3((int) (k >> 32) + 0.5, heights.get(k), (int) (long) k + 0.5));
        Collections.reverse(points);
        // Every other point is plenty, and halves the packet.
        List<Vec3> thin = new ArrayList<>();
        for (int i = 0; i < points.size(); i++) if (i % 2 == 0 || i == points.size() - 1) thin.add(points.get(i));
        return new Route(thin, true);
    }

    private static Route straight(Level level, BlockPos from, int toX, int toZ, boolean unloaded) {
        List<Vec3> points = new ArrayList<>();
        double dist = Math.hypot(toX - from.getX(), toZ - from.getZ());
        int n = Math.max(1, (int) (dist / 4));
        double y = from.getY();
        for (int i = 0; i <= n; i++) {
            double x = from.getX() + 0.5 + (toX - from.getX()) * (double) i / n, z = from.getZ() + 0.5 + (toZ - from.getZ()) * (double) i / n;
            if (Ground.loaded(level, (int) Math.floor(x), (int) Math.floor(z))) {
                int h = walkable(level, (int) Math.floor(x), (int) Math.floor(z));
                if (h != Ground.NONE) y = h;
            }
            points.add(new Vec3(x, y, z));
        }
        return new Route(points, !unloaded);
    }

    private static long key(int x, int z) {
        return (long) x << 32 | z & 0xFFFFFFFFL;
    }

    void write(FriendlyByteBuf b) {
        b.writeVarInt(points.size());
        for (Vec3 p : points) {
            b.writeFloat((float) p.x);
            b.writeFloat((float) p.y);
            b.writeFloat((float) p.z);
        }
    }

    static Route read(FriendlyByteBuf b) {
        int n = Math.clamp(b.readVarInt(), 1, 4096);
        List<Vec3> points = new ArrayList<>(n);
        for (int i = 0; i < n; i++) points.add(new Vec3(b.readFloat(), b.readFloat(), b.readFloat()));
        return new Route(points, true);
    }
}

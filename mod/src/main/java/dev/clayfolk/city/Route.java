package dev.clayfolk.city;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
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
    /** The game time when it was found, for trying again later. */
    long found;

    Route(List<Vec3> points, boolean complete) {
        this.points = points;
        this.complete = complete;
        at = new double[points.size()];
        for (int i = 1; i < at.length; i++) at[i] = at[i - 1] + points.get(i).distanceTo(points.get(i - 1));
    }

    public Vec3 end() {
        return points.getLast();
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

    /**
     * Looks for a way around water, trees and cliffs, a little each tick. Falls
     * back to a straight line.
     */
    static final class Search {
        private static final class Node {
            final int x, z, height;
            final boolean wet;
            double cost = Double.MAX_VALUE;
            Node back;

            Node(Level level, int x, int z, int height) {
                this.x = x;
                this.z = z;
                this.height = height;
                wet = height != Ground.NONE && !level.getFluidState(new BlockPos(x, height - 1, z)).isEmpty();
            }
        }

        /** Out of date if the node has been reached more cheaply since. */
        private record Step(Node node, double cost, double guess) {}

        final BlockPos from;
        final int toX, toZ;
        private final Level level;
        private final Long2ObjectOpenHashMap<Node> nodes = new Long2ObjectOpenHashMap<>();
        private final PriorityQueue<Step> open = new PriorityQueue<>((a, b) -> Double.compare(a.cost + a.guess, b.cost + b.guess));
        private int steps;

        Search(Level level, BlockPos from, int toX, int toZ) {
            this.level = level;
            this.from = from;
            this.toX = toX;
            this.toZ = toZ;
            Node start = new Node(level, from.getX(), from.getZ(), from.getY());
            start.cost = 0;
            nodes.put(key(start.x, start.z), start);
            open.add(new Step(start, 0, 0));
        }

        /** The route, or null if there is more to do after {@code nanos}. */
        Route look(long nanos) {
            if (!Ground.loaded(level, toX, toZ)) return straight(level, from, toX, toZ, true);
            long until = System.nanoTime() + nanos;
            while (!open.isEmpty() && steps < MOST_STEPS) {
                if (++steps % 16 == 0 && System.nanoTime() > until) return null;
                Step s = open.poll();
                Node n = s.node;
                if (s.cost > n.cost) continue;
                if (n.x == toX && n.z == toZ) return trace(n);
                for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) if (dx != 0 || dz != 0) reach(n, dx, dz);
            }
            return straight(level, from, toX, toZ, false);
        }

        private void reach(Node n, int dx, int dz) {
            int x = n.x + dx, z = n.z + dz;
            Node to = nodes.get(key(x, z));
            if (to == null) {
                to = new Node(level, x, z, Ground.loaded(level, x, z) ? walkable(level, x, z) : Ground.NONE);
                nodes.put(key(x, z), to);
            }
            if (to.height == Ground.NONE) return;
            double cost = n.cost + (dx != 0 && dz != 0 ? 1.414 : 1) + Math.abs(to.height - n.height) * 3 + (to.wet ? 5 : 0);
            if (cost >= to.cost) return;
            to.cost = cost;
            to.back = n;
            open.add(new Step(to, cost, Math.hypot(toX - x, toZ - z)));
        }
    }

    /** Ground, or the top of water, which they cross on lily pads. Trunks and builds block the way. */
    private static int walkable(Level level, int x, int z) {
        int y = Ground.top(level, x, z);
        if (y == Ground.NONE) return level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, x, z);
        return Ground.clear(level, x, y, z, 1) ? y : Ground.NONE;
    }

    private static Route trace(Search.Node goal) {
        List<Vec3> points = new ArrayList<>();
        for (Search.Node n = goal; n != null; n = n.back) points.add(new Vec3(n.x + 0.5, n.height, n.z + 0.5));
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

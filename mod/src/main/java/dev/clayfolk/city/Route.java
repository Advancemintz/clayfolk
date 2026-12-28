package dev.clayfolk.city;

import dev.clayfolk.mini.MiniBlock;
import dev.clayfolk.mini.MiniBlockEntity;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.PriorityQueue;
import java.util.function.IntPredicate;
import java.util.function.LongPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** A walked path as points on the ground, found once and shared by everyone who uses it. */
public final class Route {
    private static final int MOST_STEPS = 14_000;
    /** Above 1, long searches head for the goal instead of looking everywhere. Paths come out nearly as good. */
    private static final double PULL = 1.6;

    private final List<Vec3> points;
    private final double[] at;
    /** False if part of the way was not loaded, so it is worth trying again. */
    final boolean complete;
    /** False if this is only a straight line, because there was no way round. */
    final boolean found;
    /** It goes through a gate that is not meant for them, as there is no other way. */
    boolean asked;
    /** The game time when it was looked for, for trying again later. */
    long when;

    Route(List<Vec3> points, boolean complete, boolean found) {
        this.found = found;
        this.points = points;
        this.complete = complete;
        at = new double[points.size()];
        for (int i = 1; i < at.length; i++) at[i] = at[i - 1] + points.get(i).distanceTo(points.get(i - 1));
    }

    List<Vec3> points() {
        return points;
    }

    int steepest() {
        double most = 0;
        for (int i = 1; i < points.size(); i++) most = Math.max(most, Math.abs(points.get(i).y - points.get(i - 1).y));
        return (int) most;
    }

    int inLava(Level level) {
        return (int) points.stream().filter(p -> level.getFluidState(BlockPos.containing(p.x, p.y - 0.5, p.z)).is(net.minecraft.tags.FluidTags.LAVA)).count();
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

    double length() {
        return at[at.length - 1];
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

    /** A step is easy. Anything higher is worth a long way round. */
    private static int climb(int up) {
        return up <= 1 ? up * 2 : up * up * 4;
    }

    /** Whose gates someone may use, and what to walk around when there is no path at all. */
    record Pass(IntPredicate factions, LongPredicate gates, Around around) {
        static final Pass ANY = new Pass(f -> true, k -> true, Around.NOTHING);

        /** {@code asking}, they are let through a long wall of others, since they have to get past somehow. */
        boolean through(Level level, int x, int y, int z, boolean asking) {
            BlockPos p = new BlockPos(x, y, z);
            if (!Wall.isGate(level.getBlockState(p))) return true;
            int guard = level.getBlockEntity(p) instanceof MiniBlockEntity m ? m.guard() : -1;
            return guard < 0 || factions.test(guard) || asking && gates.test(Wall.key(x, z));
        }
    }

    /** False once something has been built across the path. */
    boolean open(Level level, Pass pass) {
        // The ends are the hearth and the pit, which change all the time.
        for (int i = 2; i < points.size() - 2; i++) {
            Vec3 p = points.get(i);
            int x = (int) Math.floor(p.x), y = (int) Math.floor(p.y), z = (int) Math.floor(p.z);
            if (Ground.loaded(level, x, z) && !Ground.clear(level, x, y, z, 1) && Ground.water(level, x, z) != y && level.getFluidState(new BlockPos(x, y, z)).isEmpty()) return false;
            if (Ground.loaded(level, x, z) && !pass.through(level, x, y, z, asked)) return false;
            // Only every other step was kept, and walls are thin.
            Vec3 q = points.get(i - 1), mid = p.lerp(q, 0.5);
            if (i > 2 && p.distanceToSqr(q) > 2.5 && walled(level, Math.floor(mid.x - 0.01), Math.min(p.y, q.y), Math.floor(mid.z - 0.01)) && walled(level, Math.floor(mid.x), Math.min(p.y, q.y), Math.floor(mid.z))) return false;
        }
        return true;
    }

    private static boolean walled(Level level, double x, double y, double z) {
        if (!Ground.loaded(level, (int) x, (int) z)) return false;
        for (int up = 0; up < 3; up++) if (MiniBlock.part(level.getBlockState(new BlockPos((int) x, (int) y + up, (int) z))) == MiniBlock.Part.WALL) return true;
        return false;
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
        /** The way may lead through country nobody has seen yet: ask again later. */
        private boolean edge;
        private final Pass pass;
        /** Whether a gate was in the way that is not theirs, and whether they are asking to be let through. */
        private boolean shut, asking;

        Search(Level level, BlockPos from, int toX, int toZ) {
            this(level, from, toX, toZ, Pass.ANY);
        }

        Search(Level level, BlockPos from, int toX, int toZ, Pass pass) {
            this.pass = pass;
            this.level = level;
            this.from = from;
            this.toX = toX;
            this.toZ = toZ;
            begin();
        }

        private void begin() {
            nodes.clear();
            open.clear();
            steps = 0;
            Node start = new Node(level, from.getX(), from.getZ(), from.getY());
            start.cost = 0;
            nodes.put(key(start.x, start.z), start);
            open.add(new Step(start, 0, 0));
        }

        /** The route, or null if there is more to do after {@code nanos}. */
        Route look(long nanos) {
            if (!Ground.loaded(level, toX, toZ)) return straight(true);
            long until = System.nanoTime() + nanos;
            while (!open.isEmpty() && steps < MOST_STEPS) {
                if (++steps % 16 == 0 && System.nanoTime() > until) return null;
                Step s = open.poll();
                Node n = s.node;
                if (s.cost > n.cost) continue;
                // Beside it will do: a tree may be standing on the very middle.
                if (Math.abs(n.x - toX) <= 1 && Math.abs(n.z - toZ) <= 1) return trace(level, n, asking);
                for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) if (dx != 0 || dz != 0) reach(n, dx, dz);
            }
            if (shut && !asking) {
                asking = true;
                begin();
                return null;
            }
            return straight(edge);
        }

        /** Straight there, but still not through any walls. */
        private Route straight(boolean unloaded) {
            Route way = pass.around.way(from.getX() + 0.5, from.getZ() + 0.5, toX + 0.5, toZ + 0.5, false).route();
            List<Vec3> points = new ArrayList<>();
            double y = from.getY();
            int n = Math.max(1, (int) (way.length() / 4));
            for (int i = 0; i <= n; i++) {
                Vec3 p = way.along((double) i / n);
                int x = (int) Math.floor(p.x), z = (int) Math.floor(p.z);
                if (Ground.loaded(level, x, z)) {
                    int h = walkable(level, x, z);
                    if (h != Ground.NONE) y = h;
                }
                points.add(new Vec3(p.x, y, p.z));
            }
            return new Route(points, !unloaded, false);
        }

        private void reach(Node n, int dx, int dz) {
            int x = n.x + dx, z = n.z + dz;
            Node to = nodes.get(key(x, z));
            if (to == null) {
                boolean there = Ground.loaded(level, x, z);
                if (!there) edge = true;
                to = new Node(level, x, z, there ? walkable(level, x, z) : Ground.NONE);
                if (to.height != Ground.NONE && !pass.through(level, x, to.height, z, asking)) {
                    shut = true;
                    to = new Node(level, x, z, Ground.NONE);
                }
                nodes.put(key(x, z), to);
            }
            if (to.height == Ground.NONE) return;
            double cost = n.cost + (dx != 0 && dz != 0 ? 1.414 : 1) + climb(Math.abs(to.height - n.height)) + (to.wet ? 5 : 0);
            if (cost >= to.cost) return;
            to.cost = cost;
            to.back = n;
            open.add(new Step(to, cost, PULL * Math.hypot(toX - x, toZ - z)));
        }
    }

    /** Ground, or the top of water, which they cross on lily pads. Trunks and builds block the way. */
    private static int walkable(Level level, int x, int z) {
        int y = Ground.top(level, x, z);
        if (y == Ground.NONE) {
            y = Ground.water(level, x, z);
            if (y != Ground.NONE) return y;
            y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, x, z);
            return level.getFluidState(new BlockPos(x, y - 1, z)).is(net.minecraft.tags.FluidTags.WATER) ? y : Ground.NONE;
        }
        return Ground.clear(level, x, y, z, 1) ? y : Ground.NONE;
    }

    private static Route trace(Level level, Search.Node goal, boolean asked) {
        List<Vec3> points = new ArrayList<>();
        for (Search.Node n = goal; n != null; n = n.back) points.add(new Vec3(n.x + 0.5, n.height, n.z + 0.5));
        Collections.reverse(points);
        // Every other point is plenty, and halves the packet. Not in a gate, where there is no room to cut a corner.
        List<Vec3> thin = new ArrayList<>();
        for (int i = 0; i < points.size(); i++) if (i % 2 == 0 || i == points.size() - 1 || Wall.isGate(level.getBlockState(BlockPos.containing(points.get(i))))) thin.add(points.get(i));
        Route r = new Route(thin, true, true);
        r.asked = asked;
        return r;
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
        return new Route(points, true, true);
    }
}

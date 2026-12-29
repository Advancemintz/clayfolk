package dev.clayfolk.city;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;

/**
 * The map people carry in their heads: the streets of a city from {@link Road},
 * and the houses and walls to go around. A client is told when it changes,
 * which is seldom, and from it works out the same ways as the server.
 */
public final class Streets {
    /** Blocks from the middle of a fire where people gather, and where the streets end for them. */
    static final double YARD = 4.4, NEAR = 2;
    /** Nobody walks closer to a fire than this. */
    static final double HOT = 0.95;
    private static final double GOLDEN = Math.PI * (3 - Math.sqrt(5));
    private static final int MARGIN = 10, WIDEST = 512, MOST_KNOWN = 4096;
    private static final int[][] SIDES = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
    /** What a step costs on a street, beside one or in the open, and up against a house. */
    private static final int STREET = 2, OPEN = 5, TIGHT = 7;

    /** The outline of a house, in blocks. */
    record House(int x, int z, int w, int d) {
        boolean covers(double px, double pz, double room) {
            return px > x - room && px < x + w + room && pz > z - room && pz < z + d + room;
        }
    }

    private record Trip(long from, long to) {}

    private record Known(List<Vec3> before, List<Vec3> points, Lane lane) {}

    final List<List<BlockPos>> ways, walls;
    final List<House> houses;
    // Worked out when first needed.
    private boolean drawn;
    private int x0, z0, wide, deep;
    private byte[] cost;
    private short[] high;
    private final Map<Trip, Lane> lanes = new HashMap<>();
    private final Map<Integer, Known> routes = new HashMap<>();
    private final Map<BlockPos, List<Vec3>> yards = new HashMap<>();
    private final Map<BlockPos, List<Nook>> nooks = new HashMap<>();
    private List<Stall> stalls;

    /** A place to stand beside a street, and what to look at from there. Two that follow each other are side by side. */
    public record Nook(Vec3 at, float face) {}

    /**
     * A table beside a street with goods on it. The seller is behind it, and gets there past the {@code corner}.
     * {@code face} is the way to look from behind the table.
     */
    public record Stall(Vec3 table, float face, Vec3 seller, Vec3 corner, List<Vec3> buyers) {}

    Streets(List<List<BlockPos>> ways, List<List<BlockPos>> walls, List<House> houses) {
        this.ways = ways;
        this.walls = walls;
        this.houses = houses;
    }

    /** For a place nobody knows anything about. */
    public static Streets none() {
        return new Streets(List.of(), List.of(), List.of());
    }

    static Streets of(Site s) {
        List<List<BlockPos>> ways = new ArrayList<>(), walls = new ArrayList<>();
        // Those to clay pits start in the town and are followed by whoever works there.
        for (Road r : s.streets) if (r.way.size() > 1) ways.addAll(whole(r.way.stream().filter(p -> s.distanceTo(p.getX(), p.getZ()) < 60).toList()));
        for (Ring r : s.walls()) walls.addAll(whole(r.columns.stream().filter(c -> !c.gate()).map(Wall.Column::pos).toList()));
        List<House> houses = new ArrayList<>();
        // A tree has only a trunk, and that is looked after where people are drawn. A jetty is there to be walked on.
        for (Site.Building b : s.buildings) if (!b.plan.startsWith("tree/") && !Jetty.is(b.plan)) houses.add(new House(b.corner.getX(), b.corner.getZ(), b.blueprint().blocksX(b.turns), b.blueprint().blocksZ(b.turns)));
        return new Streets(ways, walls, houses);
    }

    /** Splits it where it takes more than a step. */
    private static List<List<BlockPos>> whole(List<BlockPos> way) {
        List<List<BlockPos>> out = new ArrayList<>();
        List<BlockPos> now = null;
        for (BlockPos p : way) {
            BlockPos last = now == null ? null : now.getLast();
            if (p.equals(last)) continue;
            if (last == null || Math.abs(p.getX() - last.getX()) > 2 || Math.abs(p.getZ() - last.getZ()) > 2 || Math.abs(p.getY() - last.getY()) > 4) out.add(now = new ArrayList<>());
            now.add(p.immutable());
        }
        return out;
    }

    boolean same(Streets o) {
        return ways.equals(o.ways) && walls.equals(o.walls) && houses.equals(o.houses);
    }

    boolean empty() {
        return ways.isEmpty() && houses.isEmpty();
    }

    // ---- The map ----

    private void draw() {
        drawn = true;
        int x1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        x0 = z0 = Integer.MAX_VALUE;
        for (List<BlockPos> w : ways) for (BlockPos p : w) {
            x0 = Math.min(x0, p.getX());
            z0 = Math.min(z0, p.getZ());
            x1 = Math.max(x1, p.getX());
            z1 = Math.max(z1, p.getZ());
        }
        for (House h : houses) {
            x0 = Math.min(x0, h.x);
            z0 = Math.min(z0, h.z);
            x1 = Math.max(x1, h.x + h.w);
            z1 = Math.max(z1, h.z + h.d);
        }
        if (x1 < x0) return;
        x0 -= MARGIN;
        z0 -= MARGIN;
        wide = x1 + MARGIN + 1 - x0;
        deep = z1 + MARGIN + 1 - z0;
        if (wide > WIDEST || deep > WIDEST) {
            wide = deep = 0;
            return;
        }
        cost = new byte[wide * deep];
        high = new short[wide * deep];
        Arrays.fill(cost, (byte) OPEN);
        Arrays.fill(high, Short.MIN_VALUE);
        for (House h : houses) for (int x = h.x - 1; x <= h.x + h.w; x++) for (int z = h.z - 1; z <= h.z + h.d; z++) if (cell(x, z) >= 0) cost[cell(x, z)] = TIGHT;
        for (List<BlockPos> w : ways) for (BlockPos p : w) {
            cost[cell(p.getX(), p.getZ())] = STREET;
            high[cell(p.getX(), p.getZ())] = (short) p.getY();
        }
        for (List<BlockPos> w : walls) for (BlockPos p : w) if (cell(p.getX(), p.getZ()) >= 0) cost[cell(p.getX(), p.getZ())] = 0;
        for (House h : houses) for (int x = h.x; x < h.x + h.w; x++) for (int z = h.z; z < h.z + h.d; z++) cost[cell(x, z)] = 0;
    }

    private int cell(int x, int z) {
        return x < x0 || z < z0 || x >= x0 + wide || z >= z0 + deep ? -1 : (z - z0) * wide + x - x0;
    }

    /** Whether a house or a wall stands here. */
    boolean blocked(double x, double z) {
        if (!drawn) draw();
        int c = cell((int) Math.floor(x), (int) Math.floor(z));
        return c >= 0 && cost[c] == 0;
    }

    /** Someone's place at the house with this door: along its walls on the outside. {@code face} is towards the wall. */
    Nook around(Vec3 door, int number) {
        for (House h : houses) {
            if (!h.covers(door.x, door.z, 0.6)) continue;
            double w = h.w + 0.6, d = h.d + 0.6;
            for (int k = 0; k < 6; k++) {
                double at = (number + k * 13) * 0.61803398875 % 1 * 2 * (w + d);
                boolean across = at % (w + d) < w, far = at >= w + d;
                double x = h.x - 0.3 + (across ? at % (w + d) : far ? w : 0), z = h.z - 0.3 + (across ? far ? d : 0 : at % (w + d) - w);
                if (!blocked(x, z)) return new Nook(new Vec3(x, door.y, z), across ? Lane.yaw(0, far ? -1 : 1) : Lane.yaw(far ? -1 : 1, 0));
            }
        }
        return null;
    }

    /** Whether the map says anything about this place. */
    boolean covers(double x, double z) {
        if (!drawn) draw();
        return cell((int) Math.floor(x), (int) Math.floor(z)) >= 0;
    }

    /** The way between two places in the city, the same for all who go from one block to the other. Null if there is none. */
    Lane lane(Vec3 from, Vec3 to) {
        if (!drawn) draw();
        int fx = (int) Math.floor(from.x), fz = (int) Math.floor(from.z), tx = (int) Math.floor(to.x), tz = (int) Math.floor(to.z);
        if (cell(fx, fz) < 0 || cell(tx, tz) < 0) return null;
        if (lanes.size() > MOST_KNOWN) lanes.clear();
        // Not computeIfAbsent, which forgets that there is no way.
        Trip t = new Trip(Wall.key(fx, fz), Wall.key(tx, tz));
        if (lanes.containsKey(t)) return lanes.get(t);
        Lane l = find(cell(fx, fz), cell(tx, tz), from.y, to.y);
        lanes.put(t, l);
        return l;
    }

    private Lane find(int from, int to, double y0, double y1) {
        int[] best = new int[cost.length], back = new int[cost.length];
        Arrays.fill(best, Integer.MAX_VALUE);
        int tx = to % wide, tz = to / wide;
        Heap open = new Heap();
        best[from] = 0;
        back[from] = -1;
        open.add(guess(from, tx, tz), from);
        while (!open.empty()) {
            long n = open.poll();
            int cell = (int) n, sum = (int) (n >> 32) - guess(cell, tx, tz);
            if (sum > best[cell]) continue;
            if (cell == to) break;
            int x = cell % wide, z = cell / wide;
            for (int[] d : SIDES) {
                int nx = x + d[0], nz = z + d[1];
                if (nx < 0 || nz < 0 || nx >= wide || nz >= deep) continue;
                int c = nz * wide + nx;
                if (cost[c] == 0 && c != to) continue;
                int all = sum + Math.max(STREET, cost[c]);
                if (all >= best[c]) continue;
                best[c] = all;
                back[c] = cell;
                open.add(all + guess(c, tx, tz), c);
            }
        }
        if (best[to] == Integer.MAX_VALUE) return null;
        List<Vec3> out = new ArrayList<>();
        for (int c = to; c >= 0; c = back[c]) out.add(new Vec3(c % wide + x0 + 0.5, high[c] == Short.MIN_VALUE ? Double.NaN : high[c], c / wide + z0 + 0.5));
        java.util.Collections.reverse(out);
        out.set(0, new Vec3(out.getFirst().x, y0, out.getFirst().z));
        if (out.size() > 1) out.set(out.size() - 1, new Vec3(out.getLast().x, y1, out.getLast().z));
        level(out);
        return new Lane(this, out, 2);
    }

    private int guess(int cell, int tx, int tz) {
        return STREET * (Math.abs(tx - cell % wide) + Math.abs(tz - cell / wide));
    }

    /** What to look at next, the cheapest first and then by cell. Plain numbers, as whole towns ask for their ways at once. */
    private static final class Heap {
        private long[] all = new long[256];
        private int size;

        boolean empty() {
            return size == 0;
        }

        void add(int cost, int cell) {
            if (size == all.length) all = Arrays.copyOf(all, size * 2);
            long v = (long) cost << 32 | cell;
            int i = size++;
            for (int up; i > 0 && all[up = (i - 1) / 2] > v; i = up) all[i] = all[up];
            all[i] = v;
        }

        long poll() {
            long top = all[0], v = all[--size];
            int i = 0;
            for (int next; (next = 2 * i + 1) < size; i = next) {
                if (next + 1 < size && all[next + 1] < all[next]) next++;
                if (all[next] >= v) break;
                all[i] = all[next];
            }
            all[i] = v;
            return top;
        }
    }

    /** Fills in heights nobody knows, between those next to them. */
    private static void level(List<Vec3> way) {
        for (int i = 0, last = 0; i < way.size(); i++) {
            if (Double.isNaN(way.get(i).y)) continue;
            for (int k = last + 1; k < i; k++) {
                Vec3 p = way.get(k);
                way.set(k, new Vec3(p.x, way.get(last).y + (way.get(i).y - way.get(last).y) * (k - last) / (i - last), p.z));
            }
            last = i;
        }
    }

    /**
     * A path that was found already, such as one to a clay pit, past the fires on it.
     * {@code before} leads to it, and may be empty. {@code number} is what it is known by.
     */
    Lane route(int number, List<Vec3> before, List<Vec3> after, List<Scene.Home> homes) {
        Known k = routes.get(number);
        if (k != null && k.before == before && k.points == after) return k.lane;
        if (k != null && k.before.equals(before) && k.points.equals(after)) {
            // The same words in a new letter, which are quicker to tell apart next time.
            routes.put(number, new Known(before, after, k.lane));
            return k.lane;
        }
        List<Vec3> points = new ArrayList<>(before);
        points.addAll(after);
        List<Vec3> way = new ArrayList<>();
        for (int i = 0; i + 1 < points.size(); i++) {
            Vec3 a = points.get(i), b = points.get(i + 1);
            int n = Math.max(1, (int) Math.round(a.distanceTo(b)));
            for (int j = 0; j < n; j++) way.add(a.lerp(b, (double) j / n));
        }
        way.add(points.getLast());
        int soft = 1;
        for (Scene.Home h : homes) {
            BlockPos f = h.fire();
            if (around(way, f.getX() + 0.5, f.getZ() + 0.5)) {
                soft = 4;
                continue;
            }
            for (int i = 1; i < way.size() - 1; i++) {
                Vec3 p = way.get(i), was = way.get(i - 1), next = way.get(i + 1);
                double dx = p.x - f.getX() - 0.5, dz = p.z - f.getZ() - 0.5, off = Math.hypot(dx, dz);
                if (off > 1.4) continue;
                if (off < 0.3) {
                    dx = was.z - next.z;
                    dz = next.x - was.x;
                    off = Math.hypot(dx, dz);
                    if (off < 1e-6) continue;
                }
                way.set(i, new Vec3(f.getX() + 0.5 + dx / off * 1.4, p.y, f.getZ() + 0.5 + dz / off * 1.4));
            }
        }
        Lane l = new Lane(this, way, soft);
        routes.put(number, new Known(before, after, l));
        return l;
    }

    /** Leads a way that comes to a fire and goes on from it past it on the shorter side. False if it does not do both. */
    private static boolean around(List<Vec3> way, double x, double z) {
        double room = 3.2, close = 1.9;
        int in = 0, out = way.size() - 1;
        while (in < way.size() && Math.hypot(way.get(in).x - x, way.get(in).z - z) >= room) in++;
        while (out >= 0 && Math.hypot(way.get(out).x - x, way.get(out).z - z) >= room) out--;
        if (in == 0 || in > out || out == way.size() - 1) return false;
        Vec3 a = way.get(in - 1), b = way.get(out + 1);
        double from = Math.atan2(a.z - z, a.x - x), turn = Math.IEEEremainder(Math.atan2(b.z - z, b.x - x) - from, Math.PI * 2);
        int n = Math.max(1, (int) Math.ceil(Math.abs(turn) * room));
        List<Vec3> arc = new ArrayList<>();
        for (int k = 0; k <= n; k++) {
            double f = (double) k / n, at = from + turn * f, r = close + (room - close) * (2 * f - 1) * (2 * f - 1);
            arc.add(new Vec3(x + Math.cos(at) * r, a.y + (b.y - a.y) * f, z + Math.sin(at) * r));
        }
        way.subList(in, out + 1).clear();
        way.addAll(in, arc);
        return true;
    }

    // ---- Places to stand ----

    /** Places around something, an arm's length apart, the best first. */
    static Vec3 seed(Vec3 middle, int n, double least, double apart) {
        // Like the seeds of a sunflower, which never lie on top of each other.
        double r = Math.sqrt(least * least + apart * apart * n), a = n * GOLDEN;
        return new Vec3(middle.x + Math.cos(a) * r, middle.y, middle.z + Math.sin(a) * r);
    }

    /** Where people stand around this fire. Everyone has their own as long as there are enough. */
    List<Vec3> yard(BlockPos fire) {
        List<Vec3> had = yards.get(fire);
        if (had != null) return had;
        List<Vec3> out = new ArrayList<>();
        Vec3 middle = Vec3.atBottomCenterOf(fire);
        for (int n = 0; ; n++) {
            Vec3 p = seed(middle, n, 1.15, 0.25);
            if (p.distanceTo(middle) > YARD) break;
            boolean free = true;
            for (House h : houses) free &= !h.covers(p.x, p.z, 0.2);
            if (free && !blocked(p.x, p.z)) out.add(p);
        }
        if (out.isEmpty()) out.add(middle.add(1.2, 0, 0));
        yards.put(fire, out);
        return out;
    }

    /** One of a few places at arm's length from something, such as a door. */
    Vec3 beside(Vec3 middle, int number) {
        for (int n = Math.floorMod(number, 8), end = n + 16; n < end; n++) {
            Vec3 p = seed(middle, n, 0.2, 0.25);
            if (!blocked(p.x, p.z)) return p;
        }
        return middle;
    }

    /** Where people of this fire stand beside the streets, in no order, and always an even number. */
    List<Nook> nooks(BlockPos fire, List<Scene.Home> homes) {
        List<Nook> had = nooks.get(fire);
        if (had != null) return had;
        if (!drawn) draw();
        List<Nook[]> pairs = new ArrayList<>();
        Set<Integer> used = new HashSet<>();
        for (List<BlockPos> w : ways) {
            for (BlockPos p : w) {
                double off = Math.sqrt(p.distSqr(fire));
                if (off < YARD + 1 || off > 24 || homes.stream().anyMatch(h -> p.distSqr(h.fire()) < p.distSqr(fire))) continue;
                for (int[] d : SIDES) {
                    int c = cell(p.getX() + d[0], p.getZ() + d[1]);
                    if (c < 0 || cost[c] == 0 || cost[c] == STREET || !used.add(c)) continue;
                    double x = p.getX() + 0.5 + d[0] * 0.8, z = p.getZ() + 0.5 + d[1] * 0.8;
                    if (stalls(homes.getFirst().fire()).stream().anyMatch(s -> Math.hypot(s.table.x - x, s.table.z - z) < 1.6)) continue;
                    // To each other, with the street beside them.
                    pairs.add(new Nook[] {new Nook(new Vec3(x - d[1] * 0.21, p.getY(), z - d[0] * 0.21), Lane.yaw(d[1], d[0])),
                            new Nook(new Vec3(x + d[1] * 0.21, p.getY(), z + d[0] * 0.21), Lane.yaw(-d[1], -d[0]))});
                }
            }
        }
        // Neighbours by number should not end up next to each other.
        pairs.sort(java.util.Comparator.comparingInt(n -> mix(n[0].at)));
        List<Nook> out = new ArrayList<>();
        for (Nook[] n : pairs) out.addAll(Arrays.asList(n));
        nooks.put(fire, out);
        return out;
    }

    /** Up to three, not far from the first fire, the nearest first. */
    List<Stall> stalls(BlockPos fire) {
        if (stalls != null) return stalls;
        if (!drawn) draw();
        record Spot(BlockPos p, int[] d) {}
        List<Spot> spots = new ArrayList<>();
        for (List<BlockPos> w : ways) for (BlockPos p : w) {
            double off = Math.sqrt(p.distSqr(fire));
            if (off < YARD + 1.5 || off > 16) continue;
            for (int[] d : SIDES) if (open(p, d, 0) && open(p, d, 1) && open(p, d, -1)) spots.add(new Spot(p, d));
        }
        spots.sort(java.util.Comparator.comparingDouble((Spot s) -> s.p.distSqr(fire)).thenComparingInt(s -> mix(Vec3.atBottomCenterOf(s.p).add(s.d[0], 0, s.d[1]))));
        List<Stall> out = new ArrayList<>();
        for (Spot s : spots) {
            Vec3 m = Vec3.atBottomCenterOf(s.p);
            if (out.size() == 3) break;
            if (out.stream().anyMatch(o -> o.table.distanceTo(m) < 6)) continue;
            List<Vec3> buyers = new ArrayList<>();
            for (int k = 0; k < 4; k++) buyers.add(at(m, s.d, 0.55 - k / 2 * 0.42, k % 2 == 0 ? -0.24 : 0.24));
            out.add(new Stall(at(m, s.d, 1.05, 0), Lane.yaw(-s.d[0], -s.d[1]), at(m, s.d, 1.42, 0), at(m, s.d, 1.2, 0.62), buyers));
        }
        return stalls = out;
    }

    private static Vec3 at(Vec3 m, int[] d, double out, double along) {
        return new Vec3(m.x + d[0] * out - d[1] * along, m.y, m.z + d[1] * out + d[0] * along);
    }

    /** Whether there is room for a stall and whoever stands behind it, {@code along} blocks down the street. */
    private boolean open(BlockPos p, int[] d, int along) {
        int c = cell(p.getX() + d[0] - d[1] * along, p.getZ() + d[1] + d[0] * along);
        return c >= 0 && cost[c] != 0 && cost[c] != STREET;
    }

    private static int mix(Vec3 p) {
        int h = (int) Math.floor(p.x) * 0x9E3779B9 + (int) Math.floor(p.z) * 0x85EBCA6B;
        h = (h ^ h >>> 15) * 0x2C1B3C6D;
        return h ^ h >>> 13;
    }

    // ---- For clients ----

    public byte[] write() {
        FriendlyByteBuf b = new FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        for (List<List<BlockPos>> all : List.of(ways, walls)) {
            b.writeVarInt(all.size());
            for (List<BlockPos> w : all) {
                b.writeVarInt(w.size());
                b.writeBlockPos(w.getFirst());
                for (int i = 1; i < w.size(); i++) {
                    BlockPos p = w.get(i), q = w.get(i - 1);
                    // Two at most to each side, and four up or down.
                    b.writeByte(p.getX() - q.getX() + 2 + (p.getZ() - q.getZ() + 2) * 5 + (p.getY() - q.getY() + 4) * 25);
                }
            }
        }
        b.writeVarInt(houses.size());
        BlockPos from = houses.isEmpty() ? BlockPos.ZERO : new BlockPos(houses.getFirst().x, 0, houses.getFirst().z);
        b.writeBlockPos(from);
        for (House h : houses) {
            b.writeShort(h.x - from.getX());
            b.writeShort(h.z - from.getZ());
            b.writeByte(h.w);
            b.writeByte(h.d);
        }
        byte[] out = new byte[b.readableBytes()];
        b.readBytes(out);
        return out;
    }

    public static Streets read(byte[] body) {
        FriendlyByteBuf b = new FriendlyByteBuf(io.netty.buffer.Unpooled.wrappedBuffer(body));
        List<List<List<BlockPos>>> both = new ArrayList<>();
        for (int k = 0; k < 2; k++) {
            List<List<BlockPos>> all = new ArrayList<>();
            for (int n = Math.min(b.readVarInt(), 4096); n > 0; n--) {
                List<BlockPos> w = new ArrayList<>();
                int left = Math.min(b.readVarInt(), 4096);
                BlockPos p = b.readBlockPos();
                w.add(p);
                while (--left > 0) {
                    int s = b.readUnsignedByte();
                    w.add(p = p.offset(s % 5 - 2, s / 25 - 4, s / 5 % 5 - 2));
                }
                all.add(w);
            }
            both.add(all);
        }
        List<House> houses = new ArrayList<>();
        int n = Math.min(b.readVarInt(), 4096);
        BlockPos from = b.readBlockPos();
        for (; n > 0; n--) houses.add(new House(from.getX() + b.readShort(), from.getZ() + b.readShort(), b.readByte(), b.readByte()));
        return new Streets(both.get(0), both.get(1), houses);
    }
}

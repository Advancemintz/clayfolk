package dev.clayfolk.city;

import dev.clayfolk.mini.MiniContent;
import dev.clayfolk.mini.PieceGrid;
import dev.clayfolk.mini.Shape;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Bridges from one tree home to the next: planks over a short gap, and rope that
 * sags over a longer one. Like streets they cost the city no clay. Each is a
 * building whose plan is worked out from its two ends, as {@link TreeHome}s are.
 */
final class Bridges {
    /** Where a bridge starts or ends: the middle of a gap in the rail, in pieces, at the height people walk. */
    record End(int x, int y, int z) {
        End minus(BlockPos corner) {
            return new End(x - corner.getX() * N, y - corner.getY() * N, z - corner.getZ() * N);
        }

        End plus(BlockPos corner) {
            return new End(x + corner.getX() * N, y + corner.getY() * N, z + corner.getZ() * N);
        }

        private String key() {
            return x + "," + y + "," + z;
        }

        private static End read(String s) {
            String[] p = s.split(",");
            return new End(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]));
        }
    }

    /** From {@code a} to {@code b}, and whether along x or z. */
    record Span(boolean rope, boolean alongX, End a, End b) {
        int length() {
            return Math.abs(alongX ? b.x - a.x : b.z - a.z);
        }

        private int step() {
            return Integer.signum(alongX ? b.x - a.x : b.z - a.z);
        }

        /** How far to the side the middle is, {@code i} pieces along. */
        private double side(double i) {
            double t = i / length();
            return alongX ? a.z + (b.z - a.z) * t : a.x + (b.x - a.x) * t;
        }

        /** How high people walk there, to half a piece, as a slab is that thick. */
        private double high(double i) {
            double t = i / length(), sag = rope ? Math.min(length() / 8.0, 5) * 4 * t * (1 - t) : 0;
            return Math.round((a.y + (b.y - a.y) * t - sag) * 2) / 2.0;
        }

        /** The way over, in pieces. */
        List<Vec3> way() {
            List<Vec3> out = new ArrayList<>();
            for (double i = 0.5; i < length(); i += 2) {
                double along = (alongX ? a.x : a.z) + step() * i;
                out.add(alongX ? new Vec3(along, high(i), side(i)) : new Vec3(side(i), high(i), along));
            }
            return out;
        }

        /** From one end to the other, so that it grows that way. */
        List<Blueprint.Part> parts() {
            Map<List<Integer>, Blueprint.Part> out = new LinkedHashMap<>();
            for (int i = 0; i < length(); i++) {
                int along = (alongX ? a.x : a.z) + (step() > 0 ? i : -i - 1), mid = (int) Math.round(side(i + 0.5));
                double high = high(i + 0.5);
                int y = floor(i);
                boolean slab = high != Math.floor(high);
                for (int k = mid - 2; k <= mid + 1; k++) {
                    boolean edge = k == mid - 2 || k == mid + 1;
                    // Rope holds up planks with gaps between them.
                    if (!rope || i % 3 != 1) put(out, along, y, k, 'f', slab ? Shape.SLAB : Shape.CUBE);
                    if (!edge) continue;
                    if (!rope) {
                        put(out, along, y + 1, k, 'p', Shape.POST);
                        continue;
                    }
                    if (i % 3 != 1) put(out, along, y + 1, k, 'q', Shape.POST);
                    // The rope rises to where it goes on, so that it does not look cut.
                    boolean on = floor(i + 1) > y, back = floor(i - 1) > y;
                    put(out, along, y + 2, k, 'q', on || back ? rising(on ? step() : -step()) : Shape.SLAB);
                }
            }
            return List.copyOf(out.values());
        }

        /** The layer of planks there, or none beyond the ends. */
        private int floor(int i) {
            return i < 0 || i >= length() ? Integer.MIN_VALUE : (int) Math.ceil(high(i + 0.5)) - 1;
        }

        private Shape rising(int way) {
            return alongX ? way > 0 ? Shape.STAIR_EAST : Shape.STAIR_WEST : way > 0 ? Shape.STAIR_SOUTH : Shape.STAIR_NORTH;
        }

        private void put(Map<List<Integer>, Blueprint.Part> out, int along, int y, int side, char kind, Shape shape) {
            int x = alongX ? along : side, z = alongX ? side : along;
            out.putIfAbsent(List.of(x, y, z), new Blueprint.Part(x, y, z, kind, shape));
        }
    }

    /** A home, and where its rail would open. */
    record Gate(Site.Building home, TreeHome.Side side, int at, End end, Vec3 out) {}

    private static final String START = "bridge/";
    private static final int N = PieceGrid.SIZE;
    /** Pieces across: next to nothing is no bridge, how long planks reach, and how long rope does. */
    private static final int SHORTEST = 3, PLANKS = 20, LONGEST = 56;
    /** Ticks between looking for the next one, and between pieces. */
    private static final int LOOK = 200, LAY = 3;
    /** Ticks until they look again where nothing could be joined, as something may have been taken away. */
    private static final int AGAIN = 6000;

    private Bridges() {}

    static boolean is(String plan) {
        return plan.startsWith(START);
    }

    static String plan(Span s) {
        return START + (s.rope ? "rope/" : "planks/") + (s.alongX ? "x/" : "z/") + s.a.key() + "/" + s.b.key();
    }

    static Span of(String plan) {
        String[] p = plan.split("/");
        return new Span(p[1].equals("rope"), p[2].equals("x"), End.read(p[3]), End.read(p[4]));
    }

    static Blueprint draw(Span s) {
        List<Blueprint.Part> parts = s.parts();
        int w = 0, d = 0, h = 0;
        for (Blueprint.Part p : parts) {
            w = Math.max(w, p.x() + 1);
            h = Math.max(h, p.y() + 1);
            d = Math.max(d, p.z() + 1);
        }
        return new Blueprint(w, d, h, parts, List.of(), false);
    }

    /** One turn of building them. The area must be loaded. */
    static void work(ServerLevel level, Site site, long now) {
        if (site.siege || site.razed > 0 || now % LAY != 0) return;
        for (Site.Building b : site.buildings) {
            if (!is(b.plan) || b.finished()) continue;
            if (Builder.loaded(level, b)) Builder.raise(level, site, b, 1, now % (LAY * 4) == 0, Long.MAX_VALUE);
            return;
        }
        // Until another home is done there is hardly ever anything new to find.
        if (now % AGAIN == 0) site.bridged = 0;
        if (now % (LOOK * LAY) != 0 || site.bridged == homes(site).size()) return;
        if (next(level, site) == null) site.bridged = homes(site).size();
    }

    /** The homes that have a deck for one, and are whole. */
    private static List<Site.Building> homes(Site site) {
        return site.buildings.stream().filter(b -> TreeHome.is(b.plan) && TreeHome.of(b.plan).kind() != TreeHome.Kind.HOLLOW && b.finished() && b.gaps.isEmpty()).toList();
    }

    /** Whether its tree has not been felled. A lookout stands on the leaves above the trunk. */
    private static boolean stands(ServerLevel level, Site.Building b) {
        TreeHome home = TreeHome.of(b.plan);
        if (home.kind() == TreeHome.Kind.CROWN) return Crowns.stands(level, b);
        for (int y = 0; y < home.level(); y++) {
            for (int x = 1; x <= home.wide(); x++) {
                for (int z = 1; z <= home.wide(); z++) {
                    BlockState s = level.getBlockState(b.corner.offset(x, y, z));
                    if (!s.is(home.trunk()) && !(home.kind() == TreeHome.Kind.LOOKOUT && y > 2 && Trees.leaf(s))) return false;
                }
            }
        }
        return true;
    }

    /** Whether it can be walked over: up, and with hardly a piece knocked out. */
    private static boolean whole(Site.Building bridge) {
        return bridge.finished() && bridge.gaps.size() * 10 < bridge.done;
    }

    /** Begins a bridge between the two nearest homes that people cannot walk between yet. Null if there is none. */
    static Site.Building next(ServerLevel level, Site site) {
        List<Site.Building> homes = homes(site).stream().filter(b -> Builder.loaded(level, b) && stands(level, b)).toList();
        record Pair(Gate a, Gate b, double cost) {}
        List<Pair> pairs = new ArrayList<>();
        Map<Site.Building, Integer> groups = groups(links(site));
        Map<Site.Building, List<Gate>> gates = new IdentityHashMap<>();
        for (int i = 0; i < homes.size(); i++) {
            Site.Building one = homes.get(i);
            Integer group = groups.get(one);
            for (Site.Building two : homes.subList(i + 1, homes.size())) {
                if (group != null && group.equals(groups.get(two)) || one.corner.distManhattan(two.corner) > LONGEST) continue;
                List<Gate> there = gates.computeIfAbsent(two, Bridges::gates);
                for (Gate a : gates.computeIfAbsent(one, Bridges::gates)) {
                    for (Gate b : there) {
                        if (a.out.dot(b.out) > -0.5) continue;
                        double dx = b.end.x - a.end.x, dz = b.end.z - a.end.z;
                        double far = dx * a.out.x + dz * a.out.z, off = Math.abs(a.out.x == 0 ? dx : dz), up = Math.abs(b.end.y - a.end.y);
                        if (far < SHORTEST || far > LONGEST || off > far * 0.8 || up > far * 0.5) continue;
                        pairs.add(new Pair(a, b, far + off * 2 + up));
                    }
                }
            }
        }
        pairs.sort(Comparator.comparingDouble(Pair::cost));
        // In a thick wood there can be a trunk behind every other gate.
        for (Pair p : pairs.subList(0, Math.min(100, pairs.size()))) {
            End a = p.a.end, b = p.b.end;
            boolean alongX = p.a.out.x != 0;
            Span s = new Span(Math.abs(alongX ? b.x - a.x : b.z - a.z) > PLANKS, alongX, a, b);
            BlockPos corner = corner(s);
            Site.Building made = new Site.Building(plan(new Span(s.rope, alongX, a.minus(corner), b.minus(corner))), corner, 0, 0);
            if (!room(level, site, made, p.a.home, p.b.home)) continue;
            open(level, site, p.a);
            open(level, site, p.b);
            site.buildings.add(made);
            return made;
        }
        return null;
    }

    private static BlockPos corner(Span s) {
        int x = Integer.MAX_VALUE, y = x, z = x;
        for (Blueprint.Part p : s.parts()) {
            x = Math.min(x, p.x());
            y = Math.min(y, p.y());
            z = Math.min(z, p.z());
        }
        return new BlockPos(Math.floorDiv(x, N), Math.floorDiv(y, N), Math.floorDiv(z, N));
    }

    /** Everywhere the rail of a home could still be opened. One bridge to a side. */
    private static List<Gate> gates(Site.Building b) {
        TreeHome home = TreeHome.of(b.plan);
        List<Gate> out = new ArrayList<>();
        for (TreeHome.Side side : TreeHome.Side.values()) {
            if (home.gate(side) >= 0) continue;
            for (int at : home.places(side)) out.add(gate(b, home, side, at));
        }
        return out;
    }

    private static Gate gate(Site.Building b, TreeHome home, TreeHome.Side side, int at) {
        Vec3 in = b.blueprint().turned(home.gate(side, at, 1), b.turns), edge = b.blueprint().turned(home.gate(side, at, 0), b.turns);
        End end = new End((int) Math.round(edge.x) + b.corner.getX() * N, (int) Math.round(edge.y) + b.corner.getY() * N, (int) Math.round(edge.z) + b.corner.getZ() * N);
        return new Gate(b, side, at, end, edge.subtract(in));
    }

    /** Whether nothing but air, plants and leaves that grew is in the way, with room to walk below, and nothing a player built is right beside it. */
    private static boolean room(ServerLevel level, Site site, Site.Building made, Site.Building one, Site.Building two) {
        if (!Builder.loaded(level, made)) return false;
        for (BlockPos p : blocks(made)) {
            BlockState s = level.getBlockState(p);
            if (Road.is(s) || !Trees.leaf(s) && !Builder.free(level, p)) return false;
            int ground = Ground.way(level, p.getX(), p.getZ());
            if (ground == Ground.NONE || p.getY() <= ground) return false;
            for (Ring r : site.walls()) if (r.covers(p.getX(), p.getZ(), p.getX() + 1, p.getZ() + 1)) return false;
            for (Site.Building b : site.buildings) if (b != one && b != two && !b.finished() && !is(b.plan) && b.covers(p)) return false;
            for (BlockPos q : BlockPos.betweenClosed(p.offset(-1, -1, -1), p.offset(1, 1, 1))) if (Placed.is(level, q) || !Trees.grown(level.getBlockState(q)) && !ours(level, site, q)) return false;
        }
        return true;
    }

    /** Whether this city built it. */
    private static boolean ours(ServerLevel level, Site site, BlockPos p) {
        BlockState s = level.getBlockState(p);
        return Road.is(s) || s.is(MiniContent.MINI_BLOCK) && site.buildings.stream().anyMatch(b -> b.covers(p));
    }

    /** What it takes up, with room above it for heads. */
    private static Set<BlockPos> blocks(Site.Building b) {
        Set<BlockPos> out = new HashSet<>();
        for (Blueprint.Part p : b.blueprint().parts()) {
            out.add(Builder.cell(b, p).block());
            if (p.kind() == 'f') out.add(Builder.cell(b, new Blueprint.Part(p.x(), p.y() + 3, p.z(), 'f')).block());
        }
        return out;
    }

    /** Cuts the leaves in its way. */
    static void clear(ServerLevel level, Site.Building b) {
        for (BlockPos p : blocks(b)) if (Trees.leaf(level.getBlockState(p))) level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
    }

    /** Opens the rail of a home. From then on that is how its plan goes, so nobody mends the rail. */
    private static void open(ServerLevel level, Site site, Gate g) {
        Site.Building old = g.home, now = new Site.Building(TreeHome.of(old.plan).open(g.side, g.at).plan(), old.corner, old.turns, 0);
        now.done = now.blueprint().parts().size();
        site.buildings.set(site.buildings.indexOf(old), now);
        Set<List<Integer>> kept = new HashSet<>();
        for (Blueprint.Part p : now.blueprint().parts()) kept.add(List.of(p.x(), p.y(), p.z()));
        for (Blueprint.Part p : old.blueprint().parts()) {
            if (!kept.contains(List.of(p.x(), p.y(), p.z()))) Builder.remove(level, Builder.cell(old, old.blueprint().turned(p, old.turns)));
        }
        Map<BlockPos, PieceGrid> changed = new LinkedHashMap<>();
        for (int i = 0; i < now.done; i++) {
            if (Repair.missing(level, Repair.cell(now, i)) && !Builder.set(level, site, now, i, changed, false)) now.gaps.add(i);
        }
        Builder.apply(level, changed);
    }

    // ---- Walking over them ----

    record Link(Site.Building bridge, Gate from, Gate to) {}

    /** The bridges that end at each home, finished or not. Homes without any are left out. */
    private static Map<Site.Building, List<Link>> links(Site site) {
        Map<End, Gate> ends = new HashMap<>();
        for (Site.Building b : site.buildings) if (TreeHome.is(b.plan)) for (Gate g : opened(b)) ends.put(g.end, g);
        Map<Site.Building, List<Link>> out = new IdentityHashMap<>();
        if (ends.isEmpty()) return out;
        for (Site.Building b : site.buildings) {
            if (!is(b.plan)) continue;
            Span s = of(b.plan);
            Gate from = ends.get(s.a.plus(b.corner)), to = ends.get(s.b.plus(b.corner));
            if (from == null || to == null || from.home == to.home) continue;
            out.computeIfAbsent(from.home, k -> new ArrayList<>()).add(new Link(b, from, to));
            out.computeIfAbsent(to.home, k -> new ArrayList<>()).add(new Link(b, to, from));
        }
        return out;
    }

    private static List<Gate> opened(Site.Building b) {
        TreeHome home = TreeHome.of(b.plan);
        List<Gate> out = new ArrayList<>();
        for (TreeHome.Side side : TreeHome.Side.values()) if (home.gate(side) >= 0) out.add(gate(b, home, side, home.gate(side)));
        return out;
    }

    /** A number for each home with bridges, the same for those that people can walk between. */
    private static Map<Site.Building, Integer> groups(Map<Site.Building, List<Link>> links) {
        Map<Site.Building, Integer> out = new IdentityHashMap<>();
        int n = 0;
        for (Site.Building home : links.keySet()) {
            if (out.putIfAbsent(home, ++n) != null) continue;
            List<Site.Building> todo = new ArrayList<>(List.of(home));
            while (!todo.isEmpty()) for (Link l : links.get(todo.removeLast())) if (out.putIfAbsent(l.to.home, n) == null) todo.add(l.to.home);
        }
        return out;
    }

    /** Where someone who looks out from this home can stroll to: over up to three bridges. Empty if there is none. */
    static List<Vec3> stroll(Site site, Site.Building home) {
        if (!TreeHome.is(home.plan)) return List.of();
        // This is asked for all the time, and hardly ever changes.
        List<Object> now = new ArrayList<>(List.of(site.buildings.size()));
        for (Site.Building b : site.buildings) if (is(b.plan) ? whole(b) : TreeHome.is(b.plan)) now.add(b);
        if (!now.equals(site.strollsFor)) {
            site.strolls.clear();
            site.links = links(site);
        }
        site.strollsFor = now;
        return site.strolls.computeIfAbsent(home, h -> walk(site, h));
    }

    private static List<Vec3> walk(Site site, Site.Building home) {
        List<Vec3> out = new ArrayList<>();
        if (TreeHome.of(home.plan).gates().isEmpty()) return out;
        Set<Site.Building> been = new HashSet<>(Set.of(home));
        Site.Building at = home;
        for (int i = 0; i < 3; i++) {
            Link next = null;
            for (Link l : site.links.getOrDefault(at, List.of())) if (next == null && whole(l.bridge) && !been.contains(l.to.home)) next = l;
            if (next == null) break;
            out.addAll(way(next.from));
            BlockPos corner = next.bridge.corner;
            Span s = of(next.bridge.plan);
            List<Vec3> over = s.way().stream().map(p -> p.scale(1.0 / N).add(corner.getX(), corner.getY(), corner.getZ())).toList();
            // It may have been begun from the other side.
            out.addAll(s.a.equals(next.from.end.minus(corner)) ? over : over.reversed());
            out.addAll(way(next.to).reversed());
            at = next.to.home;
            been.add(at);
        }
        return out;
    }

    /** From where they look out to the gap in the rail. */
    private static List<Vec3> way(Gate g) {
        BlockPos c = g.home.corner;
        return TreeHome.of(g.home.plan).way(g.side, g.at).stream().map(p -> g.home.blueprint().turned(p, g.home.turns).scale(1.0 / N).add(c.getX(), c.getY(), c.getZ())).toList();
    }
}

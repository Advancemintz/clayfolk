package dev.clayfolk.city;

import dev.clayfolk.mini.Cell;
import dev.clayfolk.mini.MiniBlockEntity;
import dev.clayfolk.mini.MiniContent;
import dev.clayfolk.mini.Piece;
import dev.clayfolk.mini.PieceGrid;
import dev.clayfolk.mini.Shape;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Bridges between the decks of neighbouring tree homes. They only go through
 * air and leaves that grew, and keep a block away from anything a player may
 * have made. They cost no clay, as streets do.
 */
final class Bridges {
    /** Pieces from rail to rail, and how long one can be without ropes. */
    private static final int SHORTEST = 6, LONGEST = 42, STIFF = 18;
    /** Bridges for one home, and pieces kept free above the boards and between them and the ground. */
    private static final int EACH = 2, HEAD = 3, UNDER = 5;
    /** Ticks between looking for room for another, and how many ways to go are tried from one home. */
    private static final int LOOK = 200, TRIES = 16;

    private Bridges() {}

    /** Part of a deck's rail that could be opened. The two pieces are at {@code across} and one more, in the world's pieces. */
    private record Landing(boolean alongX, boolean up, int along, int across, int floor) {}

    /** Now and then a city looks for two homes to join. */
    static void work(ServerLevel level, Site site, long now) {
        if (Math.floorMod(now + site.city * 37L, LOOK) != 0 || site.siege || site.razed > 0) return;
        for (Site.Building b : site.buildings) if (Bridge.is(b.plan) && !b.finished()) return;
        List<Site.Building> homes = homes(site);
        if (homes.size() < 2) return;
        // One home at a time, as this takes a while.
        Site.Building b = find(level, site, homes.get(Math.floorMod(now / LOOK, homes.size())));
        if (b != null) site.buildings.add(b);
    }

    /** Puts one up at once. False if no two homes can be joined. */
    static boolean join(ServerLevel level, Site site) {
        Site.Building b = find(level, site);
        if (b == null) return false;
        site.buildings.add(b);
        Builder.raise(level, site, b, b.blueprint().parts().size(), false, Long.MAX_VALUE);
        return true;
    }

    /** The shortest bridge there is room for, between homes that are not joined yet. Null if there is none. */
    static Site.Building find(ServerLevel level, Site site) {
        for (Site.Building b : homes(site)) {
            Site.Building x = find(level, site, b);
            if (x != null) return x;
        }
        return null;
    }

    private static List<Site.Building> homes(Site site) {
        return site.buildings.stream().filter(b -> deck(b) && b.finished() && b.gaps.isEmpty()).toList();
    }

    private record Plan(double score, Landing near, Landing far, int length, Site.Building other) {}

    /** The same, from this home. */
    private static Site.Building find(ServerLevel level, Site site, Site.Building a) {
        List<Site.Building> bridges = site.buildings.stream().filter(b -> Bridge.is(b.plan)).toList();
        if (full(bridges, a) || !Builder.loaded(level, a) || !stands(level, a)) return null;
        List<Landing> here = null;
        List<Plan> plans = new ArrayList<>();
        for (Site.Building b : homes(site)) {
            // Nothing longer than the longest, and a home is up to four blocks wide.
            if (b == a || Math.abs(a.corner.getX() - b.corner.getX()) > 15 || Math.abs(a.corner.getZ() - b.corner.getZ()) > 15 || full(bridges, b)
                    || bridges.stream().anyMatch(x -> joins(x, a) && joins(x, b)) || !Builder.loaded(level, b) || !stands(level, b)) continue;
            if (here == null) here = landings(level, a);
            List<Landing> there = landings(level, b);
            for (Landing from : here) {
                // One way to go from each place is enough.
                Plan best = null;
                for (Landing to : there) {
                    if (from.alongX != to.alongX || from.up == to.up) continue;
                    Landing near = from.up ? from : to, far = from.up ? to : from;
                    int length = far.along - near.along + 1, aside = Math.abs(far.across - near.across), climb = Math.abs(far.floor - near.floor);
                    if (length < SHORTEST || length > LONGEST || aside * 2 > length || climb * 2 > (length - 1) * 0.6) continue;
                    double score = length + aside * 2 + climb * 2;
                    if (best == null || score < best.score) best = new Plan(score, near, far, length, b);
                }
                if (best != null) plans.add(best);
            }
        }
        plans.sort(java.util.Comparator.comparingDouble(Plan::score));
        for (Plan p : plans.subList(0, Math.min(TRIES, plans.size()))) {
            Site.Building x = between(p.near, p.far, p.length);
            if (room(level, site, x, a, p.other)) return x;
        }
        return null;
    }

    private static boolean full(List<Site.Building> bridges, Site.Building home) {
        return bridges.stream().filter(x -> joins(x, home)).count() >= EACH;
    }

    private static boolean deck(Site.Building b) {
        return TreeHome.is(b.plan) && TreeHome.of(b.plan).kind() != TreeHome.Kind.HOLLOW;
    }

    /** Whether the trunk still holds it up. */
    private static boolean stands(ServerLevel level, Site.Building b) {
        TreeHome home = TreeHome.of(b.plan);
        for (int y = 0; y < home.level(); y++) {
            BlockState s = level.getBlockState(b.corner.offset(1, y, 1));
            // A lookout is on the leaves.
            if (!s.is(home.trunk()) && !(home.kind() == TreeHome.Kind.LOOKOUT && y > 2 && Trees.leaf(s))) return false;
        }
        return true;
    }

    /** Whether one end of a bridge is on this home's deck. */
    private static boolean joins(Site.Building bridge, Site.Building home) {
        return deck(home) && end(bridge, home) != 0;
    }

    /** 1 if the near end is on this deck, 2 if the far one is, or 0. */
    private static int end(Site.Building bridge, Site.Building home) {
        List<Vec3> way = Bridge.of(bridge.plan).way();
        if (on(home, world(bridge, way.getFirst()))) return 1;
        return on(home, world(bridge, way.getLast())) ? 2 : 0;
    }

    private static boolean on(Site.Building home, Vec3 p) {
        double x = p.x - home.corner.getX(), z = p.z - home.corner.getZ();
        return x > 0 && z > 0 && x < home.blueprint().blocksX(home.turns) && z < home.blueprint().blocksZ(home.turns)
                && Math.abs(p.y - home.corner.getY() - floor(home) / 4.0) < 0.3;
    }

    private static Vec3 world(Site.Building b, Vec3 pieces) {
        return pieces.scale(0.25).add(b.corner.getX(), b.corner.getY(), b.corner.getZ());
    }

    /** The first layer of pieces above a home's floor. */
    private static int floor(Site.Building home) {
        TreeHome h = TreeHome.of(home.plan);
        return h.level() * 4 + (h.kind() == TreeHome.Kind.LOOKOUT ? 1 : 0);
    }

    /** Every place on a deck's edge with a plain rail, open sky above it, and room to stand behind it. */
    private static List<Landing> landings(ServerLevel level, Site.Building home) {
        Blueprint bp = home.blueprint();
        Set<Long> up = new HashSet<>(), rail = new HashSet<>();
        for (Blueprint.Part p : bp.parts()) {
            Blueprint.Part q = bp.turned(p, home.turns);
            up.add(key(q.x(), q.y(), q.z()));
            if (p.kind() == 'p') rail.add(key(q.x(), q.y(), q.z()));
        }
        int n = bp.width(), f = floor(home), x0 = home.corner.getX() * 4, y0 = home.corner.getY() * 4, z0 = home.corner.getZ() * 4;
        List<Landing> out = new ArrayList<>();
        for (int side = 0; side < 4; side++) {
            boolean alongX = side < 2, high = (side & 1) == 0;
            for (int c = 1; c + 2 < n; c++) {
                boolean good = true;
                for (int k = 0; k < 2 && good; k++) {
                    for (int in = 0; in < 3 && good; in++) {
                        int a = high ? n - 1 - in : in, x = alongX ? a : c + k, z = alongX ? c + k : a;
                        good = up.contains(key(x, f - 1, z)) && !up.contains(key(x, f + 1, z)) && !up.contains(key(x, f + 2, z))
                                && (in == 0 ? rail.contains(key(x, f, z)) && railing(level, Cell.of(x0 + x, y0 + f, z0 + z)) : !up.contains(key(x, f, z)));
                    }
                }
                if (good) out.add(new Landing(alongX, high, (alongX ? x0 : z0) + (high ? n - 1 : 0), (alongX ? z0 : x0) + c, y0 + f));
            }
        }
        return out;
    }

    private static long key(int x, int y, int z) {
        return (long) x << 40 | (long) y << 20 | z;
    }

    /** Still a rail, and not opened for another bridge. */
    private static boolean railing(ServerLevel level, Cell c) {
        Piece p = piece(level, c);
        return p != null && p.shape() == Shape.POST;
    }

    private static Piece piece(ServerLevel level, Cell c) {
        return level.getBlockEntity(c.block()) instanceof MiniBlockEntity m ? m.grid().get(c.x(), c.y(), c.z()) : null;
    }

    private static Site.Building between(Landing near, Landing far, int length) {
        // The corner is the lowest block of all, so it has to be drawn once to find out.
        boolean rope = length > STIFF;
        Bridge all = new Bridge(rope, near.alongX, near.along, length, near.across, far.across, near.floor, far.floor);
        int low = Integer.MAX_VALUE, side = Integer.MAX_VALUE;
        for (int i = 0; i < length; i++) {
            low = Math.min(low, all.layer(i));
            side = Math.min(side, all.across(i) - 1);
        }
        int along = near.along >> 2, y = low >> 2, across = side >> 2;
        Bridge b = new Bridge(rope, near.alongX, near.along - along * 4, length, near.across - across * 4, far.across - across * 4, near.floor - y * 4, far.floor - y * 4);
        return new Site.Building(b.plan(), near.alongX ? new BlockPos(along, y, across) : new BlockPos(across, y, along), 0, 0);
    }

    private static boolean room(ServerLevel level, Site site, Site.Building x, Site.Building a, Site.Building b) {
        Bridge bridge = Bridge.of(x.plan);
        Set<BlockPos> through = new HashSet<>(), parts = new HashSet<>();
        for (Blueprint.Part p : bridge.parts()) {
            Cell c = Builder.cell(x, p);
            parts.add(c.block());
            through.add(c.block());
        }
        for (int i = 0; i < bridge.length(); i++) {
            for (int k = 0; k < 2; k++) {
                int along = bridge.start() + i, over = bridge.across(i) + k;
                int px = bridge.alongX() ? along : over, pz = bridge.alongX() ? over : along;
                for (int up = 1; up <= HEAD; up++) through.add(Builder.cell(x, new Blueprint.Part(px, bridge.layer(i) + up, pz, 's')).block());
            }
        }
        for (BlockPos p : through) {
            if (!Ground.loaded(level, p.getX(), p.getZ())) return false;
            if (within(a, p) || within(b, p)) continue;
            BlockState s = level.getBlockState(p);
            if (Road.is(s) || !Trees.leaf(s) && !Builder.free(level, p)) return false;
        }
        for (BlockPos p : parts) {
            if (within(a, p) || within(b, p)) continue;
            // Not into a wall, over a fire or a roof, or so low that it is in the way.
            for (Ring r : site.walls()) if (r.covers(p.getX() - 1, p.getZ() - 1, p.getX() + 1, p.getZ() + 1)) return false;
            for (BlockPos fire : site.fires()) if (Math.abs(fire.getX() - p.getX()) < 2 && Math.abs(fire.getZ() - p.getZ()) < 2) return false;
            for (Site.Building o : site.buildings) if (o != a && o != b && !Bridge.is(o.plan) && within(o, p)) return false;
            int ground = Ground.top(level, p.getX(), p.getZ());
            if (ground != Ground.NONE && p.getY() * 4 < ground * 4 + UNDER - 1) return false;
            for (BlockPos q : BlockPos.betweenClosed(p.offset(-1, -1, -1), p.offset(1, 1, 1))) {
                if (!Trees.grown(level.getBlockState(q)) && !ours(level, site, q)) return false;
            }
        }
        return true;
    }

    /** In a building's outline, at any height. */
    private static boolean within(Site.Building b, BlockPos p) {
        return p.getX() >= b.corner.getX() && p.getX() < b.corner.getX() + b.blueprint().blocksX(b.turns)
                && p.getZ() >= b.corner.getZ() && p.getZ() < b.corner.getZ() + b.blueprint().blocksZ(b.turns);
    }

    private static boolean ours(ServerLevel level, Site site, BlockPos p) {
        BlockState s = level.getBlockState(p);
        return Road.is(s) || s.is(MiniContent.MINI_BLOCK) && site.buildings.stream().anyMatch(b -> within(b, p));
    }

    /** Cuts the leaves in the way, and opens the rails of both decks. */
    static void clear(ServerLevel level, Site.Building x) {
        Bridge b = Bridge.of(x.plan);
        Set<BlockPos> cut = new HashSet<>();
        for (int i = 0; i < b.length(); i++) {
            for (int k = -1; k < 3; k++) {
                int along = b.start() + i, over = b.across(i) + k;
                int px = b.alongX() ? along : over, pz = b.alongX() ? over : along;
                for (int up = 0; up <= HEAD; up++) cut.add(Builder.cell(x, new Blueprint.Part(px, b.layer(i) + up, pz, 's')).block());
                if ((i == 0 || i == b.length() - 1) && k >= 0 && k < 2) {
                    Cell c = Builder.cell(x, new Blueprint.Part(px, b.layer(i), pz, 's'));
                    if (railing(level, c)) Builder.remove(level, c);
                }
            }
        }
        for (BlockPos p : cut) if (Trees.leaf(level.getBlockState(p))) level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
    }

    /** Whether a bridge starts here, so that a mended rail does not close it again. */
    static boolean opens(Site site, Cell cell) {
        for (Site.Building x : site.buildings) {
            if (!Bridge.is(x.plan) || x.done == 0) continue;
            Bridge b = Bridge.of(x.plan);
            for (int i : new int[] {0, b.length() - 1}) {
                for (int k = 0; k < 2; k++) {
                    int along = b.start() + i, over = b.across(i) + k;
                    if (Builder.cell(x, new Blueprint.Part(b.alongX() ? along : over, b.layer(i), b.alongX() ? over : along, 's')).equals(cell)) return true;
                }
            }
        }
        return false;
    }

    /** A home's door, and the way over its first bridge to where the neighbours have a view. */
    static Scene.Door door(Site site, Site.Building home) {
        Scene.Door door = home.door();
        if (!deck(home)) return door;
        for (Site.Building x : site.buildings) {
            if (!Bridge.is(x.plan) || !x.finished() || !x.gaps.isEmpty()) continue;
            int end = end(x, home);
            if (end == 0) continue;
            for (Site.Building other : site.buildings) {
                if (other == home || !joins(x, other) || !other.finished()) continue;
                List<Vec3> way = new ArrayList<>(Bridge.of(x.plan).way().stream().map(p -> world(x, p)).toList());
                if (end == 2) Collections.reverse(way);
                List<Vec3> visit = new ArrayList<>(over(home, way.getFirst())), back = over(other, way.getLast());
                visit.addAll(way);
                visit.addAll(back.reversed());
                return new Scene.Door(door.at(), door.way(), door.watch(), visit);
            }
        }
        return door;
    }

    /** From the place with a view to the opening in the rail, around the trunk. */
    private static List<Vec3> over(Site.Building home, Vec3 gap) {
        Blueprint bp = home.blueprint();
        List<Vec3> way = bp.way();
        Vec3 view = way.get(way.size() - 2), corner = new Vec3(bp.width() - view.x, view.y, view.z);
        Vec3 here = world(home, bp.turned(view, home.turns)), there = world(home, bp.turned(corner, home.turns));
        // One piece in from the rail.
        double w = bp.blocksX(home.turns), d = bp.blocksZ(home.turns), x = gap.x - home.corner.getX(), z = gap.z - home.corner.getZ();
        double inX = x < 0.25 ? 0.4 : x > w - 0.25 ? -0.4 : 0, inZ = z < 0.25 ? 0.4 : z > d - 0.25 ? -0.4 : 0;
        Vec3 in = new Vec3(gap.x + inX, here.y, gap.z + inZ);
        // The side across from the view is reached by the front.
        boolean far = Math.abs(in.subtract(here).dot(there.subtract(here).normalize()) - there.distanceTo(here)) < 0.3;
        return far ? List.of(here, there, in) : List.of(here, in);
    }
}

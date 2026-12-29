package dev.clayfolk.city;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/**
 * Lays streets inside settlements, trails to their clay pits, and roads from
 * each settlement to the nearest one of its own faction. All of it is for show: it uses earth
 * and stone from nearby, so the core does not need to know.
 */
final class Roads {
    static final int LEG = 24;
    private static final int SIGHT = 112, PER_TICK = 4, REACH = 1000;
    /** Ticks between looking one street over for holes. */
    static final int MEND = 60;
    /** Roads run beside the straight line, to leave room for a long wall on it. */
    private static final int ASIDE = 5;

    private final Cities cities;
    private final List<Line> lines = new ArrayList<>();
    private List<CoreView.Brief> known = List.of();
    private List<CoreView.Truce> agreed = List.of();

    /** A pair of neighbours, and the kind of road they deserve. */
    record Line(CoreView.Brief a, CoreView.Brief b, int tier) {}

    Roads(Cities cities) {
        this.cities = cities;
    }

    void clear() {
        lines.clear();
        known = List.of();
        agreed = List.of();
    }

    /** What a settlement of this stage walks on. */
    static int tier(int stage) {
        return Math.clamp(stage, Road.TRAIL, Road.STONE);
    }

    // ---- In the settlement ----

    void work(ServerLevel level, Site s, int stage, long now) {
        int tier = Math.max(tier(stage), s.paved), behind = 0;
        Road next = null;
        for (Road r : s.streets) {
            r.improve(s.distanceTo(r.from.getX(), r.from.getZ()) < Builder.RADIUS + 4 ? tier : Math.min(tier, Road.GRAVEL));
            if (r.finished() || !Ground.loaded(level, r.from.getX(), r.from.getZ())) continue;
            behind++;
            if (next == null) next = r;
        }
        // Catch up quickly after days were skipped, and take their time otherwise.
        boolean hurry = behind > 2;
        if (next != null && (hurry || now % (next.left() > 40 ? 2 : 10) == 0)) {
            for (int i = 0; i < (hurry ? PER_TICK : 1) && !next.finished(); i++) {
                if (next.lay(level, s.folk(), !hurry)) continue;
                // Someone is in the way. Get on with another, and come back to it.
                s.streets.remove(next);
                s.streets.add(next);
                break;
            }
        }
        if (now % 10 == 2) plan(level, s, tier);
        if (now % MEND == 7 && !s.siege && !s.streets.isEmpty()) {
            Road r = s.streets.get((int) (now / MEND % s.streets.size()));
            BlockPos filled = r.mend(level, s.folk(), p -> s.buildings.stream().anyMatch(b -> b.covers(p)) || s.walls().stream().anyMatch(w -> w.columns.stream().anyMatch(c -> !c.gate() && c.pos().getX() == p.getX() && c.pos().getZ() == p.getZ())));
            if (filled != null) for (Road other : s.streets) if (other != r) other.join(level, s.folk(), filled);
        }
    }

    /** Works out one more street: first around the fire, then to each door, then to the pits. */
    private void plan(ServerLevel level, Site s, int tier) {
        Set<BlockPos> had = new HashSet<>();
        for (Road r : s.streets) had.add(r.from);
        for (BlockPos fire : s.fires()) {
            if (had.contains(fire)) continue;
            List<BlockPos> round = new ArrayList<>();
            for (int k = 0; k <= 12; k++) {
                double a = Math.PI * 2 * k / 12;
                round.add(fire.offset((int) Math.round(Math.cos(a) * 1.6), 0, (int) Math.round(Math.sin(a) * 1.6)));
            }
            s.streets.add(new Road(fire, round, tier));
            return;
        }
        for (BlockPos fire : s.quarters) {
            if (had.contains(fire.below()) || !cities.loaded(BlockPos.containing(Vec3.atCenterOf(fire).lerp(Vec3.atCenterOf(s.center), 0.5)), 48)) continue;
            s.streets.add(new Road(fire.below(), avenue(level, s, fire), tier));
            return;
        }
        for (Site.Building b : s.buildings) {
            // They walk to the colossus from the day its pit is there.
            if (!b.finished() && !(Cradle.is(b.plan) && b.done > 0) || b.art() && !b.apart() && !Jetty.is(b.plan) || had.contains(b.corner) || !Builder.loaded(level, b)) continue;
            s.streets.add(new Road(b.corner, street(level, s, b), tier));
            return;
        }
        for (Route r : s.routes.values()) {
            BlockPos end = BlockPos.containing(r.end());
            if (!r.complete || !r.found || r.shut != null || had.contains(end)) continue;
            // It stops at the edge of the diggings.
            List<BlockPos> way = r.points().stream().map(BlockPos::containing).filter(p -> !p.closerThan(end, 4) && !p.closerThan(s.center, 1.5)).toList();
            s.streets.add(new Road(end, way, Math.min(tier, Road.GRAVEL)));
            return;
        }
    }

    /** The street from a district to the first fire, through the gates if it can. */
    private static List<BlockPos> avenue(ServerLevel level, Site s, BlockPos fire) {
        Map<Long, Double> dear = new HashMap<>();
        for (Ring r : s.walls()) for (Wall.Column c : r.columns) if (!c.gate()) dear.put(Wall.key(c.pos().getX(), c.pos().getZ()), 30.0);
        Jetty.around(s, (x, z) -> dear.putIfAbsent(Wall.key(x, z), 10.0));
        for (Road r : s.streets) for (BlockPos p : r.way) dear.putIfAbsent(Wall.key(p.getX(), p.getZ()), -0.6);
        Wall.Surveyor land = new Wall.Surveyor(level, (x, z) -> Math.max(0, 0.6 + dear.getOrDefault(Wall.key(x, z), 0.0) + wet(level, x, z)));
        land.narrow = true;
        land.pull = 1.5;
        for (BlockPos f : List.of(fire, s.center)) land.joins.add(Wall.key(f.getX(), f.getZ()));
        List<BlockPos> path = land.path(fire, s.center, 4000);
        return path == null || path.size() < 3 ? List.of() : path;
    }

    /** How people walk from a district to the first fire, or null while there is no way. */
    Route avenue(Site s, BlockPos fire) {
        for (Road r : s.streets) {
            if (!r.from.equals(fire.below())) continue;
            if (r.way.isEmpty()) return null;
            // Every few steps is plenty, as this goes to each player.
            List<Vec3> points = new ArrayList<>();
            for (int i = 0; i < r.way.size(); i++) if (i % 3 == 0 || i == r.way.size() - 1) points.add(Vec3.atBottomCenterOf(r.way.get(i)));
            return new Route(points, true, true);
        }
        return null;
    }

    /** From a door to the fire, or to the first street on the way. */
    private static List<BlockPos> street(ServerLevel level, Site s, Site.Building b) {
        BlockPos fire = s.fire(b.doorX(), b.doorZ());
        Set<Long> streets = new HashSet<>();
        for (Road r : s.streets) for (BlockPos p : r.way) streets.add(Wall.key(p.getX(), p.getZ()));
        Wall.Surveyor land = new Wall.Surveyor(level, (x, z) -> s.distanceTo(x + 0.5, z + 0.5) > Builder.RADIUS + 4 ? -1 : streets.contains(Wall.key(x, z)) ? 0 : 0.8 + wet(level, x, z));
        land.narrow = true;
        land.joins.add(Wall.key(fire.getX(), fire.getZ()));
        int x = (int) Math.floor(b.doorX()), z = (int) Math.floor(b.doorZ()), y = Ground.top(level, x, z);
        if (y == Ground.NONE) return List.of();
        List<BlockPos> path = land.path(new BlockPos(x, y, z), fire, 700);
        if (path == null) return List.of();
        int end = 1;
        while (end < path.size() - 1 && !streets.contains(Wall.key(path.get(end).getX(), path.get(end).getZ()))) end++;
        return path.subList(0, Math.min(end + 1, path.size() - 1));
    }

    /** A short way round on land is better than a bridge. */
    private static double wet(ServerLevel level, int x, int z) {
        return Ground.loaded(level, x, z) && Ground.top(level, x, z) == Ground.NONE ? 1.5 : 0;
    }

    static void decay(ServerLevel level, Site s, RandomSource random) {
        for (Road r : s.streets) r.crumble(level, random);
    }

    // ---- Between settlements ----

    /**
     * Who has a road to whom: everyone past a camp, to the nearest friend. A
     * road that has been begun stays, even if one end changes hands. Rivals with
     * a truce share one too. If they fall out it is left as it is, unfinished or not.
     */
    static List<Line> pairs(List<CoreView.Brief> all, List<CoreView.Truce> truces, List<Highway> built) {
        List<CoreView.Brief> there = all.stream().filter(b -> b.alive() && b.stage() >= 1).toList();
        List<Line> out = new ArrayList<>();
        Set<Long> had = new HashSet<>();
        for (CoreView.Brief a : there) {
            CoreView.Brief b = null;
            double least = REACH;
            for (CoreView.Brief o : there) {
                double d = Math.hypot(o.x() - a.x(), o.z() - a.z());
                if (o != a && o.friend(a) && d < least) {
                    least = d;
                    b = o;
                }
            }
            if (b == null) continue;
            CoreView.Brief first = a.id() < b.id() ? a : b, second = first == a ? b : a;
            if (had.add(Wall.key(first.id(), second.id()))) out.add(new Line(first, second, tier(Math.min(a.stage(), b.stage()))));
        }
        for (CoreView.Truce t : truces) {
            CoreView.Brief a = null, b = null;
            for (CoreView.Brief o : there) {
                if (o.id() == t.a()) a = o;
                if (o.id() == t.b()) b = o;
            }
            if (a == null || b == null || Math.hypot(a.x() - b.x(), a.z() - b.z()) >= REACH) continue;
            if (had.add(Wall.key(a.id(), b.id()))) out.add(new Line(a, b, tier(Math.min(a.stage(), b.stage()))));
        }
        for (Highway h : built) {
            if (h.truce()) continue;
            CoreView.Brief a = end(there, h, 0), b = end(there, h, 1);
            if (a != null && b != null && !h.legs.isEmpty() && had.add(Wall.key(a.id(), b.id()))) out.add(new Line(a, b, tier(Math.min(a.stage(), b.stage()))));
        }
        return out;
    }

    /** The settlement at one end of a road, if it still stands where it did. */
    private static CoreView.Brief end(List<CoreView.Brief> there, Highway h, int k) {
        for (CoreView.Brief b : there) if (b.id() == h.line.get(k) && b.x() == h.line.get(2 + k * 2) && b.z() == h.line.get(3 + k * 2)) return b;
        return null;
    }

    /** The trail from an outpost to its city. Nobody has a number below 0. */
    private static Line home(CoreView.Outpost o, List<CoreView.Brief> all) {
        return new Line(new CoreView.Brief(-1, o.faction(), o.x(), o.z(), 0, 0, true), all.get(o.city()), Road.TRAIL);
    }

    /** Plans or lays one more bit of whatever road a player could see. */
    void extend(ServerLevel level, List<Highway> built, List<CoreView.Brief> all, List<CoreView.Truce> truces, List<CoreView.Outpost> outposts) {
        if (!all.equals(known) || !truces.equals(agreed)) {
            known = all;
            agreed = truces;
            lines.clear();
            lines.addAll(pairs(all, truces, built));
        }
        List<Line> now = new ArrayList<>(lines);
        for (CoreView.Outpost o : outposts) if (o.open()) now.add(home(o, all));
        for (Line l : now) {
            Vec3 a = cities.place(l.a.x(), l.a.z()), b = cities.place(l.b.x(), l.b.z());
            int legs = Math.max(1, (int) Math.ceil(a.distanceTo(b) / LEG));
            Highway mine = null;
            for (int i = 0; i < legs; i++) {
                Vec3 mid = a.lerp(b, (i + 0.5) / legs);
                if (level.players().stream().noneMatch(p -> Math.hypot(p.getX() - mid.x, p.getZ() - mid.z) < SIGHT)) continue;
                if (mine == null) mine = find(built, l);
                Road leg = mine.legs.get(i);
                if (leg != null) leg.improve(l.tier);
                else if (cities.loaded(BlockPos.containing(mid), LEG) && leg(level, l, mine, i, legs, a, b)) return;
            }
        }
    }

    /** Lays a few blocks of the legs that players are near. */
    void tick(ServerLevel level, List<Highway> built) {
        int left = PER_TICK;
        for (Highway h : built) {
            for (Road r : h.legs.values()) {
                if (level.players().stream().noneMatch(p -> Math.hypot(p.getX() - r.from.getX(), p.getZ() - r.from.getZ()) < SIGHT + LEG) || r.finished()) continue;
                while (left > 0 && !r.finished() && r.lay(level, Faction.of((int) (long) h.line.get(6)), false)) left--;
                if (left == 0) return;
            }
        }
    }

    private static Highway find(List<Highway> built, Line l) {
        List<Long> line = List.of((long) l.a.id(), (long) l.b.id(), l.a.x(), l.a.z(), l.b.x(), l.b.z(), (long) l.a.faction());
        // Whoever holds it now, it is the same road.
        for (Highway h : built) if (h.line.subList(0, 6).equals(line.subList(0, 6))) return h;
        if (!l.a.friend(l.b)) {
            line = new ArrayList<>(line);
            line.add(1L);
        }
        Highway h = new Highway(line, Map.of(), Map.of());
        built.add(h);
        return h;
    }

    /** Works out one leg. False if it has to wait for the settlement at that end. */
    private boolean leg(ServerLevel level, Line l, Highway mine, int i, int legs, Vec3 a, Vec3 b) {
        BlockPos[] ends = {cities.fire(l.a.id(), l.a.x(), l.a.z()), cities.fire(l.b.id(), l.b.x(), l.b.z())};
        if (i == 0 && ends[0] == null && cities.waiting(l.a.id(), l.a.x(), l.a.z())) return false;
        if (i == legs - 1 && ends[1] == null && cities.waiting(l.b.id(), l.b.x(), l.b.z())) return false;
        Map<Long, Double> dear = new HashMap<>();
        for (Site s : cities.sites()) {
            // Through a gate, rather than leaving a hole in a wall still going up.
            for (Ring r : s.walls()) for (Wall.Column c : r.columns) if (!c.gate()) dear.put(Wall.key(c.pos().getX(), c.pos().getZ()), 30.0);
            // Beside a jetty a bridge would be in the way of the boats.
            Jetty.around(s, (x, z) -> dear.putIfAbsent(Wall.key(x, z), 10.0));
        }
        Wall.Surveyor land = new Wall.Surveyor(level, (x, z) -> dear.getOrDefault(Wall.key(x, z), 0.0) + wet(level, x, z));
        land.narrow = true;
        for (BlockPos p : ends) if (p != null) land.joins.add(Wall.key(p.getX(), p.getZ()));
        BlockPos from = post(land, mine, i, legs, a, b, ends), to = post(land, mine, i + 1, legs, a, b, ends);
        List<BlockPos> path = from == null || to == null ? null : land.path(from, to, 3000);
        // A cliff, or something in the way: travellers find their own way from here.
        if (path == null || path.size() > LEG * 5) path = List.of();
        mine.legs.put(i, new Road(BlockPos.containing(a.lerp(b, (i + 0.5) / legs)), path, l.tier));
        return true;
    }

    private static BlockPos post(Wall.Surveyor land, Highway mine, int i, int legs, Vec3 a, Vec3 b, BlockPos[] ends) {
        BlockPos end = i == 0 ? ends[0] : i == legs ? ends[1] : null;
        if (end != null) return end;
        BlockPos p = mine.posts.get(i);
        if (p != null) return p;
        Vec3 at = a.lerp(b, (double) i / legs), way = b.subtract(a).normalize();
        p = land.near((int) Math.floor(at.x - way.z * ASIDE), (int) Math.floor(at.z + way.x * ASIDE), 7);
        if (p != null) mine.posts.put(i, p);
        return p;
    }
}

package dev.clayfolk.city;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * Finds the way for envoys and caravans walking between two cities, and for
 * robbers on their way to a spot in the country. It is looked for in
 * legs, only near players, and follows a road where there is one. Until a leg
 * has been looked at they walk straight on.
 */
final class Envoys {
    private static final int SIGHT = 112, AGAIN = 400;

    private final Cities cities;
    /** By both cities and where they are, the lower number first, as in {@link Highway#line}. */
    private final Map<List<Long>, Way> ways = new HashMap<>();
    private List<Trip> trips = List.of();
    private Route.Search search;
    private Way searched;
    private int searchedLeg;

    private static final class Way {
        final Vec3 a, b;
        final int first, second, legs;
        final Map<Integer, Route> known = new HashMap<>();
        final Map<Integer, BlockPos> posts = new HashMap<>();
        /** Legs that could not be looked at, and when to try again. */
        final Map<Integer, Long> later = new HashMap<>();
        /** The fires at each end, once they have a place in the world. */
        BlockPos start, finish;

        Way(Vec3 a, Vec3 b, int first, int second) {
            this.a = a;
            this.b = b;
            this.first = first;
            this.second = second;
            legs = Math.max(1, (int) Math.ceil(a.distanceTo(b) / Roads.LEG));
        }

        Vec3 mark(double leg) {
            return a.lerp(b, leg / legs);
        }
    }

    Envoys(Cities cities) {
        this.cities = cities;
    }

    void clear() {
        ways.clear();
        trips = List.of();
        search = null;
    }

    /** Everyone near a player, as of the last look. */
    List<Trip> trips() {
        return trips;
    }

    void look(ServerLevel level, List<CoreView.Envoys> all, List<Highway> roads, long now) {
        List<Trip> out = new ArrayList<>();
        Map<List<Long>, Way> used = new HashMap<>();
        for (CoreView.Envoys e : all) {
            // Robbers and those who live at an outpost, or bring supplies there, do not go to a city. Nobody has a number below 0.
            int to = e.what() == Trip.What.ROBBERS || e.what() == Trip.What.CREW || e.to() == e.city() ? -1 : e.to();
            boolean back = e.city() > to;
            List<Long> line = back ? List.of((long) to, (long) e.city(), e.x1(), e.z1(), e.x0(), e.z0())
                    : List.of((long) e.city(), (long) to, e.x0(), e.z0(), e.x1(), e.z1());
            Way w = ways.computeIfAbsent(line, k -> new Way(cities.place(k.get(2), k.get(3)), cities.place(k.get(4), k.get(5)), (int) (long) k.get(0), (int) (long) k.get(1)));
            used.put(line, w);
            BlockPos start = cities.fire(w.first, line.get(2), line.get(3)), finish = cities.fire(w.second, line.get(4), line.get(5));
            // What was found before led to where the fire was thought to be.
            if (!Objects.equals(start, w.start)) forget(w, 0);
            if (!Objects.equals(finish, w.finish)) forget(w, w.legs - 1);
            w.start = start;
            w.finish = finish;
            follow(w, line, roads);
            Trip t = new Trip(e.what(), e.city(), e.faction(), e.to(), e.left(), e.walk(), e.stay(), e.answer(), back, w.a, w.b, w.legs, Map.copyOf(w.known), e.load(), e.party());
            out.add(t);
            if (search == null) begin(level, w, t.along(0, now), now);
        }
        ways.keySet().retainAll(used.keySet());
        trips = out;
    }

    private void forget(Way w, int leg) {
        w.known.remove(leg);
        w.later.remove(leg);
        if (searched == w && searchedLeg == leg) search = null;
    }

    /** Takes over whatever has been laid of a road between the two. */
    private static void follow(Way w, List<Long> line, List<Highway> roads) {
        for (Highway h : roads) {
            if (!h.line.subList(0, 6).equals(line)) continue;
            h.posts.forEach((i, p) -> {
                // What was found before led to another spot.
                if (p.equals(w.posts.put(i, p))) return;
                w.known.remove(i);
                w.known.remove(i - 1);
            });
            h.legs.forEach((i, r) -> {
                if (r.way.size() > 1 && r.finished()) w.known.put(i, new Route(r.way.stream().map(Vec3::atBottomCenterOf).toList(), true, true));
            });
        }
    }

    /** Starts on the leg nearest to them that has not been looked at. */
    private void begin(ServerLevel level, Way w, double at, long now) {
        int best = -1;
        for (int i = 0; i < w.legs; i++) {
            if (w.known.containsKey(i) || w.later.getOrDefault(i, 0L) > now) continue;
            if (best >= 0 && Math.abs(i - at * w.legs) >= Math.abs(best - at * w.legs)) continue;
            Vec3 mid = w.mark(i + 0.5);
            if (level.players().stream().noneMatch(p -> Math.hypot(p.getX() - mid.x, p.getZ() - mid.z) < SIGHT) || !cities.loaded(BlockPos.containing(mid), Roads.LEG)) continue;
            best = i;
        }
        if (best < 0) return;
        BlockPos from = post(level, w, best), to = post(level, w, best + 1);
        if (from == null || to == null) {
            w.later.put(best, now + AGAIN);
            return;
        }
        search = new Route.Search(level, from, to.getX(), to.getZ(), cities.pass(Vec3.atBottomCenterOf(from), w.first, w.second));
        searched = w;
        searchedLeg = best;
    }

    /** Where two legs meet, or a fire at either end. */
    private BlockPos post(ServerLevel level, Way w, int i) {
        BlockPos fire = i == 0 ? w.start : i == w.legs ? w.finish : null;
        if (fire != null) return fire;
        BlockPos had = w.posts.get(i);
        if (had != null) return had;
        Wall.Surveyor land = new Wall.Surveyor(level, (x, z) -> 0);
        land.narrow = true;
        Vec3 at = w.mark(i);
        BlockPos p = land.near((int) Math.floor(at.x), (int) Math.floor(at.z), 7);
        if (p != null) w.posts.put(i, p);
        return p;
    }

    boolean busy() {
        return search != null;
    }

    /** Looks a little further. */
    void step(long nanos) {
        Route r = search.look(nanos);
        if (r == null) return;
        searched.known.putIfAbsent(searchedLeg, r);
        search = null;
    }

    /** What a player should be shown. */
    static List<Trip> near(List<Trip> trips, ServerPlayer p, double range, long now) {
        return trips.stream().filter(t -> {
            Scene.Pose at = t.pose(0, now);
            return at != null && Math.hypot(at.x() - p.getX(), at.z() - p.getZ()) < range;
        }).toList();
    }
}

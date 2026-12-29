package dev.clayfolk.city;

import dev.clayfolk.mini.MiniBlockEntity;
import dev.clayfolk.mini.MiniContent;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.LongPredicate;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Shows the walls the core says are there. Rings go up around cities as
 * players watch, and long walls appear a leg at a time near players. Finished
 * walls cost nothing.
 */
final class Walls {
    /** Distance from the hearth for each kind: at least, and at most. */
    private static final int[] NEAREST = {0, 13, 17, 21, 25}, FARTHEST = {0, 16, 20, 24, 28};
    /** The same for the wall around all of a great city. */
    private static final int[] OUTER = {40, 110};
    /** After telling the core of a hole, how long until its answer can be trusted. */
    static final int WAIT = 60;
    private static final int LEG = 24, SIGHT = 112, PER_TICK = 4;
    /** Walls further away than this from a city do not matter to anyone a player can see from there. */
    private static final int REACH = 420;
    /** Around another city's hearth, where no long wall goes. */
    private static final int BERTH = 32;

    private final Cities cities;
    private final GreatWall great = new GreatWall();
    /** Rings being worked out, a stretch each tick. */
    private final Map<Site, Plan> plans = new HashMap<>();
    /** Columns of long walls to put up, a few each tick. */
    private final Deque<Runnable> todo = new ArrayDeque<>();
    /** The next of their legs, while its way is being looked for. */
    private Leg leg;
    /** How long to look each tick. */
    private static final long LEG_NANOS = 1_500_000;

    private record Known(Around around, LongPredicate shore, long when) {}

    private final Map<Site, Known> arounds = new HashMap<>();

    Walls(Cities cities) {
        this.cities = cities;
    }

    void clear() {
        plans.clear();
        todo.clear();
        leg = null;
        arounds.clear();
    }

    void forget(Site s) {
        plans.remove(s);
        arounds.remove(s);
    }

    // ---- Getting past ----

    /** What people from this city meet on their way, looked at again every few seconds. */
    Around around(ServerLevel level, List<LongWall> built, Site s) {
        long now = level.getGameTime();
        Known k = arounds.get(s);
        if (k != null && Math.abs(now - k.when) < 100) return k.around;
        Around fresh = around(built, Vec3.atBottomCenterOf(s.center), w -> cities.friends(w.owner(), s.city), o -> o == s);
        // They keep to the way they are on unless something has changed.
        if (k != null && k.around.same(fresh)) fresh = k.around;
        arounds.put(s, new Known(fresh, shore(built, Vec3.atBottomCenterOf(s.center), w -> cities.friends(w.owner(), s.city), o -> o.faction == s.faction || cities.friends(o.city, s.city)), now));
        return fresh;
    }

    /** The water and cliffs that shut out people from this city, as of when {@link #around} was last asked. */
    LongPredicate shore(List<LongWall> built, Site s) {
        Known k = arounds.get(s);
        return k == null ? x -> false : k.shore;
    }

    /** The water and cliffs near {@code at} that only {@code open} cities and some long walls let them cross. */
    LongPredicate shore(List<LongWall> built, Vec3 at, Predicate<LongWall> lets, Predicate<Site> open) {
        return shore(cities.sites(), built, at, lets, open);
    }

    static LongPredicate shore(Iterable<Site> sites, List<LongWall> built, Vec3 at, Predicate<LongWall> lets, Predicate<Site> open) {
        List<Set<Long>> all = new ArrayList<>();
        for (Site s : sites) {
            if (s.ruin || s.fromCenter(at.x, at.z) > REACH || open.test(s)) continue;
            // A wall that is still going up stops nobody yet.
            for (Ring r : s.walls()) if (r.finished() && !r.shore().isEmpty()) all.add(r.shore());
        }
        for (LongWall w : built) {
            if (w.left || lets.test(w)) continue;
            for (LongWall.Stretch s : w.stretches) if (!s.shore.isEmpty() && Math.hypot(s.from.getX() - at.x, s.from.getZ() - at.z) <= REACH) all.add(s.shore);
        }
        return all.isEmpty() ? k -> false : k -> {
            for (Set<Long> a : all) if (a.contains(k)) return true;
            return false;
        };
    }

    /** The same for anyone near {@code at}, let through by some long walls, who may enter {@code open} cities. */
    Around around(List<LongWall> built, Vec3 at, Predicate<LongWall> lets, Predicate<Site> open) {
        return around(cities.sites(), built, at, lets, open);
    }

    static Around around(Iterable<Site> sites, List<LongWall> built, Vec3 at, Predicate<LongWall> lets, Predicate<Site> open) {
        List<Around.Round> rounds = new ArrayList<>();
        for (Site s : sites) {
            if (s.ruin || s.fromCenter(at.x, at.z) > REACH) continue;
            boolean in = open.test(s);
            List<Ring> rings = new ArrayList<>(in ? s.rings : List.of());
            if (s.outer != null) rings.add(s.outer);
            else if (!in && s.ring() != null) rings.add(s.ring());
            for (Ring r : rings) {
                if (r.standing() == 0) continue;
                List<Vec3> gates = new ArrayList<>();
                if (in) for (Ring.Gate g : r.gates()) gates.add(middle(g, r.columns));
                if (!in || !gates.isEmpty()) rounds.add(new Around.Round(r.outline(s.center), gates));
            }
        }
        List<Around.Line> lines = new ArrayList<>();
        for (LongWall w : built) {
            List<Around.Stretch> all = new ArrayList<>();
            List<Vec3> gates = new ArrayList<>();
            for (LongWall.Stretch s : w.stretches) {
                if (Math.hypot(s.from.getX() - at.x, s.from.getZ() - at.z) > REACH) continue;
                all.add(new Around.Stretch(s.from.getX() + 0.5, s.from.getZ() + 0.5, s.to.getX() + 0.5, s.to.getZ() + 0.5));
                for (Ring.Gate g : s.gates) gates.add(middle(g, s.columns));
            }
            if (!all.isEmpty()) lines.add(new Around.Line(all, gates, w.left || w.old && gates.isEmpty() || lets.test(w)));
        }
        return new Around(rounds, lines);
    }

    static Vec3 middle(Ring.Gate g, List<Wall.Column> columns) {
        Vec3 sum = Vec3.ZERO;
        for (int i : g.columns) sum = sum.add(Vec3.atBottomCenterOf(columns.get(i).pos()));
        return sum.scale(1.0 / g.columns.size());
    }

    /** Whether one of the gates of any long wall is here, by {@link Wall#key}. */
    static boolean longGate(List<LongWall> built, long key) {
        return longWall(built, key) != null;
    }

    /** The long wall that has a gate here, or null. */
    static LongWall longWall(List<LongWall> built, long key) {
        for (LongWall w : built) for (LongWall.Stretch s : w.stretches) for (Wall.Column c : s.columns) if (Wall.key(c.pos().getX(), c.pos().getZ()) == key) return w;
        return null;
    }

    /** Looks for holes in long walls, and fills those that were paid for. */
    void mend(ServerLevel level, List<LongWall> built, CoreView view, LongMend.Report report) {
        // While part of one is still going up, that part is no hole.
        if (todo.isEmpty()) LongMend.work(level, cities, built, view.longWalls(), level.getGameTime(), report);
    }

    /** Opens up long walls that nobody looks after any more, near players, and lets them crumble. */
    void leave(ServerLevel level, List<LongWall> built, CoreView view) {
        great.weather(level, built, level.getGameTime());
        for (LongWall w : built) {
            // Far parts of it are opened when somebody comes there.
            if (!w.left) w.left = GreatWall.abandoned(level, w, view);
            if (w.left) open(level, w);
        }
    }

    private static void open(ServerLevel level, LongWall w) {
        for (LongWall.Stretch s : w.stretches) for (Wall.Column c : s.columns) if (here(level, c) && Wall.isGate(level.getBlockState(c.pos()))) Wall.unhang(level, Wall.GREAT, c);
    }

    // ---- Around the city ----

    /** Returns pieces newly found missing, for the core to hear of. */
    int work(ServerLevel level, Site s, CoreView.City c, long now) {
        CoreView.Wall w = c.wall();
        if (w.tier() == 0 || w.most() == 0 || s.siege) return 0;
        Ring ring = s.ring();
        if (ring == null || ring.tier < w.tier()) {
            if (s.rings.size() > 1) strip(level, s, s.rings.getFirst().columns.size());
            else if (cities.loaded(s.center, FARTHEST[w.tier()] + 18)) plan(level, s, w.tier());
            return 0;
        }
        long inner = Math.min(w.inner(), w.most());
        raise(level, s, ring, Math.min(w.pieces(), inner), inner, now);
        // The old one is taken down as the new one goes up.
        int all = ring.columns.size();
        if (s.rings.size() > 1) strip(level, s, all == 0 ? Integer.MAX_VALUE : s.rings.getFirst().columns.size() * ring.done / all);
        else if (w.most() > inner && ring.finished()) {
            if (s.outer != null) raise(level, s, s.outer, w.pieces() - inner, w.most() - inner, now);
            else if (now % 5 == 0 || plans.containsKey(s)) planOuter(level, s);
        }
        return now % 5 == 0 ? holes(level, s, w, now) : 0;
    }

    /** What one column counts for in the core. */
    private static double worth(Site s, Ring r, CoreView.Wall w) {
        long inner = Math.min(w.inner(), w.most());
        return (double) (r == s.outer ? w.most() - inner : inner) / Math.max(1, r.columns.size());
    }

    /**
     * Looks for holes, and fills one that builders have brought enough for.
     * Returns the pieces in new ones.
     */
    private int holes(ServerLevel level, Site s, CoreView.Wall w, long now) {
        Ring main = s.ring();
        List<Ring> both = s.outer == null ? List.of(main) : List.of(main, s.outer);
        double paid = 1 - w.broken();
        for (Ring r : both) paid += r.gaps.size() * worth(s, r, w);
        for (Ring r : both) {
            if (r.gaps.isEmpty() || now < main.told || paid < worth(s, r, w)) continue;
            // The next one each time, as someone may be standing in this one.
            Integer i = r.gaps.higher(r.mended);
            r.mended = i == null ? -1 : i;
            if (i == null) i = r.gaps.first();
            if (here(level, r.columns.get(i)) && fill(level, s, r, i)) r.gaps.remove(i);
            break;
        }
        int lost = 0;
        for (Ring r : both) {
            if (r.done <= r.from) continue;
            int i = r.from + r.looked++ % r.standing();
            Wall.Column c = r.columns.get(i);
            if (!here(level, c)) continue;
            if (!Wall.holed(level, r.tier, c)) {
                Wall.adopt(level, r.tier, c, s.faction);
                r.gaps.remove(i); // someone put it back
            } else if (r.gaps.add(i)) {
                r.loose += worth(s, r, w);
                lost += (int) r.loose;
                r.loose -= (int) r.loose;
                main.told = now + WAIT;
            }
        }
        return lost;
    }

    /** False if there is still a hole. */
    private boolean fill(ServerLevel level, Site s, Ring ring, int i) {
        Wall.Column c = ring.columns.get(i);
        if (c.gate() || crossed(level, c, s.faction)) raise(level, s, ring, i, false);
        else Wall.mend(level, ring.tier, c, stuff(s, s.folk(), ring.tier), s.faction);
        return !Wall.holed(level, ring.tier, ring.columns.get(i));
    }

    /** Works out the wall around every district there is so far. */
    private void planOuter(ServerLevel level, Site s) {
        Plan p = plans.get(s);
        if (p == null) {
            p = new Plan(level, s, Wall.GREAT, true);
            plans.put(s, p);
        }
        // It is too big to be sure of all being loaded at once.
        if (!cities.loaded(p.ahead(), p.radius / 5 + 16) || !p.step()) return;
        plans.remove(s);
        s.outer = p.finish();
    }

    /** Brings one wall nearer to {@code pieces} of {@code most}. */
    private void raise(ServerLevel level, Site s, Ring ring, long pieces, long most, long now) {
        int all = ring.columns.size(), want = (int) (all * Math.min(pieces, most) / most);
        int behind = want - ring.done;
        if (behind < 0) {
            // Someone broke through.
            if (!here(level, ring.columns.get(ring.done - 1))) return;
            ring.done--;
            ring.gaps.remove(ring.done);
            Wall.remove(level, ring.tier, ring.columns.get(ring.done));
        }
        boolean hurry = behind > 6;
        if (behind > 0 && (hurry || now % 20 == 0)) {
            for (int i = 0; i < (hurry ? PER_TICK : 1); i++) {
                if (!here(level, ring.columns.get(ring.done)) || !raise(level, s, ring, ring.done, !hurry)) break;
                ring.done++;
            }
        }
    }

    private static boolean here(ServerLevel level, Wall.Column c) {
        return Ground.loaded(level, c.pos().getX(), c.pos().getZ());
    }

    /** Puts up one column. It becomes a gate where people walk already. */
    private boolean raise(ServerLevel level, Site s, Ring ring, int i, boolean noisy) {
        if (!ring.columns.get(i).gate() && crossed(level, ring.columns.get(i), s.faction)) ring.open(i);
        Wall.Column c = ring.columns.get(i);
        if (c.gate()) {
            ring.touched(i);
            return Wall.hang(level, ring.tier, c, ring.hinge(i), false, s.folk(), s.faction);
        }
        return Wall.raise(level, ring.tier, c, stuff(s, s.folk(), ring.tier), s.faction, noisy);
    }

    private void strip(ServerLevel level, Site s, int to) {
        Ring old = s.rings.getFirst();
        for (int i = 0; i < PER_TICK && old.from < Math.min(to, old.done); i++) Wall.remove(level, old.tier, old.columns.get(old.from++));
        if (old.from >= old.done) s.rings.removeFirst();
    }

    private void plan(ServerLevel level, Site s, int tier) {
        Plan p = plans.get(s);
        if (p == null || p.tier != tier) plans.put(s, p = new Plan(level, s, tier, false));
        if (!p.step()) return;
        plans.remove(s);
        s.rings.add(p.finish());
    }

    /** Soldiers keep the paths they already use. Those of others look for another. */
    private boolean crossed(ServerLevel level, Wall.Column c, int faction) {
        if (Road.is(level.getBlockState(c.pos()))) return true;
        double x = c.pos().getX() + 0.5, z = c.pos().getZ() + 0.5;
        for (Site s : cities.sites()) {
            if (s.faction != faction || s.distanceTo(x, z) > 300) continue;
            for (Route r : s.routes.values()) if (r.passes(x, z)) return true;
        }
        return false;
    }

    /** Presents are used first: wood in the early walls, stone in the later ones. Great walls are mostly cobblestone, with the faction's own stone as trim. */
    static Function<Character, Block> stuff(Site s, Faction folk, int tier) {
        return k -> {
            Block given = s == null ? null : Builder.given(s, tier <= Wall.EARTH);
            return given != null ? given : tier == Wall.GREAT && k == 'w' ? Blocks.COBBLESTONE : folk.material(k);
        };
    }

    /** Where builders at the wall stand. */
    static Vec3 post(Site s) {
        Ring r = s.outer != null && !s.outer.finished() ? s.outer : s.ring();
        if (r == null || r.columns.isEmpty()) return null;
        Vec3 at = Vec3.atBottomCenterOf(r.columns.get(Math.min(r.done, r.columns.size() - 1)).pos());
        Vec3 in = Vec3.atBottomCenterOf(s.center).subtract(at).multiply(1, 0, 1).normalize();
        return at.add(in.scale(1.1));
    }

    /** The most stops on the round that guards walk. */
    static final int BEAT = 96;

    /** The round just inside the newest wall, once that is done. Not through any house. */
    static List<Vec3> beat(Site s) {
        Ring r = s.ring();
        if (r == null || !r.finished() || r.columns.size() < 8) return List.of();
        List<Vec3> out = new ArrayList<>();
        int step = Math.max(3, (r.columns.size() + BEAT - 1) / BEAT);
        for (int i = 0; i < r.columns.size(); i += step) {
            Vec3 at = Vec3.atBottomCenterOf(r.columns.get(i).pos());
            Vec3 p = at.add(Vec3.atBottomCenterOf(s.center).subtract(at).multiply(1, 0, 1).normalize().scale(1.4));
            if (s.buildings.stream().noneMatch(b -> b.covers(BlockPos.containing(p.x, b.corner.getY(), p.z)))) out.add(p);
        }
        return out;
    }

    static void decay(ServerLevel level, Site s, RandomSource random) {
        for (Ring r : s.walls()) for (int i = r.from; i < r.done; i++) Wall.crumble(level, r.tier, r.columns.get(i), random);
    }

    /**
     * Works out a wall in the city's own shape, going around whatever is in the
     * way. Where there is a shore or a cliff not far out, it goes as far as that
     * and leaves the rest to it.
     */
    static final class Plan {
        /** Shapes stick out this much at most, and go this much further to reach water or a cliff. */
        private static final int[] SPREAD = {7, 14}, REACH = {8, 16};
        private static final int STOPS = 24, LOOK = 4, AGAIN = 4;

        final int tier;
        /** No part of it can be further out than this. */
        final int radius;
        private final boolean outer;
        private final Site site;
        private final ServerLevel level;
        private final Outline.Shape shape;
        private final Shore shore;
        private final Set<Long> houses = new HashSet<>();
        private Wall.Surveyor land;
        /** How far out it goes each way, once that is known. */
        private double[] r;
        /** The same before looking at the country, and the least that will do. */
        private final double[] plain, least;
        /** Where something in the country says how far out it goes. */
        private boolean[] held;
        private Outline line;
        private final List<BlockPos> path = new ArrayList<>(), corners = new ArrayList<>();
        /** Which way each stop on the way round is, in steps of the outline. */
        private final List<Integer> stops = new ArrayList<>();
        private BlockPos first;
        private int looked, next, again, skipped, tries;
        /** Places where it found no way on. */
        private int gaps;

        Plan(ServerLevel level, Site s, int tier, boolean outer) {
            this.tier = tier;
            this.outer = outer;
            this.level = level;
            site = s;
            shore = new Shore(level, s.center);
            least = houses(s, outer);
            double[] need = need(s, tier, outer, least);
            shape = Outline.shape(s.city * 31L + s.center.getX() * 7L + s.center.getZ(), need, SPREAD[outer ? 1 : 0]);
            plain = shape.r().clone();
            // Past the wall there is now, but not past the shore that wall ends at.
            for (Ring old : s.rings) {
                Outline had = Outline.around(s.center, old.columns.stream().map(Wall.Column::pos).toList());
                for (int k = 0; k < plain.length && !old.columns.isEmpty(); k++) {
                    double a = Math.PI * 2 * k / plain.length, shore = 0;
                    for (BlockPos p : old.line()) {
                        double dx = p.getX() - s.center.getX(), dz = p.getZ() - s.center.getZ();
                        if (old.shore().contains(key(p)) && Math.cos(Outline.turn(dx, dz) - a) > NEXT) shore = Math.max(shore, Math.hypot(dx, dz));
                    }
                    least[k] = Math.max(least[k], shore > 0 ? shore - 1 : had.at(a) + 2);
                    plain[k] = Math.max(plain[k], least[k]);
                }
            }
            double most = 0;
            for (double v : plain) most = Math.max(most, v);
            radius = (int) Math.ceil(most) + REACH[outer ? 1 : 0];
            for (Site.Building b : s.buildings) {
                for (int x = -1; x <= b.blueprint().blocksX(b.turns); x++) {
                    for (int z = -1; z <= b.blueprint().blocksZ(b.turns); z++) houses.add(Wall.key(b.corner.getX() + x, b.corner.getZ() + z));
                }
            }
            begin();
        }

        /** Within half a step of the outline. */
        private static final double NEXT = Math.cos(Math.PI / Outline.FINE);

        /** One way round, and how much is wrong with it. */
        private record Try(int bad, List<BlockPos> path, Set<Long> free) {}

        private Try best;

        private void begin() {
            r = plain.clone();
            held = new boolean[r.length];
            line = null;
            looked = next = skipped = tries = gaps = 0;
            first = null;
            path.clear();
            corners.clear();
            stops.clear();
        }

        /** How far out it has to be each way at least: past the houses and the districts. */
        private static double[] houses(Site s, boolean outer) {
            int n = Outline.FINE;
            double[] need = new double[n];
            java.util.Arrays.fill(need, 9);
            for (Site.Building b : s.buildings) {
                // A jetty may be outside of it.
                if (Jetty.is(b.plan)) continue;
                // The first wall is for the first district alone.
                if (!outer && !s.fire(b.doorX(), b.doorZ()).equals(s.center)) continue;
                int w = b.blueprint().blocksX(b.turns), d = b.blueprint().blocksZ(b.turns);
                for (int x = 0; x <= w; x++) {
                    for (int z = 0; z <= d; z++) {
                        if (x > 0 && z > 0 && x < w && z < d) continue;
                        double dx = b.corner.getX() + x - s.center.getX() - 0.5, dz = b.corner.getZ() + z - s.center.getZ() - 0.5, off = Math.hypot(dx, dz);
                        int k = (int) (Outline.turn(dx, dz) / (Math.PI * 2) * n);
                        for (int i = -1; i <= 2; i++) need[Math.floorMod(k + i, n)] = Math.max(need[Math.floorMod(k + i, n)], off + 2.5);
                    }
                }
            }
            if (outer) {
                // Newer districts may still be filling up.
                for (BlockPos f : s.quarters) {
                    double dx = f.getX() - s.center.getX(), dz = f.getZ() - s.center.getZ(), off = Math.hypot(dx, dz), way = Outline.turn(dx, dz);
                    for (int k = 0; k < n; k++) {
                        double a = Math.PI * 2 * k / n - way, side = off * Math.sin(a);
                        if (Math.abs(side) < DISTRICT && Math.cos(a) > 0) need[k] = Math.max(need[k], off * Math.cos(a) + Math.sqrt(DISTRICT * DISTRICT - side * side));
                    }
                }
            }
            return need;
        }

        /** The same with room for more houses, and more districts on the other sides. */
        static double[] need(Site s, int tier, boolean outer, double[] least) {
            double[] need = least.clone();
            double room = java.util.Arrays.stream(least).max().orElse(0) - 5;
            if (outer) room = Math.min(room, DISTRICTS);
            for (int k = 0; k < need.length; k++) {
                need[k] = Math.max(need[k], room);
                need[k] = Math.clamp(need[k], outer ? OUTER[0] : NEAREST[tier], outer ? OUTER[1] : FARTHEST[tier]);
            }
            return need;
        }

        /** From the fire of a district to the wall, and from the first fire past most districts. */
        private static final double DISTRICT = 19, DISTRICTS = 64;

        /** The middle of the stretch that comes next. */
        BlockPos ahead() {
            double k = line == null ? looked + LOOK / 2.0 : next == 0 ? stops.getFirst() : next >= stops.size() ? stops.getLast() : (stops.get(next - 1) + stops.get(next)) / 2.0;
            Vec3 at = spot(k);
            return new BlockPos((int) Math.floor(at.x), site.center.getY(), (int) Math.floor(at.z));
        }

        private Vec3 spot(double k) {
            int i = Math.floorMod((int) Math.round(k), r.length);
            double a = Math.PI * 2 * i / r.length;
            return Vec3.atBottomCenterOf(site.center).add(Math.cos(a) * r[i], 0, Math.sin(a) * r[i]);
        }

        /** Does one stretch. True once the whole ring is worked out. */
        boolean step() {
            if (line == null) {
                for (int i = 0; i < LOOK && looked < r.length; i++) look(looked++);
                if (looked < r.length) return false;
                draw();
                return false;
            }
            if (next > stops.size()) return true;
            int k = next++;
            BlockPos to = first;
            if (k < stops.size()) {
                Vec3 at = spot(stops.get(k));
                int x = (int) Math.floor(at.x), z = (int) Math.floor(at.z);
                to = land.near(x, z, outer ? 6 : 3);
            }
            if (to == null) return false; // a house or a tree
            if (first == null) {
                first = to;
                add(to);
            } else {
                boolean last = k == stops.size();
                if (!link(to, last)) {
                    // One try each turn, as they take a while: from a little further back each time, or on to the next stop.
                    if (++tries < BACK.length * (last ? 2 : 1)) {
                        next--;
                        return false;
                    }
                    tries = 0;
                    if (!last && ++skipped < 3) return false;
                    if (!last) add(to);
                    gaps++;
                }
            }
            tries = skipped = 0;
            if (k < stops.size()) corners.add(to);
            else {
                // There may be a way up some cliff, which does not count from now on. Or it got stuck, and has more luck from another corner.
                boolean leaks = shore.leaks(Wall.straighten(path), free());
                int bad = gaps + (leaks ? 100 : 0) + (Ring.inside(path, site.center.getX() + 0.5, site.center.getZ() + 0.5) ? 0 : 200);
                if (best == null || bad < best.bad) best = new Try(bad, Wall.straighten(path), free());
                if (bad == 0 || again > AGAIN) return true;
                if (++again > AGAIN) shore.cliffs = false;
                begin();
                return false;
            }
            return k == stops.size();
        }

        /** How much of what is there already is given up to get past something. */
        private static final int[] BACK = {0, 5, 10, 20};

        /** Goes on from the end of the path to a place, or from there to its beginning. */
        private boolean link(BlockPos to, boolean close) {
            int back = tries < BACK.length ? BACK[tries] : 0, front = tries < BACK.length ? 0 : BACK[tries - BACK.length];
            if (path.size() < back + front + 4 && back + front > 0) return false;
            int from = path.size() - 1 - back;
            List<BlockPos> less = new ArrayList<>(path.subList(from + 1, path.size()));
            less.addAll(path.subList(0, front));
            for (BlockPos p : less) land.taken.remove(key(p));
            List<BlockPos> way = land.path(path.get(from), close ? path.get(front) : to, outer ? 3000 : 1500);
            if (way == null) {
                for (BlockPos p : less) land.taken.add(key(p));
                return false;
            }
            path.subList(from + 1, path.size()).clear();
            for (int i = 1; i < way.size() - (close ? 1 : 0); i++) add(way.get(i));
            path.subList(0, front).clear();
            return true;
        }

        /** Goes on to a border one way if there is one, and never over the edge of a cliff. */
        private void look(int k) {
            double a = Math.PI * 2 * k / r.length, x = site.center.getX() + 0.5, z = site.center.getZ() + 0.5;
            int before = Ground.NONE;
            for (double d = least[k] - 1; d <= plain[k] + REACH[outer ? 1 : 0]; d++) {
                int bx = (int) Math.floor(x + Math.cos(a) * d), bz = (int) Math.floor(z + Math.sin(a) * d);
                if (!Ground.loaded(level, bx, bz)) return;
                boolean at = shore.border(bx, bz), border = at;
                int y = shore.top(bx, bz);
                boolean edge = before != Ground.NONE && y != Ground.NONE && Math.abs(y - before) >= Shore.CLIFF;
                // A pond in the middle of a meadow belongs inside.
                if ((border || edge) && d < plain[k] - 2) border = edge = beyond(x + Math.cos(a) * plain[k], z + Math.sin(a) * plain[k], before);
                if (border || edge && d <= plain[k] + 2) {
                    r[k] = Math.max(least[k], at ? d + (shore.wet(bx, bz) ? 1 : 0) : d - 2);
                    held[k] = true;
                    return;
                }
                before = y;
            }
        }

        /** Whether it is all water or another height out there. */
        private boolean beyond(double x, double z, int y) {
            int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
            return shore.wide(bx, bz) || y != Ground.NONE && shore.top(bx, bz) != Ground.NONE && Math.abs(shore.top(bx, bz) - y) >= Shore.CLIFF;
        }

        private void draw() {
            int n = r.length;
            // A single rock or pool is not worth going out for.
            double[] out = r.clone();
            for (int k = 0; k < n; k++) {
                if (r[k] <= plain[k] || held[(k + 1) % n] || held[(k + n - 1) % n]) continue;
                out[k] = plain[k];
                held[k] = false;
            }
            // It gets there at a slant.
            for (int turn = 0; turn < 2; turn++) {
                for (int k = 0; k < n; k++) if (!held[k]) out[k] = Math.max(out[k], out[(k + n - 1) % n] - 2.5);
                for (int k = n - 1; k >= 0; k--) if (!held[k]) out[k] = Math.max(out[k], out[(k + 1) % n] - 2.5);
            }
            r = out;
            line = Outline.of(site.center.getX() + 0.5, site.center.getZ() + 0.5, r);
            Set<Integer> all = new java.util.TreeSet<>(shape.corners());
            for (int i = 0; i < STOPS; i++) {
                int k = i * n / STOPS;
                if (shape.corners().stream().noneMatch(c -> Math.abs(Math.floorMod(c - k + n / 2, n) - n / 2) < 2)) all.add(k);
            }
            stops.addAll(all);
            Collections.rotate(stops, again * 5);
            Map<Long, Double> known = new HashMap<>();
            land = new Wall.Surveyor(level, (x, z) -> known.computeIfAbsent(Wall.key(x, z), key -> {
                double off = line.from(x + 0.5, z + 0.5);
                return off > (outer ? 10 : 7) || houses.contains(key) ? -1 : off * 0.4;
            }));
            if (outer) land.pull = 1.3;
            land.shore = shore;
        }

        private void add(BlockPos p) {
            path.add(p);
            land.taken.add(Wall.key(p.getX(), p.getZ()));
        }

        private Set<Long> free() {
            Set<Long> out = new HashSet<>();
            for (BlockPos p : path) if (land.free(p.getX(), p.getZ())) out.add(Wall.key(p.getX(), p.getZ()));
            return out;
        }

        /** Gates on four sides, and towers at its corners and wherever it ends at a border. */
        Ring finish() {
            List<BlockPos> all = best.path, way = new ArrayList<>(), ends = new ArrayList<>();
            Set<Long> free = best.free;
            for (int i = 0; i < all.size(); i++) {
                BlockPos p = all.get(i);
                if (free.contains(key(p))) continue;
                way.add(p);
                if (free.contains(key(all.get(Math.floorMod(i - 1, all.size())))) || free.contains(key(all.get((i + 1) % all.size())))) ends.add(p);
            }
            List<Wall.Column> wall = Wall.join(way, true);
            Set<BlockPos> sharp = new HashSet<>(ends);
            // And at the foot of every cliff it goes down.
            for (int i = 0; i < way.size(); i++) {
                BlockPos p = way.get(i), q = way.get((i + 1) % way.size());
                if (beside(p, q) && Math.abs(p.getY() - q.getY()) >= Shore.CLIFF) sharp.add(p.getY() < q.getY() ? p : q);
            }
            for (int c : shape.corners()) {
                int at = closest(way, spot(c));
                if (at >= 0 && Vec3.atBottomCenterOf(way.get(at)).subtract(spot(c)).horizontalDistance() < 5) sharp.add(way.get(at));
            }
            for (int i = 0; i < way.size(); i++) if (sharp.contains(way.get(i))) Wall.tower(wall, i);
            Set<Integer> gates = new HashSet<>();
            for (int i = 0; i < 4; i++) {
                int at = door(way, closest(way, spot(i * r.length / 4.0)), wall);
                if (at < 0 || gates.stream().anyMatch(g -> way.get(g).distManhattan(way.get(at)) < 8)) continue;
                gates.add(at);
                Wall.gate(wall, at);
            }
            Wall.steps(wall, true);
            double far = 0;
            for (BlockPos p : all) far = Math.max(far, site.fromCenter(p.getX() + 0.5, p.getZ() + 0.5));
            return new Ring(tier, (int) Math.ceil(far), wall, 0, 0, free.isEmpty() ? List.of() : all);
        }

        /** The best place for a gate near here: at a road if there is one, or else where the wall runs straight. -1 if there is no room. */
        private int door(List<BlockPos> way, int at, List<Wall.Column> wall) {
            int best = -1, n = way.size();
            double least = Double.MAX_VALUE;
            if (n < 8 || at < 0) return -1;
            for (int k = -12; k <= 12; k++) {
                int i = Math.floorMod(at + k, n);
                BlockPos a = way.get(Math.floorMod(i - 1, n)), b = way.get((i + 2) % n);
                boolean whole = true;
                for (int j = -1; j < 2; j++) whole &= beside(way.get(Math.floorMod(i + j, n)), way.get(Math.floorMod(i + j + 1, n)));
                if (!whole) continue;
                // Walking straight out through it should lead away from the fire.
                Vec3 along = new Vec3(b.getX() - a.getX(), 0, b.getZ() - a.getZ()), away = Vec3.atLowerCornerOf(way.get(i).subtract(site.center)).multiply(1, 0, 1).normalize();
                double cost = Math.abs(k) + (Math.min(Math.abs(along.x), Math.abs(along.z)) > 0 ? 12 : 0) + 10 * Math.abs(along.normalize().dot(away)) + 3 * Math.abs(a.getY() - b.getY());
                for (int j = -1; j < 2; j++) if (way.get(Math.floorMod(i + j, n)).getY() != way.get(Math.floorMod(i + j + 1, n)).getY()) cost += 6;
                if (Math.abs(k) <= 8 && Road.is(level.getBlockState(way.get(i)))) cost -= 40;
                for (int j = -4; j <= 5; j++) if (wall.get(Math.floorMod(i + j, n)).tower()) cost += 4;
                // Not out into the air or the water.
                Vec3 across = new Vec3(-along.z, 0, along.x).normalize(), out = Vec3.atBottomCenterOf(way.get(i)).add(across.scale(across.dot(away) < 0 ? -4 : 4));
                int y = shore.top((int) Math.floor(out.x), (int) Math.floor(out.z));
                if (y == Ground.NONE || Math.abs(y - way.get(i).getY()) > 3 || shore.wet((int) Math.floor(out.x), (int) Math.floor(out.z))) cost += 25;
                if (cost < least) {
                    least = cost;
                    best = i;
                }
            }
            return best;
        }

        private static boolean beside(BlockPos a, BlockPos b) {
            return Math.abs(a.getX() - b.getX()) + Math.abs(a.getZ() - b.getZ()) == 1;
        }

        private static long key(BlockPos p) {
            return Wall.key(p.getX(), p.getZ());
        }

        private static int closest(List<BlockPos> way, Vec3 to) {
            int best = -1;
            double least = Double.MAX_VALUE;
            for (int i = 0; i < way.size(); i++) {
                double d = Math.hypot(way.get(i).getX() + 0.5 - to.x, way.get(i).getZ() + 0.5 - to.z);
                if (d >= least) continue;
                least = d;
                best = i;
            }
            return best;
        }
    }

    // ---- Between cities ----

    /** Looks further for the way of a long wall, or puts up a few columns. */
    void tick() {
        if (leg != null && leg.look(LEG_NANOS)) leg = null;
        for (int i = 0; i < PER_TICK && !todo.isEmpty(); i++) todo.poll().run();
    }

    /** Before saving, since a leg counts as done once it is planned. */
    void flush() {
        while (!todo.isEmpty()) todo.poll().run();
    }

    /** All of it at once, for tests. */
    void finish() {
        while (leg != null) if (leg.look(Long.MAX_VALUE)) leg = null;
        flush();
    }

    /** Plans the next leg of any long wall that a player could see. One at a time is plenty. */
    void extend(ServerLevel level, List<LongWall> built, List<CoreView.LongWall> all) {
        if (!todo.isEmpty() || leg != null) return;
        for (CoreView.LongWall w : all) {
            if (!GreatWall.wanted(cities.view(), w)) continue;
            Vec3 a = cities.place(w.x0(), w.z0()), b = cities.place(w.x1(), w.z1());
            int legs = Math.max(1, (int) Math.ceil(a.distanceTo(b) / LEG));
            int up = (int) (legs * w.pieces() / Math.max(1, w.most()));
            LongWall mine = null;
            for (int i = 0; i < up; i++) {
                Vec3 from = a.lerp(b, (double) i / legs), to = a.lerp(b, (i + 1.0) / legs), mid = from.lerp(to, 0.5);
                if (level.players().stream().noneMatch(p -> Math.hypot(p.getX() - mid.x, p.getZ() - mid.z) < SIGHT)) continue;
                if (mine == null) mine = find(built, w);
                mine.faction = w.faction();
                if (mine.done.contains(i) || !cities.loaded(BlockPos.containing(mid), LEG)) continue;
                if (begin(level, w, mine, i, from, to)) return;
            }
        }
    }

    private static LongWall find(List<LongWall> built, CoreView.LongWall w) {
        List<Long> line = LongWall.line(w);
        for (LongWall l : built) if (!l.left && l.line.equals(line)) return l;
        LongWall l = new LongWall(line, List.of(), Map.of());
        built.add(l);
        return l;
    }

    /** Starts on one leg. False if it has to wait for the city at that end to be built. */
    private boolean begin(ServerLevel level, CoreView.LongWall w, LongWall mine, int i, Vec3 from, Vec3 to) {
        Site[] ends = {cities.site(w.city()), cities.site(w.to())};
        boolean[] start = new boolean[2], end = new boolean[2];
        for (int k = 0; k < 2; k++) {
            Vec3 core = k == 0 ? cities.place(w.x0(), w.z0()) : cities.place(w.x1(), w.z1());
            Site s = ends[k];
            if (s == null) {
                if (cities.waiting(k == 0 ? w.city() : w.to(), k == 0 ? w.x0() : w.x1(), k == 0 ? w.z0() : w.z1()) && Math.min(core.distanceTo(from), core.distanceTo(to)) < 80) return false;
                continue;
            }
            // The core's idea of where a city is can be a little off.
            if (s.distanceTo(core.x, core.z) > 60) continue;
            start[k] = near(s, from, 3);
            end[k] = near(s, to, 3);
            if (start[k] != end[k] && (s.edge() == null || !s.edge().finished())) return false;
        }
        boolean inside = start[0] || start[1], arriving = end[0] || end[1];
        if (inside && arriving) {
            mine.done.add(i);
            return true;
        }
        Vec3 way = to.subtract(from).normalize();
        // Walls without gates stand there already. Keeping to them costs nothing.
        LongPredicate stands = !mine.old ? k -> false : k -> {
            int x = (int) (k >> 32), z = (int) k;
            int y = Ground.loaded(level, x, z) ? Ground.top(level, x, z) : Ground.NONE;
            BlockState s = y == Ground.NONE ? Blocks.AIR.defaultBlockState() : level.getBlockState(new BlockPos(x, y, z));
            return s.is(MiniContent.MINI_BLOCK) && !Road.is(s) && level.getBlockEntity(new BlockPos(x, y, z)) instanceof MiniBlockEntity m && m.guard() < 0;
        };
        LongSet built = mine.old ? LongSet.of() : GreatWall.built(level, from, to);
        Wall.Surveyor land = new Wall.Surveyor(level, (x, z) -> {
            if (built.contains(Wall.key(x, z)) || !mine.old && GreatWall.forbidden(level, x, z)) return -1;
            for (Site s : cities.sites()) {
                boolean own = s == ends[0] || s == ends[1];
                if (own && s.edge() != null ? s.edge().outline(s.center).in(x + 0.5, z + 0.5, 4) : (own ? s.fromCenter(x + 0.5, z + 0.5) : s.distanceTo(x + 0.5, z + 0.5)) < BERTH) return -1;
            }
            // Hug the straight line, so that it does not wander where the ground is open.
            return Math.abs((x + 0.5 - from.x) * way.z - (z + 0.5 - from.z) * way.x) * 0.05 + (mine.old && !stands.test(Wall.key(x, z)) ? 3 : 0);
        });
        if (mine.old) land.stands = stands;
        else land.shore = new Shore(level, null);
        for (Site s : ends) if (s != null && s.edge() != null) for (Wall.Column c : s.edge().columns) land.joins.add(Wall.key(c.pos().getX(), c.pos().getZ()));
        mine.posts.values().forEach(p -> land.joins.add(Wall.key(p.getX(), p.getZ())));
        leg = new Leg(level, w, mine, i, from, to, ends, inside ? ends[start[0] ? 0 : 1] : null, arriving ? ends[end[0] ? 0 : 1] : null, land, built.isEmpty() ? 6 : LEG);
        return true;
    }

    /** One leg while it is being planned, which takes some ticks. Only then does it count as done. */
    private final class Leg {
        final ServerLevel level;
        final CoreView.LongWall w;
        final LongWall mine;
        final int i;
        final Vec3 from, to;
        final Site[] ends;
        /** The city it starts or ends at, if any. */
        final Site inside, arriving;
        final Wall.Surveyor land;
        /** How far from the line its ends may be. */
        final int off;
        private BlockPos a, b;
        private Wall.Surveyor.Trail trail;
        private int stage;
        private boolean again;

        Leg(ServerLevel level, CoreView.LongWall w, LongWall mine, int i, Vec3 from, Vec3 to, Site[] ends, Site inside, Site arriving, Wall.Surveyor land, int off) {
            this.level = level;
            this.w = w;
            this.mine = mine;
            this.i = i;
            this.from = from;
            this.to = to;
            this.ends = ends;
            this.inside = inside;
            this.arriving = arriving;
            this.land = land;
            this.off = off;
        }

        /** Goes on for a while. True once there is nothing left to do. */
        boolean look(long nanos) {
            // Land nobody can see now looks like no way through. It is begun again another time.
            if (mine.left || !cities.loaded(BlockPos.containing(from.lerp(to, 0.5)), LEG)) return true;
            switch (stage) {
                case 0 -> a = inside != null ? null : post(land, mine, i, from, off);
                case 1 -> b = arriving != null ? null : post(land, mine, i + 1, to, off);
                case 2 -> {
                    if (inside != null && b != null) a = nearest(inside.edge(), b);
                    if (arriving != null && a != null) b = nearest(arriving.edge(), a);
                    if (a == null || b == null) return done(null);
                    trail = land.new Trail(a, b, 3000);
                }
                default -> {
                    if (!trail.look(nanos)) return false;
                    List<BlockPos> path = trail.way;
                    if (!again && path != null && land.shore != null && land.shore.leaks(path, beyond(path, to.subtract(from).normalize()), free(land, path))) {
                        again = true;
                        trail = land.new Trail(a, b, 3000);
                        return false;
                    }
                    return done(path);
                }
            }
            stage++;
            return false;
        }

        private boolean done(List<BlockPos> path) {
            mine.done.add(i);
            // Or else there is no way through.
            if (path != null && path.size() <= LEG * 5) lay(level, w, mine, i, path, land, ends, arriving != null);
            return true;
        }
    }

    /** Works out what goes up along this path, and where its gates are. */
    private void lay(ServerLevel level, CoreView.LongWall w, LongWall mine, int i, List<BlockPos> path, Wall.Surveyor land, Site[] ends, boolean arriving) {
        Set<Long> free = free(land, path);
        List<BlockPos> dry = path.stream().filter(p -> !free.contains(Wall.key(p.getX(), p.getZ()))).toList();
        List<Wall.Column> wall = Wall.join(dry, false);
        // Towers where legs meet, and where it ends at the water.
        for (int k = 0, d = 0; k < path.size(); k++) {
            if (d >= dry.size() || path.get(k) != dry.get(d)) continue;
            if (k == 0 || path.get(k - 1) != (d == 0 ? null : dry.get(d - 1)) || k + 1 < path.size() && path.get(k + 1) != (d + 1 < dry.size() ? dry.get(d + 1) : null)) Wall.tower(wall, d);
            d++;
        }
        // Their own people have to get through as well, and whoever comes to talk.
        if (mine.old) reopen(level, wall, land.stands);
        else if (i % 2 == 0) {
            for (int k = 0; k < wall.size() / 2 - 1; k++) {
                int at = wall.size() / 2 + (k % 2 == 0 ? k / 2 : -k / 2 - 1);
                if (at < 1 || at + 2 >= wall.size() || dry.get(at - 1).distManhattan(dry.get(at + 2).atY(dry.get(at - 1).getY())) > 3 || !whole(dry, at)) continue;
                Wall.gate(wall, at);
                break;
            }
        }
        for (int k = 0; k < wall.size(); k++) if (!wall.get(k).gate() && (crossed(level, wall.get(k), w.faction()) || GreatWall.crossed(cities, w.city(), wall.get(k)))) wall.set(k, wall.get(k).opened());
        if (!mine.old) Wall.steps(wall, false);
        Site home = ends[0];
        // The next leg begins with a tower there.
        int last = wall.size() - (arriving || dry.isEmpty() || dry.getLast() != path.getLast() ? 0 : 1);
        LongWall.Stretch stretch = LongWall.Stretch.of(path, wall, free);
        mine.stretches.add(stretch);
        for (int k = 0; k < stretch.columns.size(); k++) {
            Wall.Column c = stretch.columns.get(k);
            int hinge = stretch.hinges.get(k);
            todo.add(() -> hang(level, w.faction(), stretch, c, hinge, 0));
        }
        for (Wall.Column c : wall.subList(0, last)) todo.add(() -> put(level, home, w.faction(), stretch, c, mine.old, 0));
    }

    /** Whether four columns in a row stand side by side, with room for a gate in the middle. */
    private static boolean whole(List<BlockPos> way, int at) {
        for (int k = at - 1; k < at + 2; k++) if (Math.abs(way.get(k).getX() - way.get(k + 1).getX()) + Math.abs(way.get(k).getZ() - way.get(k + 1).getZ()) != 1) return false;
        return true;
    }

    private static Set<Long> free(Wall.Surveyor land, List<BlockPos> path) {
        Set<Long> out = new HashSet<>();
        for (BlockPos p : path) if (land.free(p.getX(), p.getZ())) out.add(Wall.key(p.getX(), p.getZ()));
        return out;
    }

    /** Everything on one side of a leg. */
    private static List<BlockPos> beyond(List<BlockPos> path, Vec3 way) {
        List<BlockPos> all = new ArrayList<>(path);
        BlockPos aside = BlockPos.containing(-way.z * 300, 0, way.x * 300), on = BlockPos.containing(way.scale(100));
        all.add(path.getLast().offset(on));
        all.add(path.getLast().offset(on).offset(aside));
        all.add(path.getFirst().subtract(on).offset(aside));
        all.add(path.getFirst().subtract(on));
        return all;
    }

    /** Whether a place is inside the last wall of a city, or less than {@code by} blocks out. */
    private static boolean near(Site s, Vec3 p, double by) {
        return s.edge() == null ? s.fromCenter(p.x, p.z) < FARTHEST[Wall.GREAT] + 4 : s.edge().outline(s.center).in(p.x, p.z, -by);
    }

    /** Finds the gap in a leg that was built without gates, and hangs one there. */
    private static void reopen(ServerLevel level, List<Wall.Column> wall, LongPredicate stands) {
        int n = wall.size(), best = -1;
        for (int k = 1; k + 1 < n; k++) {
            boolean gap = true;
            for (int j = k; j < k + 2; j++) gap &= !stands.test(Wall.key(wall.get(j).pos().getX(), wall.get(j).pos().getZ()));
            if (gap && (best < 0 || Math.abs(k - n / 2) < Math.abs(best - n / 2))) best = k;
        }
        if (best >= 0) Wall.gate(wall, best);
    }

    /** Nobody is there to build it now. It is paid for, so {@link LongMend} puts it up later. */
    static void later(LongWall.Stretch s, Wall.Column c) {
        for (int i = 0; i < s.size(); i++) if (s.column(i).pos().equals(c.pos())) s.gaps.add(i);
    }

    private void hang(ServerLevel level, int faction, LongWall.Stretch s, Wall.Column c, int hinge, int tries) {
        if (!here(level, c)) {
            later(s, c);
            return;
        }
        if (!Wall.hang(level, Wall.GREAT, c, hinge, false, Faction.of(faction), faction) && tries < 200) todo.add(() -> hang(level, faction, s, c, hinge, tries + 1));
    }

    private void put(ServerLevel level, Site home, int faction, LongWall.Stretch s, Wall.Column c, boolean old, int tries) {
        if (c.gate()) return;
        if (!here(level, c)) {
            later(s, c);
            return;
        }
        if (Road.is(level.getBlockState(c.pos()))) return;
        if (old) {
            // It may or may not have been a tower.
            Wall.adopt(level, Wall.GREAT, c, faction);
            Wall.adopt(level, Wall.GREAT, c.plain(), faction);
            Wall.adopt(level, Wall.GREAT, c.with(Wall.TOWER), faction);
        }
        if (!Wall.raise(level, Wall.GREAT, c, stuff(home, Faction.of(faction), Wall.GREAT), faction, false) && tries < 200) {
            todo.add(() -> put(level, home, faction, s, c, old, tries + 1));
        }
    }

    private static BlockPos post(Wall.Surveyor land, LongWall mine, int i, Vec3 at, int off) {
        BlockPos p = mine.posts.get(i);
        if (p != null) return p;
        p = land.near((int) Math.floor(at.x), (int) Math.floor(at.z), off);
        if (p != null) mine.posts.put(i, p);
        return p;
    }

    /** The part of a ring closest to {@code to}, where a long wall meets it. */
    private static BlockPos nearest(Ring ring, BlockPos to) {
        BlockPos best = null;
        for (Wall.Column c : ring.columns) {
            if (!c.gate() && (best == null || c.pos().distSqr(to) < best.distSqr(to))) best = c.pos();
        }
        return best;
    }
}

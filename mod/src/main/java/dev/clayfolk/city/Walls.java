package dev.clayfolk.city;

import dev.clayfolk.mini.MiniBlockEntity;
import dev.clayfolk.mini.MiniContent;
import java.util.ArrayDeque;
import java.util.ArrayList;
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
    private static final int CORNERS = 16, LEG = 24, SIGHT = 112, PER_TICK = 4;
    /** Walls further away than this from a city do not matter to anyone a player can see from there. */
    private static final int REACH = 420;
    /** Around another city's hearth, where no long wall goes. */
    private static final int BERTH = 32;

    private final Cities cities;
    /** Rings being worked out, a stretch each tick. */
    private final Map<Site, Plan> plans = new HashMap<>();
    /** Columns of long walls to put up, a few each tick. */
    private final Deque<Runnable> todo = new ArrayDeque<>();

    private record Known(Around around, long when) {}

    private final Map<Site, Known> arounds = new HashMap<>();

    Walls(Cities cities) {
        this.cities = cities;
    }

    void clear() {
        plans.clear();
        todo.clear();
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
        arounds.put(s, new Known(fresh, now));
        return fresh;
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
                double far = 0;
                for (Wall.Column c : r.columns) far = Math.max(far, s.fromCenter(c.pos().getX() + 0.5, c.pos().getZ() + 0.5));
                List<Vec3> gates = new ArrayList<>();
                if (in) for (Ring.Gate g : r.gates()) gates.add(middle(g, r.columns));
                if (!in || !gates.isEmpty()) rounds.add(new Around.Round(s.center.getX() + 0.5, s.center.getZ() + 0.5, far + 1, gates));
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

    /** Opens up the walls of cities that are gone, near players. */
    void leave(ServerLevel level, List<LongWall> built, List<CoreView.Brief> all) {
        for (LongWall w : built) {
            if (w.left) continue;
            CoreView.Brief b = w.line.get(0) < all.size() ? all.get((int) (long) w.line.get(0)) : null;
            if (b != null && b.alive() && b.x() == w.line.get(2) && b.z() == w.line.get(3)) continue;
            boolean here = true;
            for (LongWall.Stretch s : w.stretches) {
                for (Wall.Column c : s.columns) {
                    if (here(level, c)) Wall.unhang(level, Wall.GREAT, c);
                    else here = false;
                }
            }
            w.left = here;
        }
    }

    // ---- Around the city ----

    void work(ServerLevel level, Site s, CoreView.City c, long now) {
        CoreView.Wall w = c.wall();
        if (w.tier() == 0 || w.most() == 0 || s.siege) return;
        Ring ring = s.ring();
        if (ring == null || ring.tier < w.tier()) {
            if (s.rings.size() > 1) strip(level, s, s.rings.getFirst().columns.size());
            else if (cities.loaded(s.center, FARTHEST[w.tier()] + 6)) plan(level, s, w.tier());
            return;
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
    }

    /** Works out the wall around every district there is so far. */
    private void planOuter(ServerLevel level, Site s) {
        Plan p = plans.get(s);
        if (p == null) {
            p = new Plan(level, s, Wall.GREAT, true);
            plans.put(s, p);
        }
        // It is too big to be sure of all being loaded at once.
        if (!cities.loaded(p.ahead(), p.radius / 5 + 12) || !p.step()) return;
        plans.remove(s);
        s.outer = new Ring(Wall.GREAT, p.radius, p.finish(), 0, 0);
    }

    /** Brings one wall nearer to {@code pieces} of {@code most}, and fills holes in it. */
    private void raise(ServerLevel level, Site s, Ring ring, long pieces, long most, long now) {
        int all = ring.columns.size(), want = (int) (all * Math.min(pieces, most) / most);
        int behind = want - ring.done;
        if (behind < 0) {
            // Someone broke through.
            if (!here(level, ring.columns.get(ring.done - 1))) return;
            ring.done--;
            Wall.remove(level, ring.tier, ring.columns.get(ring.done));
        }
        boolean hurry = behind > 6;
        if (behind > 0 && (hurry || now % 20 == 0)) {
            for (int i = 0; i < (hurry ? PER_TICK : 1); i++) {
                if (!here(level, ring.columns.get(ring.done)) || !raise(level, s, ring, ring.done, !hurry)) break;
                ring.done++;
            }
        }
        // Someone made a hole. It is only earth and stone from nearby, so they just fill it.
        if (now % 5 == 0 && ring.done > ring.from) {
            int i = ring.from + ring.looked++ % ring.standing();
            Wall.Column c0 = ring.columns.get(i);
            if (!here(level, c0)) return;
            if (!Wall.holed(level, ring.tier, c0)) Wall.adopt(level, ring.tier, c0, s.faction);
            else if (c0.gate() || crossed(level, c0, s.faction)) raise(level, s, ring, i, false);
            else Wall.mend(level, ring.tier, c0, stuff(s, s.folk(), ring.tier), s.faction);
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
        s.rings.add(new Ring(tier, p.radius, p.finish(), 0, 0));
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
    private static Function<Character, Block> stuff(Site s, Faction folk, int tier) {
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

    /** Works out a ring between corners, going around whatever is in the way. */
    static final class Plan {
        final int tier, radius;
        private final Site site;
        private final Wall.Surveyor land;
        private final List<BlockPos> path = new ArrayList<>();
        private final List<BlockPos> corners = new ArrayList<>();
        private BlockPos first, last;
        private int next;

        Plan(ServerLevel level, Site s, int tier, boolean outer) {
            this.tier = tier;
            site = s;
            double far = 0;
            for (Site.Building b : s.buildings) {
                // The first wall is for the first district alone.
                if (!outer && !s.fire(b.doorX(), b.doorZ()).equals(s.center)) continue;
                int w = b.blueprint().blocksX(b.turns), d = b.blueprint().blocksZ(b.turns);
                for (int k = 0; k < 4; k++) far = Math.max(far, s.fromCenter(b.corner.getX() + (k & 1) * w, b.corner.getZ() + (k >> 1) * d));
            }
            // Newer districts may still be filling up.
            if (outer) for (BlockPos f : s.quarters) far = Math.max(far, s.fromCenter(f.getX(), f.getZ()) + 15);
            int r = outer ? Math.clamp((int) Math.ceil(far) + 4, OUTER[0], OUTER[1]) : Math.clamp((int) Math.ceil(far) + 2, NEAREST[tier], FARTHEST[tier]);
            for (Ring old : s.rings) r = Math.max(r, old.radius + 3);
            radius = r;
            Set<Long> houses = new HashSet<>();
            for (Site.Building b : s.buildings) {
                for (int x = -1; x <= b.blueprint().blocksX(b.turns); x++) {
                    for (int z = -1; z <= b.blueprint().blocksZ(b.turns); z++) houses.add(Wall.key(b.corner.getX() + x, b.corner.getZ() + z));
                }
            }
            land = new Wall.Surveyor(level, (x, z) -> {
                double off = Math.abs(s.fromCenter(x + 0.5, z + 0.5) - radius);
                return off > (outer ? 10 : 7) || houses.contains(Wall.key(x, z)) ? -1 : off * 0.4;
            });
            if (outer) land.pull = 1.3;
        }

        /** The middle of the stretch that comes next. */
        BlockPos ahead() {
            double a = Math.PI * 2 * (next - 0.5) / CORNERS;
            return site.center.offset((int) Math.round(Math.cos(a) * radius), 0, (int) Math.round(Math.sin(a) * radius));
        }

        /** Does one stretch. True once the whole ring is worked out. */
        boolean step() {
            if (next > CORNERS) return true;
            int k = next++;
            BlockPos to = first;
            if (k < CORNERS) {
                double a = Math.PI * 2 * k / CORNERS;
                to = land.near(site.center.getX() + (int) Math.round(Math.cos(a) * radius), site.center.getZ() + (int) Math.round(Math.sin(a) * radius), radius > OUTER[0] ? 6 : 3);
                if (to != null && Math.abs(to.getY() - site.center.getY()) > (radius > OUTER[0] ? 16 : 8)) to = null;
            }
            if (to == null) return false; // water, a cliff or a house: leave a gap if there is no way past
            if (first == null) {
                first = to;
                add(to);
            } else {
                List<BlockPos> way = land.path(last, to, radius > OUTER[0] ? 1500 : 700);
                if (way != null) for (int i = 1; i < way.size() - (k == CORNERS ? 1 : 0); i++) add(way.get(i));
                else if (k < CORNERS) add(to);
            }
            last = to;
            if (k < CORNERS) corners.add(to);
            return false;
        }

        private void add(BlockPos p) {
            path.add(p);
            land.taken.add(Wall.key(p.getX(), p.getZ()));
        }

        /** Gates on four sides, and towers between them on the better walls. */
        List<Wall.Column> finish() {
            List<BlockPos> way = Wall.straighten(path);
            List<Wall.Column> wall = Wall.join(way, true);
            for (int i = 1; i < corners.size(); i += 2) Wall.tower(wall, closest(way, corners.get(i)));
            for (int i = 0; i < corners.size(); i += 4) {
                int at = closest(way, corners.get(i));
                // Where there is a road already, the gate goes there.
                for (int k = 0; k <= 16; k++) {
                    int j = Math.floorMod(at + (k % 2 == 0 ? k / 2 : -k / 2 - 1), way.size());
                    if (!Road.is(land.level.getBlockState(way.get(j)))) continue;
                    at = j;
                    break;
                }
                Wall.gate(wall, at);
            }
            return wall;
        }

        private static int closest(List<BlockPos> way, BlockPos to) {
            int best = 0;
            for (int i = 1; i < way.size(); i++) if (way.get(i).distManhattan(to) < way.get(best).distManhattan(to)) best = i;
            return best;
        }
    }

    // ---- Between cities ----

    /** Puts up a few columns of long wall. */
    void tick() {
        for (int i = 0; i < PER_TICK && !todo.isEmpty(); i++) todo.poll().run();
    }

    /** Before saving, since a leg counts as done once it is planned. */
    void flush() {
        while (!todo.isEmpty()) todo.poll().run();
    }

    /** Plans the next leg of any long wall that a player could see. One at a time is plenty. */
    void extend(ServerLevel level, List<LongWall> built, List<CoreView.LongWall> all) {
        if (!todo.isEmpty()) return;
        for (CoreView.LongWall w : all) {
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
                if (leg(level, w, mine, i, from, to)) return;
            }
        }
    }

    private static LongWall find(List<LongWall> built, CoreView.LongWall w) {
        List<Long> line = List.of((long) w.city(), (long) w.to(), w.x0(), w.z0(), w.x1(), w.z1());
        for (LongWall l : built) if (l.line.equals(line)) return l;
        LongWall l = new LongWall(line, List.of(), Map.of());
        built.add(l);
        return l;
    }

    /** Works out one leg. False if it has to wait for the city at that end to be built. */
    private boolean leg(ServerLevel level, CoreView.LongWall w, LongWall mine, int i, Vec3 from, Vec3 to) {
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
            double reach = (s.edge() == null ? FARTHEST[Wall.GREAT] : s.edge().radius) + 4;
            start[k] = s.fromCenter(from.x, from.z) < reach;
            end[k] = s.fromCenter(to.x, to.z) < reach;
            if (start[k] != end[k] && (s.edge() == null || !s.edge().finished())) return false;
        }
        mine.done.add(i);
        boolean inside = start[0] || start[1], arriving = end[0] || end[1];
        if (inside && arriving) return true;
        Vec3 way = to.subtract(from).normalize();
        // Walls without gates stand there already. Keeping to them costs nothing.
        LongPredicate stands = !mine.old ? k -> false : k -> {
            int x = (int) (k >> 32), z = (int) k;
            int y = Ground.loaded(level, x, z) ? Ground.top(level, x, z) : Ground.NONE;
            BlockState s = y == Ground.NONE ? Blocks.AIR.defaultBlockState() : level.getBlockState(new BlockPos(x, y, z));
            return s.is(MiniContent.MINI_BLOCK) && !Road.is(s) && level.getBlockEntity(new BlockPos(x, y, z)) instanceof MiniBlockEntity m && m.guard() < 0;
        };
        Wall.Surveyor land = new Wall.Surveyor(level, (x, z) -> {
            for (Site s : cities.sites()) {
                boolean own = s == ends[0] || s == ends[1];
                double d = own ? s.fromCenter(x + 0.5, z + 0.5) : s.distanceTo(x + 0.5, z + 0.5);
                if (d < (own && s.edge() != null ? s.edge().radius - 3 : BERTH)) return -1;
            }
            // Hug the straight line, so that it does not wander where the ground is open.
            return Math.abs((x + 0.5 - from.x) * way.z - (z + 0.5 - from.z) * way.x) * 0.05 + (mine.old && !stands.test(Wall.key(x, z)) ? 3 : 0);
        });
        if (mine.old) land.stands = stands;
        for (Site s : ends) if (s != null && s.edge() != null) for (Wall.Column c : s.edge().columns) land.joins.add(Wall.key(c.pos().getX(), c.pos().getZ()));
        mine.posts.values().forEach(p -> land.joins.add(Wall.key(p.getX(), p.getZ())));
        BlockPos a = inside ? null : post(land, mine, i, from), b = arriving ? null : post(land, mine, i + 1, to);
        if (inside && b != null) a = nearest(ends[start[0] ? 0 : 1].edge(), b);
        if (arriving && a != null) b = nearest(ends[end[0] ? 0 : 1].edge(), a);
        List<BlockPos> path = a == null || b == null ? null : land.path(a, b, 3000);
        if (path == null || path.size() > LEG * 5) return true; // a lake or a cliff: that is a wall too
        List<Wall.Column> wall = Wall.join(path, false);
        Wall.tower(wall, 0);
        // Their own people have to get through as well, and whoever comes to talk.
        if (mine.old) reopen(level, wall, stands);
        else if (i % 2 == 0) Wall.gate(wall, wall.size() / 2);
        for (int k = 0; k < wall.size(); k++) if (!wall.get(k).gate() && crossed(level, wall.get(k), w.faction())) wall.set(k, wall.get(k).opened());
        Site home = ends[0];
        int last = wall.size() - (arriving ? 0 : 1); // the next leg begins with a tower there
        LongWall.Stretch stretch = LongWall.Stretch.of(wall);
        mine.stretches.add(stretch);
        for (int k = 0; k < stretch.columns.size(); k++) {
            Wall.Column c = stretch.columns.get(k);
            int hinge = stretch.hinges.get(k);
            todo.add(() -> hang(level, w.faction(), c, hinge, 0));
        }
        for (Wall.Column c : wall.subList(0, last)) todo.add(() -> put(level, home, w.faction(), c, mine.old, 0));
        return true;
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

    private void hang(ServerLevel level, int faction, Wall.Column c, int hinge, int tries) {
        if (!here(level, c)) return;
        if (!Wall.hang(level, Wall.GREAT, c, hinge, false, Faction.of(faction), faction) && tries < 200) todo.add(() -> hang(level, faction, c, hinge, tries + 1));
    }

    private void put(ServerLevel level, Site home, int faction, Wall.Column c, boolean old, int tries) {
        if (c.gate() || !here(level, c) || Road.is(level.getBlockState(c.pos()))) return;
        if (old) {
            // It may or may not have been a tower.
            Wall.adopt(level, Wall.GREAT, c, faction);
            Wall.adopt(level, Wall.GREAT, c.plain(), faction);
            Wall.adopt(level, Wall.GREAT, c.with(Wall.TOWER), faction);
        }
        if (!Wall.raise(level, Wall.GREAT, c, stuff(home, Faction.of(faction), Wall.GREAT), faction, false) && tries < 200) {
            todo.add(() -> put(level, home, faction, c, old, tries + 1));
        }
    }

    private static BlockPos post(Wall.Surveyor land, LongWall mine, int i, Vec3 at) {
        BlockPos p = mine.posts.get(i);
        if (p != null) return p;
        p = land.near((int) Math.floor(at.x), (int) Math.floor(at.z), 6);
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

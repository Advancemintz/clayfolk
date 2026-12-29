package dev.clayfolk.city;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Everything needed to work out where each soldier of a city is at any tick.
 * The server and every client share it, so nobody has to send movement.
 */
public record Scene(int city, int faction, int stage, BlockPos center, long hiddenFrom, long hiddenUntil, boolean raining,
                    Vec3 work, Vec3 wall, List<Home> homes, Map<Integer, Route> routes, Vec3 marchFrom, long marchStart, long marchEnd, Around around, Around.Way detour, List<Big> bigs, BucketLine buckets, Vec3 mine, Works works, Streets streets) {
    /** Added to a holding's number in {@code routes}: the way from there to the gate that is shut to them. */
    static final int BACK = 1 << 20;
    /** In {@code routes}, the way to the mouth of the mine. */
    static final int MINE = 1 << 21;
    private static final int TICKS_PER_BLOCK = 10;

    public Scene(int city, int faction, int stage, BlockPos center, long hiddenFrom, long hiddenUntil, boolean raining,
                 Vec3 work, Vec3 wall, List<Home> homes, Map<Integer, Route> routes, Vec3 marchFrom, long marchStart, long marchEnd, Around around) {
        this(city, faction, stage, center, hiddenFrom, hiddenUntil, raining, work, wall, homes, routes, marchFrom, marchStart, marchEnd, around, null, List.of(), null);
    }

    public Scene(int city, int faction, int stage, BlockPos center, long hiddenFrom, long hiddenUntil, boolean raining,
                 Vec3 work, Vec3 wall, List<Home> homes, Map<Integer, Route> routes, Vec3 marchFrom, long marchStart, long marchEnd, Around around, Around.Way detour, List<Big> bigs) {
        this(city, faction, stage, center, hiddenFrom, hiddenUntil, raining, work, wall, homes, routes, marchFrom, marchStart, marchEnd, around, detour, bigs, null, null, Works.NONE, Streets.none());
    }

    /** The same with a map of the city, which clients are told apart from the rest. */
    public Scene on(Streets map) {
        return new Scene(city, faction, stage, center, hiddenFrom, hiddenUntil, raining, work, wall, homes, routes, marchFrom, marchStart, marchEnd, around, detour, bigs, buckets, mine, works, map);
    }

    Scene with(Works works) {
        return new Scene(city, faction, stage, center, hiddenFrom, hiddenUntil, raining, work, wall, homes, routes, marchFrom, marchStart, marchEnd, around, detour, bigs, buckets, mine, works, streets);
    }

    /** Where people trade. */
    public List<Streets.Stall> stalls() {
        List<Streets.Stall> all = streets.stalls(homes.getFirst().fire);
        return all.subList(0, Math.min(all.size(), Life.stalls(stage)));
    }

    Scene(int city, int faction, int stage, BlockPos center, long hiddenFrom, long hiddenUntil, boolean raining,
          Vec3 work, Vec3 wall, List<Home> homes, Map<Integer, Route> routes, Vec3 marchFrom, long marchStart, long marchEnd, Around around, Around.Way detour) {
        this(city, faction, stage, center, hiddenFrom, hiddenUntil, raining, work, wall, homes, routes, marchFrom, marchStart, marchEnd, around, detour, List.of(), null);
    }

    Scene(int city, int faction, int stage, BlockPos center, long hiddenFrom, long hiddenUntil, boolean raining,
          Vec3 work, Vec3 wall, List<Home> homes, Map<Integer, Route> routes, Vec3 marchFrom, long marchStart, long marchEnd, Around around, Around.Way detour, List<Big> bigs, BucketLine buckets) {
        this(city, faction, stage, center, hiddenFrom, hiddenUntil, raining, work, wall, homes, routes, marchFrom, marchStart, marchEnd, around, detour, bigs, buckets, null);
    }

    Scene(int city, int faction, int stage, BlockPos center, long hiddenFrom, long hiddenUntil, boolean raining,
          Vec3 work, Vec3 wall, List<Home> homes, Map<Integer, Route> routes, Vec3 marchFrom, long marchStart, long marchEnd, Around around, Around.Way detour, List<Big> bigs, BucketLine buckets, Vec3 mine) {
        this(city, faction, stage, center, hiddenFrom, hiddenUntil, raining, work, wall, homes, routes, marchFrom, marchStart, marchEnd, around, detour, bigs, buckets, mine, Works.NONE, Streets.none());
    }

    /** A full-size tool: its kind, the item, and where they go with it. Null if that is anywhere. */
    public record Big(int kind, int item, Vec3 goal) {}

    /** Someone who helps to carry one, by {@link Soldier#tool}. Four walk in a line, and place 0 is at the blade. */
    public record Crew(int kind, int place) {
        /** Between two of them. */
        static final double GAP = 0.27;

        public static Crew of(int tool) {
            int n = tool - Tool.values().length - 1;
            return n < 0 || n >= 12 ? null : new Crew(n / 4, n % 4);
        }

        /** Blocks ahead of the middle. */
        double ahead() {
            return (1.5 - place) * GAP;
        }
    }

    public Big big(int kind) {
        for (Big b : bigs) if (b.kind == kind) return b;
        return null;
    }

    /**
     * Where they go in. {@code way} is what can be seen of them after that, and {@code watch} whether its last stop but
     * one has a view. {@code over} is where they can stroll to from there, on bridges to other trees.
     */
    public record Door(Vec3 at, List<Vec3> way, boolean watch, List<Vec3> over) {
        public Door(Vec3 at, List<Vec3> way, boolean watch) {
            this(at, way, watch, List.of());
        }

        Door over(List<Vec3> over) {
            return new Door(at, way, watch, List.copyOf(over));
        }

        /** Blocks a tick. */
        private static final double CLIMB = 0.07;
        /** Ticks they look out for, before they stroll on. */
        private static final int LOOK = 300;

        /** Ticks from the door to the last stop but {@code less}. */
        private double ticks(int less) {
            double d = 0;
            for (int i = 0; i < way.size() - less; i++) d += way.get(i).distanceTo(i == 0 ? at : way.get(i - 1));
            return d / CLIMB;
        }

        double toView() {
            return ticks(1);
        }

        double inside() {
            return ticks(0);
        }

        /** Somebody who went in at the door that many ticks ago. */
        private Pose pose(double ticks) {
            double left = ticks * CLIMB;
            Vec3 from = at;
            for (Vec3 to : way) {
                double d = to.distanceTo(from);
                if (left < d) {
                    Vec3 p = from.lerp(to, left / d);
                    return new Pose(p.x, p.y, p.z, Act.CLIMB, Carry.NONE);
                }
                left -= d;
                from = to;
            }
            return new Pose(at.x, at.y, at.z, Act.HIDDEN, Carry.NONE);
        }

        /** Somebody who came to the view {@code since} ticks ago, and has to be there again {@code until} ticks after that. */
        private Pose view(double since, double until) {
            Vec3 p = way.get(way.size() - 2);
            Pose here = new Pose(p.x, p.y, p.z, Act.WATCH, Carry.SPYGLASS);
            if (over.isEmpty() || since < 0) return here;
            double all = 0;
            for (int i = 0; i < over.size(); i++) all += over.get(i).distanceTo(i == 0 ? p : over.get(i - 1));
            // A while here, over there, a while there, and back. Less of a while if there is little time.
            double walk = all / CLIMB, look = Math.clamp(until / 2 - walk, LOOK / 10.0, LOOK), round = 2 * (look + walk);
            if (since >= Math.floor(until / round) * round) return here;
            double t = since % round;
            if (t < look) return here;
            if (t >= look + walk && t < 2 * look + walk) {
                Vec3 q = over.getLast();
                return new Pose(q.x, q.y, q.z, Act.WATCH, Carry.SPYGLASS);
            }
            double left = (t < look + walk ? t - look : round - t) * CLIMB;
            for (Vec3 q : over) {
                double d = q.distanceTo(p);
                if (left < d) {
                    Vec3 v = p.lerp(q, left / d);
                    return new Pose(v.x, v.y, v.z, Act.CROSS, Carry.SPYGLASS);
                }
                left -= d;
                p = q;
            }
            return new Pose(p.x, p.y, p.z, Act.CROSS, Carry.SPYGLASS);
        }
    }

    /**
     * A district: its fire, the way from there to the first fire, and the doors around it. The first is the oldest.
     * {@code beat} is the round along the inside of the wall that guards walk at night, and empty if there is none.
     */
    public record Home(BlockPos fire, Route way, List<Door> doors, List<Vec3> beat) {
        Home(BlockPos fire, Route way, List<Door> doors) {
            this(fire, way, doors, List.of());
        }

        static final Route HERE = new Route(List.of(Vec3.ZERO), true, true);

        double off(Vec3 p) {
            return Math.hypot(p.x - fire.getX() - 0.5, p.z - fire.getZ() - 0.5);
        }
    }

    public enum Act {
        WALK, IDLE, DIG, BUILD, HIDDEN,
        /** Along the wall at night. Gates stay shut for them. */
        PATROL,
        /** Up in a tree: on the way, and looking out. */
        CLIMB, WATCH,
        /** Bending down to pick something up or put it down, putting bricks in their place, and what they do in their free time. */
        LIFT, LAY, TALK, SIT, SWEEP, GUARD,
        /** At a feast, and on a quiet day. */
        DANCE, CHEER, MOURN,
        /** Fishing from a jetty, and in a boat: under way, and fishing from it. */
        ANGLE, ROW, CAST,
        /** Looking at something new. */
        GAZE, POINT,
        /** On a bridge from one tree to another. */
        CROSS;

        /** Not on the ground, so the height is exact. */
        public boolean aloft() {
            return this == CLIMB || this == WATCH || this == CROSS || this == ROW || this == CAST;
        }
    }

    public enum Carry { NONE, CLAY, BRICK, TOOL, TORCH, SPYGLASS, FLAG, LOAD, SWORD, LETTER, SHOVEL, TROWEL, POT, FULL_POT, PICK, ORE, BROOM, ROD, FISH }

    /**
     * Where and how a soldier is. {@code y} is only a hint, and NaN where unknown.
     * {@code face} is the way they look in degrees, or NaN for wherever they are going.
     */
    public record Pose(double x, double y, double z, Act act, Carry carry, float face) {
        public Pose(double x, double y, double z, Act act, Carry carry) {
            this(x, y, z, act, carry, Float.NaN);
        }

        boolean near(double px, double pz, double range) {
            return Math.abs(px - x) < range && Math.abs(pz - z) < range;
        }
    }

    /** The core's number for making a shovel is one less than this. */
    private static final int MAKING = -4;
    /** How long digging takes with clay, flint, copper and iron, as in the core's settings for mines. */
    private static final double[] PACE = {1, 0.95, 0.88, 0.78};
    static final long DAY = 24_000, WORK = 12_000;
    /** Ticks they linger where there is no door, and over how many they come and go at dawn and dusk. */
    private static final int TO_DOOR = 40, STAGGER = 400;
    /** Ticks a block when frightened, and the most that takes. Some notice so many ticks later than others. */
    private static final int RUN = 5, HURRY = 90, STARTLED = 30;

    /** Where they live. When a district opens some move there, and everyone else stays. */
    private Home home(Soldier s) {
        return home(homes, s);
    }

    static Home home(List<Home> homes, Soldier s) {
        Home best = homes.getFirst();
        if (homes.size() == 1) return best;
        int most = Integer.MIN_VALUE;
        for (Home h : homes) {
            int n = s.hash(h.fire.hashCode());
            if (n <= most) continue;
            most = n;
            best = h;
        }
        return best;
    }

    public Pose pose(Soldier s, long now) {
        Pose p = usual(s, now);
        return buckets == null || now >= hiddenFrom && now < hiddenUntil ? p : buckets.pose(s, p, now);
    }

    private Pose usual(Soldier s, long now) {
        Home home = home(s);
        Pose p = now(s, home, now);
        if (now < hiddenFrom || now >= hiddenUntil || s.job() == Soldier.MARCH || p.act == Act.HIDDEN || safe(s, p)) return p;
        // It takes them a moment to notice. Up in a tree they are safe already.
        long from = Math.max(hiddenFrom + Math.floorMod(s.hash(16), STARTLED), s.since());
        if (now < from) return p;
        Pose was = now(s, home, from);
        double cx = home.fire.getX() + 0.5, cz = home.fire.getZ() + 0.5;
        if (was.act == Act.HIDDEN || safe(s, was)) return new Pose(p.x, p.y, p.z, Act.HIDDEN, Carry.NONE);
        // The end of a jetty is further out than anything else in town.
        if (was.near(cx, cz, Harbour.keeps(works, s) ? 48 : 24)) return run(s, home, was, now - from);
        // Whoever comes home later goes straight inside.
        return p.near(cx, cz, 24) ? new Pose(p.x, p.y, p.z, Act.HIDDEN, Carry.NONE) : p;
    }

    /** Up in a tree or on the ladder at home, but not out in a boat. */
    private boolean safe(Soldier s, Pose p) {
        return p.act.aloft() && Harbour.flee(works, s, p) == null;
    }

    /** Where they would be if nothing frightened them. */
    private Pose now(Soldier s, Home home, long now) {
        double cx = home.fire.getX() + 0.5, cy = home.fire.getY(), cz = home.fire.getZ() + 0.5;
        double t = Math.clamp((now - s.since()) / (double) Math.max(1, s.until() - s.since()), 0, 1);
        // Each has a patch of ground by the fire that is theirs, where every job begins and ends.
        List<Vec3> yard = streets.yard(home.fire);
        Vec3 base = yard.get(Math.floorMod(s.index(), yard.size()));

        Crew crew = Crew.of(s.tool());
        return crew != null ? together(s, crew, t, cx, cy, cz) : switch (s.job()) {
            case Soldier.MARCH -> march(s, now);
            case Soldier.ENVOY, Soldier.TRADE, Soldier.ROB, Soldier.RUN, Soldier.POST, Soldier.FORAY, Soldier.SUPPLY, Soldier.AID -> new Pose(cx, cy, cz, Act.HIDDEN, Carry.NONE); // away, see Trip
            case Soldier.SCOUT -> scout(s, home, base, t);
            case Soldier.DIG, Soldier.HAUL -> trip(s, home, base, now);
            case Soldier.BUILD -> s.target() < 0 ? build(s, home, base, now, t) : trip(s, home, base, now);
            case Soldier.SHUT -> shut(s, now);
            case Soldier.RENEW -> new Pose(base.x, cy, base.z, Act.DIG, Tool.held(s.tool()) == Tool.POT ? Carry.POT : Carry.TOOL);
            default -> rest(s, home, base, now);
        };
    }

    // ---- Walking ----

    /** Ticks a block, for as long as they live. */
    static double pace(Soldier s) {
        return TICKS_PER_BLOCK * (0.85 + 0.35 * s.roll(17));
    }

    /** How far to the right they keep. */
    private static double aside(Soldier s) {
        return Lane.ASIDE * (0.45 + 0.55 * s.roll(18));
    }

    /** From someone's place by the fire to anywhere in the city, along the streets if there are any. */
    Walk walk(Soldier s, Home home, Vec3 base, Vec3 goal, Vec3 there) {
        Vec3 fire = Vec3.atBottomCenterOf(home.fire);
        return new Walk(base, there, fire, lane(fire, goal), aside(s));
    }

    /** The way there is known in full from the first fire. From the others they take the streets. */
    private Walk toMine(Soldier s, Home home, Vec3 base, Vec3 there) {
        Route way = routes.get(MINE);
        if (way == null || way.points().size() < 2 || !home.fire.equals(center)) return walk(s, home, base, there, there);
        return new Walk(base, there, Vec3.atBottomCenterOf(home.fire), new Lane(streets, way.points(), 0), aside(s));
    }

    private Lane lane(Vec3 from, Vec3 to) {
        Lane l = streets.lane(from, to);
        if (l != null) return l;
        // Nobody knows the way, but the gates of the old wall may be on it.
        List<Vec3> way = around.way(from.x, from.z, to.x, to.z, false).route().points();
        if (way.size() < 3) return null;
        List<Vec3> level = new ArrayList<>();
        for (int i = 0; i < way.size(); i++) level.add(new Vec3(way.get(i).x, Mth.lerp(i / (way.size() - 1.0), from.y, to.y), way.get(i).z));
        return new Lane(streets, level, 0);
    }

    /** Someone on the way there or back. */
    private record Step(Vec3 at, boolean walks, boolean there, boolean back, float face) {
        Act or(Act work) {
            return walks ? Act.WALK : there ? work : Act.IDLE;
        }
    }

    /** {@code passed} of {@code all} ticks have gone by, and each way takes {@code each}. */
    private static Step step(Walk w, double passed, double all, double each) {
        double len = w.length();
        each = Math.max(each, Walk.TURN + 1);
        if (passed >= all) return new Step(w.at(0, true), false, false, true, Float.NaN);
        if (passed < Walk.TURN) return new Step(w.at(0, false), false, false, false, w.face(0, false));
        if (passed < each) return new Step(w.at((passed - Walk.TURN) / (each - Walk.TURN) * len, false), true, false, false, Float.NaN);
        double left = all - passed;
        if (left >= each) return new Step(w.at(len, false), false, true, false, Float.NaN);
        if (left > each - Walk.TURN) return new Step(w.at(len, true), false, true, true, w.face(len, true));
        return new Step(w.at(left / (each - Walk.TURN) * len, true), true, false, true, Float.NaN);
    }

    /** To their door as fast as they can, from wherever they were. */
    private Pose run(Soldier s, Home home, Pose was, double ticks) {
        Errand flee = Harbour.flee(works, s, was);
        if (flee != null) {
            Pose p = flee.at(ticks);
            if (p != null) return p;
            Vec3 shore = works.harbour().shore();
            return run(s, home, new Pose(shore.x, shore.y, shore.z, Act.WALK, Carry.NONE), ticks - flee.ticks());
        }
        Door door = door(s, home);
        if (door == null) return new Pose(was.x, was.y, was.z, ticks > 40 ? Act.HIDDEN : Act.IDLE, Carry.NONE);
        Vec3 from = new Vec3(was.x, Double.isNaN(was.y) ? home.fire.getY() : was.y, was.z);
        Walk w = new Walk(from, door.at, null, lane(from, door.at), aside(s));
        double time = Math.clamp(w.length() * RUN, 1, HURRY);
        if (ticks >= time) return door.pose(ticks - time);
        Vec3 p = w.at(ticks / time * w.length(), false);
        return new Pose(p.x, p.y, p.z, Act.WALK, Carry.NONE);
    }

    /** Out through the streets and off into the country, and back. */
    private Pose scout(Soldier s, Home home, Vec3 base, double t) {
        double angle = s.roll((int) s.since()) * Mth.TWO_PI, out = t < 0.5 ? t * 2 : 2 - t * 2;
        boolean back = t >= 0.5;
        Around.Way to = around.way(base.x, base.z, base.x + Math.cos(angle) * s.load(), base.z + Math.sin(angle) * s.load(), true);
        // The last place on the way that is still on the map.
        double edge = 0;
        Walk w = null;
        for (double d = Math.min(42, to.route().length() - 2); d >= 6 && w == null; d -= 4) {
            Vec3 at = to.route().along(d / to.route().length());
            if (!streets.covers(at.x, at.z) || streets.blocked(at.x, at.z)) continue;
            Vec3 fire = Vec3.atBottomCenterOf(home.fire), goal = new Vec3(at.x, fire.y, at.z);
            Lane l = streets.lane(fire, goal);
            if (l == null) continue;
            w = new Walk(base, goal, fire, l, aside(s));
            edge = d;
        }
        double town = w == null ? 0 : w.length(), d = out * (town + Math.max(0, to.straight() - edge));
        if (d < town) {
            Vec3 at = w.at(d, back);
            return new Pose(at.x, d < 8 ? at.y : Double.NaN, at.z, Act.WALK, Carry.SPYGLASS);
        }
        double f = to.straight() == 0 ? 1 : (d - town + edge) / to.straight();
        Vec3 at = to.at(f);
        return new Pose(at.x, d < 8 ? home.fire.getY() : Double.NaN, at.z, to.waiting(f) ? Act.IDLE : Act.WALK, Carry.SPYGLASS);
    }

    /** Out with a full-size tool and home again, all four at the same pace. */
    private Pose together(Soldier s, Crew crew, double t, double cx, double cy, double cz) {
        long all = Math.max(1, s.until() - s.since());
        boolean dig = s.job() == Soldier.DIG;
        // As in balance.toml: half of 25 ticks a piece, or 1000 for wood and stone.
        double stay = Math.min(0.8, (dig ? s.load() * 12.5 : 1000) / all), walk = (1 - stay) / 2;
        double f = t < walk ? t / walk : t > 1 - walk ? (1 - t) / walk : 1;
        Route r;
        double y = Double.NaN;
        if (dig) {
            r = routes.get(s.target());
            if (r == null) return new Pose(cx + crew.ahead(), cy, cz, Act.IDLE, Carry.NONE);
        } else {
            Big b = big(crew.kind);
            // The same for all four, as they set out together.
            double a = (Long.hashCode(s.since() * 0x9E3779B97F4A7C15L) & 0xFFFF) / 65536.0 * Mth.TWO_PI;
            Vec3 to = b != null && b.goal != null ? b.goal : new Vec3(cx + Math.cos(a) * s.load(), 0, cz + Math.sin(a) * s.load());
            r = around.way(cx, cz, to.x, to.z, true).route();
        }
        double d = f * r.length() + crew.ahead();
        Vec3 p = r.along(r.length() == 0 ? 0 : d / r.length());
        if (dig) y = p.y;
        else if (d < 8) y = cy;
        return new Pose(p.x, y, p.z, f >= 1 ? Act.DIG : Act.WALK, Carry.NONE);
    }

    private Pose trip(Soldier s, Home home, Vec3 base, long now) {
        Route r = routes.get(s.target());
        if (r == null) return idle(s, home, base, now);
        // From the outer districts it is through the middle first.
        int from = home.way.length() == 0 ? 0 : homes.indexOf(home);
        Lane lane = r.length() == 0 && from == 0 ? null : streets.route(s.target() * 64 + from, from == 0 ? List.of() : home.way.points(), r.points(), homes);
        Vec3 end = r.end(), heap = Works.heap(r), spot = s.job() == Soldier.HAUL ? Streets.seed(heap, Math.floorMod(s.index(), 14), 0.42, 0.17) : Streets.seed(end, Math.floorMod(s.index(), 48), 0.35, 0.28);
        // Those whose place would be in the heap have one further out.
        if (s.job() != Soldier.HAUL && Math.hypot(spot.x - heap.x, spot.z - heap.z) < 0.65) spot = Streets.seed(end, Math.floorMod(s.index(), 48) + 48, 0.35, 0.28);
        Walk w = new Walk(base, spot, Vec3.atBottomCenterOf(home.fire), lane, aside(s));
        if (s.job() == Soldier.HAUL && s.load() > 0) {
            Pose p = hauling(s, home, base, r, heap, w, now);
            if (p != null) return p;
        }
        // Diggers spend real time at the pit. 25 ticks a piece, as in balance.toml, and less with a shovel.
        double all = Math.max(1, s.until() - s.since()), passed = Math.clamp(now - s.since(), 0, all);
        double stay = s.job() == Soldier.DIG ? Math.min(0.8, s.load() * (Tool.held(s.tool()) == Tool.SHOVEL ? 17.5 * PACE[Fine.held(s.tool()).ordinal()] : 25) / all) : 0.02;
        // Those who walk faster have a little longer there.
        Step at = step(w, passed, all, all * (1 - stay) / 2 * (0.9 + 0.1 * s.roll(17)));
        Tool tool = Tool.held(s.tool());
        boolean full = at.back && s.load() > 0;
        if (s.job() == Soldier.DIG && at.there && !at.back && s.load() > 0) return digging(s, spot, heap, passed - all * (1 - stay) / 2 * (0.9 + 0.1 * s.roll(17)), all - all * (1 - stay) * (0.9 + 0.1 * s.roll(17)));
        Carry carry = s.job() == Soldier.HAUL ? tool == Tool.POT ? (full ? Carry.FULL_POT : Carry.POT) : full ? Carry.CLAY : Carry.NONE
                : s.job() == Soldier.DIG ? tool == Tool.SHOVEL ? Carry.SHOVEL : Carry.NONE : at.there && tool == Tool.TROWEL ? Carry.TROWEL : at.back ? Carry.NONE : Carry.BRICK;
        return new Pose(at.at.x, at.at.y, at.at.z, at.or(s.job() == Soldier.DIG ? Act.DIG : s.job() == Soldier.BUILD ? Act.BUILD : Act.IDLE), carry, at.face);
    }

    /** From the heap at the pit to the store, as the last part of it. Null if there is no store or no time. */
    private Pose hauling(Soldier s, Home home, Vec3 base, Route r, Vec3 heap, Walk out, long now) {
        if (works.store() == null) return null;
        Vec3 fire = Vec3.atBottomCenterOf(center), store = works.store(), spot = streets.beside(store, s.index());
        Lane first = streets.lane(store, fire);
        if (first == null) return null;
        Walk full = new Walk(spot, out.at(out.length(), false), null, streets.route(-1 - s.target(), first.points(), r.points(), homes), aside(s)), last = walk(s, home, base, store, spot);
        double all = Math.max(1, s.until() - s.since()), rest = all - Walk.TURN * 3 - Life.LIFT * 2;
        if (rest < all / 2) return null;
        double pace = rest / (out.length() + full.length() + last.length());
        Vec3 at = out.at(out.length(), false);
        boolean pot = Tool.held(s.tool()) == Tool.POT;
        Carry empty = pot ? Carry.POT : Carry.NONE, clay = pot ? Carry.FULL_POT : Carry.CLAY;
        Pose p = new Errand().go(out, false, pace, empty).stay(Life.LIFT, at, Lane.yaw(heap.x - at.x, heap.z - at.z), Act.LIFT, clay).go(full, true, pace, clay)
                .stay(Life.LIFT, spot, last.face(last.length(), false), Act.LIFT, empty).go(last, true, pace, empty).at(Math.max(0, now - s.since()));
        return p == null ? new Pose(base.x, base.y, base.z, Act.IDLE, empty) : p;
    }

    /** Dig for a while, take it to the heap, and go on. {@code into} of {@code stay} ticks have gone by. */
    private static Pose digging(Soldier s, Vec3 spot, Vec3 heap, double into, double stay) {
        Carry tool = Tool.held(s.tool()) == Tool.SHOVEL ? Carry.SHOVEL : Carry.NONE;
        double off = Math.max(1e-6, Math.hypot(spot.x - heap.x, spot.z - heap.z));
        Vec3 by = new Vec3(heap.x + (spot.x - heap.x) / off * 0.42, spot.y, heap.z + (spot.z - heap.z) / off * 0.42);
        float away = Lane.yaw(spot.x - heap.x, spot.z - heap.z);
        Walk w = new Walk(spot, by, null, null, 0);
        double way = Errand.ticks(w, pace(s)), each = stay / Math.max(1, Math.round(stay / (260 + 60 * s.roll(20)))), digs = each - way * 2 - Life.LIFT, f = into % each;
        if (digs < 60 || f < digs) return new Pose(spot.x, spot.y, spot.z, Act.DIG, tool, away);
        Pose p = new Errand().go(w, false, pace(s), Carry.CLAY).stay(Life.LIFT, by, away + 180, Act.LIFT, Carry.CLAY).go(w, true, pace(s), tool).at(f - digs);
        return p == null ? new Pose(spot.x, spot.y, spot.z, Act.DIG, tool, away) : p;
    }

    /** They walk to the gate that is in their way, and wait there. Their load is how far they had come, in thousandths. */
    private Pose shut(Soldier s, long now) {
        Route back = routes.get(BACK + s.target()), near = routes.get(s.target());
        if (back == null || near == null) return new Pose(center.getX() + 0.5, center.getY(), center.getZ() + 0.5, Act.HIDDEN, Carry.NONE);
        double done = Math.abs(s.load() / 500.0 - 1), all = near.length() + back.length() + 6;
        // They wait in three rows.
        int row = Math.floorMod(s.index(), 3), place = Math.floorMod(s.index() / 3, 10);
        double had = Math.clamp(done * all, 0, back.length()), end = Math.max(had, back.length() - place * 0.33);
        double at = Math.min(end, had + Math.max(0, now - s.since()) / (double) TICKS_PER_BLOCK);
        Vec3 p = back.along(back.length() == 0 ? 1 : at / back.length()), q = back.along(back.length() == 0 ? 0 : at / back.length() - 0.02);
        double dx = p.x - q.x, dz = p.z - q.z, len = Math.max(1e-6, Math.hypot(dx, dz)), off = (row - 1) * 0.3;
        return new Pose(p.x - dz / len * off, p.y, p.z + dx / len * off, at >= end ? Act.IDLE : Act.WALK, Carry.NONE);
    }

    private Pose build(Soldier s, Home home, Vec3 base, long now, double t) {
        if (s.target() == Fine.DOWN) return mining(s, home, base, now);
        if (s.target() == Cradle.PIT) return Life.shaping(this, s, home, base, now);
        if (s.target() <= Fine.SMITH) return smithing(s, home, base, now, t);
        // Next to the wall's come those for each tool. Shaped by the fire, from a lump of clay.
        Tool making = Tool.held(MAKING - s.target());
        if (making != null) return new Pose(base.x, base.y, base.z, Act.BUILD, t < 0.5 ? Carry.CLAY : switch (making) {
            case SHOVEL -> Carry.SHOVEL;
            case POT -> Carry.POT;
            case TROWEL -> Carry.TROWEL;
        }, toFire(home, base));
        // The core's numbers for the wall count down from -2.
        Vec3 to = s.target() < -1 ? wall : work;
        // Too far to walk there and back: they shape bricks by their own fire.
        if (homes.size() > 1 && home.off(to) > 32) return new Pose(base.x, base.y, base.z, Act.BUILD, Carry.BRICK, toFire(home, base));
        Streets.Nook place = s.target() < -1 ? null : streets.around(to, s.index());
        if (place == null || streets.lane(Vec3.atBottomCenterOf(home.fire), place.at()) == null) {
            Vec3 by = streets.beside(to, s.index());
            place = new Streets.Nook(by, Lane.yaw(to.x - by.x, to.z - by.z));
        }
        Vec3 spot = place.at();
        Pose fetched = laying(s, home, base, place, s.target() < -1 ? to : spot, now);
        if (fetched != null) return fetched;
        Walk w = walk(s, home, base, s.target() < -1 ? to : spot, spot);
        double all = Math.max(1, s.until() - s.since()), passed = Math.clamp(now - s.since(), 0, all);
        Step at = step(w, passed, all, Math.min(Walk.TURN + w.length() * pace(s), all * 0.4));
        return new Pose(at.at.x, at.at.y, at.at.z, at.or(Act.LAY), at.there && Tool.held(s.tool()) == Tool.TROWEL ? Carry.TROWEL : !at.back && t < 0.7 ? Carry.BRICK : Carry.NONE,
                at.there && !at.back ? place.face() : at.face);
    }

    /** With bricks from the store, and back there for more while there is time. Null if there is no store or no time. */
    private Pose laying(Soldier s, Home home, Vec3 base, Streets.Nook place, Vec3 to, long now) {
        Vec3 store = works.store();
        if (store == null || store.distanceTo(to) > 40 || home.off(store) > 40) return null;
        Lane lane = streets.lane(store, to);
        if (lane == null) return null;
        Vec3 spot = place.at(), shelf = streets.beside(store, s.index());
        Walk first = walk(s, home, base, store, shelf), bricks = new Walk(shelf, spot, null, lane, aside(s)), last = walk(s, home, base, to, spot);
        double pace = pace(s), all = Math.max(1, s.until() - s.since()), carry = Errand.ticks(bricks, pace);
        double work = all - Errand.ticks(first, pace) - Life.LIFT - carry - Errand.ticks(last, pace), again = carry * 2 + Life.LIFT;
        if (work < 80) return null;
        // As often as leaves them enough time to lay what they bring.
        int more = Math.min(3, (int) (work / (again + 320)));
        double each = (work - more * again) / (more + 1);
        Carry tool = Tool.held(s.tool()) == Tool.TROWEL ? Carry.TROWEL : Carry.BRICK;
        float in = first.face(first.length(), false);
        Errand e = new Errand().go(first, false, pace, Carry.NONE).stay(Life.LIFT, shelf, in, Act.LIFT, Carry.BRICK).go(bricks, false, pace, Carry.BRICK).stay(each, spot, place.face(), Act.LAY, tool);
        for (int i = 0; i < more; i++) {
            e.go(bricks, true, pace, Carry.NONE).stay(Life.LIFT, shelf, in, Act.LIFT, Carry.BRICK).go(bricks, false, pace, Carry.BRICK).stay(each, spot, place.face(), Act.LAY, tool);
        }
        Pose p = e.go(last, true, pace, Carry.NONE).at(Math.max(0, now - s.since()));
        return p == null ? new Pose(base.x, base.y, base.z, Act.IDLE, Carry.NONE) : p;
    }

    /** To the mouth of the mine, down for most of the time, and home with what they found. */
    private Pose mining(Soldier s, Home home, Vec3 base, long now) {
        if (mine == null) return new Pose(base.x, base.y, base.z, Act.IDLE, Carry.PICK);
        Walk w = toMine(s, home, base, mine);
        double all = Math.max(1, s.until() - s.since()), passed = Math.clamp(now - s.since(), 0, all);
        Step at = step(w, passed, all, Math.min(Walk.TURN + w.length() * pace(s), all * 0.25));
        if (at.there) return new Pose(mine.x, mine.y, mine.z, Act.HIDDEN, Carry.NONE);
        return new Pose(at.at.x, at.at.y, at.at.z, at.or(Act.IDLE), at.back ? Carry.ORE : Carry.PICK, at.face);
    }

    /** At the anvil next to it, first with the ore and then with what it turns into. */
    private Pose smithing(Soldier s, Home home, Vec3 base, long now, double t) {
        Tool making = Fine.SMITH - 1 - s.target() < Tool.values().length && s.target() < Fine.SMITH ? Tool.values()[Fine.SMITH - 1 - s.target()] : null;
        Carry carry = s.target() == Fine.FIRE ? t < 0.4 ? Carry.CLAY : Carry.ORE : t < 0.6 ? Carry.ORE : making == null ? Carry.PICK : switch (making) {
            case SHOVEL -> Carry.SHOVEL;
            case POT -> Carry.POT;
            case TROWEL -> Carry.TROWEL;
        };
        if (mine == null) return new Pose(base.x, base.y, base.z, Act.BUILD, carry);
        Vec3 by = mine.add(Mine.ANVIL, 0, 0.35);
        Walk w = toMine(s, home, base, by);
        double all = Math.max(1, s.until() - s.since()), passed = Math.clamp(now - s.since(), 0, all);
        Step at = step(w, passed, all, Math.min(Walk.TURN + w.length() * pace(s), all * 0.3));
        return new Pose(at.at.x, at.at.y, at.at.z, at.or(Act.BUILD), carry, at.there && !at.back ? Lane.yaw(0, -1) : at.face);
    }

    // ---- Nothing to do ----

    static float toFire(Home home, Vec3 at) {
        return Lane.yaw(home.fire.getX() + 0.5 - at.x, home.fire.getZ() + 0.5 - at.z);
    }

    private static Pose idle(Soldier s, Home home, Vec3 at, long now) {
        return new Pose(at.x, at.y, at.z, Act.IDLE, Carry.NONE, glance(s, toFire(home, at), now));
    }

    /** Mostly they look one way, and now and then around. */
    static float glance(Soldier s, float face, long now) {
        int turn = (int) ((now + (s.hash(7) & 255)) / 130), h = s.hash(turn + 1000);
        return (h & 3) == 0 ? face + (h >> 8) % 100 : face;
    }

    /** As in {@link #fair}, but whoever has a house stays in it while it rains. */
    private Pose rest(Soldier s, Home home, Vec3 base, long now) {
        Door door = door(s, home);
        long since = s.since(), until = s.until(), from = Math.max(since, works.wetFrom() + Math.floorMod(s.hash(21), 80));
        long dry = works.wetUntil() == Works.WET ? Works.WET : works.wetUntil() + Math.floorMod(s.hash(22), 240);
        if (door == null || now < from || now >= until || dry <= from || awake(s) || looksOut(s, door)) return fair(s, home, base, now, Long.MIN_VALUE);
        double each = Walk.TURN + walk(s, home, base, door.at, door.at).length() * pace(s), inside = door.inside();
        double last = until - each - inside;
        Pose was = fair(s, home, base, from, Long.MIN_VALUE);
        Errand flee = Harbour.flee(works, s, was);
        double least = 200 + (flee == null ? 0 : flee.ticks());
        // It is not worth it for so little.
        if (last - from < each + inside + least) return fair(s, home, base, now, Long.MIN_VALUE);
        int late = Math.floorMod(s.hash(14), STAGGER);
        long morning = from - Math.floorMod(from, DAY), in = from;
        long wake = (from < night(morning) ? morning : morning + DAY) + late;
        boolean bed = from >= night(morning) + late && wake <= last && fair(s, home, base, wake - 1, Long.MIN_VALUE).act == Act.HIDDEN;
        if (was.act == Act.HIDDEN || was.act.aloft() && flee == null || bed) {
            // In bed, or on the way there. They do not get up until it is dry.
            in = wake;
            if (in > last || now < in || dry <= in) return fair(s, home, base, now, Long.MIN_VALUE);
        }
        double up = Math.max(dry, in + least);
        if (up < last && Math.floorMod((long) up, DAY) > WORK - 1000) up = Math.floorDiv((long) up, DAY) * DAY + DAY + late;
        up = Math.min(up, last);
        if (now >= up + inside + each) return fair(s, home, base, now, (long) Math.ceil(up + inside + each));
        if (now >= up) return asleep(walk(s, home, base, door.at, door.at), door, idle(s, home, base, now), DAY, now - up, each, inside);
        return in == from ? run(s, home, was, now - from) : new Pose(door.at.x, door.at.y, door.at.z, Act.HIDDEN, Carry.NONE);
    }

    /** Where torches stand around the fires while there is a feast. */
    public List<Vec3> torches(long now) {
        long morning = now - Math.floorMod(now, DAY);
        Occasion o = Occasion.on(works.occasions(), morning);
        if (o == null || !o.feast() || now < morning + Occasion.BEGINS - 500 || now > night(morning) + STAGGER) return List.of();
        List<Vec3> out = new ArrayList<>();
        for (Home h : homes) {
            for (int k = 0; k < 8; k++) {
                double a = Math.PI * (k + 0.5) / 4;
                Vec3 at = Vec3.atBottomCenterOf(h.fire).add(Math.cos(a) * (Streets.YARD + 0.3), 0, Math.sin(a) * (Streets.YARD + 0.3));
                if (!streets.blocked(at.x, at.z)) out.add(at);
            }
        }
        return out;
    }

    /** When the first go to bed. After a feast that is late. */
    private long night(long morning) {
        Occasion o = Occasion.on(works.occasions(), morning);
        return morning + WORK + (o != null && o.feast() ? Occasion.LATER : 0);
    }

    /** They keep watch by the fire at night, whatever the weather. */
    private static boolean awake(Soldier s) {
        return s.hash(6) % 5 == 0;
    }

    /**
     * A rest begins and ends by the fire. In between they are about town, or asleep if there is a night in it.
     * {@code out} is when they came out after the rain, if they did.
     */
    private Pose fair(Soldier s, Home home, Vec3 base, long now, long out) {
        long time = Math.floorMod(now, DAY), morning = now - time, since = s.since(), until = s.until();
        Pose here = idle(s, home, base, now);
        if (now >= until) return here;
        Door door = door(s, home);
        boolean guard = awake(s);
        int late = Math.floorMod(s.hash(14), STAGGER);
        Walk bedtime = door == null ? null : walk(s, home, base, door.at, door.at);
        double each = bedtime == null ? TO_DOOR : Walk.TURN + bedtime.length() * pace(s), inside = door == null ? 0 : door.inside();
        long dusk = night(morning) + late;
        if (!guard && looksOut(s, door)) {
            // A few keep a lookout from up there, and do not come down to sleep.
            double top = door.toView(), begin = since < morning ? morning + late : since, end = Math.min(until, dusk);
            boolean stays = until >= morning + DAY;
            if (end - begin > (each + top) * 2 + 200) return lookout(bedtime, door, now, begin, stays ? dusk : until, each, top, inside, since < morning, stays);
        }
        if (now >= dusk) {
            // Most sleep indoors, and a few keep watch by the fire.
            if (guard) {
                Pose fire = new Pose(base.x, base.y, base.z, Act.IDLE, Carry.TORCH, here.face);
                return home.beat.isEmpty() || s.hash(17) % 2 == 0 ? fire : patrol(s, home, base, fire, now, morning);
            }
            long bed = Math.max(since, dusk);
            // It is not worth going to bed if there is something else to do before the morning.
            if (now < bed || until < morning + DAY) return here;
            double up = Math.min(morning + DAY + late, until - each - inside);
            return up < bed + each + inside ? here : asleep(bedtime, door, here, now - bed, now - up, each, inside);
        }
        long ready = since;
        if (out >= morning) {
            ready = out;
        } else if (since < morning && !guard) {
            double up = Math.min(morning + late, until - each - inside);
            ready = (long) Math.ceil(up + each + inside);
            if (now < ready) return asleep(bedtime, door, here, DAY, now - up, each, inside);
        } else if (since < morning) {
            ready = morning;
        }
        return Life.free(this, s, home, base, here, now, ready, Math.min(until, dusk));
    }

    /** {@code passed} ticks after they set off to bed, and {@code since} they got up, which is below 0 until then. */
    private static Pose asleep(Walk w, Door door, Pose here, double passed, double since, double each, double inside) {
        if (w == null) return passed < TO_DOOR || since >= 0 ? here : new Pose(here.x, here.y, here.z, Act.HIDDEN, Carry.NONE);
        if (since < 0) {
            if (passed >= each) return door.pose(passed - each);
            Step at = step(w, passed, each * 4, each);
            return new Pose(at.at.x, at.at.y, at.at.z, at.or(Act.WALK), Carry.NONE, at.face);
        }
        if (since < inside) return door.pose(inside - since - 0.01);
        if (since >= inside + each) return here;
        Step at = step(w, each * 3 + since - inside, each * 4, each);
        return new Pose(at.at.x, at.at.y, at.at.z, at.or(Act.WALK), Carry.NONE, at.face);
    }

    /** Up to the view at {@code begin}, from their bed or from the ground, and away from it at {@code end} in the same way. */
    private static Pose lookout(Walk w, Door tree, long now, double begin, double end, double each, double top, double inside, boolean slept, boolean stays) {
        double passed = now - begin, left = end - now;
        if (passed < 0) return tree.pose(inside);
        if (left <= 0) return tree.pose(top - left);
        if (slept ? passed < inside - top : passed < each + top) {
            if (slept) return tree.pose(inside - passed - 0.01);
            if (passed >= each) return tree.pose(passed - each);
        } else if (stays || left >= each + top) {
            double came = slept ? inside - top : each + top;
            return tree.view(passed - came, end - begin - came - (stays ? 0 : each + top));
        } else if (left >= each) {
            return tree.pose(left - each);
        }
        Step at = step(w, passed, end - begin, each);
        return new Pose(at.at.x, at.at.y, at.at.z, at.or(Act.WALK), Carry.NONE, at.face);
    }

    /** Out to the wall, along it for half the night and back the same way, so that they are at the fire again by dawn. */
    private Pose patrol(Soldier s, Home home, Vec3 base, Pose fire, long now, long morning) {
        double from = Math.max(night(morning) + Math.floorMod(s.hash(18), STAGGER), s.since()), to = Math.min(morning + DAY - 20, s.until());
        double gone = Math.min(now - from, to - now) / TICKS_PER_BLOCK;
        if (gone <= 0) return fire;
        List<Vec3> beat = home.beat;
        int n = beat.size(), at = Math.floorMod(s.hash(19), n), step = Math.floorMod(s.hash(20), 2) * 2 - 1;
        double round = 0;
        for (int i = 0; i < n; i++) round += beat.get(i).distanceTo(beat.get((i + 1) % n));
        Walk way = walk(s, home, base, beat.get(at), beat.get(at));
        double out = way.length();
        if (gone <= out) {
            Vec3 p = way.at(gone, to - now < now - from);
            return new Pose(p.x, p.y, p.z, Act.PATROL, Carry.TORCH);
        }
        Vec3 last = beat.get(at);
        gone = round < 1 ? 0 : (gone - out) % round;
        at = Math.floorMod(at + step, n);
        for (int i = 0; i <= n; i++) {
            Vec3 next = beat.get(at);
            double d = next.distanceTo(last);
            if (gone < d) {
                Vec3 p = last.lerp(next, gone / d);
                return new Pose(p.x, p.y, p.z, Act.PATROL, Carry.TORCH);
            }
            gone -= d;
            last = next;
            at = Math.floorMod(at + step, n);
        }
        return new Pose(last.x, last.y, last.z, Act.PATROL, Carry.TORCH);
    }

    private static boolean looksOut(Soldier s, Door tree) {
        return tree != null && !tree.way.isEmpty() && tree.watch && Math.floorMod(s.hash(15), 4) == 0;
    }

    static Door door(Soldier s, Home home) {
        return home.doors.isEmpty() ? null : home.doors.get(Math.floorMod(s.hash(10), home.doors.size()));
    }

    private Pose march(Soldier s, long now) {
        double angle = s.roll(1) * Mth.TWO_PI, reach = 1.2 + s.roll(2) * 1.8, hx = Math.cos(angle) * reach, hz = Math.sin(angle) * reach;
        double cx = center.getX() + 0.5, cz = center.getZ() + 0.5;
        if (marchFrom == null) return new Pose(cx + hx, center.getY(), cz + hz, Act.IDLE, Carry.NONE);
        double f = Math.clamp((now - marchStart) / (double) Math.max(1, marchEnd - marchStart), 0, 1);
        double back = s.roll(8) * 5 / Math.max(6, Math.hypot(cx - marchFrom.x, cz - marchFrom.z));
        f = Math.clamp(f * (1 + back) - back, 0, 1);
        if (detour != null) {
            Vec3 p = detour.at(f);
            return new Pose(p.x + hx * 0.15, Double.NaN, p.z + hz * 0.15, detour.waiting(f) ? Act.IDLE : Act.WALK, s.hash(9) % 3 == 0 ? Carry.CLAY : Carry.BRICK);
        }
        Vec3 at = around.way(marchFrom.x + hx * 0.4, marchFrom.z + hz * 0.4, cx + hx * 0.4, cz + hz * 0.4, false).at(f);
        return new Pose(at.x, Double.NaN, at.z, Act.WALK, s.hash(9) % 3 == 0 ? Carry.CLAY : Carry.BRICK);
    }

    public void write(FriendlyByteBuf b) {
        b.writeVarInt(city);
        b.writeByte(faction);
        b.writeByte(stage);
        b.writeBlockPos(center);
        b.writeLong(hiddenFrom);
        b.writeLong(hiddenUntil);
        b.writeBoolean(raining);
        vec(b, work);
        vec(b, wall);
        b.writeVarInt(homes.size());
        for (Home h : homes) {
            b.writeBlockPos(h.fire);
            h.way.write(b);
            b.writeVarInt(h.doors.size());
            for (Door d : h.doors) {
                vec(b, d.at);
                b.writeBoolean(d.watch);
                b.writeVarInt(d.way.size());
                d.way.forEach(v -> vec(b, v));
                b.writeVarInt(d.over.size());
                d.over.forEach(v -> vec(b, v));
            }
            b.writeVarInt(h.beat.size());
            h.beat.forEach(v -> vec(b, v));
        }
        b.writeVarInt(routes.size());
        routes.forEach((i, r) -> {
            b.writeVarInt(i);
            r.write(b);
        });
        b.writeBoolean(marchFrom != null);
        if (marchFrom != null) {
            vec(b, marchFrom);
            b.writeLong(marchStart);
            b.writeLong(marchEnd);
        }
        around.write(b);
        b.writeBoolean(detour != null);
        if (detour != null) {
            detour.route().write(b);
            b.writeDouble(detour.straight());
            b.writeBoolean(detour.stopped());
        }
        b.writeVarInt(bigs.size());
        for (Big g : bigs) {
            b.writeByte(g.kind);
            b.writeVarInt(g.item);
            b.writeBoolean(g.goal != null);
            if (g.goal != null) vec(b, g.goal);
        }
        b.writeBoolean(buckets != null);
        if (buckets != null) buckets.write(b);
        b.writeBoolean(mine != null);
        if (mine != null) vec(b, mine);
        works.write(b);
    }

    public static Scene read(FriendlyByteBuf b) {
        int city = b.readVarInt(), faction = b.readByte(), stage = b.readByte();
        BlockPos center = b.readBlockPos();
        long from = b.readLong(), until = b.readLong();
        boolean raining = b.readBoolean();
        Vec3 work = vec(b), wall = vec(b);
        List<Home> homes = new ArrayList<>();
        for (int n = Math.min(b.readVarInt(), 64); n > 0; n--) {
            BlockPos fire = b.readBlockPos();
            Route way = Route.read(b);
            List<Door> doors = new ArrayList<>();
            for (int k = Math.min(b.readVarInt(), 256); k > 0; k--) {
                Vec3 at = vec(b);
                boolean watch = b.readBoolean();
                List<Vec3> in = new ArrayList<>();
                for (int j = Math.min(b.readVarInt(), 128); j > 0; j--) in.add(vec(b));
                List<Vec3> over = new ArrayList<>();
                for (int j = Math.min(b.readVarInt(), 128); j > 0; j--) over.add(vec(b));
                doors.add(new Door(at, in, watch, over));
            }
            List<Vec3> beat = new ArrayList<>();
            for (int k = Math.min(b.readVarInt(), Walls.BEAT); k > 0; k--) beat.add(vec(b));
            homes.add(new Home(fire, way, doors, beat));
        }
        Map<Integer, Route> routes = new HashMap<>();
        for (int n = Math.min(b.readVarInt(), 64); n > 0; n--) routes.put(b.readVarInt(), Route.read(b));
        boolean march = b.readBoolean();
        return new Scene(city, faction, stage, center, from, until, raining, work, wall, homes, routes,
                march ? vec(b) : null, march ? b.readLong() : 0, march ? b.readLong() : 0, Around.read(b),
                b.readBoolean() ? new Around.Way(Route.read(b), b.readDouble(), b.readBoolean()) : null, bigs(b), b.readBoolean() ? BucketLine.read(b) : null, b.readBoolean() ? vec(b) : null, Works.read(b), Streets.none());
    }

    private static List<Big> bigs(FriendlyByteBuf b) {
        List<Big> out = new ArrayList<>();
        for (int n = Math.min(b.readVarInt(), 8); n > 0; n--) out.add(new Big(b.readByte(), b.readVarInt(), b.readBoolean() ? vec(b) : null));
        return out;
    }

    static void vec(FriendlyByteBuf b, Vec3 v) {
        b.writeFloat((float) v.x);
        b.writeFloat((float) v.y);
        b.writeFloat((float) v.z);
    }

    static Vec3 vec(FriendlyByteBuf b) {
        return new Vec3(b.readFloat(), b.readFloat(), b.readFloat());
    }
}

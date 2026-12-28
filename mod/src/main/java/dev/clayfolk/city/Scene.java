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
                    Vec3 work, Vec3 wall, List<Home> homes, Map<Integer, Route> routes, Vec3 marchFrom, long marchStart, long marchEnd, Around around, Around.Way detour, List<Big> bigs, BucketLine buckets, Vec3 mine) {
    /** Added to a holding's number in {@code routes}: the way from there to the gate that is shut to them. */
    static final int BACK = 1 << 20;
    private static final int TICKS_PER_BLOCK = 10;

    public Scene(int city, int faction, int stage, BlockPos center, long hiddenFrom, long hiddenUntil, boolean raining,
                 Vec3 work, Vec3 wall, List<Home> homes, Map<Integer, Route> routes, Vec3 marchFrom, long marchStart, long marchEnd, Around around) {
        this(city, faction, stage, center, hiddenFrom, hiddenUntil, raining, work, wall, homes, routes, marchFrom, marchStart, marchEnd, around, null, List.of(), null);
    }

    Scene(int city, int faction, int stage, BlockPos center, long hiddenFrom, long hiddenUntil, boolean raining,
          Vec3 work, Vec3 wall, List<Home> homes, Map<Integer, Route> routes, Vec3 marchFrom, long marchStart, long marchEnd, Around around, Around.Way detour) {
        this(city, faction, stage, center, hiddenFrom, hiddenUntil, raining, work, wall, homes, routes, marchFrom, marchStart, marchEnd, around, detour, List.of(), null);
    }

    Scene(int city, int faction, int stage, BlockPos center, long hiddenFrom, long hiddenUntil, boolean raining,
          Vec3 work, Vec3 wall, List<Home> homes, Map<Integer, Route> routes, Vec3 marchFrom, long marchStart, long marchEnd, Around around, Around.Way detour, List<Big> bigs, BucketLine buckets) {
        this(city, faction, stage, center, hiddenFrom, hiddenUntil, raining, work, wall, homes, routes, marchFrom, marchStart, marchEnd, around, detour, bigs, buckets, null);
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
            // A while here, over there, a while there, and back.
            double walk = all / CLIMB, round = 2 * (LOOK + walk);
            if (since >= Math.floor(until / round) * round) return here;
            double t = since % round;
            if (t < LOOK) return here;
            if (t >= LOOK + walk && t < 2 * LOOK + walk) {
                Vec3 q = over.getLast();
                return new Pose(q.x, q.y, q.z, Act.WATCH, Carry.SPYGLASS);
            }
            double left = (t < LOOK + walk ? t - LOOK : round - t) * CLIMB;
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
        /** On a bridge from one tree to another. */
        CROSS;

        /** Not on the ground, so the height is exact. */
        public boolean aloft() {
            return this == CLIMB || this == WATCH || this == CROSS;
        }
    }

    public enum Carry { NONE, CLAY, BRICK, TOOL, TORCH, SPYGLASS, FLAG, LOAD, SWORD, LETTER, SHOVEL, TROWEL, POT, FULL_POT, PICK, ORE }

    /** Where and how a soldier is. {@code y} is only a hint, and NaN where unknown. */
    public record Pose(double x, double y, double z, Act act, Carry carry) {
        boolean near(double px, double pz, double range) {
            return Math.abs(px - x) < range && Math.abs(pz - z) < range;
        }
    }

    /** The core's number for making a shovel is one less than this. */
    private static final int MAKING = -4;
    /** How long digging takes with clay, flint, copper and iron, as in the core's settings for mines. */
    private static final double[] PACE = {1, 0.95, 0.88, 0.78};
    private static final long DAY = 24_000, WORK = 12_000;
    /** Ticks to walk to a door, and over how many those who live in trees come and go at dawn and dusk. */
    private static final int TO_DOOR = 40, STAGGER = 400;

    /** Where they live. When a district opens some move there, and everyone else stays. */
    private Home home(Soldier s) {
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
        double cx = home.fire.getX() + 0.5, cy = home.fire.getY(), cz = home.fire.getZ() + 0.5;
        double t = Math.clamp((now - s.since()) / (double) Math.max(1, s.until() - s.since()), 0, 1);
        // Each has a patch of ground by the fire that is theirs.
        double angle = s.roll(1) * Mth.TWO_PI, reach = 1.2 + s.roll(2) * 1.8;
        double hx = Math.cos(angle) * reach, hz = Math.sin(angle) * reach;

        Crew crew = Crew.of(s.tool());
        Pose p = crew != null ? together(s, crew, t, cx, cy, cz) : switch (s.job()) {
            case Soldier.MARCH -> march(s, now, hx, hz);
            case Soldier.ENVOY, Soldier.TRADE, Soldier.ROB, Soldier.RUN, Soldier.POST, Soldier.FORAY, Soldier.SUPPLY, Soldier.AID -> new Pose(cx, cy, cz, Act.HIDDEN, Carry.NONE); // away, see Trip
            case Soldier.SCOUT -> {
                double way = s.roll((int) s.since()) * Mth.TWO_PI, d = s.load() * (t < 0.5 ? t * 2 : 2 - t * 2);
                Around.Way to = around.way(cx + hx, cz + hz, cx + hx + Math.cos(way) * s.load(), cz + hz + Math.sin(way) * s.load(), true);
                double f = d / Math.max(1, s.load());
                Vec3 at = to.at(f);
                yield new Pose(at.x, d < 8 ? cy : Double.NaN, at.z, to.waiting(f) ? Act.IDLE : Act.WALK, Carry.SPYGLASS);
            }
            case Soldier.DIG, Soldier.HAUL -> trip(s, home, t, hx, hz);
            case Soldier.BUILD -> s.target() < 0 ? build(s, home, now, t, cx, cy, cz, hx, hz) : trip(s, home, t, hx, hz);
            case Soldier.SHUT -> shut(s, now, hx, hz);
            case Soldier.RENEW -> new Pose(cx + hx * 1.5, cy, cz + hz * 1.5, Act.DIG, Tool.held(s.tool()) == Tool.POT ? Carry.POT : Carry.TOOL);
            default -> rest(s, home, now, cx, cy, cz, hx, hz);
        };
        // Up in a tree they are safe already.
        if (p.act == Act.HIDDEN || p.act.aloft()) return p;
        return now >= hiddenFrom && now < hiddenUntil && p.near(cx, cz, 24) && s.job() != Soldier.MARCH ? hide(s, home, p, now, hiddenFrom) : p;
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

    private Pose trip(Soldier s, Home home, double t, double hx, double hz) {
        Route r = routes.get(s.target());
        if (r == null) return new Pose(home.fire.getX() + 0.5 + hx, home.fire.getY(), home.fire.getZ() + 0.5 + hz, Act.IDLE, Carry.NONE);
        // Diggers spend real time at the pit. 25 ticks a piece, as in balance.toml, and less with a shovel.
        double stay = s.job() == Soldier.DIG ? Math.min(0.8, s.load() * (Tool.held(s.tool()) == Tool.SHOVEL ? 17.5 * PACE[Fine.held(s.tool()).ordinal()] : 25) / Math.max(1, s.until() - s.since())) : 0.02;
        double walk = (1 - stay) / 2;
        double f = t < walk ? t / walk : t > 1 - walk ? (1 - t) / walk : 1;
        double a = s.roll(4) * Mth.TWO_PI, spread = 0.4 + s.roll(5) * 1.6;
        double ox = hx * (1 - f) + Math.cos(a) * spread * f, oz = hz * (1 - f) + Math.sin(a) * spread * f;
        // Keep to the path in the middle, with a little room to pass.
        double edge = Math.abs(f * 2 - 1);
        double squeeze = 0.25 + 0.75 * edge * edge * edge * edge;
        // From the outer districts it is through the middle first.
        double lead = home.way.length(), all = lead + r.length();
        Vec3 p = f * all < lead ? home.way.along(f * all / lead) : r.along(r.length() == 0 ? f : (f * all - lead) / r.length());
        boolean there = f >= 1, back = t > 0.5;
        Tool tool = Tool.held(s.tool());
        boolean full = back && s.load() > 0;
        Carry carry = s.job() == Soldier.HAUL ? tool == Tool.POT ? (full ? Carry.FULL_POT : Carry.POT) : full ? Carry.CLAY : Carry.NONE
                : s.job() == Soldier.DIG ? tool == Tool.SHOVEL ? Carry.SHOVEL : Carry.NONE : there && tool == Tool.TROWEL ? Carry.TROWEL : back ? Carry.NONE : Carry.BRICK;
        return new Pose(p.x + ox * squeeze, p.y, p.z + oz * squeeze, there && s.job() == Soldier.DIG ? Act.DIG : Act.WALK, carry);
    }

    /** They walk to the gate that is in their way, and wait there. Their load is how far they had come, in thousandths. */
    private Pose shut(Soldier s, long now, double hx, double hz) {
        Route back = routes.get(BACK + s.target()), near = routes.get(s.target());
        if (back == null || near == null) return new Pose(center.getX() + 0.5, center.getY(), center.getZ() + 0.5, Act.HIDDEN, Carry.NONE);
        double done = Math.abs(s.load() / 500.0 - 1), all = near.length() + back.length() + 6;
        double had = Math.clamp(done * all, 0, back.length()), end = Math.max(had, back.length() - s.roll(5) * 3);
        double at = Math.min(end, had + Math.max(0, now - s.since()) / (double) TICKS_PER_BLOCK);
        Vec3 p = back.along(back.length() == 0 ? 1 : at / back.length());
        return new Pose(p.x + hx * 0.25, p.y, p.z + hz * 0.25, at >= end ? Act.IDLE : Act.WALK, Carry.NONE);
    }

    private Pose build(Soldier s, Home home, long now, double t, double cx, double cy, double cz, double hx, double hz) {
        if (s.target() == Fine.DOWN) return mining(s, t, cx, cy, cz, hx, hz);
        if (s.target() <= Fine.SMITH) return smithing(s, t, cx, cy, cz, hx, hz);
        // Next to the wall's come those for each tool. Shaped by the fire, from a lump of clay.
        Tool making = Tool.held(MAKING - s.target());
        if (making != null) return new Pose(cx + hx, cy, cz + hz, Act.BUILD, t < 0.5 ? Carry.CLAY : switch (making) {
            case SHOVEL -> Carry.SHOVEL;
            case POT -> Carry.POT;
            case TROWEL -> Carry.TROWEL;
        });
        double a = s.roll((int) s.since()) * Mth.TWO_PI;
        // The core's numbers for the wall count down from -2.
        Vec3 to = s.target() < -1 ? wall : work;
        // Too far to walk there and back: they shape bricks by their own fire.
        if (homes.size() > 1 && home.off(to) > 32) return new Pose(cx + hx * 1.5, cy, cz + hz * 1.5, Act.BUILD, Carry.BRICK);
        double tx = to.x + Math.cos(a) * 0.6, tz = to.z + Math.sin(a) * 0.6;
        double f = t < 0.25 ? t * 4 : t > 0.75 ? (1 - t) * 4 : 1;
        // The gates of the old wall may be on the way to a newer district.
        Vec3 at = around.way(cx + hx, cz + hz, tx, tz, false).at(f);
        return new Pose(at.x, Mth.lerp(f, cy, to.y), at.z, f >= 1 ? Act.BUILD : Act.WALK, f >= 1 && Tool.held(s.tool()) == Tool.TROWEL ? Carry.TROWEL : t < 0.7 ? Carry.BRICK : Carry.NONE);
    }

    /** To the mouth of the mine, down for most of the time, and home with what they found. */
    private Pose mining(Soldier s, double t, double cx, double cy, double cz, double hx, double hz) {
        if (mine == null) return new Pose(cx + hx, cy, cz + hz, Act.IDLE, Carry.PICK);
        long all = Math.max(1, s.until() - s.since());
        Vec3 home = new Vec3(cx + hx, cy, cz + hz);
        double walk = Math.min(0.2, home.distanceTo(mine) * TICKS_PER_BLOCK / all);
        if (t > walk && t < 1 - walk) return new Pose(mine.x, mine.y, mine.z, Act.HIDDEN, Carry.NONE);
        double f = Math.min(1, (t < 0.5 ? t : 1 - t) / walk);
        Vec3 at = around.way(home.x, home.z, mine.x, mine.z, false).at(f);
        return new Pose(at.x, Mth.lerp(f, cy, mine.y), at.z, Act.WALK, t < 0.5 ? Carry.PICK : Carry.ORE);
    }

    /** At the anvil next to it, first with the ore and then with what it turns into. */
    private Pose smithing(Soldier s, double t, double cx, double cy, double cz, double hx, double hz) {
        Tool making = Fine.SMITH - 1 - s.target() < Tool.values().length && s.target() < Fine.SMITH ? Tool.values()[Fine.SMITH - 1 - s.target()] : null;
        Carry carry = t < 0.6 ? Carry.ORE : making == null ? Carry.PICK : switch (making) {
            case SHOVEL -> Carry.SHOVEL;
            case POT -> Carry.POT;
            case TROWEL -> Carry.TROWEL;
        };
        if (mine == null) return new Pose(cx + hx, cy, cz + hz, Act.BUILD, carry);
        double f = Math.min(1, Math.min(t, 1 - t) / 0.12);
        Vec3 at = around.way(cx + hx, cz + hz, mine.x + Mine.ANVIL, mine.z + 0.35, false).at(f);
        return new Pose(at.x, Mth.lerp(f, cy, mine.y), at.z, f >= 1 ? Act.BUILD : Act.WALK, carry);
    }

    private Pose rest(Soldier s, Home home, long now, double cx, double cy, double cz, double hx, double hz) {
        long time = Math.floorMod(now, DAY);
        Pose hearth = new Pose(cx + hx, cy, cz + hz, Act.IDLE, Carry.NONE);
        Door door = door(s, home);
        boolean tree = door != null && !door.way.isEmpty();
        if (time >= WORK) {
            // Night: most sleep indoors, and a few keep watch by the fire.
            if (s.hash(6) % 5 == 0) {
                Pose fire = new Pose(cx + hx * 0.7, cy, cz + hz * 0.7, Act.IDLE, Carry.TORCH);
                return home.beat.isEmpty() || s.hash(17) % 2 == 0 ? fire : patrol(s, home, fire, now, now - time);
            }
            if (tree) return dusk(s, home, door, now, hearth, cx, cy, cz);
            return hide(s, home, hearth, now, s.since());
        }
        return tree ? day(s, home, door, now, now - time, hearth, cx, cy, cz) : stroll(s, now, cx, cy, cz);
    }

    /** Out to the wall, along it for half the night and back the same way, so that they are at the fire again by dawn. */
    private static Pose patrol(Soldier s, Home home, Pose fire, long now, long morning) {
        double from = Math.max(morning + WORK + Math.floorMod(s.hash(18), STAGGER), s.since()), to = morning + DAY - 20;
        double gone = Math.min(now - from, to - now) / TICKS_PER_BLOCK;
        if (gone <= 0) return fire;
        List<Vec3> beat = home.beat;
        int n = beat.size(), at = Math.floorMod(s.hash(19), n), step = Math.floorMod(s.hash(20), 2) * 2 - 1;
        Vec3 last = new Vec3(fire.x, fire.y, fire.z);
        double round = 0;
        for (int i = 0; i < n; i++) round += beat.get(i).distanceTo(beat.get((i + 1) % n));
        double out = last.distanceTo(beat.get(at));
        if (gone > out) {
            last = beat.get(at);
            gone = round < 1 ? 0 : (gone - out) % round;
            at = Math.floorMod(at + step, n);
        }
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

    /** People who live in trees go up one by one, for all to see. */
    private static Pose dusk(Soldier s, Home home, Door tree, long now, Pose hearth, double cx, double cy, double cz) {
        long morning = now - Math.floorMod(now, DAY), dusk = morning + WORK + Math.floorMod(s.hash(14), STAGGER);
        if (s.since() >= dusk) return hide(s, home, hearth, now, s.since());
        Pose was = day(s, home, tree, Math.min(now, dusk), morning, hearth, cx, cy, cz);
        if (now < dusk) return was;
        if (was.act == Act.WATCH) return tree.pose(tree.toView() + now - dusk);
        // On the way up to keep a lookout already.
        if (looksOut(s, tree)) return hide(s, home, hearth, now, s.since());
        return hide(s, home, was, now, dusk);
    }

    private static boolean looksOut(Soldier s, Door tree) {
        return tree.watch && Math.floorMod(s.hash(15), 4) == 0;
    }

    /** They come down in the morning, except for a few who keep a lookout from up there. */
    private static Pose day(Soldier s, Home home, Door tree, long now, long morning, Pose hearth, double cx, double cy, double cz) {
        double out = now - morning - Math.floorMod(s.hash(14), STAGGER), inside = tree.inside();
        boolean slept = s.since() < morning;
        if (slept && out < 0) return tree.pose(inside);
        if (looksOut(s, tree)) {
            // At dusk they have to be back.
            double came = slept ? inside - tree.toView() : s.since() - now + out + TO_DOOR + tree.toView();
            if (slept) return out < came ? tree.pose(inside - out - 0.01) : tree.view(out - came, WORK - came);
            return out < came ? hide(s, home, hearth, now, s.since()) : tree.view(out - came, WORK - came);
        }
        if (slept && out < inside) return tree.pose(inside - out - 0.01);
        Pose to = stroll(s, now, cx, cy, cz);
        double f = (out - inside) / TO_DOOR;
        if (!slept || f >= 1) return to;
        return new Pose(Mth.lerp(f, tree.at.x, to.x), Mth.lerp(f, tree.at.y, to.y), Mth.lerp(f, tree.at.z, to.z), Act.WALK, Carry.NONE);
    }

    private static Door door(Soldier s, Home home) {
        return home.doors.isEmpty() ? null : home.doors.get(Math.floorMod(s.hash(10), home.doors.size()));
    }

    private static Pose stroll(Soldier s, long now, double cx, double cy, double cz) {
        long turn = (now + (s.hash(7) & 255)) / 220, into = (now + (s.hash(7) & 255)) % 220;
        double[] a = spot(s, turn), b = spot(s, turn + 1);
        double f = Math.min(1, into / 50.0);
        return new Pose(cx + Mth.lerp(f, a[0], b[0]), cy, cz + Mth.lerp(f, a[1], b[1]), f < 1 ? Act.WALK : Act.IDLE, Carry.NONE);
    }

    private static double[] spot(Soldier s, long turn) {
        double a = s.roll((int) turn * 2 + 20) * Mth.TWO_PI, r = 0.9 + s.roll((int) turn * 2 + 21) * 2.2;
        return new double[] {Math.cos(a) * r, Math.sin(a) * r};
    }

    private Pose march(Soldier s, long now, double hx, double hz) {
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

    private static Pose hide(Soldier s, Home home, Pose p, long now, long from) {
        Door to = door(s, home);
        if (to == null) return new Pose(p.x, p.y, p.z, now - from > 40 ? Act.HIDDEN : Act.WALK, Carry.NONE);
        Vec3 door = to.at;
        double f = (now - from) / (double) TO_DOOR;
        if (f >= 1) return to.pose(now - from - TO_DOOR);
        return new Pose(Mth.lerp(f, p.x, door.x), door.y, Mth.lerp(f, p.z, door.z), Act.WALK, Carry.NONE);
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
                b.readBoolean() ? new Around.Way(Route.read(b), b.readDouble(), b.readBoolean()) : null, bigs(b), b.readBoolean() ? BucketLine.read(b) : null, b.readBoolean() ? vec(b) : null);
    }

    private static List<Big> bigs(FriendlyByteBuf b) {
        List<Big> out = new ArrayList<>();
        for (int n = Math.min(b.readVarInt(), 8); n > 0; n--) out.add(new Big(b.readByte(), b.readVarInt(), b.readBoolean() ? vec(b) : null));
        return out;
    }

    private static void vec(FriendlyByteBuf b, Vec3 v) {
        b.writeFloat((float) v.x);
        b.writeFloat((float) v.y);
        b.writeFloat((float) v.z);
    }

    private static Vec3 vec(FriendlyByteBuf b) {
        return new Vec3(b.readFloat(), b.readFloat(), b.readFloat());
    }
}

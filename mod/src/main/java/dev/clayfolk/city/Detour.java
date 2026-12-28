package dev.clayfolk.city;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.PriorityQueue;
import net.minecraft.world.phys.Vec3;

/**
 * A long way round the walls of others, for a camp on the move. It only knows
 * about walls, not about the country, and goes from corner to corner of them.
 */
final class Detour {
    private static final double CLEAR = 3, STRAIGHT = 0.05;
    private static final int AROUND_CITY = 12;

    private record Step(int node, double cost, double guess) {}

    private final List<Vec3> spots = new ArrayList<>();
    /** The other side of a gate of their own, or -1. */
    private final List<Integer> across = new ArrayList<>();
    private final List<Around.Stretch> walls = new ArrayList<>();
    private final List<Around.Round> cities = new ArrayList<>();

    private Detour() {}

    /** Null if they are walled in, or the place is. */
    static Around.Way find(Around around, Vec3 a, Vec3 b) {
        Detour d = new Detour();
        d.add(a);
        d.add(b);
        for (Around.Round r : around.rounds) if (!r.gates().isEmpty() || Around.off(r, a) >= r.r() && Around.off(r, b) >= r.r()) d.city(r);
        for (Around.Line l : around.lines) if (!l.own() || !l.gates().isEmpty()) d.line(l);
        List<Vec3> way = d.search();
        return way == null ? null : new Around.Way(new Route(way, true, true), a.distanceTo(b), false);
    }

    private void add(Vec3 v) {
        spots.add(v);
        across.add(-1);
    }

    private void city(Around.Round r) {
        cities.add(r);
        double wide = (r.r() + 0.5) / Math.cos(Math.PI / AROUND_CITY) + 0.1;
        for (int i = 0; i < AROUND_CITY; i++) {
            double w = i * 2 * Math.PI / AROUND_CITY;
            add(new Vec3(r.x() + Math.cos(w) * wide, 0, r.z() + Math.sin(w) * wide));
        }
        Vec3 middle = new Vec3(r.x(), 0, r.z());
        for (Vec3 g : r.gates()) {
            Vec3 out = g.subtract(middle).normalize();
            pair(g.subtract(out.scale(2)), middle.add(out.scale(Math.max(r.r() + 1, g.distanceTo(middle) + 2))));
        }
    }

    private void line(Around.Line l) {
        walls.addAll(l.stretches());
        for (Around.Stretch s : l.stretches()) {
            Vec3 from = new Vec3(s.x0(), 0, s.z0()), to = new Vec3(s.x1(), 0, s.z1());
            corner(l, s, from, from.subtract(to).normalize());
            corner(l, s, to, to.subtract(from).normalize());
        }
        if (!l.own()) return;
        for (Vec3 g : l.gates()) {
            Around.Stretch at = null;
            double best = Double.MAX_VALUE;
            for (Around.Stretch s : l.stretches()) {
                double d = off(s, g);
                if (d < best) {
                    best = d;
                    at = s;
                }
            }
            if (at == null) continue;
            Vec3 over = new Vec3(at.z0() - at.z1(), 0, at.x1() - at.x0()).normalize().scale(2);
            pair(g.add(over), g.subtract(over));
        }
    }

    /** Both sides of a gate they may use. */
    private void pair(Vec3 a, Vec3 b) {
        int n = spots.size();
        add(a);
        add(b);
        across.set(n, n + 1);
        across.set(n + 1, n);
    }

    /** Somewhere to turn: past the end of a wall, or on both sides of a bend in it. */
    private void corner(Around.Line l, Around.Stretch s, Vec3 end, Vec3 out) {
        Vec3 side = new Vec3(-out.z, 0, out.x);
        for (Around.Stretch o : l.stretches()) {
            if (o == s || off(o, end) > CLEAR) continue;
            Vec3 way = new Vec3(o.x1() - o.x0(), 0, o.z1() - o.z0()).normalize();
            if (Math.abs(way.dot(side)) < STRAIGHT) return;
            add(end.add(side.scale(CLEAR)));
            add(end.subtract(side.scale(CLEAR)));
            return;
        }
        add(end.add(out.scale(CLEAR)));
        add(end.add(out.scale(CLEAR)).add(side.scale(CLEAR)));
        add(end.add(out.scale(CLEAR)).subtract(side.scale(CLEAR)));
    }

    private static double off(Around.Stretch s, Vec3 p) {
        double dx = s.x1() - s.x0(), dz = s.z1() - s.z0(), len = dx * dx + dz * dz;
        double t = len == 0 ? 0 : Math.clamp(((p.x - s.x0()) * dx + (p.z - s.z0()) * dz) / len, 0, 1);
        return Math.hypot(p.x - s.x0() - t * dx, p.z - s.z0() - t * dz);
    }

    private boolean clear(Vec3 a, Vec3 b) {
        for (Around.Stretch s : walls) if (Around.crosses(s, a, b) <= 1) return false;
        for (Around.Round r : cities) {
            boolean inside = Around.off(r, a) < r.r() && Around.off(r, b) < r.r();
            if (!inside && Around.off(r, a.lerp(b, Math.clamp(Around.nearest(r, a, b), 0, 1))) < r.r()) return false;
        }
        return true;
    }

    /** Looks at what can be seen from one spot only once it gets there. */
    private List<Vec3> search() {
        int n = spots.size();
        double[] cost = new double[n];
        int[] back = new int[n];
        boolean[] done = new boolean[n];
        java.util.Arrays.fill(cost, Double.MAX_VALUE);
        cost[0] = 0;
        back[0] = -1;
        Vec3 goal = spots.get(1);
        PriorityQueue<Step> open = new PriorityQueue<>((a, b) -> Double.compare(a.cost + a.guess, b.cost + b.guess));
        open.add(new Step(0, 0, 0));
        while (!open.isEmpty()) {
            int at = open.poll().node;
            if (done[at]) continue;
            done[at] = true;
            if (at == 1) {
                List<Vec3> way = new ArrayList<>();
                for (int i = 1; i >= 0; i = back[i]) way.add(spots.get(i));
                Collections.reverse(way);
                return way;
            }
            Vec3 a = spots.get(at);
            for (int i = 1; i < n; i++) {
                if (done[i]) continue;
                Vec3 b = spots.get(i);
                double c = cost[at] + a.distanceTo(b);
                if (c >= cost[i] || across.get(at) != i && !clear(a, b)) continue;
                cost[i] = c;
                back[i] = at;
                open.add(new Step(i, c, b.distanceTo(goal)));
            }
        }
        return null;
    }
}

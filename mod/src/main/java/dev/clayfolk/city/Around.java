package dev.clayfolk.city;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;

/**
 * The walls someone may meet on a long walk, and how to get past them without a
 * search: through the gates of their own city, around other cities, and through
 * the nearest gate of a long wall if it is one of their own. Nobody gets past a
 * long wall of others here. The server and every client work out the
 * same way from it, so nobody has to send it.
 */
public final class Around {
    static final Around NOTHING = new Around(List.of(), List.of());
    /** How far to the side of a long wall its gates are looked for, and how far before one a stranger stops. */
    static final double ASIDE = 96, SHORT = 4, END = 1.5;
    private static final int DEEP = 8;

    /** A wall around a city. With gates if they may go through it. */
    record Round(Outline line, List<Vec3> gates) {
        Round(double x, double z, double r, List<Vec3> gates) {
            this(Outline.circle(x, z, r), gates);
        }

        Vec3 middle() {
            return new Vec3(line.x(), 0, line.z());
        }
    }

    /** One stretch of a long wall. */
    record Stretch(double x0, double z0, double x1, double z1) {}

    /** A long wall. {@code own} if it is no wall of a rival. */
    record Line(List<Stretch> stretches, List<Vec3> gates, boolean own) {}

    /** Where to walk, and whether it ends early because there is no way on. */
    record Way(Route route, double straight, boolean stopped) {
        /** The place after this part of the time has passed. Those who had to stop wait there. */
        Vec3 at(double f) {
            return route.along(stopped && route.length() > 0 ? Math.min(1, f * straight / route.length()) : f);
        }

        boolean waiting(double f) {
            return stopped && f * straight >= route.length();
        }
    }

    private record Asked(double x0, double z0, double x1, double z1, boolean stops) {}

    final List<Round> rounds;
    final List<Line> lines;
    /** The ways of people who are out now. */
    private final Map<Asked, Way> known = new HashMap<>();

    /** Rounds everything to what fits in a packet, so that the server gets the same answers as its clients. */
    Around(List<Round> rounds, List<Line> lines) {
        this.rounds = rounds.stream().map(r -> new Round(new Outline((float) r.line.x(), (float) r.line.z(), r.line.r()), floats(r.gates))).toList();
        this.lines = lines.stream().map(l -> new Line(l.stretches.stream().map(s -> new Stretch((float) s.x0, (float) s.z0, (float) s.x1, (float) s.z1)).toList(), floats(l.gates), l.own)).toList();
    }

    private static List<Vec3> floats(List<Vec3> all) {
        return all.stream().map(v -> new Vec3((float) v.x, 0, (float) v.z)).toList();
    }

    boolean same(Around o) {
        return rounds.equals(o.rounds) && lines.equals(o.lines);
    }

    /**
     * The way between two places, or as far as the first long wall of others. If
     * {@code stops}, they do not go into other cities either. Heights are not known.
     */
    Way way(double x0, double z0, double x1, double z1, boolean stops) {
        if (known.size() > 512) known.clear();
        return known.computeIfAbsent(new Asked(x0, z0, x1, z1, stops), k -> {
            Vec3 a = new Vec3(x0, 0, z0), b = new Vec3(x1, 0, z1);
            List<Vec3> out = new ArrayList<>(List.of(a));
            boolean through = go(a, b, stops, true, List.of(), 0, out);
            return new Way(new Route(out, true, true), a.distanceTo(b), !through);
        });
    }

    /** Adds the way from {@code a}, which is there already, to {@code b}. False if it ends before that. */
    private boolean go(Vec3 a, Vec3 b, boolean stops, boolean cities, List<Line> passed, int deep, List<Vec3> out) {
        double first = 2;
        Round round = null;
        Line line = null;
        Stretch at = null;
        if (deep < DEEP) {
            if (cities) for (Round r : rounds) {
                double t = meets(r, a, b, stops);
                if (t >= first) continue;
                first = t;
                round = r;
            }
            for (Line l : lines) {
                if (passed.contains(l) || l.gates.isEmpty() && l.own) continue;
                for (Stretch s : l.stretches) {
                    double t = crosses(s, a, b);
                    if (t >= first) continue;
                    first = t;
                    round = null;
                    line = l;
                    at = s;
                }
            }
        }
        if (round != null) return past(round, a, b, stops, passed, deep, out);
        if (line == null) return out.add(b);
        Vec3 hit = a.lerp(b, first);
        if (!line.own) {
            out.add(a.lerp(b, Math.max(0, first - SHORT / Math.max(SHORT, a.distanceTo(b)))));
            return false;
        }
        List<Line> now = new ArrayList<>(passed);
        now.add(line);
        Vec3 gate = null;
        for (Vec3 g : line.gates) if (g.distanceTo(hit) < (gate == null ? ASIDE : gate.distanceTo(hit))) gate = g;
        if (gate == null) return go(a, b, stops, cities, now, deep + 1, out);
        Vec3 along = new Vec3(at.x1 - at.x0, 0, at.z1 - at.z0).normalize(), over = new Vec3(-along.z, 0, along.x);
        if (over.dot(b.subtract(a)) < 0) over = over.scale(-1);
        if (!go(a, gate.subtract(over.scale(2)), stops, cities, now, deep + 1, out)) return false;
        Vec3 beyond = gate.add(over.scale(2));
        out.add(beyond);
        return go(beyond, b, stops, cities, now, deep + 1, out);
    }

    /** How far along someone comes to this wall, from 0 to 1, or 2 if it is not in the way. */
    private static double meets(Round r, Vec3 a, Vec3 b, boolean stops) {
        boolean in = r.line.in(a), to = r.line.in(b);
        if (in == to) return in || r.line.crossed(a, b) == null ? 2 : edge(r, a, b, -1);
        // Whoever starts or ends in a city of others is let through, or is only told to be there.
        if (r.gates.isEmpty()) return !in && stops ? edge(r, a, b, -1) : 2;
        return edge(r, a, b, in ? 1 : -1);
    }

    /** Where the line goes in, for -1, or comes out, for 1. */
    private static double edge(Round r, Vec3 a, Vec3 b, int side) {
        double[] all = r.line.crossed(a, b);
        return all == null ? side < 0 ? 0 : 1 : all[side < 0 ? 0 : 1];
    }

    static double crosses(Stretch s, Vec3 a, Vec3 b) {
        double dx = b.x - a.x, dz = b.z - a.z, ex = s.x1 - s.x0, ez = s.z1 - s.z0, det = dx * ez - dz * ex;
        if (Math.abs(det) < 1e-9) return 2;
        double t = ((s.x0 - a.x) * ez - (s.z0 - a.z) * ex) / det, u = ((s.x0 - a.x) * dz - (s.z0 - a.z) * dx) / det;
        // The last block of a wall sticks out past its line, and so do shoulders.
        double more = Math.max(0.02, END / Math.hypot(ex, ez));
        return t >= 0 && t <= 1 && u >= -more && u <= 1 + more ? t : 2;
    }

    private boolean past(Round r, Vec3 a, Vec3 b, boolean stops, List<Line> passed, int deep, List<Vec3> out) {
        boolean in = r.line.in(a), to = r.line.in(b);
        Vec3 middle = r.middle();
        if (in != to) {
            if (r.gates.isEmpty()) {
                out.add(a.lerp(b, Math.max(0, edge(r, a, b, -1) - SHORT / Math.max(SHORT, a.distanceTo(b)))));
                return false;
            }
            Vec3 gate = null;
            for (Vec3 g : r.gates) if (gate == null || a.distanceTo(g) + g.distanceTo(b) < a.distanceTo(gate) + gate.distanceTo(b)) gate = g;
            Vec3 way = gate.subtract(middle).normalize();
            Vec3 inner = gate.subtract(way.scale(2)), outer = beyond(r, gate);
            if (!go(a, in ? inner : outer, stops, true, passed, deep + 1, out)) return false;
            out.add(in ? outer : inner);
            return go(in ? outer : inner, b, stops, true, passed, deep + 1, out);
        }
        // Around the outside, whichever way is shorter.
        double from = angle(r, a.lerp(b, edge(r, a, b, -1))), to1 = angle(r, a.lerp(b, edge(r, a, b, 1)));
        List<Vec3> one = side(r, from, to1), other = side(r, to1, from).reversed();
        Vec3 last = a;
        for (Vec3 next : length(one) <= length(other) ? one : other) {
            // A long wall may begin right here.
            if (!go(last, next, stops, last == a, passed, deep + 1, out)) return false;
            last = next;
        }
        return go(last, b, stops, true, passed, deep + 1, out);
    }

    /** Just outside a gate, clear of the wall beside it. */
    static Vec3 beyond(Round r, Vec3 gate) {
        double way = angle(r, gate);
        return r.middle().add(new Vec3(Math.cos(way), 0, Math.sin(way)).scale(Math.max(r.line.at(way) + 1, gate.distanceTo(r.middle()) + 2)));
    }

    /** Along the outside from one angle on to another. */
    private static List<Vec3> side(Round r, double from, double to) {
        int n = r.line.corners();
        double step = Math.PI * 2 / n;
        if (to < from) to += Math.PI * 2;
        List<Vec3> out = new ArrayList<>(List.of(r.line.spot(from, 0.5)));
        for (int k = (int) Math.floor(from / step) + 1; k * step < to; k++) out.add(r.line.corner(k, 0.5));
        out.add(r.line.spot(to, 0.5));
        return out;
    }

    private static double length(List<Vec3> way) {
        double sum = 0;
        for (int i = 1; i < way.size(); i++) sum += way.get(i).distanceTo(way.get(i - 1));
        return sum;
    }

    private static double angle(Round r, Vec3 p) {
        return Outline.turn(p.x - r.line.x(), p.z - r.line.z());
    }

    void write(FriendlyByteBuf b) {
        b.writeVarInt(rounds.size());
        for (Round r : rounds) {
            b.writeFloat((float) r.line.x());
            b.writeFloat((float) r.line.z());
            b.writeByte(r.line.corners());
            for (float v : r.line.r()) b.writeFloat(v);
            write(b, r.gates);
        }
        b.writeVarInt(lines.size());
        for (Line l : lines) {
            b.writeBoolean(l.own);
            b.writeVarInt(l.stretches.size());
            for (Stretch s : l.stretches) for (double v : new double[] {s.x0, s.z0, s.x1, s.z1}) b.writeFloat((float) v);
            write(b, l.gates);
        }
    }

    static Around read(FriendlyByteBuf b) {
        List<Round> rounds = new ArrayList<>();
        for (int n = Math.min(b.readVarInt(), 256); n > 0; n--) rounds.add(new Round(outline(b), spots(b)));
        List<Line> lines = new ArrayList<>();
        for (int n = Math.min(b.readVarInt(), 256); n > 0; n--) {
            boolean own = b.readBoolean();
            List<Stretch> all = new ArrayList<>();
            for (int k = Math.min(b.readVarInt(), 1024); k > 0; k--) all.add(new Stretch(b.readFloat(), b.readFloat(), b.readFloat(), b.readFloat()));
            lines.add(new Line(all, spots(b), own));
        }
        return new Around(rounds, lines);
    }

    private static Outline outline(FriendlyByteBuf b) {
        double x = b.readFloat(), z = b.readFloat();
        double[] r = new double[Math.clamp(b.readUnsignedByte(), 3, Outline.FINE)];
        for (int i = 0; i < r.length; i++) r[i] = b.readFloat();
        return Outline.of(x, z, r);
    }

    private static void write(FriendlyByteBuf b, List<Vec3> spots) {
        b.writeVarInt(spots.size());
        for (Vec3 v : spots) {
            b.writeFloat((float) v.x);
            b.writeFloat((float) v.z);
        }
    }

    private static List<Vec3> spots(FriendlyByteBuf b) {
        List<Vec3> out = new ArrayList<>();
        for (int n = Math.min(b.readVarInt(), 1024); n > 0; n--) out.add(new Vec3(b.readFloat(), 0, b.readFloat()));
        return out;
    }
}

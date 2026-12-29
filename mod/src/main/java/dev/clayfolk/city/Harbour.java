package dev.clayfolk.city;

import dev.clayfolk.city.Scene.Act;
import dev.clayfolk.city.Scene.Carry;
import dev.clayfolk.city.Scene.Pose;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * What people know about their {@link Jetty}: where it is, and where each boat goes to fish. There is a boat on each
 * side of it that has open water, and nobody owns more than the one with their number.
 *
 * @param shore where people step onto it
 * @param turns the way it lies, as for buildings
 * @param water the height of the first block above the water
 * @param boats for each boat, the places it stops at, one after the other. One without any stays out of use.
 */
public record Harbour(Vec3 shore, int turns, int length, int water, List<List<Vec3>> boats) {
    /** How far out a boat lies, and how far to the side of the middle. */
    private static final double BERTH = 2.2, SIDE = 0.86;
    /** How far past the end a boat turns, and the farthest that it goes from there. */
    private static final double PAST = 1.2, FAR = 9, NEAR = 2.5;
    /** The top of the planks, the water and the bottom of a boat, above {@link #water}. */
    static final double DECK = 0.125, SURFACE = -0.11, FLOOR = 0.03;
    /** Ticks to row a block, degrees to turn in a tick, and ticks to get in or out. */
    private static final double ROW = 14, TURN = 3, BOARD = 14;
    /** Ticks for a block when they have to get home. */
    private static final double HASTE = 5;
    /** Ticks that make it worth stopping somewhere, and about how long a boat is out before it comes in again. */
    private static final int STOP = 200, TRIP = 3000;
    /** Places on the jetty itself. */
    static final int ANGLERS = 4;
    /** The most boats, and all who can be there at once. */
    static final int BOATS = 2, PLACES = BOATS + ANGLERS;

    /** Null if there is no jetty, or too little of it is left. */
    static Harbour of(Level level, Site s, int stage) {
        Site.Building b = Jetty.in(s);
        if (b == null || !b.finished() || b.gaps.size() * 10 > b.done) return null;
        Jetty j = Jetty.of(b.plan);
        Vec3 door = b.door().at();
        Harbour h = new Harbour(new Vec3(door.x, b.corner.getY() + (j.step() ? 1 : 0), door.z), b.turns, j.length(), b.corner.getY(), List.of());
        List<List<Vec3>> boats = new ArrayList<>();
        for (int k = 0; k < Math.clamp(stage, 0, BOATS); k++) boats.add(h.stops(level, k));
        return new Harbour(h.shore, h.turns, h.length, h.water, List.copyOf(boats));
    }

    /** {@code along} blocks from the shore and {@code side} to the right of the middle. */
    private Vec3 at(double along, double side, double up) {
        int[] o = Jetty.OUT[turns & 3];
        // The door is a bit away from the first plank.
        double a = along + 0.4;
        return new Vec3(shore.x + o[0] * a - o[1] * side, water + up, shore.z + o[1] * a + o[0] * side);
    }

    /** The way someone looks who looks out over the water. */
    public float facing() {
        int[] o = Jetty.OUT[turns & 3];
        return Lane.yaw(o[0], o[1]);
    }

    /** How high the water is. */
    public double surface() {
        return water + SURFACE;
    }

    private static int side(int boat) {
        return boat == 0 ? 1 : -1;
    }

    /** Where a boat lies when nobody is out in it. It points out to the water. */
    public Vec3 berth(int boat) {
        return at(BERTH, side(boat) * SIDE, SURFACE);
    }

    private Vec3 past(int boat) {
        return at(length + PAST, side(boat) * SIDE, SURFACE);
    }

    /** Whether there is somewhere to go with it. */
    public boolean used(int boat) {
        return !boats.get(boat).isEmpty();
    }

    // ---- Where to fish ----

    /** Up to two places on this boat's own side with nothing but open water on the way, so that boats never meet. */
    private List<Vec3> stops(Level level, int boat) {
        Vec3 from = past(boat);
        if (!clear(level, berth(boat), from)) return List.of();
        Vec3 first = null, second = null;
        double best = 0;
        List<Vec3> all = new ArrayList<>();
        for (int a = 0; a <= FAR; a++) {
            for (int k = 0; k <= FAR; k++) {
                Vec3 p = at(length + PAST + a, side(boat) * (SIDE + k), SURFACE);
                double off = p.distanceTo(from);
                if (off < NEAR || off > FAR || !clear(level, from, p)) continue;
                all.add(p);
                if (off <= best) continue;
                best = off;
                first = p;
            }
        }
        if (first == null) return List.of();
        best = NEAR;
        for (Vec3 p : all) {
            double off = Math.min(p.distanceTo(first), p.distanceTo(from));
            if (off <= best || !clear(level, first, p)) continue;
            best = off;
            second = p;
        }
        return second == null ? List.of(first) : List.of(first, second);
    }

    /** Whether a boat fits all the way. */
    private boolean clear(Level level, Vec3 a, Vec3 b) {
        int n = Math.max(1, (int) Math.ceil(a.distanceTo(b) * 2));
        for (int i = 0; i <= n; i++) {
            Vec3 p = a.lerp(b, (double) i / n);
            for (int k = 0; k < 4; k++) {
                int x = Mth.floor(p.x + (k % 2 == 0 ? -0.55 : 0.55)), z = Mth.floor(p.z + (k < 2 ? -0.55 : 0.55));
                // Its own jetty is beside it.
                if (!planks(x, z) && (!Ground.loaded(level, x, z) || !Jetty.open(level, x, water, z))) return false;
            }
        }
        return true;
    }

    private boolean planks(int x, int z) {
        int[] o = Jetty.OUT[turns & 3];
        double dx = x + 0.5 - shore.x, dz = z + 0.5 - shore.z, along = dx * o[0] + dz * o[1];
        return Math.abs(dz * o[0] - dx * o[1]) < 0.3 && along > 0 && along < length + 0.5;
    }

    // ---- Who goes there ----

    /** The boat that is this person's, counted from the first who fishes, or -1. */
    private int boat(int number) {
        return number >= 0 && number < boats.size() && used(number) ? number : -1;
    }

    /** The boat somebody is in, or -1. */
    public static int boat(Works w, Soldier s, Pose p) {
        return w.harbour() == null || p.act() != Act.ROW && p.act() != Act.CAST ? -1 : w.harbour().boat(w.duty(s) - Life.KEEPERS);
    }

    /** One of the few who fish for as long as they are free, or null. */
    static Pose fish(Scene c, Soldier s, Scene.Home home, Vec3 base, double passed, double all) {
        Harbour h = c.works().harbour();
        if (h == null) return null;
        int n = c.works().duty(s) - Life.KEEPERS, boat = h.boat(n), place = n - BOATS;
        if (boat < 0 && (place < 0 || place >= ANGLERS) || home.off(h.shore) > 40) return null;
        Vec3 spot = boat >= 0 ? h.at(BERTH, side(boat) * 0.3, DECK) : place < 2 ? h.at(h.length - 0.2, place == 0 ? -0.16 : 0.16, DECK) : h.at(h.length - 0.62, place == 2 ? -0.32 : 0.32, DECK);
        Walk way = c.walk(s, home, base, h.shore, h.shore), last = new Walk(h.shore, spot, null, null, 0);
        double pace = Scene.pace(s), stay = all - (Errand.ticks(way, pace) + Errand.ticks(last, pace)) * 2;
        Errand e = new Errand().go(way, false, pace, Carry.ROD).go(last, false, pace, Carry.ROD);
        if (boat < 0) {
            if (stay < STOP) return null;
            float face = place < 2 ? h.facing() : h.facing() + (place == 2 ? -90 : 90);
            e.stay(stay, spot, face, Act.ANGLE, Carry.ROD);
        } else {
            double out = stay - BOARD * 2;
            List<Vec3> stops = h.boats.get(boat);
            // Not so far if there is little time.
            if (out < h.least(boat, stops)) stops = List.of(h.past(boat).lerp(stops.getFirst(), 0.4));
            double least = h.least(boat, stops);
            if (out < least) return null;
            List<Leg> legs = h.legs(boat, stops);
            int trips = Math.clamp(Math.round(out / TRIP), 1, (int) (out / least));
            Vec3 in = h.berth(boat).add(0, FLOOR, 0);
            e.stay(BOARD, t -> step(spot, in, t / BOARD, h.facing())).stay(out, t -> h.sail(boat, legs, t % (out / trips), out / trips)).stay(BOARD, t -> step(in, spot, t / BOARD, h.facing()));
        }
        return e.go(last, true, pace, Carry.FISH).go(way, true, pace, Carry.FISH).at(passed);
    }

    private static Pose step(Vec3 a, Vec3 b, double f, float face) {
        Vec3 p = a.lerp(b, f);
        return new Pose(p.x, p.y + Math.sin(f * Math.PI) * 0.1, p.z, Act.CLIMB, Carry.ROD, face);
    }

    // ---- Out and back ----

    /** One way, and how the boat points on it. */
    private record Leg(Vec3 from, Vec3 to, float turn, float face, boolean stop) {
        double turning() {
            return Math.abs(Mth.wrapDegrees(face - turn)) / TURN;
        }

        double ticks() {
            return turning() + from.distanceTo(to) * ROW;
        }
    }

    private List<Leg> legs(int boat, List<Vec3> stops) {
        List<Vec3> way = new ArrayList<>(List.of(berth(boat), past(boat)));
        way.addAll(stops);
        way.add(past(boat));
        way.add(berth(boat));
        List<Leg> out = new ArrayList<>();
        float was = facing();
        for (int i = 1; i < way.size(); i++) {
            Vec3 a = way.get(i - 1), b = way.get(i);
            // The last bit is stern first, so that it is ready to go again.
            float face = i == 1 || i == way.size() - 1 ? facing() : Lane.yaw(b.x - a.x, b.z - a.z);
            out.add(new Leg(a, b, was, face, i > 1 && i < way.size() - 2));
            was = face;
        }
        return out;
    }

    /** The ticks it takes to go to all of these and fish for a bit at each. */
    private double least(int boat, List<Vec3> stops) {
        return legs(boat, stops).stream().mapToDouble(Leg::ticks).sum() + STOP * stops.size();
    }

    /** Someone who left the berth {@code into} ticks ago, and is back there after {@code all}. */
    private Pose sail(int boat, List<Leg> legs, double into, double all) {
        double rest = (all - legs.stream().mapToDouble(Leg::ticks).sum()) / legs.stream().filter(Leg::stop).count();
        for (Leg l : legs) {
            if (into < l.ticks()) {
                double turning = l.turning();
                if (into < turning) return afloat(l.from, Act.ROW, l.turn + Mth.wrapDegrees(l.face - l.turn) * (float) (into / turning));
                double f = (into - turning) / (l.ticks() - turning);
                // They pull away slowly, and let it glide at the end.
                return afloat(l.from.lerp(l.to, f * f * (3 - 2 * f)), Act.ROW, l.face);
            }
            into -= l.ticks();
            if (!l.stop) continue;
            if (into < rest) return afloat(l.to, Act.CAST, l.face);
            into -= rest;
        }
        return afloat(berth(boat), Act.ROW, facing());
    }

    private static Pose afloat(Vec3 p, Act act, float face) {
        return new Pose(p.x, p.y + FLOOR, p.z, act, act == Act.CAST ? Carry.ROD : Carry.NONE, face);
    }

    // ---- Home in a hurry ----

    /** Whether somebody keeps a boat or a place on the jetty, and so may be further from the fire than others. */
    static boolean keeps(Works w, Soldier s) {
        int n = w.harbour() == null ? -1 : w.duty(s) - Life.KEEPERS;
        return n >= 0 && n < PLACES;
    }

    /** The way to the shore for somebody who has to leave at once, or null if they are on land. */
    static Errand flee(Works w, Soldier s, Pose was) {
        Harbour h = w.harbour();
        if (h == null) return null;
        int[] o = Jetty.OUT[h.turns & 3];
        double dx = was.x() - h.shore.x, dz = was.z() - h.shore.z, along = dx * o[0] + dz * o[1] - 0.4, side = dz * o[0] - dx * o[1];
        int boat = boat(w, s, was);
        Errand e = new Errand();
        Vec3 at = new Vec3(was.x(), was.y(), was.z());
        if (boat >= 0) {
            Vec3 up = new Vec3(0, FLOOR, 0), berth = h.berth(boat).add(up), past = h.past(boat).add(up);
            float turn = was.face();
            if (along > h.length + PAST) {
                List<Vec3> stops = h.boats.get(boat);
                // Between two places only the way along that line is known to be open.
                if (stops.size() == 2 && off(at, stops.get(0), stops.get(1)) < off(at, past, stops.get(0))) {
                    Vec3 second = stops.get(1).add(up);
                    turn = hurry(e, at, second, turn, Lane.yaw(second.x - at.x, second.z - at.z));
                    at = second;
                }
                turn = hurry(e, at, past, turn, Lane.yaw(past.x - at.x, past.z - at.z));
                at = past;
            }
            hurry(e, at, berth, turn, h.facing());
            at = h.at(BERTH, side(boat) * 0.3, DECK);
            Vec3 deck = at;
            e.stay(BOARD / 2, t -> step(berth, deck, t * 2 / BOARD, h.facing()));
        } else if (along < 0 || along > h.length + 0.4 || Math.abs(side) > SIDE + 0.05) {
            return null;
        }
        Vec3 from = at;
        double all = Math.max(1, Math.hypot(from.x - h.shore.x, from.z - h.shore.z) * HASTE);
        return e.stay(all, t -> {
            Vec3 p = from.lerp(h.shore, t / all);
            return new Pose(p.x, t == 0 ? p.y : Double.NaN, p.z, Act.WALK, Carry.NONE);
        });
    }

    /** Rows there as fast as they can, and turns on the way. */
    private static float hurry(Errand e, Vec3 a, Vec3 b, float turn, float face) {
        double all = Math.max(1, a.distanceTo(b) * HASTE);
        float by = Mth.wrapDegrees(face - turn);
        e.stay(all, t -> {
            Vec3 p = a.lerp(b, t / all);
            return new Pose(p.x, p.y, p.z, Act.ROW, Carry.NONE, turn + by * (float) (t / all));
        });
        return face;
    }

    /** How far this is from the line between two places, seen from above. */
    private static double off(Vec3 p, Vec3 a, Vec3 b) {
        double dx = b.x - a.x, dz = b.z - a.z, f = Math.clamp(((p.x - a.x) * dx + (p.z - a.z) * dz) / Math.max(1e-6, dx * dx + dz * dz), 0, 1);
        return Math.hypot(a.x + dx * f - p.x, a.z + dz * f - p.z);
    }

    // ---- For clients ----

    static void write(FriendlyByteBuf b, Harbour h) {
        b.writeBoolean(h != null);
        if (h == null) return;
        Works.vec(b, h.shore);
        b.writeByte(h.turns);
        b.writeByte(h.length);
        b.writeVarInt(h.water);
        b.writeByte(h.boats.size());
        for (List<Vec3> stops : h.boats) {
            b.writeByte(stops.size());
            for (Vec3 v : stops) Works.vec(b, v);
        }
    }

    static Harbour read(FriendlyByteBuf b) {
        if (!b.readBoolean()) return null;
        Vec3 shore = Works.vec(b);
        int turns = b.readByte(), length = b.readByte(), water = b.readVarInt();
        List<List<Vec3>> boats = new ArrayList<>();
        for (int n = b.readByte(); n > 0; n--) {
            List<Vec3> stops = new ArrayList<>();
            for (int k = b.readByte(); k > 0; k--) stops.add(Works.vec(b));
            boats.add(stops);
        }
        return new Harbour(shore, turns, length, water, boats);
    }
}

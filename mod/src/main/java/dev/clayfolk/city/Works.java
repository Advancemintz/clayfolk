package dev.clayfolk.city;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * What people need to know about their city to go about their day: where the store and the water are, where
 * guards stand, how much clay lies at each pit, and when it rains. It changes seldom.
 *
 * @param store in front of its door, or null, and {@code water} is where it can be reached from the shore, or null
 * @param posts beside each gate, looking out
 * @param heaps by the number of the pit, from 1 to {@link #HIGHEST}. Those with nothing are left out.
 * @param occasions days that are not like the others, today and soon
 * @param sights new things to look at, in the same way
 * @param harbour where they fish, or null
 * @param roster who keeps what: first the stalls, then the boats and the places on the jetty, and then the gates
 * @param wetFrom the last time that it began to rain, and {@code wetUntil} when it stopped, or {@link #WET} while it goes on
 * @param pit around the colossus, where those who make it stand
 */
public record Works(Vec3 store, Vec3 water, List<Streets.Nook> posts, Map<Integer, Integer> heaps, List<Occasion> occasions, List<Sight> sights, Harbour harbour, List<Roster.Duty> roster, long wetFrom, long wetUntil, List<Streets.Nook> pit) {
    public Works(Vec3 store, Vec3 water, List<Streets.Nook> posts, Map<Integer, Integer> heaps, List<Occasion> occasions, List<Sight> sights, long wetFrom, long wetUntil) {
        this(store, water, posts, heaps, occasions, sights, null, null, wetFrom, wetUntil, List.of());
    }

    static final Works NONE = new Works(null, null, List.of(), Map.of(), List.of(), List.of(), 0, 0);
    static final long WET = Long.MAX_VALUE;
    public static final int HIGHEST = 6;
    /** How often to look for water again, in ticks. */
    private static final int LOOK = 1200;

    /** What the server remembers for one city between looks. */
    static final class Memory {
        private long wetFrom, wetUntil, looked = Long.MIN_VALUE;
        private Vec3 water;
        private Harbour harbour;
        private final Roster roster = new Roster();

        void weather(boolean wet, long now) {
            if (wet == (wetUntil == WET)) return;
            if (wet) wetFrom = now;
            wetUntil = wet ? WET : now;
        }
    }

    static Works of(Level level, Site s, CoreView.City c, Brigade brigade, List<Scene.Home> homes, long clock) {
        Memory m = s.memory;
        long now = level.getGameTime();
        if (m.looked == Long.MIN_VALUE || Math.abs(now - m.looked) >= LOOK) {
            m.looked = now;
            m.water = shore(level, s, brigade.water(s, s.center));
            Site.Building jetty = Jetty.in(s);
            // Out of sight nobody can tell what became of it.
            if (jetty == null || Ground.loaded(level, jetty.corner.getX(), jetty.corner.getZ())) m.harbour = Harbour.of(level, s, c.stage());
        }
        Vec3 fire = Vec3.atBottomCenterOf(s.center), store = store(s);
        Map<Integer, Integer> heaps = new HashMap<>();
        for (CoreView.Holding h : c.holdings()) if (h.pile() > 0) heaps.put(h.index(), high(h.pile()));
        List<Streets.Nook> posts = s.ring() == null ? List.of() : posts(s.ring(), fire);
        Streets map = s.map(now);
        List<Streets.Stall> stalls = map.stalls(homes.getFirst().fire());
        List<Vec3> places = new ArrayList<>();
        for (int i = 0; i < Life.KEEPERS; i++) places.add(i < Math.min(Life.stalls(c.stage()), stalls.size()) ? stalls.get(i).seller() : null);
        // Also without a jetty, or the guards would move to other gates when there is one.
        places.addAll(java.util.Collections.nCopies(Harbour.PLACES, m.harbour == null ? null : m.harbour.shore()));
        for (Streets.Nook p : posts) places.add(map.blocked(p.at().x, p.at().z) ? null : p.at());
        List<Roster.Duty> roster = m.roster.of(c.soldiers(), homes, places, clock);
        return new Works(store, m.water, posts, heaps, List.copyOf(s.occasions), List.copyOf(s.sights), m.harbour, roster, m.wetFrom, m.wetUntil, Cradle.hands(s, c.pit()));
    }

    /** In front of the nearest store to the fire, or null. */
    static Vec3 store(Site s) {
        Vec3 fire = Vec3.atBottomCenterOf(s.center), store = null;
        for (Site.Building b : s.buildings) {
            if (!b.finished() || !b.plan.equals("store")) continue;
            Vec3 at = b.door().at();
            if (store == null || at.distanceToSqr(fire) < store.distanceToSqr(fire)) store = at;
        }
        return store;
    }

    /** Twice as much for each step. */
    static int high(long pieces) {
        return pieces <= 0 ? 0 : Math.min(HIGHEST, 65 - Long.numberOfLeadingZeros(pieces / 32));
    }

    private static Vec3 shore(Level level, Site s, Vec3 water) {
        if (water == null) return null;
        double dx = s.center.getX() + 0.5 - water.x, dz = s.center.getZ() + 0.5 - water.z, off = Math.hypot(dx, dz);
        if (off < Streets.YARD + 1) return null;
        double x = water.x + dx / off * 0.95, z = water.z + dz / off * 0.95;
        int y = Ground.top(level, (int) Math.floor(x), (int) Math.floor(z));
        return y == Ground.NONE || Math.abs(y - s.center.getY()) > 6 ? null : new Vec3(x, y, z);
    }

    /** Two on the inside of each gate that stands, a step from where people go through. */
    private static List<Streets.Nook> posts(Ring r, Vec3 middle) {
        List<Streets.Nook> out = new ArrayList<>();
        for (Ring.Gate g : r.gates()) {
            if (g.columns.stream().anyMatch(i -> i < r.from || i >= r.done)) continue;
            Vec3 a = Vec3.atBottomCenterOf(r.columns.get(g.columns.getFirst()).pos()), b = Vec3.atBottomCenterOf(r.columns.get(g.columns.getLast()).pos()), at = a.lerp(b, 0.5);
            double dx = at.x - middle.x, dz = at.z - middle.z, off = Math.max(1e-6, Math.hypot(dx, dz)), side = 0.75 + a.distanceTo(b) / 2;
            dx /= off;
            dz /= off;
            for (int k = -1; k <= 1; k += 2) out.add(new Streets.Nook(new Vec3(at.x - dx * 1.3 - dz * side * k, at.y, at.z - dz * 1.3 + dx * side * k), Lane.yaw(dx, dz)));
        }
        return out;
    }

    /** Where the clay from a pit is put down: beside the end of the path. */
    public static Vec3 heap(Route r) {
        Vec3 end = r.end();
        for (int i = r.points().size() - 2; i >= 0; i--) {
            Vec3 p = r.points().get(i);
            double dx = end.x - p.x, dz = end.z - p.z, len = Math.hypot(dx, dz);
            if (len > 0.5) return new Vec3(end.x - dz / len * 0.9, end.y, end.z + dx / len * 0.9);
        }
        return end;
    }

    /** What this person keeps while they are free, as a place in {@link #roster}, or -1. */
    int duty(Soldier s) {
        return Roster.duty(roster, s);
    }

    /** The same without a list, for tests. */
    Works byNumber() {
        return new Works(store, water, posts, heaps, occasions, sights, harbour, null, wetFrom, wetUntil, pit);
    }

    void write(FriendlyByteBuf b) {
        for (Vec3 v : new Vec3[] {store, water}) {
            b.writeBoolean(v != null);
            if (v != null) vec(b, v);
        }
        nooks(b, posts);
        b.writeByte(heaps.size());
        // In order, or the same would not always look the same.
        new java.util.TreeMap<>(heaps).forEach((i, h) -> {
            b.writeVarInt(i);
            b.writeByte(h);
        });
        Occasion.write(b, occasions);
        Sight.write(b, sights);
        Harbour.write(b, harbour);
        Roster.write(b, roster);
        b.writeLong(wetFrom);
        b.writeLong(wetUntil);
        nooks(b, pit);
    }

    private static void nooks(FriendlyByteBuf b, List<Streets.Nook> all) {
        b.writeByte(Math.min(all.size(), 100));
        for (Streets.Nook n : all.subList(0, Math.min(all.size(), 100))) {
            vec(b, n.at());
            b.writeFloat(n.face());
        }
    }

    private static List<Streets.Nook> nooks(FriendlyByteBuf b) {
        List<Streets.Nook> out = new ArrayList<>();
        for (int n = b.readByte(); n > 0; n--) out.add(new Streets.Nook(vec(b), b.readFloat()));
        return out;
    }

    static Works read(FriendlyByteBuf b) {
        Vec3 store = b.readBoolean() ? vec(b) : null, water = b.readBoolean() ? vec(b) : null;
        List<Streets.Nook> posts = nooks(b);
        Map<Integer, Integer> heaps = new HashMap<>();
        for (int n = b.readByte(); n > 0; n--) heaps.put(b.readVarInt(), (int) b.readByte());
        return new Works(store, water, posts, heaps, Occasion.read(b), Sight.read(b), Harbour.read(b), Roster.read(b), b.readLong(), b.readLong(), nooks(b));
    }

    // Exact, as everyone finds their way from these and has to end up on the same one.
    static void vec(FriendlyByteBuf b, Vec3 v) {
        b.writeDouble(v.x);
        b.writeDouble(v.y);
        b.writeDouble(v.z);
    }

    static Vec3 vec(FriendlyByteBuf b) {
        return new Vec3(b.readDouble(), b.readDouble(), b.readDouble());
    }
}

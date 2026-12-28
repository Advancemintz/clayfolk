package dev.clayfolk.city;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * One person's way from their place by a fire to somewhere else, and back: out
 * of the yard, along a lane that others use too, and up to where they want to be.
 */
final class Walk {
    /** Ticks to turn before they set off. */
    static final int TURN = 8;

    private final Vec3 home, there;
    private final BlockFire fire;
    private final Lane lane;
    private final double from, to, aside, out, in;

    /** The middle of the yard they set out from, which nobody walks through. */
    private record BlockFire(double x, double z) {}

    /** {@code lane} may be null, and then they go straight. {@code around} is the fire they set out from, or null. */
    Walk(Vec3 home, Vec3 there, Vec3 around, Lane lane, double aside) {
        this.home = home;
        this.there = there;
        this.lane = lane;
        this.aside = aside;
        fire = around == null ? null : new BlockFire(around.x, around.z);
        if (lane == null) {
            from = to = 0;
            out = first(there);
            in = 0;
            return;
        }
        double a = fire == null ? 0 : lane.leaves(fire.x, fire.z, Streets.NEAR), b = lane.enters(there.x, there.z, 0.7);
        // Not across the corner of a house.
        if (b < lane.length() && !lane.clear(lane.spot(b, 0, false), there)) b = lane.length();
        from = a;
        to = Math.max(a, b);
        out = first(lane.spot(from, 0, false));
        in = flat(lane.spot(to, 0, false), there);
    }

    private static double flat(Vec3 a, Vec3 b) {
        return Math.hypot(a.x - b.x, a.z - b.z);
    }

    double length() {
        return out + to - from + in;
    }

    /** The place {@code d} blocks from home. Those on the way back keep to the other side. */
    Vec3 at(double d, boolean back) {
        if (lane == null) return d >= out ? there : first(there, out < 1e-9 ? 1 : d / out);
        double along = to - from, rest = d - out - along;
        // Into the lane and out of it bit by bit.
        if (d < out) return first(lane.spot(from, 0, false), out < 1e-9 ? 1 : d / out);
        if (rest >= 0) return in < 1e-9 || rest >= in ? there : lane.spot(to, 0, false).lerp(there, rest / in);
        double s = d - out, ease = Math.min(1, Math.min(s, along - s) / 1.2);
        return lane.spot(from + s, aside * ease * ease * (3 - 2 * ease), back);
    }

    /** Which way they face to go on from there. */
    float face(double d, boolean back) {
        double all = length(), a = Math.clamp(back ? d - 0.3 : d, 0, Math.max(0, all - 0.3));
        Vec3 p = at(a, back), q = at(Math.min(all, a + 0.3), back);
        return back ? Lane.yaw(p.x - q.x, p.z - q.z) : Lane.yaw(q.x - p.x, q.z - p.z);
    }

    // ---- Around the fire ----

    private double first(Vec3 to) {
        if (fire == null) return flat(home, to);
        double r0 = Math.hypot(home.x - fire.x, home.z - fire.z), r1 = Math.hypot(to.x - fire.x, to.z - fire.z);
        return Math.hypot(r1 - r0, turn(to) * (r0 + r1) / 2);
    }

    private double turn(Vec3 to) {
        double t = Math.atan2(to.z - fire.z, to.x - fire.x) - Math.atan2(home.z - fire.z, home.x - fire.x);
        return t > Math.PI ? t - Math.PI * 2 : t < -Math.PI ? t + Math.PI * 2 : t;
    }

    private Vec3 first(Vec3 to, double f) {
        if (fire == null) return home.lerp(to, f);
        double r = Mth.lerp(f, Math.hypot(home.x - fire.x, home.z - fire.z), Math.hypot(to.x - fire.x, to.z - fire.z));
        double a = Math.atan2(home.z - fire.z, home.x - fire.x) + turn(to) * f;
        return new Vec3(fire.x + Math.cos(a) * r, Mth.lerp(f, home.y, to.y), fire.z + Math.sin(a) * r);
    }
}

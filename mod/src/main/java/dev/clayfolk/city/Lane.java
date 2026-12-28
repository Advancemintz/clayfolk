package dev.clayfolk.city;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** A way through a city that many share, with room to walk on the right and let others pass. */
final class Lane {
    /** How far to the right the furthest go. */
    static final double ASIDE = 0.36;

    private final double[] x, y, z, at, sideX, sideZ, right, left;

    /** Rounds off the corners {@code soft} times, unless that leads into a house. */
    Lane(Streets map, List<Vec3> way, int soft) {
        List<Vec3> p = way;
        for (int k = 0; k < soft; k++) {
            List<Vec3> next = new ArrayList<>(p);
            for (int i = 1; i < p.size() - 1; i++) {
                Vec3 v = p.get(i - 1).add(p.get(i + 1)).scale(0.25).add(p.get(i).scale(0.5));
                if (!map.blocked(v.x, v.z)) next.set(i, v);
            }
            p = next;
        }
        int n = p.size();
        x = new double[n];
        y = new double[n];
        z = new double[n];
        at = new double[n];
        sideX = new double[n];
        sideZ = new double[n];
        right = new double[n];
        left = new double[n];
        for (int i = 0; i < n; i++) {
            Vec3 v = p.get(i), a = p.get(Math.max(0, i - 1)), b = p.get(Math.min(n - 1, i + 1));
            x[i] = v.x;
            y[i] = v.y;
            z[i] = v.z;
            if (i > 0) at[i] = at[i - 1] + Math.hypot(v.x - x[i - 1], v.z - z[i - 1]);
            double dx = b.x - a.x, dz = b.z - a.z, len = Math.hypot(dx, dz);
            if (len < 1e-9) continue;
            sideX[i] = -dz / len;
            sideZ[i] = dx / len;
            right[i] = room(map, i, 1);
            left[i] = room(map, i, -1);
        }
    }

    private double room(Streets map, int i, int side) {
        double most = ASIDE + 0.12;
        return map.blocked(x[i] + sideX[i] * side * most, z[i] + sideZ[i] * side * most) ? 0 : 1;
    }

    /** The way someone faces who walks like this. */
    static float yaw(double dx, double dz) {
        return (float) Math.toDegrees(Math.atan2(-dx, dz));
    }

    double length() {
        return at[at.length - 1];
    }

    /** The first place along it that is at least so far from there, or half of it if there is none. */
    double leaves(double px, double pz, double off) {
        for (int i = 0; i < x.length; i++) if (Math.hypot(x[i] - px, z[i] - pz) >= off) return Math.min(at[i], length() / 2);
        return length() / 2;
    }

    /** The same from the other end. */
    double enters(double px, double pz, double off) {
        for (int i = x.length - 1; i >= 0; i--) if (Math.hypot(x[i] - px, z[i] - pz) >= off) return Math.max(at[i], length() / 2);
        return length() / 2;
    }

    /** The place so many blocks along it, {@code aside} to the right of those who go this way, or of those who come back. */
    Vec3 spot(double d, double aside, boolean back) {
        int lo = 0, hi = at.length - 1;
        while (hi - lo > 1) {
            int mid = lo + hi >>> 1;
            if (at[mid] <= d) lo = mid;
            else hi = mid;
        }
        double f = at[hi] == at[lo] ? 0 : Math.clamp((d - at[lo]) / (at[hi] - at[lo]), 0, 1);
        double[] room = back ? left : right;
        double off = (back ? -aside : aside) * Mth.lerp(f, room[lo], room[hi]);
        return new Vec3(Mth.lerp(f, x[lo], x[hi]) + off * Mth.lerp(f, sideX[lo], sideX[hi]), Mth.lerp(f, y[lo], y[hi]), Mth.lerp(f, z[lo], z[hi]) + off * Mth.lerp(f, sideZ[lo], sideZ[hi]));
    }
}

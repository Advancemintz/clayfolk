package dev.clayfolk.city;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * Fires on the towers of cities that were warned of an army, and all along the
 * long walls that carried the warning. Only flames and smoke, so that nothing burns down.
 */
final class SignalFires {
    private static final int FAR = 160;

    private SignalFires() {}

    static void burn(ServerLevel level, Iterable<Site> sites, List<LongWall> walls, Set<Integer> lit) {
        if (lit.isEmpty() || level.players().isEmpty()) return;
        List<Vec3> all = new ArrayList<>();
        for (Site s : sites) if (!s.ruin && lit.contains(s.city)) all.addAll(towers(s));
        for (LongWall w : walls) if (!w.left && lit.contains(w.owner()) && lit.contains(w.other())) all.addAll(posts(w));
        for (Vec3 v : all) for (ServerPlayer p : level.players()) {
            double d = Math.hypot(p.getX() - v.x, p.getZ() - v.z);
            if (d > FAR) continue;
            if (d < 48) level.sendParticles(p, ParticleTypes.FLAME, true, true, v.x, v.y + 0.1, v.z, 4, 0.12, 0.08, 0.12, 0.004);
            level.sendParticles(p, ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, true, true, v.x, v.y + 0.4, v.z, 0, 0, 1, 0, 0.09);
        }
    }

    /** The tops of the towers that stand in the last wall out. */
    static List<Vec3> towers(Site s) {
        Ring r = s.edge();
        List<Vec3> out = new ArrayList<>();
        if (r == null || r.tier < Wall.STONE) return out;
        for (int i = r.from; i < r.done; i++) if (r.columns.get(i).tower()) out.add(top(r.tier, r.columns.get(i)));
        return out;
    }

    /** Both ends of each leg that stands. */
    static List<Vec3> posts(LongWall w) {
        List<Vec3> out = new ArrayList<>();
        for (LongWall.Stretch s : w.stretches) {
            Vec3 a = Vec3.atBottomCenterOf(s.from), b = Vec3.atBottomCenterOf(s.to);
            double up = Wall.top(Wall.GREAT, new Wall.Column(s.from, 0)) - s.from.getY();
            if (out.isEmpty() || out.getLast().distanceTo(a.add(0, up, 0)) > 4) out.add(a.add(0, up, 0));
            out.add(b.add(0, up, 0));
        }
        return out;
    }

    private static Vec3 top(int tier, Wall.Column c) {
        return new Vec3(c.pos().getX() + 0.5, Wall.top(tier, c), c.pos().getZ() + 0.5);
    }
}

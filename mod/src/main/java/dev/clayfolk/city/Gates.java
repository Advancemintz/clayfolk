package dev.clayfolk.city;

import dev.clayfolk.folk.GolemMob;
import dev.clayfolk.folk.SoldierMob;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Opens city gates for the people who live there and shuts them again behind
 * them. Players are let in too, unless the city has turned against them. Only
 * looks while a player is near enough to see.
 */
final class Gates {
    private static final int EVERY = 5;
    private static final double SEEN = 64, NEAR = 2.6;

    private final Cities cities;

    Gates(Cities cities) {
        this.cities = cities;
    }

    void tick(ServerLevel level) {
        if (level.getGameTime() % EVERY != 0) return;
        for (Site s : cities.sites()) {
            if (s.ruin || s.edge() == null) continue;
            if (level.players().stream().noneMatch(p -> s.distanceTo(p.getX(), p.getZ()) < SEEN)) continue;
            tend(level, s, passers(level, s));
        }
    }

    /** Swings every gate to how it should be with these people about. */
    static void tend(ServerLevel level, Site s, List<Vec3> passers) {
        for (Ring r : s.walls()) {
            for (Ring.Gate g : r.gates()) {
                boolean open = g.columns.stream().map(i -> r.columns.get(i).pos()).anyMatch(p -> passers.stream()
                        .anyMatch(v -> Math.hypot(v.x - p.getX() - 0.5, v.z - p.getZ() - 0.5) < NEAR && Math.abs(v.y - p.getY()) < 4));
                if (g.open != null && g.open == open) continue;
                boolean all = true, any = false;
                for (int i : g.columns) {
                    BlockPos p = r.columns.get(i).pos();
                    // Not hung yet, or broken down.
                    if (!r.up(i) || !Ground.loaded(level, p.getX(), p.getZ()) || !Wall.isGate(level.getBlockState(p))) continue;
                    any = true;
                    all &= Wall.hang(level, r.tier, r.columns.get(i), r.hinge(i), open, s.folk(), s.faction);
                }
                if (!any) continue;
                if (all && g.open != null) {
                    level.playSound(null, r.columns.get(g.columns.getFirst()).pos(), open ? SoundEvents.FENCE_GATE_OPEN : SoundEvents.FENCE_GATE_CLOSE, SoundSource.BLOCKS, 0.3f, 1.6f);
                }
                if (all) g.open = open;
            }
        }
    }

    /** Where everyone is that a gate would open for. */
    private List<Vec3> passers(ServerLevel level, Site s) {
        List<Vec3> out = new ArrayList<>();
        CoreView.City c = cities.view().cities().get(s.city);
        double r = 0;
        for (Ring ring : s.walls()) r = Math.max(r, ring.radius);
        if (s.cart != null) out.add(s.cart);
        if (c != null) {
            Scene scene = cities.scene(s, c);
            for (Soldier it : c.soldiers()) {
                Scene.Pose p = scene.pose(it, cities.clock());
                if (p.act() != Scene.Act.HIDDEN && s.distanceTo(p.x(), p.z()) > 8 && s.fromCenter(p.x(), p.z()) < r + 12) out.add(new Vec3(p.x(), Double.isNaN(p.y()) ? s.center.getY() : p.y(), p.z()));
            }
        }
        // Envoys come to talk, so they are let in and out.
        for (Vec3 at : cities.envoys().keySet()) if (s.fromCenter(at.x, at.z) < r + 12) out.add(at);
        AABB all = new AABB(s.center).inflate(r + 12, 24, r + 12);
        for (SoldierMob m : level.getEntitiesOfClass(SoldierMob.class, all, m -> m.isAlive() && m.welcome(s.faction))) out.add(m.position());
        for (GolemMob m : level.getEntitiesOfClass(GolemMob.class, all, m -> m.isAlive() && m.welcome(s.faction))) out.add(m.position());
        for (ServerPlayer p : level.players()) if (!p.isSpectator() && welcome(c == null ? null : c.relations().get(p.getStringUUID()))) out.add(p.position());
        return out;
    }

    /** Whether the guards let a player in. Strangers may come and look. */
    static boolean welcome(CoreView.Relation r) {
        return r == null || !r.is("kill") && !r.is("drive_off") && r.trust() > -10;
    }
}

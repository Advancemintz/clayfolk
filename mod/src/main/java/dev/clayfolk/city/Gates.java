package dev.clayfolk.city;

import dev.clayfolk.folk.Found;
import dev.clayfolk.folk.GolemMob;
import dev.clayfolk.folk.SoldierMob;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntPredicate;
import java.util.function.IntUnaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Opens city gates for the people who live there and shuts them again behind
 * them, and the same for long walls. Players are let in too, unless the city has turned against them. At
 * night a city lets in only friends, but always lets everyone out. Only looks while a player is near enough to see.
 */
final class Gates {
    private static final int EVERY = 5;
    private static final double SEEN = 64, NEAR = 2.6;
    /** Trust from which the guards know someone well enough to open at night. */
    static final int KNOWN = 10;

    /**
     * Nanoseconds to find out where people are. The first time a town is seen all their ways have to be found, and a
     * city remembers those, so what is not done now goes on the next time. Until then gates stay as they are.
     */
    private static final long MOST = 6_000_000;

    private final Cities cities;
    private long until;
    private boolean late;

    Gates(Cities cities) {
        this.cities = cities;
    }

    void tick(ServerLevel level) {
        if (level.getGameTime() % EVERY != 0) return;
        Map<Site, List<Vec3>> walking = new HashMap<>();
        Set<Vec3> envoys = cities.envoys().keySet();
        until = System.nanoTime() + MOST;
        late = false;
        for (Site s : cities.sites()) {
            if (s.ruin || s.edge() == null) continue;
            if (level.players().stream().noneMatch(p -> s.distanceTo(p.getX(), p.getZ()) < SEEN)) continue;
            List<Vec3> passers = passers(level, s, walking, envoys);
            if (late) return;
            tend(level, s, passers);
        }
        for (LongWall w : cities.longWalls()) {
            if (w.left || w.faction < 0) continue;
            for (LongWall.Stretch s : w.stretches) {
                for (Ring.Gate g : s.gates) {
                    BlockPos p = s.columns.get(g.columns.getFirst()).pos();
                    if (level.players().stream().noneMatch(x -> Math.hypot(x.getX() - p.getX(), x.getZ() - p.getZ()) < SEEN)) continue;
                    List<Vec3> travellers = travellers(level, w, p, walking, envoys);
                    if (late) return;
                    swing(level, Wall.GREAT, g, s.columns, s.hinges::get, i -> true, Faction.of(w.faction), w.faction, travellers);
                }
            }
        }
    }

    /** Swings every gate to how it should be with these people about. */
    static void tend(ServerLevel level, Site s, List<Vec3> passers) {
        for (Ring r : s.walls()) {
            for (Ring.Gate g : r.gates()) swing(level, r.tier, g, r.columns, r::hinge, r::up, s.folk(), s.faction, passers);
        }
    }

    private static void swing(ServerLevel level, int tier, Ring.Gate g, List<Wall.Column> columns, IntUnaryOperator hinge, IntPredicate up, Faction folk, int owner, List<Vec3> passers) {
        boolean open = g.columns.stream().map(i -> columns.get(i).pos()).anyMatch(p -> passers.stream()
                .anyMatch(v -> Math.hypot(v.x - p.getX() - 0.5, v.z - p.getZ() - 0.5) < NEAR && Math.abs(v.y - p.getY()) < 4));
        if (g.open != null && g.open == open) return;
        boolean all = true, any = false;
        for (int i : g.columns) {
            BlockPos p = columns.get(i).pos();
            // Not hung yet, or broken down.
            if (!up.test(i) || !Ground.loaded(level, p.getX(), p.getZ()) || !Wall.isGate(level.getBlockState(p))) continue;
            any = true;
            all &= Wall.hang(level, tier, columns.get(i), hinge.applyAsInt(i), open, folk, owner);
        }
        if (!any) return;
        if (all && g.open != null) {
            level.playSound(null, columns.get(g.columns.getFirst()).pos(), open ? SoundEvents.FENCE_GATE_OPEN : SoundEvents.FENCE_GATE_CLOSE, SoundSource.BLOCKS, 0.3f, 1.6f);
        }
        if (all) g.open = open;
    }

    /** Where everyone of a city is who can be seen outdoors. */
    private List<Vec3> walking(Site s, Map<Site, List<Vec3>> known) {
        return known.computeIfAbsent(s, k -> {
            List<Vec3> out = new ArrayList<>();
            CoreView.City c = cities.view().cities().get(s.city);
            if (c == null) return out;
            Scene scene = cities.scene(s, c);
            for (Soldier it : c.soldiers()) {
                if (late |= System.nanoTime() > until) return out;
                Scene.Pose p = scene.pose(it, cities.clock());
                if (p.act() != Scene.Act.HIDDEN && p.act() != Scene.Act.PATROL) out.add(new Vec3(p.x(), p.y(), p.z()));
            }
            return out;
        });
    }

    /**
     * Where everyone is that a long wall's gate would open for: envoys, and
     * those who stand together with the city that built it.
     */
    private List<Vec3> travellers(ServerLevel level, LongWall w, BlockPos gate, Map<Site, List<Vec3>> known, Set<Vec3> envoys) {
        List<Vec3> out = new ArrayList<>(envoys);
        for (Site s : cities.sites()) {
            if (s.ruin || !cities.friends(s.city, w.owner())) continue;
            for (Vec3 v : walking(s, known)) if (Math.abs(v.x - gate.getX()) < 8 && Math.abs(v.z - gate.getZ()) < 8) out.add(Double.isNaN(v.y) ? new Vec3(v.x, gate.getY(), v.z) : v);
        }
        AABB near = new AABB(gate).inflate(8);
        for (SoldierMob m : level.getEntitiesOfClass(SoldierMob.class, near, m -> m.isAlive() && m.welcome(w.faction))) out.add(m.position());
        for (GolemMob m : level.getEntitiesOfClass(GolemMob.class, near, m -> m.isAlive() && m.welcome(w.faction))) out.add(m.position());
        CoreView.City c = cities.view().cities().get((int) (long) w.line.getFirst());
        for (ServerPlayer p : level.players()) if (!p.isSpectator() && welcome(c == null ? null : c.relations().get(p.getStringUUID()))) out.add(p.position());
        return out;
    }

    /** Where everyone is that a gate would open for. */
    private List<Vec3> passers(ServerLevel level, Site s, Map<Site, List<Vec3>> known, Set<Vec3> envoys) {
        List<Vec3> out = new ArrayList<>();
        CoreView.City c = cities.view().cities().get(s.city);
        boolean night = cities.night();
        double r = 0;
        for (Ring ring : s.walls()) r = Math.max(r, ring.radius);
        if (s.cart != null) out.add(s.cart);
        for (Vec3 v : walking(s, known)) {
            if (s.distanceTo(v.x, v.z) > 8 && s.fromCenter(v.x, v.z) < r + 12) out.add(new Vec3(v.x, Double.isNaN(v.y) ? s.center.getY() : v.y, v.z));
        }
        // Friends come past on their way to work.
        for (Site o : cities.sites()) {
            if (o == s || o.ruin || !cities.friends(o.city, s.city) || o.distanceTo(s.center.getX(), s.center.getZ()) > 500) continue;
            for (Vec3 v : walking(o, known)) if (s.fromCenter(v.x, v.z) < r + 12) out.add(new Vec3(v.x, Double.isNaN(v.y) ? s.center.getY() : v.y, v.z));
        }
        // Envoys come to talk, so they are let in and out.
        for (Vec3 at : envoys) if (s.fromCenter(at.x, at.z) < r + 12) out.add(at);
        AABB all = new AABB(s.center).inflate(r + 12, 24, r + 12);
        for (SoldierMob m : level.getEntitiesOfClass(SoldierMob.class, all, m -> m.isAlive() && m.welcome(s.faction))) {
            if (!night || m.role != SoldierMob.Role.STRAY || within(s, m.getX(), m.getZ())) out.add(m.position());
        }
        for (GolemMob m : level.getEntitiesOfClass(GolemMob.class, all, m -> m.isAlive() && m.welcome(s.faction))) out.add(m.position());
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator()) continue;
            CoreView.Relation is = c == null ? null : c.relations().get(p.getStringUUID());
            if (welcome(is, night, within(s, p.getX(), p.getZ()))) {
                out.add(p.position());
                if (!Found.has(p, "gate") && atGate(s, p.position())) Found.mark(p, "gate");
            } else if (welcome(is) && level.getGameTime() % 40 == 0 && atGate(s, p.position())) p.sendOverlayMessage(Component.translatable("message.clayfolk.gate.night", s.name()));
        }
        return out;
    }

    /** Inside the last wall out. */
    private static boolean within(Site s, double x, double z) {
        return s.edge() != null && s.edge().inside(x, z);
    }

    private static boolean atGate(Site s, Vec3 v) {
        for (Ring r : s.walls()) for (Ring.Gate g : r.gates()) for (int i : g.columns) if (r.columns.get(i).pos().closerToCenterThan(v, 4)) return true;
        return false;
    }

    /** The same at any time of day. At night only friends get in, and whoever is in already may leave. */
    static boolean welcome(CoreView.Relation r, boolean night, boolean inside) {
        return welcome(r) && (!night || inside || r != null && r.trust() >= KNOWN);
    }

    /** Whether the guards let a player in. Strangers may come and look. */
    static boolean welcome(CoreView.Relation r) {
        return r == null || !r.is("kill") && !r.is("drive_off") && r.trust() > -10;
    }
}

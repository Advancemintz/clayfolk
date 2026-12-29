package dev.clayfolk.folk;

import java.util.List;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** Who sits on a giant's shoulders: archers in a fight, and on a colossus also a friend of its city. */
public final class Shoulders {
    /** Archers further away than this do not get up. */
    private static final double NEAR = 8;

    private Shoulders() {}

    static int seats(GolemMob g) {
        return switch (g.kind()) {
            case GOLEM -> 2;
            case COLOSSUS -> 4;
            default -> 0;
        };
    }

    /** Where the one with this number sits, seen from between its feet. Left and right in turn. */
    static Vec3 seat(GolemMob g, int i, boolean player) {
        boolean big = g.kind() == GolemMob.Kind.COLOSSUS;
        double side = (i % 2 == 0 ? -1 : 1) * (big ? player ? 1.5 : 1.9 : 0.7), front = big && !player ? i < 2 ? 0.4 : -0.4 : 0;
        return new Vec3(side, big ? player ? 6.15 : 5.9 : 2.35, front).yRot(-g.yBodyRot * Mth.DEG_TO_RAD);
    }

    static boolean room(GolemMob g, Entity e) {
        boolean fits = e instanceof SoldierMob || e instanceof Player && g.kind() == GolemMob.Kind.COLOSSUS && player(g) == null;
        return fits && g.isAlive() && g.getPassengers().size() < seats(g);
    }

    /** The player it carries, or null. */
    static Player player(GolemMob g) {
        for (Entity e : g.getPassengers()) if (e instanceof Player p) return p;
        return null;
    }

    /** Archers among these climb up, if it fights and they are near. They get off again when it is over. */
    public static void board(GolemMob g, List<SoldierMob> men) {
        if (g == null || !g.isFighting()) return;
        for (SoldierMob m : men) {
            if (m.isAlive() && m.role == SoldierMob.Role.ARCHER && !m.isPassenger() && m.distanceTo(g) < NEAR && room(g, m)) m.startRiding(g, true, false);
        }
    }
}

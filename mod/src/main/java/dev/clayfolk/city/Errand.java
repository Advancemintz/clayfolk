package dev.clayfolk.city;

import dev.clayfolk.city.Scene.Act;
import dev.clayfolk.city.Scene.Carry;
import dev.clayfolk.city.Scene.Pose;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;

/** Several ways to walk one after the other, with something to do in between. Each begins where the last one ended. */
final class Errand {
    /** What someone does who has been there for {@code into} ticks. */
    interface Stay {
        Pose at(double into);
    }

    private record Leg(double ticks, Walk walk, boolean back, Carry carry, Stay stay) {}

    private final List<Leg> legs = new ArrayList<>();
    private double all;

    double ticks() {
        return all;
    }

    /** How long one way takes at so many ticks a block. */
    static double ticks(Walk w, double pace) {
        return Walk.TURN + w.length() * pace;
    }

    Errand go(Walk w, boolean back, double pace, Carry carry) {
        return add(new Leg(ticks(w, pace), w, back, carry, null));
    }

    Errand stay(double ticks, Stay what) {
        return add(new Leg(ticks, null, false, null, what));
    }

    /** They stand there and do one thing. */
    Errand stay(double ticks, Vec3 at, float face, Act act, Carry carry) {
        return stay(ticks, into -> new Pose(at.x, at.y, at.z, act, carry, face));
    }

    private Errand add(Leg l) {
        legs.add(l);
        all += l.ticks;
        return this;
    }

    /** {@code passed} ticks after they set out, or null if they are done. */
    Pose at(double passed) {
        for (Leg l : legs) {
            if (passed >= l.ticks) {
                passed -= l.ticks;
                continue;
            }
            return l.walk == null ? l.stay.at(passed) : walk(l.walk, l.back, passed, l.ticks, l.carry);
        }
        return null;
    }

    /** One way of {@code all} ticks, the first few of which they turn. */
    static Pose walk(Walk w, boolean back, double passed, double all, Carry carry) {
        double len = w.length(), start = back ? len : 0;
        if (passed < Walk.TURN) {
            Vec3 p = w.at(start, back);
            return new Pose(p.x, p.y, p.z, Act.IDLE, carry, w.face(start, back));
        }
        double d = (passed - Walk.TURN) / Math.max(1e-6, all - Walk.TURN) * len;
        Vec3 p = w.at(back ? len - d : d, back);
        return new Pose(p.x, p.y, p.z, Act.WALK, carry);
    }
}

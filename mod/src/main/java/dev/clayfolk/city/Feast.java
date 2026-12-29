package dev.clayfolk.city;

import dev.clayfolk.city.Scene.Act;
import dev.clayfolk.city.Scene.Carry;
import dev.clayfolk.city.Scene.Pose;
import java.util.List;
import net.minecraft.world.phys.Vec3;

/** How people spend an {@link Occasion}. */
final class Feast {
    /** Ticks one song takes, and one step to the side and back. The one has to be a multiple of the other. */
    static final int SONG = 500, STEP = 50;
    private static final double OUTING = 1200;

    private Feast() {}

    /** Everyone on their own patch by the fire, and with each song some dance who sat before. */
    static Pose dance(Soldier s, Scene.Home home, Vec3 base, Pose here, long now) {
        int song = (int) Math.floorDiv(now, SONG), h = s.hash(song + 3000) & 7;
        float fire = Scene.toFire(home, base);
        boolean torch = s.hash(23) % 4 == 0;
        if (h == 7) return new Pose(base.x, base.y, base.z, Act.IDLE, torch ? Carry.TORCH : Carry.NONE, here.face());
        if (h == 6) return new Pose(base.x, base.y, base.z, Act.SIT, Carry.NONE, fire);
        if (h > 3) return new Pose(base.x, base.y, base.z, Act.CHEER, torch ? Carry.TORCH : Carry.NONE, fire);
        // To the side and back, round the fire, and once around themselves in every other step.
        int into = (int) Math.floorMod(now, SONG), step = into / STEP;
        double off = Math.sin(Math.PI * 2 * into / STEP) * 0.09, a = Math.toRadians(fire);
        float spin = (step & 1) == 0 ? 0 : 360f * (into % STEP) / STEP;
        return new Pose(base.x + Math.cos(a) * off, base.y, base.z + Math.sin(a) * off, Act.DANCE, Carry.NONE, fire + spin);
    }

    /** They stand by the fire with their heads down, and some clear away what is left of the houses. */
    static Pose mourn(Scene c, Occasion o, Soldier s, Scene.Home home, Vec3 base, long now, long ready, long end) {
        double all = end - ready, passed = now - ready;
        int outings = Math.max(1, (int) Math.round(all / OUTING)), n = Math.min(outings - 1, (int) (passed * outings / all));
        double one = all / outings;
        int h = s.hash((int) (ready >> 4) + n * 77 + 4000);
        if ((h & 1) == 0 && !o.rubble().isEmpty()) {
            Vec3 at = o.rubble().get((h >> 8 & 255) % o.rubble().size());
            Pose p = clear(c, s, home, base, at, passed - n * one - (h >> 4 & 15) * 8, one - (h >> 4 & 15) * 8);
            if (p != null) return p;
        }
        return new Pose(base.x, base.y, base.z, (h & 6) == 0 ? Act.SIT : Act.MOURN, Carry.NONE, Scene.toFire(home, base));
    }

    /** Sweep, pick up, sweep again, and home with what can still be used. */
    private static Pose clear(Scene c, Soldier s, Scene.Home home, Vec3 base, Vec3 at, double into, double one) {
        if (home.off(at) > 40) return null;
        Vec3 spot = c.streets().beside(at, s.index());
        Walk w = c.walk(s, home, base, at, spot);
        float face = w.face(w.length(), false);
        return Life.visit(c, s, w, into, one, 200, Carry.BROOM, Carry.BRICK,
                t -> new Pose(spot.x, spot.y, spot.z, t % 90 < 60 ? Act.SWEEP : Act.LIFT, t % 90 < 60 ? Carry.BROOM : Carry.BRICK, face));
    }
}

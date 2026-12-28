package dev.clayfolk.city;

import com.mojang.math.Transformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** A stone or a bolt on its way. It only looks dangerous: whatever it does when it lands is up to whoever shot it. */
final class Shot {
    private final Display.BlockDisplay show;
    private final Vec3 from, to;
    private final double high;
    private final int ticks;
    private final Runnable lands;
    private int t;

    /** {@code high} is how far above a straight line it flies, and {@code size} how big it is along, up and across. */
    Shot(ServerLevel level, Block of, Vector3f size, Vec3 from, Vec3 to, double high, int ticks, Runnable lands) {
        this.from = from;
        this.to = to;
        this.high = high;
        this.ticks = ticks;
        this.lands = lands;
        show = Rig.display(level, of);
        Quaternionf round = new Quaternionf().rotationY((float) Math.atan2(from.z - to.z, to.x - from.x));
        show.setTransformation(new Transformation(round.transform(new Vector3f(size).mul(-0.5f)), round, size, null));
        show.setPosRotInterpolationDuration(1);
        show.setPos(from);
        level.addFreshEntity(show);
    }

    /** False once it has landed. */
    boolean tick() {
        double f = ++t / (double) ticks;
        if (f >= 1) {
            gone();
            lands.run();
            return false;
        }
        show.setPos(from.lerp(to, f).add(0, 4 * high * f * (1 - f), 0));
        return true;
    }

    void gone() {
        show.discard();
    }
}

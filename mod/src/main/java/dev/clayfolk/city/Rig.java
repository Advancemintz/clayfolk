package dev.clayfolk.city;

import com.mojang.math.Transformation;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Something big made of wood for a war: a horse to hide in, a ladder, a catapult, or a ballista on a tower. Never saved. */
final class Rig {
    /** One box: its size, its corner seen from the point it turns around, and whether it belongs to the part that swings. */
    private record Part(Display.BlockDisplay show, Vector3f corner, Vector3f size, boolean swings) {}

    /** Where the arm of a catapult turns. */
    private static final Vector3f AXLE = new Vector3f(0.1f, 0.42f, 0);

    private final List<Part> parts = new ArrayList<>();
    private final ServerLevel level;
    private final float yaw;
    /** How far the ladder leans, or the arm is up. */
    private float turn;
    Vec3 at;

    /** Faces along {@code to}. */
    private Rig(ServerLevel level, Vec3 at, Vec3 to) {
        this.level = level;
        this.at = at;
        yaw = (float) Math.atan2(-to.z, to.x);
    }

    // Boxes are given by their corner along, up and across from the middle of the feet, then their size, all in blocks.

    static Rig horse(ServerLevel level, Vec3 at, Vec3 to) {
        Rig r = new Rig(level, at, to);
        r.add(Blocks.OAK_PLANKS, -0.65, 0.55, -0.3, 1.3, 0.6, 0.6);
        for (int i = 0; i < 4; i++) {
            double x = i < 2 ? -0.6 : 0.42, z = i % 2 == 0 ? -0.28 : 0.1;
            r.add(Blocks.OAK_LOG, x, 0.2, z, 0.18, 0.4, 0.18);
            r.add(Blocks.DARK_OAK_PLANKS, x - 0.05, 0, i % 2 == 0 ? -0.42 : 0.32, 0.28, 0.28, 0.1);
        }
        r.add(Blocks.SPRUCE_PLANKS, -0.75, 0.14, -0.32, 1.5, 0.08, 0.64);
        r.add(Blocks.OAK_PLANKS, 0.4, 0.95, -0.15, 0.3, 0.75, 0.3);
        r.add(Blocks.OAK_PLANKS, 0.45, 1.45, -0.17, 0.65, 0.32, 0.34);
        r.add(Blocks.SPRUCE_LOG, 0.33, 1.1, -0.06, 0.1, 0.72, 0.12);
        r.add(Blocks.SPRUCE_LOG, -0.78, 0.55, -0.06, 0.13, 0.55, 0.12);
        return r;
    }

    /** A big wooden spoon on wheels. */
    static Rig catapult(ServerLevel level, Vec3 at, Vec3 to) {
        Rig r = new Rig(level, at, to);
        for (int side = -1; side <= 1; side += 2) {
            r.add(Blocks.SPRUCE_PLANKS, -0.7, 0.16, side * 0.28 - 0.05, 1.3, 0.13, 0.1);
            r.add(Blocks.SPRUCE_LOG, 0.05, 0.25, side * 0.28 - 0.05, 0.12, 0.55, 0.1);
            for (double x : new double[] {-0.62, 0.3}) r.add(Blocks.DARK_OAK_PLANKS, x, 0, side * 0.38 - 0.04, 0.26, 0.26, 0.08);
        }
        r.add(Blocks.SPRUCE_PLANKS, 0.45, 0.16, -0.3, 0.12, 0.12, 0.6);
        r.add(Blocks.SPRUCE_PLANKS, -0.7, 0.16, -0.3, 0.12, 0.12, 0.6);
        r.add(Blocks.SPRUCE_PLANKS, 0.06, 0.74, -0.3, 0.1, 0.1, 0.6);
        r.add(Blocks.HAY_BLOCK, 0.05, 0.62, -0.12, 0.12, 0.14, 0.24);
        r.swing(Blocks.OAK_PLANKS, -0.75, -0.04, -0.04, 0.85, 0.08, 0.08);
        r.swing(Blocks.OAK_PLANKS, -1.0, -0.05, -0.13, 0.27, 0.06, 0.26);
        for (double z : new double[] {-0.15, 0.1}) r.swing(Blocks.OAK_PLANKS, -1.0, 0, z, 0.27, 0.08, 0.05);
        r.pose(0);
        return r;
    }

    /** Lies on the ground until it is put up. */
    static Rig ladder(ServerLevel level, Vec3 at, Vec3 to, double high) {
        Rig r = new Rig(level, at, to);
        for (double z : new double[] {-0.17, 0.12}) r.swing(Blocks.SPRUCE_PLANKS, -0.03, 0, z, 0.06, high, 0.05);
        for (double y = 0.15; y < high; y += 0.22) r.swing(Blocks.OAK_PLANKS, -0.02, y, -0.16, 0.04, 0.04, 0.32);
        r.pose((float) (Math.PI / 2 - 0.04));
        return r;
    }

    /** A bow as big as a clay house, on a post. */
    static Rig ballista(ServerLevel level, Vec3 at, Vec3 to) {
        Rig r = new Rig(level, at, to);
        r.add(Blocks.SPRUCE_LOG, -0.06, 0, -0.06, 0.12, 0.28, 0.12);
        r.add(Blocks.SPRUCE_PLANKS, -0.3, 0.28, -0.05, 0.65, 0.07, 0.1);
        r.add(Blocks.OAK_PLANKS, 0.2, 0.3, -0.36, 0.06, 0.06, 0.72);
        r.add(Blocks.BONE_BLOCK, -0.12, 0.33, -0.3, 0.02, 0.02, 0.6);
        return r;
    }

    private void add(Block of, double x, double y, double z, double dx, double dy, double dz) {
        part(of, x, y, z, dx, dy, dz, false);
    }

    private void swing(Block of, double x, double y, double z, double dx, double dy, double dz) {
        part(of, x, y, z, dx, dy, dz, true);
    }

    private void part(Block of, double x, double y, double z, double dx, double dy, double dz, boolean swings) {
        Part p = new Part(display(level, of), new Vector3f((float) x, (float) y, (float) z), new Vector3f((float) dx, (float) dy, (float) dz), swings);
        p.show.setPosRotInterpolationDuration(3);
        p.show.setPos(at);
        place(p);
        if (level.addFreshEntity(p.show)) parts.add(p);
    }

    static Display.BlockDisplay display(ServerLevel level, Block of) {
        Display.BlockDisplay d = new Display.BlockDisplay(EntityTypes.BLOCK_DISPLAY, level) {
            @Override
            public boolean shouldBeSaved() {
                return false;
            }
        };
        d.setBlockState(of.defaultBlockState());
        return d;
    }

    private void place(Part p) {
        Quaternionf round = new Quaternionf().rotationY(yaw);
        // Only a catapult has parts of both kinds, and its arm turns around the axle.
        boolean arm = p.swings && parts.stream().anyMatch(o -> !o.swings);
        Vector3f from = arm ? round.transform(new Vector3f(AXLE)) : new Vector3f();
        if (p.swings) round.rotateZ(-turn);
        p.show.setTransformation(new Transformation(round.transform(new Vector3f(p.corner)).add(from), round, p.size, null));
    }

    /** Swings the arm up to that angle, or leans a ladder that far forward. */
    void lean(double angle, int ticks) {
        turn = (float) angle;
        for (Part p : parts) {
            if (!p.swings) continue;
            p.show.setTransformationInterpolationDelay(0);
            p.show.setTransformationInterpolationDuration(ticks);
            place(p);
        }
    }

    private void pose(float angle) {
        lean(angle, 0);
    }

    void move(Vec3 to) {
        // Up and down steps gently.
        put(new Vec3(to.x, at.y + Math.clamp(to.y - at.y, -0.08, 0.08), to.z));
    }

    void put(Vec3 to) {
        at = to;
        parts.forEach(p -> p.show.setPos(at));
    }

    void burst() {
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.OAK_PLANKS.defaultBlockState()), at.x, at.y + 0.6, at.z, 80, 0.5, 0.4, 0.5, 0.1);
        level.playSound(null, BlockPos.containing(at), SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.HOSTILE, 0.8f, 1);
        gone();
    }

    void gone() {
        parts.forEach(p -> p.show.discard());
        parts.clear();
    }

    boolean up() {
        return !parts.isEmpty();
    }
}

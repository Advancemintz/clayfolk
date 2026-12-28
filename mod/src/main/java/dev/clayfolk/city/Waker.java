package dev.clayfolk.city;

import com.mojang.math.Transformation;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * A lump of clay that has got up. It hops to the mine, is gone for a while, and hops back to the fire with
 * more clay on its head. At night it sits by the fire. Only a picture, as the core knows what it brings.
 */
final class Waker {
    /** Ticks for one round: there, down below, back, and a rest. */
    static final int THERE = 80, BELOW = 160, REST = 80, ROUND = 2 * THERE + BELOW + REST;
    private static final int STEP = 2, HOP = 16;

    private record Body(List<Display> parts, Display load) {}

    /** Where it is: how far from the fire to the mine, how high off the ground, and whether it has clay. */
    record Place(double way, double up, boolean below, boolean laden, boolean back) {}

    private final Map<Integer, Body> up = new HashMap<>();

    /** By the city's own clock. */
    static Place place(long now) {
        if (Math.floorMod(now, 24_000L) >= 12_000) return new Place(0, 0, false, false, false);
        long t = Math.floorMod(now, (long) ROUND);
        double hop = Math.abs(Math.sin(Math.PI * t / HOP)) * 0.22;
        if (t < THERE) return new Place(t / (double) THERE, hop, false, false, false);
        if (t < THERE + BELOW) return new Place(1, 0, true, false, false);
        if (t < 2 * THERE + BELOW) return new Place(1 - (t - THERE - BELOW) / (double) THERE, hop, false, true, true);
        return new Place(0, 0, false, false, false);
    }

    /** Often, for every city that is loaded. {@code mouth} may be null, and then it stays by the fire. */
    void show(ServerLevel level, Site s, CoreView.Lump lump, Vec3 mouth, Route route, long clock) {
        if (level.getGameTime() % STEP != 0) return;
        Body b = up.get(s.city);
        if (lump.until() == 0) {
            if (b != null) sleep(level, s.city);
            return;
        }
        if (b != null && b.parts.stream().anyMatch(Display::isRemoved)) {
            forget(s.city);
            b = null;
        }
        Vec3 fire = Vec3.atBottomCenterOf(s.center);
        Place p = mouth == null ? new Place(0, 0, false, false, false) : place(clock);
        // It keeps out of the fire itself.
        double far = mouth == null ? 1 : route == null ? fire.distanceTo(mouth) : route.length(), start = Math.min(0.5, 1.2 / Math.max(1, far)), f = start + (1 - start) * p.way;
        Vec3 at = mouth == null ? fire.add(1.2, 0, 0) : Mine.along(route, fire, mouth, f);
        Vec3 next = mouth == null ? at.add(1, 0, 0) : Mine.along(route, fire, mouth, Math.min(1, f + 0.08)), last = mouth == null ? at : Mine.along(route, fire, mouth, Math.max(0, f - 0.08));
        Vec3 dir = next.subtract(last);
        double y = p.below ? mouth.y - 0.9 : Ground.feet(level, at.x, at.z, at.y) + p.up;
        at = new Vec3(at.x, y, at.z);
        if (b == null) up.put(s.city, b = make(level, at));
        float yaw = (float) Math.toDegrees(Math.atan2(dir.z, dir.x)) - 90 + (p.back ? 180 : 0);
        for (Display d : b.parts) {
            d.setPos(at);
            d.setYRot(yaw);
        }
        b.load.setViewRange(p.laden ? 1 : 0);
    }

    private static Body make(ServerLevel level, Vec3 at) {
        List<Display> out = new ArrayList<>();
        part(level, out, at, Blocks.CLAY, -0.19, 0, -0.17, 0.38, 0.3, 0.34);
        part(level, out, at, Blocks.CLAY, -0.14, 0.3, -0.13, 0.28, 0.06, 0.26);
        // What it was fired with still glows, and looks like eyes.
        for (double x : new double[] {-0.11, 0.05}) part(level, out, at, Blocks.CONCRETE.pick(DyeColor.MAGENTA), x, 0.15, 0.165, 0.06, 0.07, 0.012).setBrightnessOverride(net.minecraft.util.Brightness.FULL_BRIGHT);
        part(level, out, at, Blocks.AMETHYST_CLUSTER, -0.2, 0.3, -0.26, 0.24, 0.24, 0.24).setBrightnessOverride(net.minecraft.util.Brightness.FULL_BRIGHT);
        for (double x : new double[] {-0.15, 0.05}) part(level, out, at, Blocks.CLAY, x, 0, 0.12, 0.1, 0.05, 0.12);
        Display load = part(level, out, at, Blocks.CLAY, -0.02, 0.36, -0.06, 0.16, 0.14, 0.16);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.CLAY.defaultBlockState()), at.x, at.y + 0.2, at.z, 30, 0.15, 0.1, 0.15, 0.05);
        level.playSound(null, BlockPos.containing(at), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 1, 0.8f);
        return new Body(out, load);
    }

    private static Display part(ServerLevel level, List<Display> out, Vec3 at, Block of, double x, double y, double z, double w, double h, double d) {
        Display.BlockDisplay b = Rig.display(level, of);
        b.setTransformation(new Transformation(new Vector3f((float) x, (float) y, (float) z), null, new Vector3f((float) w, (float) h, (float) d), null));
        b.setPosRotInterpolationDuration(STEP + 1);
        b.setPos(at);
        if (level.addFreshEntity(b)) out.add(b);
        return b;
    }

    private void sleep(ServerLevel level, int city) {
        Body b = up.get(city);
        if (!b.parts.isEmpty()) {
            Vec3 at = b.parts.getFirst().position();
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.CLAY.defaultBlockState()), at.x, at.y + 0.2, at.z, 50, 0.2, 0.15, 0.2, 0.05);
        }
        forget(city);
    }

    void forget(int city) {
        Body b = up.remove(city);
        if (b != null) b.parts.forEach(Display::discard);
    }

    void clear() {
        List.copyOf(up.keySet()).forEach(this::forget);
    }

    /** Where it is, or null if there is none to be seen. */
    Vec3 at(int city) {
        Body b = up.get(city);
        return b == null || b.parts.isEmpty() ? null : b.parts.getFirst().position();
    }
}

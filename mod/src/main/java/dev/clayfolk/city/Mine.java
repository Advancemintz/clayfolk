package dev.clayfolk.city;

import com.mojang.math.Transformation;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The mouth of each city's tiny mine, with their anvil and a heap of what they dig up next to it. No block
 * of the world is changed, and nothing here is saved, as the core knows how deep they are.
 */
final class Mine {
    /** Blocks from the mouth to the anvil. */
    static final double ANVIL = 0.75;
    /** Ticks until they look for a better way there, and time for that at once. */
    private static final int AGAIN = 400, SLICE_NANOS = 300_000;

    private static final class Mouth {
        final Vec3 at;
        final int look;
        final List<Display> parts;
        /** From the fire, around houses. Null until it is found. */
        Route way;
        private Route.Search search;
        private long looked = Long.MIN_VALUE;

        Mouth(Vec3 at, int look, List<Display> parts) {
            this.at = at;
            this.look = look;
            this.parts = parts;
        }
    }

    private final Map<Integer, Mouth> mouths = new HashMap<>();

    void show(ServerLevel level, Site s, CoreView.Dug dug) {
        Mouth m = mouths.get(s.city);
        if (m != null && (m.parts.stream().anyMatch(Display::isRemoved) || !level.getBlockState(BlockPos.containing(m.at)).isAir() || !level.getBlockState(BlockPos.containing(m.at.add(ANVIL, 0, 0))).isAir())) {
            forget(s.city); // unloaded, or something was built there
            m = null;
        }
        if (dug.depth() == 0) {
            if (m != null) forget(s.city); // they moved
            return;
        }
        int best = 0;
        for (int i = 0; i < 3; i++) if (dug.ore().get(i) > 0) best = i + 1;
        int look = best * 10 + dug.pick();
        if (m != null) find(level, s, m);
        if (m != null && m.look == look) return;
        Vec3 at = m != null ? m.at : Rack.place(level, s, Math.PI / 2, 4, p -> free(level, p.add(1, 0, 0)));
        if (at == null) return;
        forget(s.city);
        List<Display> parts = new ArrayList<>();
        block(level, parts, at, Blocks.CONCRETE.pick(net.minecraft.world.item.DyeColor.BLACK), -0.24, 0.005, -0.24, 0.48, 0.01, 0.48);
        // Timber around it, and a frame to climb down by.
        block(level, parts, at, Blocks.STRIPPED_SPRUCE_LOG, -0.3, 0, -0.3, 0.6, 0.05, 0.06);
        block(level, parts, at, Blocks.STRIPPED_SPRUCE_LOG, -0.3, 0, 0.24, 0.6, 0.05, 0.06);
        block(level, parts, at, Blocks.STRIPPED_SPRUCE_LOG, -0.3, 0, -0.24, 0.06, 0.05, 0.48);
        block(level, parts, at, Blocks.STRIPPED_SPRUCE_LOG, 0.24, 0, -0.24, 0.06, 0.05, 0.48);
        block(level, parts, at, Blocks.SPRUCE_LOG, -0.3, 0, -0.03, 0.06, 0.66, 0.06);
        block(level, parts, at, Blocks.SPRUCE_LOG, 0.24, 0, -0.03, 0.06, 0.66, 0.06);
        block(level, parts, at, Blocks.SPRUCE_LOG, -0.36, 0.62, -0.03, 0.72, 0.06, 0.06);
        block(level, parts, at, Blocks.IRON_CHAIN, -0.1, 0.1, -0.1, 0.2, 0.52, 0.2);
        if (dug.pick() > 0) block(level, parts, at, Blocks.ANVIL, ANVIL - 0.14, 0, -0.14, 0.28, 0.24, 0.28);
        if (best > 0) for (int i = 0; i < 3; i++) heap(level, parts, at, Fine.at(best), i);
        Mouth made = new Mouth(at, look, parts);
        if (m != null) {
            made.way = m.way;
            made.looked = m.looked;
        }
        mouths.put(s.city, made);
    }

    /** Looks for the way there now and then, as houses are built all the time. It is short, so this takes no time worth counting. */
    private static void find(ServerLevel level, Site s, Mouth m) {
        long now = level.getGameTime();
        if (m.search == null && (m.looked == Long.MIN_VALUE || now - m.looked >= AGAIN)) m.search = new Route.Search(level, s.center, (int) Math.floor(m.at.x), (int) Math.floor(m.at.z));
        if (m.search == null) return;
        Route found = m.search.look(SLICE_NANOS);
        if (found == null) return;
        m.way = found;
        m.looked = now;
        m.search = null;
    }

    /** A fraction of the way from the fire to the mouth. {@code way} ends next to it, and may be null. */
    static Vec3 along(Route way, Vec3 fire, Vec3 mouth, double f) {
        if (way == null || way.length() == 0) return fire.lerp(mouth, f);
        double gap = way.end().distanceTo(mouth), d = f * (way.length() + gap);
        return d <= way.length() ? way.along(d / way.length()) : way.end().lerp(mouth, (d - way.length()) / gap);
    }

    /** Null until it is known. */
    Route way(int city) {
        Mouth m = mouths.get(city);
        return m == null ? null : m.way;
    }

    /** Room for the anvil, on the same level. */
    private static boolean free(ServerLevel level, Vec3 at) {
        BlockPos p = BlockPos.containing(at);
        return level.getBlockState(p).isAir() && level.getBlockState(p.below()).isSolidRender();
    }

    private static void block(ServerLevel level, List<Display> parts, Vec3 at, Block of, double x, double y, double z, double w, double h, double d) {
        Display.BlockDisplay b = Rig.display(level, of);
        b.setTransformation(new Transformation(new Vector3f((float) x, (float) y, (float) z), null, new Vector3f((float) w, (float) h, (float) d), null));
        add(level, parts, b, at);
    }

    private static void heap(ServerLevel level, List<Display> parts, Vec3 at, Fine what, int n) {
        Display.ItemDisplay d = new Display.ItemDisplay(EntityTypes.ITEM_DISPLAY, level) {
            @Override
            public boolean shouldBeSaved() {
                return false;
            }
        };
        d.setItemStack(new ItemStack(what.ore));
        Quaternionf flat = new Quaternionf().rotationY(n * 2.1f).rotateX((float) Math.PI / 2);
        d.setTransformation(new Transformation(new Vector3f(-0.55f - n % 2 * 0.12f, 0.02f + n * 0.02f, (n - 1) * 0.14f), flat, new Vector3f(0.24f), null));
        add(level, parts, d, at);
    }

    private static void add(ServerLevel level, List<Display> parts, Display d, Vec3 at) {
        d.setPos(at);
        if (level.addFreshEntity(d)) parts.add(d);
    }

    void forget(int city) {
        Mouth m = mouths.remove(city);
        if (m != null) m.parts.forEach(Display::discard);
    }

    void clear() {
        List.copyOf(mouths.keySet()).forEach(this::forget);
    }

    /** Null if there is none to be seen. */
    Vec3 at(int city) {
        Mouth m = mouths.get(city);
        return m == null ? null : m.at;
    }
}

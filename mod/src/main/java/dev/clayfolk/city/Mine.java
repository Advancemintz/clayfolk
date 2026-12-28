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

    private record Mouth(Vec3 at, int look, List<Display> parts) {}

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
        mouths.put(s.city, new Mouth(at, look, parts));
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

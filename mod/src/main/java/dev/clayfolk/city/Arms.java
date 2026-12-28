package dev.clayfolk.city;

import com.mojang.math.Transformation;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** The weapons a city piles up by its fire while it gets ready for war. Nothing here is saved, as the core knows how many there are. */
final class Arms {
    private static final Item[] KINDS = {Items.STONE_SWORD, Items.BOW, Items.SHIELD, Items.STONE_SWORD, Items.ARROW, Items.STONE_AXE};
    private static final int MOST = 12;

    private record Pile(Vec3 at, List<Display> up) {}

    private final Map<Integer, Pile> piles = new HashMap<>();

    /** Makes a city's pile as big as it should be. */
    void show(ServerLevel level, Site s, CoreView.Campaign c) {
        int want = c == null ? 0 : 1 + c.armed() * (MOST - 1) / 100;
        Pile p = piles.get(s.city);
        // Their chunk was unloaded, or something was removed by a command.
        if (p != null && (want == 0 || p.up.stream().anyMatch(Display::isRemoved))) {
            forget(s.city);
            p = null;
        }
        if (want == 0) return;
        if (p == null) {
            Vec3 at = place(level, s);
            if (at == null) return;
            piles.put(s.city, p = new Pile(at, new ArrayList<>()));
        }
        while (p.up.size() > want) p.up.removeLast().discard();
        while (p.up.size() < want) if (!add(level, p)) return;
    }

    /** Flat ground a few steps from the fire with nothing on it, and not in a doorway. */
    private static Vec3 place(ServerLevel level, Site s) {
        for (int r = 2; r < 7; r++) {
            for (int i = 0; i < 12; i++) {
                double a = i * Math.PI / 6 + s.city;
                int x = (int) Math.floor(s.center.getX() + 0.5 + Math.cos(a) * r), z = (int) Math.floor(s.center.getZ() + 0.5 + Math.sin(a) * r), y = Ground.top(level, x, z);
                if (s.buildings.stream().anyMatch(b -> Math.hypot(b.doorX() - x - 0.5, b.doorZ() - z - 0.5) < 1.8)) continue;
                if (y != Ground.NONE && Math.abs(y - s.center.getY()) <= 1 && level.getBlockState(new net.minecraft.core.BlockPos(x, y, z)).isAir()) return new Vec3(x + 0.5, y, z + 0.5);
            }
        }
        return null;
    }

    private static boolean add(ServerLevel level, Pile p) {
        Display.ItemDisplay d = new Display.ItemDisplay(EntityTypes.ITEM_DISPLAY, level) {
            @Override
            public boolean shouldBeSaved() {
                return false;
            }
        };
        int i = p.up.size();
        // In a ring, all leaning on the middle like sheaves.
        float a = i * 2.4f, r = 0.1f + 0.018f * i;
        // Pictures of weapons lie on a slant, so this stands them up.
        float up = KINDS[i % KINDS.length] == Items.SHIELD ? 0 : (float) Math.PI / 4;
        d.setItemStack(new ItemStack(KINDS[i % KINDS.length]));
        Quaternionf turn = new Quaternionf().rotationY(-a).rotateZ(0.3f + up);
        d.setTransformation(new Transformation(new Vector3f((float) Math.cos(a) * r, 0.26f, (float) Math.sin(a) * r), turn, new Vector3f(0.45f), null));
        d.setPos(p.at);
        if (!level.addFreshEntity(d)) return false;
        p.up.add(d);
        return true;
    }

    void forget(int city) {
        Pile p = piles.remove(city);
        if (p != null) p.up.forEach(Display::discard);
    }

    void clear() {
        List.copyOf(piles.keySet()).forEach(this::forget);
    }

    /** Where a pile is, for tests. */
    Vec3 at(int city) {
        return piles.get(city).at;
    }

    int size(int city) {
        return piles.containsKey(city) ? piles.get(city).up.size() : 0;
    }
}

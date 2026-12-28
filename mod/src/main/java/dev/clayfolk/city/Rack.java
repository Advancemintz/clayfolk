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
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** The tools nobody is using, set out near each city's fire. Nothing here is saved, as the core knows how many there are. */
final class Rack {
    /** Shown of each kind. */
    private static final int MOST = 3;
    private static final int KINDS = Tool.values().length;

    private record Row(Vec3 at, Display[] up) {}

    private final Map<Integer, Row> rows = new HashMap<>();

    /** Sets out as many as there are, up to a few of each. */
    void show(ServerLevel level, Site s, CoreView.Kit kit) {
        Row r = rows.get(s.city);
        // Their chunk was unloaded, or a command removed something.
        if (r != null) for (int i = 0; i < r.up.length; i++) if (r.up[i] != null && r.up[i].isRemoved()) r.up[i] = null;
        if (r != null && !level.getBlockState(BlockPos.containing(r.at)).isAir()) {
            forget(s.city); // something was built there
            r = null;
        }
        if (r == null) {
            if (java.util.Arrays.stream(Tool.values()).allMatch(t -> kit.laidOut(t, 1).isEmpty())) return;
            Vec3 at = place(level, s, Math.PI, 2);
            if (at == null) return;
            rows.put(s.city, r = new Row(at, new Display[KINDS * MOST]));
        }
        for (Tool t : Tool.values()) {
            List<Fine> out = kit.laidOut(t, MOST);
            for (int i = 0; i < MOST; i++) {
                int n = t.ordinal() * MOST + i;
                boolean want = i < out.size();
                if (want && r.up[n] == null) r.up[n] = add(level, r.at, t, n);
                if (want && r.up[n] instanceof Display.ItemDisplay d && !d.getItemStack().is(out.get(i).item(t))) d.setItemStack(new ItemStack(out.get(i).item(t)));
                if (!want && r.up[n] != null) {
                    r.up[n].discard();
                    r.up[n] = null;
                }
            }
        }
    }

    /** Flat ground a few steps from the fire with nothing on it, and not in a doorway. */
    static Vec3 place(ServerLevel level, Site s, double turn, int from) {
        return place(level, s, turn, from, at -> true);
    }

    /** The same, away from whatever else is laid out, and only where {@code also} says so. */
    static Vec3 place(ServerLevel level, Site s, double turn, int from, java.util.function.Predicate<Vec3> also) {
        for (int d = from; d < from + 7; d++) {
            for (int i = 0; i < 12; i++) {
                double a = i * Math.PI / 6 + s.city + turn;
                int x = (int) Math.floor(s.center.getX() + 0.5 + Math.cos(a) * d), z = (int) Math.floor(s.center.getZ() + 0.5 + Math.sin(a) * d), y = Ground.top(level, x, z);
                if (s.buildings.stream().anyMatch(b -> Math.hypot(b.doorX() - x - 0.5, b.doorZ() - z - 0.5) < 1.8)) continue;
                if (y == Ground.NONE || Math.abs(y - s.center.getY()) > 1 || !level.getBlockState(new BlockPos(x, y, z)).isAir()) continue;
                Vec3 at = new Vec3(x + 0.5, y, z + 0.5);
                if (also.test(at) && level.getEntitiesOfClass(Display.class, new AABB(at, at).inflate(1.6, 0.5, 1.6)).isEmpty()) return at;
            }
        }
        return null;
    }

    private static Display add(ServerLevel level, Vec3 at, Tool t, int n) {
        Display.ItemDisplay d = new Display.ItemDisplay(EntityTypes.ITEM_DISPLAY, level) {
            @Override
            public boolean shouldBeSaved() {
                return false;
            }
        };
        d.setItemStack(new ItemStack(t.item));
        // A row for each kind. Pots stand, and the rest lie flat.
        float x = (n % MOST - 1) * 0.3f, z = (t.ordinal() - 1) * 0.3f;
        Quaternionf turn = t == Tool.POT ? new Quaternionf() : new Quaternionf().rotationX((float) Math.PI / 2);
        d.setTransformation(new Transformation(new Vector3f(x, t == Tool.POT ? 0.13f : 0.02f, z), turn, new Vector3f(t == Tool.POT ? 0.26f : 0.32f), null));
        d.setPos(at);
        return level.addFreshEntity(d) ? d : null;
    }

    void forget(int city) {
        Row r = rows.remove(city);
        if (r != null) for (Display d : r.up) if (d != null) d.discard();
    }

    void clear() {
        List.copyOf(new ArrayList<>(rows.keySet())).forEach(this::forget);
    }

    /** Where it is, for tests. Null if there is none. */
    Vec3 at(int city) {
        return rows.containsKey(city) ? rows.get(city).at : null;
    }
}

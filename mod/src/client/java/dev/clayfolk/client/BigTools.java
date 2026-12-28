package dev.clayfolk.client;

import com.mojang.math.Transformation;
import dev.clayfolk.city.Scene;
import dev.clayfolk.city.Soldier;
import dev.clayfolk.folk.SoldierMob;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Draws full-size tools on the heads of those who carry them. */
public final class BigTools {
    private static final int FIRST_ID = Integer.MIN_VALUE + 1000;
    /** How high their heads are. */
    private static final double TOP = 0.56;

    private record Key(int city, int kind) {}

    private static final class Shown {
        Display.ItemDisplay tool, lump;
        /** The way the blade points. */
        double way;
    }

    /** Someone who has hold of one, as they are shown. */
    record Hand(Soldier it, Scene.Crew crew, SoldierMob mob, Scene.Act act) {}

    private static final Map<Key, Shown> SHOWN = new HashMap<>();
    private static int nextId = FIRST_ID;

    private BigTools() {}

    static void clear() {
        SHOWN.clear();
    }

    /** Those being carried now, for tests. */
    public static List<Display.ItemDisplay> all() {
        return SHOWN.values().stream().map(s -> s.tool).toList();
    }

    static void tick(ClientLevel level, Map<Scene, List<Hand>> hands, java.util.function.ToLongFunction<Scene> now) {
        Set<Key> still = new HashSet<>();
        hands.forEach((scene, list) -> {
            for (Scene.Big big : scene.bigs()) {
                List<Hand> crew = list.stream().filter(h -> h.crew.kind() == big.kind()).sorted(java.util.Comparator.comparingInt(h -> h.crew.place())).toList();
                if (crew.isEmpty()) continue;
                Key key = new Key(scene.city(), big.kind());
                still.add(key);
                draw(level, SHOWN.computeIfAbsent(key, k -> new Shown()), big, crew, now.applyAsLong(scene));
            }
        });
        SHOWN.entrySet().removeIf(e -> {
            if (still.contains(e.getKey())) return false;
            for (Display d : new Display[] {e.getValue().tool, e.getValue().lump}) if (d != null) level.removeEntity(d.getId(), Entity.RemovalReason.DISCARDED);
            return true;
        });
    }

    private static void draw(ClientLevel level, Shown s, Scene.Big big, List<Hand> crew, long now) {
        Vec3 mid = Vec3.ZERO;
        for (Hand h : crew) mid = mid.add(h.mob.position());
        mid = mid.scale(1.0 / crew.size()).add(0, TOP, 0);
        Vec3 along = crew.getFirst().mob.position().subtract(crew.getLast().mob.position());
        if (along.horizontalDistance() > 0.1) s.way = Math.atan2(along.z, along.x);
        Hand one = crew.getFirst();
        boolean busy = one.act == Scene.Act.DIG;
        // Swung up and down together. Otherwise it lies on their heads.
        float tilt = busy ? -0.45f + 0.35f * (float) Math.sin(now * 0.35) : 0;
        boolean first = s.tool == null;
        if (first) s.tool = add(level, mid);
        s.tool.setItemStack(new ItemStack(BuiltInRegistries.ITEM.byId(big.item())));
        // The blade is at the top right of the picture, which is drawn from behind.
        Quaternionf turn = new Quaternionf().rotationY((float) -s.way).rotateZ(tilt).rotateX((float) Math.PI / 2).rotateZ((float) (-0.75 * Math.PI));
        s.tool.setTransformation(new Transformation(new Vector3f(), turn, new Vector3f(0.95f), null));
        if (!first) s.tool.setPos(mid);
        // Clay rides home on a shovel.
        boolean lump = big.kind() == 0 && !busy && one.it.load() > 0 && now * 2 > one.it.since() + one.it.until();
        if (!lump) {
            if (s.lump != null) level.removeEntity(s.lump.getId(), Entity.RemovalReason.DISCARDED);
            s.lump = null;
            return;
        }
        Vec3 at = mid.add(Math.cos(s.way) * 0.42, 0.17, Math.sin(s.way) * 0.42);
        if (s.lump != null) {
            s.lump.setPos(at);
            return;
        }
        s.lump = add(level, at);
        s.lump.setItemStack(new ItemStack(Items.CLAY));
        s.lump.setTransformation(new Transformation(new Vector3f(), new Quaternionf().rotationY(0.4f), new Vector3f(0.3f), null));
    }

    private static Display.ItemDisplay add(ClientLevel level, Vec3 at) {
        Display.ItemDisplay d = new Display.ItemDisplay(EntityTypes.ITEM_DISPLAY, level);
        d.setId(nextId++);
        d.snapTo(at.x, at.y, at.z, 0, 0);
        level.addEntity(d);
        return d;
    }
}

package dev.clayfolk.client;

import com.mojang.math.Transformation;
import dev.clayfolk.city.Ground;
import dev.clayfolk.city.Harbour;
import dev.clayfolk.city.Scene;
import dev.clayfolk.folk.SoldierMob;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Draws the boats of those who live by the water, wherever the person in each one is, and the lines of those who fish. */
public final class Boats {
    private static final int FIRST_ID = Integer.MIN_VALUE + 700_000;
    private static final double SEEN = 72;
    /** Radians in a tick. */
    private static final double STROKE = 0.22;
    /** Where an oar goes over the side, and how much of it is outside. */
    private static final float ROWLOCK = 0.21f, HIGH = 0.19f, OUT = 0.24f;

    /** Someone who fishes or rows, as they are shown. {@code boat} is -1 on the jetty. */
    record Angler(Scene scene, int who, int boat, SoldierMob mob, Scene.Act act) {}

    private record Key(int city, boolean boat, int number) {}

    private static final Map<Key, List<Display.ItemDisplay>> SHOWN = new HashMap<>();
    private static int nextId = FIRST_ID;

    private Boats() {}

    static void clear() {
        SHOWN.clear();
    }

    /** How many boats, or lines in the water, can be seen, for tests. */
    public static int count(boolean boats) {
        return (int) SHOWN.keySet().stream().filter(k -> k.boat == boats).count();
    }

    /** Where they are, for tests. */
    public static List<Vec3> boats() {
        return SHOWN.entrySet().stream().filter(e -> e.getKey().boat).map(e -> e.getValue().getFirst().position()).toList();
    }

    static void tick(ClientLevel level, Entity player, Iterable<Scene> scenes, List<Angler> anglers) {
        Set<Key> still = new HashSet<>();
        for (Scene c : scenes) {
            Harbour h = c.works().harbour();
            if (h == null) continue;
            for (int i = 0; i < h.boats().size(); i++) {
                if (!h.used(i)) continue;
                int n = i;
                Angler in = anglers.stream().filter(a -> a.scene == c && a.boat == n).findFirst().orElse(null);
                Vec3 at = in == null ? h.berth(i) : in.mob.position();
                if (Math.hypot(at.x - player.getX(), at.z - player.getZ()) > SEEN || !Ground.loaded(level, (int) Math.floor(at.x), (int) Math.floor(at.z))) continue;
                Key k = new Key(c.city(), true, i);
                still.add(k);
                float turn = in == null ? h.facing() : in.mob.yBodyRot;
                List<Display.ItemDisplay> parts = SHOWN.computeIfAbsent(k, x -> boat(level, at, turn));
                for (Display d : parts) {
                    d.setPos(at);
                    d.setYRot(turn);
                }
                boolean rows = in != null && in.act == Scene.Act.ROW;
                oars(parts, rows ? stroke(level.getGameTime()) : Float.NaN);
                if (rows && stroke(level.getGameTime()) < STROKE) Murmur.row(in.mob);
            }
        }
        for (Angler a : anglers) {
            if (a.act == Scene.Act.ROW) continue;
            Key k = new Key(a.scene.city(), false, a.who);
            still.add(k);
            line(level, SHOWN.computeIfAbsent(k, x -> List.of(add(level, a.mob.position(), Items.WOOL.pick(net.minecraft.world.item.DyeColor.WHITE)), add(level, a.mob.position(), Items.REDSTONE_BLOCK), add(level, a.mob.position(), Items.STRIPPED_SPRUCE_LOG))), a, level.getGameTime());
        }
        SHOWN.entrySet().removeIf(e -> {
            if (still.contains(e.getKey())) return false;
            for (Display d : e.getValue()) level.removeEntity(d.getId(), Entity.RemovalReason.DISCARDED);
            return true;
        });
    }

    /** The oars come last, each with its blade. Forward is z. */
    private static List<Display.ItemDisplay> boat(ClientLevel level, Vec3 at, float turn) {
        List<Display.ItemDisplay> out = new ArrayList<>();
        part(level, out, at, Items.SPRUCE_PLANKS, 0, 0.02f, 0, 0, 0.4f, 0.04f, 0.84f);
        part(level, out, at, Items.OAK_PLANKS, 0, 0.1f, -0.06f, 0, 0.38f, 0.03f, 0.12f);
        part(level, out, at, Items.SPRUCE_PLANKS, 0, 0.09f, -0.42f, 0, 0.44f, 0.18f, 0.04f);
        for (int k = -1; k <= 1; k += 2) {
            part(level, out, at, Items.SPRUCE_PLANKS, k * 0.2f, 0.09f, 0, 0, 0.04f, 0.18f, 0.84f);
            // The two sides meet at the front.
            part(level, out, at, Items.SPRUCE_PLANKS, k * 0.1f, 0.1f, 0.53f, -k * 0.695f, 0.04f, 0.2f, 0.34f);
            part(level, out, at, Items.SPRUCE_PLANKS, k * 0.07f, 0.02f, 0.47f, -k * 0.695f, 0.12f, 0.04f, 0.2f);
        }
        for (int k = 0; k < 4; k++) out.add(add(level, at, k % 2 == 0 ? Items.STRIPPED_SPRUCE_LOG : Items.OAK_PLANKS));
        for (Display d : out) d.snapTo(at.x, at.y, at.z, turn, 0);
        return out;
    }

    /** How far into a stroke everyone at the oars is, from 0 to a whole turn. */
    static float stroke(double time) {
        return (float) (time * STROKE % (2 * Math.PI));
    }

    /** {@code beat} is how far into a stroke they are, or NaN if the oars lie in the boat. */
    private static void oars(List<Display.ItemDisplay> parts, float beat) {
        for (int k = 0; k < 2; k++) {
            int side = k == 0 ? -1 : 1;
            Display.ItemDisplay oar = parts.get(parts.size() - 4 + k * 2), blade = parts.get(parts.size() - 3 + k * 2);
            if (Float.isNaN(beat)) {
                Quaternionf flat = new Quaternionf();
                shape(oar, side * 0.13f, 0.17f, 0.02f, flat, 0.03f, 0.03f, 0.7f);
                shape(blade, side * 0.13f, 0.17f, -0.38f, flat, 0.07f, 0.02f, 0.16f);
                continue;
            }
            // Forward in the air, and back through the water.
            float swing = 0.5f * (float) Math.sin(beat), dip = 0.32f - 0.2f * (float) Math.cos(beat);
            Quaternionf turn = new Quaternionf().rotationY(side * -swing).rotateZ(side * -dip);
            Vector3f mid = new Vector3f(side * OUT / 2, 0, 0).rotate(turn), end = new Vector3f(side * (OUT + 0.18f), 0, 0).rotate(turn);
            shape(oar, side * ROWLOCK + mid.x, HIGH + mid.y, mid.z, turn, 0.55f, 0.03f, 0.03f);
            shape(blade, side * ROWLOCK + end.x, HIGH + end.y, end.z, turn, 0.16f, 0.02f, 0.07f);
        }
    }

    /** The rod, and the line from its end to the float, which bobs, and now and then something takes it. */
    private static void line(ClientLevel level, List<Display.ItemDisplay> parts, Angler a, long now) {
        double way = Math.toRadians(a.mob.yBodyRot), dx = -Math.sin(way), dz = Math.cos(way), far = a.boat < 0 ? 1.15 : 1.5;
        Vec3 me = a.mob.position(), hand = me.add(dx * 0.17, a.boat < 0 ? 0.31 : 0.24, dz * 0.17), tip = me.add(dx * 0.62, a.boat < 0 ? 0.66 : 0.58, dz * 0.62);
        double water = a.scene.works().harbour().surface();
        int beat = Math.floorMod(now + a.who * 137L, 460);
        double bob = Math.sin(now * 0.12 + a.who) * 0.012 - (beat < 24 ? 0.05 * Math.abs(Math.sin(beat * 0.5)) : 0);
        Vec3 end = new Vec3(me.x + dx * far, water + 0.02 + bob, me.z + dz * far);
        between(parts.get(0), tip, end, 0.005f);
        between(parts.get(2), hand, tip, 0.018f);
        parts.get(1).setPos(end);
        shape(parts.get(1), 0, 0, 0, new Quaternionf(), 0.05f, 0.05f, 0.05f);
    }

    private static void between(Display.ItemDisplay e, Vec3 a, Vec3 b, float thick) {
        Vector3f along = new Vector3f((float) (b.x - a.x), (float) (b.y - a.y), (float) (b.z - a.z));
        e.setPos(a.lerp(b, 0.5));
        shape(e, 0, 0, 0, new Quaternionf().rotationTo(new Vector3f(0, 1, 0), new Vector3f(along).normalize()), thick, along.length(), thick);
    }

    private static void part(ClientLevel level, List<Display.ItemDisplay> out, Vec3 at, Item what, float x, float y, float z, float turn, float w, float h, float d) {
        Display.ItemDisplay e = add(level, at, what);
        shape(e, x, y, z, new Quaternionf().rotationY(turn), w, h, d);
        out.add(e);
    }

    private static void shape(Display.ItemDisplay e, float x, float y, float z, Quaternionf turn, float w, float h, float d) {
        e.setTransformation(new Transformation(new Vector3f(x, y, z), turn, new Vector3f(w, h, d), null));
    }

    private static Display.ItemDisplay add(ClientLevel level, Vec3 at, Item what) {
        Display.ItemDisplay e = new Display.ItemDisplay(EntityTypes.ITEM_DISPLAY, level);
        e.setId(nextId++);
        e.setItemStack(new ItemStack(what));
        e.snapTo(at.x, at.y, at.z, 0, 0);
        level.addEntity(e);
        return e;
    }
}

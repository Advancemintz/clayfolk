package dev.clayfolk.client;

import com.mojang.math.Transformation;
import dev.clayfolk.city.Faction;
import dev.clayfolk.city.Ground;
import dev.clayfolk.city.Route;
import dev.clayfolk.city.Scene;
import dev.clayfolk.city.Streets;
import dev.clayfolk.city.Works;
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

/** What people work with that is not made of blocks: the clay that lies at a pit, and the stalls in the streets. */
public final class Props {
    private static final int FIRST_ID = Integer.MIN_VALUE + 500_000;
    private static final double SEEN = 72;
    /** Where the lumps of a heap lie: six below, three on them and one on top. */
    private static final double[][] LUMPS = {{0, 0, 0}, {0.17, 0, 0.03}, {0.07, 0, 0.16}, {-0.12, 0, 0.12}, {-0.15, 0, -0.06}, {0.03, 0, -0.17}, {0.06, 0.13, 0.05}, {-0.06, 0.13, 0.02}, {0.02, 0.13, -0.08}, {0, 0.25, 0}};
    private static final Item[] GOODS = {Items.APPLE, Items.BREAD, Items.BRICK, Items.CLAY_BALL, Items.WHEAT, Items.FLOWER_POT, Items.COPPER_INGOT, Items.STRING, Items.CARROT};

    private enum What { HEAP, STALL, TORCH }

    private record Key(int city, What what, int number) {}

    /** {@code look} is all that it depends on. */
    private record Shown(Object look, List<Display> parts) {}

    private record Heap(Vec3 at, int high) {}

    private static final Map<Key, Shown> SHOWN = new HashMap<>();
    private static int nextId = FIRST_ID;

    private Props() {}

    static void clear() {
        SHOWN.clear();
    }

    /** Those that stand around a feast. */
    public static int torches() {
        return (int) SHOWN.keySet().stream().filter(k -> k.what == What.TORCH).count();
    }

    /** How many stalls or heaps can be seen, for tests. */
    public static int count(boolean stalls) {
        return (int) SHOWN.keySet().stream().filter(k -> k.what == (stalls ? What.STALL : What.HEAP)).count();
    }

    static void tick(ClientLevel level, Entity player, Iterable<Scene> scenes, java.util.function.Function<Scene, Long> time) {
        Set<Key> still = new HashSet<>();
        for (Scene c : scenes) {
            c.works().heaps().forEach((i, high) -> {
                Route r = c.routes().get(i);
                if (r == null) return;
                Vec3 at = Works.heap(r);
                if (!near(level, player, at)) return;
                Key k = new Key(c.city(), What.HEAP, i);
                still.add(k);
                put(level, k, new Heap(at, high), () -> heap(level, at, high));
            });
            List<Streets.Stall> stalls = c.stalls();
            for (int i = 0; i < stalls.size(); i++) {
                Streets.Stall s = stalls.get(i);
                if (!near(level, player, s.table())) continue;
                Key k = new Key(c.city(), What.STALL, i);
                still.add(k);
                int n = i;
                put(level, k, s, () -> stall(level, s, c.faction(), n));
            }
            Long now = time.apply(c);
            List<Vec3> torches = now == null ? List.of() : c.torches(now);
            for (int i = 0; i < torches.size(); i++) {
                Vec3 at = torches.get(i);
                if (!near(level, player, at)) continue;
                Key k = new Key(c.city(), What.TORCH, i);
                still.add(k);
                put(level, k, at, () -> torch(level, at));
            }
        }
        SHOWN.entrySet().removeIf(e -> {
            if (still.contains(e.getKey())) return false;
            remove(level, e.getValue());
            return true;
        });
    }

    private static boolean near(ClientLevel level, Entity player, Vec3 at) {
        return Math.hypot(at.x - player.getX(), at.z - player.getZ()) < SEEN && Ground.loaded(level, (int) Math.floor(at.x), (int) Math.floor(at.z));
    }

    private static void put(ClientLevel level, Key k, Object look, java.util.function.Supplier<List<Display>> make) {
        Shown had = SHOWN.get(k);
        if (had != null && had.look.equals(look)) return;
        if (had != null) remove(level, had);
        SHOWN.put(k, new Shown(look, make.get()));
    }

    private static void remove(ClientLevel level, Shown s) {
        for (Display d : s.parts) level.removeEntity(d.getId(), Entity.RemovalReason.DISCARDED);
    }

    private static List<Display> heap(ClientLevel level, Vec3 at, int high) {
        List<Display> out = new ArrayList<>();
        Vec3 on = new Vec3(at.x, Ground.feet(level, at.x, at.z, at.y), at.z);
        int n = Math.min(LUMPS.length, high * 2 - (high < Works.HIGHEST ? 1 : 2));
        for (int i = 0; i < n; i++) add(level, out, on, Items.CLAY, LUMPS[i][0], LUMPS[i][1] + 0.07, LUMPS[i][2], new Quaternionf().rotationY(i * 0.9f), 0.17f, 0.14f, 0.17f);
        return out;
    }

    /** On a pole as high as they are. */
    private static List<Display> torch(ClientLevel level, Vec3 at) {
        List<Display> out = new ArrayList<>();
        Vec3 on = new Vec3(at.x, Ground.feet(level, at.x, at.z, at.y), at.z);
        add(level, out, on, Items.STRIPPED_SPRUCE_LOG, 0, 0.3, 0, new Quaternionf(), 0.05f, 0.6f, 0.05f);
        for (int k = 0; k < 2; k++) add(level, out, on, Items.TORCH, 0, 0.72, 0, new Quaternionf().rotationY(k * (float) Math.PI / 2), 0.4f, 0.4f, 0.4f);
        return out;
    }

    private static List<Display> stall(ClientLevel level, Streets.Stall s, int faction, int number) {
        List<Display> out = new ArrayList<>();
        Vec3 on = new Vec3(s.table().x, Ground.feet(level, s.table().x, s.table().z, s.table().y), s.table().z);
        // Local x goes along the table, and z to the side of those who buy.
        Quaternionf turn = new Quaternionf().rotationY((float) Math.toRadians(-s.face()));
        part(level, out, on, turn, Items.SPRUCE_PLANKS, 0, 0.2, 0, 0.72f, 0.04f, 0.26f);
        for (int k = 0; k < 4; k++) part(level, out, on, turn, Items.STRIPPED_SPRUCE_LOG, k % 2 == 0 ? -0.33 : 0.33, k < 2 ? 0.32 : 0.1, k < 2 ? -0.1 : 0.1, 0.04f, k < 2 ? 0.64f : 0.2f, 0.04f);
        Item cloth = Items.WOOL.pick(Faction.of(faction).dye);
        for (int k = 0; k < 5; k++) part(level, out, on, new Quaternionf(turn).rotateX(0.35f), k % 2 == 0 ? cloth : Items.WOOL.pick(net.minecraft.world.item.DyeColor.WHITE), (k - 2) * 0.16, 0.64, 0.02, 0.16f, 0.025f, 0.36f);
        for (int k = 0; k < 3; k++) part(level, out, on, new Quaternionf(turn).rotateX((float) Math.PI / 2), GOODS[(number * 3 + k) % GOODS.length], (k - 1) * 0.21, 0.23, 0.01, 0.15f, 0.15f, 0.15f);
        return out;
    }

    private static void part(ClientLevel level, List<Display> out, Vec3 on, Quaternionf turn, Item what, double x, double y, double z, float w, float h, float d) {
        // The table's own way round, without the tilt of its parts.
        Vector3f at = new Vector3f((float) x, 0, (float) z);
        new Quaternionf().rotationY(yaw(turn)).transform(at);
        add(level, out, on, what, at.x, y, at.z, turn, w, h, d);
    }

    private static float yaw(Quaternionf q) {
        Vector3f side = new Vector3f(1, 0, 0).rotate(q);
        return (float) Math.atan2(-side.z, side.x);
    }

    private static void add(ClientLevel level, List<Display> out, Vec3 on, Item what, double x, double y, double z, Quaternionf turn, float w, float h, float d) {
        Display.ItemDisplay e = new Display.ItemDisplay(EntityTypes.ITEM_DISPLAY, level);
        e.setId(nextId++);
        e.setItemStack(new ItemStack(what));
        e.setTransformation(new Transformation(new Vector3f((float) x, (float) y, (float) z), turn, new Vector3f(w, h, d), null));
        e.snapTo(on.x, on.y, on.z, 0, 0);
        level.addEntity(e);
        out.add(e);
    }
}

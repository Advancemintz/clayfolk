package dev.clayfolk.client;

import dev.clayfolk.city.Ground;
import dev.clayfolk.city.Scene;
import dev.clayfolk.city.Soldier;
import dev.clayfolk.city.Streets;
import dev.clayfolk.city.Trip;
import dev.clayfolk.folk.FolkContent;
import dev.clayfolk.folk.SoldierMob;
import dev.clayfolk.net.Packets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.Heightmap;

/** Acts out every city's orders with soldiers that exist only on this client. */
public final class ClientFolk {
    private static final double SHOWN = 72;
    private static final double WADE = 0.12;

    private record Key(int city, long soldier) {}

    private static final class City {
        Scene scene;
        List<Soldier> soldiers;
        long ahead;
    }

    private static final Map<Integer, City> CITIES = new HashMap<>();
    private static final Map<Integer, Streets> MAPS = new HashMap<>();
    private static final Map<Key, SoldierMob> PICTURES = new HashMap<>();
    private static final Map<Integer, Key> BY_ID = new HashMap<>();
    /** Just hit or picked up, so not drawn again before the server says so. */
    private static final Map<Key, Integer> TAKEN = new HashMap<>();
    private static List<Trip> envoys = List.of();
    private static long envoysAhead;
    private static ClientLevel shownIn;
    private static int nextId = -1_000_000;

    /** At least this many people in each city, for tests. Those who are not really there have nothing to do. */
    public static int crowd;

    private ClientFolk() {}

    private static List<Soldier> people(City c, long now) {
        if (dev.clayfolk.city.Bodies.crowd > 0) return dev.clayfolk.city.Bodies.people(c.soldiers, now);
        if (crowd <= c.soldiers.size()) return c.soldiers;
        List<Soldier> all = new java.util.ArrayList<>(c.soldiers);
        for (int i = all.size(); i < crowd; i++) {
            long since = Math.floorDiv(now + i * 37L, 1200) * 1200 - i * 37L;
            all.add(new Soldier(i, 77, Soldier.REST, -1, 0, since, since + 1200));
        }
        return all;
    }

    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(Packets.City.TYPE, (p, c) -> {
            Packets.Seen seen = Packets.read(p.body());
            City city = CITIES.computeIfAbsent(seen.scene().city(), k -> new City());
            city.scene = seen.scene().on(MAPS.getOrDefault(seen.scene().city(), Streets.none()));
            city.soldiers = seen.soldiers();
            city.ahead = p.ahead();
        });
        ClientPlayNetworking.registerGlobalReceiver(Packets.Map.TYPE, (p, c) -> {
            Streets map = Streets.read(p.body());
            MAPS.put(p.city(), map);
            City city = CITIES.get(p.city());
            if (city != null) city.scene = city.scene.on(map);
        });
        ClientPlayNetworking.registerGlobalReceiver(Packets.Envoys.TYPE, (p, c) -> {
            envoys = Trip.read(p.body());
            envoysAhead = p.ahead();
        });
        ClientPlayNetworking.registerGlobalReceiver(Packets.Gone.TYPE, (p, c) -> {
            CITIES.remove(p.city());
            MAPS.remove(p.city());
        });
        ClientPlayNetworking.registerGlobalReceiver(Packets.Card.TYPE, (p, c) -> c.client().gui.setScreen(new CityScreen(p)));
        ClientPlayConnectionEvents.DISCONNECT.register((listener, mc) -> clear());
        ClientTickEvents.END_LEVEL_TICK.register(ClientFolk::tick);
        AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> touch(entity, true));
        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) ->
                hand == InteractionHand.MAIN_HAND && player.getItemInHand(hand).isEmpty() ? touch(entity, false)
                        : level.isClientSide() && BY_ID.containsKey(entity.getId()) ? InteractionResult.FAIL : InteractionResult.PASS);
    }

    /** How many are on show, for tests. */
    public static int shown() {
        return PICTURES.size();
    }

    /** Every city this client knows, with the core's clock minus the game's, for tests. */
    public static Map<Packets.Seen, Long> known() {
        Map<Packets.Seen, Long> out = new HashMap<>();
        for (City c : CITIES.values()) out.put(new Packets.Seen(c.scene, c.soldiers), c.ahead);
        return out;
    }

    /** The picture of one soldier, or null, for tests. */
    public static SoldierMob picture(int city, long soldier) {
        return PICTURES.get(new Key(city, soldier));
    }

    /** Envoys on show, for tests. */
    public static List<SoldierMob> envoys() {
        return travellers(Trip.What.ENVOYS);
    }

    public static List<SoldierMob> travellers(Trip.What what) {
        return envoys.stream().filter(t -> t.what() == what).flatMap(t -> t.party().stream().map(s -> PICTURES.get(new Key(t.city(), s)))).filter(java.util.Objects::nonNull).toList();
    }

    /** Everyone on show, for tests. */
    public static List<SoldierMob> all() {
        return List.copyOf(PICTURES.values());
    }

    /** One of the pictures nearest to the player, for tests. */
    public static SoldierMob nearest(LocalPlayer player) {
        return PICTURES.values().stream().min((a, b) -> Double.compare(a.distanceToSqr(player), b.distanceToSqr(player))).orElse(null);
    }

    private static void clear() {
        BigTools.clear();
        Murmur.clear();
        Props.clear();
        Boats.clear();
        CITIES.clear();
        MAPS.clear();
        envoys = List.of();
        PICTURES.clear();
        BY_ID.clear();
        TAKEN.clear();
        shownIn = null;
    }

    private static InteractionResult touch(Entity entity, boolean hit) {
        Key key = entity.level().isClientSide() ? BY_ID.get(entity.getId()) : null;
        if (key == null) return InteractionResult.PASS;
        ClientPlayNetworking.send(new Packets.Touch(key.city, (int) (key.soldier >> 32), (int) key.soldier, hit));
        TAKEN.put(key, 30);
        remove(key);
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) player.swing(InteractionHand.MAIN_HAND, ItemStack.EMPTY.getAttackAnimation(), true);
        return InteractionResult.FAIL; // the server has never heard of this entity
    }

    private static void remove(Key key) {
        SoldierMob m = PICTURES.remove(key);
        if (m == null) return;
        if (!m.puppet) return; // the server says when that one is gone
        BY_ID.remove(m.getId());
        if (shownIn != null) shownIn.removeEntity(m.getId(), Entity.RemovalReason.DISCARDED);
    }

    private static void tick(ClientLevel level) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return;
        if (level != shownIn) {
            PICTURES.clear();
            BY_ID.clear();
            BigTools.clear();
            Props.clear();
            Boats.clear();
            shownIn = level;
        }
        TAKEN.replaceAll((k, t) -> t - 1);
        TAKEN.values().removeIf(t -> t <= 0);
        Set<Key> still = new HashSet<>();
        List<Entity> passing = new java.util.ArrayList<>(level.players());
        passing.removeIf(Entity::isSpectator);
        for (Trip t : envoys) for (long who : t.party()) if (PICTURES.get(new Key(t.city(), who)) instanceof SoldierMob m) passing.add(m);
        passing.addAll(level.getEntitiesOfClass(dev.clayfolk.folk.GolemMob.class, player.getBoundingBox().inflate(48), g -> g.kind() == dev.clayfolk.folk.GolemMob.Kind.AVATAR));
        Moves.passing(passing);
        REAL.clear();
        for (Entity e : level.entitiesForRendering()) if (e instanceof SoldierMob m && !m.puppet && m.person() >= 0) REAL.put(new Key(m.personOf(), m.person()), m);
        Map<Scene, List<BigTools.Hand>> hands = new java.util.IdentityHashMap<>();
        List<Boats.Angler> anglers = new java.util.ArrayList<>();
        Map<Scene, Long> times = new java.util.IdentityHashMap<>();
        if (level.dimension() == net.minecraft.world.level.Level.OVERWORLD) {
            for (City c : CITIES.values()) {
                long now = level.getGameTime() + c.ahead;
                times.put(c.scene, now);
                for (Soldier s : people(c, now)) {
                    Key key = new Key(c.scene.city(), s.key());
                    Scene.Pose p = c.scene.pose(s, now);
                    if (TAKEN.containsKey(key) || !show(level, player, c.scene.faction(), c.scene.raining(), s, key, p, now)) continue;
                    still.add(key);
                    if (p.act() == Scene.Act.ANGLE || p.act() == Scene.Act.ROW || p.act() == Scene.Act.CAST) {
                        anglers.add(new Boats.Angler(c.scene, s.index(), dev.clayfolk.city.Harbour.boat(c.scene.works(), s, p), PICTURES.get(key), p.act()));
                    }
                    Scene.Crew crew = Scene.Crew.of(s.tool());
                    if (crew == null) continue;
                    hands.computeIfAbsent(c.scene, k -> new java.util.ArrayList<>()).add(new BigTools.Hand(s, crew, PICTURES.get(key), p.act()));
                }
            }
            long now = level.getGameTime() + envoysAhead;
            for (Trip t : envoys) {
                for (int i = 0; i < t.party().size(); i++) {
                    long who = t.party().get(i);
                    Key key = new Key(t.city(), who);
                    Scene.Pose p = t.pose(i, now);
                    if (p == null || TAKEN.containsKey(key)) continue;
                    boolean wet = level.isRainingAt(net.minecraft.core.BlockPos.containing(p.x(), player.getY() + 8, p.z()));
                    if (show(level, player, t.faction(), wet, new Soldier((int) (who >> 32), (int) who, Soldier.ENVOY, -1, 0, 0, 0), key, p, now)) {
                        still.add(key);
                        // On their heads, as there is too much of it for tiny hands.
                        if (p.carry() == Scene.Carry.LOAD) hold(PICTURES.get(key), EquipmentSlot.HEAD, t.load().good().item);
                    }
                }
            }
        }
        for (Key k : List.copyOf(PICTURES.keySet())) if (!still.contains(k)) remove(k);
        BigTools.tick(level, hands, times::get);
        Moves.talk(PICTURES.values(), level.getGameTime());
        List<Scene> scenes = level.dimension() == net.minecraft.world.level.Level.OVERWORLD ? CITIES.values().stream().map(c -> c.scene).toList() : List.of();
        Murmur.tick(level, player, PICTURES.values(), scenes, times::get);
        Props.tick(level, player, scenes, times::get);
        Boats.tick(level, player, scenes, anglers);
    }

    /** Everyone who is really there, see {@link dev.clayfolk.city.Bodies}. Nobody needs a picture of them. */
    private static final Map<Key, SoldierMob> REAL = new HashMap<>();

    /** How many are really there, for tests. */
    public static int real() {
        return REAL.size();
    }

    private static boolean show(ClientLevel level, LocalPlayer player, int faction, boolean raining, Soldier s, Key key, Scene.Pose p, long now) {
        if (p.act() == Scene.Act.HIDDEN || Math.hypot(p.x() - player.getX(), p.z() - player.getZ()) > SHOWN) return false;
        int x = (int) Math.floor(p.x()), z = (int) Math.floor(p.z());
        if (!Ground.loaded(level, x, z)) return false;
        SoldierMob real = REAL.get(key);
        if (real != null) {
            // Where they are is up to the server. What they are doing there shows once they have arrived.
            boolean there = Math.hypot(real.getX() - p.x(), real.getZ() - p.z()) < 0.6;
            real.turned = there ? p.face() : Float.NaN;
            dress(real, raining, s, p, there ? p.act() : Scene.Act.WALK, now);
            if (PICTURES.get(key) != real) {
                remove(key);
                PICTURES.put(key, real);
            }
            return true;
        }
        SoldierMob m = PICTURES.get(key);
        if (m != null && !m.puppet) {
            PICTURES.remove(key);
            m = null;
        }
        double hint = p.y();
        if (Double.isNaN(hint)) hint = m != null && Math.abs(m.getX() - p.x()) + Math.abs(m.getZ() - p.z()) < 2 ? m.getY() : level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        double y = p.act().aloft() ? hint : Ground.feet(level, p.x(), p.z(), hint);
        if (Double.isNaN(p.y())) {
            // Out in the country the ground can drop away or rise faster than their feet can follow.
            int top = Ground.top(level, x, z);
            boolean buried = level.getBlockState(net.minecraft.core.BlockPos.containing(p.x(), y + 0.2, p.z())).isSolidRender();
            if (top != Ground.NONE && (y - top > 2 || buried)) y = Ground.feet(level, p.x(), p.z(), top);
        }
        if (!p.act().aloft() && !level.getFluidState(net.minecraft.core.BlockPos.containing(p.x(), y - 0.05, p.z())).isEmpty()) y -= WADE;
        net.minecraft.world.phys.Vec3 at = aside(level, p.x(), y, p.z());
        if (m == null) {
            m = FolkContent.SOLDIER.create(level, EntitySpawnReason.LOAD);
            if (m == null) return false;
            m.puppet = true;
            m.setId(nextId--);
            m.setFaction(faction);
            m.snapTo(at.x, at.y, at.z, s.roll(12) * 360, 0);
            m.yBodyRot = m.yHeadRot = m.getYRot();
            PICTURES.put(key, m);
            BY_ID.put(m.getId(), key);
            level.addEntity(m);
        }
        boolean stands = !Float.isNaN(p.face());
        m.pose(at.x, at.y, at.z, !stands);
        if (stands) m.face(p.face(), 0.4f);
        dress(m, raining, s, p, p.act(), now);
        return true;
    }

    /** What they do and have in their hands and on their heads. */
    private static void dress(SoldierMob m, boolean raining, Soldier s, Scene.Pose p, Scene.Act act, long now) {
        m.act = act;
        m.carries = p.carry() == Scene.Carry.CLAY || p.carry() == Scene.Carry.BRICK || p.carry() == Scene.Carry.ORE;
        Moves.look(m);
        hold(m, EquipmentSlot.MAINHAND, switch (p.carry()) {
            case NONE -> null;
            case CLAY -> Items.CLAY_BALL;
            case BRICK -> Items.BRICK;
            case TOOL -> Items.STICK;
            case BROOM -> Items.BRUSH;
            case TORCH -> Items.TORCH;
            // Drawn with its line while they fish.
            case ROD -> p.act() == Scene.Act.ANGLE || p.act() == Scene.Act.CAST ? null : Items.FISHING_ROD;
            case FISH -> Items.COD;
            case SPYGLASS -> Items.SPYGLASS;
            case SWORD -> Items.STONE_SWORD;
            case LETTER -> FolkContent.LETTER;
            case SHOVEL, TROWEL, PICK, ORE -> dev.clayfolk.city.Fine.shown(p.carry(), s);
            case FLAG, LOAD, POT, FULL_POT -> null;
        });
        if (p.carry() == Scene.Carry.POT || p.carry() == Scene.Carry.FULL_POT) balance(m, dev.clayfolk.city.Fine.shown(p.carry(), s), p.carry() == Scene.Carry.FULL_POT);
        else if (p.carry() != Scene.Carry.LOAD) hold(m, EquipmentSlot.HEAD, p.carry() == Scene.Carry.FLAG ? Items.BANNER.pick(DyeColor.WHITE) : raining ? FolkContent.LEAF_HAT : null); // flown over the head, to be seen from afar
        boolean busy = act == Scene.Act.BUILD;
        if (busy && Math.floorMod(now + s.hash(13), 14) == 0) {
            m.swingForAttack(InteractionHand.MAIN_HAND);
            Murmur.hammer(m);
        } else if (act == Scene.Act.LAY && Math.floorMod(now + s.hash(13), 14) == 0) {
            Murmur.hammer(m); // a brick is knocked into place
        }
    }

    /** Around a tree rather than through its trunk. */
    private static net.minecraft.world.phys.Vec3 aside(ClientLevel level, double x, double y, double z) {
        var here = net.minecraft.core.BlockPos.containing(x, y + 0.2, z);
        var best = new net.minecraft.world.phys.Vec3(x, y, z);
        if (!level.getBlockState(here).is(net.minecraft.tags.BlockTags.LOGS)) return best;
        double least = Double.MAX_VALUE;
        for (var d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            if (!level.getBlockState(here.relative(d)).getCollisionShape(level, here.relative(d)).isEmpty()) continue;
            double nx = d.getStepX() == 0 ? x : here.getX() + 0.5 + d.getStepX() * 0.65, nz = d.getStepZ() == 0 ? z : here.getZ() + 0.5 + d.getStepZ() * 0.65;
            double far = Math.abs(nx - x) + Math.abs(nz - z);
            if (far >= least) continue;
            least = far;
            best = new net.minecraft.world.phys.Vec3(nx, Ground.feet(level, nx, nz, y), nz);
        }
        return best;
    }

    /** A pot on the head. */
    private static void balance(SoldierMob m, Item of, boolean full) {
        ItemStack pot = new ItemStack(of);
        if (full) pot.set(net.minecraft.core.component.DataComponents.ITEM_MODEL, dev.clayfolk.mini.MiniContent.id(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(of).getPath() + "_full"));
        if (!ItemStack.matches(m.getItemBySlot(EquipmentSlot.HEAD), pot)) m.setItemSlot(EquipmentSlot.HEAD, pot);
    }

    private static void hold(SoldierMob m, EquipmentSlot slot, Item item) {
        ItemStack has = m.getItemBySlot(slot);
        if (item == null ? !has.isEmpty() : !has.is(item) || !has.getComponentsPatch().isEmpty()) m.setItemSlot(slot, item == null ? ItemStack.EMPTY : new ItemStack(item));
    }
}

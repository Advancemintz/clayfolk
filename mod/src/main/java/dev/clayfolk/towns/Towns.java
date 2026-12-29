package dev.clayfolk.towns;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.clayfolk.Clayfolk;
import dev.clayfolk.bridge.ClayCore;
import dev.clayfolk.city.Cities;
import dev.clayfolk.city.CoreView;
import dev.clayfolk.city.Ground;
import dev.clayfolk.city.Placed;
import dev.clayfolk.under.Lands;
import dev.clayfolk.under.UnderContent;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import dev.clayfolk.city.Faction;
import dev.clayfolk.folk.CompanionItem;
import dev.clayfolk.folk.FolkContent;
import dev.clayfolk.folk.Rider;
import dev.clayfolk.folk.TradeMatEntity;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * The towns of the land below. They are grown by the same simulation as the cities above, run a second time with the
 * numbers that {@code [below]} in the balance file gives it, and drawn four times the size: one block of its map is
 * four blocks here, and a piece of a building is a whole block. So down there a player is as big as they are.
 */
public final class Towns {
    /** Blocks of the Underclay to one block of the simulation's map. */
    public static final int SCALE = 4;
    /** How near a player has to be for a town to be founded, built on and lived in, and for it to build slowly so that they see it. */
    static final int NEAR = 176, WATCH = 64;
    /** Blocks a town puts in a tick while someone watches, and while it catches up. */
    private static final int SLOW = 2, FAST = 48;
    /** A town this many blocks short of what it is owed is catching up. */
    private static final int BEHIND = 500;
    private static final long WORK_NANOS = 1_500_000;
    private static final int LAND_CELLS = 100, SURVEY = 36;
    /** People shown in one town at most, and for each home. */
    static final int MOST_SHOWN = 24, PER_HOME = 2;

    private ServerLevel level;
    private ClayCore core;
    private TownSave save = new TownSave();
    private CoreView view;
    private Lands lands;
    private int size;
    private String paused;
    private final Map<Integer, List<Dweller>> people = new HashMap<>();
    /** Places that count as if a player stood there. For tests, which have nobody to send below. */
    final List<Vec3> eyes = new ArrayList<>();
    private long spent, ticks;
    /** What is to be told to the simulation, as soon as it listens. */
    private JsonArray acts = new JsonArray();
    /** When a mat that was traded on or taken is laid out again. */
    private final Map<BlockPos, Long> restock = new HashMap<>();
    /** How many potbellies a town with a storehouse keeps, how long it is until another is brought, and how far from the fire they wander. */
    static final int HERD = 3, HERD_EVERY = 1200, PASTURE = 40;
    /** What marks an animal as a town's, followed by the number of the town. */
    public static final String HERD_TAG = "clayfolk_town_";
    /** When each town last brought an animal to its herd. */
    private final Map<Integer, Long> herded = new HashMap<>();
    /** What each city above with a door thought of people when that was last known here. */
    private final Map<Integer, Map<String, Integer>> word = new HashMap<>();
    /** Ticks until a stall has something new, clay balls for a clay person from a potter, and how many people a sister town starts with. */
    static final int RESTOCK = 600, SHAPE = 8, SISTER = 8;
    /** Balls of a better clay to shape a clay person in it again. */
    static final int RESHAPE = 4;
    /** Pieces of a building that a ball of clay is worth to them, as above. */
    private static final int BALL = 16;
    /** How far from the foot of its door a sister town is asked for, on the simulation's map. */
    private static final int ASIDE = 10;

    /** Starts the towns of this world, if it has a land below. Without the simulation the land is still there, and empty. */
    public void start(MinecraftServer server) {
        stop();
        level = server.getLevel(UnderContent.UNDERCLAY);
        if (level == null) return;
        try {
            String config = Cities.readBalance();
            var m = java.util.regex.Pattern.compile("(?ms)^\\[below\\.world\\].*?^size\\s*=\\s*(\\d+)").matcher(config);
            if (!m.find()) throw new IOException("The balance file has no size for the map below");
            size = Integer.parseInt(m.group(1));
            lands = new Lands(level.getSeed());
            save = level.getDataStorage().computeIfAbsent(TownSave.TYPE);
            boolean fresh = save.core.length == 0;
            int threads = Math.max(1, Runtime.getRuntime().availableProcessors() / 4);
            // Not the seed of the world above, or the two would found the same camps.
            core = ClayCore.start(config, ClayCore.how(level.getSeed() ^ 0x5EED_BE10L, threads, fresh ? land() : "", true), save.core);
            view = CoreView.parse(insist(() -> core.view("{\"cities\":[],\"spots\":[],\"range\":0}")));
            paused = null;
            Clayfolk.LOG.info("The towns below started at day {} with {} towns", view.now() / 24_000, view.all().stream().filter(CoreView.Brief::alive).count());
        } catch (IOException | IllegalStateException e) {
            pause(e.getMessage());
        }
    }

    public void stop() {
        if (core != null) core.close();
        core = null;
        level = null;
        view = null;
        people.clear();
        eyes.clear();
        restock.clear();
        word.clear();
        acts = new JsonArray();
        save = new TownSave();
    }

    /** Puts the simulation into the world save. */
    public void store() {
        if (core == null) return;
        try {
            save.core = insist(core::save);
            save.by = net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer("clayfolk").map(m -> m.getMetadata().getVersion().getFriendlyString()).orElse("");
            save.setDirty();
        } catch (IllegalStateException e) {
            pause(e.getMessage());
        }
    }

    private void pause(String why) {
        if (core != null) core.close();
        core = null;
        paused = why;
        Clayfolk.LOG.error("The towns below are paused: {}", why);
    }

    private static <T> T insist(Supplier<T> ask) {
        long limit = System.nanoTime() + 20_000_000_000L;
        while (true) {
            T answer = ask.get();
            if (answer != null) return answer;
            if (System.nanoTime() > limit) throw new IllegalStateException("the simulation of the towns below did not answer in time");
            try {
                Thread.sleep(1);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("interrupted while waiting for the simulation");
            }
        }
    }

    /** Which parts of the map people can live on: the wet lands, where they stand out of the slip. */
    private String land() {
        StringBuilder out = new StringBuilder(LAND_CELLS * LAND_CELLS);
        int cell = size / LAND_CELLS;
        for (int z = 0; z < LAND_CELLS; z++) {
            for (int x = 0; x < LAND_CELLS; x++) {
                int wx = worldX(x * cell + cell / 2), wz = worldZ(z * cell + cell / 2);
                Lands.Land l = lands.land(wx, wz);
                boolean wet = l == Lands.Land.SLIPMARSH || l == Lands.Land.COIL_DOWNS;
                out.append(wet && lands.height(wx, wz) >= Lands.SLIP ? '1' : '0');
            }
        }
        return out.toString();
    }

    /** The middle of the simulation's map is the middle of the land below. */
    public int worldX(long x) {
        return (int) (x - size / 2) * SCALE;
    }

    public int worldZ(long z) {
        return (int) (z - size / 2) * SCALE;
    }

    public boolean running() {
        return core != null;
    }

    public ServerLevel level() {
        return level;
    }

    public CoreView view() {
        return view;
    }

    public List<Town> towns() {
        return save.towns;
    }

    public Town town(int city) {
        return save.town(city);
    }

    /** The town whose fire is nearest, within {@code range}, or null. */
    public Town nearest(double x, double z, double range) {
        Town best = null;
        for (Town t : save.towns) {
            if (t.around(x, z, range)) {
                best = t;
                range = Math.hypot(t.hearth.getX() + 0.5 - x, t.hearth.getZ() + 0.5 - z);
            }
        }
        return best;
    }

    public int faction(int city) {
        CoreView.Brief b = brief(city);
        return b == null ? 0 : b.faction();
    }

    private CoreView.Brief brief(int city) {
        if (view == null) return null;
        for (CoreView.Brief b : view.all()) if (b.id() == city) return b;
        return null;
    }

    // ---- Every tick ----

    public void tick() {
        if (core == null) return;
        long began = System.nanoTime();
        try {
            if (!core.tick(1)) {
                pause("the simulation of the towns below stopped after an internal error");
                return;
            }
            if (!acts.isEmpty() && core.act(acts.toString())) acts = new JsonArray();
            long now = level.getGameTime();
            if (now % 20 == 4) look();
            if (now % 100 == 44) sisters();
            if (!level.players().isEmpty() || !eyes.isEmpty()) {
                work(began + WORK_NANOS);
                if (now % 20 == 14) settle();
            } else if (!people.isEmpty()) {
                people.values().forEach(l -> l.forEach(Dweller::discard));
                people.clear();
            }
        } catch (IllegalStateException e) {
            pause(e.getMessage());
        }
        spent += System.nanoTime() - began;
        ticks++;
    }

    /** Game time used per tick so far, in ms. */
    public double cost() {
        return ticks == 0 ? 0 : spent / 1e6 / ticks;
    }

    private boolean near(double x, double z, double within) {
        for (ServerPlayer p : level.players()) if (Math.hypot(p.getX() - x, p.getZ() - z) < within) return true;
        for (Vec3 e : eyes) if (Math.hypot(e.x - x, e.z - z) < within) return true;
        return false;
    }

    private Vec3 where(CoreView.Brief b) {
        Town t = save.town(b.id());
        return t != null ? Vec3.atCenterOf(t.hearth) : new Vec3(worldX(b.x()) + 0.5, 0, worldZ(b.z()) + 0.5);
    }

    /** Asks the simulation how things stand, founds the towns that someone has come near, and gives up those that died. */
    private void look() {
        JsonObject ask = new JsonObject();
        JsonArray cities = new JsonArray();
        for (CoreView.Brief b : view.all()) {
            Vec3 at = where(b);
            if (b.alive() && near(at.x, at.z, NEAR + 32)) cities.add(b.id());
        }
        ask.add("cities", cities);
        ask.add("spots", new JsonArray());
        ask.addProperty("range", 0);
        String answer = core.view(ask.toString());
        if (answer == null) return; // busy: next time
        view = CoreView.parse(answer);
        for (CoreView.Brief b : view.all()) {
            Town t = save.town(b.id());
            if (t != null && !b.alive() && !t.ruin) {
                t.ruin = true;
                save.setDirty();
            }
            if (t != null || !b.alive()) continue;
            int x = worldX(b.x()), z = worldZ(b.z());
            if (!near(x, z, NEAR)) continue;
            BlockPos hearth = survey(x, z);
            if (hearth == null) continue;
            save.towns.add(Town.found(b.id(), hearth));
            save.setDirty();
        }
    }

    /** The flattest open place near where the simulation has a town, or null while the land there is not loaded or somebody has built on all of it. */
    private BlockPos survey(int x, int z) {
        List<BlockPos> doors = doors();
        BlockPos best = null;
        int least = Integer.MAX_VALUE;
        for (int r = 0; r <= SURVEY; r += 6) {
            for (int k = 0; k < Math.max(1, r); k++) {
                double a = 2 * Math.PI * k / Math.max(1, r);
                int cx = x + (int) Math.round(r * Math.cos(a)), cz = z + (int) Math.round(r * Math.sin(a));
                if (!Ground.loaded(level, cx - 10, cz - 10) || !Ground.loaded(level, cx + 10, cz + 10)) return null;
                int y = Town.stand(level, cx, cz), score = r / 6;
                for (int dx = -10; dx <= 10; dx += 5) {
                    for (int dz = -10; dz <= 10; dz += 5) {
                        if (!Ground.loaded(level, cx + dx, cz + dz)) return null;
                        int h = Ground.top(level, cx + dx, cz + dz);
                        score += h == Ground.NONE ? 3 : Math.abs(h - y);
                    }
                }
                if (score >= least) continue;
                BlockPos at = new BlockPos(cx, y - 1, cz);
                if (Ground.top(level, cx, cz) == Ground.NONE || Placed.near(level, at, Town.SQUARE + 2)) continue;
                if (doors.stream().anyMatch(door -> Math.abs(door.getX() - cx) <= Town.SQUARE + Town.OFF && Math.abs(door.getZ() - cz) <= Town.SQUARE + Town.OFF)) continue;
                least = score;
                best = at;
            }
            if (least <= 4) break;
        }
        return best;
    }

    /** Builds a little at every town that someone is near. */
    private void work(long until) {
        List<BlockPos> doors = doors();
        for (Town t : save.towns) {
            if (t.ruin || !near(t.hearth.getX(), t.hearth.getZ(), NEAR)) continue;
            CoreView.City c = view.cities().get(t.city);
            if (c == null || !c.alive()) continue;
            t.keepOff = doors;
            boolean watched = near(t.hearth.getX(), t.hearth.getZ(), Math.max(WATCH, t.reach() + 24));
            // What a town built while nobody was there goes up at once. Only what is new is built slowly, to be seen.
            boolean behind = c.shown() - t.built() > BEHIND || t.lots.size() < 3;
            if (t.work(level, c.faction(), c.shown(), watched && !behind ? SLOW : FAST)) save.setDirty();
            if (System.nanoTime() - until > 0) return;
        }
    }

    /** Shows the people of the towns that someone is near, and takes away those of towns that nobody is near any more. */
    private void settle() {
        for (Town t : save.towns) {
            List<Dweller> here = people.computeIfAbsent(t.city, k -> new ArrayList<>());
            here.removeIf(d -> d.isRemoved());
            CoreView.City c = view.cities().get(t.city);
            boolean shown = !t.ruin && c != null && c.alive() && near(t.hearth.getX(), t.hearth.getZ(), NEAR - 32);
            if (!shown) {
                if (!near(t.hearth.getX(), t.hearth.getZ(), NEAR)) {
                    here.forEach(Dweller::discard);
                    here.clear();
                }
                continue;
            }
            keep(t, here);
            stock(t, c.faction());
            herd(t);
            List<Town.Lot> homes = t.lots.stream().filter(l -> l.finished() && l.home()).toList();
            int want = Math.min(Math.min(c.people(), MOST_SHOWN), 2 + homes.size() * PER_HOME);
            if (here.size() >= want) continue;
            // One at a time, so that a town fills up as you watch.
            Town.Lot home = homes.isEmpty() ? null : homes.get(here.size() / PER_HOME % homes.size());
            BlockPos at = home != null ? home.bedside() : t.hearth.offset(2 + here.size() % 3, 1, 3);
            if (!Ground.loaded(level, at.getX(), at.getZ())) continue;
            Dweller d = Dweller.make(level, t, c.faction(), here.size(), home);
            if (d != null) here.add(d);
        }
        people.keySet().removeIf(id -> save.town(id) == null);
    }

    /** The feet of every way up: of the doors that have been used, and under every crack that has not been yet. Only x and z count. */
    private List<BlockPos> doors() {
        List<BlockPos> out = new ArrayList<>();
        for (dev.clayfolk.under.Doors.Door d : dev.clayfolk.under.Doors.of(level.getServer()).all()) out.add(d.below());
        out.addAll(Clayfolk.cities().cracks());
        return out;
    }

    /** Every stall, the potter's and the inn get someone to keep them. */
    private void keep(Town t, List<Dweller> here) {
        for (Town.Lot l : t.lots) {
            if (!l.finished() || l.post() == null || here.stream().anyMatch(d -> d.lot() == l)) continue;
            here.stream().filter(d -> d.lot() == null).findFirst().ifPresent(d -> d.keep(l));
        }
        // Whoever keeps a stall holds up what they want for what is on the mat, while someone stands by it.
        for (Dweller d : here) {
            BlockPos mat = d.lot() == null ? null : d.lot().mat();
            if (mat == null || !(level.getBlockEntity(mat) instanceof TradeMatEntity e) || e.done() || e.offer().isEmpty()) continue;
            if (level.getNearestPlayer(mat.getX() + 0.5, mat.getY(), mat.getZ() + 0.5, 5, false) != null) d.show(e.want().copy(), 30);
        }
    }

    /** The animals of a town's herd that are about. */
    public List<dev.clayfolk.under.beast.Potbelly> herd(int city) {
        Town t = town(city);
        if (t == null || level == null) return List.of();
        return level.getEntitiesOfClass(dev.clayfolk.under.beast.Potbelly.class, new net.minecraft.world.phys.AABB(t.hearth).inflate(PASTURE + 56, 96, PASTURE + 56), b -> b.isAlive() && b.entityTags().contains(HERD_TAG + city));
    }

    /**
     * A town with a storehouse keeps potbellies: water on four legs, and they stay about the fire. One is brought at a time,
     * to the door of the storehouse, so a herd that was killed is not there again at once.
     */
    private void herd(Town t) {
        Town.Lot store = t.lots.stream().filter(l -> l.finished() && l.plan.equals("urn")).findFirst().orElse(null);
        long now = level.getGameTime();
        Long last = herded.get(t.city);
        if (store == null || last != null && now - last < HERD_EVERY || herd(t.city).size() >= HERD) return;
        BlockPos step = store.doorstep(), at = null;
        if (!Ground.loaded(level, step.getX(), step.getZ())) return;
        // On the paving before the door, or on whatever the ground is there.
        for (int dy = -1; dy <= 2 && at == null; dy++) {
            BlockPos to = step.above(dy);
            boolean firm = level.getBlockState(to.below()).isFaceSturdy(level, to.below(), net.minecraft.core.Direction.UP) && level.getFluidState(to).isEmpty();
            if (firm && level.noCollision(dev.clayfolk.under.beast.Beasts.POTBELLY.getSpawnAABB(to.getX() + 0.5, to.getY(), to.getZ() + 0.5))) at = to;
        }
        if (at == null) return;
        dev.clayfolk.under.beast.Potbelly b = dev.clayfolk.under.beast.Beasts.POTBELLY.create(level, net.minecraft.world.entity.EntitySpawnReason.EVENT);
        if (b == null) return;
        b.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.getRandom().nextFloat() * 360, 0);
        b.setPersistenceRequired();
        b.addTag(HERD_TAG + t.city);
        b.setHomeTo(t.hearth, PASTURE);
        level.addFreshEntity(b);
        herded.put(t.city, now);
    }

    /** Somebody killed an animal. If it was a town's, the town thinks of it as it does of theft, and worse. */
    public boolean herdFell(net.minecraft.world.entity.LivingEntity fell, ServerPlayer by) {
        if (level == null || fell.level() != level || !(fell instanceof dev.clayfolk.under.beast.Potbelly)) return false;
        for (String tag : fell.entityTags()) {
            if (!tag.startsWith(HERD_TAG)) continue;
            try {
                int city = Integer.parseInt(tag.substring(HERD_TAG.length()));
                if (by != null) deed(by, city, "steal", 2);
                herded.put(city, level.getGameTime());
                return true;
            } catch (NumberFormatException e) {
                return false;
            }
        }
        return false;
    }

    /** Lays goods out on the mats of the stalls, and again a while after they were sold or taken. */
    private void stock(Town t, int faction) {
        long now = level.getGameTime();
        for (Town.Lot l : t.lots) {
            BlockPos m = l.finished() ? l.mat() : null;
            if (m == null || !Ground.loaded(level, m.getX(), m.getZ())) continue;
            Long due = restock.get(m);
            if (!level.getBlockState(m).is(FolkContent.TRADE_MAT)) {
                // Somebody took the mat.
                if (due == null) restock.put(m.immutable(), now + RESTOCK);
                if (due == null || now < due || !Raise.free(level, m)) continue;
                level.setBlock(m, FolkContent.TRADE_MAT.defaultBlockState(), net.minecraft.world.level.block.Block.UPDATE_ALL);
            }
            if (!(level.getBlockEntity(m) instanceof TradeMatEntity e)) continue;
            boolean empty = e.offer().isEmpty() || e.done() || !e.lasting();
            if (!empty) continue;
            if (e.done() && due == null) {
                restock.put(m.immutable(), now + RESTOCK);
                continue;
            }
            if (due != null && now < due) continue;
            Wares.Swap swap = Wares.pick(Faction.of(faction).style().ordinal(), level.getRandom());
            e.stock(t.city, swap.give().copy(), swap.want().copy());
            restock.remove(m);
        }
    }

    // ---- What players do ----

    private void cityAct(String kind, int city, Object... more) {
        JsonObject o = new JsonObject();
        o.addProperty("act", kind);
        o.addProperty("city", city);
        for (int i = 0; i < more.length; i += 2) {
            if (more[i + 1] instanceof Number n) o.addProperty((String) more[i], n);
            else o.addProperty((String) more[i], (String) more[i + 1]);
        }
        acts.add(o);
    }

    /** Someone saw a player do something. A sister town's city above hears of it too. */
    /**
     * Somebody did the Soft a good turn far from any town: freed one of theirs from the Legion, or broke a fort.
     * The towns of that colour hear of it as of a gift, or all towns for -1. If no town has that colour, the nearest hears.
     */
    public void thank(ServerPlayer player, int faction, int weight) {
        if (view == null || level == null) return;
        CoreView.Brief nearest = null;
        boolean any = false;
        for (CoreView.Brief b : view.all()) {
            if (!b.alive()) continue;
            if (faction < 0 || b.faction() == faction) {
                deed(player, b.id(), "gift", weight);
                any = true;
            }
            double far = Math.hypot(worldX(b.x()) - player.getX(), worldZ(b.z()) - player.getZ());
            if (nearest == null || far < Math.hypot(worldX(nearest.x()) - player.getX(), worldZ(nearest.z()) - player.getZ())) nearest = b;
        }
        if (!any && nearest != null) deed(player, nearest.id(), "gift", weight);
    }

    /** The Legion walked one of a town's people off. The town has one fewer until they are brought back. */
    public void taken(int city) {
        if (core != null) cityAct("borrow", city, "count", 1);
    }

    /** Someone who was taken is home again. */
    public void home(int city) {
        if (core != null) cityAct("join", city, "count", 1);
    }

    public void deed(ServerPlayer player, int city, String deed, int weight) {
        if (core == null) return;
        cityAct("deed", city, "player", player.getStringUUID(), "deed", deed, "weight", weight);
        TownSave.Sister s = save.sisterAt(city);
        if (s != null) Clayfolk.cities().echo(s.above(), player.getStringUUID(), deed, weight);
    }

    /** Something a player did at a city above. If it has a sister town, that counts there as well. */
    public void echo(int above, String player, String deed, int weight) {
        if (core == null) return;
        TownSave.Sister s = save.sisterOf(above);
        if (s != null && s.below() >= 0) cityAct("deed", s.below(), "player", player, "deed", deed, "weight", weight);
    }

    /** A player paid what the mat of a stall asked for. */
    public void traded(ServerPlayer player, TradeMatEntity mat) {
        if (level == null || player.level() != level) return;
        BlockPos at = mat.getBlockPos();
        // Tossed over to them, as above.
        Vec3 from = Vec3.atBottomCenterOf(at).add(0, 0.3, 0), way = player.position().subtract(from).scale(0.13);
        level.addFreshEntity(new ItemEntity(level, from.x, from.y, from.z, mat.offer().copy(), way.x, 0.2, way.z));
        level.playSound(null, at, SoundEvents.DECORATED_POT_INSERT, SoundSource.NEUTRAL, 0.8f, 1.3f);
        deed(player, mat.city(), "trade", 1);
        if (mat.want().is(Items.CLAY_BALL)) cityAct("give", mat.city(), "pieces", mat.want().getCount() * BALL);
        restock.put(at.immutable(), level.getGameTime() + RESTOCK);
    }

    /** A player took a mat of a stall with the goods still on it. */
    public void stolen(ServerPlayer player, TradeMatEntity mat) {
        if (level != null && player.level() == level && !mat.done() && !mat.offer().isEmpty()) deed(player, mat.city(), "steal", 1);
    }

    /** A player turned to one of the people of a town. What comes back is the picture they hold up in answer. */
    ItemStack talk(Dweller d, ServerPlayer p) {
        Town t = d.town();
        Town.Lot l = d.lot();
        CoreView.City c = t == null || view == null ? null : view.cities().get(t.city);
        ItemStack banner = new ItemStack(Items.BANNER.pick(Faction.of(d.getFaction()).dye));
        if (c == null || l == null) return banner;
        return switch (l.plan) {
            case "wheel" -> potter(d, p, t);
            case "teapot" -> gossip(d, p, c);
            default -> level.getBlockEntity(l.mat() == null ? d.blockPosition() : l.mat()) instanceof TradeMatEntity e && !e.done() && !e.offer().isEmpty() ? e.want().copy() : banner;
        };
    }

    /**
     * The potter mends a clay person held out to them, shapes them again in a better clay if the other hand holds
     * enough of it, and shapes a new one of the town's colour for enough clay of any kind they know. Nobody who is baked
     * can be helped: they hold up a brick for that.
     */
    private ItemStack potter(Dweller d, ServerPlayer p, Town t) {
        ItemStack held = p.getMainHandItem(), other = p.getOffhandItem();
        if (held.is(FolkContent.COMPANION)) {
            Rider r = CompanionItem.rider(held);
            if (r.baked()) return new ItemStack(Items.BRICK);
            int clay = clayOf(other);
            if (clay > r.clay() && other.getCount() >= RESHAPE) {
                other.consume(RESHAPE, p);
                p.setItemInHand(InteractionHand.MAIN_HAND, CompanionItem.stack(r.withClay(clay)));
                deed(p, t.city, "trade", 1);
            } else if (r.health() < r.most()) {
                p.setItemInHand(InteractionHand.MAIN_HAND, CompanionItem.stack(r.whole()));
            } else {
                return held.copy();
            }
            level.playSound(null, d.blockPosition(), SoundEvents.DECORATED_POT_INSERT, SoundSource.NEUTRAL, 0.9f, 1.2f);
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.HEART, d.getX(), d.getY() + 2.1, d.getZ(), 3, 0.3, 0.2, 0.3, 0);
            return p.getMainHandItem().copy();
        }
        int clay = clayOf(held);
        if (clay >= 0 && held.getCount() >= SHAPE) {
            held.consume(SHAPE, p);
            // One of nobody's city: a town below is no city above, and a clay person remembers which they came from.
            ItemStack made = CompanionItem.stack(new Rider(Rider.nameFor(level.getRandom().nextInt(1 << 20)), d.getFaction(), -1, Rider.MAX_HEALTH).withClay(clay));
            p.getInventory().placeItemBackInInventory(made.copy(), net.minecraft.util.Prediction.SERVER_ONLY);
            level.playSound(null, d.blockPosition(), SoundEvents.DECORATED_POT_INSERT, SoundSource.NEUTRAL, 0.9f, 0.9f);
            deed(p, t.city, "trade", 1);
            return made;
        }
        return new ItemStack(Items.CLAY_BALL, SHAPE);
    }

    /** Which clay a clay person can be made of this is a ball of, or -1. */
    private static int clayOf(ItemStack balls) {
        return balls.is(Items.CLAY_BALL) ? Rider.CLAY : balls.is(dev.clayfolk.under.Clays.UMBER.ball) ? Rider.UMBER : balls.is(dev.clayfolk.under.Clays.GROG.ball) ? Rider.GROG
                : balls.is(dev.clayfolk.under.Clays.IRONCLAY.ball) ? Rider.IRONCLAY : balls.is(dev.clayfolk.under.Clays.KAOLIN.ball) ? Rider.KAOLIN : -1;
    }

    /** What the keeper of the inn has heard, one picture for each time they are asked. */
    private ItemStack gossip(Dweller d, ServerPlayer p, CoreView.City c) {
        List<ItemStack> all = new ArrayList<>();
        // Beds, for whoever comes by.
        all.add(new ItemStack(Items.BED.pick(Faction.of(c.faction()).dye)));
        if (c.campaign() != null) {
            all.add(new ItemStack(Items.IRON_SWORD));
            all.add(new ItemStack(Items.BANNER.pick(Faction.of(faction(c.campaign().target())).dye)));
        }
        for (CoreView.Truce t : view.truces()) {
            if (t.a() != c.id() && t.b() != c.id()) continue;
            all.add(new ItemStack(t.ally() ? Items.POPPY : Items.FEATHER));
            all.add(new ItemStack(Items.BANNER.pick(Faction.of(faction(t.a() == c.id() ? t.b() : t.a())).dye)));
        }
        if (c.hungry() > 0) all.add(new ItemStack(Items.BOWL));
        if (save.sisterAt(c.id()) != null) all.add(new ItemStack(Items.LADDER));
        CoreView.Relation r = c.relations().get(p.getStringUUID());
        if (r != null) all.add(new ItemStack(r.trust() >= 40 ? Items.EMERALD : r.trust() >= 0 ? Items.CLAY_BALL : Items.FLINT));
        return all.get(d.asked() % all.size());
    }

    // ---- Sister towns ----

    /** Every city above whose mine broke through gets a town of its own colour near the foot of its door, and that town takes its word for people. */
    private void sisters() {
        Cities above = Clayfolk.cities();
        for (Cities.Breach b : above.breaches()) {
            // What the city thinks is only known here while a player is near it, so it is kept for when its town is ready to hear it.
            Map<String, Integer> trust = above.trusts(b.city());
            if (trust != null) word.put(b.city(), trust);
            adopt(b, word.get(b.city()));
        }
    }

    /**
     * One step towards a sister town for this city: asks the simulation for it, then finds which town it became, then
     * tells it how far its city trusts each player, once that is known here.
     */
    void adopt(Cities.Breach b, Map<String, Integer> trust) {
        TownSave.Sister s = save.sisterOf(b.city());
        if (s == null) {
            int[] at = aside(b.crack());
            if (at == null) return;
            JsonObject o = new JsonObject();
            o.addProperty("act", "found");
            o.addProperty("x", at[0]);
            o.addProperty("z", at[1]);
            o.addProperty("count", SISTER);
            o.addProperty("faction", b.faction());
            acts.add(o);
            save.sisters.add(new TownSave.Sister(b.city(), -1, at[0], at[1], false));
            save.setDirty();
            return;
        }
        if (s.below() < 0) {
            for (CoreView.Brief x : view.all()) {
                if (!x.alive() || x.faction() != b.faction() || Math.abs(x.x() - s.x()) > 2 || Math.abs(x.z() - s.z()) > 2 || save.sisterAt(x.id()) != null) continue;
                s = new TownSave.Sister(s.above(), x.id(), s.x(), s.z(), false);
                save.sisters.set(save.sisters.indexOf(save.sisterOf(b.city())), s);
                save.setDirty();
                break;
            }
        }
        if (s.below() >= 0 && !s.told() && trust != null) {
            int town = s.below();
            trust.forEach((player, much) -> cityAct("heard", town, "player", player, "trust", much));
            save.sisters.set(save.sisters.indexOf(s), new TownSave.Sister(s.above(), s.below(), s.x(), s.z(), true));
            save.setDirty();
        }
    }

    /** Where on the map below to ask for the town of a city whose crack is here: a little aside of where people come out, on wet land if there is any. */
    private int[] aside(BlockPos crack) {
        int[][] ways = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}, {1, 1}, {-1, 1}, {1, -1}, {-1, -1}};
        int[] dry = null;
        for (int[] w : ways) {
            int wx = crack.getX() + w[0] * ASIDE * SCALE, wz = crack.getZ() + w[1] * ASIDE * SCALE;
            int x = Math.floorDiv(wx, SCALE) + size / 2, z = Math.floorDiv(wz, SCALE) + size / 2;
            if (x < 20 || z < 20 || x >= size - 20 || z >= size - 20) continue;
            Lands.Land l = lands.land(wx, wz);
            if (l == Lands.Land.GREAT_KILN || l == Lands.Land.KILNLANDS) continue;
            boolean wet = (l == Lands.Land.SLIPMARSH || l == Lands.Land.COIL_DOWNS) && lands.height(wx, wz) >= Lands.SLIP;
            if (wet) return new int[] {x, z};
            if (dry == null) dry = new int[] {x, z};
        }
        return dry;
    }

    /** The town below of a city above, or -1: not founded yet, or the city has no door. */
    public int sister(int above) {
        TownSave.Sister s = save.sisterOf(above);
        return s == null ? -1 : s.below();
    }

    /** The people of a town who are in the world now. */
    public List<Dweller> people(int city) {
        return people.getOrDefault(city, List.of());
    }

    /** For {@code /clayfolk below}. */
    public String describe(ServerPlayer p) {
        if (level == null) return "This world has no land below";
        if (core == null) return "The towns below are paused: " + paused;
        long alive = view.all().stream().filter(CoreView.Brief::alive).count();
        StringBuilder out = new StringBuilder("Below, day " + view.now() / 24_000 + ": " + alive + " towns, " + core.status().people() + " people. Game time used per tick: "
                + String.format(java.util.Locale.ROOT, "%.2f", cost()) + " ms");
        CoreView.Brief best = p == null ? null : nearestAlive(p.getX(), p.getZ());
        if (best != null) {
            Vec3 at = where(best);
            out.append("\nThe nearest town is ").append(dev.clayfolk.city.Faction.of(best.faction()).cityName(best.id())).append(", ").append(best.people()).append(" people, at ")
                    .append((int) at.x).append(" ").append((int) at.z).append(save.town(best.id()) == null ? ". It is built when someone comes within " + NEAR + " blocks" : ". It stands");
        }
        return out.toString();
    }

    /** The living town nearest to here, built or not, or null. */
    public CoreView.Brief nearestAlive(double x, double z) {
        CoreView.Brief best = null;
        double least = Double.MAX_VALUE;
        if (view == null) return null;
        for (CoreView.Brief b : view.all()) {
            Vec3 at = where(b);
            double far = Math.hypot(at.x - x, at.z - z);
            if (b.alive() && far < least) {
                least = far;
                best = b;
            }
        }
        return best;
    }

    /** Where to stand to see the town nearest to here, or null. */
    public BlockPos way(double x, double z) {
        CoreView.Brief b = nearestAlive(x, z);
        if (b == null) return null;
        Vec3 at = where(b);
        return BlockPos.containing(at.x, lands.height((int) at.x, (int) at.z) + 2, at.z + Town.SQUARE - 2);
    }

    /** For trying things out: lets {@code days} pass below. */
    public boolean skip(int days) {
        return core != null && core.tick(days * 24_000);
    }

    /** The day it is below, and how many ticks the simulation still has to catch up. */
    public long day() {
        return view == null ? 0 : view.now() / 24_000;
    }

    public long behind() {
        return core == null ? 0 : core.status().behind();
    }

    /** For tests: tells the simulation something, as {@code Cities.cityAct} does above. */
    public boolean act(String json) {
        return core != null && insist(() -> core.act(json) ? Boolean.TRUE : null);
    }
}

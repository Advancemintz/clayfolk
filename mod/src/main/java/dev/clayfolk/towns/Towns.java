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
            long now = level.getGameTime();
            if (now % 20 == 4) look();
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
                least = score;
                best = at;
            }
            if (least <= 4) break;
        }
        return best;
    }

    /** Builds a little at every town that someone is near. */
    private void work(long until) {
        for (Town t : save.towns) {
            if (t.ruin || !near(t.hearth.getX(), t.hearth.getZ(), NEAR)) continue;
            CoreView.City c = view.cities().get(t.city);
            if (c == null || !c.alive()) continue;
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

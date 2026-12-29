package dev.clayfolk.city;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.clayfolk.Clayfolk;
import dev.clayfolk.bridge.ClayCore;
import dev.clayfolk.folk.CompanionItem;
import dev.clayfolk.folk.FolkContent;
import dev.clayfolk.folk.Found;
import dev.clayfolk.folk.GolemMob;
import dev.clayfolk.folk.Heart;
import dev.clayfolk.folk.Rider;
import dev.clayfolk.folk.SoldierMob;
import dev.clayfolk.folk.TradeMatEntity;
import dev.clayfolk.folk.Voices;
import dev.clayfolk.mini.MiniBlockEntity;
import dev.clayfolk.mini.MiniContent;
import dev.clayfolk.net.Packets;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Runs the city simulation alongside one Minecraft server and shows the parts
 * of it that players are near. If the core cannot load or fails, cities pause
 * and the game carries on.
 */
public final class Cities {
    /** How far from a player a city becomes real, and how far it is still sent. */
    private static final int NEAR = 112, SENT = 160;
    private static final int LAND_CELLS = 100, LOOK_EVERY = 10, DAY = 24_000;
    /** The most time a tick may spend on catching up with buildings, and on one of the {@link #bigJobs}. */
    private static final long BUILD_NANOS = 1_500_000, SLICE_NANOS = 1_000_000;
    /** The same for finding out where everyone in a city is. The first time all their ways have to be found, which takes far longer. */
    private static final long LOOK_NANOS = 4_000_000;
    /** What a great city is called, after the stages. */
    private static final int GREAT = 5;
    /** From this much trust on they speak about their plans. */
    private static final int TOLD = 15;
    /** How far off a seep may be for a city to know of it, and the eight ways it can lie. */
    private static final int KNOWN_SEEP = 1200;
    private static final String[] WAYS = {"north", "north_east", "east", "south_east", "south", "south_west", "west", "north_west"};
    private static final int BALL = 16, BLOCK = 64, SLAIN_BALLS = 2;
    /** The stage from which they think of golems, and how many hearts for those they keep. The core has the same number. */
    private static final int TOWN = 3, HEARTS = 3;

    private ClayCore core;
    private String paused = "no world is running";
    private ServerLevel level;
    private ClaySave save;
    private int size;
    private CoreView view = CoreView.EMPTY;
    private final WorldRules rules = new WorldRules();
    /** Every tick asked for so far. The core may be a moment behind. */
    private long clock;
    private long lastDaytime = -1;
    private JsonArray acts = new JsonArray();
    /** The last each player was told about each city. */
    private final Map<UUID, Map<Integer, Packets.City>> sent = new HashMap<>();
    /** The map of each city that a player has. */
    private final Map<UUID, Map<Integer, Streets>> maps = new HashMap<>();
    /** Places that were all water, and soldiers already struck this moment. */
    private final Set<Integer> nowhere = new HashSet<>();
    private final Set<Long> struck = new HashSet<>();
    private boolean raining;
    private final Pace pace = new Pace();
    /** The path being looked for, and who it is for. */
    private Route.Search search;
    private Site searcher;
    private int searchedHolding, searchedDeposit;
    private Builder.Survey survey;
    private Pit.Opening opening;
    private final Director director = new Director(this);
    private final Post post = new Post(this);
    private final Visitors visitors = new Visitors(this, director, post);
    private final Escort escort = new Escort();
    private final Wildlife wildlife = new Wildlife(this);
    private final Walls walls = new Walls(this);
    private final Gates gates = new Gates(this);
    private final Boxed boxed = new Boxed(this);
    private final Roads roads = new Roads(this);
    private final Rack rack = new Rack();
    private final Kilns kilns = new Kilns();
    /** How the last kiln party that reached a city a player has seen ended, for tests. */
    String kilned;
    private final KilnParties parties = new KilnParties(new KilnParties.Core() {
        @Override
        public Vec3 place(long x, long z) {
            return Cities.this.place(x, z);
        }

        @Override
        public String name(int city) {
            return city >= 0 && city < view.all().size() ? Cities.this.name(city) : null;
        }

        @Override
        public void strike(int party, int n) {
            if (core == null) return;
            JsonObject o = act("strike");
            o.addProperty("party", party);
            o.addProperty("n", n);
            acts.add(o);
        }
    });
    private final Flags flags = new Flags();
    private final Sides sides = new Sides();
    private final Mine mines = new Mine();
    private final Waker wakers = new Waker();
    private final Loans loans = new Loans(this);
    private final Brigade brigade = new Brigade(this);
    private final Sights sights = new Sights(this);
    private final Wonders wonders = new Wonders(this);
    private final Cradle cradles = new Cradle();
    private Hunts hunts = new Hunts(this, new ArrayList<>());
    private AvatarWork labour = new AvatarWork(this, this::cityAct, new ArrayList<>());
    private Interpreters interpreters = new Interpreters(this, new ArrayList<>());
    private final Altars altars = new Altars(this);
    /** The highest stage already written down, for each city. */
    private final Map<Integer, Integer> highest = new HashMap<>();
    private final Map<Integer, Integer> born = new HashMap<>();
    private final Envoys envoys = new Envoys(this);
    private final Outposts outposts = new Outposts(this);
    private final Seeps seeps = new Seeps(this);
    private final Map<UUID, Packets.Envoys> toldOfEnvoys = new HashMap<>();

    // ---- Starting, stopping and saving ----

    public void start(MinecraftServer server) {
        stop();
        level = server.overworld();
        try {
            // Half the processors, so the game always has room.
            int threads = Math.max(1, Runtime.getRuntime().availableProcessors() / 2);
            String config = readBalance();
            size = mapSize(config);
            save = new ClaySave(); // in case the real one cannot be read
            save = SaveGuard.read(level);
            labour = new AvatarWork(this, this::cityAct, save.digs);
            hunts = new Hunts(this, save.grudges);
            interpreters = new Interpreters(this, save.interpreters);
            boolean fresh = save.core.length == 0;
            if (fresh) save.origin = level.getRespawnData().pos();
            core = ClayCore.start(config, ClayCore.how(level.getSeed(), threads, fresh ? land() : ""), save.core);
            view = ready();
            rules.forget();
            tellRules();
            // Their mornings are Minecraft's mornings.
            if (fresh) core.tick((int) Math.floorMod(level.getDefaultClockTime(), (long) DAY));
            clock = core.status().wantedTick();
            Clayfolk.LOG.info("Clayfolk core started at day {}", clock / DAY);
        } catch (IOException | IllegalStateException e) {
            save.freeze();
            pause(e.getMessage(), e);
        }
    }

    /** Does everything once before anyone is playing, because the first time is slow while Java gets going. */
    private CoreView ready() {
        Builder.ready();
        Soldier someone = new Soldier(0, 0, Soldier.REST, -1, 0, 0, 1);
        Scene nowhere = new Scene(-1, 0, 0, BlockPos.ZERO, 0, 0, false, Vec3.ZERO, Vec3.ZERO, List.of(new Scene.Home(BlockPos.ZERO, Scene.Home.HERE, List.of(new Scene.Door(Vec3.ZERO, List.of(), false)))), Map.of(0, new Route(List.of(Vec3.ZERO), true, true)), null, 0, 0, Around.NOTHING);
        nowhere.pose(someone, 0);
        Packets.write(nowhere, List.of(someone));
        new MiniBlockEntity(BlockPos.ZERO, MiniContent.MINI_BLOCK.defaultBlockState());
        // Made, but never put in the world.
        FolkContent.SOLDIER.create(level, EntitySpawnReason.LOAD);
        for (Critter k : Critter.values()) k.make(level);
        for (GolemMob.Kind k : GolemMob.Kind.values()) k.type().create(level, EntitySpawnReason.LOAD);
        EntityTypes.ITEM_DISPLAY.create(level, EntitySpawnReason.LOAD);
        EntityTypes.BLOCK_DISPLAY.create(level, EntitySpawnReason.LOAD);
        return CoreView.parse(insist(() -> core.view("{\"cities\":[0],\"spots\":[],\"range\":0}")));
    }

    public void stop() {
        if (core == null) return;
        long tick = core.status().tick();
        close();
        wonders.forget();
        cradles.forget();
        altars.forget();
        rack.clear();
        kilns.clear();
        flags.clear();
        sides.clear();
        mines.clear();
        wakers.clear();
        loans.clear();
        brigade.clear();
        highest.clear();
        born.clear();
        paused = "no world is running";
        Clayfolk.LOG.info("Clayfolk core stopped at tick {}", tick);
    }

    /** Puts the whole simulation into the world save. */
    public void store() {
        if (core == null) return;
        try {
            walls.flush();
            insist(() -> flush() ? Boolean.TRUE : null);
            save.core = insist(core::save);
            save.setDirty();
        } catch (IllegalStateException e) {
            pause(e.getMessage(), e);
        }
    }

    private static <T> T insist(Supplier<T> ask) {
        long limit = System.nanoTime() + 20_000_000_000L;
        while (true) {
            T answer = ask.get();
            if (answer != null) return answer;
            if (System.nanoTime() > limit) throw new IllegalStateException("the simulation did not answer in time");
            try {
                Thread.sleep(1);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("interrupted while waiting for the simulation");
            }
        }
    }

    private void pause(String reason, Throwable cause) {
        close();
        paused = reason;
        Clayfolk.LOG.error("Clayfolk cities are paused: {}", reason, cause);
    }

    /** Takes down what clients still show, or paused cities would stand there frozen. */
    private void forget() {
        sent.forEach(this::forget);
        for (UUID id : toldOfEnvoys.keySet()) {
            ServerPlayer p = level.getServer().getPlayerList().getPlayer(id);
            if (p != null && ServerPlayNetworking.canSend(p, Packets.Envoys.TYPE)) ServerPlayNetworking.send(p, new Packets.Envoys(0, Trip.write(List.of())));
        }
        toldOfEnvoys.clear();
    }

    private void forget(UUID id, Map<Integer, Packets.City> had) {
        ServerPlayer p = level.getServer().getPlayerList().getPlayer(id);
        if (p == null || !ServerPlayNetworking.canSend(p, Packets.Gone.TYPE)) return;
        for (int city : had.keySet()) ServerPlayNetworking.send(p, new Packets.Gone(city));
    }

    private void close() {
        forget();
        view = CoreView.EMPTY;
        acts = new JsonArray();
        sent.clear();
        maps.clear();
        nowhere.clear();
        struck.clear();
        post.clear();
        visitors.clear();
        escort.clear();
        director.clear();
        wildlife.clear();
        walls.clear();
        boxed.clear();
        roads.clear();
        envoys.clear();
        outposts.clear();
        seeps.clear();
        labour.clear();
        hunts.clear();
        raining = false;
        search = null;
        searcher = null;
        survey = null;
        opening = null;
        pace.clear();
        lastDaytime = -1;
        if (core == null) return;
        ClayCore c = core;
        core = null;
        c.close();
    }

    public static String readBalance() throws IOException {
        try (InputStream in = Cities.class.getResourceAsStream("/clayfolk/balance.toml")) {
            if (in == null) throw new IOException("This Clayfolk jar does not include its balance file");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static int mapSize(String config) throws IOException {
        var m = java.util.regex.Pattern.compile("(?m)^size\\s*=\\s*(\\d+)").matcher(config);
        if (!m.find()) throw new IOException("The balance file has no map size");
        return Integer.parseInt(m.group(1));
    }

    /** Which parts of the map are land, one '1' or '0' for each square. */
    private String land() {
        var biomes = level.getChunkSource().getGenerator().getBiomeSource().createUncachedResolver(level.getChunkSource().randomState());
        StringBuilder out = new StringBuilder(LAND_CELLS * LAND_CELLS);
        int cell = size / LAND_CELLS, y = level.getSeaLevel() >> 2;
        for (int z = 0; z < LAND_CELLS; z++) {
            for (int x = 0; x < LAND_CELLS; x++) {
                var b = biomes.getNoiseBiome(worldX(x * cell + cell / 2) >> 2, y, worldZ(z * cell + cell / 2) >> 2);
                out.append(b.is(BiomeTags.IS_OCEAN) || b.is(BiomeTags.IS_RIVER) ? '0' : '1');
            }
        }
        return out.toString();
    }

    /** Where a seep of the core's is in the world. Its height is not known until it is laid. */
    BlockPos seepAt(CoreView.Seep s) {
        return new BlockPos(worldX(s.x()), 0, worldZ(s.z()));
    }

    /**
     * The nearest place where clay people come up, laid or not, or null if there is none within {@code range}. One that is
     * laid is where its seep is, at its real height.
     */
    public BlockPos nearestSeep(double x, double z, double range) {
        if (core == null) return null;
        BlockPos best = null;
        double least = range;
        for (CoreView.Seep seep : view.seeps()) {
            BlockPos at = save.seeps.stream().filter(l -> l.id() == seep.id()).map(Seeps.Laid::top).findFirst().orElseGet(() -> seepAt(seep));
            double far = Math.hypot(at.getX() + 0.5 - x, at.getZ() + 0.5 - z);
            if (far < least) {
                least = far;
                best = at;
            }
        }
        return best;
    }

    /** A city whose mine broke through, and the crack by its mine. */
    public record Breach(int city, int faction, BlockPos crack) {}

    /** Every city that has a door of its own to the land below. */
    public List<Breach> breaches() {
        List<Breach> out = new ArrayList<>();
        if (core == null) return out;
        for (Seeps.Laid l : save.seeps) {
            Site s = l.breach() ? site(-1 - l.id()) : null;
            if (s != null && !s.ruin) out.add(new Breach(s.city, s.faction, l.crack()));
        }
        return out;
    }

    /** Every crack in the ground, of a well or of a city: below, people come out at the same place on the map. */
    public List<BlockPos> cracks() {
        return core == null ? List.of() : save.seeps.stream().map(Seeps.Laid::crack).toList();
    }

    /** What every city that is near enough to a player to be known here thinks of each player it knows. Dead cities think nothing. */
    public Map<Integer, Map<String, CoreView.Relation>> relations() {
        Map<Integer, Map<String, CoreView.Relation>> out = new HashMap<>();
        if (view != null) view.cities().forEach((id, c) -> out.put(id, c.alive() ? c.relations() : Map.of()));
        return out;
    }

    /** How far each player it knows is trusted by a city, or null while nobody is near enough for that to be known here. */
    public Map<String, Integer> trusts(int city) {
        CoreView.City c = view == null ? null : view.cities().get(city);
        if (c == null) return null;
        Map<String, Integer> out = new HashMap<>();
        c.relations().forEach((player, r) -> out.put(player, r.trust()));
        return out;
    }

    /** Something a player did at this city's sister town below. It counts here as well. */
    public void echo(int city, String player, String deed, int weight) {
        cityAct("deed", city, "player", player, "deed", deed, "weight", weight);
    }

    /** Every seep and breach that is in the ground. */
    List<Seeps.Laid> laidSeeps() {
        return List.copyOf(save.seeps);
    }

    String seepState() {
        return view.seeps().size() + " open, " + seeps.state();
    }

    /** Whether a seep is in the ground at this spot, as {@link #nearestSeep} gives it. */
    boolean laidSeep(BlockPos top) {
        return save.seeps.stream().anyMatch(l -> !l.breach() && l.top().equals(top));
    }

    private int worldX(long x) {
        return (int) (x - size / 2 + save.origin.getX());
    }

    /** The living city of a faction that is nearest to here, or -1. */
    int nearest(int faction, BlockPos at) {
        return view.all().stream().filter(b -> b.alive() && b.faction() == faction)
                .min(Comparator.comparingDouble(b -> Math.hypot(worldX(b.x()) - at.getX(), worldZ(b.z()) - at.getZ()))).map(CoreView.Brief::id).orElse(-1);
    }

    long coreX(int x) {
        return (long) x - save.origin.getX() + size / 2;
    }

    long coreZ(int z) {
        return (long) z - save.origin.getZ() + size / 2;
    }

    private int worldZ(long z) {
        return (int) (z - size / 2 + save.origin.getZ());
    }

    // ---- Every tick ----

    public void tick() {
        if (core == null) return;
        pace.begin();
        run();
        pace.end();
        if (pace.last() > 100) Clayfolk.LOG.warn("A tick took {} ms:{}", Math.round(pace.last()), pace.parts());
    }

    /** How much of the game's own time this has used since the world opened. */
    public Pace pace() {
        return pace;
    }

    private void run() {
        try {
            long daytime = level.getDefaultClockTime(), jumped = lastDaytime < 0 ? 1 : daytime - lastDaytime;
            lastDaytime = daytime;
            tellRules();
            // Sleeping through the night passes the same time for them.
            int steps = jumped == 0 || jumped == 1 ? 1 : steps(jumped);
            advance(steps);
            if (core == null) return;
            flush();
            pace.lap("passing messages on");
            long now = level.getGameTime();
            if (now % LOOK_EVERY == 0) look();
            bigJobs();
            long until = System.nanoTime() + BUILD_NANOS;
            for (Site s : sites()) {
                CoreView.City c = view.cities().get(s.city);
                if (c == null || !c.alive() || s.ruin || !loaded(s.center, Builder.RADIUS)) continue;
                int lost = Repair.work(level, s, c.damage(), c.perClay(), now);
                if (lost > 0) cityAct("damage", s.city, "pieces", lost);
                Builder.work(level, s, c, until);
                pace.lap("building");
                int holes = walls.work(level, s, c, now);
                if (holes > 0) cityAct("hole", s.city, "pieces", holes);
                pace.lap("walls");
                roads.work(level, s, c.stage(), now);
                pace.lap("streets");
                if (now % 10 == 5) route(s, c);
                pace.lap("finding paths");
                if (now % 20 == 7) collect(s);
                if (now % 6 == 0) Builder.paint(level, s);
                Bridges.work(level, s, now);
                Jetty.work(level, s, save.roads, c.stage(), now);
                if (now % 20 == 9) Builder.statue(level, s, c, altars.any(s), view.now(), now);
                for (CoreView.Wonder w : c.wonders()) {
                    int chipped = wonders.work(level, s, w, now);
                    if (chipped > 0) cityAct("chip", s.city, "pieces", chipped, "kind", w.kind().id());
                }
                int trodden = cradles.work(level, s, c.pit(), now);
                if (trodden > 0) cityAct("spoil", s.city, "pieces", trodden);
                wonders.show(level, s, c, now);
                if (now % 20 == 3) altars.work(level, s, c, now);
                if (now % 20 == 13) rack.show(level, s, c.tools());
                if (now % 20 == 14) kilns.show(level, s, c.kiln(), now);
                if (now % 20 == 15) flags.show(level, s, view);
                wakers.show(level, s, c.tools().lump(), mines.at(s.city), mines.way(s.city), clock);
                if (now % 20 == 17) mines.show(level, s, c.tools().mine());
                if (now % 20 == 17 && c.tools().mine().breach() && Seeps.breach(level, s.city, mines.at(s.city), save.seeps)) save.setDirty();
                if (now % 7 == 0) smoke(s);
                pace.lap("gifts and drawings");
            }
            if (outposts.work(level, save.outposts, roads, now, until)) save.setDirty();
            if (now % 7 == 0) for (Outposts.Camp c : save.outposts) if (c.now != null && c.now.open()) smoke(c.site);
            pace.lap("outposts");
            if (now % 7 == 0) SignalFires.burn(level, sites(), longWalls(), view.fires());
            if (now % 5 == 3) stomp();
            pace.lap("feet");
            if (now % 40 == 31) seeps.think(level, save.seeps, view.seeps());
            if (now % Seeps.WELLS_UP == 173 && WorldRules.acts.applyAsInt(level.getServer()) >= 5) seeps.wellUp(level, save.seeps);
            if (now % 20 == 9) parties.think(level, view.parties());
            if (now % 20 == 11) director.think();
            if (now % 20 == 11) post.think();
            if (now % 20 == 11) visitors.think(level);
            if (now % 20 == 11) interpreters.think();
            if (now % 20 == 11) loans.think();
            if (now % 20 == 15) sights.think(level);
            if (now % 10 == 3) brigade.think();
            director.tick();
            post.tick();
            pace.lap("dealing with players");
            labour.tick(level, now);
            hunts.tick(level, now);
            if (now % 10 == 7) escorts(now);
            pace.lap("avatars at work");
            pace.lap("dealing with players");
            wildlife.tick(level);
            pace.lap("wildlife");
            walls.tick();
            pace.lap("long walls");
            gates.tick(level);
            pace.lap("gates");
            roads.tick(level, save.roads);
            pace.lap("roads");
        } catch (IllegalStateException e) {
            pause(e.getMessage(), e);
        }
    }

    /** Turning the clock back, or forward by days, still leaves their mornings at Minecraft's mornings. */
    private static int steps(long jumped) {
        return jumped > 1 && jumped <= DAY ? (int) jumped : Math.max(1, (int) Math.floorMod(jumped, (long) DAY));
    }

    /** A thin column over the fire, so there is something to walk towards. */
    private void smoke(Site s) {
        for (ServerPlayer p : level.players()) {
            if (s.distanceTo(p.getX(), p.getZ()) > SENT) continue;
            for (BlockPos f : s.fires()) level.sendParticles(p, net.minecraft.core.particles.ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, true, true,
                    f.getX() + 0.5, f.getY() + 0.5, f.getZ() + 0.5, 0, 0, 1, 0, 0.09);
        }
    }

    private void advance(int steps) {
        if (core.tick(steps)) clock += steps;
        else pause("the simulation stopped after an internal error", null);
    }

    /** Before the next step, so that no time passes under the old ones. */
    private void tellRules() {
        if (rules.tell(level, acts::add)) flush();
    }

    /** Lets time pass for the clay people alone. */
    public boolean skip(int days) {
        if (core == null) return false;
        tellRules();
        flush(); // what was asked for before happens before
        advance(days * DAY);
        return core != null;
    }

    /** Lets time pass until a tick of {@link #clock}, for tests. */
    public void skipTo(long when) {
        if (core != null && when > clock) advance((int) (when - clock));
    }

    private boolean flush() {
        if (acts.isEmpty()) return true;
        if (!core.act(acts.toString())) return false;
        acts = new JsonArray();
        return true;
    }

    /** Asks the core about everything near players. */
    private void look() {
        List<ServerPlayer> players = level.players();
        JsonObject ask = new JsonObject();
        JsonArray cities = new JsonArray(), spots = new JsonArray();
        // The guards on a long wall know who their city's enemies are, however far it is.
        Set<Integer> guarding = new HashSet<>();
        for (LongWall w : save.longWalls) {
            // Only for someone right at a gate, as a whole city is a lot to ask about.
            if (!w.left && w.stretches.stream().anyMatch(l -> l.columns.stream().anyMatch(g -> players.stream().anyMatch(p -> g.pos().closerToCenterThan(p.position(), 16))))) {
                guarding.add((int) (long) w.line.getFirst());
            }
        }
        for (CoreView.Brief b : view.all()) {
            Site s = site(b.id());
            double x = s == null ? worldX(b.x()) : s.center.getX(), z = s == null ? worldZ(b.z()) : s.center.getZ();
            if (b.alive() && (guarding.contains(b.id()) || players.stream().anyMatch(p -> Math.hypot(p.getX() - x, p.getZ() - z) < (hunts.watched(b.id()) ? Hunts.REACH + 32 : SENT + 40)))) cities.add(b.id());
        }
        for (ServerPlayer p : players) {
            JsonArray spot = new JsonArray();
            spot.add((long) p.getX() - save.origin.getX() + size / 2);
            spot.add((long) p.getZ() - save.origin.getZ() + size / 2);
            spots.add(spot);
        }
        ask.add("cities", cities);
        ask.add("spots", spots);
        ask.addProperty("range", SENT + 40);
        String answer = core.view(ask.toString());
        pace.lap("asking the core");
        if (answer == null) return; // still busy: look again in a moment
        view = CoreView.parse(answer);
        pace.lap("reading the answer");
        struck.clear();
        parties.heard();
        for (JsonObject n : view.news()) {
            if (n.get("kind").getAsString().equals("born")) born.merge(n.get("city").getAsInt(), 1, Integer::sum);
            tell(n);
        }
        pace.lap("news");
        settle(players);
        pace.lap("placing a city");
        dig();
        pace.lap("clay pits");
        if (outposts.look(level, save.outposts, view.outposts(), save.pits, players)) save.setDirty();
        pace.lap("outposts");
        walls.extend(level, save.longWalls, view.longWalls());
        walls.leave(level, save.longWalls, view);
        walls.mend(level, save.longWalls, view, (city, to, pieces) -> cityAct("long_hole", city, "to", to, "pieces", pieces));
        pace.lap("long walls");
        roads.extend(level, save.roads, view.all(), view.truces(), view.outposts());
        pace.lap("roads");
        weather();
        envoys.look(level, view.envoys(), save.roads, clock);
        pace.lap("envoys");
        Map<Integer, byte[]> bodies = new HashMap<>();
        for (ServerPlayer p : players) {
            send(p, bodies);
            sendEnvoys(p);
        }
        toldOfEnvoys.keySet().removeIf(id -> level.getPlayerByUUID(id) == null);
        pace.lap("telling clients");
        // Off to another dimension, or gone. A city can fall before they are back.
        sent.entrySet().removeIf(e -> {
            if (level.getPlayerByUUID(e.getKey()) != null) return false;
            forget(e.getKey(), e.getValue());
            maps.remove(e.getKey());
            return true;
        });
    }

    /** Gives cities near players a place in the world, and clears up after ones that left. */
    private void settle(List<ServerPlayer> players) {
        for (Iterator<Site> it = save.sites.iterator(); it.hasNext(); ) {
            Site s = it.next();
            CoreView.Brief b = s.city < view.all().size() ? view.all().get(s.city) : null;
            if (!s.ruin && b != null && b.alive() && b.x() == s.coreX && b.z() == s.coreZ) continue;
            s.ruin = true;
            walls.forget(s);
            boxed.forget(s);
            save.setDirty();
            if (s.fires().stream().allMatch(f -> loaded(f, Builder.RADIUS)) && (s.outer == null || loaded(s.center, s.outer.radius + 8))) {
                Builder.decay(level, s);
                it.remove();
            }
        }
        for (CoreView.City c : view.cities().values()) {
            if (!c.alive() || site(c.id()) != null || nowhere.contains(c.id())) continue;
            BlockPos at = new BlockPos(worldX(c.x()), 0, worldZ(c.z()));
            if (players.stream().noneMatch(p -> Math.hypot(p.getX() - at.getX(), p.getZ() - at.getZ()) < NEAR) || !loaded(at, Builder.Survey.REACH)) continue;
            if (survey == null) survey = new Builder.Survey(level, c, at); // one at a time
        }
    }

    private void surveyOn() {
        // They may have died out, moved, or been left behind meanwhile.
        CoreView.City c = view.cities().get(survey.city.id());
        boolean going = c != null && c.alive() && c.x() == survey.city.x() && c.z() == survey.city.z() && loaded(survey.near, Builder.Survey.REACH);
        if (going && !survey.look(SLICE_NANOS)) return;
        if (going) {
            Site s = survey.site();
            if (s == null) {
                nowhere.add(c.id());
            } else {
                save.sites.add(s);
                save.setDirty();
            }
        }
        survey = null;
    }

    private void dig() {
        for (CoreView.Deposit d : view.deposits()) {
            Pit pit = pit(d.id());
            if (pit != null) {
                if (loaded(pit.center, 12)) pit.dig(level, d.pieces());
                continue;
            }
            BlockPos at = new BlockPos(worldX(d.x()), 0, worldZ(d.z()));
            if (opening == null && loaded(at, Math.max(12, Pit.reach(d.pieces())))) opening = new Pit.Opening(level, d.id(), at, d.pieces()); // one at a time
        }
    }

    private void openOn() {
        if (!loaded(opening.near, opening.reach)) {
            opening = null;
            return;
        }
        Pit pit = opening.look(SLICE_NANOS);
        if (pit == null) return;
        save.pits.add(pit);
        save.setDirty();
        opening = null;
    }

    /** Jobs that take many times longer than a tick. Each tick does a little of one. */
    private void bigJobs() {
        if (survey != null) {
            surveyOn();
            pace.lap("placing a city");
        } else if (opening != null) {
            openOn();
            pace.lap("clay pits");
        } else if (search != null) {
            searchOn();
            pace.lap("finding paths");
        } else if (envoys.busy()) {
            envoys.step(SLICE_NANOS);
            pace.lap("envoys");
        } else if (outposts.busy()) {
            outposts.step(SLICE_NANOS);
            pace.lap("outposts");
        } else if (seeps.busy()) {
            if (seeps.step(level, save.seeps, SLICE_NANOS)) save.setDirty();
            pace.lap("seeps");
        }
    }

    private void weather() {
        if (level.isRaining() == raining && level.getGameTime() % 200 != 0) return;
        raining = level.isRaining();
        JsonObject act = act("rain");
        JsonArray ids = new JsonArray();
        for (Site s : sites()) {
            s.raining = raining && loaded(s.center, 0) && level.isRainingAt(s.center.above(8));
            s.memory.weather(s.raining, clock);
            Occasion begun = Occasion.think(s, clock);
            if (begun != null && !s.ruin) near(s, 96, Component.translatable(begun.feast() ? "message.clayfolk.feast" : "message.clayfolk.quiet", s.name()));
            if (!s.ruin) ids.add(s.city);
        }
        act.add("cities", ids);
        act.addProperty("raining", raining);
        acts.add(act);
    }

    List<LongWall> longWalls() {
        return save == null ? List.of() : save.longWalls;
    }

    /** What envoys between two cities have to go around, and whose gates let them in. */
    Route.Pass pass(Vec3 near, int first, int second) {
        int a = faction(first), b = faction(second);
        return new Route.Pass(f -> f == a || f == b, k -> Walls.longGate(save.longWalls, k), walls.around(save.longWalls, near, w -> true, s -> s.city == first || s.city == second),
                walls.shore(save.longWalls, near, w -> true, s -> s.faction == a || s.faction == b));
    }

    /** Whether two cities stand together. */
    boolean friends(int a, int b) {
        List<CoreView.Brief> all = view.all();
        return a >= 0 && b >= 0 && a < all.size() && b < all.size() && all.get(a).friend(all.get(b));
    }

    /** Friends of another faction, who answer to the same city, open their gates too. */
    private boolean gateOfFriend(long key, int city) {
        for (Site s : sites()) {
            if (s.ruin || !friends(s.city, city)) continue;
            for (Ring r : s.walls()) for (Ring.Gate g : r.gates()) for (int i : g.columns) {
                BlockPos p = r.columns.get(i).pos();
                if (Wall.key(p.getX(), p.getZ()) == key) return true;
            }
        }
        return false;
    }

    private boolean longWallOfFriend(long key, int city) {
        LongWall w = Walls.longWall(save.longWalls, key);
        return w != null && friends(w.owner(), city);
    }

    private int faction(int city) {
        return city >= 0 && city < view.all().size() ? view.all().get(city).faction() : -1;
    }

    private void route(Site s, CoreView.City c) {
        Route.Pass pass = new Route.Pass(f -> f == s.faction, k -> longWallOfFriend(k, s.city) || gateOfFriend(k, s.city), walls.around(level, save.longWalls, s), walls.shore(save.longWalls, s));
        if (search == null) {
            search = boxed.look(s, c, pass);
            searcher = search == null ? null : s;
            searchedHolding = -1;
            if (search != null) return;
        }
        for (CoreView.Holding h : c.holdings()) {
            Route r = s.routes.get(h.index());
            Pit pit = pit(h.deposit());
            int x = pit != null ? pit.center.getX() : worldX(h.x()), z = pit != null ? pit.center.getZ() : worldZ(h.z());
            boolean moved = r != null && (Math.abs(r.end().x - x - 0.5) > 1 || Math.abs(r.end().z - z - 0.5) > 1);
            long t = level.getGameTime();
            // Perhaps somebody has opened the wall by now.
            if (r != null && r.shut != null && t - r.when < 200) continue;
            boolean blocked = r != null && r.complete && t % 200 == 5 && !r.open(level, pass);
            if (r != null && !moved && !blocked && (r.complete || t - r.when < 400)) continue;
            if (search != null) return; // one at a time
            search = new Route.Search(level, s.center, x, z, pass);
            searcher = s;
            searchedHolding = h.index();
            searchedDeposit = h.deposit();
        }
    }

    private void searchOn() {
        Route found = searcher.ruin ? null : search.look(SLICE_NANOS);
        if (found == null && !searcher.ruin) return;
        if (found != null) {
            found.when = level.getGameTime();
            if (searchedHolding < 0) {
                boxed.blocked(searcher, found);
            } else {
                boxed.judge(searcher, searchedHolding, searchedDeposit, found);
                searcher.routes.put(searchedHolding, found);
            }
        }
        search = null;
        searcher = null;
    }

    // ---- Telling clients ----

    /** {@code bodies} holds what has been written already, as it is the same for everyone. */
    private void send(ServerPlayer p, Map<Integer, byte[]> bodies) {
        Map<Integer, Packets.City> had = sent.computeIfAbsent(p.getUUID(), k -> new HashMap<>());
        Map<Integer, Streets> known = maps.computeIfAbsent(p.getUUID(), k -> new HashMap<>());
        Set<Integer> still = new HashSet<>();
        for (CoreView.City c : view.cities().values()) {
            Site s = site(c.id());
            if (s == null || s.ruin || !c.alive() || s.distanceTo(p.getX(), p.getZ()) > SENT) continue;
            still.add(c.id());
            Packets.City now = new Packets.City(clock - level.getGameTime(), bodies.computeIfAbsent(c.id(), k -> Packets.write(scene(s, c), c.soldiers()))), last = had.get(c.id());
            Streets map = s.map(level.getGameTime());
            if (map != known.put(c.id(), map) && ServerPlayNetworking.canSend(p, Packets.Map.TYPE)) ServerPlayNetworking.send(p, new Packets.Map(c.id(), map.write()));
            // Time can jump without anyone's orders changing, and clients must follow.
            if (last != null && last.ahead() == now.ahead() && Arrays.equals(last.body(), now.body())) continue;
            had.put(c.id(), now);
            if (ServerPlayNetworking.canSend(p, Packets.City.TYPE)) ServerPlayNetworking.send(p, now);
        }
        for (Iterator<Integer> it = had.keySet().iterator(); it.hasNext(); ) {
            int id = it.next();
            if (still.contains(id)) continue;
            it.remove();
            known.remove(id);
            if (ServerPlayNetworking.canSend(p, Packets.Gone.TYPE)) ServerPlayNetworking.send(p, new Packets.Gone(id));
        }
    }

    private void sendEnvoys(ServerPlayer p) {
        List<Trip> near = Envoys.near(trips(), p, SENT, clock);
        Packets.Envoys last = toldOfEnvoys.get(p.getUUID());
        if (near.isEmpty() && last == null) return;
        Packets.Envoys now = new Packets.Envoys(clock - level.getGameTime(), Trip.write(near));
        if (last != null && last.ahead() == now.ahead() && Arrays.equals(last.body(), now.body())) return;
        if (near.isEmpty()) toldOfEnvoys.remove(p.getUUID());
        else toldOfEnvoys.put(p.getUUID(), now);
        if (ServerPlayNetworking.canSend(p, Packets.Envoys.TYPE)) ServerPlayNetworking.send(p, now);
    }

    /** Everyone near players who is away from their city, and those who live at an outpost. */
    public List<Trip> trips() {
        List<Trip> all = new ArrayList<>(envoys.trips());
        all.addAll(outposts.trips());
        return all;
    }

    /** The same by where each of them is. */
    public Map<Vec3, Trip> envoys() {
        Map<Vec3, Trip> out = new HashMap<>();
        for (Trip t : trips()) {
            for (int i = 0; i < t.party().size(); i++) {
                Vec3 at = place(t.pose(i, clock), 64);
                if (at != null) out.put(at, t);
            }
        }
        return out;
    }

    public Scene scene(Site s, CoreView.City c) {
        Map<BlockPos, List<Scene.Door>> doors = new HashMap<>();
        for (Site.Building b : s.buildings) {
            if (b.finished() && !b.art() && !b.plan.equals("store") && !b.kind().equals("tower")) {
                doors.computeIfAbsent(s.fire(b.doorX(), b.doorZ()), k -> new ArrayList<>()).add(b.door().over(Bridges.stroll(s, b)));
            }
        }
        List<Scene.Home> homes = new ArrayList<>();
        homes.add(new Scene.Home(s.center, Scene.Home.HERE, doors.getOrDefault(s.center, List.of()), Walls.beat(s)));
        // People move in once there is a way to walk there.
        for (BlockPos f : s.quarters) {
            Route way = roads.avenue(s, f);
            if (way != null && doors.containsKey(f)) homes.add(new Scene.Home(f, way, doors.get(f)));
        }
        Site.Building now = s.current();
        Vec3 wall = Walls.post(s), work = now == null ? Vec3.atBottomCenterOf(s.center) : new Vec3(now.doorX(), now.corner.getY(), now.doorZ());
        long alarm = 0, met = 0;
        for (CoreView.Relation r : c.relations().values()) {
            if (r.alarmUntil() > alarm) {
                alarm = r.alarmUntil();
                met = r.metAt();
            }
        }
        if (s.hiddenUntil > alarm) {
            if (alarm < clock) met = s.hiddenFrom;
            alarm = s.hiddenUntil;
        }
        CoreView.March m = c.march();
        Around around = walls.around(level, longWalls(), s);
        Map<Integer, Route> routes = new HashMap<>(s.routes);
        if (mines.way(s.city) != null) routes.put(Scene.MINE, mines.way(s.city));
        Vec3 from = m == null ? null : new Vec3(worldX(m.fromX()) + 0.5, s.center.getY(), worldZ(m.fromZ()) + 0.5);
        return new Scene(c.id(), c.faction(), c.stage(), s.center, met, alarm, s.raining, work, wall == null ? work : wall, homes, routes,
                from, m == null ? 0 : m.start(), m == null ? 0 : m.end(), around, m == null ? null : boxed.way(s, m, from, around), loans.shown(s), brigade.line(s.city), mines.at(s.city), Works.of(level, s, c, brigade, homes, clock), s.map(level.getGameTime()));
    }

    /** Those who run beside an avatar with a load, and take it from it. */
    private void escorts(long now) {
        for (Site s : sites()) {
            CoreView.City c = s.ruin ? null : view.cities().get(s.city);
            AvatarWork.Job job = labour.job(s.city);
            if (c == null || job == null && escort.of(s.city) == null) continue;
            boolean calm = !s.siege && (clock < s.hiddenFrom || clock >= s.hiddenUntil) && !s.raining;
            escort.think(s, job, Works.store(s), calm, c.people() - 3, i -> director.send(s, SoldierMob.Role.SCOUT, i), now);
        }
    }

    Escort escort() {
        return escort;
    }

    /** A feast or a quiet day, if that is what this means to somebody. */
    void occasion(String kind, JsonObject n) {
        for (Site o : sites()) {
            Boolean feast = o.ruin ? null : Occasion.of(kind, n, o.city);
            if (feast != null && Occasion.plan(o.occasions, feast, clock) && !feast) cityAct("quiet", o.city, "day", clock / DAY + 1);
        }
    }

    void tell(JsonObject n) {
        int id = n.get("city").getAsInt();
        Site s = site(id);
        String kind = n.get("kind").getAsString();
        if (kind.equals("turned")) {
            director.turned(s, n);
            return;
        }
        if (kind.equals("betrayed")) {
            // Both of them have something to say about it.
            int with = n.get("with").getAsInt();
            remember(kind, n);
            for (Site o : new Site[] {s, site(with)}) if (o != null && !o.ruin) near(o, 128, Component.translatable("message.clayfolk.betrayed", name(id), name(with)));
            return;
        }
        if (kind.equals("robbed") || kind.equals("plundered")) {
            robbed(n, kind.equals("robbed"));
            return;
        }
        if (kind.equals("outpost")) {
            Vec3 at = place(n.get("x").getAsLong(), n.get("z").getAsLong());
            heard(id, at, Component.translatable("message.clayfolk.outpost", name(id), (int) at.x, (int) at.z, Outposts.ware(Cargo.Good.of(n.get("ware").getAsString()))));
            return;
        }
        if (kind.equals("fell") || kind.equals("moved")) {
            rack.forget(id);
            kilns.forget(id);
            flags.forget(id);
            mines.forget(id);
            wakers.forget(id);
        }
        remember(kind, n);
        occasion(kind, n);
        if (kind.equals("shut_in")) {
            int by = n.get("by").getAsInt();
            both(id, by, Component.translatable("message.clayfolk.shut_in", n.get("people").getAsInt(), name(id), name(by)));
            return;
        }
        if (kind.equals("gave_up")) {
            int from = n.get("from").getAsInt();
            both(id, from, Component.translatable(n.get("camp").getAsBoolean() ? "message.clayfolk.gave_up.camp" : "message.clayfolk.gave_up", n.get("people").getAsInt(), name(from), name(id)));
            return;
        }
        if (kind.equals("perished")) {
            int by = n.get("by").getAsInt();
            both(id, by, Component.translatable(n.get("camp").getAsBoolean() ? "message.clayfolk.perished.camp" : "message.clayfolk.perished", n.get("people").getAsInt(), name(id), name(by)));
            return;
        }
        if (Rumors.tell(this, kind, n, s == null || s.ruin ? null : s) || Empires.tell(this, kind, n)) return;
        if (post.tell(kind, n, s == null || s.ruin ? null : s) || loans.tell(kind, n) || s == null || s.ruin) return;
        switch (kind) {
            case "stage" -> {
                int stage = n.get("stage").getAsInt();
                near(s, 96, Component.translatable("message.clayfolk.stage", s.name(), Component.translatable("stage.clayfolk." + stage)));
            }
            case "district" -> {
                near(s, 96, Component.translatable("message.clayfolk.district", s.name(), n.get("districts").getAsInt() + 1));
                if (n.get("great").getAsBoolean()) near(s, 160, Component.translatable("message.clayfolk.stage", s.name(), Component.translatable("stage.clayfolk." + GREAT)));
            }
            case "moved" -> near(s, 128, Component.translatable("message.clayfolk.moved", s.name()));
            case "leaving" -> near(s, 128, Component.translatable("message.clayfolk.leaving", s.name(), name(n.get("to").getAsInt())));
            case "joined" -> near(s, 128, Component.translatable("message.clayfolk.joined", n.get("people").getAsInt(), name(n.get("from").getAsInt()), s.name()));
            case "envoys" -> near(s, 128, Component.translatable("message.clayfolk.envoys", s.name(), name(n.get("to").getAsInt())));
            case "caravan" -> near(s, 128, Component.translatable("message.clayfolk.caravan", s.name(), name(n.get("to").getAsInt()), CoreView.cargo(n.getAsJsonObject("give")).text()));
            case "traded" -> near(s, 128, Component.translatable("message.clayfolk.traded", s.name(), name(n.get("with").getAsInt()), CoreView.cargo(n.getAsJsonObject("got")).text()));
            case "aid" -> {
                Component with = n.get("people").getAsInt() > 0 ? Component.translatable("message.clayfolk.aid.people", n.get("people").getAsInt()) : CoreView.cargo(n.getAsJsonObject("load")).text();
                near(s, 128, Component.translatable("message.clayfolk.aid", s.name(), name(n.get("to").getAsInt()), with));
            }
            case "aided" -> near(s, 128, Component.translatable("message.clayfolk.aided", s.name(), CoreView.cargo(n.getAsJsonObject("load")).text(), name(n.get("from").getAsInt())));
            case "truce" -> near(s, 128, Component.translatable("message.clayfolk.truce", s.name(), name(n.get("with").getAsInt())));
            case "truce_over" -> near(s, 128, Component.translatable("message.clayfolk.truce_over", s.name(), name(n.get("with").getAsInt())));
            case "allied" -> near(s, 128, Component.translatable("message.clayfolk.allied", s.name(), name(n.get("with").getAsInt())));
            case "alliance_over" -> near(s, 128, Component.translatable("message.clayfolk.alliance_over", s.name(), name(n.get("with").getAsInt())));
            case "rescue" -> near(s, 128, Component.translatable("message.clayfolk.rescue", s.name(), n.get("people").getAsInt(), name(n.get("to").getAsInt())));
            case "helped" -> near(s, 128, Component.translatable("message.clayfolk.helped", n.get("people").getAsInt(), name(n.get("from").getAsInt()), s.name()));
            case "refused" -> near(s, 128, Component.translatable("message.clayfolk.refused", s.name(), name(n.get("from").getAsInt())));
            case "fell" -> near(s, 128, Component.translatable("message.clayfolk.fell", s.name()));
            case "preparing" -> near(s, 96, Component.translatable("message.clayfolk.preparing", s.name()));
            case "woke", "slept" -> near(s, 96, Component.translatable("message.clayfolk." + kind, s.name()));
            case "struck" -> near(s, 96, Component.translatable("message.clayfolk.struck", s.name(), Component.translatable("ore.clayfolk." + n.get("ore").getAsString())));
            case "breach" -> near(s, 96, Component.translatable("message.clayfolk.breach", s.name()));
            case "kiln" -> near(s, 96, Component.translatable("message.clayfolk.kiln", s.name()));
            case "kiln_party" -> near(s, 160, Component.translatable("message.clayfolk.kiln_party", s.name()));
            case "baked" -> {
                kilned = "baked " + n.get("people").getAsInt();
                near(s, 160, Component.translatable("message.clayfolk.baked", n.get("people").getAsInt(), s.name()));
                level.playSound(null, s.center, net.minecraft.sounds.SoundEvents.FIRECHARGE_USE, net.minecraft.sounds.SoundSource.HOSTILE, 1, 0.6f);
            }
            case "kiln_broken" -> {
                kilned = "broken";
                near(s, 160, Component.translatable("message.clayfolk.kiln_broken", s.name()));
            }
            case "called_off" -> near(s, 64, Component.translatable("message.clayfolk.called_off", s.name()));
            case "demand" -> {
                boolean led = n.getAsJsonArray("golems").asList().stream().anyMatch(g -> g.getAsInt() == GolemMob.Kind.COLOSSUS.ordinal());
                String what = n.get("back").getAsBoolean() ? "back" : n.get("goal").getAsString();
                near(s, led ? 256 : 128, Component.translatable("message.clayfolk.demand." + what, name(n.get("from").getAsInt()), s.name()));
                if (led) near(s, 256, Component.translatable("message.clayfolk.demand.colossus"));
                director.demand(s, n);
            }
            case "in_ranks" -> Ranks.told(this, n);
            case "withdrew" -> {
                near(s, 128, Component.translatable("message.clayfolk.withdrew", name(n.get("from").getAsInt()), s.name()));
                director.answered(id, false);
            }
            case "yielded" -> {
                // Whoever has a new ruler says so themselves.
                if (!n.get("goal").getAsString().equals("rule")) near(s, 128, Component.translatable("message.clayfolk.yielded", s.name(), name(n.get("to").getAsInt())));
                if (!n.get("fought").getAsBoolean()) director.answered(id, true);
            }
            case "bowed" -> near(s, 160, Component.translatable("message.clayfolk.bowed", s.name(), name(n.get("to").getAsInt())));
            case "offer" -> near(s, 128, Component.translatable("message.clayfolk.buys_peace", s.name(), Math.max(1, n.get("pieces").getAsInt() / BLOCK), name(n.get("to").getAsInt())));
            case "paid" -> near(s, 128, Component.translatable("message.clayfolk.paid", s.name(), Math.max(1, n.get("pieces").getAsInt() / BLOCK), name(n.get("from").getAsInt())));
            case "tribute" -> near(s, 64, Component.translatable("message.clayfolk.tribute", s.name(), Math.max(1, n.get("pieces").getAsInt() / BLOCK), name(n.get("from").getAsInt())));
            case "destroyed" -> near(s, 192, Component.translatable("message.clayfolk.destroyed", name(n.get("from").getAsInt()), s.name()));
            case "taming" -> near(s, 64, Component.translatable("message.clayfolk.taming", s.name(), Critter.of(n.get("animal").getAsString()).title()));
            case "tamed" -> near(s, 64, Component.translatable("message.clayfolk.tamed" + (n.get("gift").getAsBoolean() ? ".gift" : ""), s.name(), Critter.of(n.get("animal").getAsString()).title()));
            case "bolted" -> near(s, 64, Component.translatable("message.clayfolk.bolted" + (n.get("tame").getAsBoolean() ? ".hungry" : n.get("hurt").getAsBoolean() ? ".hurt" : ""), s.name(), Critter.of(n.get("animal").getAsString()).title()));
            case "riding" -> director.riding(id, Critter.all(n.getAsJsonArray("animals")));
            case "rustled" -> near(s, 128, Component.translatable("message.clayfolk.rustled", name(n.get("by").getAsInt()), s.name(), n.getAsJsonArray("animals").size()));
            case "eaten" -> wildlife.ate(level, s);
            case "raid" -> {
                CoreView.City c = view.cities().get(id);
                s.razed += (int) Math.round(n.get("razed").getAsInt() * (c == null ? Builder.PIECES_PER_CLAY : c.perClay()));
                Wonders.ring(level, s, c);
                director.battle(s, n);
            }
            case "golem" -> near(s, 96, Component.translatable("message.clayfolk.golem", s.name(),
                    GolemMob.Kind.of(n.get("golem").getAsInt()).type().getDescription()));
            case "shaping" -> {
                ServerPlayer like = n.get("like").isJsonNull() ? null : level.getServer().getPlayerList().getPlayer(UUID.fromString(n.get("like").getAsString()));
                if (like != null) Found.mark(like, "like");
                near(s, 128, like == null ? Component.translatable("message.clayfolk.shaping", s.name())
                        : Component.translatable("message.clayfolk.shaping.like", s.name(), like.getDisplayName()));
            }
            case "wonder" -> near(s, 192, Component.translatable(n.get("finished").getAsBoolean() ? "message.clayfolk.wonder.done" : "message.clayfolk.wonder.begun", s.name(),
                    Component.translatable("wonder.clayfolk." + n.get("wonder").getAsString())));
            case "lone" -> {
                both(id, n.get("to").getAsInt(), Component.translatable("message.clayfolk.lone", s.name(), name(n.get("to").getAsInt())));
                director.horn(s, 0.6f);
            }
            case "crafted" -> {
                BlockPos altar = altars.of(s, Marvel.named(n.get("thing").getAsString()));
                if (altar != null) Sight.plan(level, s, altar, 1, 1, Vec3.atBottomCenterOf(s.center), clock);
                near(s, 128, Component.translatable("message.clayfolk.crafted", s.name(), thing(n.get("thing").getAsString())));
            }
            case "looted" -> {
                for (var t : n.getAsJsonArray("things")) near(s, 192, Component.translatable("message.clayfolk.looted", name(n.get("by").getAsInt()), s.name(), thing(t.getAsString())));
            }
            case "pit" -> near(s, 192, Component.translatable(n.get("begun").getAsBoolean() ? "message.clayfolk.pit.begun" : "message.clayfolk.pit.left", s.name()));
            case "avatar_fell" -> near(s, 192, Component.translatable("message.clayfolk.avatar_fell", s.name()));
            case "beacon" -> {
                int of = n.get("of").getAsInt();
                String foe = name(n.get("foe").getAsInt());
                near(s, 128, of == id ? Component.translatable("message.clayfolk.beacon", s.name(), foe) : Component.translatable("message.clayfolk.beacon.passed", s.name(), foe, name(of)));
            }
            case "toll" -> near(s, 96, Component.translatable("message.clayfolk.toll", name(n.get("from").getAsInt()), CoreView.cargo(n.getAsJsonObject("load")).text(), s.name()));
            case "wall" -> near(s, 96, Component.translatable("message.clayfolk.wall", s.name(), Component.translatable("wall.clayfolk." + n.get("tier").getAsInt())));
            default -> {}
        }
    }

    private static Component thing(String kind) {
        return FolkContent.thing(Marvel.named(kind)).getDefaultInstance().getHoverName();
    }

    /** A player at an altar, with this in their hand. */
    public void altar(ServerPlayer p, dev.clayfolk.folk.AltarEntity a, ItemStack stack) {
        if (core == null || p.level() != level || p.isSpectator()) return;
        altars.use(p, a, stack);
    }

    /** Archers see a player off who is not welcome. */
    void chase(Site s, ServerPlayer p) {
        director.chase(s, p);
    }

    /** For trying things out: the nearest city has this at once. */
    public boolean craft(double x, double z, Marvel kind) {
        BlockPos at = nearestCamp(x, z, 200);
        if (at == null || core == null) return false;
        cityAct("craft", cityAt(at), "kind", kind.id());
        return true;
    }

    /** Where an altar of a city is, for tests. */
    BlockPos altarOf(Site s, Marvel kind) {
        return altars.of(s, kind);
    }

    /** Writes down what will matter later: nothing about mere camps. */
    private void remember(String kind, JsonObject n) {
        int id = n.get("city").getAsInt(), stage = view.all().size() > id ? view.all().get(id).stage() : 0;
        String what = switch (kind) {
            case "stage" -> n.get("stage").getAsInt() >= 3 && n.get("stage").getAsInt() > highest.getOrDefault(id, 0) ? "stage." + n.get("stage").getAsInt() : null;
            case "district" -> n.get("great").getAsBoolean() ? "great" : null;
            case "wonder" -> n.get("finished").getAsBoolean() ? "wonder." + n.get("wonder").getAsString() : null;
            case "shaping" -> "shaping";
            case "pit" -> n.get("begun").getAsBoolean() ? "pit" : null;
            case "golem" -> n.get("golem").getAsInt() == GolemMob.Kind.COLOSSUS.ordinal() ? "colossus" : null;
            case "avatar_fell", "betrayed", "lone", "breach" -> kind;
            case "bowed", "paid", "rebelled", "heir", "great_wall" -> stage >= 2 ? kind : null;
            case "destroyed" -> highest.getOrDefault(id, 0) >= 3 ? kind : null;
            case "truce", "allied" -> stage >= 3 && id < n.get("with").getAsInt() ? kind : null;
            case "raid" -> stage >= 2 && !n.get("from").isJsonNull() ? n.get("won").getAsBoolean() ? "raid.won" : "raid.held" : null;
            default -> null;
        };
        if (what == null) return;
        if (kind.equals("stage")) highest.put(id, n.get("stage").getAsInt());
        List<String> names = new ArrayList<>(List.of(name(id)));
        for (String other : new String[] {"with", "from", "to", "of"}) if (n.has(other)) names.add(name(n.get(other).getAsInt()));
        Chronicle.add(save.chronicle, new Chronicle.Entry(day(), what, names));
        save.setDirty();
    }

    /** A library copies its chronicle into an empty book. False if this is not one. */
    public boolean copy(ServerPlayer p, BlockPos pos, ItemStack stack) {
        if (!stack.is(Items.BOOK)) return false;
        for (Site s : sites()) {
            Site.Building b = s.ruin ? null : Wonders.of(s, Marvel.LIBRARY);
            if (b == null || !b.finished() || !b.covers(pos)) continue;
            stack.consume(1, p);
            ItemStack book = Chronicle.copy(s.name(), save.chronicle);
            if (!p.getInventory().add(book)) net.minecraft.world.level.block.Block.popResource(level, p.blockPosition(), book);
            level.playSound(null, pos, SoundEvents.BOOK_PAGE_TURN, SoundSource.BLOCKS, 1, 1.2f);
            Found.mark(p, "history");
            return true;
        }
        return false;
    }

    long day() {
        return view.now() / DAY + 1;
    }

    /** What this player has written down about the clay people. */
    public net.minecraft.world.item.component.WrittenBookContent notes(ServerPlayer p) {
        return Notes.write(p);
    }

    Visitors visitors() {
        return visitors;
    }

    /** Someone who fights for show, on this spot. */
    dev.clayfolk.folk.SoldierMob fighter(Vec3 at, Site s, int ticks) {
        return director.fighter(at, s.faction, dev.clayfolk.folk.SoldierMob.Role.WARRIOR, 12, s.city, ticks);
    }

    /** What a city is called, whether or not it has a place in the world. */
    String name(int city) {
        return Faction.of(view.all().get(city).faction()).cityName(city);
    }

    /** For something between two cities. */
    void both(int a, int b, Component text) {
        for (Site s : a == b ? new Site[] {site(a)} : new Site[] {site(a), site(b)}) if (s != null) near(s, 128, text);
    }

    void send(JsonObject act) {
        acts.add(act);
    }

    void near(Site s, double range, Component text) {
        for (ServerPlayer p : level.players()) if (s.distanceTo(p.getX(), p.getZ()) < range) p.sendOverlayMessage(text);
    }

    // ---- Players and cities ----

    private static JsonObject act(String kind) {
        JsonObject o = new JsonObject();
        o.addProperty("act", kind);
        return o;
    }

    void cityAct(String kind, int city, Object... more) {
        if (core == null) return;
        JsonObject o = act(kind);
        o.addProperty("city", city);
        for (int i = 0; i < more.length; i += 2) {
            if (more[i + 1] instanceof Number n) o.addProperty((String) more[i], n);
            else if (more[i + 1] instanceof JsonElement e) o.add((String) more[i], e);
            else o.addProperty((String) more[i], (String) more[i + 1]);
        }
        acts.add(o);
    }

    /** Something died. True if it was one of a kiln party. */
    public boolean partyFell(LivingEntity e) {
        return core != null && parties.fell(level, e);
    }

    /** For trying things out: a kiln party comes up for the nearest camp, whether a boss has fallen or not. */
    public boolean kilnParty(double x, double z) {
        BlockPos at = nearestCamp(x, z, 400);
        if (at == null) return false;
        JsonObject o = act("kiln_party");
        o.addProperty("to", cityAt(at));
        acts.add(o);
        return true;
    }

    /** For trying things out: the nearest camp has a kiln. */
    public boolean kiln(double x, double z) {
        BlockPos at = nearestCamp(x, z, 200);
        if (at == null) return false;
        cityAct("kiln", cityAt(at));
        return true;
    }

    /** Where a city's kiln stands, for tests. Null if it has none or nobody is near. */
    public Vec3 kilnAt(int city) {
        return kilns.at(city);
    }

    /** Someone saw a player do something. */
    public void deed(ServerPlayer player, int city, String deed, int weight) {
        cityAct("deed", city, "player", player.getStringUUID(), "deed", deed, "weight", weight);
        Clayfolk.towns().echo(city, player.getStringUUID(), deed, weight);
        if (deed.equals("gift") || deed.equals("trade") || deed.equals("stomp")) Found.mark(player, deed);
    }

    void deed(UUID player, int city, String deed) {
        cityAct("deed", city, "player", player.toString(), "deed", deed, "weight", 1);
        Clayfolk.towns().echo(city, player.toString(), deed, 1);
    }

    /** Soldiers in the world go back to the simulation. */
    public void join(int city, int count) {
        cityAct("join", city, "count", count);
    }

    void borrow(int city, int count) {
        cityAct("borrow", city, "count", count);
    }

    /** Keeps a golem off raids while it deals with something here. */
    void engage(GolemMob m, int ticks) {
        cityAct("engage", m.city, "golem", m.golem, "ticks", ticks);
    }

    public void golemHurt(GolemMob m) {
        cityAct("wound", m.city, "golem", m.golem, "health", (int) Math.ceil(m.getHealth()));
        engage(m, 400);
    }

    public void golemFell(GolemMob m) {
        cityAct("fell", m.city, "golem", m.golem);
        director.fell(m);
    }

    /** For trying things out: the nearest city gets a giant. */
    public boolean mould(double x, double z, GolemMob.Kind kind) {
        BlockPos at = nearestCamp(x, z, 200);
        if (at == null) return false;
        cityAct("mould", cityAt(at), "kind", kind.ordinal());
        return true;
    }

    /** Tests show the stables of cities the core has never heard of. */
    void beasts(String kind, int city, Object... more) {
        if (city >= 0) cityAct(kind, city, more);
    }

    /** Whether this animal is in some city's stable, out with a guard from there, or being broken in. */
    public boolean stabled(LivingEntity e) {
        return core != null && director.stables().keeper(e) != null;
    }

    /** An animal died. True if it was one of theirs, or the one they were breaking in. */
    public boolean beastFell(LivingEntity e, ServerPlayer by) {
        return core != null && director.stables().fell(e, by);
    }

    /** A player uses something on an animal. False if it is none of theirs. */
    public boolean handle(ServerPlayer p, LivingEntity e, ItemStack with) {
        return core != null && director.stables().handle(p, e, with);
    }

    /** For trying things out: the nearest city gets one of these, or starts to tame one. */
    public boolean animal(double x, double z, Critter kind, boolean wild) {
        BlockPos at = nearestCamp(x, z, 200);
        if (at == null) return false;
        cityAct(wild ? "tame" : "beast", cityAt(at), "kind", kind.id());
        return true;
    }

    /** For trying things out: the nearest city starts on a wonder, or has it at once. Without a kind they choose. */
    public boolean marvel(double x, double z, boolean whole, Marvel kind) {
        BlockPos at = nearestCamp(x, z, 200);
        if (at == null || core == null) return false;
        JsonObject o = act("wonder");
        o.addProperty("city", cityAt(at));
        o.addProperty("whole", whole);
        if (kind != null) o.addProperty("kind", kind.id());
        acts.add(o);
        return true;
    }

    /** For trying things out: a colossus lies in a pit in the nearest city, done to this percent. */
    public boolean pit(double x, double z, int percent) {
        BlockPos at = nearestCamp(x, z, 200);
        if (at == null) return false;
        cityAct("pit", cityAt(at), "percent", percent);
        return true;
    }

    /** For trying things out: the nearest city starts on its avatar. */
    public boolean shape(double x, double z) {
        BlockPos at = nearestCamp(x, z, 200);
        if (at == null) return false;
        cityAct("shape", cityAt(at));
        return true;
    }

    /** For trying things out: the nearest city gets a finished wall, and a long one to its nearest neighbour if {@code far}. */
    public boolean wall(double x, double z, int tier, boolean far) {
        BlockPos at = nearestCamp(x, z, 200);
        if (at == null) return false;
        int city = cityAt(at);
        int to = -1;
        CoreView.Brief me = view.all().get(city);
        double least = Double.MAX_VALUE;
        for (CoreView.Brief b : view.all()) {
            double d = Math.hypot(b.x() - me.x(), b.z() - me.z());
            if (!far || !b.alive() || b.id() == city || d >= least) continue;
            least = d;
            to = b.id();
        }
        if (to < 0) cityAct("wall", city, "tier", tier);
        else cityAct("wall", city, "tier", tier, "to", to);
        return true;
    }

    /** For trying things out: the nearest camp becomes a city with this many districts beyond the first. */
    public boolean grow(double x, double z, int districts) {
        BlockPos at = nearestCamp(x, z, 200);
        if (at == null) return false;
        cityAct("expand", cityAt(at), "districts", districts);
        return true;
    }

    /** For trying things out: the nearest city makes a home in a tree at once, if there is one fit for it. */
    public boolean nest(double x, double z, String kind) {
        BlockPos at = nearestCamp(x, z, 200);
        Site s = at == null ? null : site(cityAt(at));
        if (s == null || s.ruin || !loaded(s.center, Builder.RADIUS)) return false;
        return Builder.nest(level, s, TreeHome.Kind.valueOf(kind.toUpperCase(java.util.Locale.ROOT)));
    }

    /** For trying things out: the nearest city joins the two nearest homes in trees with a bridge at once, if it can. */
    public boolean bridge(double x, double z) {
        BlockPos at = nearestCamp(x, z, 200);
        Site s = at == null ? null : site(cityAt(at));
        if (s == null || s.ruin || !loaded(s.center, Builder.RADIUS)) return false;
        Site.Building b = Bridges.next(level, s);
        if (b != null) Builder.raise(level, s, b, b.blueprint().parts().size(), false, Long.MAX_VALUE);
        return b != null;
    }

    /** For trying things out: the nearest city gets at least this kind of street. */
    public boolean pave(double x, double z, int tier) {
        BlockPos at = nearestCamp(x, z, 200);
        Site s = at == null ? null : site(cityAt(at));
        if (s == null) return false;
        s.paved = tier;
        return true;
    }

    public void gift(ServerPlayer player, int city, int pieces) {
        cityAct("give", city, "pieces", pieces);
        deed(player, city, "gift", Math.max(1, pieces / BLOCK));
        director.pleased(player, city);
    }

    /** Clay or building blocks held out to the fire. False if they have no use for it. */
    public boolean offer(ServerPlayer player, BlockPos hearth, ItemStack stack) {
        Site s = siteAt(hearth);
        if (core == null || s == null) return false;
        if (director.stables().give(player, s)) return true;
        if (post.deliver(player, s, stack)) return true;
        if (stack.is(FolkContent.COMPANION)) {
            Rider r = CompanionItem.rider(stack);
            stack.shrink(1);
            join(s.city, 1);
            deed(player, s.city, r.city() == s.city ? "return" : "gift", 1);
            cheer(s);
            return true;
        }
        int blocks = player.isShiftKeyDown() ? stack.getCount() : 1;
        int taken = accept(s, player, stack.copyWithCount(blocks));
        if (taken == 0) return false;
        stack.consume(taken, player);
        return true;
    }

    /** Takes what they have a use for, and returns how many of the stack that was. */
    private int accept(Site s, ServerPlayer giver, ItemStack stack) {
        int n = stack.getCount();
        if (stack.is(Items.DIAMOND)) {
            CoreView.City c = view.cities().get(s.city);
            n = c == null ? 0 : Math.min(n, c.gems().need() - c.gems().have());
            if (n <= 0) return 0;
            cityAct("gems", s.city, "count", n);
            if (giver != null) {
                deed(giver, s.city, "gift", n * 4);
                director.pleased(giver, s.city);
            }
        } else if (Heart.of(stack) != null) {
            CoreView.City c = view.cities().get(s.city);
            // A camp has no use for one, and nobody needs a heap.
            if (c == null || c.stage() < TOWN || c.gems().hearts() >= HEARTS) return 0;
            n = 1;
            cityAct("heart", s.city, "heart", Heart.of(stack).id());
            if (giver != null) {
                deed(giver, s.city, "gift", 8);
                director.pleased(giver, s.city);
                giver.sendOverlayMessage(Component.translatable("message.clayfolk.heart", s.name()));
                Found.mark(giver, "heart");
            }
        } else if (sides.give(this, s, giver, stack)) {
            n = 1;
        } else if (rare(s, stack) > 0) {
            n = Math.min(n, rare(s, stack));
            cityAct("goods", s.city, "good", view.cities().get(s.city).treasure().kind().good, "count", n);
            if (giver != null) {
                deed(giver, s.city, "gift", n * 2);
                director.pleased(giver, s.city);
            }
        } else if (Loans.Kind.of(stack) != null) {
            n = loans.accept(s, giver, stack);
            if (n == 0) return 0;
        } else if (Fine.of(stack) != null && Fine.of(stack) != Fine.CLAY) {
            CoreView.City c = view.cities().get(s.city);
            Fine f = Fine.of(stack);
            Tool t = java.util.Arrays.stream(Tool.values()).filter(k -> f.item(k) != null && stack.is(f.item(k))).findFirst().orElseThrow();
            n = c == null ? 0 : Math.min(n, c.people() - c.tools().fine().get(f.ordinal() - 1).whole().get(t.ordinal()));
            if (n <= 0) return 0;
            cityAct("tools", s.city, "tool", t.id(), "count", n, "grade", f.ordinal());
            if (giver != null) {
                deed(giver, s.city, "gift", 1);
                director.pleased(giver, s.city);
            }
        } else if (Tool.of(stack) != null) {
            CoreView.City c = view.cities().get(s.city);
            Tool t = Tool.of(stack);
            // No more than there are hands for.
            n = c == null ? 0 : Math.min(n, c.people() - c.tools().whole().get(t.ordinal()));
            if (n <= 0) return 0;
            cityAct("tools", s.city, "tool", t.id(), "count", n);
            if (giver != null) {
                deed(giver, s.city, "gift", 1);
                director.pleased(giver, s.city);
            }
        } else if (stack.is(Items.CLAY_BALL) || stack.is(Items.CLAY)) {
            int pieces = n * (stack.is(Items.CLAY) ? BLOCK : BALL);
            if (giver != null) gift(giver, s.city, pieces);
            else cityAct("give", s.city, "pieces", pieces);
        } else if (stack.getItem() instanceof BlockItem b && useful(b.getBlock())) {
            s.donated.merge(b.getBlock(), n * BLOCK, Integer::sum);
            cityAct("donate", s.city, Builder.wooden(b.getBlock()) ? "wood" : "stone", n * BLOCK);
            save.setDirty();
            if (giver != null) {
                deed(giver, s.city, "gift", Math.max(1, n / 4));
                director.pleased(giver, s.city);
            }
        } else {
            return 0;
        }
        cheer(s);
        return n;
    }

    /** How many more of this a city wants for its next wonder. Only big cities dream of one. */
    private int rare(Site s, ItemStack stack) {
        CoreView.City c = view.cities().get(s.city);
        if (c == null || c.treasure() == null || !stack.is(c.treasure().kind().gift)) return 0;
        return Math.max(0, c.treasure().need() - c.treasure().have());
    }

    /** Plain full blocks that look right on a small house. */
    private static boolean useful(Block b) {
        var state = b.defaultBlockState();
        return state.isSolidRender() && !(b instanceof net.minecraft.world.level.block.EntityBlock) && !state.is(BlockTags.DIRT) && b != Blocks.CLAY;
    }

    void cheer(Site s) {
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.HAPPY_VILLAGER, s.center.getX() + 0.5, s.center.getY() + 0.6, s.center.getZ() + 0.5, 10, 0.8, 0.3, 0.8, 0);
        level.playSound(null, s.center, Voices.GREET, SoundSource.NEUTRAL, 1, 1);
    }

    /** Things left by the fire. */
    private void collect(Site s) {
        for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, new AABB(s.center).inflate(3, 2, 3), e -> e.onGround() && e.tickCount > 30)) {
            ServerPlayer giver = e.getOwner() instanceof ServerPlayer p ? p : null;
            // Only presents: not the remains of soldiers or broken blocks.
            int taken = giver == null || Loans.dear(e.getItem()) ? 0 : accept(s, giver, e.getItem());
            if (taken == 0) continue;
            if (taken >= e.getItem().getCount()) e.discard();
            else e.setItem(e.getItem().copyWithCount(e.getItem().getCount() - taken));
        }
    }

    public void traded(ServerPlayer player, TradeMatEntity mat) {
        BlockPos at = mat.getBlockPos();
        // Tossed over to them.
        Vec3 from = Vec3.atBottomCenterOf(at).add(0, 0.3, 0), way = player.position().subtract(from).scale(0.13);
        level.addFreshEntity(new ItemEntity(level, from.x, from.y, from.z, mat.offer().copy(), way.x, 0.2, way.z));
        level.playSound(null, at, SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 0.5f, 1.9f);
        deed(player, mat.city(), "trade", 1);
        ItemStack paid = mat.want();
        if (paid.is(Items.CLAY_BALL)) cityAct("give", mat.city(), "pieces", paid.getCount() * BALL);
        director.traded(player, mat.city());
    }

    /** A player broke a block that may have been part of a street. */
    public void dug(ServerLevel in, BlockPos pos) {
        if (core == null || in != level) return;
        for (Site s : sites()) for (Road r : s.streets) r.dug(pos);
        save.setDirty();
    }

    /** A block was broken, whole or in part. */
    public void broken(ServerPlayer player, BlockPos pos, boolean clay, TradeMatEntity mat) {
        if (core == null || player.level() != level) return;
        if (mat != null) {
            if (!mat.done()) deed(player, mat.city(), "steal", 1);
            return;
        }
        if (clay) {
            for (Pit pit : save.pits) {
                if (!pit.clay.remove(pos)) continue;
                JsonObject o = act("mine");
                o.addProperty("deposit", pit.deposit);
                o.addProperty("pieces", BLOCK);
                o.addProperty("player", player.getStringUUID());
                acts.add(o);
                return;
            }
            return;
        }
        dug(level, pos);
        Outposts.Camp post = Outposts.broken(save.outposts, pos);
        if (post != null) {
            deed(player, post.site.city, "break", 1);
            save.setDirty();
            return;
        }
        for (Site s : sites()) {
            boolean wall = s.walls().stream().anyMatch(r -> r.covers(pos.getX(), pos.getZ(), pos.getX(), pos.getZ()));
            if (!s.ruin && (wall || s.distanceTo(pos.getX(), pos.getZ()) < Builder.RADIUS) && Math.abs(pos.getY() - s.fire(pos.getX(), pos.getZ()).getY()) < 10) {
                deed(player, s.city, "break", 1);
                CoreView.City c = view.cities().get(s.city);
                int lost = Repair.broken(level, s, pos, c == null ? Builder.PIECES_PER_CLAY : c.perClay());
                if (lost > 0) cityAct("damage", s.city, "pieces", lost);
                return;
            }
        }
    }

    /** A player hit or picked up one of the pictures. */
    public void touch(ServerPlayer player, Packets.Touch t) {
        if (core == null || player.level() != level || player.isSpectator() || touchEnvoy(player, t)) return;
        CoreView.City c = view.cities().get(t.city());
        Site s = site(t.city());
        if (c == null || s == null) return;
        Soldier it = c.soldiers().stream().filter(x -> x.index() == t.soldier() && x.generation() == t.generation()).findFirst().orElse(null);
        if (it == null) return;
        Vec3 at = place(scene(s, c).pose(it, clock), s);
        // A little slack for lag, on top of normal reach.
        if (at == null || player.getEyePosition().distanceTo(at) > player.entityInteractionRange() + 3) return;
        if (t.hit()) {
            if (slay(s.city, it, at)) deed(player, t.city(), "kill", 1);
        } else {
            grab(player, it, c.id(), c.faction());
        }
    }

    private boolean grab(ServerPlayer player, Soldier it, int city, int faction) {
        if (dev.clayfolk.folk.Shrinking.small(player)) {
            player.sendOverlayMessage(Component.translatable("message.clayfolk.small.heavy"));
            return false;
        }
        if (!player.getMainHandItem().isEmpty() || !struck.add(it.key())) return false;
        cityAct("grab", city, "soldier", it.index(), "generation", it.generation());
        deed(player, city, "grab", 1);
        player.setItemInHand(InteractionHand.MAIN_HAND, CompanionItem.stack(new Rider(Rider.nameFor(it.hash(3)), faction, city, Rider.MAX_HEALTH)));
        letFall(city, it, player.position());
        return true;
    }

    /** Envoys can be hit or picked up far from their own city. True if it was one. */
    private boolean touchEnvoy(ServerPlayer player, Packets.Touch touch) {
        Soldier it = envoy(touch.soldier(), touch.generation());
        for (Trip t : trips()) {
            int who = t.city() == touch.city() ? t.party().indexOf(it.key()) : -1;
            if (who < 0) continue;
            Vec3 at = place(t.pose(who, clock), player.getY());
            if (at == null || player.getEyePosition().distanceTo(at) > player.entityInteractionRange() + 3) return true;
            if (!touch.hit()) {
                if (grab(player, it, t.city(), t.faction())) spill(t, at);
            }
            else if (stop(t, it, at)) blame(player, t, "kill");
            return true;
        }
        return false;
    }

    /** Kills a traveller, who drops their part of the load. */
    private boolean stop(Trip t, Soldier it, Vec3 at) {
        if (!slay(t.city(), it, at)) return false;
        spill(t, at);
        return true;
    }

    private void spill(Trip t, Vec3 at) {
        for (CoreView.Envoys e : view.envoys()) {
            if (e.letter() == null || e.city() != t.city() || e.left() != t.left() || t.what() != Trip.What.RUNNER) continue;
            level.addFreshEntity(new ItemEntity(level, at.x, at.y + 0.2, at.z, dev.clayfolk.folk.LetterItem.stack(post.read(e.letter()))));
        }
        // Others may have fallen this very moment, before the core could say so.
        int before = (int) t.party().stream().filter(struck::contains).count() - 1, people = t.party().size();
        Cargo left = t.load();
        for (int i = 0; i < before; i++) left = new Cargo(left.good(), left.count() - left.part(people - i).count());
        for (ItemStack i : left.part(people - before).items()) level.addFreshEntity(new ItemEntity(level, at.x, at.y + 0.2, at.z, i));
    }

    /** Whoever stops robbers is a friend of those they were after. */
    private void blame(ServerPlayer p, Trip t, String deed) {
        deed(p, t.city(), deed, 1);
        if (t.what() == Trip.What.ROBBERS && t.answer() < 0) deed(p, t.about(), "guard", 1);
    }

    private static Soldier envoy(int index, int generation) {
        return new Soldier(index, generation, Soldier.ENVOY, -1, 0, 0, 0);
    }

    /** Kills a picture for real. False if it already happened. */
    boolean slay(int city, Soldier it, Vec3 at) {
        if (!struck.add(it.key())) return false;
        cityAct("slay", city, "soldier", it.index(), "generation", it.generation());
        SoldierMob.crumble(level, at);
        level.addFreshEntity(new ItemEntity(level, at.x, at.y + 0.2, at.z, new ItemStack(Items.CLAY_BALL, SLAIN_BALLS)));
        letFall(city, it, at);
        return true;
    }

    /** The tool they were using, for whoever wants it. */
    private void letFall(int city, Soldier it, Vec3 at) {
        Tool t = Tool.held(it.tool());
        if (Scene.Crew.of(it.tool()) != null) loans.struck(city, it.tool(), at);
        if (t != null) level.addFreshEntity(new ItemEntity(level, at.x, at.y + 0.2, at.z, new ItemStack(Fine.held(it.tool()).item(t))));
    }

    /** Where a pose really is, or null if hidden. */
    Vec3 place(Scene.Pose p, Site s) {
        return place(p, s.center.getY());
    }

    private Vec3 place(Scene.Pose p, double level0) {
        if (p == null || p.act() == Scene.Act.HIDDEN) return null;
        int x = (int) Math.floor(p.x()), z = (int) Math.floor(p.z());
        if (!Ground.loaded(level, x, z)) return null;
        if (p.act().aloft()) return new Vec3(p.x(), p.y(), p.z());
        double hint = Double.isNaN(p.y()) ? Math.max(Ground.top(level, x, z), level0 - 20) : p.y();
        return new Vec3(p.x(), Ground.feet(level, p.x(), p.z(), hint), p.z());
    }

    /** Where the fire of a city is, or that of an outpost if there is no such city. Null if it has no place in the world yet. */
    BlockPos fire(int city, long x, long z) {
        Site s = city < 0 ? null : site(city);
        return s != null ? s.center : city < 0 && save != null ? Outposts.fire(save.outposts, x, z) : null;
    }

    /** A spot on the core's map. The height is not known. */
    Vec3 place(long x, long z) {
        return new Vec3(worldX(x) + 0.5, 0, worldZ(z) + 0.5);
    }

    /** The same, for tests elsewhere. */
    public Vec3 spot(long x, long z) {
        return place(x, z);
    }

    /** Whether a living city or an outpost is there that has not been given its place in the world yet. */
    boolean waiting(int city, long x, long z) {
        if (city < 0) return outposts.waiting(save.outposts, view.outposts(), x, z);
        CoreView.Brief b = city < view.all().size() ? view.all().get(city) : null;
        return b != null && b.alive() && b.x() == x && b.z() == z && !nowhere.contains(city);
    }

    /** Everyone who can be seen in a city right now, or as many as there is time for. */
    Map<Soldier, Vec3> visible(Site s) {
        CoreView.City c = view.cities().get(s.city);
        Map<Soldier, Vec3> out = new HashMap<>();
        if (c == null) return out;
        Scene scene = scene(s, c);
        List<Soldier> all = c.soldiers();
        // From anyone on, so that if time is always short it is not always the same people who are left out.
        int from = all.isEmpty() ? 0 : level.getRandom().nextInt(all.size());
        long until = System.nanoTime() + LOOK_NANOS;
        for (int i = 0; i < all.size() && System.nanoTime() < until; i++) {
            Soldier it = all.get((from + i) % all.size());
            if (struck.contains(it.key())) continue;
            Vec3 at = place(scene.pose(it, clock), s);
            if (at != null) out.put(it, at);
        }
        return out;
    }

    /** Big careless feet. Crouching is always safe, and most jump clear. */
    private void stomp() {
        for (ServerPlayer p : level.players()) {
            if (p.isShiftKeyDown() || p.isSpectator() || dev.clayfolk.folk.Shrinking.small(p) || !p.onGround() || p.getKnownMovement().horizontalDistanceSqr() < 0.01) continue;
            for (Site s : sites()) {
                if (s.ruin || s.distanceTo(p.getX(), p.getZ()) > 80) continue;
                for (var e : visible(s).entrySet()) {
                    if (e.getValue().distanceToSqr(p.position()) > 0.16 || level.getRandom().nextInt(4) != 0) continue;
                    if (slay(s.city, e.getKey(), e.getValue())) deed(p, s.city, "stomp", 1);
                }
            }
            for (Trip t : Envoys.near(trips(), p, 12, clock)) {
                for (int i = 0; i < t.party().size(); i++) {
                    Vec3 at = place(t.pose(i, clock), p.getY());
                    if (at == null || at.distanceToSqr(p.position()) > 0.16 || level.getRandom().nextInt(4) != 0) continue;
                    long key = t.party().get(i);
                    if (stop(t, envoy((int) (key >> 32), (int) key), at)) blame(p, t, "stomp");
                }
            }
        }
    }

    public void showCard(ServerPlayer p, BlockPos hearth) {
        Outposts.Camp post = save == null ? null : Outposts.at(save.outposts, hearth);
        if (post != null) {
            p.sendOverlayMessage(outposts.word(post, name(post.site.city)));
            return;
        }
        Site s = siteAt(hearth);
        if (core != null && s != null && p.isShiftKeyDown() && loans.ask(p, s)) return;
        CoreView.City c = s == null ? null : view.cities().get(s.city);
        if (c == null) {
            p.sendOverlayMessage(Component.translatable("message.clayfolk.cold"));
            return;
        }
        int[] jobs = new int[5];
        for (Soldier it : c.soldiers()) {
            jobs[switch (it.job()) {
                case Soldier.DIG, Soldier.RENEW, Soldier.POST -> 1;
                case Soldier.HAUL -> 2;
                case Soldier.BUILD -> 3;
                case Soldier.SCOUT, Soldier.ENVOY, Soldier.TRADE, Soldier.ROB, Soldier.RUN, Soldier.FORAY, Soldier.SUPPLY, Soldier.AID -> 4;
                default -> 0;
            }]++;
        }
        CoreView.Relation r = c.relations().get(p.getStringUUID());
        CoreView.Status h = c.status();
        ServerPlayNetworking.send(p, new Packets.Card(s.name(), c.faction(), c.great() ? GREAT : c.stage(), c.people(), (int) (c.stock() / BLOCK), s.piecesUp(),
                r == null ? "unknown" : r.theory(), r == null ? "avoid" : r.approach(), r == null ? 0 : r.trust(),
                Arrays.stream(jobs).boxed().toList(), c.golems().stream().map(CoreView.Golem::kind).sorted().toList(),
                c.wall().tier(), c.wall().most() == 0 ? 0 : (int) (c.wall().pieces() * 100 / c.wall().most()),
                h.plan(), List.of(h.health(), h.people(), h.food(), h.supply(), h.homes(), h.safety()), truces(s.city),
                c.gems().shaping() ? (int) (c.gems().done(view.now()) * 100) : -1, c.gems().have(), c.gems().need(),
                wonders(c, view.now()), war(c, r)));
    }

    /** What to say about its wonders: first the news, in a few words, and then each of them. Empty if there is nothing. */
    static List<Component> wonders(CoreView.City c, long now) {
        List<Component> all = new ArrayList<>();
        Component busy = null;
        for (CoreView.Wonder w : c.wonders()) {
            Component name = Component.translatable("wonder.clayfolk." + w.kind().id());
            boolean whole = w.finished() && w.percent() >= 100;
            all.add(whole ? name : Component.translatable("screen.clayfolk.wonder.part", name, w.percent()));
            if (!whole) busy = all.getLast();
        }
        if (c.pit() != null) all.add(Component.translatable("screen.clayfolk.pit", c.pit().percent()));
        CoreView.Treasure t = c.treasure();
        if (t != null && (c.great() || t.have() > 0)) {
            all.add(Component.translatable("screen.clayfolk.wonder.rare." + t.kind().id(), t.have(), t.need()));
            if (busy == null) busy = all.getLast();
        }
        CoreView.Altar a = c.tools().altar();
        for (Marvel m : a.have()) all.add(Component.translatable("screen.clayfolk.altar.has", FolkContent.thing(m).getDefaultInstance().getHoverName()));
        if (a.making() != null) all.add(Component.translatable("screen.clayfolk.altar.making", FolkContent.thing(a.making()).getDefaultInstance().getHoverName(), a.percent(now)));
        int n = c.wonders().size();
        if (all.isEmpty()) return all;
        all.addFirst(n < 2 ? busy == null ? all.getFirst() : busy
                : busy == null ? Component.translatable("screen.clayfolk.wonders", n) : Component.translatable("screen.clayfolk.wonders.and", n, busy));
        return all;
    }

    /** What they say about war, and whom they answer to. Only friends hear what they are up to. */
    private List<Component> war(CoreView.City c, CoreView.Relation r) {
        List<Component> out = new ArrayList<>();
        if (c.demand() != null) {
            CoreView.Demand d = c.demand();
            out.add(Component.translatable("screen.clayfolk.demand." + d.goal(), name(d.from())));
            out.add(Component.translatable("screen.clayfolk.demand.might", d.might(), d.home()));
        } else if (c.campaign() != null) {
            CoreView.Campaign w = c.campaign();
            if (r != null && r.trust() >= TOLD) {
                out.add(Component.translatable("screen.clayfolk.war." + w.goal(), name(w.target())));
                long days = Math.max(0, Math.ceilDiv(w.leaves() - view.now(), (long) DAY));
                out.add(Component.translatable("screen.clayfolk.war.ready" + (days < 2 ? "." + days : ""), days, w.armed()));
            } else {
                out.add(Component.translatable("screen.clayfolk.war.secret"));
            }
        }
        CoreView.Brief me = c.id() < view.all().size() ? view.all().get(c.id()) : null;
        Component stable = out.size() < 2 ? Stables.line(c.stable()) : null;
        if (stable != null) out.add(stable);
        if (me != null && out.size() < 2) {
            for (Component line : Empires.lines(this, view, c, r != null && r.trust() >= TOLD)) if (out.size() < 2) out.add(line);
        }
        List<String> allies = allies(c.id());
        if (!allies.isEmpty() && out.size() < 2) out.add(allies.size() == 1 ? Component.translatable("screen.clayfolk.ally", allies.getFirst()) : Component.translatable("screen.clayfolk.allies", allies.size()));
        // To those they trust they say where their kind come up, if that is not far.
        Site s = site(c.id());
        BlockPos seep = s == null || r == null || r.trust() < Director.FRIEND || out.size() >= 2 ? null : nearestSeep(s.center.getX(), s.center.getZ(), KNOWN_SEEP);
        if (seep != null) {
            int dx = seep.getX() - s.center.getX(), dz = seep.getZ() - s.center.getZ();
            String way = WAYS[Math.floorMod(Math.round((float) (Math.toDegrees(Math.atan2(dx, -dz)) / 45)), 8)];
            out.add(Component.translatable("screen.clayfolk.seep", Component.translatable("way.clayfolk." + way), (int) Math.hypot(dx, dz)));
        }
        return out;
    }

    /** A player stands by a city that faces an army. */
    void stand(int city) {
        if (city >= 0) cityAct("stand", city);
    }

    /** The names of the rivals a city has a truce with, and nothing more. */
    List<String> truces(int city) {
        return agreed(city, false);
    }

    List<String> allies(int city) {
        return agreed(city, true);
    }

    private List<String> agreed(int city, boolean ally) {
        return view.truces().stream().filter(t -> (t.a() == city || t.b() == city) && t.ally() == ally).map(t -> name(t.a() == city ? t.b() : t.a())).toList();
    }

    public void wave(ServerPlayer p) {
        director.wave(p);
    }

    /** Killing what hunts them makes you a friend. */
    public void hunterKilled(ServerPlayer p, LivingEntity what) {
        if (core == null) return;
        for (Site s : sites()) {
            if (!s.ruin && s.distanceTo(what.getX(), what.getZ()) < 32) {
                deed(p, s.city, "guard", 1);
                director.pleased(p, s.city);
            }
        }
    }

    public void playerDied(ServerPlayer p) {
        director.died(p);
    }

    // ---- Looking things up ----

    ServerLevel level() {
        return level;
    }

    Director director() {
        return director;
    }

    CoreView view() {
        return view;
    }

    public long clock() {
        return clock;
    }

    List<Site> sites() {
        return save == null ? List.of() : save.sites;
    }

    Site site(int city) {
        for (Site s : sites()) if (s.city == city && !s.ruin) return s;
        return null;
    }

    private Pit pit(int deposit) {
        for (Pit p : save.pits) if (p.deposit == deposit) return p;
        return null;
    }

    private Site siteAt(BlockPos hearth) {
        for (Site s : sites()) if (s.fires().contains(hearth) && !s.ruin) return s;
        return null;
    }

    boolean loaded(BlockPos p, int r) {
        for (int x = p.getX() - r >> 4; x <= p.getX() + r >> 4; x++) {
            for (int z = p.getZ() - r >> 4; z <= p.getZ() + r >> 4; z++) if (!Ground.loaded(level, x << 4, z << 4)) return false;
        }
        return true;
    }

    /** Whether this city likes a player as much as it would to send its avatar along with them. */
    public boolean isFriend(ServerPlayer p, int city) {
        CoreView.City c = core == null ? null : view.cities().get(city);
        CoreView.Relation r = c == null ? null : c.relations().get(p.getStringUUID());
        return r != null && r.trust() >= Director.FRIEND;
    }

    /** The hearth of a living city, or null. */
    public BlockPos center(int city) {
        Site s = core == null ? null : site(city);
        return s == null ? null : s.center;
    }

    public BlockPos nearestCamp(double x, double z, double range) {
        if (core == null) return null;
        return sites().stream().filter(s -> !s.ruin && s.distanceTo(x, z) < range)
                .min((a, b) -> Double.compare(a.distanceTo(x, z), b.distanceTo(x, z))).map(s -> s.center).orElse(null);
    }

    public int cityAt(BlockPos hearth) {
        Site s = siteAt(hearth);
        return s == null ? -1 : s.city;
    }

    /** The city sends someone out to face a fox, or a stray that means trouble. */
    public LivingEntity defend(ServerLevel level, BlockPos camp, LivingEntity against, int count) {
        Site s = siteAt(camp);
        return s == null ? null : director.defend(s, against, count);
    }

    /** How far from the fire a stray that means trouble gets before anyone minds: the wall, if there is one. */
    public double edge(BlockPos camp) {
        Site s = siteAt(camp);
        Ring r = s == null ? null : s.outer != null && s.outer.finished() ? s.outer : s.ring();
        return r == null ? 14 : Math.max(14, r.radius + 4);
    }

    /** -1 if there is no such city. */
    public int factionOf(int city) {
        return city < 0 || city >= view.all().size() ? -1 : view.all().get(city).faction();
    }

    /** Strays start a camp here if there is room for one. Those a player made settle for less. */
    public boolean found(double x, double z, int count, boolean made) {
        return found(x, z, count, made, null);
    }

    /** With {@code faction} they belong to that one, and otherwise the core picks. */
    public boolean found(double x, double z, int count, boolean made, Faction faction) {
        int apart = made ? 90 : 250;
        if (core == null) return false;
        for (CoreView.Brief b : view.all()) if (b.alive() && Math.hypot(worldX(b.x()) - x, worldZ(b.z()) - z) < apart) return false;
        JsonObject o = act("found");
        o.addProperty("x", (long) x - save.origin.getX() + size / 2);
        o.addProperty("z", (long) z - save.origin.getZ() + size / 2);
        o.addProperty("count", count);
        o.addProperty("made", made);
        if (faction != null) o.addProperty("faction", faction.ordinal());
        acts.add(o);
        return true;
    }

    public BlockPos nearestClay(double x, double z) {
        if (core == null) return null;
        return view.deposits().stream().filter(d -> d.pieces() > 0).map(d -> new BlockPos(worldX(d.x()), 0, worldZ(d.z())))
                .min((a, b) -> Double.compare(Math.hypot(a.getX() - x, a.getZ() - z), Math.hypot(b.getX() - x, b.getZ() - z))).orElse(null);
    }

    /** Where the nearest living city is, seen or not. */
    public BlockPos nearestCity(double x, double z) {
        if (core == null) return null;
        return view.all().stream().filter(CoreView.Brief::alive).map(b -> {
            Site s = site(b.id());
            return s != null ? s.center : new BlockPos(worldX(b.x()), 0, worldZ(b.z()));
        }).min((a, b) -> Double.compare(Math.hypot(a.getX() - x, a.getZ() - z), Math.hypot(b.getX() - x, b.getZ() - z))).orElse(null);
    }

    /** For trying things out: the nearest city to {@code p} makes a truce with the nearest rival past a camp, or any rival. */
    public boolean truce(ServerPlayer p) {
        return deal(p, "truce", "a", "b");
    }

    /** For trying things out: the same, but they become allies. */
    public boolean ally(ServerPlayer p) {
        return deal(p, "ally", "a", "b");
    }

    /** For trying things out: the nearest camp answers to a rival from now on. */
    public boolean swear(ServerPlayer p) {
        return deal(p, "swear", "city", "to");
    }

    /** For trying things out: the nearest city that answers to another has had enough of it. */
    public boolean rebel(ServerPlayer p) {
        CoreView.Brief who = view.all().stream().filter(b -> b.alive() && b.liege() != b.id())
                .min(Comparator.comparingDouble(b -> Math.hypot(worldX(b.x()) - p.getX(), worldZ(b.z()) - p.getZ()))).orElse(null);
        if (who == null) return false;
        JsonObject o = act("swear");
        o.addProperty("city", who.id());
        o.addProperty("to", who.liege());
        o.addProperty("unrest", 100);
        acts.add(o);
        return true;
    }

    /** For trying things out: that ally sends soldiers to the nearest camp. */
    public boolean help(ServerPlayer p) {
        return deal(p, "rescue", "to", "from");
    }

    /** A fight on the road, for whoever is near enough to see it, and news for those at the caravan's home. */
    private void robbed(JsonObject n, boolean caravan) {
        int city = n.get("city").getAsInt();
        boolean won = n.get("won").getAsBoolean();
        Component text = Component.translatable("message.clayfolk." + (caravan ? won ? "robbed" : "held_off" : won ? "plundered" : "outpost.held"), name(city), name(n.get("by").getAsInt()));
        Vec3 spot = place(n.get("x").getAsLong(), n.get("z").getAsLong());
        heard(city, spot, text);
        BlockPos fire = caravan ? null : fire(-1, n.get("x").getAsLong(), n.get("z").getAsLong());
        if (fire != null) spot = Vec3.atBottomCenterOf(fire);
        ServerPlayer near = level.getNearestPlayer(spot.x, level.getSeaLevel(), spot.z, -1, false) instanceof ServerPlayer p ? p : null;
        if (near == null || Math.hypot(near.getX() - spot.x, near.getZ() - spot.z) >= 64) return;
        double y = Ground.feet(level, spot.x, spot.z, fire == null ? near.getY() : fire.getY());
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.POOF, spot.x, y + 0.3, spot.z, 12, 0.6, 0.2, 0.6, 0.02);
        level.playSound(null, spot.x, y, spot.z, SoundEvents.DECORATED_POT_SHATTER, SoundSource.NEUTRAL, 0.6f, 1.6f);
    }

    /** For those at the city, and those at a spot far from it. */
    private void heard(int city, Vec3 spot, Component text) {
        Site home = site(city);
        for (ServerPlayer p : level.players()) {
            if (Math.hypot(p.getX() - spot.x, p.getZ() - spot.z) < 64 || home != null && home.distanceTo(p.getX(), p.getZ()) < 128) p.sendOverlayMessage(text);
        }
    }

    /** For trying things out: the nearest camp gets an outpost for this, with people in it. */
    public boolean outpost(double x, double z, Cargo.Good ware) {
        BlockPos at = nearestCamp(x, z, 1000);
        if (at == null) return false;
        cityAct("outpost", cityAt(at), "ware", ware.name().toLowerCase(java.util.Locale.ROOT));
        return true;
    }

    /** For trying things out: the nearest camp sends a caravan to one of its outposts, if it has any. */
    public boolean supply(double x, double z) {
        BlockPos at = nearestCamp(x, z, 1000);
        if (at == null) return false;
        cityAct("supply", cityAt(at));
        return true;
    }

    /** For trying things out: the nearest camp helps its neighbor, with people or with clay. */
    public boolean aid(ServerPlayer p, boolean people) {
        if (!toNeighbor(p, "aid")) return false;
        acts.get(acts.size() - 1).getAsJsonObject().addProperty("need", people ? "people" : "clay");
        return true;
    }

    /** For trying things out: a rival goes for the nearest camp's outpost. */
    public boolean foray(ServerPlayer p) {
        return deal(p, "foray", "to", "from");
    }

    /** How many were born in a city since the world was opened, for tests. */
    public int born(int city) {
        return born.getOrDefault(city, 0);
    }

    /** Where the fires of the outposts near players are, for tests. */
    public List<Site> outposts() {
        return save == null ? List.of() : save.outposts.stream().filter(c -> c.now != null).map(c -> c.site).toList();
    }

    /** For trying things out: the nearest camp sends a caravan to the nearest other city, friend or not. */
    public boolean caravan(ServerPlayer p) {
        return toNeighbor(p, "trade");
    }

    private boolean toNeighbor(ServerPlayer p, String kind) {
        BlockPos at = nearestCamp(p.getX(), p.getZ(), 1000);
        if (at == null) return false;
        CoreView.Brief me = view.all().get(siteAt(at).city);
        CoreView.Brief other = view.all().stream().filter(b -> b.alive() && b.id() != me.id())
                .min(Comparator.comparingDouble(b -> Math.hypot(b.x() - me.x(), b.z() - me.z()))).orElse(null);
        if (other == null) return false;
        JsonObject o = act(kind);
        o.addProperty("from", me.id());
        o.addProperty("to", other.id());
        acts.add(o);
        return true;
    }

    /** Whether the clay people's night has come, when gates are shut to strangers. */
    boolean night() {
        return Math.floorMod(clock, 24_000L) >= Trip.WORK;
    }

    /** Where a city is, or null if it never was. */
    public BlockPos whereabouts(int city) {
        if (core == null || city < 0 || city >= view.all().size()) return null;
        Site s = site(city);
        CoreView.Brief b = view.all().get(city);
        return s != null ? s.center : new BlockPos(worldX(b.x()), 0, worldZ(b.z()));
    }

    void entrust(int city, ServerPlayer p, boolean force) {
        if (core == null) return;
        JsonObject o = act("entrust");
        o.addProperty("city", city);
        o.addProperty("player", p.getStringUUID());
        o.addProperty("force", force);
        acts.add(o);
    }

    void deliver(int city, int from, int id, ServerPlayer p, boolean opened) {
        JsonObject o = act("deliver");
        o.addProperty("city", city);
        o.addProperty("from", from);
        o.addProperty("id", id);
        o.addProperty("player", p.getStringUUID());
        o.addProperty("opened", opened);
        acts.add(o);
    }

    SoldierMob messenger(Site s) {
        CoreView.City c = view.cities().get(s.city);
        return c == null || c.people() < 3 ? null : director.send(s, SoldierMob.Role.ENVOY, 1);
    }

    /** For trying things out: the nearest camp gives the player a letter, whatever it thinks of them. */
    public boolean letter(ServerPlayer p) {
        BlockPos at = nearestCamp(p.getX(), p.getZ(), 1000);
        if (at == null) return false;
        entrust(siteAt(at).city, p, true);
        return true;
    }

    /** One of them walks over to a player with this. */
    void hand(ServerPlayer p, Site s, ItemStack what) {
        post.bring(p, s, what);
    }

    Interpreters interpreters() {
        return interpreters;
    }

    /** For trying things out: the nearest camp writes the player a note, whatever it thinks of them. */
    public boolean note(ServerPlayer p) {
        BlockPos at = nearestCamp(p.getX(), p.getZ(), 200);
        return at != null && interpreters.write(p, siteAt(at));
    }

    List<Loans.Loan> loans() {
        return save.loans;
    }

    Hunts hunts() {
        return hunts;
    }

    /** Something that is kept with the world is different now. */
    void changed() {
        save.setDirty();
    }

    void horn(net.minecraft.world.phys.Vec3 at, float pitch) {
        level.playSound(null, BlockPos.containing(at), SoundEvents.GOAT_HORN_SOUND_VARIANTS.get(2).value(), SoundSource.HOSTILE, 1.5f, pitch);
    }

    AvatarWork labour() {
        return labour;
    }

    List<Pit> pits() {
        return save == null ? List.of() : save.pits;
    }

    Brigade brigade() {
        return brigade;
    }

    Loans lent() {
        return loans;
    }

    void dirty() {
        save.setDirty();
    }

    /** Tells the core, and remembers to save. */
    void changed(String kind, int city, Object... more) {
        cityAct(kind, city, more);
        dirty();
    }

    /** For trying things out: the nearest camp gets a shovel, an axe and a pickaxe from this player. */
    public boolean gear(ServerPlayer p) {
        BlockPos at = nearestCamp(p.getX(), p.getZ(), 1000);
        if (at == null) return false;
        for (var i : List.of(Items.IRON_SHOVEL, Items.IRON_AXE, Items.IRON_PICKAXE)) loans.accept(siteAt(at), p, new ItemStack(i));
        return true;
    }

    /** Where a city lays out its tools, for tests. */
    Vec3 rack(int city) {
        return rack.at(city);
    }

    /** For trying things out: the mine of the nearest camp gets down to the next kind of ore. */
    public boolean mine(ServerPlayer p) {
        BlockPos at = nearestCamp(p.getX(), p.getZ(), 1000);
        if (at == null) return false;
        cityAct("sink", siteAt(at).city, "depth", 300);
        return true;
    }

    /** For trying things out: the mine of the nearest camp breaks through to the land below. */
    public boolean breach(ServerPlayer p) {
        BlockPos at = nearestCamp(p.getX(), p.getZ(), 1000);
        if (at == null) return false;
        cityAct("breach", siteAt(at).city);
        return true;
    }

    /** Where the nearest seep is, in words, or null if the world has none. */
    public String seep(ServerPlayer p) {
        BlockPos at = nearestSeep(p.getX(), p.getZ(), Double.MAX_VALUE);
        if (at == null) return null;
        int dx = at.getX() - p.getBlockX(), dz = at.getZ() - p.getBlockZ();
        String way = WAYS[Math.floorMod(Math.round((float) (Math.toDegrees(Math.atan2(dx, -dz)) / 45)), 8)].replace('_', '-');
        return "The nearest seep is " + (int) Math.hypot(dx, dz) + " blocks to the " + way + ", at " + at.getX() + " " + at.getZ()
                + (laidSeep(at) ? ". It is in the ground" : ". It is laid when someone comes within " + Seeps.NEAR + " blocks");
    }

    /** For trying things out: the nearest camp has a lump of clay that gets up. */
    public boolean wake(ServerPlayer p) {
        BlockPos at = nearestCamp(p.getX(), p.getZ(), 1000);
        if (at == null) return false;
        cityAct("wake", siteAt(at).city);
        return true;
    }

    /** Where the lump of a city is, for tests. */
    Vec3 lump(int city) {
        return wakers.at(city);
    }

    /** The way there from the fire, for tests. */
    Route mineWay(int city) {
        return mines.way(city);
    }

    /** Where the mouth of a city's mine is, for tests. */
    Vec3 mouth(int city) {
        return mines.at(city);
    }

    /** For trying things out: the nearest camp gets some of every tool. */
    public boolean tools(ServerPlayer p) {
        BlockPos at = nearestCamp(p.getX(), p.getZ(), 1000);
        if (at == null) return false;
        for (Tool t : Tool.values()) cityAct("tools", siteAt(at).city, "tool", t.id(), "count", 5);
        return true;
    }

    /** For trying things out: the nearest camp sends a runner to the nearest other city. */
    public boolean runner(ServerPlayer p) {
        return toNeighbor(p, "write");
    }

    /** For trying things out: the nearest camp's rival goes after its caravan, if it has one on the road. */
    public boolean rob(ServerPlayer p) {
        return deal(p, "rob", "to", "from");
    }

    /** For trying things out: the same, but sends envoys, who may be turned away. */
    public boolean envoys(ServerPlayer p) {
        return deal(p, "envoys", "from", "to");
    }

    /** For trying things out: the same, and they bring what peace costs. */
    public boolean offer(ServerPlayer p) {
        return deal(p, "offer", "from", "to");
    }

    /** The same for two cities, for tests. */
    void offer(int from, int to) {
        JsonObject o = act("offer");
        o.addProperty("from", from);
        o.addProperty("to", to);
        acts.add(o);
    }

    private boolean deal(ServerPlayer p, String kind, String us, String them) {
        BlockPos at = nearestCamp(p.getX(), p.getZ(), 1000);
        if (at == null) return false;
        Site s = siteAt(at);
        CoreView.Brief me = view.all().get(s.city);
        CoreView.Brief rival = view.all().stream().filter(b -> b.alive() && !b.friend(me))
                .min(Comparator.comparing((CoreView.Brief b) -> b.stage() == 0).thenComparingDouble(b -> Math.hypot(b.x() - me.x(), b.z() - me.z()))).orElse(null);
        if (rival == null) return false;
        JsonObject o = act(kind);
        o.addProperty(us, s.city);
        o.addProperty(them, rival.id());
        acts.add(o);
        return true;
    }

    /** The flag a city flies, or null. */
    net.minecraft.world.entity.Display.ItemDisplay flag(int city) {
        return flags.up(city);
    }

    /** Where a city is or would be, for tests. */
    public BlockPos where(int city) {
        CoreView.Brief b = view.all().get(city);
        return new BlockPos(worldX(b.x()), 0, worldZ(b.z()));
    }

    /** For trying things out: the nearest city gets ready for a war on its nearest rival. */
    public boolean war(ServerPlayer p, String goal, int days) {
        if (!deal(p, "war", "from", "to")) return false;
        JsonObject o = acts.get(acts.size() - 1).getAsJsonObject();
        o.addProperty("goal", goal);
        o.addProperty("days", days);
        return true;
    }

    /** For trying things out: the nearest rival marches on the nearest city, and says what it wants before it fights. */
    public boolean demand(ServerPlayer p, String goal) {
        if (nothingToFightOver(p) || !deal(p, "raid", "to", "from")) return false;
        acts.get(acts.size() - 1).getAsJsonObject().addProperty("goal", goal);
        return true;
    }

    /** The nearest camp has dug up all its clay and not yet found more, so nobody marches on it. */
    private boolean nothingToFightOver(ServerPlayer p) {
        BlockPos at = nearestCamp(p.getX(), p.getZ(), 1000);
        CoreView.City c = at == null ? null : view.cities().get(siteAt(at).city);
        return c != null && c.holdings().isEmpty();
    }

    /** For trying things out: the nearest city to {@code p} is raided by its nearest neighbour. */
    public boolean raid(ServerPlayer p, String way) {
        BlockPos at = nearestCamp(p.getX(), p.getZ(), 1000);
        if (at == null) return false;
        if (nothingToFightOver(p)) return false;
        Site s = siteAt(at);
        CoreView.Brief target = view.all().get(s.city);
        CoreView.Brief from = view.all().stream().filter(b -> b.alive() && b.id() != s.city)
                .min((a, b) -> Double.compare(Math.hypot(a.x() - target.x(), a.z() - target.z()), Math.hypot(b.x() - target.x(), b.z() - target.z()))).orElse(null);
        if (from == null) return false;
        JsonObject o = act("raid");
        o.addProperty("from", from.id());
        o.addProperty("to", s.city);
        if (way != null) o.addProperty("way", way);
        acts.add(o);
        return true;
    }

    /** For trying things out: the avatar of a rival, or of a city of its own, goes for the nearest camp alone. */
    public boolean lone(ServerPlayer p) {
        BlockPos at = nearestCamp(p.getX(), p.getZ(), 1000);
        if (at == null || nothingToFightOver(p)) return false;
        Site s = siteAt(at);
        CoreView.Brief target = view.all().get(s.city);
        CoreView.Brief from = view.all().stream().filter(b -> b.alive() && b.id() != s.city)
                .min((a, b) -> Double.compare(Math.hypot(a.x() - target.x(), a.z() - target.z()), Math.hypot(b.x() - target.x(), b.z() - target.z()))).orElse(null);
        if (from == null) return false;
        JsonObject o = act("lone");
        o.addProperty("from", from.id());
        o.addProperty("to", s.city);
        acts.add(o);
        return true;
    }

    /** For trying things out: the avatar of the nearest city comes for {@code p} in half a minute, if there is one and they are hated. */
    public boolean hunt(ServerPlayer p) {
        BlockPos at = nearestCamp(p.getX(), p.getZ(), Hunts.REACH);
        return at != null && hunts.send(siteAt(at).city, p, 600);
    }

    /** For trying things out: the nearest city tries this on {@code p} now. */
    public boolean attempt(ServerPlayer p, String approach) {
        BlockPos at = nearestCamp(p.getX(), p.getZ(), 64);
        return at != null && director.begin(siteAt(at), p, approach);
    }

    public boolean paused() {
        return core == null;
    }

    /** For tests. Null while cities are paused. */
    public ClayCore.Status status() {
        return core == null ? null : core.status();
    }

    /** For tests: where the largest city of each of the {@code n} strongest factions is. */
    public List<BlockPos> largest(int n) {
        Map<Integer, CoreView.Brief> best = new HashMap<>();
        for (CoreView.Brief b : view.all()) if (b.alive()) best.merge(b.faction(), b, (x, y) -> y.people() > x.people() ? y : x);
        return best.values().stream().sorted((a, b) -> Long.compare(b.people(), a.people())).limit(n).map(b -> new BlockPos(worldX(b.x()), 0, worldZ(b.z()))).toList();
    }

    /** For tests: the middle of the gate of a long wall nearest to here, or null. */
    public Vec3 longGate(Vec3 near) {
        return longWalls().stream().flatMap(w -> w.stretches.stream()).flatMap(s -> s.gates.stream().map(g -> Walls.middle(g, s.columns)))
                .min(java.util.Comparator.comparingDouble(near::distanceTo)).orElse(null);
    }

    /** For tests: how the walked paths turned out. */
    public String paths() {
        int n = 0, straight = 0, waiting = 0, climbs = 0, lava = 0;
        for (Site s : sites()) {
            for (Route r : s.routes.values()) {
                n++;
                if (!r.found) {
                    straight++;
                    if (!r.complete) waiting++;
                    Clayfolk.LOG.info("{} has no way from {} to {}", s.name(), s.center.toShortString(), BlockPos.containing(r.end()).toShortString());
                }
                if (r.found) climbs = Math.max(climbs, r.steepest());
                lava += r.inLava(level);
            }
        }
        return n + " paths, " + straight + " with no way through (" + waiting + " of them until more country is loaded), steepest step " + climbs + ", " + lava + " points in lava";
    }

    public List<Site> places() {
        return List.copyOf(sites());
    }

    /** What clients near each city should have, for tests. */
    public List<byte[]> shared() {
        List<byte[]> out = new ArrayList<>();
        for (CoreView.City c : view.cities().values()) {
            Site s = site(c.id());
            if (s != null && c.alive()) out.add(Packets.write(scene(s, c), c.soldiers()));
        }
        return out;
    }

    public CoreView seen() {
        return view;
    }

    /** For tests: how many legs have been planned of a city's roads to rivals. */
    public long truceRoads(int city) {
        return save.roads.stream().filter(h -> h.truce() && (h.line.get(0) == city || h.line.get(1) == city)).mapToLong(h -> h.legs.size()).sum();
    }

    public String describe() {
        if (core == null) return "Clayfolk cities are paused: " + paused + ". The rest of the game is not affected, and saved cities are kept.";
        ClayCore.Status s = core.status();
        StringBuilder out = new StringBuilder("Clayfolk day " + s.tick() / DAY + ": " + s.cities() + " camps and cities, " + s.people() + " people, " + s.strays() + " strays");
        for (Site site : sites()) {
            CoreView.City c = view.cities().get(site.city);
            if (c == null) continue;
            out.append("\n").append(site.name()).append(" (").append(site.folk().title).append(") at ").append(site.center.toShortString())
                    .append(": ").append(c.people()).append(" people, ").append(site.piecesUp()).append(" pieces built, health ").append(c.status().health()).append("%, ")
                    .append(Component.translatable("plan.clayfolk." + c.status().plan()).getString());
            List<String> truces = truces(site.city);
            if (!truces.isEmpty()) out.append(", truce with ").append(String.join(", ", truces));
            List<String> allies = allies(site.city);
            if (!allies.isEmpty()) out.append(", allied with ").append(String.join(", ", allies));
            out.append(Empires.describe(this, view, c));
        }
        out.append(String.format(java.util.Locale.ROOT, "\nGame time used per tick: %.2f ms on average, %.0f ms at most (mostly %s)", pace.mean(), pace.slowest(), pace.blame()));
        return out.toString();
    }
}

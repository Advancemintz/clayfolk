package dev.clayfolk.city;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.clayfolk.folk.GolemMob;
import dev.clayfolk.folk.Heart;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** What the core last told us. Places are in the core's own coordinates. */
public record CoreView(long now, List<Brief> all, Map<Integer, City> cities, List<Deposit> deposits, List<LongWall> longWalls, List<Truce> truces, List<Envoys> envoys, List<Outpost> outposts, List<JsonObject> news,
                       Set<Integer> fires, Map<Integer, Border> borders, List<Seep> seeps, List<Party> parties) {
    public CoreView(long now, List<Brief> all, Map<Integer, City> cities, List<Deposit> deposits, List<LongWall> longWalls, List<Truce> truces, List<Envoys> envoys, List<Outpost> outposts, List<JsonObject> news,
                    Set<Integer> fires, Map<Integer, Border> borders, List<Seep> seeps) {
        this(now, all, cities, deposits, longWalls, truces, envoys, outposts, news, fires, borders, seeps, List.of());
    }

    /** A kiln party of the Legion near a player: where it is, how many soldiers are left, and the city it makes for. */
    public record Party(int id, long x, long z, int soldiers, int to) {}

    public CoreView(long now, List<Brief> all, Map<Integer, City> cities, List<Deposit> deposits, List<LongWall> longWalls, List<Truce> truces, List<Envoys> envoys, List<Outpost> outposts, List<JsonObject> news,
                    Set<Integer> fires, Map<Integer, Border> borders) {
        this(now, all, cities, deposits, longWalls, truces, envoys, outposts, news, fires, borders, List.of());
    }

    /** A place where clay people come up from below, and which is open. */
    public record Seep(int id, long x, long z) {}

    /** How far along an empire is with the wall around it: stretches between two cities that stand, and in all, and blocks. */
    public record Border(int done, int all, long blocks) {}

    /** {@code liege} is the city it answers to, which may be itself. */
    public record Brief(int id, int faction, long x, long z, int stage, int people, boolean alive, int liege) {
        public Brief(int id, int faction, long x, long z, int stage, int people, boolean alive) {
            this(id, faction, x, z, stage, people, alive, id);
        }

        /** Whether they stand together. Everything that treats cities as friends or rivals asks this. */
        public boolean friend(Brief o) {
            return faction == o.faction || liege == o.liege;
        }
    }

    public record City(int id, int faction, long x, long z, int stage, int districts, boolean great, int people, long stock, long buildings, long damage, long shown, int hungry, int known,
                       boolean alive, March march, boolean blocked, List<Soldier> soldiers, List<Holding> holdings, List<Golem> golems, Wall wall, Status status, Map<String, Relation> relations, Gems gems, List<Wonder> wonders, Treasure treasure,
                       Campaign campaign, Demand demand, Kit tools, Stable stable, Labour labour, Bond bond, Mould pit, boolean kiln) {
        /** One without a kiln. */
        public City(int id, int faction, long x, long z, int stage, int districts, boolean great, int people, long stock, long buildings, long damage, long shown, int hungry, int known,
                    boolean alive, March march, boolean blocked, List<Soldier> soldiers, List<Holding> holdings, List<Golem> golems, Wall wall, Status status, Map<String, Relation> relations, Gems gems, List<Wonder> wonders, Treasure treasure,
                    Campaign campaign, Demand demand, Kit tools, Stable stable, Labour labour, Bond bond, Mould pit) {
            this(id, faction, x, z, stage, districts, great, people, stock, buildings, damage, shown, hungry, known, alive, march, blocked, soldiers, holdings, golems, wall, status, relations, gems, wonders, treasure, campaign, demand, tools, stable, labour, bond, pit, false);
        }

        public City(int id, int faction, long x, long z, int stage, int districts, boolean great, int people, long stock, long buildings, long damage, long shown, int hungry, int known,
                    boolean alive, March march, boolean blocked, List<Soldier> soldiers, List<Holding> holdings, List<Golem> golems, Wall wall, Status status, Map<String, Relation> relations, Gems gems, List<Wonder> wonders, Treasure treasure,
                    Campaign campaign, Demand demand, Kit tools, Stable stable, Labour labour, Bond bond) {
            this(id, faction, x, z, stage, districts, great, people, stock, buildings, damage, shown, hungry, known, alive, march, blocked, soldiers, holdings, golems, wall, status, relations, gems, wonders, treasure, campaign, demand, tools, stable, labour, bond, null);
        }

        public City(int id, int faction, long x, long z, int stage, int districts, boolean great, int people, long stock, long buildings, long damage, long shown, int hungry, int known,
                    boolean alive, March march, boolean blocked, List<Soldier> soldiers, List<Holding> holdings, List<Golem> golems, Wall wall, Status status, Map<String, Relation> relations, Gems gems, List<Wonder> wonders, Treasure treasure) {
            this(id, faction, x, z, stage, districts, great, people, stock, buildings, damage, shown, hungry, known, alive, march, blocked, soldiers, holdings, golems, wall, status, relations, gems, wonders, treasure, null, null, Kit.NONE, Stable.EMPTY, null, null);
        }

        /** Visible pieces for each piece of clay in the buildings. */
        double perClay() {
            long clay = buildings + damage;
            return clay <= 0 ? Builder.PIECES_PER_CLAY : (double) shown / clay;
        }
    }

    /** How a city is doing, each from 0 to 100, and what it has decided to do: grow, hold, gather, recover or join. */
    public record Status(int health, int people, int food, int supply, int homes, int safety, String plan) {}

    /** A war being prepared. {@code goal} is deposit, rule or destroy, and {@code armed} is how much of the arms is made, in percent.
     *  {@code mix} is what they carry, as in {@link Troops}, and {@code engine} is a ladder, a catapult or null. */
    public record Campaign(int target, String reason, String goal, long since, long leaves, int armed, int[] mix, int fusers, String engine) {}

    /** How it feels about the city it answers to. {@code unrest} goes from 0 to 100, and {@code cause} is strain, hunger, defeat, avatar or neglect. */
    /** {@code told} are the players it has just listened to about that. */
    public record Bond(int unrest, String cause, java.util.Set<String> told) {
        public Bond(int unrest, String cause) {
            this(unrest, cause, java.util.Set.of());
        }
    }

    /** An army at the gates, which waits until then. {@code might} is how strong it is, and {@code home} how strong the city. */
    public record Demand(int from, String goal, long until, int party, int might, int home, boolean back, boolean joined) {
        public Demand(int from, String goal, long until, int party, int might, int home) {
            this(from, goal, until, party, might, home, false, false);
        }
    }

    /** The animals it rides, how many it has room for, and the one it is breaking in, if any. */
    public record Stable(List<Beast> beasts, int stalls, Taming taming) {
        static final Stable EMPTY = new Stable(List.of(), 0, null);
    }

    public record Beast(int id, Critter kind) {}

    /** {@code until} is when someone tries to ride it for good, and {@code tries} how often that went wrong. */
    public record Taming(Critter kind, long since, long until, int tries) {}

    public record March(long fromX, long fromZ, long start, long end) {}

    /** {@code shut} if a rival's wall has cut it off. */
    public record Holding(int index, int deposit, long x, long z, long ground, long pile, boolean shut) {}

    /**
     * What there is for an avatar: diamonds in store and how many it takes, whom it looks like ("" for nobody), and
     * when shaping began and ends (0 if they are not at it). Also how many hearts wait for a golem.
     */
    public record Gems(int have, int need, String like, long since, long until, int hearts) {
        public static final Gems NONE = new Gems(0, 8, "", 0, 0, 0);

        public boolean shaping() {
            return until > 0;
        }

        /** How far along it is, from 0 to 1. */
        public double done(long now) {
            return Math.clamp((now - since) / (double) Math.max(1, until - since), 0, 1);
        }
    }

    /** The colossus that an empire is making: clay in it and in a whole one, days of work done and to do, and whether anyone is at it. */
    public record Mould(long clay, long cost, int work, int days, boolean busy) {
        public int percent() {
            return (int) Math.min(clay * 100 / Math.max(1, cost), work * 100L / Math.max(1, days));
        }
    }

    /** A great building of a great city, begun or finished: clay in it, and clay in a whole one. */
    public record Wonder(Marvel kind, long clay, long most, boolean finished) {
        public int percent() {
            return (int) (clay * 100 / Math.max(1, most));
        }
    }

    /** The rare thing its next wonder takes, or null if it has no room for one: which wonder, how many of it there are, and how many it takes. */
    public record Treasure(Marvel kind, int have, int need) {}

    /** A clay giant that is at home. {@code remains} is the clay pieces it leaves. */
    public record Golem(int id, int kind, int health, int most, int remains, Heart heart) {}

    /**
     * {@code tier} is 0 for none. {@code most} is the pieces in a whole one, then come donations waiting. A great city has
     * a second wall, and then {@code inner} is the pieces in the first.
     */
    public record Wall(int tier, long pieces, long most, long stone, long wood, long inner, long broken) {
        public Wall(int tier, long pieces, long most, long stone, long wood, long inner) {
            this(tier, pieces, most, stone, wood, inner, 0);
        }
    }

    /** A wall from one city to another. */
    public record LongWall(int city, int faction, int to, long x0, long z0, long x1, long z1, long pieces, long most, long broken) {}

    /** Two rivals who have agreed not to fight until a time on the core's clock, or even are allies. {@code a} is the lower number. */
    public record Truce(int a, int b, long until, boolean ally) {
        public Truce(int a, int b, long until) {
            this(a, b, until, false);
        }

        boolean between(int x, int y) {
            return a == Math.min(x, y) && b == Math.max(x, y);
        }
    }

    /** Envoys, a caravan, robbers, a runner or soldiers helping an ally from one city, and how long they walk each way. {@code letter} is what a runner has with them, or null. {@code to} is whose city it is about. {@code answer} is -1 before there is one, 0 for no and 1 for yes. */
    public record Envoys(int city, int faction, int to, long x0, long z0, long x1, long z1, long left, long walk, long stay, Trip.What what, int answer, Cargo load, JsonObject letter, List<Long> party) {}

    /**
     * A few people from a city who live where there is something to dig. {@code deposit} is -1 for stone and wood,
     * {@code clay} what is in their huts, {@code waiting} what they have dug, and {@code crew} who is there.
     */
    public record Outpost(int city, int faction, int id, Cargo.Good ware, int deposit, long x, long z, long clay, long most, boolean open, long waiting, List<Long> crew) {}

    /** What an avatar at home is to bring, or null, and how many. {@code grade} is how good its tools are, and {@code owed} are blocks it dug
     *  while nobody was near, in a quarry, off trees and in a mine. */
    public record Labour(String want, int count, int grade, List<Integer> owed) {}

    public record Deposit(int id, long x, long z, long pieces, int owner) {}

    /** How many of each {@link Tool} they have, how many of those are not in use, and a {@link Lent} or null for each kind of full-size one. */
    public record Kit(List<Integer> whole, List<Integer> idle, List<Lent> gear, List<Stock> fine, Dug mine, Lump lump, Altar altar) {
        static final Kit NONE = new Kit(List.of(0, 0, 0), List.of(0, 0, 0), java.util.Arrays.asList(null, null, null), List.of(), new Dug(0, List.of(0, 0, 0), 0), new Lump(0, 0), Altar.NONE);

        /** Those not in use of one kind, the best first. */
        List<Fine> laidOut(Tool t, int most) {
            List<Fine> out = new ArrayList<>();
            for (int g = fine.size(); g >= 0; g--) for (int n = g == 0 ? idle.get(t.ordinal()) : fine.get(g - 1).idle.get(t.ordinal()); n > 0 && out.size() < most; n--) out.add(Fine.at(g));
            return out;
        }
    }

    /** Of flint, copper or iron: how many there are and how many are not in use, by {@link Tool}. */
    public record Stock(List<Integer> whole, List<Integer> idle) {}

    /** Crystals they have, and when the lump of clay that got up goes back to sleep. 0 if there is none. */
    public record Lump(int crystals, long until) {}

    /** What lies on an altar, or null, since when and until when, and what they have already from the others. */
    public record Altar(Marvel making, long since, long until, java.util.Set<Marvel> have) {
        static final Altar NONE = new Altar(null, 0, 0, java.util.Set.of());

        int percent(long now) {
            return (int) Math.clamp((now - since) * 100 / Math.max(1, until - since), 0, 99);
        }
    }

    /** Their mine: trips down so far, what lies by it of flint, copper and iron, what their picks are made of, and whether it has broken through to the land below. */
    public record Dug(long depth, List<Integer> ore, int pick, boolean breach) {
        public Dug(long depth, List<Integer> ore, int pick) {
            this(depth, ore, pick, false);
        }
    }

    /** A full-size tool from a player: blocks it can still dig, and how many are carrying it. */
    public record Lent(long left, int crew) {}

    public record Relation(String approach, String theory, int trust, long metAt, long alarmUntil) {
        public boolean is(String a) {
            return approach.equals(a);
        }
    }

    public static final CoreView EMPTY = new CoreView(0, List.of(), Map.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), Set.of(), Map.of());

    public static CoreView parse(String json) {
        JsonObject o = JsonParser.parseString(json).getAsJsonObject();
        List<Brief> all = new ArrayList<>();
        for (JsonElement e : o.getAsJsonArray("all")) {
            JsonArray a = e.getAsJsonArray();
            all.add(new Brief(i(a, 0), i(a, 1), l(a, 2), l(a, 3), i(a, 4), i(a, 5), a.get(6).getAsBoolean(), i(a, 7)));
        }
        Map<Integer, City> cities = new HashMap<>();
        for (JsonElement e : o.getAsJsonArray("cities")) {
            City c = city(e.getAsJsonObject());
            cities.put(c.id, c);
        }
        List<Deposit> deposits = new ArrayList<>();
        for (JsonElement e : o.getAsJsonArray("deposits")) {
            JsonArray a = e.getAsJsonArray();
            deposits.add(new Deposit(i(a, 0), l(a, 1), l(a, 2), l(a, 3), i(a, 4)));
        }
        List<LongWall> walls = new ArrayList<>();
        for (JsonElement e : o.getAsJsonArray("long_walls")) {
            JsonArray a = e.getAsJsonArray();
            walls.add(new LongWall(i(a, 0), i(a, 1), i(a, 2), l(a, 3), l(a, 4), l(a, 5), l(a, 6), l(a, 7), l(a, 8), l(a, 9)));
        }
        List<Truce> truces = new ArrayList<>();
        for (JsonElement e : o.getAsJsonArray("truces")) {
            JsonArray a = e.getAsJsonArray();
            truces.add(new Truce(i(a, 0), i(a, 1), l(a, 2), a.get(3).getAsBoolean()));
        }
        List<Envoys> envoys = new ArrayList<>();
        for (JsonElement e : o.getAsJsonArray("envoys")) {
            JsonObject t = e.getAsJsonObject();
            JsonArray from = t.getAsJsonArray("from"), end = t.getAsJsonArray("end");
            List<Long> party = people(t.getAsJsonArray("party"));
            JsonElement agreed = t.get("agreed");
            JsonObject load = t.getAsJsonObject("load");
            envoys.add(new Envoys(t.get("city").getAsInt(), t.get("faction").getAsInt(), t.get("to").getAsInt(), l(from, 0), l(from, 1), l(end, 0), l(end, 1),
                    t.get("left").getAsLong(), t.get("walk").getAsLong(), t.get("stay").getAsLong(), Trip.What.valueOf(t.get("what").getAsString().toUpperCase(java.util.Locale.ROOT)), agreed.isJsonNull() ? -1 : agreed.getAsBoolean() ? 1 : 0, cargo(load), t.get("letter").isJsonNull() ? null : t.getAsJsonObject("letter"), party));
        }
        List<Outpost> outposts = new ArrayList<>();
        for (JsonElement e : o.getAsJsonArray("outposts")) {
            JsonObject p = e.getAsJsonObject();
            outposts.add(new Outpost(p.get("city").getAsInt(), p.get("faction").getAsInt(), p.get("id").getAsInt(), Cargo.Good.of(p.get("ware").getAsString()), p.get("deposit").getAsInt(),
                    p.get("x").getAsLong(), p.get("z").getAsLong(), p.get("clay").getAsLong(), p.get("most").getAsLong(), p.get("open").getAsBoolean(), p.get("waiting").getAsLong(), people(p.getAsJsonArray("crew"))));
        }
        List<JsonObject> news = new ArrayList<>();
        for (JsonElement e : o.getAsJsonArray("news")) news.add(e.getAsJsonObject());
        Set<Integer> fires = new HashSet<>();
        for (JsonElement e : o.getAsJsonArray("fires")) fires.add(e.getAsInt());
        Map<Integer, Border> borders = new HashMap<>();
        for (JsonElement e : o.getAsJsonArray("borders")) {
            JsonObject b = e.getAsJsonArray().get(1).getAsJsonObject();
            borders.put(i(e.getAsJsonArray(), 0), new Border(b.get("done").getAsInt(), b.get("all").getAsInt(), b.get("blocks").getAsLong()));
        }
        List<Seep> seeps = new ArrayList<>();
        // A core from before 0.19.0 has none.
        if (o.has("seeps")) {
            for (JsonElement e : o.getAsJsonArray("seeps")) seeps.add(new Seep(i(e.getAsJsonArray(), 0), l(e.getAsJsonArray(), 1), l(e.getAsJsonArray(), 2)));
        }
        List<Party> parties = new ArrayList<>();
        // A core from before 0.22.0 has none.
        if (o.has("parties")) {
            for (JsonElement e : o.getAsJsonArray("parties")) {
                JsonArray p = e.getAsJsonArray();
                parties.add(new Party(i(p, 0), l(p, 1), l(p, 2), i(p, 3), i(p, 4)));
            }
        }
        return new CoreView(o.get("now").getAsLong(), all, cities, deposits, walls, truces, envoys, outposts, news, fires, borders, seeps, parties);
    }

    private static List<Long> people(JsonArray all) {
        List<Long> out = new ArrayList<>();
        for (JsonElement s : all) out.add(Soldier.key(i(s.getAsJsonArray(), 0), i(s.getAsJsonArray(), 1)));
        return out;
    }

    private static City city(JsonObject o) {
        March march = null;
        if (!o.get("march").isJsonNull()) {
            JsonArray m = o.getAsJsonArray("march"), p = m.get(0).getAsJsonArray();
            march = new March(l(p, 0), l(p, 1), l(m, 1), l(m, 2));
        }
        List<Soldier> soldiers = new ArrayList<>();
        for (JsonElement e : o.getAsJsonArray("soldiers")) {
            JsonArray a = e.getAsJsonArray();
            soldiers.add(new Soldier(i(a, 0), i(a, 1), i(a, 2), (int) l(a, 3), i(a, 4), l(a, 5), l(a, 6), i(a, 7)));
        }
        List<Holding> holdings = new ArrayList<>();
        for (JsonElement e : o.getAsJsonArray("holdings")) {
            JsonArray a = e.getAsJsonArray();
            holdings.add(new Holding(i(a, 0), i(a, 1), l(a, 2), l(a, 3), l(a, 4), l(a, 5), a.get(6).getAsBoolean()));
        }
        List<Golem> golems = new ArrayList<>();
        for (JsonElement e : o.getAsJsonArray("golems")) {
            JsonArray a = e.getAsJsonArray();
            golems.add(new Golem(i(a, 0), i(a, 1), i(a, 2), i(a, 3), i(a, 4), a.get(5).isJsonNull() ? null : Heart.of(a.get(5).getAsString())));
        }
        JsonArray w = o.getAsJsonArray("wall");
        JsonObject d = o.getAsJsonObject("status");
        Status status = new Status(d.get("health").getAsInt(), d.get("people").getAsInt(), d.get("food").getAsInt(), d.get("supply").getAsInt(),
                d.get("homes").getAsInt(), d.get("safety").getAsInt(), d.get("plan").getAsString());
        Map<String, Relation> relations = new HashMap<>();
        for (JsonElement e : o.getAsJsonArray("relations")) {
            JsonObject r = e.getAsJsonObject();
            relations.put(r.get("player").getAsString(), new Relation(r.get("approach").getAsString(), r.get("theory").getAsString(),
                    r.get("trust").getAsInt(), r.get("met_at").getAsLong(), r.get("alarm_until").getAsLong()));
        }
        JsonArray gems = o.getAsJsonArray("gems");
        JsonArray making = o.get("moulding").isJsonNull() ? null : o.getAsJsonArray("moulding");
        boolean avatar = making != null && i(making, 0) == GolemMob.Kind.AVATAR.ordinal();
        JsonElement like = o.get("likeness");
        Gems kept = new Gems(i(gems, 0), i(gems, 1), like.isJsonNull() ? "" : like.getAsString(), avatar ? l(making, 1) : 0, avatar ? l(making, 2) : 0, o.getAsJsonArray("hearts").size());
        List<Wonder> wonders = new ArrayList<>();
        for (JsonElement e : o.getAsJsonArray("wonders")) {
            JsonArray a = e.getAsJsonArray();
            wonders.add(new Wonder(Marvel.named(a.get(0).getAsString()), l(a, 1), l(a, 2), a.get(3).getAsBoolean()));
        }
        Treasure treasure = null;
        if (!o.get("treasure").isJsonNull()) {
            JsonArray a = o.getAsJsonArray("treasure");
            treasure = new Treasure(Marvel.named(a.get(0).getAsString()), i(a, 2), i(a, 3));
        }
        Campaign campaign = null;
        if (!o.get("campaign").isJsonNull()) {
            JsonArray a = o.getAsJsonArray("campaign");
            campaign = new Campaign(i(a, 0), a.get(1).getAsString(), a.get(2).getAsString(), l(a, 3), l(a, 4), i(a, 5),
                    Troops.mix(o.getAsJsonArray("kit").get(0).getAsJsonArray()), i(o.getAsJsonArray("kit"), 1), text(o.getAsJsonArray("kit").get(2)));
        }
        Demand demand = null;
        if (!o.get("demand").isJsonNull()) {
            JsonArray a = o.getAsJsonArray("demand");
            demand = new Demand(i(a, 0), a.get(1).getAsString(), l(a, 2), i(a, 3), i(a, 4), i(a, 5), a.get(6).getAsBoolean(), a.get(7).getAsBoolean());
        }
        List<Beast> beasts = new ArrayList<>();
        for (JsonElement e : o.getAsJsonArray("beasts")) beasts.add(new Beast(e.getAsJsonObject().get("id").getAsInt(), Critter.of(e.getAsJsonObject().get("kind").getAsString())));
        Taming taming = null;
        if (!o.get("taming").isJsonNull()) {
            JsonObject t = o.getAsJsonObject("taming");
            taming = new Taming(Critter.of(t.get("kind").getAsString()), t.get("since").getAsLong(), t.get("until").getAsLong(), t.get("tries").getAsInt());
        }
        return new City(o.get("id").getAsInt(), o.get("faction").getAsInt(), o.get("x").getAsLong(), o.get("z").getAsLong(),
                o.get("stage").getAsInt(), o.get("districts").getAsInt(), o.get("great").getAsBoolean(), o.get("pop").getAsInt(), o.get("stock").getAsLong(), o.get("buildings").getAsLong(), o.get("damage").getAsLong(), o.get("shown").getAsLong(),
                o.get("hungry").getAsInt(), o.get("known").getAsInt(), o.get("alive").getAsBoolean(), march, o.get("blocked").getAsBoolean(), soldiers, holdings, golems,
                new Wall(i(w, 0), l(w, 1), l(w, 2), l(w, 3), l(w, 4), l(w, 5), l(w, 6)), status, relations, kept, wonders, treasure, campaign, demand, new Kit(ints(o.getAsJsonObject("tools").getAsJsonArray("whole")), ints(o.getAsJsonObject("tools").getAsJsonArray("idle")), gear(o.getAsJsonArray("gear")), fine(o.getAsJsonObject("tools").getAsJsonArray("fine")), dug(o.getAsJsonObject("mine")), new Lump(o.getAsJsonObject("lump").get("crystals").getAsInt(), o.getAsJsonObject("lump").get("until").getAsLong()), altar(o.getAsJsonObject("altar"))), new Stable(beasts, o.get("stalls").getAsInt(), taming), labour(o.getAsJsonArray("labour")),
                o.get("bond").isJsonNull() ? null : new Bond(o.getAsJsonObject("bond").get("unrest").getAsInt(), o.getAsJsonObject("bond").get("cause").getAsString(),
                        o.getAsJsonArray("told_by").asList().stream().map(com.google.gson.JsonElement::getAsString).collect(java.util.stream.Collectors.toSet())),
                mould(o.get("pit")), o.has("kiln") && o.get("kiln").getAsBoolean());
    }

    private static Mould mould(JsonElement e) {
        if (e == null || e.isJsonNull()) return null;
        JsonObject o = e.getAsJsonObject();
        return new Mould(o.get("clay").getAsLong(), o.get("cost").getAsLong(), o.get("work").getAsInt(), o.get("days").getAsInt(), o.get("busy").getAsBoolean());
    }

    private static Altar altar(JsonObject o) {
        java.util.Set<Marvel> have = java.util.EnumSet.noneOf(Marvel.class);
        List<Integer> things = ints(o.getAsJsonArray("things"));
        for (Marvel m : Marvel.values()) if (things.get(m.ordinal()) > 0) have.add(m);
        if (o.get("making").isJsonNull()) return new Altar(null, 0, 0, have);
        JsonObject m = o.getAsJsonObject("making");
        return new Altar(Marvel.named(m.get("kind").getAsString()), m.get("since").getAsLong(), m.get("until").getAsLong(), have);
    }

    private static List<Lent> gear(JsonArray a) {
        List<Lent> out = new ArrayList<>();
        for (JsonElement e : a) out.add(e.isJsonNull() ? null : new Lent(e.getAsJsonObject().get("left").getAsLong(), e.getAsJsonObject().get("crew").getAsInt()));
        return out;
    }

    private static List<Stock> fine(JsonArray a) {
        List<Stock> out = new ArrayList<>();
        for (JsonElement e : a) out.add(new Stock(ints(e.getAsJsonObject().getAsJsonArray("whole")), ints(e.getAsJsonObject().getAsJsonArray("idle"))));
        return out;
    }

    private static Labour labour(JsonArray a) {
        if (a == null) return null;
        JsonArray w = a.get(0).isJsonNull() ? null : a.get(0).getAsJsonArray();
        return new Labour(w == null ? null : w.get(0).getAsString(), w == null ? 0 : i(w, 1), i(a, 1), ints(a.get(3).getAsJsonArray()));
    }

    private static Dug dug(JsonObject o) {
        return new Dug(o.get("depth").getAsLong(), ints(o.getAsJsonArray("ore")), o.get("pick").getAsInt(), o.has("breach") && o.get("breach").getAsBoolean());
    }

    private static List<Integer> ints(JsonArray a) {
        List<Integer> out = new ArrayList<>();
        for (JsonElement e : a) out.add(e.getAsInt());
        return out;
    }

    static String text(com.google.gson.JsonElement e) {
        return e == null || e.isJsonNull() ? null : e.getAsString();
    }

    private static int i(JsonArray a, int i) {
        return a.get(i).getAsInt();
    }

    private static long l(JsonArray a, int i) {
        return a.get(i).getAsLong();
    }

    static Cargo cargo(JsonObject load) {
        return new Cargo(Cargo.Good.of(load.get("good").getAsString()), load.get("n").getAsInt());
    }
}

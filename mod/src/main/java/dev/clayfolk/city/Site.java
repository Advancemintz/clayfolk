package dev.clayfolk.city;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;

/** Where a city really stands in the world, and how much of it is built. */
public final class Site {
    /** One building. {@code corner} is its lowest block, {@code done} how many pieces are up. */
    public static final class Building {
        static final Codec<Building> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("plan").forGetter(b -> b.plan),
                BlockPos.CODEC.fieldOf("corner").forGetter(b -> b.corner),
                Codec.INT.fieldOf("turns").forGetter(b -> b.turns),
                Codec.INT.fieldOf("done").forGetter(b -> b.done),
                Codec.INT.listOf().optionalFieldOf("gaps", List.of()).forGetter(b -> List.copyOf(b.gaps))).apply(i, Building::new));

        public final String plan;
        public final BlockPos corner;
        public final int turns;
        public int done;
        /** Pieces that were up and have been knocked out, lowest first. */
        public final TreeSet<Integer> gaps;

        Building(String plan, BlockPos corner, int turns, int done) {
            this(plan, corner, turns, done, List.of());
        }

        private Building(String plan, BlockPos corner, int turns, int done, List<Integer> gaps) {
            this.gaps = new TreeSet<>(gaps);
            this.plan = plan;
            this.corner = corner;
            this.turns = turns;
            this.done = done;
        }

        Blueprint blueprint() {
            return Blueprint.get(plan);
        }

        boolean finished() {
            return done >= blueprint().parts().size();
        }

        /** Whether a block is within its outline, from the ground up. */
        boolean covers(BlockPos p) {
            return p.getX() >= corner.getX() && p.getX() < corner.getX() + blueprint().blocksX(turns) && p.getZ() >= corner.getZ()
                    && p.getZ() < corner.getZ() + blueprint().blocksZ(turns) && p.getY() >= corner.getY() && p.getY() <= corner.getY() + (blueprint().height() + 3) / 4;
        }

        /** What it is for: "hut", say, whichever plan for huts it follows. */
        public String kind() {
            return Blueprint.kind(plan);
        }

        Scene.Door door() {
            List<net.minecraft.world.phys.Vec3> way = blueprint().way().stream().map(p -> blueprint().turned(p, turns).scale(0.25).add(corner.getX(), corner.getY(), corner.getZ())).toList();
            return new Scene.Door(new net.minecraft.world.phys.Vec3(doorX(), corner.getY(), doorZ()), way, blueprint().watch());
        }

        /** Drawings, statues, jetties and bridges between trees, which cost the city no clay, and a wonder, which is paid for by itself. */
        boolean art() {
            return plan.startsWith("mural") || plan.equals(Builder.STATUE) || Bridges.is(plan) || Jetty.is(plan) || apart();
        }

        /** What the core keeps count of by itself, and not with the other buildings. */
        boolean apart() {
            return wonder() || Cradle.is(plan);
        }

        boolean wonder() {
            return Marvel.is(plan);
        }

        /** Just outside the door. */
        double doorX() {
            double w = blueprint().blocksX(turns);
            return corner.getX() + switch (turns & 3) { case 1 -> -0.4; case 3 -> w + 0.4; default -> w / 2; };
        }

        double doorZ() {
            double d = blueprint().blocksZ(turns);
            return corner.getZ() + switch (turns & 3) { case 0 -> d + 0.4; case 2 -> -0.4; default -> d / 2; };
        }
    }

    /** Blocks from a mod that is gone are left out. */
    private static final Codec<Map<Block, Integer>> GIFTS = Codec.unboundedMap(Codec.STRING, Codec.INT).xmap(names -> {
        Map<Block, Integer> out = new HashMap<>();
        names.forEach((name, n) -> Optional.ofNullable(Identifier.tryParse(name)).flatMap(BuiltInRegistries.BLOCK::getOptional).ifPresent(b -> out.put(b, n)));
        return out;
    }, blocks -> {
        Map<String, Integer> out = new HashMap<>();
        blocks.forEach((b, n) -> out.put(BuiltInRegistries.BLOCK.getKey(b).toString(), n));
        return out;
    });
    static final Codec<Site> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("city").forGetter(s -> s.city),
            Codec.INT.fieldOf("faction").forGetter(s -> s.faction),
            BlockPos.CODEC.fieldOf("center").forGetter(s -> s.center),
            Codec.LONG.fieldOf("core_x").forGetter(s -> s.coreX),
            Codec.LONG.fieldOf("core_z").forGetter(s -> s.coreZ),
            Building.CODEC.listOf().fieldOf("buildings").forGetter(s -> s.buildings),
            Codec.INT.fieldOf("planned").forGetter(s -> s.planned),
            Codec.BOOL.fieldOf("ruin").forGetter(s -> s.ruin),
            Codec.STRING.optionalFieldOf("mural", "").forGetter(s -> s.mural),
            GIFTS.fieldOf("donated").forGetter(s -> s.donated),
            Codec.STRING.listOf().fieldOf("volunteers").forGetter(s -> List.copyOf(s.volunteers)),
            Ring.CODEC.listOf().optionalFieldOf("rings", List.of()).forGetter(s -> s.rings),
            Road.CODEC.listOf().optionalFieldOf("streets", List.of()).forGetter(s -> s.streets),
            Codec.INT.optionalFieldOf("razed", 0).forGetter(s -> s.razed),
            BlockPos.CODEC.listOf().optionalFieldOf("quarters", List.of()).forGetter(s -> s.quarters),
            More.CODEC.forGetter(More::of)).apply(i, Site::new));

    /** The rest of what is saved, as one codec takes no more than 16 fields. Add new ones here, as optional fields. */
    private record More(Optional<Ring> outer, List<Occasion> occasions, List<Sight> sights) {
        static final MapCodec<More> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Ring.CODEC.optionalFieldOf("outer").forGetter(More::outer),
                Occasion.CODEC.listOf().optionalFieldOf("occasions", List.of()).forGetter(More::occasions),
                Sight.CODEC.listOf().optionalFieldOf("sights", List.of()).forGetter(More::sights)).apply(i, More::new));

        static More of(Site s) {
            return new More(Optional.ofNullable(s.outer), List.copyOf(s.occasions), List.copyOf(s.sights));
        }
    }

    public final int city;
    public final int faction;
    public final BlockPos center;
    /** The core's idea of where the city is, to notice when it has moved. */
    final long coreX, coreZ;
    public final List<Building> buildings;
    /** How many entries of the town plan have been placed or skipped. */
    int planned;
    public boolean ruin;
    /** Which drawing of the giant is up, if any. */
    String mural;
    /** Pieces of donated blocks waiting to be used. */
    final Map<Block, Integer> donated;
    /** Players someone has already offered to ride with. */
    final Set<String> volunteers;
    /** The wall, last. Before it comes an older one still being taken down. */
    public final List<Ring> rings;
    /** Paths around the fire, to doors and to clay pits. */
    public final List<Road> streets;

    /** Pieces that raiders have yet to knock out. */
    int razed;
    /** Fires of the districts beyond the first, in the order they were opened. */
    public final List<BlockPos> quarters;
    /** The wall around all of a great city, or null. */
    Ring outer;
    /** Feasts and quiet days, today and soon. */
    final List<Occasion> occasions;
    /** Wonders and the like that everybody wants to see. */
    final List<Sight> sights;

    // Not saved.
    long hiddenFrom, hiddenUntil;
    final Map<Integer, Route> routes = new HashMap<>();
    boolean raining;
    /** What people know of the city, and when it was last drawn. */
    private Streets map;
    private long drawn;
    final Works.Memory memory = new Works.Memory();
    /** When feasts and quiet days were last looked at. */
    long thought = Long.MAX_VALUE;
    /** Raiders are at the wall, so nobody works on it. */
    boolean siege;
    /** Something other than people that a gate opens for. */
    net.minecraft.world.phys.Vec3 cart;
    /** At least this kind of street, whatever the stage. */
    int paved;
    /** The building looked over last, and gaps too small to be worth a piece of clay. */
    int looked, loose;
    /** How many homes in trees there were when no two were left to join. */
    int bridged;
    /** Where people stroll to from each home in a tree, and for how many buildings and which whole bridges that was worked out. */
    final Map<Building, List<net.minecraft.world.phys.Vec3>> strolls = new java.util.IdentityHashMap<>();
    List<Object> strollsFor = List.of();
    /** The bridges at each tree home, as of then. */
    Map<Building, List<Bridges.Link>> links = Map.of();
    /** How many fires they have looked around for room for a jetty, and when to look again. */
    int jettyLooked;
    long jettyAfter;
    /** Where the last statue stood, and when to look again for room for one. */
    BlockPos statue;
    /** Where the colossus lay until just now. */
    net.minecraft.world.phys.Vec3 pit;
    long statueAfter;
    /** When to look again for room for another district. */
    long openAfter;

    Site(int city, int faction, BlockPos center, long coreX, long coreZ, List<Building> buildings, int planned, boolean ruin,
         String mural, Map<Block, Integer> donated, List<String> volunteers, List<Ring> rings, List<Road> streets) {
        this(city, faction, center, coreX, coreZ, buildings, planned, ruin, mural, donated, volunteers, rings, streets, 0, List.of(), new More(Optional.empty(), List.of(), List.of()));
    }

    private Site(int city, int faction, BlockPos center, long coreX, long coreZ, List<Building> buildings, int planned, boolean ruin,
         String mural, Map<Block, Integer> donated, List<String> volunteers, List<Ring> rings, List<Road> streets, int razed,
         List<BlockPos> quarters, More more) {
        this.quarters = new ArrayList<>(quarters);
        this.outer = more.outer.orElse(null);
        this.occasions = new ArrayList<>(more.occasions);
        this.sights = new ArrayList<>(more.sights);
        this.razed = razed;
        this.city = city;
        this.faction = faction;
        this.center = center;
        this.coreX = coreX;
        this.coreZ = coreZ;
        this.buildings = new ArrayList<>(buildings);
        this.planned = planned;
        this.ruin = ruin;
        this.mural = mural;
        this.donated = new HashMap<>(donated);
        this.volunteers = new HashSet<>(volunteers);
        this.rings = new ArrayList<>(rings);
        this.streets = new ArrayList<>(streets);
    }

    public Faction folk() {
        return Faction.of(faction);
    }

    public String name() {
        return folk().cityName(city);
    }

    public int piecesUp() {
        return buildings.stream().filter(b -> !b.art()).mapToInt(b -> b.done - b.gaps.size()).sum();
    }

    /** The streets and houses as they were a moment ago. It stays the same one until something has changed. */
    Streets map(long now) {
        if (map != null && Math.abs(now - drawn) < 40) return map;
        Streets fresh = Streets.of(this);
        if (map == null || !map.same(fresh)) map = fresh;
        drawn = now;
        return map;
    }

    /** Pieces that raiders have yet to knock out. */
    public int razed() {
        return razed;
    }

    /** The building being mended or worked on, or the last one. Drawings go up on the side. */
    Building current() {
        for (Building b : buildings) if (!b.gaps.isEmpty() && !b.art()) return b;
        Building last = null;
        for (Building b : buildings) {
            if (b.art()) continue;
            if (!b.finished()) return b;
            last = b;
        }
        return last;
    }

    /** The building going up for the first time, or null. */
    Building unfinished() {
        for (Building b : buildings) if (!b.art() && !b.finished()) return b;
        return null;
    }

    /** The newest wall, or null. */
    public Ring ring() {
        return rings.isEmpty() ? null : rings.getLast();
    }

    /** The last wall out, or null. */
    public Ring edge() {
        return outer != null ? outer : ring();
    }

    /** Every wall there is. */
    List<Ring> walls() {
        List<Ring> all = new ArrayList<>(rings);
        if (outer != null) all.add(outer);
        return all;
    }

    /** Whether a house, a wall or a fire of theirs is in this place. */
    boolean owns(BlockPos pos) {
        if (fires().contains(pos)) return true;
        for (Building b : buildings) {
            int x = pos.getX() - b.corner.getX(), z = pos.getZ() - b.corner.getZ(), up = pos.getY() - b.corner.getY();
            if (x >= 0 && x < b.blueprint().blocksX(b.turns) && z >= 0 && z < b.blueprint().blocksZ(b.turns) && up >= 0 && up <= b.blueprint().height() / 4) return true;
        }
        for (Ring r : walls()) {
            for (Wall.Column c : r.columns) {
                int up = pos.getY() - c.pos().getY();
                if (c.pos().getX() == pos.getX() && c.pos().getZ() == pos.getZ() && up >= 0 && up < 4) return true;
            }
        }
        return false;
    }

    /** Every fire, the oldest first. */
    public List<BlockPos> fires() {
        List<BlockPos> all = new ArrayList<>(quarters.size() + 1);
        all.add(center);
        all.addAll(quarters);
        return all;
    }

    /** The fire of the district this place is in. */
    BlockPos fire(double x, double z) {
        BlockPos best = center;
        for (BlockPos f : quarters) if (off(f, x, z) < off(best, x, z)) best = f;
        return best;
    }

    /** Blocks to the nearest fire. */
    double distanceTo(double x, double z) {
        return off(fire(x, z), x, z);
    }

    /** Blocks to the first fire, in the middle of it all. */
    double fromCenter(double x, double z) {
        return off(center, x, z);
    }

    private static double off(BlockPos fire, double x, double z) {
        return Math.hypot(x - fire.getX() - 0.5, z - fire.getZ() - 0.5);
    }
}

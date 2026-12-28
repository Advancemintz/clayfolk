package dev.clayfolk.city;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.clayfolk.folk.FolkContent;
import dev.clayfolk.mini.MiniBlockEntity;
import dev.clayfolk.mini.MiniContent;
import dev.clayfolk.mini.Piece;
import dev.clayfolk.mini.PieceGrid;
import dev.clayfolk.mini.Shape;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Gives outposts near players a place in the world: a fire, a tent and a hut
 * beside a clay pit, a small quarry or a few trees. The core says who lives
 * there and what they have dug, and this only shows it.
 */
final class Outposts {
    /** How far from a player one goes up, and how close one has to be for us to be sure that it is gone. */
    private static final int NEAR = 112, SURE = 150;
    /** How far from its fire its buildings go. */
    private static final int WIDE = 9;
    /** Blocks of ground a quarry takes, and how many trees are felled. */
    private static final int QUARRY = 12, TREES = 3;

    /** One of them in the world. Its {@link Site} has a fire, buildings and streets like any other, but is not a city. */
    static final class Camp {
        static final Codec<Camp> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.fieldOf("id").forGetter(c -> c.id),
                Site.CODEC.fieldOf("site").forGetter(c -> c.site),
                Codec.STRING.fieldOf("ware").forGetter(c -> c.ware.name()),
                BlockPos.CODEC.fieldOf("work").forGetter(c -> c.work),
                BlockPos.CODEC.listOf().optionalFieldOf("dig", List.of()).forGetter(c -> c.dig),
                BlockPos.CODEC.optionalFieldOf("heap").forGetter(c -> Optional.ofNullable(c.heap)),
                Codec.INT.optionalFieldOf("planned", 0).forGetter(c -> c.planned)).apply(i, (id, site, ware, work, dig, heap, planned) ->
                        new Camp(id, site, Cargo.Good.valueOf(ware), work, dig, heap.orElse(null), planned)));

        final int id;
        final Site site;
        final Cargo.Good ware;
        /** Where they dig, or fell trees. */
        final BlockPos work;
        /** Stone still to be dug here, or wood to be felled, next first. */
        final List<BlockPos> dig;
        /** What they have dug, in a block of its own. Null if a player took it away, or there was no room. */
        BlockPos heap;
        /** How many of {@link #PLANS} have been placed or skipped. */
        int planned;

        // Not saved.
        /** What the core said last, or null while it is out of sight. */
        CoreView.Outpost now;
        private long later;

        Camp(int id, Site site, Cargo.Good ware, BlockPos work, List<BlockPos> dig, BlockPos heap, int planned) {
            this.id = id;
            this.site = site;
            this.ware = ware;
            this.work = work;
            this.dig = new ArrayList<>(dig);
            this.heap = heap;
            this.planned = planned;
        }

        boolean is(CoreView.Outpost o) {
            return site.city == o.city() && id == o.id() && site.coreX == o.x() && site.coreZ == o.z();
        }
    }

    private static final String[] PLANS = {"tent", "hut"};

    private final Cities cities;
    /** Places without room for one, by {@link #key}. */
    private final Set<Long> nowhere = new HashSet<>();
    private List<Trip> trips = List.of();
    private Route.Search search;
    private Camp searcher;

    Outposts(Cities cities) {
        this.cities = cities;
    }

    void clear() {
        nowhere.clear();
        trips = List.of();
        search = null;
        searcher = null;
    }

    private static long key(CoreView.Outpost o) {
        return Wall.key(o.city(), o.id());
    }

    // ---- Every look ----

    /** Those who live at an outpost near a player, as of the last look. */
    List<Trip> trips() {
        return trips;
    }

    /** Takes in what the core says. True if anything has to be saved. */
    boolean look(ServerLevel level, List<Camp> camps, List<CoreView.Outpost> all, List<Pit> pits, List<ServerPlayer> players) {
        boolean changed = false;
        for (Iterator<Camp> it = camps.iterator(); it.hasNext(); ) {
            Camp c = it.next();
            BlockPos f = c.site.center;
            c.now = all.stream().filter(c::is).findFirst().orElse(null);
            if (c.now != null || players.stream().noneMatch(p -> c.site.distanceTo(p.getX(), p.getZ()) < SURE) || !cities.loaded(f, WIDE + 8)) continue;
            // Given up or plundered.
            Builder.decay(level, c.site);
            pile(level, c, 0);
            if (searcher == c) search = null;
            it.remove();
            changed = true;
        }
        for (CoreView.Outpost o : all) {
            if (o.clay() <= 0 && !o.open() || nowhere.contains(key(o)) || camps.stream().anyMatch(c -> c.is(o))) continue;
            Vec3 at = cities.place(o.x(), o.z());
            if (players.stream().noneMatch(p -> Math.hypot(p.getX() - at.x, p.getZ() - at.z) < NEAR) || !cities.loaded(BlockPos.containing(at), 40)) continue;
            Pit pit = pits.stream().filter(p -> p.deposit == o.deposit()).findFirst().orElse(null);
            if (o.deposit() >= 0 && pit == null) continue; // that comes first
            Camp c = settle(level, o, BlockPos.containing(at), pit);
            if (c == null) {
                nowhere.add(key(o));
                continue;
            }
            c.now = o;
            camps.add(c);
            changed = true;
            break; // one at a time
        }
        List<Trip> out = new ArrayList<>();
        for (Camp c : camps) {
            if (c.now == null || c.now.crew().isEmpty()) continue;
            Trip t = home(c);
            if (t != null) out.add(t);
        }
        trips = out;
        return changed;
    }

    /** Everyone who lives there. They walk between the fire, the diggings and the door on ways that never change, so this is sent once. */
    private static Trip home(Camp c) {
        Vec3 fire = Vec3.atBottomCenterOf(c.site.center), work = Vec3.atBottomCenterOf(c.work);
        Map<Integer, Route> ways = new HashMap<>();
        Route r = c.site.routes.get(0);
        ways.put(Trip.TO_WORK, r != null ? r : new Route(List.of(fire, work), true, true));
        for (Site.Building b : c.site.buildings) {
            if (b.finished()) ways.put(Trip.TO_BED, new Route(List.of(fire, new Vec3(b.doorX(), b.corner.getY(), b.doorZ())), true, true));
        }
        return new Trip(Trip.What.CAMP, c.site.city, c.site.faction, c.site.city, 0, 1, 0, -1, false, fire, work, 1, ways, new Cargo(c.ware, 0), c.now.crew());
    }

    // ---- Finding a place ----

    private Camp settle(ServerLevel level, CoreView.Outpost o, BlockPos near, Pit pit) {
        BlockPos work = null;
        List<BlockPos> dig = List.of();
        int keep = 5;
        if (pit != null) {
            work = pit.center;
            for (BlockPos p : pit.clay) keep = Math.max(keep, (int) Math.hypot(p.getX() - work.getX(), p.getZ() - work.getZ()) + 4);
        } else if (o.ware() == Cargo.Good.WOOD) {
            int y = Ground.top(level, near.getX(), near.getZ());
            dig = y == Ground.NONE ? List.of() : trees(level, near.atY(y));
            if (!dig.isEmpty()) work = dig.getLast().below();
        }
        if (work == null) work = flat(level, near, 0, 24, 2);
        if (work == null) return null;
        if (o.ware() == Cargo.Good.STONE && pit == null) dig = quarry(level, work);
        BlockPos fire = flat(level, work, keep, keep + 18, 4);
        if (fire == null) return null;
        Site s = new Site(o.city(), o.faction(), fire, o.x(), o.z(), List.of(), 0, false, "", Map.of(), List.of(), List.of(), List.of());
        level.setBlock(fire, FolkContent.HEARTH.defaultBlockState(), Block.UPDATE_ALL);
        return new Camp(o.id(), s, o.ware(), work, dig, heap(level, s), 0);
    }

    /** The flattest open spot of natural ground from {@code from} to {@code to} blocks away, or null. */
    private BlockPos flat(ServerLevel level, BlockPos c, int from, int to, int r) {
        BlockPos best = null;
        int least = 30; // worse than this is no place to live
        for (int d = from; d <= to; d += 2) {
            int steps = Math.max(1, d * 2);
            for (int k = 0; k < steps; k++) {
                double a = Math.PI * 2 * k / steps;
                int x = c.getX() + (int) Math.round(Math.cos(a) * d), z = c.getZ() + (int) Math.round(Math.sin(a) * d);
                if (!Ground.loaded(level, x, z)) continue;
                int y = Ground.top(level, x, z);
                if (y == Ground.NONE || !good(level, x, y, z) || cities.sites().stream().anyMatch(s -> !s.ruin && s.distanceTo(x, z) < Builder.RADIUS + 4)) continue;
                int score = (d - from) / 4;
                for (int dx = -r; dx <= r && score < least; dx += 2) {
                    for (int dz = -r; dz <= r; dz += 2) {
                        int h = Ground.loaded(level, x + dx, z + dz) ? Ground.top(level, x + dx, z + dz) : Ground.NONE;
                        score += h == Ground.NONE || !good(level, x + dx, h, z + dz) ? 3 : 2 * Math.abs(h - y);
                    }
                }
                if (score >= least) continue;
                least = score;
                best = new BlockPos(x, y, z);
            }
            if (least <= 1 + (d - from) / 4) break;
        }
        return best;
    }

    private static boolean good(ServerLevel level, int x, int y, int z) {
        BlockPos p = new BlockPos(x, y, z);
        return Wall.natural(level.getBlockState(p.below())) && Ground.clear(level, x, y, z, 2) && !Road.is(level.getBlockState(p));
    }

    /** Swaps a little natural ground for stone, to be dug from the top down. */
    private static List<BlockPos> quarry(ServerLevel level, BlockPos c) {
        List<BlockPos> top = new ArrayList<>(), below = new ArrayList<>();
        for (BlockPos q : BlockPos.betweenClosed(c.offset(-1, 0, -1), c.offset(1, 0, 1))) {
            int x = q.getX(), z = q.getZ(), y = Ground.top(level, x, z);
            if (y == Ground.NONE || Math.abs(y - c.getY()) > 1 || Pit.built(level, x, z)) continue;
            for (int down = 1; down <= 2; down++) {
                BlockPos p = new BlockPos(x, y - down, z);
                if (Pit.natural(level.getBlockState(p))) (down == 1 ? top : below).add(p);
            }
        }
        top.addAll(below);
        List<BlockPos> out = top.subList(0, Math.min(QUARRY, top.size()));
        for (BlockPos p : out) {
            BlockState over = level.getBlockState(p.above());
            if (over.canBeReplaced() && !over.isAir()) level.removeBlock(p.above(), false);
            level.setBlock(p, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        return out;
    }

    /** A few trees that grew here, close together, from the top down. Their stumps stay. */
    private static List<BlockPos> trees(ServerLevel level, BlockPos near) {
        List<Trees.Tree> all = Trees.near(level, near, 24).stream().filter(t -> t.wide() == 1).toList();
        List<BlockPos> out = new ArrayList<>();
        // The nearest one is felled last, as they are counted from the end.
        for (int i = Math.min(TREES, all.size()) - 1; i >= 0; i--) {
            Trees.Tree t = all.get(i);
            if (!t.pos().closerThan(all.getFirst().pos(), 10)) continue;
            for (int y = t.height() - 1; y > 0; y--) out.add(t.pos().above(y));
        }
        return out;
    }

    /** Room beside the fire for what they dig up, or null. */
    private static BlockPos heap(ServerLevel level, Site s) {
        for (int[] d : new int[][] {{2, 1}, {-2, 1}, {1, -2}, {-1, -2}, {2, -1}, {-2, -1}, {1, 2}, {-1, 2}}) {
            int x = s.center.getX() + d[0], z = s.center.getZ() + d[1], y = Ground.top(level, x, z);
            if (y != Ground.NONE && Math.abs(y - s.center.getY()) <= 1 && good(level, x, y, z)) return new BlockPos(x, y, z);
        }
        return null;
    }

    // ---- Every tick ----

    /** Builds, digs and tidies. True if anything has to be saved. */
    boolean work(ServerLevel level, List<Camp> camps, Roads roads, long now, long until) {
        boolean changed = false;
        for (Camp c : camps) {
            Site s = c.site;
            if (c.now == null || !cities.loaded(s.center, WIDE + 8)) continue;
            changed |= build(level, c, now, until);
            roads.work(level, s, 0, now);
            if (now % 10 == 5) route(level, c);
            if (now % 20 == 9) {
                pile(level, c, c.now.waiting());
                changed |= dig(level, c, now);
            }
            if (now % 100 == 0) {
                BlockState there = level.getBlockState(s.center);
                if (!there.is(FolkContent.HEARTH) && (there.isAir() || there.canBeReplaced())) level.setBlock(s.center, FolkContent.HEARTH.defaultBlockState(), Block.UPDATE_ALL);
            }
        }
        return changed;
    }

    /** As much stands as they have brought clay for. */
    private static boolean build(ServerLevel level, Camp c, long now, long until) {
        Site s = c.site;
        Site.Building b = s.unfinished();
        if (b == null) {
            if (c.planned >= PLANS.length || now < c.later) return false;
            String plan = Blueprint.newest(PLANS[c.planned++]);
            b = Builder.place(level, s, s.center, WIDE, plan, 3.2);
            if (b == null) return true;
            s.buildings.add(b);
            if (c.heap != null && b.covers(c.heap)) c.heap = null;
            return true;
        }
        int all = 0, up = 0;
        for (String p : PLANS) all += Blueprint.get(Blueprint.newest(p)).parts().size();
        for (Site.Building x : s.buildings) up += x.done;
        int want = (int) (all * c.now.clay() / Math.max(1, c.now.most())) - up;
        if (want <= 0 || !Builder.loaded(level, b) || want <= 24 && now % 10 != 0) return false;
        Builder.raise(level, s, b, want > 24 ? 24 : 1, want <= 24, until);
        return true;
    }

    /** Shows what waits to be taken home, in pieces. */
    private static void pile(ServerLevel level, Camp c, long waiting) {
        if (c.heap == null) return;
        int want = (int) Math.min(PieceGrid.CELLS / 2, (waiting + 7) / 8);
        Block of = switch (c.ware) {
            case STONE -> Blocks.COBBLESTONE;
            case WOOD -> Blocks.OAK_LOG;
            default -> Blocks.CLAY;
        };
        BlockState there = level.getBlockState(c.heap);
        boolean ours = there.is(MiniContent.MINI_BLOCK) && !Road.is(there);
        if (ours && level.getBlockEntity(c.heap) instanceof MiniBlockEntity m && !only(m.grid(), of)) return; // a player has made something of it
        if (want == 0) {
            if (ours) level.removeBlock(c.heap, false);
            return;
        }
        if (!ours && (!Builder.free(level, c.heap) || !level.setBlock(c.heap, MiniContent.MINI_BLOCK.defaultBlockState(), Block.UPDATE_ALL))) return;
        if (!(level.getBlockEntity(c.heap) instanceof MiniBlockEntity m)) return;
        int n = PieceGrid.SIZE;
        Piece[] cells = new Piece[PieceGrid.CELLS];
        int had = 0;
        for (int i = 0; i < PieceGrid.CELLS; i++) {
            int x = i % n, z = i / n % n, y = i / n / n;
            if (m.grid().get(x, y, z) != null) had++;
            if (i < want) cells[PieceGrid.index(x, y, z)] = new Piece(of, Shape.CUBE);
        }
        if (had != want) m.setGrid(PieceGrid.of(cells));
    }

    private static boolean only(PieceGrid g, Block of) {
        for (int i = 0; i < PieceGrid.CELLS; i++) {
            Piece p = g.get(i % PieceGrid.SIZE, i / PieceGrid.SIZE / PieceGrid.SIZE, i / PieceGrid.SIZE % PieceGrid.SIZE);
            if (p != null && p.material() != of) return false;
        }
        return true;
    }

    private static boolean dig(ServerLevel level, Camp c, long now) {
        // One block a minute while they are at work, see Trip.camp. This is asked every 20 ticks.
        if (c.dig.isEmpty() || c.now.crew().isEmpty() || Math.floorMod(now, 24_000L) >= Trip.WORK || now / 20 % 60 != c.id % 60) return false;
        BlockPos p = c.dig.removeFirst();
        BlockState s = level.getBlockState(p);
        if (c.ware == Cargo.Good.WOOD ? s.is(BlockTags.LOGS) : s.is(Blocks.STONE)) level.destroyBlock(p, false);
        return true;
    }

    /** Looks for the way from the fire to where they work. */
    private void route(ServerLevel level, Camp c) {
        if (search != null || c.site.routes.containsKey(0)) return;
        search = new Route.Search(level, c.site.center, c.work.getX(), c.work.getZ(), cities.pass(Vec3.atBottomCenterOf(c.site.center), -1, c.site.city));
        searcher = c;
    }

    boolean busy() {
        return search != null;
    }

    void step(long nanos) {
        Route r = search.look(nanos);
        if (r == null) return;
        searcher.site.routes.put(0, r);
        search = null;
        searcher = null;
    }

    // ---- What others ask ----

    /** The fire of the outpost at this spot on the core's map, or null. */
    static BlockPos fire(List<Camp> camps, long x, long z) {
        for (Camp c : camps) if (c.now != null && c.site.coreX == x && c.site.coreZ == z) return c.site.center;
        return null;
    }

    /** Whether one is about to be given a place there. */
    boolean waiting(List<Camp> camps, List<CoreView.Outpost> all, long x, long z) {
        return fire(camps, x, z) == null && all.stream().anyMatch(o -> o.x() == x && o.z() == z && !nowhere.contains(key(o)));
    }

    static Camp at(List<Camp> camps, BlockPos hearth) {
        for (Camp c : camps) if (c.site.center.equals(hearth)) return c;
        return null;
    }

    /** The one whose things these are, or null. A heap that somebody takes is not filled again. */
    static Camp broken(List<Camp> camps, BlockPos pos) {
        for (Camp c : camps) {
            if (c.site.distanceTo(pos.getX(), pos.getZ()) > WIDE + 4 || Math.abs(pos.getY() - c.site.center.getY()) >= 10) continue;
            if (pos.equals(c.heap)) c.heap = null;
            return c;
        }
        return null;
    }

    /** What someone at the fire tells a player. */
    Component word(Camp c, String city) {
        int people = c.now == null ? 0 : c.now.crew().size();
        boolean supplied = c.now != null && c.now.supplies() > 0;
        return Component.translatable("message.clayfolk.outpost.card" + (supplied ? ".supplied" : ""), city, people, ware(c.ware));
    }

    static Component ware(Cargo.Good g) {
        return Component.translatable("ware.clayfolk." + g.name().toLowerCase(java.util.Locale.ROOT));
    }
}

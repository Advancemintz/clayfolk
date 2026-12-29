package dev.clayfolk.city;

import dev.clayfolk.folk.FolkContent;
import dev.clayfolk.mini.Cell;
import dev.clayfolk.mini.MiniBlockEntity;
import dev.clayfolk.mini.MiniContent;
import dev.clayfolk.mini.Piece;
import dev.clayfolk.mini.PieceGrid;
import dev.clayfolk.mini.Shape;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * Turns the clay a city has spent on building into pieces in the world. Only
 * ever fills air and plants, so nothing a player built is touched.
 */
final class Builder {
    /** What goes up, in order. The list repeats from {@link #REPEAT} for big cities. */
    private static final String[] ORDER = {"tent", "tent", "hut", "hut", "store", "hut", "tower", "hut", "workshop", "hut", "hut", "hut",
            "barracks", "hut", "tower", "hut", "hut", "workshop", "hut", "store", "hut", "barracks", "tower", "hut", "hut"};
    private static final int REPEAT = 7, FREE = 2, MOST = 45;
    /** Pieces seen for each piece of clay spent. The rest is wood, stone and dirt from nearby. */
    static final int PIECES_PER_CLAY = 2;
    static final int RADIUS = 26;
    /** How far a fire is from anything that a player built. */
    private static final int APART = 6;
    /** Buildings in each district beyond the first, how far from its fire they go, and how many districts there is room for. */
    private static final int EACH = 30, WIDE = 18, ROOM = 20;
    /** Districts stand in rings around the first: how many places to try in each, and how far out. */
    private static final int[] SPOTS = {16, 16, 28}, OUT = {48, 56, 88};

    private Builder() {}

    /** Reads every plan now, rather than from the disk while someone is playing. */
    static void ready() {
        for (String plan : ORDER) {
            Blueprint.get(plan);
            Blueprint.get(Blueprint.newest(plan));
        }
    }

    /** Looks for a fairly flat, dry place near where the core says a city is, a little each tick. */
    static final class Survey {
        /** How far out to look, and how far out that needs to read. */
        private static final int MOST = 30;
        static final int REACH = MOST + 9 + 1;

        final CoreView.City city;
        final BlockPos near;
        private final ServerLevel level;
        private BlockPos best;
        private int bestScore = Integer.MAX_VALUE, r, k;

        Survey(ServerLevel level, CoreView.City city, BlockPos near) {
            this.level = level;
            this.city = city;
            this.near = near;
        }

        /** True once finished, or false if there is more to do after {@code nanos}. The area must be loaded. */
        boolean look(long nanos) {
            long until = System.nanoTime() + nanos;
            for (; r <= MOST && bestScore > 2 + r / 6; r += 3, k = 0) {
                for (; k < Math.max(1, r * 2); k++) {
                    if (System.nanoTime() - until > 0) return false;
                    double a = Math.PI * k / Math.max(1, r);
                    consider(near.getX() + (int) Math.round(r * Math.cos(a)), near.getZ() + (int) Math.round(r * Math.sin(a)));
                }
            }
            return true;
        }

        private void consider(int cx, int cz) {
            int y = Ground.top(level, cx, cz);
            if (y == Ground.NONE || !Ground.clear(level, cx, y, cz, 3)) return;
            int score = r / 6;
            for (int dx = -9; dx <= 9; dx += 3) {
                for (int dz = -9; dz <= 9; dz += 3) {
                    int h = Ground.top(level, cx + dx, cz + dz);
                    score += h == Ground.NONE ? 6 : Math.max(0, Math.abs(h - y) - 1);
                    if (h != Ground.NONE && !Ground.clear(level, cx + dx, h, cz + dz, 3)) score++;
                }
            }
            if (score < bestScore && !Placed.near(level, new BlockPos(cx, y, cz), APART)) {
                bestScore = score;
                best = new BlockPos(cx, y, cz);
            }
        }

        /** Where the city goes, or null if it is all water: they stay out of sight. */
        Site site() {
            return best == null ? null : new Site(city.id(), city.faction(), best, city.x(), city.z(), List.of(), 0, false, "", Map.of(), List.of(), List.of(), List.of());
        }
    }

    /** Adds what is missing. Slowly when watched, quickly when catching up. */
    static void work(ServerLevel level, Site site, CoreView.City city, long until) {
        hearth(level, site);
        if (site.razed > 0) return;
        // What has been knocked out is mended by {@link Repair}, not built anew.
        long target = city.shown();
        int up = 0;
        for (int i = 0; i < site.buildings.size(); i++) {
            Site.Building b = site.buildings.get(i);
            if (!b.art() && !b.plan.equals("tent")) up += b.done;
        }
        boolean tents = site.planned < FREE || site.buildings.stream().anyMatch(b -> b.plan.equals("tent") && !b.finished());
        if (up >= target && !tents) return;
        Site.Building b = site.unfinished();
        if (b == null) {
            b = next(level, site);
            if (b == null) return;
        }
        if (!loaded(level, b)) return;
        long behind = b.plan.equals("tent") ? 1000 : target - up;
        int batch = behind > 48 ? 48 : behind > 8 ? 2 : 1;
        if (batch == 1 && level.getGameTime() % 10 != 0) return;
        raise(level, site, b, batch, batch < 48, until);
    }

    private static void hearth(ServerLevel level, Site site) {
        if (level.getGameTime() % 100 != 0 && site.planned > 0) return;
        for (BlockPos fire : site.fires()) {
            if (!Ground.loaded(level, fire.getX(), fire.getZ())) continue;
            BlockState s = level.getBlockState(fire);
            if (!s.is(FolkContent.HEARTH) && (s.isAir() || s.canBeReplaced())) level.setBlock(fire, FolkContent.HEARTH.defaultBlockState(), Block.UPDATE_ALL);
        }
    }

    static boolean loaded(ServerLevel level, Site.Building b) {
        int x = b.corner.getX(), z = b.corner.getZ();
        return Ground.loaded(level, x, z) && Ground.loaded(level, x + b.blueprint().blocksX(b.turns), z)
                && Ground.loaded(level, x, z + b.blueprint().blocksZ(b.turns)) && Ground.loaded(level, x + b.blueprint().blocksX(b.turns), z + b.blueprint().blocksZ(b.turns));
    }

    private static boolean loaded(ServerLevel level, BlockPos p, int r) {
        for (int x = p.getX() - r >> 4; x <= p.getX() + r >> 4; x++) {
            for (int z = p.getZ() - r >> 4; z <= p.getZ() + r >> 4; z++) if (!Ground.loaded(level, x << 4, z << 4)) return false;
        }
        return true;
    }

    /**
     * Finds the flattest dry place for one more district, near the first ones if it can. False if there is none, or
     * if some of the country has to load first.
     */
    static boolean open(ServerLevel level, Site site) {
        if (site.quarters.size() >= ROOM) return false;
        for (int ring = 0; ring < OUT.length; ring++) {
            BlockPos best = null;
            boolean unseen = false;
            int least = 60; // worse than this is not worth living on
            for (int k = 0; k < SPOTS[ring]; k++) {
                double a = Math.PI * 2 * (k + (site.center.hashCode() & 7) / 8.0) / SPOTS[ring];
                int x = site.center.getX() + (int) Math.round(Math.cos(a) * OUT[ring]), z = site.center.getZ() + (int) Math.round(Math.sin(a) * OUT[ring]);
                if (site.distanceTo(x + 0.5, z + 0.5) < WIDE * 2 - 2) continue;
                if (!loaded(level, new BlockPos(x, 0, z), WIDE + 4)) {
                    unseen = true;
                    continue;
                }
                int y = Ground.top(level, x, z);
                if (y == Ground.NONE || Math.abs(y - site.center.getY()) > 14 || !Ground.clear(level, x, y, z, 3)) continue;
                int score = Math.abs(y - site.center.getY());
                for (int dx = -15; dx <= 15; dx += 5) {
                    for (int dz = -15; dz <= 15; dz += 5) {
                        int h = Ground.top(level, x + dx, z + dz);
                        score += h == Ground.NONE ? 5 : Math.max(0, Math.abs(h - y) - 1);
                        if (h != Ground.NONE && !Ground.clear(level, x + dx, h, z + dz, 3)) score++;
                    }
                }
                if (score >= least || Placed.near(level, new BlockPos(x, y, z), APART)) continue;
                least = score;
                best = new BlockPos(x, y, z);
            }
            if (best == null && unseen) return false;
            if (best == null) continue;
            site.quarters.add(best);
            if (free(level, best)) level.setBlock(best, FolkContent.HEARTH.defaultBlockState(), Block.UPDATE_ALL);
            return true;
        }
        return false;
    }

    private static Site.Building next(ServerLevel level, Site site) {
        // Where it is full, it tries another kind next turn.
        for (int tries = 0; tries < (site.planned < MOST ? 3 : 1); tries++) {
            // The first district fills up, then the next, and so on for ever.
            int quarter = site.planned < MOST ? 0 : 1 + (site.planned - MOST) / EACH;
            if (quarter > site.quarters.size()) {
                if (level.getGameTime() < site.openAfter) return null;
                if (!open(level, site)) {
                    site.openAfter = level.getGameTime() + 200;
                    return null;
                }
            }
            BlockPos fire = quarter == 0 ? site.center : site.quarters.get(quarter - 1);
            if (!loaded(level, fire, RADIUS)) return null;
            int i = site.planned++;
            String plan = ORDER[i < ORDER.length ? i : REPEAT + (i - ORDER.length) % (ORDER.length - REPEAT)];
            double to = quarter == 0 ? RADIUS - 4 : WIDE;
            Site.Building b = Trees.instead(level, site, fire, to, plan, level.getRandom().nextInt(100));
            if (b == null) b = place(level, site, fire, to, Blueprint.newest(plan), plan.equals("tent") ? 3.2 : 5);
            if (b != null) {
                site.buildings.add(b);
                return b;
            }
        }
        return null;
    }

    /** Makes a home in a tree at once. False if no tree near the fire will do. */
    static boolean nest(ServerLevel level, Site site, TreeHome.Kind kind) {
        Site.Building b = kind == TreeHome.Kind.CROWN ? Crowns.find(level, new Lot(level, site, site.center, true), site.center, Crowns.near(level, site.center, RADIUS - 4))
                : Trees.find(level, site, site.center, Trees.near(level, site.center, RADIUS - 4), List.of(kind));
        if (b == null) return false;
        site.buildings.add(b);
        raise(level, site, b, b.blueprint().parts().size(), false, Long.MAX_VALUE);
        return true;
    }

    /** Room for something big: by the first fire if there is any, or else by another. Null if there is none. */
    static Site.Building site(ServerLevel level, Site site, String plan) {
        for (BlockPos fire : site.fires()) {
            if (!loaded(level, fire, RADIUS)) continue;
            Site.Building b = place(level, site, fire, WIDE + 4, plan, 6);
            if (b != null) return b;
        }
        return null;
    }

    /** Puts up or changes the city's drawing of a giant, near the hearth. */
    static void mural(ServerLevel level, Site site, String theory) {
        String plan = "mural_" + theory;
        if (site.mural.equals(plan)) return;
        for (Iterator<Site.Building> it = site.buildings.iterator(); it.hasNext(); ) {
            Site.Building old = it.next();
            if (!old.plan.startsWith("mural")) continue;
            it.remove();
            clear(level, old);
            site.buildings.add(new Site.Building(plan, old.corner, old.turns, 0));
            site.mural = plan;
            return;
        }
        Site.Building b = place(level, site, site.center, RADIUS - 4, plan, 3.5);
        if (b == null) return;
        site.buildings.add(b);
        site.mural = plan;
    }

    /** What an avatar looks like while they shape it. */
    static final String STATUE = "avatar";

    /** The city's avatar goes up in the open, day by day, and is gone from its stand once it walks. */
    static void statue(ServerLevel level, Site site, CoreView.City c, BlockPos altar, long tick, long now) {
        Site.Building b = null;
        for (Site.Building x : site.buildings) if (x.plan.equals(STATUE)) b = x;
        if (!c.gems().shaping()) {
            if (b == null || !loaded(level, b)) return;
            site.buildings.remove(b);
            clear(level, b);
            site.statue = b.corner;
            return;
        }
        if (b == null) {
            if (now < site.statueAfter) return;
            site.statueAfter = now + 1200;
            // By the altar where they make it, if there is room.
            b = altar == null ? null : place(level, site, altar, 10, STATUE, 2);
            if (b == null) b = place(level, site, site.center, RADIUS - 4, STATUE, 3.5);
            if (b == null) return;
            site.buildings.add(b);
        }
        int most = b.blueprint().parts().size(), want = Math.min(most - 1, 1 + (int) (most * c.gems().done(tick)));
        if (b.done < want && loaded(level, b)) raise(level, site, b, want - b.done > 20 ? 4 : 1, true, Long.MAX_VALUE);
    }

    static void paint(ServerLevel level, Site site) {
        for (Site.Building b : site.buildings) {
            if (b.plan.startsWith("mural") && !b.finished() && loaded(level, b)) raise(level, site, b, 2, true, Long.MAX_VALUE);
        }
    }

    /** The nearest open spot, with its door towards the hearth. */
    static Site.Building place(ServerLevel level, Site site, BlockPos fire, double to, String plan, double from) {
        // Not on a street, unless there is nowhere else.
        Site.Building b = place(level, site, fire, to, plan, from, true);
        return b != null ? b : place(level, site, fire, to, plan, from, false);
    }

    private static Site.Building place(ServerLevel level, Site site, BlockPos fire, double to, String plan, double from, boolean clear) {
        Blueprint bp = Blueprint.get(plan);
        Lot lot = new Lot(level, site, fire, clear);
        RandomSource random = RandomSource.create(site.center.asLong() * 31 + site.buildings.size());
        double start = random.nextDouble() * Math.PI * 2;
        for (double r = from; r < to; r += 1.5) {
            int steps = (int) (r * 2.5);
            for (int k = 0; k < steps; k++) {
                double a = start + k * Math.PI * 2 / steps;
                double dx = Math.cos(a) * r, dz = Math.sin(a) * r;
                int turns = Math.abs(dx) > Math.abs(dz) ? (dx > 0 ? 1 : 3) : (dz > 0 ? 2 : 0);
                int w = bp.blocksX(turns), d = bp.blocksZ(turns);
                int x = fire.getX() + (int) Math.round(dx - w / 2.0), z = fire.getZ() + (int) Math.round(dz - d / 2.0);
                int y = lot.fits(x, z, w, d, (bp.height() + 3) / 4);
                if (y != Ground.NONE) return new Site.Building(plan, new BlockPos(x, y, z), turns, 0);
            }
        }
        return null;
    }

    /** What is around one fire, looked at once however many spots are tried. */
    static final class Lot {
        /** No building is wider than this. */
        private static final int SIDE = RADIUS + 14;
        private final ServerLevel level;
        private final BlockPos c;
        private final List<int[]> taken = new ArrayList<>();
        private final List<Ring> walls;
        private final Map<Long, Integer> tops = new HashMap<>();
        /** Columns where a player built something, by chunk. */
        private final Map<Long, LongSet> built = new HashMap<>();
        private final boolean clear;

        Lot(ServerLevel level, Site site, BlockPos fire, boolean clear) {
            this.level = level;
            this.clear = clear;
            c = fire;
            walls = site.walls();
            taken.add(new int[] {c.getX() - 1, c.getZ() - 1, c.getX() + 2, c.getZ() + 2});
            for (Site.Building b : site.buildings) {
                int x = b.corner.getX(), z = b.corner.getZ();
                if (Bridges.is(b.plan)) continue; // there is room below
                if (Math.abs(x - c.getX()) > SIDE || Math.abs(z - c.getZ()) > SIDE) continue;
                taken.add(new int[] {x, z, x + b.blueprint().blocksX(b.turns), z + b.blueprint().blocksZ(b.turns)});
            }
        }

        /** The floor here, or NONE if nothing may be built on it. */
        private int top(int x, int z) {
            return tops.computeIfAbsent(Wall.key(x, z), k -> {
                if (!Ground.loaded(level, x, z) || built(x, z)) return Ground.NONE;
                int y = Ground.top(level, x, z);
                return y == Ground.NONE || clear && Road.is(level.getBlockState(new BlockPos(x, y, z))) ? Ground.NONE : y;
            });
        }

        /** Whether a player built something here or right beside it. */
        private boolean built(int x, int z) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    int cx = x + dx >> 4, cz = z + dz >> 4;
                    if (built.computeIfAbsent(Wall.key(cx, cz), k -> Placed.columns(level, cx, cz)).contains(Wall.key(x + dx, z + dz))) return true;
                }
            }
            return false;
        }

        private boolean apart(int x, int z, int w, int d) {
            for (int[] b : taken) if (x < b[2] + 1 && b[0] < x + w + 1 && z < b[3] + 1 && b[1] < z + d + 1) return false;
            return true;
        }

        /** Whether no building or wall is in the way. */
        boolean open(int x, int z, int w, int d) {
            for (Ring r : walls) if (r.covers(x - 1, z - 1, x + w, z + d)) return false;
            return apart(x, z, w, d);
        }

        /** The floor height for a building here, or NONE. */
        int fits(int x, int z, int w, int d, int height) {
            if (!apart(x, z, w, d)) return Ground.NONE;
            int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
            for (int dx = 0; dx < w; dx++) {
                for (int dz = 0; dz < d; dz++) {
                    int y = top(x + dx, z + dz);
                    if (y == Ground.NONE) return Ground.NONE;
                    low = Math.min(low, y);
                    high = Math.max(high, y);
                    if (high - low > 2) return Ground.NONE;
                }
            }
            if (Math.abs(high - c.getY()) > 6) return Ground.NONE;
            for (Ring r : walls) if (r.covers(x - 1, z - 1, x + w, z + d)) return Ground.NONE;
            for (int dx = 0; dx < w; dx++) {
                for (int dz = 0; dz < d; dz++) {
                    if (!Ground.clear(level, x + dx, high, z + dz, height)) return Ground.NONE;
                    int y = top(x + dx, z + dz);
                    if (!Ground.clear(level, x + dx, y, z + dz, high - y)) return Ground.NONE;
                }
            }
            return high;
        }
    }

    /** Puts up {@code count} pieces, or as many as there is time for, but always a few. */
    static void raise(ServerLevel level, Site site, Site.Building b, int count, boolean noisy, long until) {
        // Each block is changed once however many of its pieces go up, as every change is sent to players.
        Map<BlockPos, PieceGrid> changed = new LinkedHashMap<>();
        fill(level, site, b, count, noisy, until, changed);
        apply(level, changed);
    }

    static void apply(ServerLevel level, Map<BlockPos, PieceGrid> changed) {
        changed.forEach((at, grid) -> {
            if (level.getBlockEntity(at) instanceof MiniBlockEntity m) m.setGrid(grid);
        });
    }

    private static void fill(ServerLevel level, Site site, Site.Building b, int count, boolean noisy, long until, Map<BlockPos, PieceGrid> changed) {
        if (b.done == 0) footing(level, site, b);
        for (int i = 0; i < count && !b.finished() && (i < 4 || System.nanoTime() - until < 0); i++) {
            if (!set(level, site, b, b.done, changed, noisy && i == 0)) return; // someone is standing there
            b.done++;
        }
    }

    /** Puts up one piece of a building. False if a player is in the way. */
    static boolean set(ServerLevel level, Site site, Site.Building b, int index, Map<BlockPos, PieceGrid> changed, boolean noisy) {
        Blueprint.Part part = b.blueprint().turned(b.blueprint().parts().get(index), b.turns);
        Cell cell = cell(b, part);
        Block material = part.kind() == 't' ? TreeHome.of(b.plan).trunk() : material(site, part.kind());
        if (!put(level, cell, new Piece(material, part.shape()), changed)) return false;
        if (noisy) {
            var sound = material.defaultBlockState().getSounds(level);
            sound.placeSound().ifPresent(s -> level.playSound(null, cell.block(), s, SoundSource.BLOCKS, 0.25f, 1.7f));
        }
        return true;
    }

    static Cell cell(Site.Building b, Blueprint.Part p) {
        int n = PieceGrid.SIZE;
        return Cell.of(b.corner.getX() * n + p.x(), b.corner.getY() * n + p.y(), b.corner.getZ() * n + p.z());
    }

    /** Donated stone and wood goes into walls and floors first. */
    private static Block material(Site site, char kind) {
        Block given = kind == 'w' || kind == 'b' || kind == 'f' ? given(site, false) : null;
        return given != null ? given : site.folk().material(kind);
    }

    /** One donated piece, wood or stone by preference. Null if there are none left. */
    static Block given(Site site, boolean wood) {
        if (site.donated.isEmpty()) return null;
        Map.Entry<Block, Integer> best = null;
        for (var e : site.donated.entrySet()) if (best == null || wooden(e.getKey()) == wood && wooden(best.getKey()) != wood) best = e;
        Block given = best.getKey();
        if (best.getValue() <= 1) site.donated.remove(given);
        else best.setValue(best.getValue() - 1);
        return given;
    }

    static boolean wooden(Block b) {
        BlockState s = b.defaultBlockState();
        return s.is(BlockTags.LOGS) || s.is(BlockTags.PLANKS);
    }

    /** Fills the gap under a floor on uneven ground. */
    static void footing(ServerLevel level, Site site, Site.Building b) {
        if (TreeHome.is(b.plan)) {
            Trees.clear(level, b);
            return;
        }
        if (Bridges.is(b.plan)) {
            Bridges.clear(level, b);
            return;
        }
        if (Jetty.is(b.plan)) return; // it floats
        Block material = site.folk().material('b');
        Piece[] full = new Piece[PieceGrid.CELLS];
        java.util.Arrays.fill(full, new Piece(material, Shape.CUBE));
        int w = b.blueprint().blocksX(b.turns), d = b.blueprint().blocksZ(b.turns);
        for (int dx = 0; dx < w; dx++) {
            for (int dz = 0; dz < d; dz++) {
                int x = b.corner.getX() + dx, z = b.corner.getZ() + dz, y = Ground.top(level, x, z);
                for (; y != Ground.NONE && y < b.corner.getY(); y++) {
                    BlockPos p = new BlockPos(x, y, z);
                    if (free(level, p) && level.setBlock(p, MiniContent.MINI_BLOCK.defaultBlockState(), Block.UPDATE_ALL)
                            && level.getBlockEntity(p) instanceof MiniBlockEntity m) m.setGrid(PieceGrid.of(full));
                }
            }
        }
    }

    static boolean free(ServerLevel level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        return (s.isAir() || s.canBeReplaced() || Road.is(s)) && s.getFluidState().isEmpty();
    }

    /** False only if a player is in the way right now. Blocked cells are skipped for good. */
    private static boolean put(ServerLevel level, Cell cell, Piece piece, Map<BlockPos, PieceGrid> changed) {
        BlockState s = level.getBlockState(cell.block());
        boolean road = Road.is(s), mini = s.is(MiniContent.MINI_BLOCK) && !road;
        if (!mini && !free(level, cell.block())) return true;
        AABB box = new AABB(cell.block()).inflate(0.1);
        for (var p : level.players()) if (!p.isSpectator() && p.getBoundingBox().intersects(box)) return false;
        if (road) level.removeBlock(cell.block(), false);
        if (!mini) level.setBlock(cell.block(), MiniContent.MINI_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
        PieceGrid grid = changed.get(cell.block());
        if (grid == null && level.getBlockEntity(cell.block()) instanceof MiniBlockEntity m) grid = m.grid();
        if (grid != null && grid.get(cell.x(), cell.y(), cell.z()) == null) changed.put(cell.block(), grid.with(cell.x(), cell.y(), cell.z(), piece));
        return true;
    }

    /** Takes a building's own pieces away, leaving anything else. */
    static void clear(ServerLevel level, Site.Building b) {
        Blueprint bp = b.blueprint();
        for (int i = 0; i < b.done && i < bp.parts().size(); i++) remove(level, cell(b, bp.turned(bp.parts().get(i), b.turns)));
    }

    static void remove(ServerLevel level, Cell c) {
        if (level.getBlockEntity(c.block()) instanceof MiniBlockEntity m && m.grid().get(c.x(), c.y(), c.z()) != null) {
            m.setGrid(m.grid().with(c.x(), c.y(), c.z(), null));
        }
    }

    /** Empty places fall down: a third of the pieces go, mostly from the top. */
    static void decay(ServerLevel level, Site site) {
        RandomSource random = RandomSource.create(site.center.asLong());
        for (Site.Building b : site.buildings) {
            Blueprint bp = b.blueprint();
            List<Blueprint.Part> up = new ArrayList<>(bp.parts().subList(0, Math.min(b.done, bp.parts().size())));
            for (Blueprint.Part p : up) {
                if (p.kind() == 't') continue; // the tree still stands
                float chance = 0.15f + 0.6f * p.y() / Math.max(1, bp.height());
                if (random.nextFloat() < chance) remove(level, cell(b, bp.turned(p, b.turns)));
            }
        }
        Wonders.leave(level, site);
        Altars.leave(level, site);
        Walls.decay(level, site, random);
        Roads.decay(level, site, random);
        for (BlockPos fire : site.fires()) if (level.getBlockState(fire).is(FolkContent.HEARTH)) level.removeBlock(fire, false);
    }
}

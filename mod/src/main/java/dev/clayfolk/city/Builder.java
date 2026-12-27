package dev.clayfolk.city;

import dev.clayfolk.folk.FolkContent;
import dev.clayfolk.mini.Cell;
import dev.clayfolk.mini.MiniBlockEntity;
import dev.clayfolk.mini.MiniContent;
import dev.clayfolk.mini.Piece;
import dev.clayfolk.mini.PieceGrid;
import dev.clayfolk.mini.Shape;
import java.util.ArrayList;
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

    private Builder() {}

    /** Reads every plan now, rather than from the disk while someone is playing. */
    static void ready() {
        for (String plan : ORDER) Blueprint.get(plan);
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
            if (score < bestScore) {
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
        long target = (city.buildings() + city.damage()) * PIECES_PER_CLAY;
        int up = 0;
        for (int i = 0; i < site.buildings.size(); i++) {
            Site.Building b = site.buildings.get(i);
            if (!b.plan.startsWith("mural") && !b.plan.equals("tent")) up += b.done;
        }
        boolean tents = site.planned < FREE || site.buildings.stream().anyMatch(b -> b.plan.equals("tent") && !b.finished());
        if (up >= target && !tents) return;
        Site.Building b = site.unfinished();
        if (b == null) {
            b = next(level, site);
            if (b == null) return;
        }
        long behind = b.plan.equals("tent") ? 1000 : target - up;
        int batch = behind > 48 ? 48 : behind > 8 ? 2 : 1;
        if (batch == 1 && level.getGameTime() % 10 != 0) return;
        raise(level, site, b, batch, batch < 48, until);
    }

    private static void hearth(ServerLevel level, Site site) {
        if (level.getGameTime() % 100 != 0 && site.planned > 0) return;
        BlockState s = level.getBlockState(site.center);
        if (!s.is(FolkContent.HEARTH) && (s.isAir() || s.canBeReplaced())) {
            level.setBlock(site.center, FolkContent.HEARTH.defaultBlockState(), Block.UPDATE_ALL);
        }
    }

    private static Site.Building next(ServerLevel level, Site site) {
        for (int tries = 0; tries < 3 && site.planned < MOST; tries++) {
            int i = site.planned++;
            String plan = ORDER[i < ORDER.length ? i : REPEAT + (i - ORDER.length) % (ORDER.length - REPEAT)];
            Site.Building b = place(level, site, plan, plan.equals("tent") ? 3.2 : 5);
            if (b != null) {
                site.buildings.add(b);
                return b;
            }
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
        Site.Building b = place(level, site, plan, 3.5);
        if (b == null) return;
        site.buildings.add(b);
        site.mural = plan;
    }

    static void paint(ServerLevel level, Site site) {
        for (Site.Building b : site.buildings) {
            if (b.plan.startsWith("mural") && !b.finished()) raise(level, site, b, 2, true, Long.MAX_VALUE);
        }
    }

    /** The nearest open spot, with its door towards the hearth. */
    private static Site.Building place(ServerLevel level, Site site, String plan, double from) {
        // Not on a street, unless there is nowhere else.
        Site.Building b = place(level, site, plan, from, true);
        return b != null ? b : place(level, site, plan, from, false);
    }

    private static Site.Building place(ServerLevel level, Site site, String plan, double from, boolean clear) {
        Blueprint bp = Blueprint.get(plan);
        RandomSource random = RandomSource.create(site.center.asLong() * 31 + site.buildings.size());
        double start = random.nextDouble() * Math.PI * 2;
        for (double r = from; r < RADIUS - 4; r += 1.5) {
            int steps = (int) (r * 2.5);
            for (int k = 0; k < steps; k++) {
                double a = start + k * Math.PI * 2 / steps;
                double dx = Math.cos(a) * r, dz = Math.sin(a) * r;
                int turns = Math.abs(dx) > Math.abs(dz) ? (dx > 0 ? 1 : 3) : (dz > 0 ? 2 : 0);
                int w = bp.blocksX(turns), d = bp.blocksZ(turns);
                int x = site.center.getX() + (int) Math.round(dx - w / 2.0), z = site.center.getZ() + (int) Math.round(dz - d / 2.0);
                int y = fits(level, site, x, z, w, d, (bp.height() + 3) / 4, clear);
                if (y != Ground.NONE) return new Site.Building(plan, new BlockPos(x, y, z), turns, 0);
            }
        }
        return null;
    }

    /** The floor height for a building here, or NONE. */
    private static int fits(ServerLevel level, Site site, int x, int z, int w, int d, int height, boolean clear) {
        BlockPos c = site.center;
        if (c.getX() >= x - 2 && c.getX() <= x + w + 1 && c.getZ() >= z - 2 && c.getZ() <= z + d + 1) return Ground.NONE;
        for (Site.Building b : site.buildings) {
            int bw = b.blueprint().blocksX(b.turns), bd = b.blueprint().blocksZ(b.turns);
            if (x < b.corner.getX() + bw + 1 && b.corner.getX() < x + w + 1 && z < b.corner.getZ() + bd + 1 && b.corner.getZ() < z + d + 1) {
                return Ground.NONE;
            }
        }
        for (Ring r : site.rings) if (r.covers(x - 1, z - 1, x + w, z + d)) return Ground.NONE;
        int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
        for (int dx = 0; dx < w; dx++) {
            for (int dz = 0; dz < d; dz++) {
                if (!Ground.loaded(level, x + dx, z + dz)) return Ground.NONE;
                int y = Ground.top(level, x + dx, z + dz);
                if (y == Ground.NONE || clear && Road.is(level.getBlockState(new BlockPos(x + dx, y, z + dz)))) return Ground.NONE;
                low = Math.min(low, y);
                high = Math.max(high, y);
            }
        }
        if (high - low > 2 || Math.abs(high - c.getY()) > 6) return Ground.NONE;
        for (int dx = 0; dx < w; dx++) {
            for (int dz = 0; dz < d; dz++) {
                if (!Ground.clear(level, x + dx, high, z + dz, height)) return Ground.NONE;
                int y = Ground.top(level, x + dx, z + dz);
                if (!Ground.clear(level, x + dx, y, z + dz, high - y)) return Ground.NONE;
            }
        }
        return high;
    }

    /** Puts up {@code count} pieces, or as many as there is time for, but always a few. */
    private static void raise(ServerLevel level, Site site, Site.Building b, int count, boolean noisy, long until) {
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
        Blueprint.Part part = b.blueprint().parts().get(index);
        Cell cell = cell(b, b.blueprint().turned(part, b.turns));
        Block material = material(site, part.kind());
        Shape shape = part.kind() == 'p' ? Shape.POST : part.kind() == 's' ? Shape.SLAB : Shape.CUBE;
        if (!put(level, cell, new Piece(material, shape), changed)) return false;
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
    private static void clear(ServerLevel level, Site.Building b) {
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
                float chance = 0.15f + 0.6f * p.y() / Math.max(1, bp.height());
                if (random.nextFloat() < chance) remove(level, cell(b, bp.turned(p, b.turns)));
            }
        }
        Walls.decay(level, site, random);
        Roads.decay(level, site, random);
        if (level.getBlockState(site.center).is(FolkContent.HEARTH)) level.removeBlock(site.center, false);
    }
}

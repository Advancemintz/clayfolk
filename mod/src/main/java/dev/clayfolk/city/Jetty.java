package dev.clayfolk.city;

import dev.clayfolk.mini.MiniContent;
import dev.clayfolk.mini.Shape;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A few planks that float on the water at the edge of a town, for those who fish and for their boats. Like streets
 * it costs the city no clay. It is a building whose door is on the shore, and its plan is worked out from its name.
 *
 * @param length blocks, all of them on water
 * @param step whether the shore is a block higher than the water
 */
record Jetty(int length, boolean step) {
    private static final String START = "jetty/";
    static final int LONGEST = 4, SHORTEST = 3;
    /** Open water that is left ahead of it whichever way a river runs, so that nobody's boat is ever shut in. */
    static final int CHANNEL = 5;
    /** Open water to each side of it, for its own boats. */
    private static final int CLEAR = 4;
    /** The farthest from a fire, as streets to doors go no farther, and up or down. */
    private static final int REACH = Builder.RADIUS + 3, CLIMB = 6;
    /** Blocks that nothing a player built may be within. */
    private static final int APART = 2;
    /** Ticks between pieces, between looking around one fire and the next, and until they start over. */
    private static final int LAY = 3, LOOK = 200, AGAIN = 6000;
    /** By how a building is turned: the way from its door to its back. */
    static final int[][] OUT = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};

    static boolean is(String plan) {
        return plan.startsWith(START);
    }

    String plan() {
        return START + length + (step ? "/step" : "");
    }

    static Jetty of(String plan) {
        String[] p = plan.split("/");
        return new Jetty(Integer.parseInt(p[1]), p.length > 2);
    }

    /** The shore is at the end of z. */
    Blueprint draw() {
        List<Blueprint.Part> parts = new ArrayList<>();
        int deep = length * 4;
        for (int z = deep - 1; z >= 0; z--) {
            // Stairs down from a high bank.
            int high = step ? 3 - (deep - 1 - z) : 0;
            for (int x = 0; x < 4; x++) {
                if (high <= 0) parts.add(new Blueprint.Part(x, 0, z, 'f', Shape.SLAB));
                for (int y = 0; y < high; y++) parts.add(new Blueprint.Part(x, y, z, 'f', Shape.CUBE));
            }
        }
        // To tie the boats to, and one at each corner.
        for (int z : new int[] {deep - 6, deep - 12, 0}) {
            for (int x : new int[] {0, 3}) for (int y = 1; y < 3; y++) parts.add(new Blueprint.Part(x, y, z, 'p', Shape.POST));
        }
        return new Blueprint(4, deep, 3, List.copyOf(parts), List.of(), false);
    }

    // ---- Building one ----

    /** The jetty of a city, or null. */
    static Site.Building in(Site s) {
        for (Site.Building b : s.buildings) if (is(b.plan)) return b;
        return null;
    }

    /** The water next to it, and a bit of what is ahead, for whoever wants to keep out of there. */
    static void around(Site s, java.util.function.BiConsumer<Integer, Integer> each) {
        Site.Building b = in(s);
        if (b == null) return;
        int[] o = OUT[b.turns & 3];
        int w = b.blueprint().blocksX(b.turns), d = b.blueprint().blocksZ(b.turns);
        for (int x = -CLEAR; x < w + CLEAR; x++) for (int z = -CLEAR; z < d + CLEAR; z++) {
            // Not the shore.
            if (o[0] > 0 && x < 0 || o[0] < 0 && x >= w || o[1] > 0 && z < 0 || o[1] < 0 && z >= d) continue;
            each.accept(b.corner.getX() + x, b.corner.getZ() + z);
        }
    }

    /** One turn of this. The area around the first fire must be loaded. */
    static void work(ServerLevel level, Site s, List<Highway> roads, int stage, long now) {
        if (stage < 1 || s.siege || s.razed > 0) return;
        Site.Building b = in(s);
        if (b != null) {
            if (now % LAY == 0 && !b.finished() && Builder.loaded(level, b)) Builder.raise(level, s, b, 1, now % (LAY * 4) == 0, Long.MAX_VALUE);
            return;
        }
        if (now % LOOK != 0 || now < s.jettyAfter) return;
        List<BlockPos> fires = s.fires();
        b = find(level, s, roads, fires.get(s.jettyLooked % fires.size()));
        if (b != null) s.buildings.add(b);
        else if (++s.jettyLooked % fires.size() == 0) s.jettyAfter = now + AGAIN;
    }

    /** The nearest place for one around this fire, or null. */
    static Site.Building find(ServerLevel level, Site s, List<Highway> roads, BlockPos fire) {
        // A road may be planned there that nobody has laid yet, with a bridge.
        Set<Long> kept = new HashSet<>();
        List<Road> all = new ArrayList<>(s.streets);
        for (Highway h : roads) all.addAll(h.legs.values());
        for (Road r : all) for (BlockPos p : r.way) if (p.distManhattan(fire) < REACH * 3) kept.add(Wall.key(p.getX(), p.getZ()));
        Map<Long, Integer> tops = new HashMap<>();
        record Spot(int x, int y, int z, int turns, double off) {}
        List<Spot> spots = new ArrayList<>();
        for (int dx = -REACH; dx <= REACH; dx++) {
            for (int dz = -REACH; dz <= REACH; dz++) {
                double off = Math.hypot(dx, dz);
                int x = fire.getX() + dx, z = fire.getZ() + dz;
                if (off > REACH || off < Streets.YARD + 2 || !Ground.loaded(level, x, z)) continue;
                int y = tops.computeIfAbsent(Wall.key(x, z), k -> Ground.top(level, x, z));
                if (y == Ground.NONE || Math.abs(y - fire.getY()) > CLIMB) continue;
                for (int turns = 0; turns < 4; turns++) {
                    int wx = x + OUT[turns][0], wz = z + OUT[turns][1];
                    if (Ground.loaded(level, wx, wz) && (open(level, wx, y, wz) || open(level, wx, y - 1, wz))) spots.add(new Spot(x, y, z, turns, off));
                }
            }
        }
        spots.sort(java.util.Comparator.comparingDouble(Spot::off));
        for (Spot p : spots) {
            int[] out = OUT[p.turns];
            int water = open(level, p.x + out[0], p.y, p.z + out[1]) ? p.y : p.y - 1;
            BlockPos shore = new BlockPos(p.x, p.y, p.z);
            if (!Ground.clear(level, p.x, p.y, p.z, 2)) continue;
            for (int length = LONGEST; length >= SHORTEST; length--) {
                if (!room(level, kept, p.x, water, p.z, out, length)) continue;
                BlockPos near = new BlockPos(p.x + out[0], water, p.z + out[1]), far = near.offset(out[0] * (length - 1), 0, out[1] * (length - 1));
                BlockPos corner = new BlockPos(Math.min(near.getX(), far.getX()), water, Math.min(near.getZ(), far.getZ()));
                Site.Building b = new Site.Building(new Jetty(length, water < p.y).plan(), corner, p.turns, 0);
                if (alone(level, s, b, shore)) return b;
            }
        }
        return null;
    }

    /** Whether there is still water here with nothing on it, neither ice, lilies nor a bridge. {@code y} is just above it. */
    static boolean open(Level level, int x, int y, int z) {
        BlockPos p = new BlockPos(x, y, z);
        return level.getBlockState(p).isAir() && level.getBlockState(p.above()).isAir() && level.getFluidState(p.below()).is(FluidTags.WATER) && level.getFluidState(p.below()).isSource();
    }

    /** Water under all of it and beside it, and enough of it ahead for others to get by. */
    private static boolean room(ServerLevel level, Set<Long> kept, int x, int y, int z, int[] out, int length) {
        for (int i = 1; i <= length; i++) {
            // The bank may be ragged.
            int side = i == 1 ? 1 : i == 2 ? 2 : CLEAR;
            for (int k = -side; k <= side; k++) if (!wet(level, kept, x + out[0] * i - out[1] * k, y, z + out[1] * i + out[0] * k)) return false;
        }
        for (int i = 0; i <= CHANNEL; i++) {
            for (int k = -CHANNEL; k <= CHANNEL; k++) {
                if (i * i + k * k <= CHANNEL * CHANNEL && !wet(level, kept, x + out[0] * (length + i) - out[1] * k, y, z + out[1] * (length + i) + out[0] * k)) return false;
            }
        }
        return true;
    }

    private static boolean wet(ServerLevel level, Set<Long> kept, int x, int y, int z) {
        return !kept.contains(Wall.key(x, z)) && Ground.loaded(level, x, z) && open(level, x, y, z);
    }

    /** Whether it is clear of houses and walls, and of anything that a player built. */
    private static boolean alone(ServerLevel level, Site s, Site.Building b, BlockPos shore) {
        int w = b.blueprint().blocksX(b.turns), d = b.blueprint().blocksZ(b.turns);
        BlockPos low = b.corner, high = low.offset(w - 1, 0, d - 1);
        BlockPos from = BlockPos.min(low, shore), to = BlockPos.max(high, shore);
        for (Ring r : s.walls()) if (r.covers(from.getX() - 1, from.getZ() - 1, to.getX() + 1, to.getZ() + 1)) return false;
        for (Site.Building o : s.buildings) {
            if (Bridges.is(o.plan)) continue;
            if (o.corner.getX() <= to.getX() + 1 && o.corner.getX() + o.blueprint().blocksX(o.turns) >= from.getX()
                    && o.corner.getZ() <= to.getZ() + 1 && o.corner.getZ() + o.blueprint().blocksZ(o.turns) >= from.getZ()) return false;
        }
        for (BlockPos p : BlockPos.betweenClosed(from.offset(-APART, -APART, -APART), to.offset(APART, APART, APART))) {
            BlockState t = level.getBlockState(p);
            // What the city itself laid there is a street or part of a house.
            if (Road.is(t) || t.is(MiniContent.MINI_BLOCK)) continue;
            if (Placed.is(level, p) || t.getFluidState().isEmpty() && !Trees.grown(t) && !Wall.natural(t)) return false;
        }
        // Things that somebody must have made, a bit farther out.
        return !Placed.near(level, new BlockPos((from.getX() + to.getX()) / 2, from.getY(), (from.getZ() + to.getZ()) / 2), LONGEST, p -> Road.is(level.getBlockState(p)));
    }
}

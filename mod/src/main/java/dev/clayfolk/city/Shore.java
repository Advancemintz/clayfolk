package dev.clayfolk.city;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Where the country itself keeps people out, so that no wall is needed: water
 * too wide to wade, and cliffs. Remembers what it has looked at, so it is good
 * for one plan.
 */
final class Shore {
    /** Drops at least this deep cannot be climbed, not even with a jump. */
    static final int CLIFF = 4;
    /** Water has to be at least twice this and one more across, both ways. */
    private static final int WIDE = 2;
    private static final int[][] SIDES = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}, {1, -1}, {1, 1}, {-1, 1}, {-1, -1}};

    private final Level level;
    private final Map<Long, Integer> tops = new HashMap<>();
    private final Map<Long, Boolean> middles = new HashMap<>(), steep = new HashMap<>();
    /** Cliffs that turned out to have a way up or along. */
    private final Set<Long> climbed = new HashSet<>();

    /** The middle of what is to be kept safe, or null if it may be on either side. */
    private final BlockPos center;

    /** Off once it is clear that the cliffs here do not keep anyone out. */
    boolean cliffs = true;

    Shore(Level level, BlockPos center) {
        this.level = level;
        this.center = center;
    }

    /** How far above or below the fire it is. */
    private int off(int x, int z) {
        return Math.abs(top(x, z) - center.getY());
    }

    /** Where someone would stand, on ground or on water, or {@link Ground#NONE}. */
    int top(int x, int z) {
        return tops.computeIfAbsent(Wall.key(x, z), k -> {
            if (!Ground.loaded(level, x, z)) return Ground.NONE;
            int y = Ground.top(level, x, z);
            return y == Ground.NONE ? surface(x, z) : y;
        });
    }

    private int surface(int x, int z) {
        int y = Ground.water(level, x, z);
        if (y != Ground.NONE) return y;
        y = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
        return level.getFluidState(new BlockPos(x, y - 1, z)).is(FluidTags.WATER) ? y : Ground.NONE;
    }

    private boolean water(int x, int z, int down) {
        int y = top(x, z);
        return y != Ground.NONE && level.getFluidState(new BlockPos(x, y - down, z)).is(FluidTags.WATER);
    }

    /** Any water at all, with or without a bridge on it. */
    boolean wet(int x, int z) {
        return water(x, z, 1);
    }

    /** Water that is part of a river or lake too wide and too deep to simply walk through. */
    boolean wide(int x, int z) {
        if (!wet(x, z)) return false;
        for (int dx = -WIDE; dx <= WIDE; dx++) for (int dz = -WIDE; dz <= WIDE; dz++) if (middle(x + dx, z + dz)) return true;
        return false;
    }

    private boolean middle(int x, int z) {
        long key = Wall.key(x, z);
        Boolean known = middles.get(key);
        if (known != null) return known;
        boolean all = water(x, z, 2);
        for (int dx = -WIDE; all && dx <= WIDE; dx++) {
            for (int dz = -WIDE; all && dz <= WIDE; dz++) all = wet(x + dx, z + dz) && !Road.is(level.getBlockState(new BlockPos(x + dx, top(x + dx, z + dz), z + dz)));
        }
        middles.put(key, all);
        return all;
    }

    private boolean natural(int x, int z) {
        int y = top(x, z);
        return y != Ground.NONE && Wall.natural(level.getBlockState(new BlockPos(x, y - 1, z)));
    }

    /**
     * The far side of a cliff the world made: its foot if the city is on top,
     * and its edge if the city is below. On the near side people could still
     * walk along it, around the end of the wall.
     */
    boolean cliff(int x, int z) {
        long key = Wall.key(x, z);
        if (!cliffs || climbed.contains(key)) return false;
        return steep.computeIfAbsent(key, k -> {
            if (!natural(x, z)) return false;
            for (int[] d : SIDES) if ((center == null || off(x + d[0], z + d[1]) < off(x, z)) && Math.abs(top(x, z) - top(x + d[0], z + d[1])) >= CLIFF && natural(x + d[0], z + d[1])) return true;
            return false;
        });
    }

    /** Whether nobody gets over this spot on foot, going by what is known of it. */
    boolean border(int x, int z) {
        return wide(x, z) || cliff(x, z);
    }

    private boolean steps(BlockPos a, int x, int z) {
        int y = top(x, z);
        return y != Ground.NONE && Math.abs(y - top(a.getX(), a.getZ())) < CLIFF;
    }

    /**
     * Looks for ways past the cliffs in a line around a city: someone who comes
     * from outside, walks on the line for a while, and gets off it on the
     * inside. Such cliffs do not count from now on. Returns whether there were any.
     */
    boolean leaks(List<BlockPos> line, Set<Long> free) {
        return leaks(line, line, free);
    }

    /** The same for a line that does not come back to where it began, with one side of it closed off as {@code round}. */
    boolean leaks(List<BlockPos> line, List<BlockPos> round, Set<Long> free) {
        Set<Long> all = new HashSet<>();
        for (BlockPos p : line) all.add(Wall.key(p.getX(), p.getZ()));
        Set<Long> seen = new HashSet<>();
        boolean any = false;
        for (BlockPos start : line) {
            if (!open(start, free) || !seen.add(Wall.key(start.getX(), start.getZ()))) continue;
            // Everywhere on the line that can be walked to from here without leaving it.
            Deque<BlockPos> next = new ArrayDeque<>(List.of(start));
            List<BlockPos> run = new ArrayList<>();
            boolean in = false, out = false;
            while (!next.isEmpty()) {
                BlockPos p = next.poll();
                run.add(p);
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        int x = p.getX() + dx, z = p.getZ() + dz;
                        long key = Wall.key(x, z);
                        if (dx == 0 && dz == 0 || !steps(p, x, z)) continue;
                        if (all.contains(key)) {
                            BlockPos q = new BlockPos(x, 0, z);
                            if (open(q, free) && seen.add(key)) next.add(q);
                        } else if (Ring.inside(round, x + 0.5, z + 0.5)) in = true;
                        else out = true;
                    }
                }
            }
            if (!in || !out) continue;
            any = true;
            for (BlockPos p : run) climbed.add(Wall.key(p.getX(), p.getZ()));
        }
        return any;
    }

    /** A cliff left without a wall. */
    private boolean open(BlockPos p, Set<Long> free) {
        return free.contains(Wall.key(p.getX(), p.getZ())) && !wet(p.getX(), p.getZ());
    }
}

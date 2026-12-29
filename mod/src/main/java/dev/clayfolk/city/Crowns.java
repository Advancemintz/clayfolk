package dev.clayfolk.city;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Finds room for a house on the crown of a tree that is bent, or stands on roots: acacias, cherries, azaleas and
 * mangroves. Their leaves are not above the foot of the trunk, so {@link Trees} has little or no use for them.
 */
final class Crowns {
    /** Logs in one tree, and how far they get from where it was found. More than that is a wood that has grown together. */
    private static final int LOGS = 60, REACH = 8;
    private static final int LOWEST = 3, HIGHEST = 14;
    /** How many of the nine blocks below the house have to be leaves or wood. */
    private static final int UNDER = 7;

    /** A crown. {@code top} is the block in its middle that a house stands on. */
    record Crown(BlockPos foot, BlockPos top, Block wood) {}

    private Crowns() {}

    /** Every bent tree with its trunk within {@code r} blocks, nearest first, and for each the best places on it. */
    static List<List<Crown>> near(ServerLevel level, BlockPos fire, int r) {
        List<List<Crown>> out = new ArrayList<>();
        Set<BlockPos> seen = new HashSet<>();
        for (int x = fire.getX() - r; x <= fire.getX() + r; x++) {
            for (int z = fire.getZ() - r; z <= fire.getZ() + r; z++) {
                if (Math.hypot(x - fire.getX(), z - fire.getZ()) > r || !Ground.loaded(level, x, z)) continue;
                BlockPos p = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1, z);
                if (Math.abs(p.getY() - fire.getY()) > 24 || seen.contains(p) || !level.getBlockState(p).is(BlockTags.LOGS)) continue;
                List<Crown> c = look(level, p, seen);
                if (!c.isEmpty() && Math.abs(c.getFirst().foot.getY() - fire.getY()) <= 6 && flat(c.getFirst().foot, fire) >= 4) out.add(c);
            }
        }
        out.sort(Comparator.comparingDouble(c -> flat(c.getFirst().foot, fire)));
        return out;
    }

    private static double flat(BlockPos a, BlockPos b) {
        return Math.hypot(a.getX() - b.getX(), a.getZ() - b.getZ());
    }

    /** The places for a house on the tree this log is part of. {@code seen} gets all its logs. */
    private static List<Crown> look(ServerLevel level, BlockPos from, Set<BlockPos> seen) {
        Block wood = level.getBlockState(from).getBlock();
        List<BlockPos> logs = new ArrayList<>();
        ArrayDeque<BlockPos> next = new ArrayDeque<>(List.of(from));
        Set<BlockPos> tree = new HashSet<>(next);
        boolean whole = true;
        while (!next.isEmpty() && logs.size() <= LOGS) {
            BlockPos p = next.poll();
            logs.add(p);
            for (BlockPos q : BlockPos.betweenClosed(p.offset(-1, -1, -1), p.offset(1, 1, 1))) {
                if (tree.contains(q) || !Ground.loaded(level, q.getX(), q.getZ()) || !level.getBlockState(q).is(wood)) continue;
                if (flat(q, from) > REACH) {
                    whole = false;
                    continue;
                }
                BlockPos in = q.immutable();
                tree.add(in);
                next.add(in);
            }
        }
        seen.addAll(tree);
        if (!whole || logs.size() > LOGS) return List.of();
        BlockPos foot = null;
        for (BlockPos p : logs) {
            BlockState under = level.getBlockState(p.below());
            boolean roots = under.is(Blocks.MANGROVE_ROOTS) || under.is(Blocks.MUDDY_MANGROVE_ROOTS);
            if (!roots && !Trees.soil(under)) continue;
            if (foot != null) return List.of(); // two trees, or a thick trunk
            foot = p;
        }
        if (foot == null) return List.of();
        // One that grew straight up from the soil is for the others.
        BlockPos high = logs.stream().max(Comparator.comparingInt(BlockPos::getY)).orElseThrow();
        if (Trees.soil(level.getBlockState(foot.below())) && tree.contains(foot.atY(high.getY()))) return List.of();
        List<Crown> out = new ArrayList<>();
        Set<BlockPos> tried = new HashSet<>();
        for (BlockPos p : logs) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    BlockPos top = p.offset(dx, 0, dz);
                    while (Trees.leaf(level.getBlockState(top.above())) || tree.contains(top.above())) top = top.above();
                    if (tried.add(top) && (Trees.leaf(level.getBlockState(top)) || tree.contains(top))) out.add(new Crown(foot, top, wood));
                }
            }
        }
        out.removeIf(c -> under(level, c.top) < UNDER);
        // High, and where the leaves are thickest.
        out.sort(Comparator.comparingInt((Crown c) -> -c.top.getY()).thenComparingInt(c -> -under(level, c.top)));
        return out;
    }

    private static int under(ServerLevel level, BlockPos top) {
        int n = 0;
        for (BlockPos q : BlockPos.betweenClosed(top.offset(-1, 0, -1), top.offset(1, 0, 1))) {
            BlockState s = level.getBlockState(q);
            if (Trees.leaf(s) || s.is(BlockTags.LOGS)) n++;
        }
        return n;
    }

    /** A house on one of these crowns, or null if none has room. */
    static Site.Building find(ServerLevel level, Builder.Lot lot, BlockPos fire, List<List<Crown>> trees) {
        for (List<Crown> tree : trees) {
            for (Crown c : tree) {
                Site.Building b = fit(level, lot, fire, c);
                if (b != null) return b;
            }
        }
        return null;
    }

    private static Site.Building fit(ServerLevel level, Builder.Lot lot, BlockPos fire, Crown c) {
        int x = c.top.getX(), z = c.top.getZ();
        if (!lot.open(x - 1, z - 1, 3, 3)) return null;
        for (int k = 0; k < 4; k++) {
            int turns = Trees.facing(fire, c.top) + k & 3;
            // The string hangs in the middle of the front, so the ground there is what counts.
            int gx = x + (turns == 1 ? -1 : turns == 3 ? 1 : 0), gz = z + (turns == 0 ? 1 : turns == 2 ? -1 : 0);
            if (!Ground.loaded(level, gx, gz)) continue;
            int ground = Ground.top(level, gx, gz), up = c.top.getY() + 1 - ground;
            if (ground == Ground.NONE || up < LOWEST || up > HIGHEST) continue;
            Site.Building b = new Site.Building(new TreeHome(TreeHome.Kind.CROWN, up, 1, BuiltInRegistries.BLOCK.getKey(c.wood).toString()).plan(), new BlockPos(x - 1, ground, z - 1), turns, 0);
            int dx = (int) Math.floor(b.doorX()), dz = (int) Math.floor(b.doorZ());
            if (Ground.loaded(level, dx, dz) && Ground.top(level, dx, dz) == ground && Ground.clear(level, dx, ground, dz, 1) && Trees.room(level, b) && wild(level, c.top)) return b;
        }
        return null;
    }

    /** Whether nobody has built anything on or right beside this crown. */
    private static boolean wild(ServerLevel level, BlockPos top) {
        for (BlockPos q : BlockPos.betweenClosed(top.offset(-3, -3, -3), top.offset(3, 4, 3))) {
            BlockState s = level.getBlockState(q);
            if (Placed.is(level, q) || !Trees.grown(s) && !s.is(Blocks.MANGROVE_ROOTS)) return false;
        }
        return true;
    }

    /** Whether enough of the crown is left to walk on. */
    static boolean stands(ServerLevel level, Site.Building b) {
        return under(level, b.corner.offset(1, TreeHome.of(b.plan).level() - 1, 1)) >= UNDER - 2;
    }
}

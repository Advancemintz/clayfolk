package dev.clayfolk.city;

import dev.clayfolk.mini.MiniBlockEntity;
import dev.clayfolk.mini.MiniContent;
import dev.clayfolk.mini.Piece;
import dev.clayfolk.mini.PieceGrid;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Finds trees fit to live in. Only trees that grew: a trunk on soil under
 * leaves nobody placed, with nothing built on or against it.
 */
final class Trees {
    private static final int HIGHEST_HOUSE = 6, HIGHEST_DECK = 14;

    /** A trunk. {@code pos} is its lowest block, furthest back and left if it is two wide. */
    record Tree(BlockPos pos, int wide, int height, Block wood, int leaves, int top) {}

    private Trees() {}

    static boolean leaf(BlockState s) {
        return s.getBlock() instanceof LeavesBlock && !s.getValue(LeavesBlock.PERSISTENT);
    }

    private static boolean log(BlockState s) {
        return s.is(BlockTags.LOGS) && s.hasProperty(RotatedPillarBlock.AXIS) && s.getValue(RotatedPillarBlock.AXIS) == Direction.Axis.Y;
    }

    /**
     * How likely a new home near a fire is to go into a tree, in percent, by how
     * many trees are around it that could take one or already have.
     */
    static int chance(int trees) {
        return trees >= 15 ? 85 : trees >= 8 ? 65 : trees >= 4 ? 30 : trees > 0 ? 8 : 0;
    }

    /**
     * What the city builds in a tree near a fire instead of {@code plan}, or null
     * for something on the ground. {@code roll} is from 0 to 99.
     */
    static Site.Building instead(ServerLevel level, Site site, BlockPos fire, double to, String plan, int roll) {
        if (!plan.equals("hut") && !plan.equals("tower") || roll >= chance(Integer.MAX_VALUE)) return null;
        int here = 0, all = 0;
        for (Site.Building b : site.buildings) {
            if (!TreeHome.is(b.plan)) continue;
            all++;
            if (site.fire(b.doorX(), b.doorZ()).equals(fire)) here++;
        }
        List<Tree> trees = near(level, fire, (int) to);
        List<List<Crowns.Crown>> bent = Crowns.near(level, fire, (int) to);
        // A bent tree with a straight foot is in both.
        long more = bent.stream().filter(c -> trees.stream().noneMatch(t -> t.pos.equals(c.getFirst().foot()))).count();
        if (trees.isEmpty() && bent.isEmpty() || roll >= chance(trees.size() + (int) more + here)) return null;
        List<TreeHome.Kind> kinds = new ArrayList<>();
        if (plan.equals("tower")) {
            kinds.add(TreeHome.Kind.LOOKOUT);
        } else {
            TreeHome.Kind[] homes = {TreeHome.Kind.HOLLOW, TreeHome.Kind.STAIRS, TreeHome.Kind.STRING, TreeHome.Kind.LADDER};
            for (int i = 0; i < homes.length; i++) kinds.add(homes[Math.floorMod(all + site.city + i, homes.length)]);
        }
        // They like crowns best, as there are few to be had in most places.
        if (plan.equals("hut") && !bent.isEmpty()) {
            Site.Building b = Crowns.find(level, new Builder.Lot(level, site, fire, true), fire, bent);
            if (b != null) return b;
        }
        return find(level, site, fire, trees, kinds);
    }

    /** The first kind there is a tree for, in the first of {@code trees} that will do. The area must be loaded. */
    static Site.Building find(ServerLevel level, Site site, BlockPos fire, List<Tree> trees, List<TreeHome.Kind> kinds) {
        kinds = kinds.stream().filter(k -> k != TreeHome.Kind.CROWN).toList();
        if (trees.isEmpty()) return null;
        Builder.Lot lot = new Builder.Lot(level, site, fire, true);
        for (TreeHome.Kind kind : kinds) {
            for (Tree t : trees) {
                Site.Building b = fit(level, lot, fire, t, kind);
                if (b != null) return b;
            }
        }
        return null;
    }

    /** Every tree with its trunk within {@code r} blocks, nearest first. */
    static List<Tree> near(ServerLevel level, BlockPos fire, int r) {
        List<Tree> out = new ArrayList<>();
        for (int x = fire.getX() - r; x <= fire.getX() + r; x++) {
            for (int z = fire.getZ() - r; z <= fire.getZ() + r; z++) {
                double d = Math.hypot(x - fire.getX(), z - fire.getZ());
                if (d > r || d < 4 || !Ground.loaded(level, x, z)) continue;
                // Most places have no trunk, and that is quick to see.
                if (!level.getBlockState(new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1, z)).is(BlockTags.LOGS)) continue;
                int y = Ground.top(level, x, z);
                if (y == Ground.NONE || Math.abs(y - fire.getY()) > 6) continue;
                Tree t = look(level, new BlockPos(x, y, z));
                if (t != null) out.add(t);
            }
        }
        out.sort(Comparator.comparingDouble(t -> t.pos.distSqr(fire)));
        return out;
    }

    /** The tree that has its trunk here, or null. */
    static Tree look(ServerLevel level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        if (!log(s) || !soil(level.getBlockState(p.below()))) return null;
        Block wood = s.getBlock();
        if (level.getBlockState(p.west()).is(wood) || level.getBlockState(p.north()).is(wood)) return null;
        boolean e = level.getBlockState(p.east()).is(wood), so = level.getBlockState(p.south()).is(wood), se = level.getBlockState(p.east().south()).is(wood);
        if (e != so || so != se) return null;
        int wide = e ? 2 : 1, h = 1;
        while (h < 32 && trunk(level, p.above(h), wide, wood)) h++;
        // Leaves around it, from the ground up.
        int first = -1, count = 0;
        for (int y = 1; y <= h + 1; y++) {
            int ring = 0;
            for (BlockPos q : BlockPos.betweenClosed(p.offset(-1, y, -1), p.offset(wide, y, wide))) if (leaf(level.getBlockState(q))) ring++;
            if (first < 0 && ring >= 4) first = y;
            count += ring;
        }
        if (h < 3 || first < 0 || count < 9) return null;
        int top = h;
        while (top < h + 6 && leaf(level.getBlockState(p.above(top)))) top++;
        // Someone's own tree house, a swing, a bee nest: not theirs to change.
        for (BlockPos q : BlockPos.betweenClosed(p.offset(-2, 1, -2), p.offset(wide + 1, top + 2, wide + 1))) if (!grown(level.getBlockState(q))) return null;
        return new Tree(p, wide, h, wood, first, top);
    }

    private static boolean trunk(ServerLevel level, BlockPos p, int wide, Block wood) {
        for (int x = 0; x < wide; x++) for (int z = 0; z < wide; z++) if (!level.getBlockState(p.offset(x, 0, z)).is(wood)) return false;
        return true;
    }

    static boolean soil(BlockState s) {
        return s.is(BlockTags.SUBSTRATE_OVERWORLD) || s.is(BlockTags.DIRT) || s.is(BlockTags.MUD);
    }

    /** Whether it could have been there before anybody came. */
    static boolean grown(BlockState s) {
        return s.isAir() || s.canBeReplaced() || leaf(s) || s.is(BlockTags.LOGS) || soil(s) || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.SAND)
                || s.getCollisionShape(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty() && !s.hasBlockEntity() && s.getFluidState().isEmpty();
    }

    /** This kind of home in this tree, with the way up towards the fire if possible. Null if it does not fit. */
    private static Site.Building fit(ServerLevel level, Builder.Lot lot, BlockPos fire, Tree t, TreeHome.Kind kind) {
        int at = switch (kind) {
            case HOLLOW -> 0;
            case LOOKOUT -> t.top;
            default -> Math.clamp(t.leaves, 2, HIGHEST_HOUSE);
        };
        // Enough of the trunk has to be left for the leaves to live.
        if (kind == TreeHome.Kind.HOLLOW ? t.height < 4 : kind == TreeHome.Kind.LOOKOUT ? at > HIGHEST_DECK || at < 4 : at >= t.height) return null;
        if (kind == TreeHome.Kind.LOOKOUT) {
            int under = 0;
            for (BlockPos q : BlockPos.betweenClosed(t.pos.offset(-1, at - 1, -1), t.pos.offset(t.wide, at - 1, t.wide))) if (leaf(level.getBlockState(q))) under++;
            if (under < 5) return null; // a pointed top
        }
        BlockPos corner = t.pos.offset(-1, 0, -1);
        int n = t.wide + 2;
        if (!lot.open(corner.getX(), corner.getZ(), n, n)) return null;
        String plan = new TreeHome(kind, at, t.wide, BuiltInRegistries.BLOCK.getKey(t.wood).toString()).plan();
        int facing = facing(fire, t.pos);
        for (int k = 0; k < 4; k++) {
            Site.Building b = new Site.Building(plan, corner, facing + k & 3, 0);
            int x = (int) Math.floor(b.doorX()), z = (int) Math.floor(b.doorZ());
            if (Ground.loaded(level, x, z) && Ground.top(level, x, z) == corner.getY() && Ground.clear(level, x, corner.getY(), z, 1) && room(level, b)) return b;
        }
        return null;
    }

    /** Towards the fire, turned as other buildings are: 0 faces south, 1 west, 2 north, 3 east. */
    static int facing(BlockPos fire, BlockPos from) {
        double dx = fire.getX() - from.getX(), dz = fire.getZ() - from.getZ();
        return Math.abs(dx) > Math.abs(dz) ? dx < 0 ? 1 : 3 : dz < 0 ? 2 : 0;
    }

    /** The blocks of a plan. */
    private static Set<BlockPos> blocks(Site.Building b) {
        Set<BlockPos> out = new LinkedHashSet<>();
        for (Blueprint.Part p : b.blueprint().parts()) out.add(Builder.cell(b, b.blueprint().turned(p, b.turns)).block());
        return out;
    }

    static boolean room(ServerLevel level, Site.Building b) {
        TreeHome home = TreeHome.of(b.plan);
        for (BlockPos p : blocks(b)) {
            BlockState s = level.getBlockState(p);
            boolean carve = home.kind() == TreeHome.Kind.HOLLOW && home.inTrunk(p.getX() - b.corner.getX(), p.getZ() - b.corner.getZ());
            if (carve ? !log(s) || !s.is(home.trunk()) : Road.is(s) || !leaf(s) && !Builder.free(level, p)) return false;
        }
        return true;
    }

    /** Makes room: leaves are cut where the house goes and in front of it, and the trunk is hollowed out. */
    static void clear(ServerLevel level, Site.Building b) {
        TreeHome home = TreeHome.of(b.plan);
        Map<BlockPos, List<Blueprint.Part>> carve = new HashMap<>();
        Set<BlockPos> cut = new HashSet<>();
        for (Blueprint.Part p : b.blueprint().parts()) {
            Blueprint.Part q = b.blueprint().turned(p, b.turns);
            BlockPos at = Builder.cell(b, q).block();
            if (p.kind() == 't' || p.kind() == 'g') carve.computeIfAbsent(at, k -> new ArrayList<>()).add(q);
            cut.add(at);
        }
        if (!home.kind().above()) {
            // A gap in the leaves, for the way in and to look out of.
            int n = home.wide() + 2, high = Math.max(1, home.level());
            for (int y = 0; y <= high; y++) {
                for (int i = 0; i < n; i++) {
                    cut.add(b.corner.offset(switch (b.turns & 3) {
                        case 0 -> new BlockPos(i, y, n);
                        case 1 -> new BlockPos(-1, y, i);
                        case 2 -> new BlockPos(i, y, -1);
                        default -> new BlockPos(n, y, i);
                    }));
                }
            }
        }
        for (BlockPos p : cut) if (leaf(level.getBlockState(p))) level.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        if (home.kind() != TreeHome.Kind.HOLLOW) return;
        carve.forEach((at, parts) -> {
            if (!level.getBlockState(at).is(home.trunk())) return;
            Piece[] left = new Piece[PieceGrid.CELLS];
            for (Blueprint.Part p : parts) {
                left[PieceGrid.index(p.x() & 3, p.y() & 3, p.z() & 3)] = new Piece(p.kind() == 't' ? home.trunk() : Faction.RED.material('g'), dev.clayfolk.mini.Shape.CUBE);
            }
            level.setBlock(at, MiniContent.MINI_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
            if (level.getBlockEntity(at) instanceof MiniBlockEntity m) m.setGrid(PieceGrid.of(left));
        });
    }
}

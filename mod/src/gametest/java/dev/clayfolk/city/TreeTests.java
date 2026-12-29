package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.mini.MiniBlockEntity;
import dev.clayfolk.mini.MiniContent;
import dev.clayfolk.mini.PieceGrid;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Homes in and on trees. */
public final class TreeTests {
    /** The same one every time. One wood of mangroves in a hundred has no room for a home. */
    static void grow(ServerLevel level, String tree, BlockPos at) {
        level.getRandom().setSeed(at.asLong());
        level.getServer().getCommands().performPrefixedCommand(level.getServer().createCommandSourceStack().withSuppressedOutput(),
                "place feature minecraft:" + tree + " " + at.getX() + " " + at.getY() + " " + at.getZ());
    }

    static Map<BlockPos, BlockState> all(ServerLevel level, BlockPos at, int r) {
        Map<BlockPos, BlockState> out = new HashMap<>();
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-r, -2, -r), at.offset(r, 30, r))) {
            BlockState s = level.getBlockState(p);
            if (!s.isAir()) out.put(p.immutable(), s);
        }
        return out;
    }

    static boolean piece(ServerLevel level, Vec3 v) {
        BlockPos p = BlockPos.containing(v);
        if (!(level.getBlockEntity(p) instanceof MiniBlockEntity m)) return false;
        double y = (v.y - p.getY()) * 4;
        var piece = m.grid().get((int) ((v.x - p.getX()) * 4), (int) y, (int) ((v.z - p.getZ()) * 4));
        double x = (v.x - p.getX()) * 4 % 1, z = (v.z - p.getZ()) * 4 % 1;
        return piece != null && piece.shape().boxes.stream().anyMatch(b -> x >= b.x0() && x <= b.x1() && y % 1 >= b.y0() && y % 1 <= b.y1() && z >= b.z0() && z <= b.z1());
    }

    /** Whether every piece of a building is up. */
    static int missing(ServerLevel level, Site.Building b) {
        int n = 0;
        for (Blueprint.Part p : b.blueprint().parts()) {
            var c = Builder.cell(b, b.blueprint().turned(p, b.turns));
            if (!(level.getBlockEntity(c.block()) instanceof MiniBlockEntity m) || m.grid().get(c.x(), c.y(), c.z()) == null) n++;
        }
        return n;
    }

    @GameTest(maxTicks = 100)
    public void everyKindOfHomeFitsATree(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        Set<TreeHome.Kind> ever = new HashSet<>();
        String[] trees = {"oak", "birch", "spruce", "dark_oak", "mega_spruce", "acacia", "cherry", "azalea_tree", "mangrove", "mangrove", "mangrove"};
        int mangroves = 0;
        for (int i = 0; i < trees.length; i++) {
            BlockPos at = WallTests.country(test, 9000 + i * 200, 9000, 40);
            for (int k = 0; k < 9; k++) if (k != 4) grow(level, trees[i], at.offset((k % 3 - 1) * 13, 0, (k / 3 - 1) * 13));
            Map<BlockPos, BlockState> before = all(level, at, 30);
            Site s = WallTests.site(at);
            Set<TreeHome.Kind> built = new HashSet<>();
            for (TreeHome.Kind kind : TreeHome.Kind.values()) if (Builder.nest(level, s, kind)) built.add(kind);
            Clayfolk.LOG.info("Homes in {}: {} of {} trees: {}", trees[i], s.buildings.size(), Trees.near(level, at, 22).size(), s.buildings.stream().map(b -> b.plan).toList());
            // Every tree grows its own way, and big ones have branches in the way.
            // A mangrove grove takes one home at most, and some take none.
            if (trees[i].equals("mangrove")) mangroves += built.size();
            else test.assertTrue(built.size() >= (trees[i].equals("oak") || trees[i].equals("birch") ? 4 : 1), trees[i] + " only took " + built);
            if (!built.isEmpty()) test.assertTrue(i < 5 == !built.contains(TreeHome.Kind.CROWN), trees[i] + " took " + built);
            ever.addAll(built);
            for (Site.Building b : s.buildings) {
                TreeHome home = TreeHome.of(b.plan);
                test.assertTrue(b.finished() && missing(level, b) == 0, missing(level, b) + " pieces missing from " + b.plan);
                // Nobody walks through anything on the way in.
                Scene.Door door = b.door();
                Vec3 from = door.at();
                for (Vec3 to : door.way()) {
                    for (double f = 0; f <= 1; f += 0.02) {
                        Vec3 v = from.lerp(to, f);
                        for (double up : new double[] {0.13, 0.4}) test.assertTrue(!piece(level, v.add(0, up, 0)), b.plan + " turned " + b.turns + " is blocked at " + v.subtract(Vec3.atLowerCornerOf(b.corner)).scale(4));
                    }
                    from = to;
                }
                test.assertTrue(home.kind() == TreeHome.Kind.HOLLOW || from.y - at.getY() >= 1.9, "hardly up in the tree");
            }
            // Only leaves are gone, and trunks where they were carved.
            for (var e : before.entrySet()) {
                BlockState now = level.getBlockState(e.getKey());
                if (now.getBlock() == e.getValue().getBlock() || Trees.leaf(e.getValue()) || (!now.isAir() || e.getValue().is(Blocks.VINE)) && e.getValue().canBeReplaced()) continue; // vines fall with the leaves they hang on
                if (now.isAir() && e.getValue().is(Blocks.MANGROVE_PROPAGULE) && e.getValue().getValue(net.minecraft.world.level.block.MangrovePropaguleBlock.HANGING)) continue; // and so do these
                boolean carved = s.buildings.stream().anyMatch(b -> b.plan.startsWith("tree/hollow") && b.corner.getY() + 2 > e.getKey().getY() && b.corner.closerThan(e.getKey(), 5));
                test.assertTrue(carved && now.is(MiniContent.MINI_BLOCK), e + " became " + now);
            }
        }
        test.assertTrue(mangroves > 0, "no mangrove took a home");
        test.assertTrue(ever.size() == TreeHome.Kind.values().length, "no tree ever took more than " + ever);
        test.succeed();
    }

    /**
     * A savanna had hardly any homes in trees, and a mangrove swamp none. No two mangroves grow alike: twelve of them
     * have room for anything from none to ten homes, so this looks at several groves, one after the other on the same land.
     */
    @GameTest(maxTicks = 100)
    public void campsLiveInBentTrees(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        String[] trees = {"acacia", "cherry", "mangrove"};
        int groves = 5;
        for (int i = 0; i < trees.length; i++) {
            BlockPos at = WallTests.country(test, 9000 + i * 200, 9200, 40);
            Map<BlockPos, BlockState> bare = new HashMap<>();
            for (BlockPos p : BlockPos.betweenClosed(at.offset(-34, -8, -34), at.offset(34, 34, 34))) bare.put(p.immutable(), level.getBlockState(p));
            List<Integer> crowns = new java.util.ArrayList<>();
            for (int grove = 0; grove < groves; grove++) {
                bare.forEach((p, was) -> {
                    if (level.getBlockState(p) != was) level.setBlock(p, was, Block.UPDATE_CLIENTS);
                });
                for (int k = 0; k < 12; k++) grow(level, trees[i], at.offset((int) (Math.cos(k * Math.PI / 6) * (10 + k % 2 * 8)), 0, (int) (Math.sin(k * Math.PI / 6) * (10 + k % 2 * 8))));
                Site s = WallTests.site(at);
                Site.Building home = null;
                int here = 0;
                for (int n = 0; n < 12; n++) {
                    Site.Building b = Trees.instead(level, s, at, 22, "hut", 0);
                    if (b == null) break;
                    s.buildings.add(b);
                    Builder.raise(level, s, b, b.blueprint().parts().size(), false, Long.MAX_VALUE);
                    test.assertTrue(missing(level, b) == 0, missing(level, b) + " pieces missing from " + b.plan);
                    if (TreeHome.of(b.plan).kind() != TreeHome.Kind.CROWN) continue;
                    here++;
                    if (home == null) home = b;
                    test.assertTrue(Crowns.stands(level, b), b.plan + " floats");
                }
                crowns.add(here);
                if (home != null) {
                    // Somebody fells it, and it is no place for a bridge any more.
                    int up = TreeHome.of(home.plan).level();
                    for (BlockPos q : BlockPos.betweenClosed(home.corner.offset(0, up - 1, 0), home.corner.offset(2, up - 1, 2))) level.setBlock(q, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                    test.assertTrue(!Crowns.stands(level, home), "it still counts as standing");
                }
            }
            double[] took = new double[9];
            for (int n = 0; n < took.length; n++) {
                long from = System.nanoTime();
                Crowns.near(level, at, 22);
                took[n] = (System.nanoTime() - from) / 1e6;
            }
            java.util.Arrays.sort(took);
            Clayfolk.LOG.info("Finding crowns of {} takes {} ms", trees[i], took[4]);
            Clayfolk.LOG.info("Homes on crowns of {}: {}", trees[i], crowns);
            test.assertTrue(crowns.stream().mapToInt(n -> n).sum() >= 2 * groves, "only " + crowns + " on crowns of " + trees[i]);
        }
        test.succeed();
    }

    /** With planks on the leaves it is somebody's own. */
    @GameTest(maxTicks = 100)
    public void playersBentTreesAreLeftAlone(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, 9600, 9200, 40);
        for (int k = 0; k < 6; k++) {
            BlockPos p = at.offset(k % 3 * 14 - 14, 0, k / 3 * 24 - 12);
            grow(level, "acacia", p);
            // Something on every bit of the crown.
            for (var e : all(level, p, 9).entrySet()) {
                if (!Trees.leaf(e.getValue()) || !level.getBlockState(e.getKey().above()).isAir()) continue;
                level.setBlockAndUpdate(e.getKey().above(), Blocks.OAK_PLANKS.defaultBlockState());
            }
        }
        Map<BlockPos, BlockState> before = all(level, at, 34);
        Site s = WallTests.site(at);
        test.assertTrue(!Builder.nest(level, s, TreeHome.Kind.CROWN), "made " + s.buildings);
        test.assertTrue(all(level, at, 34).equals(before), "something changed");
        test.succeed();
    }

    @GameTest(maxTicks = 100)
    public void playersTreesAreLeftAlone(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, 9000, 9400, 40);
        // One tree each with a plank floor, a chest, and leaves a player placed. Then a bare pillar and a log cabin.
        for (int k = 0; k < 3; k++) grow(level, "oak", at.offset(10, 0, k * 12 - 12));
        level.setBlockAndUpdate(at.offset(11, 2, -12), Blocks.OAK_PLANKS.defaultBlockState());
        level.setBlockAndUpdate(at.offset(9, 1, 0), Blocks.CHEST.defaultBlockState());
        for (BlockPos p : BlockPos.betweenClosed(at.offset(8, 1, 10), at.offset(12, 9, 14))) {
            BlockState leaf = level.getBlockState(p);
            if (Trees.leaf(leaf)) level.setBlock(p, leaf.setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true), Block.UPDATE_ALL);
        }
        WallTests.fill(level, at.offset(-10, 0, 0), 1, 6, 1, Blocks.OAK_LOG);
        WallTests.fill(level, at.offset(-12, 0, 8), 4, 3, 4, Blocks.OAK_LOG);
        Map<BlockPos, BlockState> before = all(level, at, 30);
        Site s = WallTests.site(at);
        for (TreeHome.Kind kind : TreeHome.Kind.values()) test.assertTrue(!Builder.nest(level, s, kind), "made " + s.buildings);
        test.assertTrue(all(level, at, 30).equals(before), "something changed");
        test.succeed();
    }

    @GameTest(maxTicks = 100)
    public void citiesMoveIntoTheirTrees(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, 9300, 9400, 48);
        for (int k = 0; k < 12; k++) grow(level, k % 3 == 0 ? "birch" : "oak", at.offset((int) (Math.cos(k * Math.PI / 6) * (10 + k % 2 * 7)), 0, (int) (Math.sin(k * Math.PI / 6) * (10 + k % 2 * 7))));
        Site s = WallTests.site(at);
        CoreView.City city = new CoreView.City(-7, 1, 0, 0, 1, 0, false, 60, 0, 3500, 0, 3500, 0, 0, true, null, false, List.of(), List.of(), List.of(),
                new CoreView.Wall(0, 0, 0, 0, 0, 0), new CoreView.Status(80, 100, 100, 100, 50, 100, "grow"), Map.of(), CoreView.Gems.NONE, List.of(), null);
        double slowest = WallTests.build(test, () -> Builder.work(level, s, city, Long.MAX_VALUE), () -> s.piecesUp() >= city.shown());
        long nests = s.buildings.stream().filter(b -> TreeHome.is(b.plan)).count();
        Clayfolk.LOG.info("A village among trees: {} homes in trees of {} buildings, slowest turn {} ms", nests, s.buildings.size(), slowest);
        test.assertTrue(nests >= 1 && nests < s.buildings.size(), nests + " of " + s.buildings.size() + " in trees");

        double[] took = new double[9];
        for (int i = 0; i < took.length; i++) {
            long t = System.nanoTime();
            Trees.find(level, s, at, Trees.near(level, at, 22), List.of(TreeHome.Kind.values()));
            took[i] = (System.nanoTime() - t) / 1e6;
        }
        java.util.Arrays.sort(took);
        Clayfolk.LOG.info("A village among trees: looking for one more tree takes {} ms, {} at most", took[4], took[8]);

        if (s.buildings.stream().noneMatch(x -> x.plan.startsWith("tree/hollow") && x.finished())) test.assertTrue(Builder.nest(level, s, TreeHome.Kind.HOLLOW), "no tree left to hollow out");

        // Saved whole, mended when smashed, and the tree outlives the city.
        var json = Site.CODEC.encodeStart(com.mojang.serialization.JsonOps.INSTANCE, s).getOrThrow();
        Site again = Site.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, json).getOrThrow();
        Site.Building b = again.buildings.stream().filter(x -> x.plan.startsWith("tree/hollow") && x.finished()).findFirst().orElseThrow();
        BlockPos trunk = b.corner.offset(1, 0, 1);
        PieceGrid was = ((MiniBlockEntity) level.getBlockEntity(trunk)).grid();
        level.removeBlock(trunk, false);
        test.assertTrue(Repair.broken(level, again, trunk) > 0, "nobody noticed");
        for (int i = 0; i < 4000; i++) Repair.work(level, again, 0, i);
        test.assertTrue(level.getBlockEntity(trunk) instanceof MiniBlockEntity m && m.grid().equals(was), "the trunk was not mended");
        Builder.decay(level, again);
        test.assertTrue(level.getBlockEntity(trunk) instanceof MiniBlockEntity m && m.grid().pieces().stream().filter(p -> p.material() == TreeHome.of(b.plan).trunk()).count() >= 40, "the trunk fell apart");
        test.succeed();
    }

    /** Every plan there can be, without a tree: nothing is in the way of those going in, and they never leave the plot by much. */
    @GameTest
    public void everyPlanHasAClearWayIn(GameTestHelper test) {
        for (TreeHome.Kind kind : TreeHome.Kind.values()) {
            for (int wide = 1; wide <= 2; wide++) {
                for (int up = 2; up <= 14; up++) {
                    if (kind == TreeHome.Kind.HOLLOW ? up > 2 : !kind.above() && up > 6) continue;
                    String plan = new TreeHome(kind, kind == TreeHome.Kind.HOLLOW ? 0 : up, wide, "minecraft:oak_log").plan();
                    Blueprint print = Blueprint.get(plan);
                    Map<BlockPos, Character> parts = new HashMap<>();
                    for (Blueprint.Part p : print.parts()) parts.put(new BlockPos(p.x(), p.y(), p.z()), p.kind());
                    int trunk = kind == TreeHome.Kind.HOLLOW || kind == TreeHome.Kind.CROWN ? 0 : 4 * wide;
                    Vec3 from = new Vec3(print.width() / 2.0, 0, print.depth() + 1.6);
                    test.assertTrue(print.way().size() <= 128, plan + " is too long to send");
                    for (Vec3 to : print.way()) {
                        for (double f = 0; f <= 1; f += 0.01) {
                            Vec3 v = from.lerp(to, f);
                            for (double high : new double[] {0.5, 1.6}) {
                                Vec3 w = v.add(0, high, 0);
                                Character kindOf = parts.get(BlockPos.containing(w));
                                double x = Math.abs(w.x - Math.floor(w.x) - 0.5), z = Math.abs(w.z - Math.floor(w.z) - 0.5);
                                boolean thin = kindOf != null && (kindOf == 'p' || kindOf == 'q'), slab = kindOf != null && kindOf == 's';
                                boolean hit = kindOf != null && (thin ? x < 0.19 && z < 0.19 : !slab || w.y - Math.floor(w.y) < 0.5);
                                hit |= w.x > 4 && w.x < 4 + trunk && w.z > 4 && w.z < 4 + trunk;
                                test.assertTrue(!hit, plan + " is blocked at " + w + " by " + kindOf);
                            }
                        }
                        from = to;
                    }
                }
            }
        }
        test.succeed();
    }

    /** The more trees, the more likely, and there is no limit but the trees. */
    @GameTest(maxTicks = 100)
    public void forestCampsPreferTrees(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        test.assertTrue(Trees.chance(0) == 0 && Trees.chance(1) < 10 && Trees.chance(3) < 10 && Trees.chance(8) > 50 && Trees.chance(40) >= 80 && Trees.chance(400) < 100, "odd odds");
        BlockPos forest = WallTests.country(test, 9600, 9400, 48), field = WallTests.country(test, 9800, 9400, 48);
        for (int k = 0; k < 24; k++) {
            double r = k % 2 == 0 ? 11 : 19, a = k * Math.PI / 12;
            grow(level, "birch", forest.offset((int) Math.round(Math.cos(a) * r), 0, (int) Math.round(Math.sin(a) * r)));
        }
        grow(level, "birch", field.offset(10, 0, 0));
        Site woods = WallTests.site(forest), open = WallTests.site(field);
        int most = 0, trees = Trees.near(level, forest, 22).size();
        // Every roll that a forest camp wins and a camp with one tree loses.
        for (int i = 0; i < 40; i++) {
            Site.Building b = Trees.instead(level, woods, forest, 22, "hut", 60);
            if (b == null) break;
            woods.buildings.add(b);
            Builder.raise(level, woods, b, b.blueprint().parts().size(), false, Long.MAX_VALUE);
            most++;
        }
        Clayfolk.LOG.info("A forest camp made {} homes among {} trees", most, trees);
        test.assertTrue(most > 6, "only " + most + " homes among " + trees + " trees");
        test.assertTrue(Trees.instead(level, open, field, 22, "hut", 60) == null, "one tree is no forest");
        test.assertTrue(Trees.instead(level, open, field, 22, "hut", 0) != null, "nobody ever took the only tree");
        test.assertTrue(Trees.instead(level, woods, forest, 22, "store", 0) == null, "a store in a tree");
        test.succeed();
    }

    /** Up at dusk, out of sight at night, down in the morning, and never a leap. */
    @GameTest
    public void peopleClimbHome(GameTestHelper test) {
        BlockPos fire = new BlockPos(100, 64, 100);
        int kinds = 0;
        for (TreeHome.Kind kind : TreeHome.Kind.values()) {
            Site.Building b = new Site.Building(new TreeHome(kind, kind == TreeHome.Kind.HOLLOW ? 0 : 5, 1, "minecraft:oak_log").plan(), fire.offset(8, 0, 2), 1, 0);
            Scene made = new Scene(1, 0, 2, fire, 0, 0, false, Vec3.ZERO, Vec3.ZERO, List.of(new Scene.Home(fire, Scene.Home.HERE, List.of(b.door()))), Map.of(), null, 0, 0, Around.NOTHING);
            FriendlyByteBuf buf = new FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
            made.write(buf);
            Scene scene = Scene.read(buf);
            int climbed = 0, watched = 0;
            for (int i = 0; i < 60; i++) {
                Soldier it = new Soldier(i, 1, Soldier.REST, 0, 0, 30_000 + i * 20, 90_000);
                boolean guard = it.hash(6) % 5 == 0;
                List<Scene.Pose> seen = new ArrayList<>();
                Scene.Pose last = scene.pose(it, it.since());
                boolean hid = false;
                for (long now = it.since(); now < 60_000; now++) {
                    Scene.Pose p = scene.pose(it, now);
                    boolean both = p.act() != Scene.Act.HIDDEN && last.act() != Scene.Act.HIDDEN;
                    double jump = Math.sqrt(Math.pow(p.x() - last.x(), 2) + Math.pow(p.y() - last.y(), 2) + Math.pow(p.z() - last.z(), 2));
                    if (both && !guard) test.assertTrue(jump < 0.5, kind + ": " + i + " leapt " + jump + " at " + now + " from " + last + " to " + p);
                    if (p.act() == Scene.Act.CLIMB) seen.add(p);
                    if (p.act() == Scene.Act.WATCH) watched++;
                    if (now % 24_000 == 18_000) {
                        test.assertTrue(guard == (p.act() != Scene.Act.HIDDEN), kind + ": " + i + " is " + p.act() + " at midnight");
                        hid = p.act() == Scene.Act.HIDDEN;
                    }
                    last = p;
                }
                if (!guard && hid && seen.size() > 10) climbed++;
            }
            test.assertTrue(climbed > 35 && (watched > 0) == (kind != TreeHome.Kind.HOLLOW), kind + ": " + climbed + " climbed, watched " + watched);
            kinds++;
        }
        test.assertTrue(kinds == TreeHome.Kind.values().length, "a kind was left out");
        test.succeed();
    }
}

package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.mini.MiniBlockEntity;
import dev.clayfolk.mini.MiniContent;
import dev.clayfolk.mini.Shape;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Bridges between tree homes. */
public final class BridgeTests {
    /** A trunk with a round crown, always the same. {@code high} is where the leaves begin. */
    static void tree(ServerLevel level, BlockPos at, int high) {
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-2, high, -2), at.offset(2, high + 2, 2))) level.setBlock(p, Blocks.OAK_LEAVES.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(at.below(), Blocks.DIRT.defaultBlockState(), Block.UPDATE_ALL);
        for (int y = 0; y < high + 2; y++) level.setBlock(at.above(y), Blocks.OAK_LOG.defaultBlockState(), Block.UPDATE_ALL);
    }

    /** Two homes, one in each tree. */
    private static Site two(GameTestHelper test, int x, int z, int dx, int dz, int high, int other) {
        ServerLevel level = test.getLevel();
        BlockPos fire = WallTests.country(test, x, z, 40);
        // On the far side of the fire, so that both decks look the same way.
        BlockPos a = fire.offset(-dx / 2, 0, 10 - dz / 2), b = a.offset(dx, 0, dz);
        tree(level, a, high);
        tree(level, b, other);
        Site s = WallTests.site(fire);
        test.assertTrue(Builder.nest(level, s, TreeHome.Kind.LADDER) && Builder.nest(level, s, TreeHome.Kind.LADDER), "no homes in " + Trees.near(level, fire, 22));
        return s;
    }

    private static Site.Building bridge(Site s) {
        return s.buildings.stream().filter(b -> Bridge.is(b.plan)).findFirst().orElse(null);
    }

    private static boolean piece(ServerLevel level, Vec3 v) {
        BlockPos p = BlockPos.containing(v);
        if (!(level.getBlockEntity(p) instanceof MiniBlockEntity m)) return !level.getBlockState(p).getCollisionShape(level, p).isEmpty();
        double x = (v.x - p.getX()) * 4, y = (v.y - p.getY()) * 4, z = (v.z - p.getZ()) * 4;
        var piece = m.grid().get((int) x, (int) y, (int) z);
        return piece != null && piece.shape().boxes.stream().anyMatch(b -> x % 1 >= b.x0() && x % 1 <= b.x1() && y % 1 >= b.y0() && y % 1 <= b.y1() && z % 1 >= b.z0() && z % 1 <= b.z1());
    }

    /** Short, long, slanting, and up or down: all can be walked over, and nothing but air, leaves and rails is changed. */
    @GameTest(maxTicks = 100)
    public void homesAreJoined(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        int[][] cases = {{6, 0, 4, 4}, {9, 0, 4, 4}, {12, 0, 5, 4}, {10, 3, 4, 4}, {10, 0, 5, 3}, {12, -2, 4, 5}};
        int ropes = 0;
        for (int i = 0; i < cases.length; i++) {
            int[] c = cases[i];
            Site s = two(test, 9000 + i * 100, 10_000, c[0], c[1], c[2], c[3]);
            String name = c[0] + " and " + c[1] + " apart";
            Map<BlockPos, BlockState> before = new HashMap<>();
            for (BlockPos p : BlockPos.betweenClosed(s.center.offset(-20, -2, -20), s.center.offset(20, 14, 20))) before.put(p.immutable(), level.getBlockState(p));
            test.assertTrue(Bridges.join(level, s), name + ": no bridge between " + s.buildings.stream().map(b -> b.plan + b.corner + b.turns).toList());
            Site.Building x = bridge(s);
            Bridge b = Bridge.of(x.plan);
            if (b.rope()) ropes++;
            Clayfolk.LOG.info("Bridge {}: {}", name, x.plan);
            test.assertTrue(b.plan().equals(x.plan) && x.finished() && Repair.gone(level, x) == 0, name + ": pieces missing");
            before.forEach((p, was) -> {
                BlockState now = level.getBlockState(p);
                test.assertTrue(now.equals(was) || was.isAir() || was.is(Blocks.OAK_LEAVES), name + ": " + was + " became " + now);
            });
            for (int k = 1; k < b.length(); k++) test.assertTrue(Math.abs(b.top(k) - b.top(k - 1)) <= 1 && Math.abs(b.across(k) - b.across(k - 1)) <= 1, name + ": a step too far at " + k);
            for (Site.Building home : s.buildings.subList(0, 2)) {
                test.assertTrue(Repair.gone(level, home) == 0, name + ": the opening counts as damage");
                List<Vec3> way = Bridges.door(s, home).visit();
                test.assertTrue(way.size() > 5, name + ": nobody can visit from " + home.plan);
                for (int k = 1; k < way.size(); k++) {
                    for (double f = 0; f <= 1; f += 0.05) {
                        Vec3 v = way.get(k - 1).lerp(way.get(k), f);
                        for (double up : new double[] {0.14, 0.4, 0.6}) test.assertTrue(!piece(level, v.add(0, up, 0)), name + ": blocked at " + v + " + " + up + ", stop " + k + " of " + way);
                        test.assertTrue(java.util.stream.DoubleStream.of(-0.12, -0.06, 0.06).anyMatch(down -> piece(level, v.add(0, down, 0))), name + ": nothing to stand on at " + v + ", stop " + k + " of " + way);
                    }
                }
            }
            test.assertTrue(Bridges.find(level, s) == null, name + ": they want a second one");
            // A mended rail does not shut it.
            var sill = Repair.cell(x, 0);
            Builder.remove(level, sill);
            Map<BlockPos, dev.clayfolk.mini.PieceGrid> changed = new HashMap<>();
            for (Site.Building home : s.buildings.subList(0, 2)) for (int k = 0; k < home.done; k++) if (Repair.cell(home, k).equals(sill)) Builder.set(level, s, home, k, changed, false);
            Builder.apply(level, changed);
            test.assertTrue(level.getBlockEntity(sill.block()) instanceof MiniBlockEntity m && m.grid().get(sill.x(), sill.y(), sill.z()).shape() == Shape.SLAB, name + ": the rail is back");
        }
        test.assertTrue(ropes > 1 && ropes < cases.length, ropes + " rope bridges");
        test.succeed();
    }

    /** One block of someone else's in the way, or right beside it, and they leave it be. */
    @GameTest(maxTicks = 100)
    public void playersBlocksAreLeftAlone(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        Block[] things = {Blocks.OAK_PLANKS, Blocks.COBBLESTONE, Blocks.GLASS, Blocks.OAK_LEAVES, Blocks.OAK_FENCE, MiniContent.MINI_BLOCK};
        for (int i = 0; i < things.length; i++) {
            Site s = two(test, 9000 + i * 100, 10_200, 9, 0, 4, 4);
            Site.Building would = Bridges.find(level, s);
            test.assertTrue(would != null, "no room without anything in the way");
            BlockState thing = things[i].defaultBlockState();
            if (i == 3) thing = thing.setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true);
            // A curtain between the trees, one block thick.
            BlockPos mid = new BlockPos(s.center.getX(), s.center.getY(), s.center.getZ() + 10);
            for (BlockPos p : BlockPos.betweenClosed(mid.offset(0, 2, -5), mid.offset(0, 6, 5))) level.setBlock(p, thing, Block.UPDATE_ALL);
            test.assertTrue(!Bridges.join(level, s) && bridge(s) == null, "a bridge through " + things[i]);
            for (BlockPos p : BlockPos.betweenClosed(mid.offset(0, 2, -5), mid.offset(0, 6, 5))) level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            if (i == 3) continue; // leaves beside it do no harm
            Vec3 half = Bridge.of(would.plan).way().get(8).scale(0.25).add(Vec3.atLowerCornerOf(would.corner));
            level.setBlock(BlockPos.containing(half).below(), thing, Block.UPDATE_ALL);
            Site.Building other = Bridges.find(level, s);
            test.assertTrue(other == null || other.blueprint().parts().stream().noneMatch(p -> Builder.cell(other, p).block().distManhattan(BlockPos.containing(half).below()) < 2), "a bridge touches " + things[i]);
        }
        // A felled tree holds nothing.
        Site s = two(test, 9700, 10_200, 9, 0, 4, 4);
        level.setBlock(s.buildings.getFirst().corner.offset(1, 1, 1), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        test.assertTrue(Bridges.find(level, s) == null, "a bridge to a home without a trunk");
        test.succeed();
    }

    /** Among trees that grew any way they liked, some homes can be joined, and no trunk is cut for it. */
    @GameTest(maxTicks = 100)
    public void forestHomesAreJoined(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        int homes = 0, joined = 0;
        for (int i = 0; i < 4; i++) {
            BlockPos fire = WallTests.country(test, 9000 + i * 150, 10_600, 48);
            for (int k = 0; k < 24; k++) {
                double r = k % 2 == 0 ? 11 : 19, a = k * Math.PI / 12 + i;
                TreeTests.grow(level, i % 2 == 0 ? "birch" : "oak", fire.offset((int) Math.round(Math.cos(a) * r), 0, (int) Math.round(Math.sin(a) * r)));
            }
            Site s = WallTests.site(fire);
            TreeHome.Kind[] kinds = {TreeHome.Kind.STAIRS, TreeHome.Kind.STRING, TreeHome.Kind.LADDER, TreeHome.Kind.LOOKOUT};
            for (int k = 0; k < 12; k++) if (Builder.nest(level, s, kinds[k % 4])) homes++;
            List<BlockPos> logs = new ArrayList<>();
            for (BlockPos p : BlockPos.betweenClosed(fire.offset(-24, 0, -24), fire.offset(24, 20, 24))) if (level.getBlockState(p).is(net.minecraft.tags.BlockTags.LOGS)) logs.add(p.immutable());
            long start = System.nanoTime();
            for (int k = 0; k < 12 && Bridges.join(level, s); k++) joined++;
            long all = System.nanoTime() - start, most = 0;
            // With nothing left to join, looking is all it does.
            for (long now = 0; now < 12_000; now++) {
                start = System.nanoTime();
                Bridges.work(level, s, now);
                most = Math.max(most, System.nanoTime() - start);
            }
            Clayfolk.LOG.info("Forest bridges: {} so far for {} homes, in {} ms, and at most {} ms for one look", joined, homes, all / 1_000_000, most / 1e6);
            for (BlockPos p : logs) test.assertTrue(level.getBlockState(p).is(net.minecraft.tags.BlockTags.LOGS), "a trunk is gone at " + p);
            for (Site.Building b : s.buildings) test.assertTrue(Repair.gone(level, b) == 0, "pieces missing from " + b.plan);
        }
        test.assertTrue(joined >= 4, "only " + joined + " bridges for " + homes + " homes");
        test.succeed();
    }

    /** It goes up by itself, costs nothing, and is mended for nothing. */
    @GameTest(maxTicks = 100)
    public void itGoesUpByItself(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        Site s = two(test, 9000, 10_400, 9, 0, 4, 4);
        int cost = s.piecesUp();
        for (long now = 0; now < 800; now++) Bridges.work(level, s, now);
        Site.Building x = bridge(s);
        test.assertTrue(x != null && x.done == 0, "nobody began a bridge");
        for (int i = 0; i < 400 && !x.finished(); i++) Builder.paint(level, s);
        test.assertTrue(x.finished() && s.piecesUp() == cost && s.unfinished() == null, "not done, or not free");
        for (int i = 5; i < 25; i++) Builder.remove(level, Repair.cell(x, i));
        int lost = 0;
        for (long now = 0; now < 400; now++) lost += Repair.work(level, s, 0, now);
        test.assertTrue(lost == 0 && x.gaps.isEmpty() && Repair.gone(level, x) == 0, "lost " + lost + ", " + x.gaps.size() + " gaps left");
        test.succeed();
    }

    /** People on the lookout go over and back by day, never leap, and are home by dusk. */
    @GameTest(maxTicks = 100)
    public void neighborsVisit(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        Site s = two(test, 9200, 10_400, 12, 0, 4, 5);
        test.assertTrue(Bridges.join(level, s), "no bridge");
        List<Scene.Door> doors = s.buildings.stream().filter(b -> TreeHome.is(b.plan)).map(b -> Bridges.door(s, b)).toList();
        Scene made = new Scene(1, 0, 2, s.center, 0, 0, false, Vec3.ZERO, Vec3.ZERO, List.of(new Scene.Home(s.center, Scene.Home.HERE, doors)), Map.of(), null, 0, 0, Around.NOTHING);
        FriendlyByteBuf buf = new FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        made.write(buf);
        Scene scene = Scene.read(buf);
        List<Integer> crossed = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            Soldier it = new Soldier(i, 1, Soldier.REST, 0, 0, 24_000 + i * 200, 90_000);
            if (it.hash(6) % 5 == 0) continue; // these watch the fire at night
            Scene.Pose last = scene.pose(it, it.since());
            int over = 0;
            for (long now = it.since(); now < 72_000; now++) {
                Scene.Pose p = scene.pose(it, now);
                double jump = new Vec3(p.x(), p.y(), p.z()).distanceTo(new Vec3(last.x(), last.y(), last.z()));
                boolean both = p.act() != Scene.Act.HIDDEN && last.act() != Scene.Act.HIDDEN;
                test.assertTrue(!both || jump < 0.5, i + " leapt " + jump + " at " + now + " from " + last + " to " + p);
                if (p.act() == Scene.Act.CROSS) {
                    over++;
                    test.assertTrue(now % 24_000 < 12_000 && p.y() > s.center.getY() + 2, i + " is on the bridge at " + now + ": " + p);
                }
                last = p;
            }
            if (over > 0) crossed.add(i);
        }
        test.assertTrue(crossed.size() > 5 && crossed.size() < 30, crossed + " went over");
        test.succeed();
    }
}

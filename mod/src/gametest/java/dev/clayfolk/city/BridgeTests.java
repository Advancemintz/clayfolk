package dev.clayfolk.city;

import com.mojang.serialization.JsonOps;
import dev.clayfolk.Clayfolk;
import dev.clayfolk.mini.MiniContent;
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

/** Bridges from one tree home to the next. */
public final class BridgeTests {
    private static final String OAK = "minecraft:oak_log";

    /** What a plan has where, in pieces. */
    private static Map<BlockPos, Blueprint.Part> parts(Blueprint print) {
        Map<BlockPos, Blueprint.Part> out = new HashMap<>();
        for (Blueprint.Part p : print.parts()) out.put(new BlockPos(p.x(), p.y(), p.z()), p);
        return out;
    }

    private static boolean hit(Map<BlockPos, Blueprint.Part> parts, Vec3 v) {
        Blueprint.Part p = parts.get(BlockPos.containing(v));
        double x = v.x - Math.floor(v.x), y = v.y - Math.floor(v.y), z = v.z - Math.floor(v.z);
        return p != null && p.shape().boxes.stream().anyMatch(b -> x >= b.x0() && x <= b.x1() && y >= b.y0() && y <= b.y1() && z >= b.z0() && z <= b.z1());
    }

    /** Every gap there can be in every rail: people can walk out of it, and still get in as before. */
    @GameTest
    public void everyRailCanBeOpened(GameTestHelper test) {
        int gaps = 0;
        for (TreeHome.Kind kind : TreeHome.Kind.values()) {
            if (kind == TreeHome.Kind.HOLLOW) continue;
            for (int wide = 1; wide <= 2; wide++) {
                for (int up = 2; up <= (kind == TreeHome.Kind.LOOKOUT ? 14 : 6); up += 2) {
                    TreeHome shut = new TreeHome(kind, up, wide, OAK);
                    test.assertTrue(TreeHome.of(shut.plan()).equals(shut), shut.plan() + " is read as something else");
                    for (TreeHome.Side side : TreeHome.Side.values()) {
                        test.assertTrue(shut.places(side).size() >= 4, "hardly anywhere to open " + side);
                        for (int at : shut.places(side)) {
                            TreeHome home = shut.open(side, at);
                            test.assertTrue(TreeHome.of(home.plan()).equals(home) && home.gate(side) == at, home.plan() + " is read as something else");
                            Blueprint print = Blueprint.get(home.plan());
                            Map<BlockPos, Blueprint.Part> parts = parts(print);
                            test.assertTrue(print.way().equals(Blueprint.get(shut.plan()).way()), "another way in");
                            List<Vec3> way = home.way(side, at);
                            for (int i = 1; i < way.size(); i++) {
                                for (double f = 0; f <= 1; f += 0.02) {
                                    Vec3 v = way.get(i - 1).lerp(way.get(i), f);
                                    double trunk = 4 + 4 * wide;
                                    test.assertTrue(!(v.x > 4 && v.x < trunk && v.z > 4 && v.z < trunk), home.plan() + " leads through the trunk at " + v);
                                    for (double high : new double[] {0.5, 1.6}) test.assertTrue(!hit(parts, v.add(0, high, 0)), home.plan() + " is blocked at " + v);
                                }
                            }
                            // One rail post fewer on each side of the gap would let people fall.
                            Vec3 out = home.gate(side, at, 0.5), along = side == TreeHome.Side.FRONT ? new Vec3(1, 0, 0) : new Vec3(0, 0, 1);
                            for (double off : new double[] {-1.5, 1.5}) test.assertTrue(hit(parts, out.add(along.scale(off)).add(0, 0.5, 0)), "no post beside the gap in " + home.plan());
                            gaps++;
                        }
                    }
                }
            }
        }
        Clayfolk.LOG.info("Bridges: {} ways out of a rail", gaps);
        test.succeed();
    }

    /** Every direction and length, up and down: something to walk on, something to hold on to, and nothing in the way. */
    @GameTest
    public void everyBridgeCanBeCrossed(GameTestHelper test) {
        for (int length = 3; length <= 56; length++) {
            for (int off : new int[] {0, 1, length / 3, length * 4 / 5}) {
                for (int up : new int[] {0, length / 4, length / 2, -length / 2}) {
                    for (int turn = 0; turn < 4; turn++) {
                        boolean alongX = turn < 2, rope = length > 20;
                        int l = turn % 2 == 0 ? length : -length;
                        Bridges.End a = new Bridges.End(80, 60, 80), b = alongX ? new Bridges.End(80 + l, 60 + up, 80 + off) : new Bridges.End(80 - off, 60 + up, 80 + l);
                        Bridges.Span s = new Bridges.Span(rope, alongX, a, b);
                        String plan = Bridges.plan(s);
                        test.assertTrue(Bridges.is(plan) && Bridges.of(plan).equals(s), plan + " is read as something else");
                        Blueprint print = Bridges.draw(s);
                        Map<BlockPos, Blueprint.Part> parts = parts(print);
                        List<Vec3> way = s.way();
                        test.assertTrue(way.size() <= 28 && parts.size() == print.parts().size(), plan + " is too much");
                        Vec3 first = way.getFirst(), last = way.getLast();
                        test.assertTrue(first.distanceTo(new Vec3(a.x(), a.y(), a.z())) < 1.6 && last.distanceTo(new Vec3(b.x(), b.y(), b.z())) < 4.5, plan + " goes from " + first + " to " + last);
                        for (int i = 1; i < way.size(); i++) {
                            for (double f = 0; f <= 1; f += 0.1) {
                                Vec3 v = way.get(i - 1).lerp(way.get(i), f);
                                test.assertTrue(!hit(parts, v.add(0, 1.2, 0)), plan + " is blocked at " + v);
                                int x = (int) Math.floor(v.x), z = (int) Math.floor(v.z);
                                boolean floor = false, left = false, right = false;
                                for (int k = -1; k <= 1; k++) {
                                    for (int y = -2; y <= 2; y++) floor |= parts.containsKey(new BlockPos(alongX ? x + k : x, (int) Math.floor(v.y) + y, alongX ? z : z + k));
                                }
                                for (int k = 1; k <= 3; k++) {
                                    for (int y = -1; y <= 4; y++) {
                                        left |= parts.containsKey(new BlockPos(alongX ? x : x - k, (int) Math.floor(v.y) + y, alongX ? z - k : z));
                                        right |= parts.containsKey(new BlockPos(alongX ? x : x + k, (int) Math.floor(v.y) + y, alongX ? z + k : z));
                                    }
                                }
                                test.assertTrue(floor && left && right, plan + " has nothing " + (floor ? "to hold on to" : "to stand on") + " at " + v);
                            }
                        }
                    }
                }
            }
        }
        test.succeed();
    }

    private static void check(GameTestHelper test, ServerLevel level, List<Vec3> way, String what) {
        for (int i = 1; i < way.size(); i++) {
            for (double f = 0; f <= 1; f += 0.02) {
                Vec3 v = way.get(i - 1).lerp(way.get(i), f);
                for (double up : new double[] {0.2, 0.4}) {
                    test.assertTrue(!TreeTests.piece(level, v.add(0, up, 0)), what + " is blocked at " + v);
                    BlockState s = level.getBlockState(BlockPos.containing(v.add(0, up, 0)));
                    test.assertTrue(s.isAir() || s.is(MiniContent.MINI_BLOCK) || s.canBeReplaced(), what + " goes through " + s + " at " + v);
                }
            }
        }
    }

    /** Homes in a wood are joined up, however they are turned, without harm to anything. */
    @GameTest(maxTicks = 100)
    public void neighboursAreJoined(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        int planks = 0, ropes = 0;
        double slowest = 0;
        for (int wood = 0; wood < 3; wood++) {
            BlockPos at = WallTests.country(test, 9000 + wood * 200, 15000, 48);
            int apart = 7 + wood * 3;
            for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) if (x != 0 || z != 0) TreeTests.grow(level, (x + z & 1) == 0 ? "oak" : "birch", at.offset(x * apart + (z & 1), 0, z * apart - (x & 1)));
            Site s = WallTests.site(at);
            for (int i = 0; i < 12; i++) Builder.nest(level, s, TreeHome.Kind.values()[1 + i % 4]);
            Map<BlockPos, BlockState> before = TreeTests.all(level, at, 40);
            int homes = s.buildings.size(), up = s.piecesUp(), made = 0;
            while (true) {
                long t = System.nanoTime();
                Site.Building b = Bridges.next(level, s);
                slowest = Math.max(slowest, (System.nanoTime() - t) / 1e6);
                if (b == null) break;
                test.assertTrue(++made < homes, "more bridges than are any use");
                Builder.raise(level, s, b, b.blueprint().parts().size(), false, Long.MAX_VALUE);
                test.assertTrue(b.finished() && TreeTests.missing(level, b) == 0, TreeTests.missing(level, b) + " pieces missing from " + b.plan);
                if (Bridges.of(b.plan).rope()) ropes++; else planks++;
            }
            Clayfolk.LOG.info("Bridges: {} between {} homes, {} apart: {}", made, homes, apart, s.buildings.stream().map(b -> b.plan).toList());
            test.assertTrue(Math.abs(s.piecesUp() - up) <= made * 8, "bridges cost clay: " + up + " and now " + s.piecesUp());
            int crossed = 0;
            for (Site.Building b : s.buildings) {
                if (!TreeHome.is(b.plan)) continue;
                test.assertTrue(b.finished() && b.gaps.isEmpty() && TreeTests.missing(level, b) == 0, "a hole in " + b.plan);
                List<Vec3> over = Bridges.stroll(s, b);
                test.assertTrue(over.isEmpty() == TreeHome.of(b.plan).gates().isEmpty() && over.size() <= 128, over.size() + " steps from " + b.plan);
                Vec3 view = b.door().way().get(b.door().way().size() - 2);
                if (over.isEmpty()) continue;
                test.assertTrue(over.getFirst().distanceTo(view) < 0.2, "they leap from " + view + " to " + over.getFirst());
                for (int i = 1; i < over.size(); i++) test.assertTrue(over.get(i).distanceTo(over.get(i - 1)) < 4, "a leap in " + over);
                check(test, level, over, "the way from " + b.plan);
                crossed++;
            }
            test.assertTrue(made == 0 || crossed > made, "only " + crossed + " can cross " + made + " bridges");
            long t = System.nanoTime();
            for (int i = 0; i < 1000; i++) for (Site.Building b : s.buildings) Bridges.stroll(s, b);
            Clayfolk.LOG.info("Bridges: {} ms to know where a city strolls", (System.nanoTime() - t) / 1e9);
            for (var e : before.entrySet()) {
                BlockState now = level.getBlockState(e.getKey());
                test.assertTrue(now.getBlock() == e.getValue().getBlock() || Trees.leaf(e.getValue()) || e.getValue().canBeReplaced(), e + " became " + now);
            }

            // It is the same after the world has been closed, and mended for nothing.
            Site again = Site.CODEC.parse(JsonOps.INSTANCE, Site.CODEC.encodeStart(JsonOps.INSTANCE, s).getOrThrow()).getOrThrow();
            Site.Building b = again.buildings.stream().filter(x -> Bridges.is(x.plan)).findFirst().orElse(null);
            if (b == null) continue;
            BlockPos hole = Repair.cell(b, b.done / 2).block();
            level.removeBlock(hole, false);
            test.assertTrue(TreeTests.missing(level, b) > 0, "no hole");
            int lost = 0;
            for (int i = 0; i < 4000; i++) lost += Repair.work(level, again, 0, i);
            test.assertTrue(TreeTests.missing(level, b) == 0 && lost == 0, "not mended, or " + lost + " clay was asked for");
            test.assertTrue(Bridges.next(level, again) == null, "another one after loading");
            int whole = b.done;
            Builder.decay(level, again);
            test.assertTrue(TreeTests.missing(level, b) > whole / 10, "it outlives the city");
        }
        Clayfolk.LOG.info("Bridges: {} of planks and {} of rope, {} ms at most to look for one", planks, ropes, slowest);
        // How many fit in one wood depends on how its trees grew.
        test.assertTrue(planks + ropes >= 5, "only " + (planks + ropes) + " bridges in three woods");
        test.assertTrue(planks > 0 && ropes > 0, planks + " of planks and " + ropes + " of rope");
        test.succeed();
    }

    /** What a player has built between two trees stays, and the bridge goes elsewhere or not at all. */
    @GameTest(maxTicks = 100)
    public void playersBlocksAreNotInTheWay(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        Site s = pair(test, 10700);
        BlockPos at = s.center;
        WallTests.fill(level, at.offset(0, 0, -10), 1, 14, 30, Blocks.GLASS);
        Map<BlockPos, BlockState> before = TreeTests.all(level, at, 30);
        test.assertTrue(Bridges.next(level, s) == null && TreeTests.all(level, at, 30).equals(before), "a bridge through a wall of glass");
        WallTests.fill(level, at.offset(0, 0, -10), 1, 14, 30, Blocks.AIR);
        Site.Building b = Bridges.next(level, s);
        test.assertTrue(b != null, "no bridge without it either");

        // They build it bit by bit, as they do in a city.
        for (int now = 1; now < 3000 && !b.finished(); now++) Bridges.work(level, s, now);
        test.assertTrue(b.finished(), "only " + b.done + " pieces");
        test.assertTrue(s.unfinished() == null && !Bridges.is(s.current().plan), "it holds up the town");

        // With a good part of it knocked out nobody is sent over it until it is mended.
        Site.Building home = s.buildings.stream().filter(x -> !Bridges.stroll(s, x).isEmpty()).findFirst().orElseThrow();
        for (int i = 0; i < b.done / 5; i++) b.gaps.add(i);
        test.assertTrue(Bridges.stroll(s, home).isEmpty(), "over a broken bridge");
        b.gaps.clear();
        test.assertTrue(!Bridges.stroll(s, home).isEmpty(), "never again after it was mended");
        test.succeed();
    }

    /** Two homes with room between them for a bridge. Trees grow as they like, and rope between two low ones would hang too near the ground. */
    private static Site pair(GameTestHelper test, int x) {
        ServerLevel level = test.getLevel();
        for (int i = 0; i < 12; i++) {
            BlockPos at = WallTests.country(test, x, 15600 + i * 120, 48);
            TreeTests.grow(level, "birch", at.offset(-6, 0, 6));
            TreeTests.grow(level, "birch", at.offset(6, 0, 6));
            Site s = WallTests.site(at);
            test.assertTrue(Builder.nest(level, s, TreeHome.Kind.LADDER) && Builder.nest(level, s, TreeHome.Kind.LADDER), "no homes");
            if (s.buildings.stream().filter(b -> TreeHome.is(b.plan)).anyMatch(b -> TreeHome.of(b.plan).level() > 2)) return s;
        }
        throw new AssertionError("only low trees");
    }

    /** Nor does a bridge touch what a player built beside it, whatever it is made of. */
    @GameTest(maxTicks = 100)
    public void playersBlocksAreNotTouched(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        Block[] kinds = {Blocks.GLASS, Blocks.OAK_PLANKS, Blocks.COBBLESTONE, Blocks.OAK_FENCE, MiniContent.MINI_BLOCK, Blocks.OAK_LOG};
        // Where it goes when nothing is in the way. Every place looks the same.
        Site free = pair(test, 9000);
        Site.Building b = Bridges.next(level, free);
        test.assertTrue(b != null, "no bridge");
        Set<BlockPos> used = new HashSet<>();
        for (Blueprint.Part p : b.blueprint().parts()) used.add(Builder.cell(b, p).block().subtract(free.center));
        for (int i = 0; i < kinds.length; i++) {
            Site s = pair(test, 9200 + i * 200);
            // Right against both sides of it, but never in its way.
            Set<BlockPos> built = new HashSet<>();
            for (BlockPos u : used) {
                if (Math.abs(u.getX()) > 2) continue;
                for (int side : new int[] {-1, 1}) {
                    BlockPos q = u.offset(0, 0, side);
                    if (!used.contains(q)) built.add(s.center.offset(q));
                }
            }
            test.assertTrue(built.size() >= 6, "only " + built);
            for (BlockPos p : built) {
                level.setBlock(p, kinds[i].defaultBlockState(), Block.UPDATE_ALL);
                Placed.add(level, p); // a log could have grown there otherwise
            }
            Site.Building made = Bridges.next(level, s);
            if (made == null) continue;
            for (Blueprint.Part p : made.blueprint().parts()) {
                BlockPos c = Builder.cell(made, p).block();
                for (BlockPos q : built) test.assertTrue(Math.max(Math.abs(c.getX() - q.getX()), Math.max(Math.abs(c.getY() - q.getY()), Math.abs(c.getZ() - q.getZ()))) > 1, "a bridge touches " + kinds[i] + " at " + q);
            }
        }
        test.succeed();
    }

    /** A felled tree gets no bridge, and once something in the way is gone they find out by themselves. */
    @GameTest(maxTicks = 100)
    public void theyLookAgain(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        Site s = pair(test, 10400);
        BlockPos trunk = s.buildings.getFirst().corner.offset(1, 1, 1);
        BlockState log = level.getBlockState(trunk);
        level.setBlock(trunk, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        for (int now = 0; now < 3000; now++) Bridges.work(level, s, now);
        test.assertTrue(s.buildings.stream().noneMatch(b -> Bridges.is(b.plan)), "a bridge to a felled tree");
        level.setBlock(trunk, log, Block.UPDATE_ALL);
        for (int now = 3000; now < 9000; now++) Bridges.work(level, s, now);
        test.assertTrue(s.buildings.stream().anyMatch(b -> Bridges.is(b.plan) && b.finished()), "they never looked again");
        test.succeed();
    }

    /** Those who look out stroll over and back all day, are home by dusk, and never leap. */
    @GameTest
    public void lookoutsStrollAcross(GameTestHelper test) {
        BlockPos fire = new BlockPos(100, 64, 100);
        Site s = WallTests.site(fire);
        TreeHome left = new TreeHome(TreeHome.Kind.LADDER, 4, 1, OAK).open(TreeHome.Side.RIGHT, 8), right = new TreeHome(TreeHome.Kind.STRING, 5, 1, OAK).open(TreeHome.Side.LEFT, 7);
        Site.Building one = new Site.Building(left.plan(), fire.offset(-12, 0, -8), 0, 0), two = new Site.Building(right.plan(), fire.offset(-1, 0, -8), 0, 0);
        for (Site.Building b : List.of(one, two)) b.done = b.blueprint().parts().size();
        int gap = (two.corner.getX() - one.corner.getX()) * 4 - 12;
        BlockPos corner = new BlockPos(one.corner.getX() + 3, fire.getY() + 3, one.corner.getZ() + 1);
        Bridges.Span span = new Bridges.Span(true, true, new Bridges.End(0, 4, 4), new Bridges.End(gap, 8, 3));
        Site.Building bridge = new Site.Building(Bridges.plan(span), corner, 0, 0);
        s.buildings.addAll(List.of(one, two, bridge));
        test.assertTrue(Bridges.stroll(s, one).isEmpty(), "over a bridge that is not there yet");
        bridge.done = bridge.blueprint().parts().size();
        List<Vec3> there = Bridges.stroll(s, one), back = Bridges.stroll(s, two);
        test.assertTrue(there.size() > 10 && back.size() == there.size(), there + " and " + back);
        test.assertTrue(there.getFirst().distanceTo(back.getLast()) < 0.01 && there.getLast().distanceTo(back.getFirst()) < 0.01, "not the same way back");

        Scene made = new Scene(1, 0, 2, fire, 0, 0, false, Vec3.ZERO, Vec3.ZERO, List.of(new Scene.Home(fire, Scene.Home.HERE,
                List.of(one.door().over(there), two.door().over(back)))), Map.of(), null, 0, 0, Around.NOTHING);
        FriendlyByteBuf buf = new FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        made.write(buf);
        Scene scene = Scene.read(buf);
        Set<Integer> crossed = new HashSet<>();
        for (int i = 0; i < 80; i++) {
            // Some have slept there, and some come home in the middle of the day.
            Soldier it = new Soldier(i, 1, Soldier.REST, 0, 0, i % 2 == 0 ? 20_000 : 26_000 + i * 40, 90_000);
            if (it.hash(6) % 5 == 0) continue; // on watch by the fire at night
            Scene.Pose last = scene.pose(it, it.since());
            int over = 0;
            for (long now = it.since(); now < 60_000; now++) {
                Scene.Pose p = scene.pose(it, now);
                boolean both = p.act() != Scene.Act.HIDDEN && last.act() != Scene.Act.HIDDEN;
                double jump = Math.sqrt(Math.pow(p.x() - last.x(), 2) + Math.pow(p.y() - last.y(), 2) + Math.pow(p.z() - last.z(), 2));
                if (both) test.assertTrue(jump < 0.5, i + " leapt " + jump + " at " + now + " from " + last + " to " + p);
                if (p.act() == Scene.Act.CROSS) {
                    over++;
                    test.assertTrue(p.act().aloft() && now % 24_000 < 12_400, "out on the bridge at " + now % 24_000);
                }
                last = p;
            }
            if (over > 0) crossed.add(i);
        }
        Clayfolk.LOG.info("Bridges: {} of 80 went across", crossed.size());
        test.assertTrue(crossed.size() > 5 && crossed.stream().anyMatch(i -> i % 2 == 1) && crossed.stream().anyMatch(i -> i % 2 == 0), "only " + crossed + " went across");
        test.succeed();
    }

    /** A city that lives in a big wood must not hold up the game. */
    @GameTest(maxTicks = 100)
    public void manyBridgesAreNoBurden(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, 11400, 15000, 96);
        for (int x = -9; x <= 9; x++) for (int z = -9; z <= 9; z++) if (x % 5 != 0 || z % 5 != 0) TreeTests.grow(level, "birch", at.offset(x * 9, 0, z * 9));
        Site s = WallTests.site(at);
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) if (x != 0 || z != 0) s.quarters.add(at.offset(x * 45, 0, z * 45));
        for (BlockPos fire : s.fires()) {
            for (int i = 0; i < 14; i++) {
                Site.Building b = Trees.find(level, s, fire, Trees.near(level, fire, Builder.RADIUS - 4), List.of(TreeHome.Kind.values()[1 + i % 4]));
                if (b == null) break;
                s.buildings.add(b);
                Builder.raise(level, s, b, b.blueprint().parts().size(), false, Long.MAX_VALUE);
            }
        }
        int homes = s.buildings.size();
        List<Double> looks = new ArrayList<>();
        while (true) {
            long t = System.nanoTime();
            Site.Building b = Bridges.next(level, s);
            looks.add((System.nanoTime() - t) / 1e6);
            if (b == null) break;
            Builder.raise(level, s, b, b.blueprint().parts().size(), false, Long.MAX_VALUE);
        }
        int walks = 0, bridges = s.buildings.size() - homes;
        long t = System.nanoTime();
        for (Site.Building b : s.buildings) if (!Bridges.stroll(s, b).isEmpty()) walks++;
        double strolls = (System.nanoTime() - t) / 1e6;
        double middle = looks.stream().sorted().toList().get(looks.size() / 2);
        Clayfolk.LOG.info("Bridges: {} between {} homes in a big wood, {} ms to look for one, {} ms to know where {} of them stroll", bridges, homes, middle, strolls, walks);
        test.assertTrue(homes >= 80 && bridges >= 40 && walks > bridges, homes + " homes, " + bridges + " bridges, " + walks + " strolls");
        // It was over 100 once. What a busy machine adds is no reason to fail.
        test.assertTrue(middle < 40, middle + " ms to look for the next bridge");
        test.succeed();
    }
}

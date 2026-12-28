package dev.clayfolk.city;

import com.mojang.serialization.JsonOps;
import dev.clayfolk.Clayfolk;
import dev.clayfolk.mini.MiniBlock;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** The shapes of city walls, and the rivers and cliffs they end at. */
public final class OutlineTests {
    static final int REACH = 52, DEEP = 9;
    /** The wall the pictures are of. */
    static Ring last;

    /** No two alike, all outside the houses, and none of them far out for nothing. */
    @GameTest
    public void everyCityHasItsOwnShape(GameTestHelper test) {
        double[] need = new double[Outline.FINE];
        for (int k = 0; k < need.length; k++) need[k] = 20 + (k > 10 && k < 20 ? 4 : 0);
        Set<String> all = new HashSet<>();
        for (int i = 0; i < 300; i++) {
            Outline.Shape s = Outline.shape(i, need, 7);
            double least = 99, most = 0, sum = 0;
            for (int k = 0; k < need.length; k++) {
                test.assertTrue(s.r()[k] >= need[k] && s.r()[k] < need[k] + 12, "city " + i + " is " + s.r()[k] + " out");
                least = Math.min(least, s.r()[k]);
                most = Math.max(most, s.r()[k]);
                sum += s.r()[k] - need[k];
            }
            test.assertTrue(most - least > 2.5 && sum / need.length < 7, "city " + i + " is round: " + least + " to " + most + ", " + sum / need.length + " too far out");
            all.add(Arrays.toString(s.r()));
        }
        test.assertTrue(all.size() == 300, "only " + all.size() + " shapes");
        test.assertTrue(Arrays.equals(Outline.shape(5, need, 7).r(), Outline.shape(5, need, 7).r()), "another shape the second time");
        test.succeed();
    }

    /** Around any shape nobody cuts a corner, on foot or in a long way round. */
    @GameTest
    public void nobodyCutsCorners(GameTestHelper test) {
        double[] need = new double[Outline.COARSE];
        Arrays.fill(need, 24);
        for (int i = 0; i < 40; i++) {
            Outline o = Outline.of(3, -5, Outline.shape(i, need, 14).r());
            Around a = new Around(List.of(new Around.Round(o, List.of())), List.of());
            for (int k = 0; k < 60; k++) {
                double w = k * 0.105, v = w + 1.5 + k % 7 * 0.4;
                Vec3 from = new Vec3(3 + 60 * Math.cos(w), 0, -5 + 60 * Math.sin(w)), to = new Vec3(3 + 48 * Math.cos(v), 0, -5 + 48 * Math.sin(v));
                for (Around.Way way : new Around.Way[] {a.way(from.x, from.z, to.x, to.z, false), Detour.find(a, from, to)}) {
                    test.assertTrue(way != null && !way.stopped() && way.at(1).distanceTo(to) < 0.1, "shape " + i + ": no way round");
                    for (double f = 0; f <= 1; f += 0.005) test.assertTrue(!o.in(way.at(f)), "shape " + i + ": through the wall at " + way.at(f));
                    test.assertTrue(way.route().length() < 190, "shape " + i + ": " + way.route().length() + " blocks to walk");
                }
            }
        }
        test.succeed();
    }

    /** Whichever way a wall runs, straight across it is out, also where it takes a step to the side. */
    @GameTest
    public void acrossIsNeverAlong(GameTestHelper test) {
        for (int turn = 0; turn < 90; turn += 3) {
            // A square on its side, one step at a time.
            List<BlockPos> line = new ArrayList<>();
            double a = Math.toRadians(turn);
            BlockPos p = null;
            for (int side = 0; side < 4; side++) {
                double w = a + side * Math.PI / 2;
                for (double d = -20; d < 20; d += 0.05) {
                    BlockPos q = BlockPos.containing(20 * Math.cos(w) - d * Math.sin(w), 0, 20 * Math.sin(w) + d * Math.cos(w));
                    if (q.equals(p)) continue;
                    if (p != null && q.getX() != p.getX() && q.getZ() != p.getZ()) line.add(new BlockPos(q.getX(), 0, p.getZ()));
                    line.add(p = q);
                }
            }
            Ring r = new Ring(Wall.STONE, 30, Wall.join(line, true), 0, line.size());
            for (int i = 0; i < line.size(); i++) {
                BlockPos at = line.get(i);
                // In the middle of each side, the way out is the way that side faces.
                double w = a + Math.round((Math.atan2(at.getZ(), at.getX()) - a) / (Math.PI / 2)) * Math.PI / 2;
                if (Math.abs(-at.getX() * Math.sin(w) + at.getZ() * Math.cos(w)) > 12) continue;
                Vec3 out = r.out(List.of(i, (i + 1) % line.size()), BlockPos.ZERO);
                double same = out.x * Math.cos(w) + out.z * Math.sin(w);
                test.assertTrue(same > 0.9, "a wall turned by " + turn + " is crossed " + Math.toDegrees(Math.acos(same)) + " degrees off at " + at);
            }
        }
        test.succeed();
    }

    /** Flat grass with nothing on it. */
    private static BlockPos meadow(GameTestHelper test, int x, int z) {
        return meadow(test.getLevel(), x, z);
    }

    static BlockPos meadow(ServerLevel level, int x, int z) {
        BlockPos at = WallTests.country(level, x, z, REACH + 16);
        int y = Math.max(at.getY(), 80);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -REACH; dx <= REACH; dx++) {
            for (int dz = -REACH; dz <= REACH; dz++) {
                for (int dy = -DEEP - 3; dy < 12; dy++) {
                    level.setBlock(p.set(x + dx, y + dy, z + dz), (dy < -1 ? Blocks.STONE : dy < 0 ? Blocks.GRASS_BLOCK : Blocks.AIR).defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                }
            }
        }
        return new BlockPos(x, y, z);
    }

    private long clock;

    private Ring wall(GameTestHelper test, Site s, int tier) {
        Walls walls = new Walls(Clayfolk.cities());
        double slowest = WallTests.build(test, () -> walls.work(test.getLevel(), s, WallTests.city(tier, 100), clock++), () -> s.ring() != null && s.ring().tier == tier && s.ring().finished() && s.rings.size() == 1);
        Clayfolk.LOG.info("Wall of {} columns with {} blocks of shore, up to {} out, slowest turn {} ms", s.ring().columns.size(), s.ring().shore().size(), s.ring().radius, slowest);
        return s.ring();
    }

    /** Whether anyone on foot can get from the fire to the edge of the meadow with the gates shut. They climb {@code CLIFF - 1} at most. */
    static BlockPos escape(ServerLevel level, Site s) {
        Set<Long> seen = new HashSet<>();
        for (Wall.Column c : s.ring().columns) seen.add(Wall.key(c.pos().getX(), c.pos().getZ()));
        Deque<BlockPos> next = new ArrayDeque<>(List.of(s.center));
        while (!next.isEmpty()) {
            BlockPos p = next.poll();
            if (Math.max(Math.abs(p.getX() - s.center.getX()), Math.abs(p.getZ() - s.center.getZ())) > REACH - 4) return p;
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    int y = Ground.top(level, p.getX() + dx, p.getZ() + dz);
                    if (y == Ground.NONE || Math.abs(y - p.getY()) >= Shore.CLIFF || !seen.add(Wall.key(p.getX() + dx, p.getZ() + dz))) continue;
                    next.add(new BlockPos(p.getX() + dx, y, p.getZ() + dz));
                }
            }
        }
        return null;
    }

    private void check(GameTestHelper test, BlockPos at, int least) {
        ServerLevel level = test.getLevel();
        Site s = WallTests.site(at);
        for (int tier : new int[] {Wall.FENCE, Wall.STONE, Wall.GREAT}) {
            Ring r = wall(test, s, tier);
            BlockPos out = escape(level, s);
            test.assertTrue(out == null, "a way out of wall " + tier + " to " + out);
            test.assertTrue(tier == Wall.FENCE || r.shore().size() >= least, "wall " + tier + " only leaves " + r.shore().size() + " blocks to the shore");
            for (Wall.Column c : r.columns) {
                MiniBlock.Part is = MiniBlock.part(level.getBlockState(c.pos()));
                test.assertTrue(is == (c.gate() ? MiniBlock.Part.GATE : MiniBlock.Part.WALL), is + " at " + c.pos());
                test.assertTrue(!level.getBlockState(c.pos().below()).isAir(), "it floats at " + c.pos());
            }
            test.assertTrue(r.gates().size() >= 2, r.gates().size() + " gates");
            for (Ring.Gate g : r.gates()) {
                Vec3 to = Walls.middle(g, r.columns).add(r.out(g.columns, s.center).scale(4));
                int y = Ground.top(level, (int) Math.floor(to.x), (int) Math.floor(to.z));
                test.assertTrue(y != Ground.NONE && Math.abs(y - at.getY()) < Shore.CLIFF, "a gate that leads nowhere at " + to);
            }
            test.assertTrue(r.columns.stream().filter(Wall.Column::tower).count() >= 11, "no towers at the corners");
            // It ends in towers.
            List<BlockPos> line = r.line();
            for (Wall.Column c : r.columns) {
                int i = line.indexOf(c.pos());
                boolean end = r.shore().contains(key(line.get(Math.floorMod(i - 1, line.size())))) || r.shore().contains(key(line.get((i + 1) % line.size())));
                test.assertTrue(!end || c.tower() || c.gate(), "it just ends at " + c.pos());
            }
            // Rivals find no way in over the water or up the cliff, and its own people may still use both.
            BlockPos far = at.offset(-REACH + 8, 0, 3);
            Route in = look(level, far, at, s, false), own = look(level, far, at, s, true);
            test.assertTrue(in.shut != null || !in.found, "rivals walk in");
            test.assertTrue(own.found && own.shut == null, "its own people are shut out");
        }
        Ring back = Ring.CODEC.parse(JsonOps.INSTANCE, Ring.CODEC.encodeStart(JsonOps.INSTANCE, s.ring()).getOrThrow()).getOrThrow();
        test.assertTrue(back.line().equals(s.ring().line()) && back.shore().equals(s.ring().shore()), "not saved whole");
        test.succeed();
    }

    /** Places where the way round does not go on. */
    static long holes(Ring r) {
        List<BlockPos> line = r.line();
        return java.util.stream.IntStream.range(0, line.size()).filter(i -> line.get(i).atY(0).distManhattan(line.get((i + 1) % line.size()).atY(0)) != 1).count();
    }

    private static long key(BlockPos p) {
        return Wall.key(p.getX(), p.getZ());
    }

    private static Route look(ServerLevel level, BlockPos from, BlockPos to, Site s, boolean own) {
        Route.Search search = new Route.Search(level, from, to.getX(), to.getZ(), new Route.Pass(f -> own, k -> false, Around.NOTHING, Walls.shore(List.of(s), List.of(), Vec3.atBottomCenterOf(from), w -> false, x -> own)));
        for (int i = 0; i < 8; i++) {
            Route r = search.look(10_000_000_000L);
            if (r != null) return r;
        }
        throw new AssertionError("still looking");
    }

    /** A river runs past, a little way from where the wall would go. */
    @GameTest(maxTicks = 200)
    public void aWallEndsAtARiver(GameTestHelper test) {
        BlockPos at = meadow(test, 14000, 14000);
        river(test.getLevel(), at);
        check(test, at, 8);
    }

    static void river(ServerLevel level, BlockPos at) {
        for (int dx = -REACH; dx <= REACH; dx++) {
            int bend = (int) Math.round(3 * Math.sin(dx * 0.13));
            WallTests.fill(level, at.offset(dx, -4, 27 + bend), 1, 3, 9, Blocks.WATER);
            WallTests.fill(level, at.offset(dx, -1, 27 + bend), 1, 1, 9, Blocks.AIR);
        }
    }

    static void cliff(ServerLevel level, BlockPos at) {
        for (int dz = -REACH; dz <= REACH; dz++) {
            int bend = (int) Math.round(2 * Math.sin(dz * 0.2));
            WallTests.fill(level, at.offset(25 + bend, -DEEP, dz), REACH - 25 - bend, DEEP, 1, Blocks.AIR);
            WallTests.fill(level, at.offset(25 + bend, -DEEP - 1, dz), REACH - 25 - bend, 1, 1, Blocks.GRASS_BLOCK);
        }
    }

    /** Ground of any height, with water up to two blocks below {@code at}. */
    static void hills(ServerLevel level, BlockPos at, double steep) {
        int base = at.getY(), x0 = at.getX(), z0 = at.getZ();
        for (int dx = -REACH; dx <= REACH; dx++) {
            for (int dz = -REACH; dz <= REACH; dz++) {
                double far = Math.clamp((Math.hypot(dx, dz) - 9) / 10, 0, 1);
                int h = base + (int) Math.round(far * steep * (Math.sin((x0 + dx) * 0.11) * Math.cos((z0 + dz) * 0.09) + 0.5 * Math.sin((x0 + dx - dz) * 0.23)));
                for (int y = base - 18; y < base + 22; y++) {
                    Block b = y < h - 1 ? Blocks.STONE : y < h ? Blocks.GRASS_BLOCK : y < base - 2 ? Blocks.WATER : Blocks.AIR;
                    level.setBlock(new BlockPos(x0 + dx, y, z0 + dz), b.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                }
            }
        }
    }

    /** The city stands on a hill with a steep side. */
    @GameTest(maxTicks = 200)
    public void aWallEndsAtACliff(GameTestHelper test) {
        BlockPos at = meadow(test, 14200, 14000);
        cliff(test.getLevel(), at);
        check(test, at, 8);
    }

    /** The same with a path up the cliff, so it does not count there. */
    @GameTest(maxTicks = 200)
    public void aCliffWithAWayUpNeedsAWall(GameTestHelper test) {
        BlockPos at = meadow(test, 14400, 14000);
        WallTests.fill(test.getLevel(), at.offset(25, -DEEP, -REACH), REACH - 25, DEEP, REACH * 2 + 1, Blocks.AIR);
        WallTests.fill(test.getLevel(), at.offset(25, -DEEP - 1, -REACH), REACH - 25, 1, REACH * 2 + 1, Blocks.GRASS_BLOCK);
        for (int k = 0; k < DEEP; k++) WallTests.fill(test.getLevel(), at.offset(25 + k, -DEEP, -2), 1, DEEP - k, 5, Blocks.STONE);
        check(test, at, 0);
    }

    /** A stream is no border, and a small island needs no wall. */
    @GameTest(maxTicks = 200)
    public void aCityOnAnIslandNeedsNoWall(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = meadow(test, 14600, 14000);
        for (int dx = -REACH; dx <= REACH; dx++) {
            for (int dz = -REACH; dz <= REACH; dz++) {
                double off = Math.hypot(dx, dz);
                if (off < 20 || off > 32) continue;
                level.setBlock(at.offset(dx, -1, dz), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                for (int y = 2; y <= 4; y++) level.setBlock(at.offset(dx, -y, dz), Blocks.WATER.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
        Site s = WallTests.site(at);
        Ring r = wall(test, s, Wall.STONE);
        test.assertTrue(r.columns.size() < 12 && r.shore().size() > 60, r.columns.size() + " columns on an island");
        test.assertTrue(escape(level, s) == null, "a way off the island");
        test.assertTrue(Walls.beat(s).isEmpty() && Walls.post(s) == null || !r.columns.isEmpty(), "guards of nothing");
        Gates.tend(level, s, List.of(Vec3.atBottomCenterOf(at)));
        wall(test, s, Wall.GREAT);
        test.succeed();
    }

    /** Hills, lakes and steep slopes, and a different shape each time. */
    @GameTest(maxTicks = 400)
    public void wallsCloseInRoughCountry(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        int shores = 0;
        StringBuilder open = new StringBuilder();
        for (int i = 0; i < 10; i++) {
            BlockPos at = WallTests.country(test, 15000 + i * 160, 14400, REACH + 16);
            at = at.atY(90);
            hills(level, at, 3 + i);
            Site s = WallTests.site(at);
            Ring r = wall(test, s, i % 2 == 0 ? Wall.STONE : Wall.GREAT);
            shores += r.shore().size();
            if (holes(r) > 0) open.append(" ").append(i).append(" has holes");
            BlockPos out = escape(level, s);
            if (out != null) open.append(" ").append(i).append(" to ").append(out.subtract(s.center).toShortString());
            if (r.columns.size() > 30 && r.gates().isEmpty()) open.append(" ").append(i).append(" has no gate");
        }
        test.assertTrue(open.isEmpty(), "ways out:" + open);
        test.assertTrue(shores > 100, "no borders at all: " + shores);
        test.succeed();
    }

    /** A long wall stops at one bank and goes on at the other, and rivals do not get over in between. */
    @GameTest(maxTicks = 200)
    public void aLongWallCrossesARiver(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = meadow(test, 14800, 14000);
        for (int dz = -REACH; dz <= REACH; dz++) {
            WallTests.fill(level, at.offset(-4, -4, dz), 9, 3, 1, Blocks.WATER);
            WallTests.fill(level, at.offset(-4, -1, dz), 9, 1, 1, Blocks.AIR);
        }
        Walls walls = new Walls(Clayfolk.cities());
        java.util.ArrayList<LongWall> built = new java.util.ArrayList<>();
        LongWall w = TravelTests.wall(test, walls, built, at);
        int shore = w.stretches.stream().mapToInt(s -> s.shore.size()).sum();
        test.assertTrue(shore >= 9 && shore < 14, shore + " blocks of river");
        BlockPos north = at.offset(20, 0, -14), south = at.offset(-20, 0, 14);
        for (boolean own : new boolean[] {true, false}) {
            Route.Search search = new Route.Search(level, north, south.getX(), south.getZ(), new Route.Pass(f -> own, k -> false, Around.NOTHING, Walls.shore(List.of(), built, Vec3.atBottomCenterOf(at), l -> own, s -> false)));
            Route way = null;
            for (int i = 0; way == null && i < 8; i++) way = search.look(10_000_000_000L);
            boolean over = way.found && way.shut == null && way.points().stream().anyMatch(p -> Math.abs(p.z - at.getZ()) < 3 && Math.abs(p.x - at.getX()) < 5);
            test.assertTrue(own ? way.found && way.shut == null : !over, own ? "its own people are shut out" : "rivals row across");
        }
        test.succeed();
    }
}

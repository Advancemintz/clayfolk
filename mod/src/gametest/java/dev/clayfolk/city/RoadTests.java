package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.mini.Cell;
import dev.clayfolk.mini.ChiselItem;
import dev.clayfolk.mini.MiniBlockEntity;
import dev.clayfolk.mini.MiniContent;
import dev.clayfolk.mini.Piece;
import dev.clayfolk.mini.PieceGrid;
import dev.clayfolk.test.Steps;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Streets and roads in the world. All but the last hold with the core missing too. */
public final class RoadTests {
    private long clock;

    private static boolean road(ServerLevel level, BlockPos p) {
        return Road.is(level.getBlockState(p));
    }

    private static Set<BlockPos> roads(ServerLevel level, BlockPos at, int r) {
        Set<BlockPos> out = WallTests.minis(level, at, r);
        out.removeIf(p -> !road(level, p));
        return out;
    }

    private static int made(ServerLevel level, Set<BlockPos> of, Block b) {
        int n = 0;
        for (BlockPos p : of) if (level.getBlockEntity(p) instanceof MiniBlockEntity m) n += (int) m.grid().pieces().stream().filter(x -> x.material() == b).count();
        return n;
    }

    /** Everywhere that can be reached from {@code from} without leaving the road. */
    private static Set<BlockPos> along(Set<BlockPos> roads, BlockPos from) {
        Set<BlockPos> seen = new HashSet<>();
        Deque<BlockPos> next = new ArrayDeque<>();
        for (BlockPos p : roads) if (p.distManhattan(from) <= 2 && seen.add(p)) next.add(p);
        while (!next.isEmpty()) {
            BlockPos p = next.poll();
            for (BlockPos q : BlockPos.betweenClosed(p.offset(-1, -1, -1), p.offset(1, 1, 1))) if (roads.contains(q) && seen.add(q.immutable())) next.add(q.immutable());
        }
        return seen;
    }

    private void lay(GameTestHelper test, Roads roads, Site s, int stage) {
        ServerLevel level = test.getLevel();
        int doors = (int) s.buildings.stream().filter(Site.Building::finished).count();
        CoreView.City c = WallTests.city(stage, 0);
        double slowest = WallTests.build(test, () -> roads.work(level, s, c, clock++),
                () -> s.streets.size() == doors + 1 && s.streets.stream().allMatch(r -> r.finished() && r.tier == Roads.tier(stage)));
        Clayfolk.LOG.info("Streets of stage {}, slowest turn {} ms", stage, slowest);
    }

    /** Three finished huts, really standing there. */
    private static Site village(ServerLevel level, BlockPos at) {
        Site s = WallTests.site(at);
        int[][] spots = {{8, 1, 1}, {-11, -3, 3}, {2, 10, 2}};
        for (int[] p : spots) {
            Site.Building b = new Site.Building("hut", at.offset(p[0], 0, p[1]), p[2], Blueprint.get("hut").parts().size());
            for (Blueprint.Part part : b.blueprint().parts()) {
                Cell cell = Builder.cell(b, b.blueprint().turned(part, b.turns));
                if (!level.getBlockState(cell.block()).is(MiniContent.MINI_BLOCK)) level.setBlockAndUpdate(cell.block(), MiniContent.MINI_BLOCK.defaultBlockState());
                MiniBlockEntity m = (MiniBlockEntity) level.getBlockEntity(cell.block());
                m.setGrid(m.grid().with(cell.x(), cell.y(), cell.z(), new Piece(Blocks.BRICKS, dev.clayfolk.mini.Shape.CUBE)));
            }
            s.buildings.add(b);
        }
        return s;
    }

    @GameTest(maxTicks = 100)
    public void streetsLeadToEveryDoor(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, 8000, 6000, 40);
        // A player's shed and floor in the way, and a bank to climb.
        WallTests.fill(level, at.offset(4, 0, 1), 2, 3, 3, Blocks.OAK_PLANKS);
        WallTests.fill(level, at.offset(-6, -1, -4), 2, 1, 6, Blocks.STONE_BRICKS);
        WallTests.fill(level, at.offset(-4, 0, 5), 12, 1, 3, Blocks.DIRT);
        Site s = village(level, at);
        Set<BlockPos> houses = WallTests.minis(level, at, 30);
        Map<BlockPos, BlockState> before = WallTests.snapshot(level, at, 30);
        lay(test, new Roads(Clayfolk.cities()), s, 1);
        Set<BlockPos> roads = roads(level, at, 30), reached = along(roads, at);
        for (Site.Building b : s.buildings) {
            BlockPos door = BlockPos.containing(b.doorX(), b.corner.getY(), b.doorZ());
            test.assertTrue(reached.stream().anyMatch(p -> p.distManhattan(door) <= 1), "no way to the door at " + door);
        }
        test.assertTrue(made(level, roads, Blocks.COARSE_DIRT) > 50 && made(level, roads, Blocks.GRAVEL) == 0, "not an earth trail");
        for (var e : before.entrySet()) test.assertTrue(level.getBlockState(e.getKey()).equals(e.getValue()), "changed " + e);
        for (BlockPos p : houses) test.assertTrue(level.getBlockState(p).is(MiniContent.MINI_BLOCK) && !road(level, p), "laid through a house at " + p);
        for (BlockPos p : roads) test.assertTrue(!level.getBlockState(p.below()).is(Blocks.STONE_BRICKS), "covered a player's floor at " + p);
        test.succeed();
    }

    @GameTest(maxTicks = 100)
    public void streetsImproveAndLeaveChangesAlone(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, 8300, 6000, 40);
        Site s = village(level, at);
        Roads roads = new Roads(Clayfolk.cities());
        lay(test, roads, s, 1);
        List<BlockPos> laid = new ArrayList<>(roads(level, at, 30));
        laid.sort(Comparator.comparingLong(BlockPos::asLong));
        laid.removeIf(p -> ((MiniBlockEntity) level.getBlockEntity(p)).grid().count() < 8);
        BlockPos dug = laid.getFirst(), cut = laid.getLast();
        level.removeBlock(dug, false);
        MiniBlockEntity m = (MiniBlockEntity) level.getBlockEntity(cut);
        for (int i = 0; i < 16; i++) {
            if (m.grid().get(i % 4, 0, i / 4) == null) continue;
            ChiselItem.remove(level, m, new Cell(cut, i % 4, 0, i / 4), test.makeMockPlayer(GameType.CREATIVE));
            break;
        }
        PieceGrid kept = m.grid();
        test.assertTrue(!road(level, cut), "still theirs after a player changed it");
        lay(test, roads, s, 2);
        test.assertTrue(made(level, roads(level, at, 30), Blocks.GRAVEL) > 50, "no gravel");
        lay(test, roads, s, 4);
        Set<BlockPos> now = roads(level, at, 30);
        int stone = made(level, now, s.folk().material('b')) + made(level, now, s.folk().material('w'));
        test.assertTrue(stone > 200 && made(level, now, Blocks.GRAVEL) > 20 && made(level, now, Blocks.COARSE_DIRT) > 20, "a walkway has layers, not " + stone + " stone alone");
        test.assertTrue(level.getBlockState(dug).isAir(), "laid again where a player dug it up");
        test.assertTrue(level.getBlockEntity(cut) instanceof MiniBlockEntity x && x.grid().equals(kept), "a player's change is gone");
        test.succeed();
    }

    @GameTest(maxTicks = 100)
    public void wallsOpenForRoads(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, 8600, 6000, 48);
        Site s = WallTests.site(at);
        List<BlockPos> way = new ArrayList<>();
        for (int i = 2; i < 40; i++) way.add(at.offset(i, 0, 3));
        Road r = new Road(at.offset(40, 0, 3), way, Road.STONE);
        while (!r.finished()) test.assertTrue(r.lay(level, s.folk(), false), "could not lay it");
        Set<BlockPos> before = roads(level, at, 44);
        Walls walls = new Walls(Clayfolk.cities());
        WallTests.build(test, () -> walls.work(level, s, WallTests.city(Wall.GREAT, 100), clock++), () -> s.ring() != null && s.ring().finished());
        test.assertTrue(roads(level, at, 44).equals(before), "the wall went over the road");
        test.assertTrue(s.ring().columns.stream().anyMatch(c -> c.gate() && road(level, c.pos())), "the gate is not on the road");
        test.succeed();
    }

    @GameTest(maxTicks = 100)
    public void roadsJoinSettlements(GameTestHelper test) {
        Cities cities = Clayfolk.cities();
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, 9200, 6000, 110);
        WallTests.fill(level, at.offset(-20, 0, -14), 14, 1, 28, Blocks.DIRT);
        WallTests.fill(level, at.offset(30, 0, 0), 6, 4, 12, Blocks.OAK_PLANKS);
        Map<BlockPos, BlockState> before = WallTests.snapshot(level, at, 104);
        ServerPlayer p = test.makeMockServerPlayerInLevel();
        p.teleportTo(at.getX(), at.getY(), at.getZ() - 20);
        var zero = cities.place(0, 0);
        long x = (long) (at.getX() - zero.x), z = (long) (at.getZ() - zero.z);
        List<Highway> built = new ArrayList<>();
        Roads roads = new Roads(cities);
        List<Double> times = new ArrayList<>();
        for (int stage : new int[] {1, 3}) {
            var all = List.of(new CoreView.Brief(100_001, 0, x - 400, z, stage, 9, true), new CoreView.Brief(100_002, 1, x + 400, z, 4, 9, true));
            for (int i = 0; i < 400; i++) {
                double t = System.nanoTime();
                if (i % 10 == 0) roads.extend(level, built, all);
                roads.tick(level, built);
                times.add((System.nanoTime() - t) / 1e6);
            }
            Set<BlockPos> laid = roads(level, at, 104);
            int stone = made(level, laid, Blocks.COBBLESTONE);
            test.assertTrue(stage == 1 ? stone == 0 : stone > 500, "stage " + stage + " has " + stone + " stone");
            BlockPos first = laid.stream().min(Comparator.comparingInt(BlockPos::getX)).orElseThrow();
            int far = along(laid, first).stream().mapToInt(BlockPos::getX).max().orElseThrow();
            test.assertTrue(first.getX() < at.getX() - 70 && far > at.getX() + 70, "it only goes from " + first + " to " + far);
        }
        for (var e : before.entrySet()) test.assertTrue(level.getBlockState(e.getKey()).equals(e.getValue()), "changed " + e);
        times.sort(Comparator.reverseOrder());
        Clayfolk.LOG.info("Road of {} blocks, slowest turns {} ms", roads(level, at, 104).size(), times.subList(0, 8));
        Steps.leave(p);
        test.succeed();
    }

    @GameTest
    public void neighboursArePaired(GameTestHelper test) {
        var all = List.of(new CoreView.Brief(0, 0, 0, 0, 1, 9, true), new CoreView.Brief(1, 1, 300, 0, 3, 9, true), new CoreView.Brief(2, 2, 700, 0, 4, 9, true),
                new CoreView.Brief(3, 0, 310, 0, 0, 9, true), new CoreView.Brief(4, 0, 320, 0, 4, 9, false), new CoreView.Brief(5, 0, 5000, 0, 4, 9, true));
        String got = Roads.pairs(all).stream().map(l -> l.a().id() + "-" + l.b().id() + ":" + l.tier()).toList().toString();
        test.assertTrue(got.equals("[0-1:1, 1-2:3]"), "paired " + got);
        test.succeed();
    }

    @GameTest
    public void roadsAreSaved(GameTestHelper test) {
        Site s = WallTests.site(new BlockPos(10, 64, -20));
        s.streets.add(new Road(BlockPos.ZERO, List.of(new BlockPos(1, 2, 3), new BlockPos(2, 2, 3)), Road.GRAVEL));
        var ops = com.mojang.serialization.JsonOps.INSTANCE;
        var json = Site.CODEC.encodeStart(ops, s).getOrThrow();
        Road back = Site.CODEC.parse(ops, json).getOrThrow().streets.getFirst();
        test.assertTrue(back.way.equals(s.streets.getFirst().way) && back.tier == 2 && !back.finished(), "came back as " + back.way);
        // Saves from before there were streets.
        json.getAsJsonObject().remove("streets");
        test.assertTrue(Site.CODEC.parse(ops, json).getOrThrow().streets.isEmpty(), "a street from nowhere");
        Highway h = new Highway(List.of(1L, 2L, 3L, 4L, 5L, 6L, 0L), Map.of(3, back), Map.of(4, BlockPos.ZERO));
        Highway again = Highway.CODEC.parse(ops, Highway.CODEC.encodeStart(ops, h).getOrThrow()).getOrThrow();
        test.assertTrue(again.line.equals(h.line) && again.legs.get(3).way.equals(back.way) && again.posts.equals(h.posts), "road lost something");
        test.succeed();
    }

    /** From the core to the world: a real camp wears paths, and paves them. */
    @GameTest(maxTicks = 1200, skyAccess = true)
    public void aCampLaysItsStreets(GameTestHelper test) {
        Cities cities = Clayfolk.cities();
        if (Clayfolk.status() == null) {
            test.succeed();
            return;
        }
        ServerPlayer p = test.makeMockServerPlayerInLevel();
        Steps.visit(test, p);
        boolean[] paved = {false};
        test.onEachTick(() -> {
            Site s = cities.places().stream().filter(x -> !x.ruin).findFirst().orElse(null);
            if (s == null || s.streets.size() < 3 || !s.streets.stream().allMatch(Road::finished)) return;
            if (!paved[0]) {
                paved[0] = cities.pave(s.center.getX(), s.center.getZ(), Road.STONE);
                return;
            }
            if (s.streets.getFirst().tier != Road.STONE) return;
            test.assertTrue(made(test.getLevel(), roads(test.getLevel(), s.center, 30), s.folk().material('b')) > 100, "no stone");
            Steps.leave(p);
            test.succeed();
        });
    }
}

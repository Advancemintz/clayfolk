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
        double slowest = WallTests.build(test, () -> roads.work(level, s, c.stage(), clock++),
                () -> s.streets.size() == doors + 1 && s.streets.stream().allMatch(r -> r.finished() && r.tier == Roads.tier(stage)));
        Clayfolk.LOG.info("Streets of stage {}, slowest turn {} ms", stage, slowest);
    }

    /** Three finished huts, really standing there. */
    static Site village(ServerLevel level, BlockPos at) {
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

    private static void hole(ServerLevel level, BlockPos p) {
        level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
    }

    private static Site reopened(Site s, boolean old) {
        var saved = Site.CODEC.encodeStart(com.mojang.serialization.JsonOps.INSTANCE, s).getOrThrow();
        if (old) for (var r : saved.getAsJsonObject().getAsJsonArray("streets")) test(r.getAsJsonObject().remove("dug") != null, "nothing kept count");
        return Site.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, saved).getOrThrow();
    }

    private static void test(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    /** Holes in streets are filled, unless a player dug them, and nothing else is touched. */
    @GameTest(maxTicks = 100)
    public void holesInStreetsAreFilled(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        for (int stage : new int[] {1, 2, 4}) {
            BlockPos at = WallTests.country(test, 8000 + stage * 200, 6600, 40);
            Site s = village(level, at);
            Roads roads = new Roads(Clayfolk.cities());
            lay(test, roads, s, 1);
            if (stage > 1) lay(test, roads, s, stage);
            Map<BlockPos, BlockState> whole = WallTests.snapshot(level, at, 30);
            Map<BlockPos, PieceGrid> looks = new java.util.HashMap<>();
            for (BlockPos p : roads(level, at, 30)) looks.put(p, ((MiniBlockEntity) level.getBlockEntity(p)).grid());
            List<BlockPos> all = new ArrayList<>(looks.keySet());
            all.sort(Comparator.comparingLong(BlockPos::asLong));
            List<BlockPos> holes = new ArrayList<>(), dug = new ArrayList<>();
            for (int i = 0; i < all.size(); i++) if (i % 5 == 0) (i % 10 == 0 ? holes : dug).add(all.get(i));
            test.assertTrue(holes.size() > 4 && dug.size() > 4, "only " + holes.size() + " holes");
            BlockPos built = holes.removeLast();
            holes.forEach(p -> hole(level, p));
            level.setBlock(built, Blocks.OAK_PLANKS.defaultBlockState(), Block.UPDATE_ALL);
            for (BlockPos p : dug) {
                hole(level, p);
                s.streets.forEach(r -> r.dug(p));
            }
            // Also after the world has been closed.
            Site again = reopened(s, false);
            int turns = holes.size() * s.streets.size() * Roads.MEND + 200;
            double slowest = 0;
            for (int i = 0; i < turns; i++) {
                long t = System.nanoTime();
                roads.work(level, again, stage, clock++);
                slowest = Math.max(slowest, (System.nanoTime() - t) / 1e6);
            }
            Clayfolk.LOG.info("Streets of stage {}: {} holes filled, slowest turn {} ms", stage, holes.size(), slowest);
            for (BlockPos p : holes) {
                test.assertTrue(road(level, p), "still a hole at " + p);
                test.assertTrue(((MiniBlockEntity) level.getBlockEntity(p)).grid().count() * 2 >= looks.get(p).count(), "hardly mended at " + p);
            }
            for (BlockPos p : dug) test.assertTrue(level.getBlockState(p).isAir(), "laid again where a player dug it up at " + p);
            test.assertTrue(level.getBlockState(built).is(Blocks.OAK_PLANKS), "a player's block is gone");
            for (var e : whole.entrySet()) {
                BlockPos p = e.getKey();
                if (!p.equals(built) && !holes.contains(p) && !dug.contains(p)) test.assertTrue(level.getBlockState(p).equals(e.getValue()), e + " became " + level.getBlockState(p));
            }

            // In a world from before, any hole may be a player's. Later ones are not.
            BlockPos before = holes.getFirst(), after = holes.getLast();
            hole(level, before);
            Site old = reopened(again, true);
            for (int i = 0; i < turns; i++) roads.work(level, old, stage, clock++);
            test.assertTrue(level.getBlockState(before).isAir(), "filled an old hole");
            hole(level, after);
            for (int i = 0; i < turns; i++) roads.work(level, old, stage, clock++);
            test.assertTrue(level.getBlockState(before).isAir() && road(level, after), "does not tell old holes from new ones");
        }
        test.succeed();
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
        s.streets.forEach(r -> r.dug(dug)); // as the game tells them when a player breaks it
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
        List<BlockPos> gated = s.ring().columns.stream().map(Wall.Column::pos).filter(before::contains).toList();
        test.assertTrue(!gated.isEmpty(), "the wall does not meet the road");
        for (BlockPos p : gated) {
            test.assertTrue(Wall.isGate(level.getBlockState(p)), "the wall went over the road at " + p);
            test.assertTrue(level.getBlockEntity(p) instanceof MiniBlockEntity m && java.util.stream.IntStream.range(0, 16).anyMatch(i -> m.grid().get(i % 4, 0, i / 4) != null), "no road under the gate");
        }
        Set<BlockPos> now = roads(level, at, 44);
        now.addAll(gated);
        test.assertTrue(now.equals(before), "the wall changed the road");
        // Once the gate is gone the road is whole again.
        s.ring().columns.forEach(c -> Wall.remove(level, Wall.GREAT, c));
        test.assertTrue(roads(level, at, 44).equals(before), "the gate took the road with it");
        test.succeed();
    }

    @GameTest(maxTicks = 100)
    public void roadsJoinSettlements(GameTestHelper test) {
        Cities cities = Clayfolk.cities();
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, 9200, 6000, 110);
        WallTests.fill(level, at.offset(-20, 0, -14), 14, 1, 28, Blocks.DIRT);
        WallTests.fill(level, at.offset(30, 0, 0), 6, 4, 12, Blocks.OAK_PLANKS);
        WallTests.fill(level, at.offset(50, -1, -60), 7, 1, 120, Blocks.WATER); // a river
        Map<BlockPos, BlockState> before = WallTests.snapshot(level, at, 104);
        ServerPlayer p = test.makeMockServerPlayerInLevel();
        p.teleportTo(at.getX(), at.getY(), at.getZ() - 20);
        var zero = cities.place(0, 0);
        long x = (long) (at.getX() - zero.x), z = (long) (at.getZ() - zero.z);
        List<Highway> built = new ArrayList<>();
        Roads roads = new Roads(cities);
        List<Double> times = new ArrayList<>();
        for (int stage : new int[] {1, 3}) {
            var all = List.of(new CoreView.Brief(100_001, 0, x - 400, z, stage, 9, true), new CoreView.Brief(100_002, 0, x + 400, z, 4, 9, true));
            for (int i = 0; i < 400; i++) {
                double t = System.nanoTime();
                if (i % 10 == 0) roads.extend(level, built, all, List.of(), List.of());
                roads.tick(level, built);
                times.add((System.nanoTime() - t) / 1e6);
            }
            Set<BlockPos> laid = roads(level, at, 104);
            int stone = made(level, laid, Blocks.COBBLESTONE);
            test.assertTrue(stage == 1 ? stone == 0 : stone > 500, "stage " + stage + " has " + stone + " stone");
            for (BlockPos q : BlockPos.betweenClosed(at.offset(50, 0, -60), at.offset(56, 0, 59))) if (level.getBlockState(q).is(Blocks.LILY_PAD)) laid.add(q.immutable());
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
    public void roadsJoinFriendsOnly(GameTestHelper test) {
        var all = List.of(new CoreView.Brief(0, 0, 0, 0, 1, 9, true), new CoreView.Brief(1, 1, 300, 0, 3, 9, true), new CoreView.Brief(2, 2, 700, 0, 4, 9, true),
                new CoreView.Brief(3, 0, 310, 0, 0, 9, true), new CoreView.Brief(4, 0, 320, 0, 4, 9, false), new CoreView.Brief(5, 0, 5000, 0, 4, 9, true));
        test.assertTrue(Roads.pairs(all, List.of(), List.of()).isEmpty(), "a road to a rival");
        all = List.of(new CoreView.Brief(0, 2, 0, 0, 1, 9, true), all.get(1), new CoreView.Brief(2, 2, 700, 0, 4, 9, true), all.get(3), all.get(4), all.get(5));
        test.assertTrue(paired(all, List.of()).equals("[0-2:1]"), "friends got " + paired(all, List.of()));
        // The road was begun, and then one end was taken over.
        Highway h = new Highway(List.of(0L, 2L, 0L, 0L, 700L, 0L, 2L), Map.of(3, new Road(BlockPos.ZERO, List.of(), 1)), Map.of());
        all = List.of(new CoreView.Brief(0, 1, 0, 0, 3, 9, true), new CoreView.Brief(1, 1, 300, 0, 3, 9, true), all.get(2));
        test.assertTrue(paired(all, List.of(h)).equals("[0-1:3, 0-2:3]"), "after a takeover " + paired(all, List.of(h)));
        // One that was never begun, or whose end has moved away, is not kept.
        Highway none = new Highway(h.line, Map.of(), Map.of()), moved = new Highway(List.of(0L, 2L, 0L, 0L, 710L, 0L, 2L), h.legs, Map.of());
        test.assertTrue(paired(all, List.of(none, moved)).equals("[0-1:3]"), "kept " + paired(all, List.of(none, moved)));
        test.succeed();
    }

    @GameTest
    public void aTruceAllowsARoad(GameTestHelper test) {
        var all = List.of(new CoreView.Brief(0, 0, 0, 0, 2, 9, true), new CoreView.Brief(1, 1, 300, 0, 3, 9, true), new CoreView.Brief(2, 2, 5000, 0, 4, 9, true), new CoreView.Brief(3, 3, 0, 300, 0, 9, true));
        var truces = List.of(new CoreView.Truce(0, 1, 99), new CoreView.Truce(0, 2, 99), new CoreView.Truce(0, 3, 99));
        var lines = Roads.pairs(all, truces, List.of());
        test.assertTrue(lines.size() == 1 && lines.getFirst().a().id() == 0 && lines.getFirst().b().id() == 1, "too far, or only a camp: " + lines);
        // What was laid stays, but nobody adds to it once they fall out.
        Highway h = new Highway(List.of(0L, 1L, 0L, 0L, 300L, 0L, 0L, 1L), Map.of(3, new Road(BlockPos.ZERO, List.of(), 1)), Map.of());
        test.assertTrue(h.truce() && Roads.pairs(all, List.of(), List.of(h)).isEmpty(), "still building a road to a rival");
        test.assertTrue(Roads.pairs(all, truces, List.of(h)).size() == 1, "not taken up again");
        // By then they may have become one faction.
        all = List.of(all.get(0), new CoreView.Brief(1, 0, 300, 0, 3, 9, true));
        test.assertTrue(paired(all, List.of(h)).equals("[0-1:2]"), "friends got " + paired(all, List.of(h)));
        test.succeed();
    }

    private static String paired(List<CoreView.Brief> all, List<Highway> built) {
        return Roads.pairs(all, List.of(), built).stream().map(l -> l.a().id() + "-" + l.b().id() + ":" + l.tier()).toList().toString();
    }

    /** A pond in the way: lily pads at first, and then a floating bridge. */
    @GameTest(maxTicks = 100)
    public void roadsCrossWater(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, 9600, 6000, 40);
        WallTests.fill(level, at.offset(-5, -2, -20), 10, 2, 40, Blocks.WATER);
        Map<BlockPos, BlockState> before = WallTests.snapshot(level, at, 24);
        Wall.Surveyor land = new Wall.Surveyor(level, (x, z) -> Math.abs(z - at.getZ()) > 15 ? -1 : 0);
        test.assertTrue(land.path(at.offset(-15, 0, 0), at.offset(15, 0, 0), 3000) == null, "a wall on water");
        land = new Wall.Surveyor(level, (x, z) -> 0);
        land.narrow = true;
        List<BlockPos> way = land.path(at.offset(-15, 0, 0), at.offset(15, 0, 0), 3000);
        test.assertTrue(way != null && way.size() < 40, "no way across: " + way);
        Road r = new Road(at, way, Road.TRAIL);
        while (!r.finished()) test.assertTrue(r.lay(level, Faction.BRICK, false), "could not lay it");
        List<BlockPos> pads = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-5, 0, -20), at.offset(4, 0, 19))) if (level.getBlockState(p).is(Blocks.LILY_PAD)) pads.add(p.immutable());
        for (int x = -5; x < 5; x++) {
            int col = at.getX() + x;
            test.assertTrue(pads.stream().anyMatch(p -> p.getX() == col), "no pad at " + x);
        }
        // Soldiers on their way to a pit can still use it.
        test.assertTrue(new Route.Search(level, at.offset(-15, 0, 0), at.getX() + 15, at.getZ()).look(10_000_000_000L).found, "pads block the way");
        BlockPos taken = pads.get(pads.size() / 2);
        level.removeBlock(taken, false);
        for (int tier : new int[] {Road.GRAVEL, Road.STONE}) {
            r.improve(tier);
            while (!r.finished()) test.assertTrue(r.lay(level, Faction.BRICK, false), "could not build it");
        }
        test.assertTrue(level.getBlockState(taken).isAir(), "built where a player took a pad away");
        Set<BlockPos> bridge = roads(level, at, 24);
        bridge.removeIf(p -> level.getFluidState(p.below()).isEmpty());
        test.assertTrue(made(level, bridge, Blocks.SPRUCE_PLANKS) > 100 && made(level, bridge, Blocks.SPRUCE_LOG) > 30, "not a wooden bridge");
        test.assertTrue(made(level, bridge, Blocks.COBBLESTONE) == 0, "stone does not float");
        for (BlockPos p : pads) test.assertTrue(p.equals(taken) || road(level, p), "a pad left at " + p);
        BlockPos on = pads.getFirst();
        double feet = Ground.feet(level, on.getX() + 0.5, on.getZ() + 0.5, on.getY());
        test.assertTrue(feet > on.getY() && feet < on.getY() + 0.5, "they walk at " + feet + ", not on the deck");
        level.setBlockAndUpdate(taken, Blocks.AIR.defaultBlockState());
        test.assertTrue(new Route.Search(level, at.offset(-15, 0, 0), at.getX() + 15, at.getZ()).look(10_000_000_000L).open(level, Route.Pass.ANY), "the bridge blocks the way");
        for (var e : before.entrySet()) test.assertTrue(level.getBlockState(e.getKey()).equals(e.getValue()), "changed " + e);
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
    @GameTest(maxTicks = 3000, skyAccess = true)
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

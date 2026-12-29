package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.mini.MiniBlock;
import dev.clayfolk.mini.MiniBlockEntity;
import dev.clayfolk.mini.Piece;
import dev.clayfolk.test.Steps;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;

/** Long walls keep away from what players built, and crumble when nobody looks after them. */
public final class GreatWallTests {
    private static CoreView.Brief brief(int id, boolean alive) {
        return new CoreView.Brief(id, id, id * 1000, 0, 4, 50, alive, 0);
    }

    private static CoreView view(List<CoreView.LongWall> walls, CoreView.Brief... all) {
        return new CoreView(0, List.of(all), Map.of(), List.of(), walls, List.of(), List.of(), List.of(), List.of(), Set.of(), Map.of());
    }

    private static int pieces(ServerLevel level, BlockPos at, int r) {
        int n = 0;
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-r, -4, -r), at.offset(r, 6, r))) if (level.getBlockEntity(p) instanceof MiniBlockEntity m) for (int i = 0; i < 64; i++) if (piece(m, i) != null) n++;
        return n;
    }

    private static Piece piece(MiniBlockEntity m, int i) {
        return m.grid().get(i & 3, i >> 4, i >> 2 & 3);
    }

    @GameTest(maxTicks = 100)
    public void theyKeepAwayFromWhatPlayersBuilt(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, 6000, 12_400, 72);
        // A low wall of plain stone right across the line, which only the memory of who placed it gives away.
        Set<BlockPos> house = new HashSet<>();
        for (int dz = -3; dz <= 3; dz++) {
            int y = Ground.top(level, at.getX() + 3, at.getZ() + dz);
            BlockPos p = new BlockPos(at.getX() + 3, y == Ground.NONE ? at.getY() : y, at.getZ() + dz);
            level.setBlockAndUpdate(p, Blocks.STONE.defaultBlockState());
            Placed.add(level, p);
            house.add(p);
        }
        // And a torch in a mine far below, which bothers nobody.
        BlockPos deep = at.offset(-25, -30, 0);
        level.setBlockAndUpdate(deep, Blocks.TORCH.defaultBlockState());
        test.assertTrue(Placed.columns(level, deep.getX() >> 4, deep.getZ() >> 4).isEmpty(), "a torch down in a mine counts");
        List<LongWall> built = new ArrayList<>();
        LongWall w = TravelTests.wall(test, new Walls(Clayfolk.cities()), built, at);
        int all = 0;
        Set<Integer> across = new HashSet<>();
        for (LongWall.Stretch s : w.stretches) {
            List<Wall.Column> columns = new ArrayList<>(s.wall);
            columns.addAll(s.columns);
            for (Wall.Column c : columns) {
                all++;
                across.add(c.pos().getX() - at.getX());
                for (BlockPos p : house) {
                    int far = Math.max(Math.abs(p.getX() - c.pos().getX()), Math.abs(p.getZ() - c.pos().getZ()));
                    test.assertTrue(far > GreatWall.AWAY, "a wall " + far + " blocks from somebody's house");
                }
            }
        }
        for (int dx = -30; dx <= 30; dx++) test.assertTrue(across.contains(dx), "a hole at " + dx + " of " + all);
        for (BlockPos p : house) test.assertTrue(level.getBlockState(p).is(Blocks.STONE), "the house has changed");
        test.succeed();
    }

    @GameTest(maxTicks = 100)
    public void abandonedOnesCrumble(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, 6400, 12_400, 72);
        List<LongWall> built = new ArrayList<>();
        LongWall w = TravelTests.wall(test, new Walls(Clayfolk.cities()), built, at);
        var ops = com.mojang.serialization.JsonOps.INSTANCE;
        LongWall again = LongWall.CODEC.parse(ops, LongWall.CODEC.encodeStart(ops, w).getOrThrow()).getOrThrow();
        test.assertTrue(again.stretches.getFirst().wall.equals(w.stretches.getFirst().wall) && !again.stretches.getFirst().wall.isEmpty(), "forgot where it stands");

        int whole = pieces(level, at, 45), columns = w.stretches.stream().mapToInt(s -> s.wall.size()).sum();
        GreatWall weather = new GreatWall();
        for (int t = 0; t < 2000; t++) weather.weather(level, built, t * 200L);
        test.assertTrue(pieces(level, at, 45) == whole, "a wall that is looked after crumbles");

        // Somebody has made one part of it their own.
        Wall.Column mine = w.stretches.getFirst().wall.get(5);
        Placed.add(level, mine.pos());
        Map<Integer, Piece> before = new java.util.HashMap<>();
        MiniBlockEntity kept = (MiniBlockEntity) level.getBlockEntity(mine.pos());
        for (int i = 0; i < 64; i++) before.put(i, piece(kept, i));

        w.left = true;
        RandomSource random = RandomSource.create(5);
        int last = whole;
        for (int day = 1; day <= 12; day++) {
            for (int i = 0; i < 120; i++) GreatWall.wear(level, w, 200, random);
            int now = pieces(level, at, 45);
            test.assertTrue(now < last, "nothing fell on day " + day);
            if (day == 1) test.assertTrue(now > whole * 0.75, "too fast: " + now + " of " + whole);
            if (day == 12) test.assertTrue(now < whole * 0.6 && now > whole * 0.05, "after 12 days: " + now + " of " + whole);
            last = now;
        }
        for (LongWall.Stretch s : w.stretches) for (Wall.Column c : s.wall) {
            boolean[] under = new boolean[16];
            java.util.Arrays.fill(under, true);
            for (int up = 0; up < 3; up++) {
                for (int i = 0; i < 64; i++) {
                    boolean is = level.getBlockEntity(c.pos().above(up)) instanceof MiniBlockEntity m && piece(m, i) != null;
                    test.assertTrue(!is || under[i & 15], "a piece hangs in the air at " + c.pos().above(up));
                    under[i & 15] = is;
                }
            }
        }
        for (int i = 0; i < 64; i++) test.assertTrue(java.util.Objects.equals(before.get(i), piece(kept, i)), "somebody's part has crumbled");
        Clayfolk.LOG.info("After 12 days {} of {} pieces are left", last, whole);
        // In the end there is only that part.
        for (int i = 0; i < 400; i++) GreatWall.wear(level, w, GreatWall.WEATHER, random);
        int left = w.stretches.stream().mapToInt(s -> s.wall.size()).sum();
        test.assertTrue(left >= 1 && left < columns / 10, left + " of " + columns + " columns are still there");
        test.succeed();
    }

    @GameTest(maxTicks = 100)
    public void friendsOfAnyColourKeepTheirPaths(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, 6800, 12_400, 40);
        Site s = WallTests.site(at);
        BlockPos from = new BlockPos(at.getX(), Ground.top(level, at.getX(), at.getZ() - 15), at.getZ() - 15);
        Route way = null;
        Route.Search look = new Route.Search(level, from, at.getX(), at.getZ() + 15, new Route.Pass(f -> true, k -> true, Walls.around(List.of(), List.of(), net.minecraft.world.phys.Vec3.atBottomCenterOf(at), x -> true, x -> true)));
        for (int i = 0; i < 8 && way == null; i++) way = look.look(10_000_000_000L);
        test.assertTrue(way != null && way.found, "no way");
        s.routes.put(1, way);
        Wall.Column on = null, off = new Wall.Column(at.offset(25, 0, 0), 0);
        for (int dx = -20; dx <= 20; dx++) if (way.passes(at.getX() + dx + 0.5, at.getZ() + 0.5)) on = new Wall.Column(at.offset(dx, 0, 0), 0);
        test.assertTrue(on != null, "the path goes nowhere near");
        test.assertTrue(GreatWall.crossed(List.of(s), x -> true, on) && !GreatWall.crossed(List.of(s), x -> true, off), "a gate in the wrong place");
        test.assertTrue(!GreatWall.crossed(List.of(s), x -> false, on), "a gate for strangers");
        test.succeed();
    }

    @GameTest
    public void onlyWallsNobodyWantsAreLeft(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        var p = test.makeMockServerPlayerInLevel();
        CoreView.LongWall link = new CoreView.LongWall(0, 0, 1, 0, 0, 1000, 0, 10, 100, 0);
        LongWall w = new LongWall(LongWall.line(link), List.of(), Map.of());
        BlockPos near = p.blockPosition(), far = near.offset(3000, 0, 0);
        test.assertTrue(!GreatWall.abandoned(level, w, view(List.of(link), brief(0, true), brief(1, true))), "still being built");
        test.assertTrue(GreatWall.abandoned(level, w, view(List.of(link), brief(0, false), brief(1, true))), "the city is gone");
        // The core forgets half a wall towards somebody who is no friend any more. But it only tells about those near players.
        CoreView none = view(List.of(), brief(0, true), brief(1, true));
        w.stretches.add(new LongWall.Stretch(far, far, List.of(), List.of(), Set.of(), List.of()));
        test.assertTrue(!GreatWall.abandoned(level, w, none), "nobody can know that from here");
        w.stretches.add(new LongWall.Stretch(near, near, List.of(), List.of(), Set.of(), List.of()));
        test.assertTrue(GreatWall.abandoned(level, w, none), "nobody goes on with it");
        test.assertTrue(GreatWall.wanted(none, link) && !GreatWall.wanted(view(List.of(link), brief(0, false), brief(1, true)), link), "the dead build on");
        Steps.leave(p);
        test.succeed();
    }
}

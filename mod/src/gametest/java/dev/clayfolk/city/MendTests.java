package dev.clayfolk.city;

import com.mojang.serialization.JsonOps;
import dev.clayfolk.Clayfolk;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;

/** Holes in walls: the core hears of each once, and they are filled as builders bring what it takes. */
public final class MendTests {
    /** Pieces in the wall, as the core counts them. */
    private static final int ALL = 1000;
    private long clock;

    private static CoreView.City city(long broken) {
        return new CoreView.City(-7, 1, 0, 0, Wall.STONE, 0, false, 30, 0, 0, 0, 0, 0, 0, true, null, false, List.of(), List.of(), List.of(),
                new CoreView.Wall(Wall.STONE, ALL, ALL, 0, 0, ALL, broken), new CoreView.Status(80, 100, 100, 100, 50, 100, "grow"), Map.of(), CoreView.Gems.NONE, null, null);
    }

    /** Looks all the way round, and longer, with that much still to be brought. Returns what the core was told. */
    private int round(ServerLevel level, Walls walls, Site s, long broken) {
        int told = 0;
        for (int i = 0; i < s.ring().columns.size() * 5 + Walls.WAIT + 50; i++) told += walls.work(level, s, city(broken + told), clock++);
        return told;
    }

    private static long holes(ServerLevel level, Ring r) {
        return r.columns.stream().filter(c -> Wall.holed(level, r.tier, c)).count();
    }

    @GameTest(maxTicks = 200)
    public void holesArePaidFor(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, 7600, 6000, 48);
        Site s = WallTests.site(at);
        Walls walls = new Walls(Clayfolk.cities());
        WallTests.build(test, () -> walls.work(level, s, city(0), clock++), () -> s.ring() != null && s.ring().finished());
        Ring r = s.ring();
        int n = r.columns.size();
        test.assertTrue(round(level, walls, s, 0) == 0 && r.gaps.isEmpty(), "a new wall has holes");

        // A gate, and three more in different places.
        int gate = r.gates().getFirst().columns.getFirst();
        List<Integer> hit = List.of(gate, (gate + 7) % n, (gate + 8) % n, (gate + n / 2 + 3) % n);
        for (int i : hit) Wall.remove(level, r.tier, r.columns.get(i));
        int told = round(level, walls, s, 0);
        test.assertTrue(Math.abs(told - 4.0 * ALL / n) <= 1, "told of " + told + " pieces for 4 of " + n + " columns");
        test.assertTrue(holes(level, r) == 4 && r.gaps.size() == 4, holes(level, r) + " holes left before anyone brought anything, " + r.gaps);

        // Saved and loaded it still knows, and does not ask twice.
        Ring back = Ring.CODEC.parse(JsonOps.INSTANCE, Ring.CODEC.encodeStart(JsonOps.INSTANCE, r).getOrThrow()).getOrThrow();
        test.assertTrue(back.gaps.equals(r.gaps), "forgot " + r.gaps + " for " + back.gaps);
        test.assertTrue(round(level, walls, s, told) == 0 && holes(level, r) == 4, "asked twice, or mended for nothing");

        // Half of it, then the rest.
        test.assertTrue(round(level, walls, s, told / 2) == 0 && holes(level, r) == 2, holes(level, r) + " holes left with half of it there");
        test.assertTrue(round(level, walls, s, 0) == 0 && holes(level, r) == 0 && r.gaps.isEmpty(), holes(level, r) + " holes left with all of it there");
        test.assertTrue(Wall.isGate(level.getBlockState(r.columns.get(gate).pos())), "the gate was not hung again");

        // What someone put back by hand is no hole any more.
        Wall.remove(level, r.tier, r.columns.get(gate + 7 < n ? gate + 7 : 7));
        told = round(level, walls, s, 0);
        level.setBlockAndUpdate(r.columns.get(gate + 7 < n ? gate + 7 : 7).pos(), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
        round(level, walls, s, told);
        test.assertTrue(told > 0 && r.gaps.isEmpty(), "still wants to fill " + r.gaps);
        test.succeed();
    }

    private static int broken(ServerLevel level, LongWall w) {
        int n = 0;
        for (LongWall.Stretch s : w.stretches) for (int i = 0; i < s.size(); i++) if (Wall.holed(level, Wall.GREAT, s.column(i))) n++;
        return n;
    }

    private static int gaps(LongWall w) {
        return w.stretches.stream().mapToInt(s -> s.gaps.size()).sum();
    }

    /** Looks at all of a long wall, and longer, with that much still to be brought. */
    private int look(ServerLevel level, LongWall w, long broken) {
        int[] told = {0};
        for (int i = 0; i < 60; i++) {
            List<Long> l = w.line;
            CoreView.LongWall v = new CoreView.LongWall(w.owner(), w.faction, w.other(), l.get(2), l.get(3), l.get(4), l.get(5), 960, 960, broken + told[0]);
            LongMend.work(level, Clayfolk.cities(), List.of(w), List.of(v), clock += 10, (city, to, pieces) -> told[0] += pieces);
        }
        return told[0];
    }

    /** What could not go up as nobody was near is paid for already, so the city hears nothing of it. */
    @GameTest(maxTicks = 100)
    public void whatWasLeftOutOfALongWallGoesUpLater(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, 7400, 15_600, 72);
        LongWall w = TravelTests.wall(test, new Walls(Clayfolk.cities()), new ArrayList<>(), at);
        int none = broken(level, w);
        LongWall.Stretch s = w.stretches.getFirst();
        for (int i = 4; i < 9; i++) {
            Wall.remove(level, Wall.GREAT, s.column(i));
            Walls.later(s, s.column(i));
        }
        test.assertTrue(broken(level, w) == none + 5 && gaps(w) == 5, gaps(w) + " of 5 are remembered");
        int told = look(level, w, 0);
        test.assertTrue(broken(level, w) == none && gaps(w) == 0, broken(level, w) + " holes instead of " + none);
        test.assertTrue(told == 0, "they paid " + told + " pieces for it a second time");
        test.succeed();
    }

    /** The same for a wall in the open country, which is 80 blocks long, so 12 pieces a block. */
    @GameTest(maxTicks = 100)
    public void holesInLongWallsArePaidFor(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, 7400, 12_400, 72);
        LongWall w = TravelTests.wall(test, new Walls(Clayfolk.cities()), new ArrayList<>(), at);
        // Its last tower belongs to whatever comes next, and here nothing does.
        int none = broken(level, w);
        test.assertTrue(none <= 1 && look(level, w, 0) == 0 && gaps(w) == 0, "a new wall has " + none + " holes, " + gaps(w) + " known");

        LongWall.Stretch s = w.stretches.stream().filter(x -> !x.columns.isEmpty()).findFirst().orElseThrow();
        List<Integer> hit = List.of(3, 4, 9, s.wall.size());
        for (int i : hit) Wall.remove(level, Wall.GREAT, s.column(i));
        Wall.unhang(level, Wall.GREAT, s.columns.getFirst());
        test.assertTrue(broken(level, w) == 4 + none, "4 holes make " + broken(level, w));
        int told = look(level, w, 0);
        test.assertTrue(told == 48 && s.gaps.equals(new TreeSet<>(hit)), "told of " + told + " pieces, for " + s.gaps);
        test.assertTrue(broken(level, w) == 4 + none, "mended before anyone brought anything");

        LongWall back = LongWall.CODEC.parse(JsonOps.INSTANCE, LongWall.CODEC.encodeStart(JsonOps.INSTANCE, w).getOrThrow()).getOrThrow();
        test.assertTrue(back.stretches.get(w.stretches.indexOf(s)).gaps.equals(s.gaps) && look(level, back, told) == 0, "forgot what was asked for");

        test.assertTrue(look(level, w, 24) == 0 && broken(level, w) == 2 + none, broken(level, w) + " holes left with half of it there");
        test.assertTrue(look(level, w, 0) == 0 && broken(level, w) == none && gaps(w) == 0, broken(level, w) + " holes left with all of it there");
        test.assertTrue(Wall.isGate(level.getBlockState(s.columns.getFirst().pos())), "the gate was not hung again");

        // Nobody mends one that is left.
        w.left = true;
        Wall.remove(level, Wall.GREAT, s.column(3));
        test.assertTrue(look(level, w, 0) == 0 && gaps(w) == 0 && broken(level, w) == 1 + none, "an abandoned wall is looked after");
        test.succeed();
    }
}

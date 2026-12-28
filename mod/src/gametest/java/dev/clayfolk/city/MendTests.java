package dev.clayfolk.city;

import com.mojang.serialization.JsonOps;
import dev.clayfolk.Clayfolk;
import java.util.List;
import java.util.Map;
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
}

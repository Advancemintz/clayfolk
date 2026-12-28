package dev.clayfolk.city;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;

/** Walls that go up and down with the ground. */
public final class StepTests {
    /** A wall that turns now and then, over ground with steps of up to {@code most} blocks. */
    private static List<Wall.Column> over(Random random, int most, boolean turns) {
        List<BlockPos> path = new ArrayList<>();
        BlockPos p = new BlockPos(0, 100, 0);
        for (int i = 0; i < 80; i++) {
            path.add(p);
            int up = random.nextInt(3) > 0 ? 0 : random.nextInt(2 * most + 1) - most;
            p = turns && random.nextInt(3) == 0 ? p.offset(0, up, 1) : p.offset(1, up, 0);
        }
        return Wall.join(path, false);
    }

    /** One of the places where a wall goes up most over a few blocks, away from the ones before it. */
    static BlockPos steepest(Ring r, int nth) {
        List<BlockPos> found = new ArrayList<>();
        while (found.size() <= nth) {
            BlockPos best = null;
            int most = -1;
            for (int i = 4; i + 4 < r.columns.size(); i++) {
                BlockPos p = r.columns.get(i).pos();
                int up = 0;
                for (int k = -4; k < 4; k++) up += r.columns.get(i + k).pos().distManhattan(r.columns.get(i + k + 1).pos()) == 2 ? 1 : 0;
                if (up <= most || found.stream().anyMatch(f -> f.closerThan(p, 14))) continue;
                most = up;
                best = p;
            }
            found.add(best);
        }
        return found.get(nth);
    }

    /** The highest cell of its body, in quarters, leaving out what stands on the edge. */
    private static int top(int tier, Wall.Column c, int x, int z) {
        return c.pos().getY() * 4 + (tier == Wall.GREAT ? 5 : 4) + Wall.lift(tier, c, x, z);
    }

    /** From cell to cell it goes up or down a quarter at most, unless there is a tower. */
    @GameTest
    public void topsGoInQuarterSteps(GameTestHelper test) {
        int stairs = 0;
        for (int i = 0; i < 400; i++) {
            List<Wall.Column> wall = over(new Random(i), 1 + i % 5, i % 2 == 0);
            Wall.steps(wall, false);
            for (int k = 0; k + 1 < wall.size(); k++) {
                Wall.Column a = wall.get(k), b = wall.get(k + 1);
                test.assertTrue(Math.abs(a.pos().getY() - b.pos().getY()) < 4 || a.tower() && b.tower(), "no towers at a cliff, wall " + i);
                if (a.tower() || b.tower()) continue;
                boolean east = b.pos().getX() > a.pos().getX();
                for (int c = 0; c < 4; c++) {
                    int up = top(Wall.GREAT, b, east ? 0 : c, east ? c : 0) - top(Wall.GREAT, a, east ? 3 : c, east ? c : 3);
                    // Around a corner it is steeper on the inside, where there is less room.
                    test.assertTrue(Math.abs(up) <= (i % 2 == 0 ? 3 : 1), "a step of " + up + " after column " + k + " of wall " + i);
                }
                if (i % 2 == 0) continue;
                for (int c = 0; c < 3; c++) {
                    int up = top(Wall.GREAT, a, c + 1, 1) - top(Wall.GREAT, a, c, 1);
                    test.assertTrue(Math.abs(up) <= 1, "a step of " + up + " in column " + k + " of wall " + i);
                    if (up != 0) stairs++;
                }
            }
        }
        test.assertTrue(stairs > 1000, "only " + stairs + " steps");
        test.succeed();
    }

    /** Every wall stands on the ground, has no holes and is never lower than on flat land, and seldom much higher. */
    @GameTest
    public void nothingFloats(GameTestHelper test) {
        for (int i = 0; i < 200; i++) {
            List<Wall.Column> flat = over(new Random(i), 1 + i % 5, i % 2 == 0), wall = new ArrayList<>(flat);
            Wall.steps(wall, false);
            int towers = 0;
            for (int k = 0; k < wall.size(); k++) {
                Wall.Column c = wall.get(k);
                if (c.tower()) towers++;
                for (int tier = Wall.FENCE; tier <= Wall.GREAT; tier++) {
                    for (int x = 0; x < 4; x++) {
                        for (int z = 0; z < 4; z++) {
                            int high = 0;
                            for (int y = 0; y < 40; y++) if (Wall.cell(tier, c, x, y, z) != 0) high = y + 1;
                            boolean usual = Wall.cell(tier, flat.get(k), x, 0, z) != 0;
                            test.assertTrue(high <= 10 + 14, "wall " + i + " is " + high + " quarters high");
                            if (tier == Wall.FENCE) continue;
                            test.assertTrue(!usual || high >= (tier == Wall.EARTH ? 3 : tier == Wall.STONE ? 4 : 5), "wall " + i + " is only " + high + " quarters high");
                            for (int y = 0; y < high; y++) test.assertTrue(Wall.cell(tier, c, x, y, z) != 0, "a hole in wall " + i + ", column " + k);
                        }
                    }
                }
            }
            test.assertTrue(i % 5 > 0 || towers == 0, towers + " towers where the ground hardly rises");
        }
        test.succeed();
    }

    /** What stands on flat land, and what was saved before, looks as it always did. */
    @GameTest
    public void flatWallsStayAsTheyWere(GameTestHelper test) {
        List<Wall.Column> flat = Wall.join(BlockPos.betweenClosedStream(0, 100, 0, 12, 100, 0).map(BlockPos::immutable).toList(), false), wall = new ArrayList<>(flat);
        Wall.steps(wall, false);
        test.assertTrue(wall.equals(flat), "changed: " + wall);
        test.succeed();
    }
}

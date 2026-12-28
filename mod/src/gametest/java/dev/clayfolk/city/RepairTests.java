package dev.clayfolk.city;

import dev.clayfolk.mini.MiniBlockEntity;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;

/** Broken homes and walls are put back, but only as fast as the core pays for them. */
public final class RepairTests {
    private static int standing(ServerLevel level, Site s) {
        int n = 0;
        for (BlockPos p : WallTests.minis(level, s.center, 24)) if (level.getBlockEntity(p) instanceof MiniBlockEntity m) n += m.grid().count();
        return n;
    }

    private static int turns(ServerLevel level, Site s, long damage, int ticks) {
        int lost = 0;
        for (int i = 0; i < ticks; i++) lost += Repair.work(level, s, damage, i);
        return lost;
    }

    @GameTest(maxTicks = 100)
    public void aSmashedHomeIsRebuilt(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        Site s = RoadTests.village(level, WallTests.country(test, 7000, 7000, 40));
        int whole = standing(level, s), up = s.piecesUp();
        test.assertTrue(turns(level, s, 0, 200) == 0 && standing(level, s) == whole, "found fault with whole homes");
        Site.Building b = s.buildings.getFirst();
        for (BlockPos p : BlockPos.betweenClosed(b.corner, b.corner.offset(3, 3, 3))) if (level.getBlockEntity(p) instanceof MiniBlockEntity) level.removeBlock(p, false);
        int gone = whole - standing(level, s);
        BlockPos own = b.corner.offset(1, 0, 1);
        level.setBlockAndUpdate(own, Blocks.CHEST.defaultBlockState());
        int inside = b.done - gone;
        test.assertTrue(gone > 100, "only " + gone + " gone");
        int lost = Repair.broken(level, s, b.corner);
        test.assertTrue(lost > 0 && lost <= gone / Builder.PIECES_PER_CLAY && s.piecesUp() < up, lost + " clay for " + gone + " pieces");
        turns(level, s, lost + 1, 2000);
        test.assertTrue(standing(level, s) == whole - gone, "built without clay");
        turns(level, s, lost / 2, 4000);
        int half = standing(level, s);
        test.assertTrue(half > whole - gone && half < whole - gone / 4, "half the clay made " + half + " of " + whole);
        turns(level, s, 0, 4000);
        test.assertTrue(level.getBlockState(own).is(Blocks.CHEST), "a player's chest is gone");
        level.removeBlock(own, false);
        turns(level, s, 0, 6000);
        test.assertTrue(standing(level, s) == whole && s.piecesUp() == up && inside == 0, standing(level, s) + " of " + whole + " back, " + s.piecesUp() + " of " + up + " known");
        test.succeed();
    }

    @GameTest(maxTicks = 100)
    public void raidersWreckHomes(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        Site s = RoadTests.village(level, WallTests.country(test, 7300, 7000, 40));
        int whole = standing(level, s);
        s.razed = whole / 5;
        test.assertTrue(turns(level, s, whole / 5, 400) == 0, "the core was told what it knew already");
        test.assertTrue(s.razed == 0 && standing(level, s) == whole - whole / 5, standing(level, s) + " of " + whole + " left");
        // Remembered with the world, and more than there is does no harm.
        var json = Site.CODEC.encodeStart(com.mojang.serialization.JsonOps.INSTANCE, s).getOrThrow();
        Site again = Site.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, json).getOrThrow();
        test.assertTrue(again.piecesUp() == s.piecesUp() && again.current().gaps.equals(s.current().gaps), "saved as " + json);
        turns(level, again, 0, 6000);
        test.assertTrue(standing(level, s) == whole, standing(level, s) + " of " + whole + " mended");
        again.razed = 1 << 20;
        turns(level, again, 1 << 20, 2000);
        test.assertTrue(again.razed == 0 && standing(level, s) > whole / 4, "nothing left but " + standing(level, s));
        test.succeed();
    }

    @GameTest(maxTicks = 100)
    public void aHoleInTheWallIsFilled(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, 7600, 7000, 48);
        Site s = WallTests.site(at);
        Walls walls = new Walls(dev.clayfolk.Clayfolk.cities());
        long[] clock = {0};
        Runnable turn = () -> walls.work(level, s, WallTests.city(Wall.STONE, 100), clock[0]++);
        WallTests.build(test, turn, () -> s.ring() != null && s.ring().finished());
        int whole = standingAll(level, at);
        int k = 0;
        for (Wall.Column c : s.ring().columns) if (!c.gate() && k++ % 20 < 3) for (int y = 0; y < 3; y++) level.removeBlock(c.pos().above(y), false);
        int holed = standingAll(level, at);
        // Once around to find them all, a wait for the core, and the last of them.
        for (int i = 0; i < s.ring().columns.size() * 5 + Walls.WAIT + 50; i++) turn.run();
        test.assertTrue(holed < whole && standingAll(level, at) == whole, whole + " pieces, " + holed + " with holes, then " + standingAll(level, at));
        test.succeed();
    }

    private static int standingAll(ServerLevel level, BlockPos at) {
        int n = 0;
        for (BlockPos p : WallTests.minis(level, at, 44)) if (level.getBlockEntity(p) instanceof MiniBlockEntity m) n += m.grid().count();
        return n;
    }
}

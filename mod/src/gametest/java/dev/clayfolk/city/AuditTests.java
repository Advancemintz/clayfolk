package dev.clayfolk.city;

import dev.clayfolk.mini.MiniContent;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** Things that were found wrong when the whole mod was looked over, so that they stay right. */
public final class AuditTests {
    @GameTest
    public void valuablesAreNotBuildingBlocks(GameTestHelper test) {
        for (Block b : List.of(Blocks.STONE, Blocks.COBBLESTONE, Blocks.DEEPSLATE_BRICKS, Blocks.OAK_LOG, Blocks.OAK_PLANKS, Blocks.POLISHED_ANDESITE, Blocks.BRICKS)) {
            test.assertTrue(Cities.useful(b), "no use for " + b);
        }
        for (Block b : List.of(Blocks.DIAMOND_BLOCK, Blocks.GOLD_BLOCK, Blocks.IRON_BLOCK, Blocks.EMERALD_BLOCK, Blocks.NETHERITE_BLOCK, Blocks.LAPIS_BLOCK, Blocks.COAL_BLOCK,
                Blocks.RAW_GOLD_BLOCK, Blocks.DIAMOND_ORE, Blocks.DEEPSLATE_GOLD_ORE, Blocks.ANCIENT_DEBRIS)) {
            test.assertTrue(!Cities.useful(b), "takes " + b + " for plain stone");
        }
        test.succeed();
    }

    @GameTest
    public void whoeverIsInsideMayLeave(GameTestHelper test) {
        for (boolean night : new boolean[] {false, true}) {
            for (var r : new CoreView.Relation[] {null, new CoreView.Relation("kill", "", -50, 0, 0), new CoreView.Relation("drive_off", "", -20, 0, 0), new CoreView.Relation("watch", "", -10, 0, 0)}) {
                test.assertTrue(Gates.welcome(r, night, true), "locked in: " + r);
                test.assertTrue(r == null || !Gates.welcome(r, night, false), "let in: " + r);
            }
        }
        test.succeed();
    }

    /** A house goes somewhere else than where a player has laid a floor. */
    @GameTest(maxTicks = 200)
    public void housesKeepAwayFromWhatPlayersBuilt(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, 6400, 15_600, 48);
        Site s = WallTests.site(at);
        Site.Building before = Builder.place(level, s, at, 22, Blueprint.newest("hut"), 5);
        test.assertTrue(before != null, "no room at all");
        int w = before.blueprint().blocksX(before.turns), d = before.blueprint().blocksZ(before.turns);
        // It is of plain stone, level with the ground, so nothing but the memory of who laid it tells.
        BlockPos floor = before.corner.offset(w / 2, -1, d / 2);
        level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        test.assertTrue(Builder.place(level, s, at, 22, before.plan, 5).corner.equals(before.corner), "stone from the wild is in their way");
        Placed.add(level, floor);
        Site.Building after = Builder.place(level, s, at, 22, before.plan, 5);
        test.assertTrue(after != null, "no other place");
        int x = floor.getX() - after.corner.getX(), z = floor.getZ() - after.corner.getZ();
        test.assertTrue(x < -1 || z < -1 || x > after.blueprint().blocksX(after.turns) || z > after.blueprint().blocksZ(after.turns), "a house on somebody's floor, at " + x + " " + z);
        test.succeed();
    }

    /** Only what is part of their town is theirs, also if a player has added something to it. */
    @GameTest(maxTicks = 200)
    public void whatIsTheirs(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, 6000, 15_600, 48);
        Site s = WallTests.site(at);
        Site.Building b = Builder.place(level, s, at, 22, Blueprint.newest("hut"), 5);
        s.buildings.add(b);
        Builder.raise(level, s, b, b.blueprint().parts().size(), false, Long.MAX_VALUE);
        BlockPos wall = BlockPos.betweenClosedStream(b.corner, b.corner.offset(b.blueprint().blocksX(b.turns) - 1, 1, b.blueprint().blocksZ(b.turns) - 1))
                .filter(p -> level.getBlockState(p).is(MiniContent.MINI_BLOCK)).findFirst().orElseThrow().immutable();
        BlockPos mine = at.offset(3, 0, 3);
        for (BlockPos p : List.of(wall, mine)) Placed.add(level, p);
        test.assertTrue(s.owns(at) && s.owns(wall) && !s.owns(mine) && !s.owns(wall.above(6)), "they do not know what is theirs");
        // Whose it was is still known once the block is gone.
        level.setBlockAndUpdate(mine, Blocks.OAK_PLANKS.defaultBlockState());
        level.removeBlock(mine, false);
        test.assertTrue(Placed.was(level, mine) && !Placed.is(level, mine) && !Placed.was(level, mine.above()), "nobody remembers who put it there");
        test.succeed();
    }
}

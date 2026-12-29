package dev.clayfolk.city;

import dev.clayfolk.folk.CompanionItem;
import dev.clayfolk.folk.FolkContent;
import dev.clayfolk.folk.Rider;
import dev.clayfolk.folk.SoldierMob;
import dev.clayfolk.under.CrackBlock;
import dev.clayfolk.under.UnderContent;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Seeps in the Overworld: the patch of clay, the vein under it, the well at its end, and who comes up there. */
public final class SeepTests {
    /** Far from everything, so that nothing else is under or over it. */
    private static final BlockPos HERE = new BlockPos(30_000, 200, -30_000), THERE = new BlockPos(30_400, 200, -30_000);
    private static final int HALF = 22;

    /** A block of stone in the sky, with its top at {@code middle} and this deep. The land around is brought in first. */
    private static void stone(ServerLevel level, BlockPos middle, int deep) {
        for (int cx = middle.getX() - 48 >> 4; cx <= middle.getX() + 48 >> 4; cx++) {
            for (int cz = middle.getZ() - 48 >> 4; cz <= middle.getZ() + 48 >> 4; cz++) level.setChunkForced(cx, cz, true);
        }
        for (int cx = middle.getX() - 48 >> 4; cx <= middle.getX() + 48 >> 4; cx++) {
            for (int cz = middle.getZ() - 48 >> 4; cz <= middle.getZ() + 48 >> 4; cz++) level.getChunk(cx, cz);
        }
        BlockState stone = Blocks.STONE.defaultBlockState();
        for (BlockPos p : BlockPos.betweenClosed(middle.offset(-HALF, -deep + 1, -HALF), middle.offset(HALF, 0, HALF))) level.setBlock(p, stone, Block.UPDATE_CLIENTS);
        // And room to walk on around it.
        for (BlockPos p : BlockPos.betweenClosed(middle.offset(-2 * HALF, 0, -2 * HALF), middle.offset(2 * HALF, 0, 2 * HALF))) level.setBlock(p, stone, Block.UPDATE_CLIENTS);
    }

    private static void letGo(ServerLevel level, BlockPos middle) {
        for (int cx = middle.getX() - 48 >> 4; cx <= middle.getX() + 48 >> 4; cx++) {
            for (int cz = middle.getZ() - 48 >> 4; cz <= middle.getZ() + 48 >> 4; cz++) level.setChunkForced(cx, cz, false);
        }
    }

    private static boolean vein(BlockState s) {
        return s.is(Blocks.CLAY) || s.is(UnderContent.STREAKED_CLAY) || s.is(UnderContent.UMBER) || s.is(UnderContent.SEEP);
    }

    /**
     * A seep is laid with a vein that can be followed from it to the room at its foot, where a player can stand in front
     * of the crack. A floor that somebody laid right across its way is left alone. Those who come up there walk away
     * from it, and remember it when they are picked up.
     */
    @GameTest(maxTicks = 700)
    public void aVeinJoinsASeepToItsWell(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        stone(level, HERE, 96);
        // Somebody's floor, deeper than anything of theirs may be near a seep, and all the way across.
        int floor = HERE.getY() - Seeps.APART - 4;
        for (BlockPos p : BlockPos.betweenClosed(HERE.getX() - HALF, floor, HERE.getZ() - HALF, HERE.getX() + HALF, floor, HERE.getZ() + HALF)) Placed.add(level, p.immutable());
        Seeps.Laying laying = new Seeps.Laying(level, 7, HERE, List.of());
        Seeps.Laid laid = null;
        for (int i = 0; i < 200 && laid == null && !laying.failed; i++) laid = laying.look(50_000_000);
        test.assertTrue(laid != null, "no seep was laid on open stone");
        BlockPos seep = laid.top().below(), front = laid.crack().relative(laid.facing());
        test.assertTrue(level.getBlockState(seep).is(UnderContent.SEEP) && level.getBlockState(laid.top()).isAir(), "no seep at the top, but " + level.getBlockState(seep));
        test.assertTrue(Math.hypot(seep.getX() - HERE.getX(), seep.getZ() - HERE.getZ()) < 14, "the seep came up far from where it was to be: " + seep);
        BlockState crack = level.getBlockState(laid.crack());
        test.assertTrue(crack.is(UnderContent.CRACK) && crack.getValue(CrackBlock.FACING) == laid.facing(), "no crack in the wall, but " + crack);
        int down = seep.getY() - laid.crack().getY();
        test.assertTrue(down >= Seeps.DEEP && down <= Seeps.DEEP + Seeps.DEEPER, "the well is " + down + " blocks down");
        for (int h = 0; h < 3; h++) test.assertTrue(level.getBlockState(front.above(h)).isAir(), "no room to stand in front of the crack");
        test.assertTrue(level.getBlockState(front.below()).isSolidRender() && level.getBlockState(laid.crack().above()).isSolidRender(), "the well has no floor, or the crack no wall over it");
        // Somebody's floor is as it was.
        for (BlockPos p : BlockPos.betweenClosed(HERE.getX() - HALF, floor, HERE.getZ() - HALF, HERE.getX() + HALF, floor, HERE.getZ() + HALF)) {
            test.assertTrue(level.getBlockState(p).is(Blocks.STONE), "a block that somebody laid was changed at " + p);
        }
        // Along the vein, through the floor it had to leave, and through the room to the crack.
        Set<BlockPos> seen = new HashSet<>(List.of(seep));
        ArrayDeque<BlockPos> next = new ArrayDeque<>(seen);
        int clay = 0, streaked = 0, umber = 0;
        while (!next.isEmpty()) {
            BlockPos p = next.poll();
            BlockState s = level.getBlockState(p);
            if (s.is(Blocks.CLAY)) clay++;
            if (s.is(UnderContent.STREAKED_CLAY)) streaked++;
            if (s.is(UnderContent.UMBER)) umber++;
            for (Direction d : Direction.values()) {
                BlockPos to = p.relative(d);
                BlockState is = level.getBlockState(to);
                boolean way = vein(is) || to.getY() == floor || is.isAir() && to.getY() < floor;
                if (way && Math.abs(to.getX() - HERE.getX()) <= HALF && Math.abs(to.getZ() - HERE.getZ()) <= HALF && to.getY() <= seep.getY() && seen.add(to)) next.add(to);
            }
        }
        test.assertTrue(seen.contains(front), "the vein does not lead to the well");
        test.assertTrue(clay > 8 && streaked > 8 && umber > 8, "a vein of " + clay + " clay, " + streaked + " streaked clay and " + umber + " umber");

        // A city whose mine broke through has a pit by the mouth of the mine with a crack in it, and only one.
        List<Seeps.Laid> all = new ArrayList<>(List.of(laid));
        Vec3 mouth = Vec3.atBottomCenterOf(HERE.offset(12, 1, 12));
        test.assertTrue(Seeps.breach(level, 5, mouth, all) && !Seeps.breach(level, 5, mouth, all) && all.size() == 2 && all.get(1).breach(), "no breach, or two: " + all);
        BlockState mine = level.getBlockState(all.get(1).crack());
        BlockPos pit = all.get(1).crack().relative(mine.getValue(CrackBlock.FACING));
        test.assertTrue(mine.is(UnderContent.CRACK) && level.getBlockState(pit).isAir() && pit.above().distManhattan(BlockPos.containing(mouth)) == 1 && all.get(1).top().equals(pit.above()), "the breach is no pit by the mine with a crack in its side");
        test.assertTrue(level.getBlockState(BlockPos.containing(mouth).below()).is(Blocks.STONE), "the mine itself was dug away");

        // Those who come up.
        ServerPlayer p = test.makeMockServerPlayerInLevel();
        p.snapTo(HERE.getX() + 28.5, laid.top().getY(), HERE.getZ() + 0.5);
        BlockPos by = Wildlife.from(level, p, laid.top(), true);
        test.assertTrue(by != null && by.closerThan(laid.top(), 6), "strays of a seep in sight come up at " + by);
        BlockPos farOff = HERE.offset(-300, 0, 0), between = Wildlife.from(level, p, farOff, false);
        test.assertTrue(between != null && between.getX() < p.getX() - 15 && between.getX() > p.getX() - 60, "strays of a seep out of sight come from " + between);
        // The band is kept by hand: on a busy server the game may not list them yet in the tick they were made.
        List<SoldierMob> band = Wildlife.pack(level, laid.top(), 3, laid.top());
        BlockPos up = laid.top();
        test.assertTrue(band.size() == 3 && band.stream().allMatch(m -> up.equals(m.seep) && up.equals(m.rider().seep()) && m.blockPosition().closerThan(up, 3)), "the band does not know where it came up at " + up + ": "
                + band.stream().map(m -> m.blockPosition().toShortString() + " from " + m.seep).toList());
        Rider r = band.getFirst().rider();
        test.assertTrue(Rider.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, Rider.CODEC.encodeStart(com.mojang.serialization.JsonOps.INSTANCE, r).getOrThrow()).getOrThrow().equals(r), "it is forgotten in the hand");
        test.assertTrue(CompanionItem.stack(r).get(FolkContent.RIDER).seep().equals(laid.top()), "it is forgotten as an item");
        test.runAfterDelay(600, () -> {
            double least = band.stream().filter(SoldierMob::isAlive).mapToDouble(m -> Math.hypot(m.getX() - up.getX() - 0.5, m.getZ() - up.getZ() - 0.5)).min().orElse(99);
            band.forEach(SoldierMob::discard);
            p.discard();
            letGo(level, HERE);
            test.assertTrue(least > 5, "they stayed by the seep: " + least);
            test.succeed();
        });
    }

    /** Where somebody has built, no seep comes up, and nothing is changed. */
    @GameTest
    public void noSeepNearWhatSomebodyBuilt(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        stone(level, THERE, 2);
        BlockPos torch = THERE.offset(Seeps.APART - 14, 1, 0);
        level.setBlock(torch, Blocks.TORCH.defaultBlockState(), Block.UPDATE_CLIENTS);
        Seeps.Laying laying = new Seeps.Laying(level, 7, THERE, List.of());
        Seeps.Laid laid = null;
        for (int i = 0; i < 200 && laid == null && !laying.failed; i++) laid = laying.look(50_000_000);
        test.assertTrue(laid == null && laying.failed, "a seep came up " + (laid == null ? "nowhere" : "at " + laid.top()) + ", near a torch at " + torch);
        for (BlockPos p : BlockPos.betweenClosed(THERE.offset(-HALF, -1, -HALF), THERE.offset(HALF, 0, HALF))) test.assertTrue(level.getBlockState(p).is(Blocks.STONE), "the ground was changed at " + p);
        // And next to a city, though nobody put a block there.
        level.removeBlock(torch, false);
        laying = new Seeps.Laying(level, 7, THERE, List.of(THERE.offset(30, 0, 0)));
        for (int i = 0; i < 200 && laid == null && !laying.failed; i++) laid = laying.look(50_000_000);
        test.assertTrue(laid == null && laying.failed, "a seep came up in a city");
        letGo(level, THERE);
        test.succeed();
    }
}

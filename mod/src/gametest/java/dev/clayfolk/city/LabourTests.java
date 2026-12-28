package dev.clayfolk.city;

import com.mojang.serialization.JsonOps;
import dev.clayfolk.Clayfolk;
import dev.clayfolk.folk.GolemMob;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** What avatars dig in the world. */
public final class LabourTests {
    private static final int CITY = 100_300;

    /** {@code told} is what the core was told, added up. */
    private static AvatarWork work(Map<String, Integer> told) {
        AvatarWork w = new AvatarWork(Clayfolk.cities(), (kind, city, more) -> told.merge(kind + " " + more[1], (Integer) more[more.length - 1], Integer::sum), new ArrayList<>());
        w.ignored = p -> true;
        return w;
    }

    private static void box(GameTestHelper test, int x0, int y0, int z0, int x1, int y1, int z1, Block b) {
        for (BlockPos p : BlockPos.betweenClosed(x0, y0, z0, x1, y1, z1)) test.setBlock(p, b);
    }

    /** By the game's own sums for a player with the same tools. */
    @GameTest
    public void asFastAsAPlayer(GameTestHelper test) {
        Player p = test.makeMockPlayer(GameType.SURVIVAL);
        p.setOnGround(true);
        BlockPos at = test.absolutePos(new BlockPos(1, 1, 1));
        for (int grade = 0; grade <= 3; grade++) {
            ItemStack[] tools = AvatarWork.tools(grade);
            for (Block b : List.of(Blocks.STONE, Blocks.DEEPSLATE, Blocks.DIRT, Blocks.OAK_LOG, Blocks.IRON_ORE, Blocks.DEEPSLATE_DIAMOND_ORE, Blocks.GRAVEL)) {
                test.setBlock(1, 1, 1, b);
                BlockState s = b.defaultBlockState();
                ItemStack tool = AvatarWork.best(tools, s);
                p.setItemInHand(InteractionHand.MAIN_HAND, tool.copy());
                int player = (int) Math.ceil(1 / s.getDestroyProgress(p, test.getLevel(), at)), ours = AvatarWork.ticks(test.getLevel(), at, s, tool);
                test.assertTrue(player == ours, b + " with " + tool + " takes a player " + player + " ticks, and an avatar " + ours);
            }
        }
        test.succeed();
    }

    /** It walks to a hill, digs what is needed, walks home and puts it away. */
    @GameTest(maxTicks = 1200, padding = 16, skyAccess = true)
    public void itDigsStone(GameTestHelper test) {
        box(test, 0, 0, 0, 7, 0, 7, Blocks.STONE);
        box(test, 0, 1, 4, 7, 6, 7, Blocks.STONE);
        Map<String, Integer> told = new HashMap<>();
        AvatarWork w = work(told);
        GolemMob m = GolemMob.send(test.getLevel(), Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(1, 1, 1))), GolemMob.Kind.AVATAR, 0, CITY, 160, 160);
        Dig dig = new Dig(CITY, Dig.Kind.QUARRY, Direction.SOUTH, test.absolutePos(new BlockPos(3, 1, 3)));
        var job = w.start(m, AvatarWork.Want.STONE, 24, 3, m.position(), dig, null, List.of());
        long began = test.getTick();
        long[] dug = {0};
        test.onEachTick(() -> {
            if (job.over) return;
            job.tick(test.getLevel(), false);
            if (job.broken >= 24 && dug[0] == 0) dug[0] = test.getTick() - began;
        });
        test.succeedWhen(() -> {
            test.assertTrue(job.over, "still at it: " + job.broken + " blocks, at " + m.position());
            test.assertTrue(told.getOrDefault("haul stone", 0) == 24, "brought " + told);
            // An iron pickaxe takes 8 ticks for stone, and there are 6 between blocks.
            test.assertTrue(dug[0] >= 24 * 14 - 6 && dug[0] < 24 * 14 + 200, "24 blocks took " + dug[0] + " ticks");
            test.assertTrue(!m.busy && m.getMainHandItem().isEmpty(), "it is still at work");
            m.discard();
        });
    }

    /** Called for in the middle of it, it stops, comes out with what it has and puts that away. */
    @GameTest(maxTicks = 900, padding = 16, skyAccess = true)
    public void itComesWhenCalled(GameTestHelper test) {
        box(test, 0, 0, 0, 7, 0, 7, Blocks.STONE);
        box(test, 0, 1, 4, 7, 6, 7, Blocks.STONE);
        Map<String, Integer> told = new HashMap<>();
        AvatarWork w = work(told);
        GolemMob m = GolemMob.send(test.getLevel(), Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(1, 1, 1))), GolemMob.Kind.AVATAR, 0, CITY, 160, 160);
        var job = w.start(m, AvatarWork.Want.STONE, 60, 3, m.position(), new Dig(CITY, Dig.Kind.QUARRY, Direction.SOUTH, test.absolutePos(new BlockPos(3, 1, 3))), null, List.of());
        test.assertTrue(!w.called(m), "it is still outside");
        boolean[] called = {false};
        test.onEachTick(() -> {
            if (!job.over) job.tick(test.getLevel(), false);
            if (job.broken == 25) called[0] |= w.called(m);
        });
        test.succeedWhen(() -> {
            test.assertTrue(job.over && called[0], "still at it: " + job);
            test.assertTrue(job.broken == 25 && told.getOrDefault("haul stone", 0) == 25, job.broken + " broken, brought " + told);
            test.assertTrue(!w.called(m), "it is out again");
            m.discard();
        });
    }

    /** A stair with room to walk, no holes in the floor, and what ore there is beside it. */
    @GameTest(maxTicks = 40, padding = 8, skyAccess = true)
    public void aStairGoesDown(GameTestHelper test) {
        box(test, 0, 0, 0, 13, 15, 13, Blocks.STONE);
        test.setBlock(6, 14, 5, Blocks.IRON_ORE);
        test.setBlock(8, 13, 9, Blocks.IRON_ORE); // it cannot see this one
        box(test, 8, 10, 4, 10, 11, 5, Blocks.WATER);
        BlockPos start = test.absolutePos(new BlockPos(3, 16, 4)), low = test.absolutePos(new BlockPos(1, 1, 1)), high = test.absolutePos(new BlockPos(12, 17, 12));
        Dig dig = new Dig(CITY, Dig.Kind.MINE, Direction.EAST, start);
        Dig.Rules in = p -> p.getX() >= low.getX() && p.getZ() >= low.getZ() && p.getX() <= high.getX() && p.getZ() <= high.getZ() && p.getY() > low.getY() && p.getY() <= high.getY();
        int bottom = start.getY() - 12;
        var level = test.getLevel();
        for (int i = 0; i < 400 && !dig.done && dig.way.size() < 30; i++) {
            List<BlockPos> left = dig.left(level, bottom, in);
            if (left.isEmpty()) dig.advance(level, bottom, in);
            for (BlockPos p : left) {
                Dig.dam(level, p, left);
                level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            }
        }
        test.assertTrue(dig.way.size() >= 20 && dig.way.stream().anyMatch(p -> p.getY() == bottom), "it got to " + dig.head() + " in " + dig.way.size() + " steps, bottom " + bottom);
        for (int i = 1; i < dig.way.size(); i++) {
            BlockPos p = dig.way.get(i), before = dig.way.get(i - 1);
            test.assertTrue(p.distManhattan(before) <= 2 && Math.abs(p.getY() - before.getY()) <= 1, "a jump from " + before + " to " + p);
            for (int up = 0; up < 2; up++) test.assertTrue(level.getBlockState(p.above(up)).getCollisionShape(level, p.above(up)).isEmpty(), "blocked at " + p.above(up));
            test.assertTrue(level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP), "no floor under step " + i + " of " + dig.way.stream().map(q -> q.subtract(start).toShortString()).toList() + ", " + level.getBlockState(p.below()));
            test.assertTrue(level.getFluidState(p).isEmpty() && level.getFluidState(p.above()).isEmpty(), "water in it at " + p);
        }
        test.assertTrue(level.getBlockState(test.absolutePos(new BlockPos(6, 14, 5))).isAir(), "it left the ore at " + test.absolutePos(new BlockPos(6, 14, 5)).subtract(start).toShortString() + ", " + dig.way.stream().map(q -> q.subtract(start).toShortString()).toList());
        test.succeed();
    }

    /** Stones it put there itself do not wall it in, but one from a player does. */
    @GameTest
    public void itsOwnStonesAreNoWall(GameTestHelper test) {
        BlockPos start = test.absolutePos(new BlockPos(1, 1, 1)), beside = start.east(), far = start.east(6);
        Dig dig = new Dig(CITY, Dig.Kind.MINE, Direction.EAST, start);
        for (BlockPos p : List.of(beside, far)) test.getLevel().setBlock(p, Blocks.COBBLESTONE.defaultBlockState(), Block.UPDATE_ALL);
        test.assertTrue(dig.diggable(test.getLevel(), beside), "its own stone is in its way");
        test.assertTrue(!dig.diggable(test.getLevel(), far), "a stone it never was near is not its own");
        Placed.add(test.getLevel(), beside);
        test.assertTrue(!dig.diggable(test.getLevel(), beside), "it takes a stone from a player");
        test.succeed();
    }

    /** Trees go as a whole, and a young one is planted. */
    @GameTest(maxTicks = 900, padding = 16, skyAccess = true)
    public void itFellsATree(GameTestHelper test) {
        box(test, 0, 0, 0, 7, 0, 7, Blocks.GRASS_BLOCK);
        box(test, 3, 4, 3, 7, 6, 7, Blocks.OAK_LEAVES);
        box(test, 5, 1, 5, 5, 5, 5, Blocks.OAK_LOG);
        Map<String, Integer> told = new HashMap<>();
        AvatarWork w = work(told);
        List<BlockPos> tree = w.tree(test.getLevel(), test.absolutePos(new BlockPos(5, 1, 5)));
        test.assertTrue(tree != null && tree.size() == 5, "it sees " + tree);
        GolemMob m = GolemMob.send(test.getLevel(), Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(1, 1, 1))), GolemMob.Kind.AVATAR, 0, CITY, 160, 160);
        var job = w.start(m, AvatarWork.Want.WOOD, 100, 0, m.position(), null, tree, List.of());
        test.onEachTick(() -> {
            if (!job.over) job.tick(test.getLevel(), false);
        });
        test.succeedWhen(() -> {
            test.assertTrue(job.over && told.getOrDefault("haul wood", 0) == 5, "over " + job.over + ", brought " + told);
            test.assertBlockPresent(Blocks.OAK_SAPLING, 5, 1, 5);
            m.discard();
        });
    }

    /** Anything built closer than 16 blocks keeps it away. */
    @GameTest(maxTicks = 40, padding = 48, skyAccess = true)
    public void itKeepsOffWhatPlayersBuilt(GameTestHelper test) {
        BlockPos c = test.absolutePos(new BlockPos(4, 1, 4));
        var level = test.getLevel();
        test.setBlock(4, 1, 4, Blocks.TORCH);
        java.util.function.Predicate<BlockPos> others = p -> !p.equals(c);
        for (Direction d : Direction.values()) {
            test.assertTrue(Placed.near(level, c.relative(d, 16), 16, others), "the torch does not count 16 blocks " + d);
            test.assertTrue(d.getAxis().isVertical() || !Placed.near(level, c.relative(d, 17), 16, others), "it counts 17 blocks " + d);
        }
        test.setBlock(4, 1, 4, Blocks.STONE);
        test.assertTrue(!Placed.near(level, c, 16, others), "plain stone counts as built");
        Placed.add(level, c);
        test.assertTrue(Placed.near(level, c.east(16), 16, others), "stone that a player put there does not count");
        test.succeed();
    }

    /** Killed on the way, it drops what it has, and the city gets nothing. */
    @GameTest(maxTicks = 600, padding = 16, skyAccess = true)
    public void itDropsItsLoad(GameTestHelper test) {
        box(test, 0, 0, 0, 7, 0, 7, Blocks.STONE);
        box(test, 0, 1, 4, 7, 6, 7, Blocks.STONE);
        GolemMob m = GolemMob.send(test.getLevel(), Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(3, 1, 2))), GolemMob.Kind.AVATAR, 0, CITY, 160, 160);
        Dig dig = new Dig(CITY, Dig.Kind.QUARRY, Direction.SOUTH, test.absolutePos(new BlockPos(3, 1, 3)));
        Map<String, Integer> told = new HashMap<>();
        var job = work(told).start(m, AvatarWork.Want.STONE, 200, 3, m.position(), dig, null, List.of());
        test.onEachTick(() -> {
            if (!job.over) job.tick(test.getLevel(), false);
            if (job.broken == 6 && m.isAlive()) m.kill(test.getLevel());
        });
        test.succeedWhen(() -> {
            test.assertTrue(job.over && told.isEmpty(), "over " + job.over + ", told " + told);
            int n = test.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(test.absolutePos(new BlockPos(4, 1, 4))).inflate(6),
                    e -> e.getItem().is(net.minecraft.world.item.Items.COBBLESTONE)).stream().mapToInt(e -> e.getItem().getCount()).sum();
            test.assertTrue(n == 6, "dropped " + n + ", it is at " + m.position() + " and there is " + test.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, m.getBoundingBox().inflate(20), e -> true));
        });
    }

    @GameTest
    public void digsAreSaved(GameTestHelper test) {
        Dig dig = new Dig(4, Dig.Kind.MINE, Direction.WEST, new BlockPos(1, 60, -3));
        dig.way.add(new BlockPos(0, 59, -3));
        dig.aim = new BlockPos(9, 9, 9);
        Dig again = Dig.CODEC.parse(JsonOps.INSTANCE, Dig.CODEC.encodeStart(JsonOps.INSTANCE, dig).getOrThrow()).getOrThrow();
        test.assertTrue(again.city == 4 && again.kind == dig.kind && again.dir == dig.dir && again.way.equals(dig.way) && again.aim.equals(dig.aim) && !again.done, "it came back different");
        test.succeed();
    }
}

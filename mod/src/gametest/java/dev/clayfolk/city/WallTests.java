package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.mini.MiniBlockEntity;
import dev.clayfolk.mini.MiniContent;
import dev.clayfolk.test.Steps;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** City walls in the world. All but the last hold with the core missing too. */
public final class WallTests {
    /** The builders' own time, so a test need not wait for real ticks. */
    private long clock;

    /** Open country far from the other tests, with its chunks loaded. Returns the first open block in the middle. */
    static BlockPos country(GameTestHelper test, int x, int z, int reach) {
        return country(test.getLevel(), x, z, reach);
    }

    static BlockPos country(ServerLevel level, int x, int z, int reach) {
        BlockPos p = land(level, x, z, reach);
        if (p.getY() == Ground.NONE) throw new IllegalStateException("no ground at " + x + " " + z + ", another test may have been there");
        return p;
    }

    /** The same, but {@link Ground#NONE} high if there is water. */
    static BlockPos land(ServerLevel level, int x, int z, int reach) {
        for (int cx = x - reach >> 4; cx <= x + reach >> 4; cx++) {
            for (int cz = z - reach >> 4; cz <= z + reach >> 4; cz++) {
                level.setChunkForced(cx, cz, true);
                level.getChunk(cx, cz);
            }
        }
        return new BlockPos(x, Ground.top(level, x, z), z);
    }

    /** Once anyone put there can be found again. New ground takes a while for that. */
    static void ready(GameTestHelper test, BlockPos at, int reach, Runnable then) {
        boolean[] done = new boolean[1];
        test.onEachTick(() -> {
            if (done[0]) return;
            for (int i = 0; i < 9; i++) if (!test.getLevel().isPositionEntityTicking(at.offset((i % 3 - 1) * reach, 0, (i / 3 - 1) * reach))) return;
            done[0] = true;
            if (test.getTick() > 20) dev.clayfolk.Clayfolk.LOG.info("Audit ground at {} took {} ticks to come alive", at, test.getTick());
            then.run();
        });
    }

    static Site site(BlockPos at) {
        return new Site(-7, 1, at, 0, 0, List.of(), 0, false, "", Map.of(), List.of(), List.of(), List.of());
    }

    static CoreView.City city(int tier, int percent) {
        return new CoreView.City(-7, 1, 0, 0, tier, 0, false, 30, 0, 0, 0, 0, 0, 0, true, null, false, List.of(), List.of(), List.of(),
                new CoreView.Wall(tier, percent, 100, 0, 0, 100), new CoreView.Status(80, 100, 100, 100, 50, 100, "grow"), Map.of(), CoreView.Gems.NONE, List.of(), null);
    }

    static void fill(ServerLevel level, BlockPos from, int dx, int dy, int dz, Block b) {
        for (BlockPos p : BlockPos.betweenClosed(from, from.offset(dx - 1, dy - 1, dz - 1))) level.setBlock(p, b.defaultBlockState(), Block.UPDATE_ALL);
    }

    /** Every block nearby that is not air or a piece of wall. */
    static Map<BlockPos, BlockState> snapshot(ServerLevel level, BlockPos at, int r) {
        Map<BlockPos, BlockState> out = new HashMap<>();
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-r, -2, -r), at.offset(r, 6, r))) {
            BlockState s = level.getBlockState(p);
            if (!s.isAir() && !s.is(MiniContent.MINI_BLOCK)) out.put(p.immutable(), s);
        }
        return out;
    }

    static Set<BlockPos> minis(ServerLevel level, BlockPos at, int r) {
        Set<BlockPos> out = new HashSet<>();
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-r, -2, -r), at.offset(r, 6, r))) if (level.getBlockState(p).is(MiniContent.MINI_BLOCK)) out.add(p.immutable());
        return out;
    }

    /** Runs the builders until they are done, and returns the slowest turn in milliseconds. */
    static double build(GameTestHelper test, Runnable turn, BooleanSupplier done) {
        double slowest = 0;
        for (int i = 0; i < 2000; i++) {
            if (done.getAsBoolean()) return slowest;
            long t = System.nanoTime();
            turn.run();
            slowest = Math.max(slowest, (System.nanoTime() - t) / 1e6);
        }
        test.fail("it never got finished");
        return slowest;
    }

    /** Whether a soldier can walk from the middle to {@code far} blocks away, with the gates open or shut. */
    static boolean out(ServerLevel level, Site s, int far, boolean open) {
        Set<Long> shut = new HashSet<>(), seen = new HashSet<>();
        if (!open) for (Wall.Column c : s.ring().columns) if (c.gate()) shut.add(Wall.key(c.pos().getX(), c.pos().getZ()));
        Deque<BlockPos> next = new ArrayDeque<>(List.of(s.center));
        while (!next.isEmpty()) {
            BlockPos p = next.poll();
            if (s.distanceTo(p.getX(), p.getZ()) > far) return true;
            for (BlockPos q : List.of(p.north(), p.east(), p.south(), p.west())) {
                boolean clear = (level.getBlockState(q).isAir() || Road.is(level.getBlockState(q)) || Wall.isGate(level.getBlockState(q))) && !shut.contains(Wall.key(q.getX(), q.getZ()));
                if (clear && seen.add(Wall.key(q.getX(), q.getZ()))) next.add(q);
            }
        }
        return false;
    }

    @GameTest(maxTicks = 100)
    public void aWallGoesAroundWhatPlayersBuilt(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = country(test, 6000, 6000, 48);
        // A house, a road and a tree, all right where the wall would like to be.
        fill(level, at.offset(11, 0, 2), 5, 4, 5, Blocks.OAK_PLANKS);
        fill(level, at.offset(-20, -1, 6), 8, 1, 2, Blocks.STONE_BRICKS);
        fill(level, at.offset(-9, 0, -10), 1, 5, 1, Blocks.OAK_LOG);
        Map<BlockPos, BlockState> before = snapshot(level, at, 34);
        Site s = site(at);
        Walls walls = new Walls(Clayfolk.cities());
        double slowest = build(test, () -> walls.work(level, s, city(Wall.FENCE, 100), clock++), () -> s.ring() != null && s.ring().finished());
        Ring ring = s.ring();
        for (Wall.Column c : ring.columns) {
            var part = dev.clayfolk.mini.MiniBlock.part(level.getBlockState(c.pos()));
            test.assertTrue(part == (c.gate() ? dev.clayfolk.mini.MiniBlock.Part.GATE : dev.clayfolk.mini.MiniBlock.Part.WALL), part + " at " + c.pos());
        }
        for (var e : before.entrySet()) test.assertTrue(level.getBlockState(e.getKey()).equals(e.getValue()), "changed " + e);
        for (BlockPos p : minis(level, at, 34)) {
            for (BlockPos q : List.of(p.north(), p.east(), p.south(), p.west())) test.assertTrue(!level.getBlockState(q).is(Blocks.OAK_PLANKS), "leaning on the house at " + p);
        }
        test.assertTrue(ring.columns.stream().filter(Wall.Column::gate).count() == 8, "four gates, two wide");
        test.assertTrue(out(level, s, 30, true), "the gates lead nowhere");
        // The road is the one place it may not cross.
        long gaps = 0;
        for (int i = 0; i < ring.columns.size(); i++) {
            if (ring.columns.get(i).pos().distManhattan(ring.columns.get((i + 1) % ring.columns.size()).pos()) > 3) gaps++;
        }
        test.assertTrue(gaps <= 1, gaps + " gaps");
        Clayfolk.LOG.info("Fence of {} columns, slowest turn {} ms", ring.columns.size(), slowest);
        test.succeed();
    }

    @GameTest(maxTicks = 100)
    public void aBetterWallReplacesTheOldOne(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = country(test, 6400, 6000, 48);
        fill(level, at.offset(12, 0, -14), 4, 3, 4, Blocks.OAK_PLANKS);
        Site s = site(at);
        s.donated.put(Blocks.SPRUCE_LOG, 640);
        s.donated.put(Blocks.POLISHED_ANDESITE, 6400);
        Walls walls = new Walls(Clayfolk.cities());
        double slowest = build(test, () -> walls.work(level, s, city(Wall.EARTH, 100), clock++), () -> s.ring() != null && s.ring().finished());
        test.assertTrue(!out(level, s, 30, false), "there is a hole in the ring");
        test.assertTrue(made(level, s, Blocks.SPRUCE_LOG) == 640, "donated wood used: " + made(level, s, Blocks.SPRUCE_LOG));

        List<Wall.Column> old = List.copyOf(s.ring().columns);
        int half = 60;
        slowest = Math.max(slowest, build(test, () -> walls.work(level, s, city(Wall.GREAT, half), clock++), () -> s.ring().tier == Wall.GREAT && s.ring().done == s.ring().columns.size() * half / 100));
        long left = old.stream().filter(c -> level.getBlockState(c.pos()).is(MiniContent.MINI_BLOCK)).count();
        test.assertTrue(left > 0 && left < old.size() / 2, left + " of " + old.size() + " still up half way");
        slowest = Math.max(slowest, build(test, () -> walls.work(level, s, city(Wall.GREAT, 100), clock++), () -> s.ring().finished() && s.rings.size() == 1));
        for (Wall.Column c : old) test.assertTrue(level.getBlockState(c.pos()).isAir(), "old wall left at " + c.pos());
        test.assertTrue(!out(level, s, 34, false) && out(level, s, 34, true), "the great wall should have gates and no holes");
        test.assertTrue(made(level, s, Blocks.POLISHED_ANDESITE) > 3000, "donated stone used: " + made(level, s, Blocks.POLISHED_ANDESITE));

        // Raiders knock down a quarter, and then it is mended.
        int whole = minis(level, at, 36).size();
        build(test, () -> walls.work(level, s, city(Wall.GREAT, 75), clock++), () -> s.ring().done == s.ring().columns.size() * 75 / 100);
        test.assertTrue(minis(level, at, 36).size() < whole && out(level, s, 34, false), "no hole");
        build(test, () -> walls.work(level, s, city(Wall.GREAT, 100), clock++), () -> s.ring().finished());
        test.assertTrue(minis(level, at, 36).size() == whole && !out(level, s, 34, false), "not mended");
        Clayfolk.LOG.info("Great wall of {} columns, slowest turn {} ms", s.ring().columns.size(), slowest);
        test.succeed();
    }

    /** A new city does not finish its old wall first. */
    @GameTest(maxTicks = 100)
    public void aGreatWallStartsRightAway(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = country(test, 7000, 6400, 48);
        Site s = site(at);
        Walls walls = new Walls(Clayfolk.cities());
        build(test, () -> walls.work(level, s, city(Wall.STONE, 30), clock++), () -> s.ring() != null && s.ring().done == s.ring().columns.size() * 30 / 100);
        build(test, () -> walls.work(level, s, city(Wall.GREAT, 13), clock++), () -> s.ring().tier == Wall.GREAT && s.ring().done > 0 && s.ring().done == s.ring().columns.size() * 13 / 100);
        test.assertTrue(made(level, s, Blocks.COBBLESTONE) > 300, "only " + made(level, s, Blocks.COBBLESTONE) + " cobblestone at the start");
        build(test, () -> walls.work(level, s, city(Wall.GREAT, 100), clock++), () -> s.ring().finished() && s.rings.size() == 1);
        int all = 0;
        for (BlockPos p : minis(level, at, 36)) if (level.getBlockEntity(p) instanceof MiniBlockEntity m) all += m.grid().pieces().size();
        int cobble = made(level, s, Blocks.COBBLESTONE), own = made(level, s, s.folk().material('b'));
        test.assertTrue(cobble * 2 > all && own > 0, cobble + " cobblestone and " + own + " of their own stone, of " + all);
        test.assertTrue(!out(level, s, 34, false) && out(level, s, 34, true), "it should have gates and no holes");
        test.succeed();
    }

    private static int made(ServerLevel level, Site s, Block of) {
        int n = 0;
        for (BlockPos p : minis(level, s.center, 36)) {
            if (level.getBlockEntity(p) instanceof MiniBlockEntity m) n += (int) m.grid().pieces().stream().filter(x -> x.material() == of).count();
        }
        return n;
    }

    @GameTest(maxTicks = 100)
    public void aPlayersOwnChangesStay(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = country(test, 6800, 6000, 48);
        Site s = site(at);
        Walls walls = new Walls(Clayfolk.cities());
        build(test, () -> walls.work(level, s, city(Wall.STONE, 50), clock++), () -> s.ring() != null && s.ring().done == s.ring().columns.size() / 2);
        // A chest goes up where the rest is planned, and one replaces a finished piece.
        BlockPos ahead = s.ring().columns.stream().skip(s.ring().done + 9).filter(c -> !c.gate()).findFirst().orElseThrow().pos();
        BlockPos behind = s.ring().columns.stream().skip(9).filter(c -> !c.gate()).findFirst().orElseThrow().pos();
        level.setBlockAndUpdate(ahead, Blocks.CHEST.defaultBlockState());
        level.setBlockAndUpdate(behind, Blocks.CHEST.defaultBlockState());
        build(test, () -> walls.work(level, s, city(Wall.STONE, 100), clock++), () -> s.ring().finished());
        build(test, () -> walls.work(level, s, city(Wall.GREAT, 100), clock++), () -> s.ring().tier == Wall.GREAT && s.ring().finished() && s.rings.size() == 1);
        for (BlockPos p : List.of(ahead, behind)) test.assertTrue(level.getBlockState(p).is(Blocks.CHEST), "the chest at " + p + " is gone");
        test.succeed();
    }

    @GameTest(maxTicks = 100)
    public void longWallsGrowALegAtATime(GameTestHelper test) {
        Cities cities = Clayfolk.cities();
        ServerLevel level = test.getLevel();
        BlockPos at = country(test, 7400, 6000, 110);
        // In the way: a pond, a hill and a house.
        fill(level, at.offset(-62, -1, -4), 6, 1, 8, Blocks.WATER);
        fill(level, at.offset(-20, 0, -9), 14, 1, 18, Blocks.DIRT);
        fill(level, at.offset(30, 0, -3), 6, 4, 6, Blocks.OAK_PLANKS);
        Map<BlockPos, BlockState> before = snapshot(level, at, 104);
        ServerPlayer p = test.makeMockServerPlayerInLevel();
        p.teleportTo(at.getX(), at.getY(), at.getZ() + 20);
        var zero = cities.place(0, 0);
        long x = (long) (at.getX() - zero.x), z = (long) (at.getZ() - zero.z);
        List<LongWall> built = new ArrayList<>();
        Walls walls = new Walls(cities);
        int[] turns = {0};
        List<Double> times = new ArrayList<>();
        Runnable grow = () -> {
            for (int i = 0; i < 400; i++) {
                double t = System.nanoTime();
                walls.extend(level, built, List.of(new CoreView.LongWall(100_001, 1, 100_002, x - 400, z, x + 400, z, turns[0], 100, 0)));
                walls.tick();
                times.add((System.nanoTime() - t) / 1e6);
            }
            walls.finish();
        };
        turns[0] = 50;
        grow.run();
        Set<BlockPos> half = minis(level, at, 104);
        test.assertTrue(!half.isEmpty() && half.stream().allMatch(b -> b.getX() < at.getX() + 30), "half a wall should stop half way");
        turns[0] = 100;
        grow.run();
        Set<BlockPos> all = minis(level, at, 104);
        test.assertTrue(all.containsAll(half) && all.stream().anyMatch(b -> b.getX() > at.getX() + 70), "it did not go on");
        // One wall from side to side: every step of the way is wall, or a gate at most two wide.
        for (int dx = -80; dx < 80; dx++) {
            int col = at.getX() + dx;
            long near = all.stream().filter(b -> Math.abs(b.getX() - col) <= 1).count();
            test.assertTrue(near > 0, "a hole at " + dx);
        }
        grow.run();
        test.assertTrue(minis(level, at, 104).equals(all), "built the same leg twice");
        for (var e : before.entrySet()) test.assertTrue(level.getBlockState(e.getKey()).equals(e.getValue()), "changed " + e);
        times.sort(java.util.Comparator.reverseOrder());
        Clayfolk.LOG.info("Long wall of {} blocks, slowest turns {} ms", all.size(), times.subList(0, 8));
        Steps.leave(p);
        test.succeed();
    }

    /** The way of a long wall is looked for over several ticks, and that must not change where it goes. */
    @GameTest
    public void waysFoundInPiecesAreTheSame(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = country(test, 7600, 15_000, 40);
        fill(level, at.offset(-4, 0, -14), 5, 6, 26, Blocks.OAK_PLANKS);
        fill(level, at.offset(10, 0, -6), 5, 6, 26, Blocks.OAK_PLANKS);
        BlockPos a = at.offset(-28, 0, 0), b = at.offset(28, 0, 2);
        List<BlockPos> whole = new Wall.Surveyor(level, (x, z) -> 0).path(a, b, 6000);
        test.assertTrue(whole != null && whole.size() > 58, "no way round the houses");
        var trail = new Wall.Surveyor(level, (x, z) -> 0).new Trail(a, b, 6000);
        int times = 1;
        while (!trail.look(0)) times++;
        test.assertTrue(times > 3, "all of it at once");
        test.assertTrue(whole.equals(trail.way), "another way: " + trail.way);
        test.succeed();
    }

    @GameTest
    public void ringsAreSavedWhole(GameTestHelper test) {
        Site s = site(new BlockPos(10, 64, -20));
        List<BlockPos> path = new ArrayList<>();
        for (int i = 0; i < 12; i++) path.add(new BlockPos(-5 + i, 60 + i / 4, -7));
        List<Wall.Column> wall = Wall.join(path, false);
        Wall.gate(wall, 5);
        s.rings.add(new Ring(Wall.STONE, 21, wall, 2, 9));
        var ops = com.mojang.serialization.JsonOps.INSTANCE;
        var json = Site.CODEC.encodeStart(ops, s).getOrThrow();
        Ring back = Site.CODEC.parse(ops, json).getOrThrow().ring();
        test.assertTrue(back.columns.equals(s.ring().columns) && back.from == 2 && back.done == 9 && back.tier == 3 && back.radius == 21, "came back as " + back.columns);
        // Saves from before there were walls.
        json.getAsJsonObject().remove("rings");
        test.assertTrue(Site.CODEC.parse(ops, json).getOrThrow().ring() == null, "a wall from nowhere");
        LongWall w = new LongWall(List.of(1L, 2L, 3L, 4L, 5L, 6L), List.of(0, 4), Map.of(4, BlockPos.ZERO));
        w.faction = 2;
        w.stretches.add(LongWall.Stretch.of(wall.stream().map(Wall.Column::pos).toList(), wall, Set.of()));
        LongWall again = LongWall.CODEC.parse(ops, LongWall.CODEC.encodeStart(ops, w).getOrThrow()).getOrThrow();
        test.assertTrue(again.line.equals(w.line) && again.done.equals(w.done) && again.posts.equals(w.posts), "long wall lost something");
        test.succeed();
    }

    /** From the core to the world: a city is given wood, and puts up a fence of it. */
    @GameTest(maxTicks = 1200, skyAccess = true)
    public void aCityBuildsItsWall(GameTestHelper test) {
        Cities cities = Clayfolk.cities();
        if (Clayfolk.status() == null) {
            test.succeed();
            return;
        }
        ServerPlayer p = test.makeMockServerPlayerInLevel();
        Steps.visit(test, p);
        int[] stage = {0};
        test.onEachTick(() -> {
            Site s = cities.places().stream().filter(x -> !x.ruin).findFirst().orElse(null);
            CoreView.City c = s == null ? null : cities.seen().cities().get(s.city);
            if (c == null) return;
            switch (stage[0]) {
                case 0 -> {
                    test.assertTrue(c.wall().tier() == 0, "it began with a wall");
                    p.setShiftKeyDown(true);
                    test.assertTrue(cities.offer(p, s.center, new ItemStack(Items.CHERRY_LOG, 32)), "they did not want wood");
                    stage[0]++;
                }
                case 1 -> {
                    if (c.wall().wood() != 32 * 64) return;
                    test.assertTrue(cities.wall(s.center.getX(), s.center.getZ(), Wall.FENCE, false), "no city to wall in");
                    stage[0]++;
                }
                case 2 -> {
                    if (s.ring() == null || !s.ring().finished()) return;
                    test.assertTrue(c.wall().tier() == Wall.FENCE && c.wall().pieces() == c.wall().most(), "the core says " + c.wall());
                    test.assertTrue(made(test.getLevel(), s, Blocks.CHERRY_LOG) > 200, "not made of what they were given");
                    test.assertTrue(out(test.getLevel(), s, 30, true), "they walled themselves in");
                    Steps.leave(p);
                    stage[0]++;
                    test.succeed();
                }
                default -> {}
            }
        });
    }
}

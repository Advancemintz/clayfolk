package dev.clayfolk.city;

import com.mojang.serialization.JsonOps;
import dev.clayfolk.Clayfolk;
import dev.clayfolk.mini.MiniContent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Jetties at the edge of a town, and those who fish from them and from their boats. */
public final class JettyTests {
    private static final int DAWN = 24_000;

    /** Water from 14 blocks away from the fire to {@code far}, in that direction, {@code low} blocks below the ground. */
    static BlockPos lake(GameTestHelper test, int x, int z, int turns, int far, int low) {
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, x, z, 48);
        int[] o = Jetty.OUT[turns];
        for (int a = 14; a <= far; a++) {
            for (int k = -30; k <= 30; k++) {
                BlockPos top = at.offset(o[0] * a - o[1] * k, 0, o[1] * a + o[0] * k);
                for (int y = -3; y <= 6; y++) level.setBlockAndUpdate(top.above(y), y < -low ? y < -1 - low ? Blocks.STONE.defaultBlockState() : Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState());
            }
        }
        // The banks, or it would run out.
        for (int k = -31; k <= 31; k++) for (int a : new int[] {13, far + 1}) flat(level, at.offset(o[0] * a - o[1] * k, 0, o[1] * a + o[0] * k));
        for (int a = 13; a <= far + 1; a++) for (int k : new int[] {-31, 31}) flat(level, at.offset(o[0] * a - o[1] * k, 0, o[1] * a + o[0] * k));
        return at;
    }

    private static void flat(ServerLevel level, BlockPos top) {
        for (int y = -4; y <= 6; y++) level.setBlockAndUpdate(top.above(y), y < 0 ? Blocks.DIRT.defaultBlockState() : Blocks.AIR.defaultBlockState());
    }

    private static Site.Building build(ServerLevel level, Site s) {
        Site.Building b = Jetty.find(level, s, List.of(), s.center);
        if (b == null) return null;
        s.buildings.add(b);
        Builder.raise(level, s, b, b.blueprint().parts().size(), false, Long.MAX_VALUE);
        return b;
    }

    /** Whichever way the water is, and however high the bank. */
    @GameTest(maxTicks = 100)
    public void aTownByTheWaterGetsOne(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        double slowest = 0;
        for (int turns = 0; turns < 4; turns++) {
            int low = turns % 2;
            BlockPos at = lake(test, 12_000 + turns * 200, 21_000, turns, 40, low);
            Site s = WallTests.site(at);
            Map<BlockPos, net.minecraft.world.level.block.state.BlockState> before = WallTests.snapshot(level, at, 40);
            long t = System.nanoTime();
            Site.Building b = build(level, s);
            slowest = Math.max(slowest, (System.nanoTime() - t) / 1e6);
            test.assertTrue(b != null && b.finished() && b.turns == turns, "no jetty to " + turns + ": " + (b == null ? null : b.plan + " turned " + b.turns));
            test.assertTrue(b.art() && Jetty.of(b.plan).step() == low > 0 && Jetty.of(b.plan).plan().equals(b.plan), b.plan + " on a bank of " + low);
            test.assertTrue(Repair.gone(level, b) == 0, b.gaps.size() + " pieces missing");
            Map<BlockPos, net.minecraft.world.level.block.state.BlockState> after = WallTests.snapshot(level, at, 40);
            test.assertTrue(before.equals(after), "it changed something else");
            for (int x = 0; x < b.blueprint().blocksX(turns); x++) for (int z = 0; z < b.blueprint().blocksZ(turns); z++) {
                BlockPos p = b.corner.offset(x, 0, z);
                test.assertTrue(level.getBlockState(p).is(MiniContent.MINI_BLOCK) && level.getBlockState(p.below()).is(Blocks.WATER), "it does not float at " + p);
            }
            Harbour h = Harbour.of(level, s, 2);
            test.assertTrue(h != null && h.used(0) && h.used(1) && h.boats().stream().allMatch(l -> l.size() == 2), "nowhere to row to: " + h);
            // Nothing in the way of those who walk onto it, from the bank to the end.
            double y = h.shore().y;
            for (double a = 0; a < Jetty.of(b.plan).length(); a += 0.05) {
                int[] o = Jetty.OUT[turns];
                double was = y;
                y = Ground.feet(level, h.shore().x + o[0] * a, h.shore().z + o[1] * a, y);
                test.assertTrue(Math.abs(y - was) < 0.45, "a step of " + (y - was) + " at " + a);
            }
            test.assertTrue(Math.abs(y - h.water() - Harbour.DECK) < 1e-6, "the end is " + (y - h.water()) + " above the water");
        }
        Clayfolk.LOG.info("Jetties: {} ms at most to find a place and build one", slowest);
        test.succeed();
    }

    /** On stairs that rise one way only, feet are as high as the piece under them. */
    @GameTest
    public void feetAreOnTheRightPiece(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, 12_800, 21_000, 8).above(4);
        Site s = WallTests.site(at);
        for (int turns = 0; turns < 4; turns++) {
            Site.Building b = new Site.Building(new Jetty(3, true).plan(), at, turns, 0);
            Builder.raise(level, s, b, b.blueprint().parts().size(), false, Long.MAX_VALUE);
            for (int i = 0; i < b.done; i++) {
                Blueprint.Part p = b.blueprint().turned(b.blueprint().parts().get(i), turns);
                if (p.kind() != 'f' || b.blueprint().parts().stream().map(o -> b.blueprint().turned(o, b.turns)).anyMatch(o -> o.x() == p.x() && o.z() == p.z() && o.y() > p.y())) continue;
                double want = at.getY() + (p.y() + p.shape().top()) / 4, is = Ground.feet(level, at.getX() + (p.x() + 0.5) / 4, at.getZ() + (p.z() + 0.5) / 4, at.getY() + 0.5);
                test.assertTrue(Math.abs(want - is) < 1e-6, "turned " + turns + ", feet are at " + is + " and not at " + want + " on " + p);
            }
            for (BlockPos p : BlockPos.betweenClosed(at, at.offset(3, 1, 3))) level.removeBlock(p, false);
        }
        test.succeed();
    }

    /** Not where a river would be closed off, and not near what somebody built. */
    @GameTest(maxTicks = 100)
    public void nobodyIsInItsWay(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        // The shortest takes three blocks, and there have to be five more beyond it.
        BlockPos river = lake(test, 13_000, 21_000, 1, 20, 0), wider = lake(test, 13_200, 21_000, 1, 21, 0);
        test.assertTrue(Jetty.find(level, WallTests.site(river), List.of(), river) == null, "a jetty in a narrow river");
        Site.Building b = Jetty.find(level, WallTests.site(wider), List.of(), wider);
        test.assertTrue(b != null && Jetty.of(b.plan).length() == Jetty.SHORTEST, "no short one in a wider river");
        BlockPos at = lake(test, 13_400, 21_000, 1, 40, 0);
        Site s = WallTests.site(at);
        BlockPos had = Jetty.find(level, s, List.of(), at).corner, mine = had.offset(0, 0, 3);
        level.setBlockAndUpdate(mine, Blocks.STONE_BRICKS.defaultBlockState());
        Placed.add(level, mine);
        b = Jetty.find(level, s, List.of(), at);
        test.assertTrue(b != null && Math.abs(b.corner.getZ() - mine.getZ()) > 2, "right beside what a player built");
        // Nor where a road is going to cross that nobody has laid yet.
        List<BlockPos> way = new ArrayList<>();
        for (int x = 5; x <= 45; x++) way.add(new BlockPos(at.getX() + x, at.getY(), b.corner.getZ() + 2));
        s.streets.add(new Road(at.offset(45, 0, 0), way, 2));
        Site.Building other = Jetty.find(level, s, List.of(), at);
        test.assertTrue(other != null && Math.abs(other.corner.getZ() - way.getFirst().getZ()) > 4, "where a bridge will be");
        // A dock of somebody's own, all along the shore.
        for (int z = -30; z <= 30; z++) level.setBlockAndUpdate(at.offset(14, 0, z), Blocks.OAK_PLANKS.defaultBlockState());
        test.assertTrue(Jetty.find(level, s, List.of(), at) == null, "in somebody's harbour");
        test.succeed();
    }

    /** If it is broken nobody goes there, and it is mended for nothing. */
    @GameTest(maxTicks = 100)
    public void itIsMended(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = lake(test, 14_000, 21_000, 2, 40, 0);
        Site s = WallTests.site(at);
        Site.Building b = build(level, s);
        level.removeBlock(b.corner, false);
        test.assertTrue(Repair.broken(level, s, b.corner) == 0, "it costs clay");
        test.assertTrue(b.gaps.size() > 3 && Harbour.of(level, s, 2) == null, "they fish from a broken jetty");
        for (int i = 0; i < 400; i++) Repair.work(level, s, 0, i);
        test.assertTrue(b.gaps.isEmpty() && Harbour.of(level, s, 2) != null, b.gaps.size() + " gaps are left");
        // With ice around it the boats stay where they are.
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-30, -1, 14), at.offset(30, -1, 40))) level.setBlock(p, Blocks.ICE.defaultBlockState(), 2);
        test.assertTrue(!Harbour.of(level, s, 2).used(0), "rowing over ice");
        test.succeed();
    }

    static Harbour harbour(Vec3 fire) {
        Vec3 shore = fire.add(24, 0, 0.5);
        int water = (int) fire.y;
        return new Harbour(shore, 1, 4, water, List.of(List.of(shore.add(13, Harbour.SURFACE, 4), shore.add(9, Harbour.SURFACE, 7)), List.of(shore.add(12, Harbour.SURFACE, -6))));
    }

    private static Scene scene(Site s, Streets map, Harbour h) {
        return StreetTests.scene(s, map, 0, 0).with(new Works(null, null, List.of(), Map.of(), List.of(), List.of(), h, null, 0, 0, List.of()));
    }

    @GameTest
    public void itSurvivesTheWireAndTheDisk(GameTestHelper test) {
        Harbour h = harbour(new Vec3(3, 64, 5));
        for (Harbour one : new Harbour[] {h, null, new Harbour(h.shore(), 3, 3, -20, List.of(List.of()))}) {
            FriendlyByteBuf b = new FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
            Harbour.write(b, one);
            test.assertTrue(java.util.Objects.equals(Harbour.read(b), one) && b.readableBytes() == 0, "changed on the way: " + one);
        }
        Site s = WallTests.site(new BlockPos(3, 64, 5));
        s.buildings.add(new Site.Building(new Jetty(4, true).plan(), new BlockPos(9, 63, 9), 3, 20));
        Site back = Site.CODEC.parse(JsonOps.INSTANCE, Site.CODEC.encodeStart(JsonOps.INSTANCE, s).getOrThrow()).getOrThrow();
        test.assertTrue(Jetty.in(back) != null && Jetty.in(back).done == 20 && Jetty.of(Jetty.in(back).plan).step(), "forgotten");
        test.succeed();
    }

    /** All day in the free time of those few: no leaps, on the planks or on the water, and the boats keep apart. */
    @GameTest(maxTicks = 100)
    public void theyFishAllDay(GameTestHelper test) {
        Site s = StreetTests.town(16);
        Vec3 fire = Vec3.atBottomCenterOf(s.center);
        Harbour h = harbour(fire);
        Streets map = Streets.of(s);
        Scene here = scene(s, map, h), there = scene(s, Streets.read(map.write()), h);
        Map<Scene.Act, Integer> did = new HashMap<>();
        int fish = 0;
        for (int rest : new int[] {1500, 3000, 9000}) {
            List<Scene.Pose> last = new ArrayList<>(java.util.Collections.nCopies(12, null));
            for (long now = DAWN + 500; now < DAWN + 500 + 9000; now++) {
                long from = DAWN + 500 + (now - DAWN - 500) / rest * rest;
                List<Vec3> boats = new ArrayList<>();
                for (int i = 0; i < 12; i++) {
                    Soldier it = new Soldier(i, 1, Soldier.REST, -1, 0, from, from + rest);
                    Scene.Pose p = here.pose(it, now), was = last.get(i);
                    if (now % 50 == 0) test.assertTrue(p.equals(there.pose(it, now)), "a client sees something else");
                    last.set(i, p);
                    did.merge(p.act(), 1, Integer::sum);
                    if (p.carry() == Scene.Carry.FISH) fish++;
                    boolean afloat = p.act() == Scene.Act.ROW || p.act() == Scene.Act.CAST;
                    int boat = Harbour.boat(here.works(), it, p);
                    test.assertTrue(afloat == boat >= 0, i + " is in boat " + boat + " and does " + p.act());
                    if (afloat) {
                        boats.add(new Vec3(p.x(), 0, p.z()));
                        test.assertTrue(p.x() > h.shore().x + 1 && Math.abs(p.y() - h.surface()) < 0.1, "not on the water: " + p);
                    }
                    if (was == null) continue;
                    double d = StreetTests.jump(p, was);
                    test.assertTrue(d < 0.25, i + " leapt " + d + " from " + was + " to " + p);
                    if (afloat && (was.act() == Scene.Act.ROW || was.act() == Scene.Act.CAST)) {
                        float turn = Math.abs(net.minecraft.util.Mth.wrapDegrees(p.face() - was.face()));
                        test.assertTrue(turn < 4, "the boat spins by " + turn);
                    }
                }
                if (boats.size() == 2) test.assertTrue(boats.get(0).distanceTo(boats.get(1)) > 1.1, "the boats meet at " + boats);
            }
        }
        Clayfolk.LOG.info("By the water: {}, and {} ticks with a fish", did, fish);
        for (Scene.Act a : new Scene.Act[] {Scene.Act.ANGLE, Scene.Act.ROW, Scene.Act.CAST}) test.assertTrue(did.getOrDefault(a, 0) > 3000, "hardly any " + a + ": " + did);
        test.assertTrue(fish > 500, "nothing was caught");
        test.succeed();
    }

    /** Everything else that people do still works beside it. */
    @GameTest(maxTicks = 100)
    public void nobodyLeapsWithAJettyInTown(GameTestHelper test) {
        Site s = StreetTests.town(16);
        Harbour h = harbour(Vec3.atBottomCenterOf(s.center));
        List<BlockPos> way = new ArrayList<>();
        for (int x = 2; x <= 29; x++) way.add(s.center.offset(x, 0, 0));
        s.streets.add(new Road(way.getLast(), way, 2));
        Streets map = Streets.of(s);
        StreetTests.everyDay(test, map, () -> scene(s, Streets.of(s), h), () -> scene(s, Streets.read(map.write()), h));
        test.succeed();
    }

    /** Whenever it begins to rain or somebody attacks, they row back and run home over the planks. Those without a house, and those who stay up at night, do not mind the rain. */
    @GameTest(maxTicks = 100)
    public void theyComeBackInAHurry(GameTestHelper test) {
        Site s = StreetTests.town(16);
        Streets map = Streets.of(s);
        Harbour h = harbour(Vec3.atBottomCenterOf(s.center));
        int out = 0, home = 0;
        for (int k = 0; k < 90; k++) {
            boolean raid = k % 3 == 0;
            // Also showers that are over at once.
            long begins = DAWN + 1200 + k * 60, ends = begins + (raid || k % 3 == 1 ? 2500 : 150);
            Scene dry = scene(s, map, h), before = raid ? StreetTests.scene(s, map, begins, ends).with(dry.works()) : dry.with(wet(h, begins, Works.WET));
            Scene after = raid ? before : dry.with(wet(h, begins, ends));
            for (int i = Life.KEEPERS; i < Life.KEEPERS + Harbour.PLACES; i++) {
                Soldier it = new Soldier(i, 1, Soldier.REST, -1, 0, DAWN + 500, DAWN + 9000);
                boolean minds = raid || it.hash(6) % 5 != 0;
                Scene.Pose last = null;
                for (long now = begins - 20; now < (raid ? ends : ends + 3000); now++) {
                    Scene.Pose p = (now < ends ? before : after).pose(it, now);
                    boolean afloat = p.act() == Scene.Act.ROW || p.act() == Scene.Act.CAST;
                    if (now == begins && afloat) out++;
                    String what = i + (raid ? " fled, " : " in the rain, ") + (now - begins) + " after it began: ";
                    if (last != null && p.act() != Scene.Act.HIDDEN && last.act() != Scene.Act.HIDDEN) {
                        test.assertTrue(StreetTests.jump(p, last) < 0.9, what + "leapt from " + last + " to " + p);
                    }
                    // Nobody walks on the water.
                    double along = p.x() - h.shore().x, side = Math.abs(p.z() - h.shore().z);
                    if (p.act() == Scene.Act.WALK && along > 0.5) test.assertTrue(side < 0.6 && along < h.length() + 0.6, what + "walks on the water, " + p);
                    if (minds && now > begins + 500 && now < Math.min(ends, DAWN + 8000)) {
                        test.assertTrue(p.act() == Scene.Act.HIDDEN, what + "still outside, " + p);
                        home++;
                    }
                    last = p;
                }
            }
        }
        test.assertTrue(out > 20 && home > 10_000, out + " were out in boats, " + home + " looks found them at home");
        test.succeed();
    }

    private static Works wet(Harbour h, long from, long until) {
        return new Works(null, null, List.of(), Map.of(), List.of(), List.of(), h, null, from, until, List.of());
    }

    /** At night and on a quiet day the boats lie at the jetty. */
    @GameTest(maxTicks = 100)
    public void nobodyIsOutAtNight(GameTestHelper test) {
        Site s = StreetTests.town(16);
        Streets map = Streets.of(s);
        Harbour h = harbour(Vec3.atBottomCenterOf(s.center));
        Scene usual = scene(s, map, h), quiet = usual.with(new Works(null, null, List.of(), Map.of(), List.of(new Occasion(false, DAWN, List.of())), List.of(), h, null, 0, 0, List.of()));
        for (int i = 0; i < 12; i++) {
            Soldier it = new Soldier(i, 1, Soldier.REST, -1, 0, DAWN, DAWN + 30_000);
            for (long now = DAWN; now < DAWN + 24_000; now += 20) {
                Scene.Act a = usual.pose(it, now).act(), b = quiet.pose(it, now).act();
                if (now > DAWN + 13_000) test.assertTrue(a != Scene.Act.ROW && a != Scene.Act.CAST && a != Scene.Act.ANGLE, "fishing at " + (now - DAWN));
                test.assertTrue(b != Scene.Act.ROW && b != Scene.Act.CAST && b != Scene.Act.ANGLE, "fishing on a quiet day");
            }
        }
        test.succeed();
    }
}

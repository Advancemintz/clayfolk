package dev.clayfolk.city;

import com.mojang.serialization.JsonOps;
import dev.clayfolk.Clayfolk;
import dev.clayfolk.folk.FolkContent;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Cities that outgrow their first wall. */
public final class DistrictTests {
    private static final long INNER = 14_400, ALL = 50_400;

    private static CoreView.City city(int districts, boolean outer) {
        long shown = 12_800 + districts * 6400L;
        return new CoreView.City(-7, 1, 0, 0, 4, districts, districts >= 3, 300, 0, shown, 0, shown, 0, 0, true, null, false, List.of(), List.of(), List.of(),
                new CoreView.Wall(Wall.GREAT, outer ? ALL : INNER, outer ? ALL : INNER, 0, 0, INNER), new CoreView.Status(80, 100, 100, 100, 50, 100, "grow"), Map.of(), CoreView.Gems.NONE, List.of(), null);
    }

    @GameTest(maxTicks = 200)
    public void aGreatCityHasDistrictsAndASecondWall(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, 11000, 7000, 130);
        Site s = WallTests.site(at);
        // A player's house where a district might go.
        BlockPos hut = at.offset(44, 0, 0);
        WallTests.fill(level, hut, 5, 4, 5, Blocks.OAK_PLANKS);
        Map<BlockPos, net.minecraft.world.level.block.state.BlockState> before = WallTests.snapshot(level, hut, 8);
        Walls walls = new Walls(Clayfolk.cities());
        Roads roads = new Roads(Clayfolk.cities());
        long[] clock = {0}, cost = new long[3];
        CoreView.City small = city(0, false), great = city(3, true);
        double slowest = 0;
        for (CoreView.City c : List.of(small, great)) {
            for (int i = 0; i < 12_000; i++) {
                long a = System.nanoTime();
                s.openAfter = 0;
                Builder.work(level, s, c, a + 1_500_000);
                long b = System.nanoTime();
                walls.work(level, s, c, clock[0]);
                long d = System.nanoTime();
                roads.work(level, s, c.stage(), clock[0]++);
                long e = System.nanoTime();
                cost[0] = Math.max(cost[0], b - a);
                cost[1] = Math.max(cost[1], d - b);
                cost[2] = Math.max(cost[2], e - d);
                boolean built = s.piecesUp() >= c.shown() && s.ring() != null && s.ring().finished() && (c == small || s.outer != null && s.outer.finished());
                if (built && i > 3000 && s.streets.stream().allMatch(Road::finished)) break;
            }
            if (c == small) test.assertTrue(s.quarters.size() <= 1 && s.outer == null, s.quarters.size() + " districts too soon");
        }
        Clayfolk.LOG.info("Great city: {} buildings, {} pieces, {} districts, walls {} and {} blocks out, slowest turns {} {} {} us", s.buildings.size(), s.piecesUp(), s.quarters.size(),
                s.ring().radius, s.outer == null ? 0 : s.outer.radius, cost[0] / 1000, cost[1] / 1000, cost[2] / 1000);
        test.assertTrue(s.piecesUp() >= great.shown() && s.quarters.size() >= 3 && s.quarters.size() <= 5, s.piecesUp() + " pieces in " + s.quarters.size() + " districts");
        test.assertTrue(s.outer != null && s.outer.finished() && s.outer.radius > s.ring().radius + 10, "no second wall");
        for (BlockPos f : s.quarters) {
            test.assertTrue(level.getBlockState(f).is(FolkContent.HEARTH), "no fire at " + f);
            test.assertTrue(s.outer.inside(f.getX() + 0.5, f.getZ() + 0.5), "a district outside the wall");
            Route way = roads.avenue(s, f);
            test.assertTrue(way != null && way.end().distanceTo(Vec3.atBottomCenterOf(at)) < 2 && way.steepest() <= 6, "no way home from " + f);
        }
        for (Site.Building b : s.buildings) test.assertTrue(s.outer.inside(b.doorX(), b.doorZ()), "a house outside the wall at " + b.corner);
        for (var e : before.entrySet()) test.assertTrue(level.getBlockState(e.getKey()).equals(e.getValue()) || !e.getValue().is(Blocks.OAK_PLANKS), "changed the house at " + e.getKey());
        test.assertTrue(WallTests.out(level, s, s.outer.radius + 12, true), "they walled themselves in");

        // Both walls have gates that work, and raiders go for the outer one.
        for (Ring r : s.walls()) {
            test.assertTrue(r.gates().size() >= 3, r.gates().size() + " gates in the wall " + r.radius + " out");
            for (Ring.Gate g : r.gates()) for (int i : g.columns) test.assertTrue(Wall.isGate(level.getBlockState(r.columns.get(i).pos())), "no gate at " + r.columns.get(i).pos());
        }
        BlockPos door = s.outer.columns.get(s.outer.gates().getFirst().columns.getFirst()).pos();
        Gates.tend(level, s, List.of(Vec3.atBottomCenterOf(door)));
        test.assertTrue(s.outer.gates().getFirst().open && s.outer.gates().stream().filter(g -> Boolean.TRUE.equals(g.open)).count() == 1, "the wrong gates opened");
        long c0 = System.nanoTime();
        for (int i = 0; i < 100; i++) Gates.tend(level, s, java.util.Collections.nCopies(500, Vec3.atBottomCenterOf(at)));
        Clayfolk.LOG.info("Great city: looking after {} gates with 500 people takes {} us", s.walls().stream().mapToInt(r -> r.gates().size()).sum(), (System.nanoTime() - c0) / 100_000);
        test.assertTrue(!s.outer.gates().getFirst().open, "the gate stayed open");
        var raid = com.google.gson.JsonParser.parseString("{\"attackers\":2,\"defenders\":2,\"attacking_golems\":[],\"defending_golems\":[]}").getAsJsonObject();
        Siege siege = Siege.lay(Clayfolk.cities(), Clayfolk.cities().director(), s, s.outer, 2, null, "gate", true, false, raid);
        test.assertTrue(siege != null && s.siege, "no good gate to attack in the outer wall");
        siege.end();
        level.getEntitiesOfClass(dev.clayfolk.folk.SoldierMob.class, new net.minecraft.world.phys.AABB(at).inflate(120, 30, 120)).forEach(m -> m.discard());

        // People spread out over the districts, and most stay where they were when one is added.
        Scene scene = Clayfolk.cities().scene(s, great);
        test.assertTrue(scene.homes().size() == s.quarters.size() + 1, scene.homes().size() + " places to live");
        Set<BlockPos> lived = new HashSet<>();
        for (int i = 0; i < 300; i++) {
            Soldier it = new Soldier(i, 1, 1, 0, 0, 0, 1200);
            Scene.Pose p = scene.pose(it, 3000);
            BlockPos fire = s.fire(p.x(), p.z());
            test.assertTrue(s.distanceTo(p.x(), p.z()) < 6, "resting away from any fire");
            lived.add(fire);
        }
        test.assertTrue(lived.size() == scene.homes().size(), "people at only " + lived.size() + " fires");

        var json = Site.CODEC.encodeStart(JsonOps.INSTANCE, s).getOrThrow();
        Site again = Site.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        test.assertTrue(again.quarters.equals(s.quarters) && again.outer.columns.equals(s.outer.columns) && again.outer.finished(), "not saved whole");
        test.succeed();
    }
}

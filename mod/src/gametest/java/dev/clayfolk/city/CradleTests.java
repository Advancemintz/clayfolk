package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.folk.GolemMob;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** The pit in which an empire makes its colossus. */
public final class CradleTests {
    private static final long COST = 9600;

    private static CoreView.Mould mould(long clay, boolean busy) {
        return new CoreView.Mould(clay, COST, 5, 20, busy);
    }

    private static int standing(ServerLevel level, Site.Building b) {
        int up = 0;
        for (int i = 0; i < b.done; i++) if (!Repair.missing(level, Repair.cell(b, i))) up++;
        return up;
    }

    private static int run(ServerLevel level, Cradle cradle, Site s, CoreView.Mould m, long[] clock, int ticks) {
        int told = 0;
        for (int i = 0; i < ticks; i++) told += cradle.work(level, s, m, clock[0]++);
        return told;
    }

    /** Nothing twice in one place, nothing loose, and as long as the one that walks is tall. */
    @GameTest
    public void itIsOneGiantInOneBank(GameTestHelper test) {
        Blueprint plan = Blueprint.get(Cradle.PLAN);
        Set<Long> body = new HashSet<>(), all = new HashSet<>();
        int low = 99, high = 0;
        for (Blueprint.Part p : plan.parts()) {
            test.assertTrue(p.x() >= 0 && p.x() < plan.width() && p.z() >= 0 && p.z() < plan.depth() && p.y() < plan.height(), p + " sticks out");
            test.assertTrue(all.add(BlockPos.asLong(p.x(), p.y(), p.z())), "two pieces at " + p);
            if (p.kind() != 'y' && p.kind() != 'k') continue;
            body.add(BlockPos.asLong(p.x(), p.y(), p.z()));
            low = Math.min(low, p.z());
            high = Math.max(high, p.z());
        }
        test.assertTrue(high - low + 1 == 32, "it is " + (high - low + 1) + " pieces long");
        test.assertTrue(plan.parts().size() - body.size() == Cradle.bankPieces(), "the bank does not come first");
        int whole = body.size();
        java.util.ArrayDeque<BlockPos> todo = new java.util.ArrayDeque<>();
        BlockPos first = BlockPos.of(body.iterator().next());
        body.remove(first.asLong());
        todo.add(first);
        while (!todo.isEmpty()) {
            BlockPos at = todo.poll();
            for (var d : net.minecraft.core.Direction.values()) if (body.remove(at.relative(d).asLong())) todo.add(at.relative(d));
        }
        test.assertTrue(body.isEmpty(), body.size() + " of " + whole + " pieces are loose, like " + body.stream().limit(5).map(BlockPos::of).toList());
        test.succeed();
    }

    @GameTest(maxTicks = 200)
    public void itGrowsIsSpoiledAndGetsUp(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, 20_500, 9600, 48);
        Site s = WallTests.site(at);
        var before = WallTests.snapshot(level, at, 24);
        Cradle cradle = new Cradle();
        long[] clock = {1};
        run(level, cradle, s, mould(0, true), clock, 3000);
        Site.Building b = Cradle.of(s);
        test.assertTrue(b != null, "no room for it");
        test.assertTrue(standing(level, b) == Cradle.bankPieces(), "without clay there are " + standing(level, b) + " pieces");
        int told = run(level, cradle, s, mould(COST / 2, true), clock, 4000), all = b.blueprint().parts().size(), figure = all - Cradle.bankPieces();
        test.assertTrue(told == 0, "it was damaged while being made: " + told);
        test.assertTrue(standing(level, b) == Cradle.bankPieces() + figure / 2, standing(level, b) + " at half its clay");
        // Somebody breaks a block out of the middle. The bank next to it is worth nothing.
        BlockPos hit = Repair.cell(b, Cradle.bankPieces() + figure / 3).block();
        int had = standing(level, b);
        level.removeBlock(hit, false);
        int missing = had - standing(level, b);
        told = run(level, cradle, s, mould(COST / 2, true), clock, 45);
        test.assertTrue(told > 0 && told <= missing * COST / figure + 1, missing + " pieces are not worth " + told);
        // The core has heard, and nobody mends it for nothing.
        run(level, cradle, s, mould(COST / 2 - told, true), clock, 1000);
        test.assertTrue(standing(level, b) < had, "mended for nothing");
        // Raiders have been there.
        told = run(level, cradle, s, mould(COST / 4, true), clock, 3000);
        test.assertTrue(told == 0 && Math.abs(standing(level, b) - Cradle.bankPieces() - figure / 4) <= 13, standing(level, b) + " after a raid, and told " + told);
        run(level, cradle, s, mould(COST, true), clock, 6000);
        test.assertTrue(standing(level, b) == all, standing(level, b) + " of " + all);
        // It is done, and gets up where it lay.
        run(level, cradle, s, null, clock, 8);
        test.assertTrue(Cradle.of(s) == null && s.pit != null, "it still lies there");
        GolemMob m = Cradle.rise(level, s, new CoreView.Golem(0, 3, 400, 400, 4800, null));
        test.assertTrue(m != null && m.colossus() != null && b.covers(BlockPos.containing(m.position())), "it did not get up");
        test.assertTrue(Cradle.rise(level, s, new CoreView.Golem(0, 3, 400, 400, 4800, null)) == null, "it got up twice");
        m.discard();
        var after = WallTests.snapshot(level, at, 24);
        int[] changed = {0};
        before.forEach((p, state) -> changed[0] += state.equals(after.get(p)) || after.get(p) != null && after.get(p).isAir() == state.isAir() ? 0 : 1);
        Clayfolk.LOG.info("{} pieces, and {} places look different afterwards", all, changed[0]);
        test.succeed();
    }

    /** Everyone finds a place beside it, whichever way it lies. */
    @GameTest(maxTicks = 100)
    public void peopleWorkAroundIt(GameTestHelper test) {
        for (int turns = 0; turns < 4; turns++) {
            Site s = StreetTests.town(16);
            Site.Building b = new Site.Building(Cradle.PLAN, StreetTests.FIRE.offset(-24, 0, -24), turns, 500);
            s.buildings.add(b);
            List<Streets.Nook> hands = Cradle.hands(s, mould(100, true));
            test.assertTrue(hands.size() >= 20, hands.size() + " places");
            for (Streets.Nook n : hands) {
                double x = n.at().x - b.corner.getX(), z = n.at().z - b.corner.getZ();
                boolean out = x < 0 || z < 0 || x > b.blueprint().blocksX(turns) || z > b.blueprint().blocksZ(turns);
                double yaw = Math.toRadians(n.face());
                Vec3 ahead = n.at().add(-Math.sin(yaw), 0.1, Math.cos(yaw));
                test.assertTrue(out && b.covers(BlockPos.containing(ahead)), "turned " + turns + ", someone stands at " + x + " " + z + " facing " + n.face());
            }
            test.assertTrue(Cradle.hands(s, mould(100, false)).isEmpty() && Cradle.hands(s, null).isEmpty(), "they work on nothing");
            Works w = new Works(null, null, List.of(), Map.of(), List.of(), List.of(), null, null, 0, 0, hands);
            FriendlyByteBuf wire = new FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
            w.write(wire);
            test.assertTrue(Works.read(wire).toString().equals(w.toString()), "lost on the way");
            Streets map = Streets.of(s);
            Scene c = StreetTests.scene(s, map, 0, 0).with(w);
            // A whole day of a whole town takes seconds, so only once.
            if (turns == 0) StreetTests.everyDay(test, map, () -> StreetTests.scene(s, Streets.of(s), 0, 0).with(w), () -> StreetTests.scene(s, Streets.read(map.write()), 0, 0).with(w));
            int came = 0;
            for (int i = 0; i < 40; i++) {
                Soldier who = new Soldier(i, 1, Soldier.BUILD, Cradle.PIT, 0, StreetTests.DAWN + 500, StreetTests.DAWN + 2500);
                Scene.Pose last = null;
                boolean there = false;
                for (long now = who.since(); now <= who.until(); now++) {
                    Scene.Pose p = c.pose(who, now);
                    test.assertTrue(last == null || StreetTests.jump(p, last) < 0.4, i + " leapt from " + last + " to " + p);
                    test.assertTrue(!map.blocked(p.x(), p.z()), i + " is in the clay: " + p);
                    there |= p.act() == Scene.Act.LAY && hands.stream().anyMatch(n -> Math.hypot(n.at().x - p.x(), n.at().z - p.z()) < 1.1);
                    last = p;
                }
                if (there) came++;
            }
            test.assertTrue(came >= 36, "turned " + turns + ", only " + came + " of 40 got there");
        }
        test.succeed();
    }

    /** A crowd around something new right beside the pit, on a day when others work on it. */
    @GameTest(maxTicks = 100)
    public void aCrowdBesideThePit(GameTestHelper test) {
        Site s = StreetTests.town(16);
        Site.Building b = new Site.Building(Cradle.PLAN, StreetTests.FIRE.offset(-24, 0, -24), 0, 500);
        s.buildings.add(b);
        List<Streets.Nook> hands = Cradle.hands(s, mould(100, true));
        // Some of these are in the clay, as if the pit was begun after they had chosen where to stand.
        List<Vec3> spots = new java.util.ArrayList<>();
        for (int x = -2; x <= 8; x += 2) for (int z = 7; z <= 13; z += 2) spots.add(Vec3.atBottomCenterOf(b.corner.offset(x, 0, z)));
        Sight sight = new Sight(Vec3.atBottomCenterOf(b.corner.offset(3, 0, 11)), StreetTests.DAWN, spots);
        Works w = new Works(null, null, List.of(), Map.of(), List.of(), List.of(sight), null, null, 0, 0, hands);
        FriendlyByteBuf wire = new FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        w.write(wire);
        Works read = Works.read(wire);
        test.assertTrue(read.toString().equals(w.toString()) && !wire.isReadable(), "lost on the way");
        Streets map = Streets.of(s);
        StreetTests.everyDay(test, map, () -> StreetTests.scene(s, Streets.of(s), 0, 0).with(w), () -> StreetTests.scene(s, Streets.read(map.write()), 0, 0).with(read), 0.75);
        Scene c = StreetTests.scene(s, map, 0, 0).with(w);
        int looked = 0, worked = 0, clash = 0, most = 0;
        for (long now = StreetTests.DAWN + 600; now < StreetTests.DAWN + 9000; now += 20) {
            List<Scene.Pose> look = new java.util.ArrayList<>(), work = new java.util.ArrayList<>();
            for (int i = 0; i < 60; i++) {
                long since = StreetTests.DAWN + 500 + (now - StreetTests.DAWN - 500) / 2000 * 2000;
                Soldier who = i % 3 == 0 ? new Soldier(i, 1, Soldier.BUILD, Cradle.PIT, 0, since, since + 2000)
                        : new Soldier(i, 1, Soldier.REST, 0, 0, StreetTests.DAWN + 1, StreetTests.DAWN + 9500);
                Scene.Pose p = c.pose(who, now);
                if (p.act() == Scene.Act.HIDDEN) continue;
                test.assertTrue(!map.blocked(p.x(), p.z()), i + " is in the clay: " + p);
                if (p.act() == Scene.Act.LAY) work.add(p);
                else if (p.act() == Scene.Act.GAZE || p.act() == Scene.Act.POINT) look.add(p);
            }
            for (Scene.Pose a : look) for (Scene.Pose o : work) if (Math.hypot(a.x() - o.x(), a.z() - o.z()) < 0.25) clash++;
            looked += look.size();
            worked += work.size();
            if (!look.isEmpty() && !work.isEmpty()) most = Math.max(most, look.size() + work.size());
        }
        Clayfolk.LOG.info("Beside the pit: {} looked, {} worked, {} together at most, and {} times in the same place", looked, worked, most, clash);
        test.assertTrue(looked > 0 && worked > 0 && most > 0, "looked " + looked + ", worked " + worked);
        test.assertTrue(clash * 20 < looked, clash + " of " + looked + " stand in someone at work");
        test.succeed();
    }
}

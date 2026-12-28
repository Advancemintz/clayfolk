package dev.clayfolk.city;

import com.mojang.serialization.JsonOps;
import dev.clayfolk.Clayfolk;
import dev.clayfolk.folk.FolkContent;
import dev.clayfolk.mini.MiniBlockEntity;
import dev.clayfolk.mini.MiniContent;
import dev.clayfolk.net.Packets;
import dev.clayfolk.test.Steps;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Outposts, as the game shows them. Who goes there and what comes of it is tested in the core. */
public final class OutpostTests {
    private static final long DAY = 24_000;

    private static CoreView.Outpost post(BlockPos at, Cargo.Good ware, long clay, long waiting) {
        Cities cities = Clayfolk.cities();
        return new CoreView.Outpost(0, 1, 7, ware, -1, cities.coreX(at.getX()), cities.coreZ(at.getZ()), clay, 128, true, waiting, List.of(5L, 6L));
    }

    private static int pieces(ServerLevel level, BlockPos p) {
        return level.getBlockEntity(p) instanceof MiniBlockEntity m ? m.grid().count() : 0;
    }

    /** Goes through {@code ticks} ticks at once. */
    private static void work(ServerLevel level, Outposts outposts, List<Outposts.Camp> camps, int ticks) {
        Roads roads = new Roads(Clayfolk.cities());
        for (int now = 1; now <= ticks; now++) {
            outposts.work(level, camps, roads, now, Long.MAX_VALUE);
            if (outposts.busy()) outposts.step(1_000_000_000L);
        }
    }

    /** A quarry goes up beside what players have built, as fast as there is clay for it, and falls down once it is lost. */
    @GameTest(maxTicks = 200)
    public void anOutpostGoesUpAndComesDown(GameTestHelper test) {
        if (Clayfolk.status() == null) {
            test.succeed();
            return;
        }
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, 9000, 14000, 60);
        ServerPlayer p = Steps.survivor(test);
        p.teleportTo(at.getX() + 0.5, at.getY() + 30, at.getZ() + 0.5);
        // Somebody lives here already.
        WallTests.fill(level, at.offset(-3, 0, -3), 4, 3, 4, Blocks.OAK_PLANKS);
        Map<BlockPos, BlockState> before = WallTests.snapshot(level, at, 30);
        Outposts outposts = new Outposts(Clayfolk.cities());
        List<Outposts.Camp> camps = new ArrayList<>();
        outposts.look(level, camps, List.of(post(at, Cargo.Good.STONE, 64, 0)), List.of(), List.of(p));
        test.assertTrue(camps.size() == 1, "no room for one");
        Outposts.Camp c = camps.getFirst();
        test.assertTrue(level.getBlockState(c.site.center).is(FolkContent.HEARTH), "no fire");
        test.assertTrue(c.dig.size() > 4 && c.dig.stream().allMatch(b -> level.getBlockState(b).is(Blocks.STONE)), "nothing to dig: " + c.dig);
        Set<BlockPos> dug = new HashSet<>(c.dig);
        work(level, outposts, camps, 3000);
        int whole = Blueprint.get("tent").parts().size() + Blueprint.get("hut2").parts().size(), half = c.site.piecesUp();
        test.assertTrue(Math.abs(half - whole / 2) <= 1, half + " pieces of " + whole + " for half of the clay");
        outposts.look(level, camps, List.of(post(at, Cargo.Good.STONE, 128, 200)), List.of(), List.of(p));
        work(level, outposts, camps, 6000);
        test.assertTrue(c.site.piecesUp() == whole && c.site.buildings.size() == 2, "not finished: " + c.site.piecesUp());
        test.assertTrue(c.heap != null && pieces(level, c.heap) == 25, "a heap of " + (c.heap == null ? "nothing" : pieces(level, c.heap)));
        test.assertTrue(c.dig.size() < dug.size(), "nobody digs");
        test.assertTrue(c.site.routes.get(0).found && c.site.streets.size() >= 3 && c.site.streets.stream().allMatch(Road::finished), "no streets: " + c.site.streets.size());
        before.forEach((b, s) -> {
            if (!dug.contains(b) && Wall.natural(s) || s.is(Blocks.OAK_PLANKS)) test.assertTrue(level.getBlockState(b).equals(s), s + " at " + b.toShortString() + " is now " + level.getBlockState(b));
        });

        // It is the same after the world has been closed.
        var saved = Outposts.Camp.CODEC.encodeStart(JsonOps.INSTANCE, c).getOrThrow();
        Outposts.Camp again = Outposts.Camp.CODEC.parse(JsonOps.INSTANCE, saved).getOrThrow();
        test.assertTrue(again.id == c.id && again.ware == c.ware && again.dig.equals(c.dig) && c.heap.equals(again.heap) && again.site.piecesUp() == whole, "saved wrong");

        // Whoever takes the heap gets it once.
        test.assertTrue(Outposts.at(camps, c.site.center) == c && Outposts.broken(camps, c.heap) == c && c.heap == null, "nobody minds");

        // Far away nobody can say what has become of it. Up close they can.
        p.teleportTo(at.getX() + 180.5, at.getY() + 30, at.getZ() + 0.5);
        outposts.look(level, camps, List.of(), List.of(), List.of(p));
        test.assertTrue(camps.size() == 1 && outposts.trips().isEmpty(), "gone too soon");
        p.teleportTo(at.getX() + 0.5, at.getY() + 30, at.getZ() + 0.5);
        outposts.look(level, camps, List.of(), List.of(), List.of(p));
        test.assertTrue(camps.isEmpty() && !level.getBlockState(c.site.center).is(FolkContent.HEARTH), "still there");
        // Another one finds room beside the ruins.
        outposts.look(level, camps, List.of(post(at, Cargo.Good.STONE, 128, 0)), List.of(), List.of(p));
        test.assertTrue(camps.size() == 1 && !camps.getFirst().site.center.equals(c.site.center), "nowhere to start again");
        Steps.leave(p);
        test.succeed();
    }

    /** They fell trees that grew, down to the stump, and no logs that anybody placed. */
    @GameTest(maxTicks = 200)
    public void woodcuttersFellTrees(GameTestHelper test) {
        if (Clayfolk.status() == null) {
            test.succeed();
            return;
        }
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, 9400, 14000, 60);
        ServerPlayer p = Steps.survivor(test);
        p.teleportTo(at.getX() + 0.5, at.getY() + 30, at.getZ() + 0.5);
        TreeTests.grow(level, "birch", at.offset(8, 0, 0));
        TreeTests.grow(level, "birch", at.offset(8, 0, 6));
        BlockPos post = at.offset(-6, 0, 0);
        for (int y = 0; y < 5; y++) level.setBlock(post.above(y), Blocks.BIRCH_LOG.defaultBlockState(), Block.UPDATE_ALL);
        Outposts outposts = new Outposts(Clayfolk.cities());
        List<Outposts.Camp> camps = new ArrayList<>();
        outposts.look(level, camps, List.of(post(at, Cargo.Good.WOOD, 128, 0)), List.of(), List.of(p));
        test.assertTrue(camps.size() == 1 && camps.getFirst().dig.size() >= 6, "no trees to fell");
        List<BlockPos> logs = List.copyOf(camps.getFirst().dig);
        work(level, outposts, camps, 60_000);
        test.assertTrue(logs.stream().noneMatch(b -> level.getBlockState(b).is(Blocks.BIRCH_LOG)), "still standing");
        test.assertTrue(level.getBlockState(at.offset(8, 0, 0)).is(Blocks.BIRCH_LOG) && level.getBlockState(at.offset(8, 0, 6)).is(Blocks.BIRCH_LOG), "the stumps are gone");
        for (int y = 0; y < 5; y++) test.assertTrue(level.getBlockState(post.above(y)).is(Blocks.BIRCH_LOG), "somebody's post is gone");
        Steps.leave(p);
        test.succeed();
    }

    /** They work by day, one keeps watch at night, and nobody ever jumps. */
    @GameTest
    public void theyWorkByDayAndSleepAtNight(GameTestHelper test) {
        Vec3 fire = new Vec3(100, 64, 100), work = new Vec3(109, 62, 100);
        Map<Integer, Route> ways = Map.of(Trip.TO_WORK, new Route(List.of(fire, work), true, true), Trip.TO_BED, new Route(List.of(fire, new Vec3(98, 64, 103)), true, true));
        Trip sent = new Trip(Trip.What.CAMP, 3, 1, 3, 0, 1, 0, -1, false, fire, work, 1, ways, new Cargo(Cargo.Good.STONE, 0), List.of(7L, 1L << 32 | 9, 2L << 32 | 4));
        Trip t = Trip.read(Trip.write(List.of(sent))).getFirst();
        Set<Scene.Carry> carried = new HashSet<>();
        for (int who = 0; who < 3; who++) {
            Scene.Pose last = null;
            int digging = 0;
            for (long now = 5 * DAY; now < 7 * DAY; now++) {
                Scene.Pose pose = t.pose(who, now);
                long time = now % DAY;
                if (pose.act() == Scene.Act.DIG) digging++;
                carried.add(pose.carry());
                if (time > 13_000) test.assertTrue(who == 0 ? pose.carry() == Scene.Carry.TORCH : pose.act() == Scene.Act.HIDDEN, "up at " + time + ": " + pose);
                if (last != null && last.act() != Scene.Act.HIDDEN && pose.act() != Scene.Act.HIDDEN) {
                    double step = Math.hypot(pose.x() - last.x(), pose.z() - last.z());
                    test.assertTrue(step < 0.7, "a jump of " + step + " at " + time + " from " + last + " to " + pose);
                }
                last = pose;
            }
            test.assertTrue(digging > DAY / 2, "hardly any work done: " + digging);
        }
        test.assertTrue(carried.containsAll(List.of(Scene.Carry.TOOL, Scene.Carry.LOAD, Scene.Carry.TORCH)), "they carried " + carried);
        for (String s : List.of("outpost", "outpost.card", "outpost.held", "plundered")) test.assertTrue(Language.getInstance().has("message.clayfolk." + s), "no words for " + s);
        for (String s : List.of("clay", "stone", "wood")) test.assertTrue(Language.getInstance().has("ware.clayfolk." + s), "no words for " + s);
        test.succeed();
    }

    /** The command, the core and the game together: a real one goes up, with a road home, and its people can be hit. */
    @GameTest(maxTicks = 2400, skyAccess = true)
    public void aCampSetsOneUp(GameTestHelper test) {
        Cities cities = Clayfolk.cities();
        if (Clayfolk.status() == null) {
            test.succeed();
            return;
        }
        ServerPlayer p = Steps.survivor(test);
        Steps.visit(test, p);
        int[] city = {-1};
        // Another test may give the same camp one more, so it is about the first of them.
        Vec3[] spot = {null};
        boolean[] went = {false};
        Set<Long> hit = new HashSet<>();
        test.onEachTick(() -> {
            p.setHealth(p.getMaxHealth());
            var camp = cities.nearestCamp(p.getX(), p.getZ(), 1000);
            if (city[0] < 0) {
                if (camp == null) return;
                city[0] = cities.cityAt(camp);
                cities.join(city[0], 8); // too small to spare anyone
                cities.outpost(p.getX(), p.getZ(), Cargo.Good.STONE);
            }
            if (spot[0] == null) spot[0] = cities.seen().outposts().stream().filter(o -> o.city() == city[0] && o.open()).findFirst().map(o -> cities.place(o.x(), o.z())).orElse(null);
            if (spot[0] == null) return;
            Vec3 at = spot[0];
            // Even if it is near, as nothing goes up until someone is really close.
            if (!went[0] || Math.hypot(p.getX() - at.x, p.getZ() - at.z) > 60) {
                went[0] = true;
                WallTests.country(test, (int) at.x, (int) at.z, 60);
                p.teleportTo(at.x, Ground.top(p.level(), (int) at.x, (int) at.z) + 1, at.z);
            }
        });
        test.succeedWhen(() -> {
            test.assertTrue(city[0] >= 0, "no camp");
            Site s = spot[0] == null ? null : cities.outposts().stream().filter(x -> x.city == city[0] && x.fromCenter(spot[0].x, spot[0].z) < 50).findFirst().orElse(null);
            test.assertTrue(s != null && s.buildings.size() == 2 && s.unfinished() == null, "not up yet: " + (s == null ? "nothing at " + spot[0] : s.buildings + ", left " + s.unfinished() + ", player at " + p.position().subtract(Vec3.atBottomCenterOf(s.center))) + cities.seen().outposts() + cities.describe());
            test.assertTrue(s.streets.size() >= 3, "no streets");
            Trip t = cities.trips().stream().filter(x -> x.what() == Trip.What.CAMP && x.city() == city[0] && x.a().distanceTo(Vec3.atBottomCenterOf(s.center)) < 2).findFirst().orElse(null);
            if (hit.isEmpty()) {
                test.assertTrue(t != null, "nobody lives there");
                Vec3 at = cities.envoys().entrySet().stream().filter(e -> e.getValue().equals(t)).map(Map.Entry::getKey).findFirst().orElse(null);
                test.assertTrue(at != null, "nobody is about");
                p.teleportTo(at.x + 1, at.y, at.z);
                hit.addAll(t.party());
                for (long who : t.party()) cities.touch(p, new Packets.Touch(t.city(), (int) (who >> 32), (int) who, true));
            }
            // Others may come to live there meanwhile, so it is about these.
            long left = cities.seen().outposts().stream().filter(o -> o.city() == city[0]).flatMap(o -> o.crew().stream()).filter(hit::contains).count();
            test.assertTrue(left < hit.size(), "nobody was hit");
            Steps.leave(p);
        });
    }
}

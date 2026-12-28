package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.mini.MiniBlock;
import dev.clayfolk.mini.MiniBlockEntity;
import dev.clayfolk.test.Steps;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Long walls, their gates, and people who have to get past walls. These hold with the core missing too. */
public final class TravelTests {
    private static final int OWN = 1, RIVAL = 2;
    private long clock;

    /** A long wall from west to east, 40 blocks each way from {@code at}. */
    private static LongWall wall(GameTestHelper test, Walls walls, List<LongWall> built, BlockPos at) {
        ServerPlayer p = test.makeMockServerPlayerInLevel();
        p.teleportTo(at.getX(), at.getY(), at.getZ() + 20);
        var zero = Clayfolk.cities().place(0, 0);
        long x = (long) (at.getX() - zero.x), z = (long) (at.getZ() - zero.z);
        for (int i = 0; i < 20; i++) {
            walls.extend(test.getLevel(), built, List.of(new CoreView.LongWall(100_001, OWN, 100_002, x - 40, z, x + 40, z, 100, 100)));
            walls.flush();
        }
        Steps.leave(p);
        return built.getFirst();
    }

    private static MiniBlock.Part part(ServerLevel level, BlockPos p) {
        return MiniBlock.part(level.getBlockState(p));
    }

    /** Every column of wall or gate near here, whatever its height. */
    private static Set<BlockPos> parts(ServerLevel level, BlockPos at, int r, MiniBlock.Part part) {
        Set<BlockPos> out = new HashSet<>();
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-r, -4, -r), at.offset(r, 6, r))) if (part(level, p) == part) out.add(p.immutable());
        return out;
    }

    private static Route.Pass pass(List<LongWall> built, BlockPos at, int faction) {
        return new Route.Pass(f -> f == faction, k -> Walls.longGate(built, k), Walls.around(List.of(), built, Vec3.atBottomCenterOf(at), faction, s -> false));
    }

    @GameTest(maxTicks = 100)
    public void longWallsHaveGates(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, 6000, 12000, 72);
        List<LongWall> built = new ArrayList<>();
        Walls walls = new Walls(Clayfolk.cities());
        LongWall w = wall(test, walls, built, at);
        int gates = 0;
        for (LongWall.Stretch s : w.stretches) {
            for (Ring.Gate g : s.gates) {
                gates++;
                for (int i : g.columns) test.assertTrue(part(level, s.columns.get(i).pos()) == MiniBlock.Part.GATE, "a gap at " + s.columns.get(i).pos());
            }
        }
        test.assertTrue(gates >= 2, gates + " gates in 80 blocks of wall");
        for (int dx = -36; dx <= 36; dx++) {
            int x = at.getX() + dx;
            test.assertTrue(BlockPos.betweenClosedStream(new BlockPos(x, at.getY() - 4, at.getZ() - 12), new BlockPos(x, at.getY() + 4, at.getZ() + 12)).anyMatch(p -> part(level, p) != MiniBlock.Part.NONE), "a hole at " + dx);
        }

        // Their own people use the gates. Others go around the end, or are let past if there is none.
        BlockPos north = at.offset(5, 0, -14);
        north = new BlockPos(north.getX(), Ground.top(level, north.getX(), north.getZ()), north.getZ());
        Route own = new Route.Search(level, north, at.getX() + 5, at.getZ() + 14, pass(built, at, OWN)).look(10_000_000_000L);
        test.assertTrue(own.found && !own.asked && own.length() < 70, "their own people walk " + own.length());
        Route round = look(new Route.Search(level, north, at.getX() + 5, at.getZ() + 14, pass(built, at, RIVAL)));
        test.assertTrue(round.found && !round.asked && round.length() > own.length() + 25, "rivals walk " + round.length() + ", asking " + round.asked);
        test.assertTrue(!own.open(level, pass(built, at, RIVAL)) && own.open(level, pass(built, at, OWN)), "the gates do not matter");
        // Shut in between the wall and trees, which nobody climbs.
        for (int k = -30; k <= 30; k++) {
            for (BlockPos p : List.of(at.offset(k, 0, -30), at.offset(-30, 0, k), at.offset(30, 0, k))) {
                if (p.getZ() > at.getZ() + 6) continue;
                int y = Ground.way(level, p.getX(), p.getZ());
                BlockPos foot = new BlockPos(p.getX(), y, p.getZ());
                if (y != Ground.NONE && part(level, foot) == MiniBlock.Part.NONE) WallTests.fill(level, foot, 1, 3, 1, Blocks.OAK_LOG);
            }
        }
        Route let = look(new Route.Search(level, north, at.getX() + 5, at.getZ() + 14, pass(built, at, RIVAL)));
        test.assertTrue(let.found && let.asked && let.open(level, pass(built, at, RIVAL)), "they are stuck, found " + let.found + ", asking " + let.asked);
        // Gates of cities stay shut, whatever they say.
        Route none = look(new Route.Search(level, north, at.getX() + 5, at.getZ() + 14, pass(List.of(), at, RIVAL)));
        test.assertTrue(!none.found, "through a gate that is not on a long wall");

        // Nobody is left to look after it.
        walls.leave(level, built, List.of());
        test.assertTrue(w.left && parts(level, at, 50, MiniBlock.Part.GATE).isEmpty(), "the gates of a dead city");
        test.succeed();
    }

    private static Route look(Route.Search s) {
        for (int i = 0; i < 4; i++) {
            Route r = s.look(10_000_000_000L);
            if (r != null) return r;
        }
        return null;
    }

    /** Walls from before there were gates get them where the gaps are. */
    @GameTest(maxTicks = 100)
    public void oldLongWallsGetGates(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, 6400, 12000, 72);
        List<LongWall> built = new ArrayList<>();
        Walls walls = new Walls(Clayfolk.cities());
        LongWall w = wall(test, walls, built, at);
        Set<BlockPos> wall = parts(level, at, 50, MiniBlock.Part.WALL), gates = parts(level, at, 50, MiniBlock.Part.GATE);
        // As they were.
        for (BlockPos p : gates) level.removeBlock(p, false);
        for (BlockPos p : wall) {
            level.setBlockAndUpdate(p, level.getBlockState(p).setValue(MiniBlock.PART, MiniBlock.Part.NONE));
            ((MiniBlockEntity) level.getBlockEntity(p)).setGuard(-1);
        }
        var ops = com.mojang.serialization.JsonOps.INSTANCE;
        var json = LongWall.CODEC.encodeStart(ops, w).getOrThrow().getAsJsonObject();
        for (String k : List.of("faction", "stretches", "old", "left")) json.remove(k);
        built.set(0, LongWall.CODEC.parse(ops, json).getOrThrow());
        test.assertTrue(built.getFirst().old && built.getFirst().done.isEmpty(), "taken for a new one");
        wall(test, walls, built, at);
        Set<BlockPos> now = parts(level, at, 50, MiniBlock.Part.WALL), hung = parts(level, at, 50, MiniBlock.Part.GATE);
        test.assertTrue(hung.equals(gates), "gates at " + hung + ", not " + gates);
        test.assertTrue(now.equals(wall), "of " + wall.size() + " blocks, " + now.stream().filter(wall::contains).count() + " guard again, and " + now.stream().filter(p -> !wall.contains(p)).count() + " are new");
        test.succeed();
    }

    /** Whoever is only drawn goes through gates and around other cities, and never through a wall. */
    @GameTest(maxTicks = 200)
    public void nobodyWalksThroughWalls(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, 7000, 12000, 120), other = WallTests.country(test, 7070, 12010, 40);
        Site home = WallTests.site(at), theirs = new Site(-8, RIVAL, other, 0, 0, List.of(), 0, false, "", Map.of(), List.of(), List.of(), List.of());
        Walls walls = new Walls(Clayfolk.cities());
        for (Site s : List.of(home, theirs)) WallTests.build(test, () -> walls.work(level, s, WallTests.city(Wall.STONE, 100), clock++), () -> s.ring() != null && s.ring().finished());
        List<LongWall> built = new ArrayList<>();
        wall(test, walls, built, at.offset(0, 0, -45));
        for (int faction : new int[] {OWN, RIVAL}) {
            Around around = Walls.around(List.of(home, theirs), built, Vec3.atBottomCenterOf(at), faction, s -> s == home);
            int far = 0, waiting = 0;
            for (int i = 0; i < 360; i++) {
                double a = i * Math.PI / 180;
                Soldier scout = new Soldier(i, 0, Soldier.SCOUT, -1, 110, 0, 2000);
                Scene scene = new Scene(-7, faction, 1, at, 0, 0, false, Vec3.atBottomCenterOf(at), Vec3.atBottomCenterOf(at),
                        List.of(new Scene.Home(at, Scene.Home.HERE, List.of())), Map.of(), null, 0, 0, around);
                for (int t = 0; t <= 1000; t += 4) {
                    Scene.Pose p = scene.pose(scout, t);
                    clear(test, level, p.x(), p.z(), "a scout of " + faction);
                    if (p.act() == Scene.Act.IDLE) waiting++;
                    if (t == 1000 && home.distanceTo(p.x(), p.z()) > 95) far++;
                }
                // A camp on the move, passing by from one side to the other.
                Vec3 from = new Vec3(at.getX() + 118 * Math.cos(a), 0, at.getZ() + 118 * Math.sin(a));
                Scene band = new Scene(-7, faction, 1, at, 0, 0, false, Vec3.ZERO, Vec3.ZERO, List.of(new Scene.Home(at, Scene.Home.HERE, List.of())), Map.of(), from, 0, 1000, around);
                Soldier walker = new Soldier(i, 0, Soldier.MARCH, -1, 0, 0, 1000);
                if (theirs.distanceTo(from.x, from.z) > 34) for (int t = 0; t <= 1000; t += 2) clear(test, level, band.pose(walker, t).x(), band.pose(walker, t).z(), "a mover of " + faction);
            }
            test.assertTrue(far > 150, "only " + far + " scouts got anywhere");
            test.assertTrue(faction == OWN || waiting > 0, "nobody stopped at the wall of a rival");
        }
        test.succeed();
    }

    private static void clear(GameTestHelper test, ServerLevel level, double x, double z, String who) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        if (!Ground.loaded(level, bx, bz)) return;
        int y = Ground.top(level, bx, bz);
        test.assertTrue(y == Ground.NONE || part(level, new BlockPos(bx, y, bz)) != MiniBlock.Part.WALL, who + " is in the wall at " + bx + " " + y + " " + bz);
    }

    /** What clients are told gives them the same answers. */
    @GameTest
    public void clientsWalkTheSameWay(GameTestHelper test) {
        Around a = new Around(List.of(new Around.Round(100.123456789, 3, 31.7, List.of()), new Around.Round(0, 0, 20.3, List.of(new Vec3(19.1, 0, 2.2), new Vec3(-3, 0, 18.7)))),
                List.of(new Around.Line(List.of(new Around.Stretch(-80, 50, 0, 52.5), new Around.Stretch(0, 52.5, 80, 49)), List.of(new Vec3(-30.5, 0, 51), new Vec3(41, 0, 50.25)), false)));
        var buf = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        a.write(buf);
        Around b = Around.read(buf);
        test.assertTrue(a.same(b), "not the same walls");
        for (int i = 0; i < 90; i++) {
            double x = 200 * Math.cos(i * 0.07), z = 200 * Math.sin(i * 0.07);
            for (boolean stops : new boolean[] {false, true}) {
                Around.Way p = a.way(1.5, 2.5, x, z, stops), q = b.way(1.5, 2.5, x, z, stops);
                for (double f = 0; f <= 1; f += 0.1) test.assertTrue(p.at(f).equals(q.at(f)), "two ways to " + x + " " + z);
                test.assertTrue(stops || p.at(1).distanceTo(new Vec3(x, 0, z)) < 0.01, "they end up at " + p.at(1));
            }
        }
        test.succeed();
    }
}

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
    static LongWall wall(GameTestHelper test, Walls walls, List<LongWall> built, BlockPos at) {
        ServerPlayer p = test.makeMockServerPlayerInLevel();
        p.teleportTo(at.getX(), at.getY(), at.getZ() + 20);
        var zero = Clayfolk.cities().place(0, 0);
        long x = (long) (at.getX() - zero.x), z = (long) (at.getZ() - zero.z);
        for (int i = 0; i < 20; i++) {
            walls.extend(test.getLevel(), built, List.of(new CoreView.LongWall(100_001, OWN, 100_002, x - 40, z, x + 40, z, 100, 100, 0)));
            walls.finish();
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
        return new Route.Pass(f -> f == faction, k -> false, Walls.around(List.of(), built, Vec3.atBottomCenterOf(at), w -> w.faction == faction, s -> false));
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

        // Their own people use the gates. Others go around the end.
        BlockPos north = at.offset(5, 0, -14);
        north = new BlockPos(north.getX(), Ground.top(level, north.getX(), north.getZ()), north.getZ());
        Route own = new Route.Search(level, north, at.getX() + 5, at.getZ() + 14, pass(built, at, OWN)).look(10_000_000_000L);
        test.assertTrue(own.found && own.shut == null && own.length() < 70, "their own people walk " + own.length());
        Route round = look(new Route.Search(level, north, at.getX() + 5, at.getZ() + 14, pass(built, at, RIVAL)));
        test.assertTrue(round.found && round.shut == null && round.length() > own.length() + 25, "rivals walk " + round.length());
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
        // The gates stay shut to rivals, whichever side they live on.
        BlockPos south = new BlockPos(at.getX() + 5, Ground.top(level, at.getX() + 5, at.getZ() + 14), at.getZ() + 14);
        for (boolean home : new boolean[] {true, false}) {
            BlockPos from = home ? north : south, to = home ? south : north;
            Route shut = look(new Route.Search(level, from, to.getX(), to.getZ(), pass(built, at, RIVAL)));
            test.assertTrue(shut.shut != null && shut.shut.inside() != null && shut.shut.home() == home && shut.shut.guard() == OWN, "not shut in: " + shut.shut);
            test.assertTrue(Walls.longWall(built, Wall.key(shut.shut.gate().getX(), shut.shut.gate().getZ())) == w, "nobody's gate");
            test.assertTrue(shut.shut.cutsOff(to.getX() + 0.5, to.getZ() + 0.5) && !shut.shut.cutsOff(from.getX() + 0.5, from.getZ() + 0.5), "the wrong ones are shut in");
            test.assertTrue(shut.open(level, pass(built, at, RIVAL)) && shut.shut.back().open(level, pass(built, at, RIVAL)), "they walk through the gate");
            Vec3 a = shut.end(), b = shut.shut.back().end();
            test.assertTrue(Math.max(a.distanceTo(Vec3.atBottomCenterOf(shut.shut.gate())), b.distanceTo(Vec3.atBottomCenterOf(shut.shut.gate()))) < 8 && (a.z - at.getZ()) * (b.z - at.getZ()) < 0, "they stop at " + a + " and " + b);
            Route in = look(Route.Search.wander(level, from, pass(built, at, RIVAL)));
            test.assertTrue((in.shut != null) == home, "a camp there is" + (home ? " not" : "") + " shut in");
        }
        // Envoys are let through all the same, and so are its own people.
        Route.Pass guests = new Route.Pass(f -> f == RIVAL, k -> Walls.longGate(built, k), Walls.around(List.of(), built, Vec3.atBottomCenterOf(at), x -> true, s -> false));
        for (Route.Pass p : List.of(guests, pass(built, at, OWN))) {
            Route let = look(new Route.Search(level, north, south.getX(), south.getZ(), p));
            test.assertTrue(let.found && let.shut == null && let.open(level, p), "the gate is shut to its guests");
        }

        // Nobody is left to look after it.
        walls.leave(level, built, CoreView.EMPTY);
        test.assertTrue(w.left && parts(level, at, 50, MiniBlock.Part.GATE).isEmpty(), "the gates of a dead city");
        Route free = look(new Route.Search(level, north, south.getX(), south.getZ(), pass(built, at, RIVAL)));
        test.assertTrue(free.found && free.shut == null, "still shut in by a dead city");
        test.succeed();
    }

    private static Route look(Route.Search s) {
        for (int i = 0; i < 8; i++) {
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
            Around around = Walls.around(List.of(home, theirs), built, Vec3.atBottomCenterOf(at), w -> w.faction == faction, s -> s == home);
            int far = 0, waiting = 0, round = 0;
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
                Vec3 to = Vec3.atBottomCenterOf(at).multiply(1, 0, 1);
                boolean stuck = around.way(from.x, from.z, to.x, to.z, false).stopped();
                Around.Way detour = stuck ? Detour.find(around, from, to) : null;
                if (stuck) {
                    round++;
                    test.assertTrue(detour != null && detour.at(1).distanceTo(to) < 0.01, "no way round for a camp from " + from);
                }
                Scene band = new Scene(-7, faction, 1, at, 0, 0, false, Vec3.ZERO, Vec3.ZERO, List.of(new Scene.Home(at, Scene.Home.HERE, List.of())), Map.of(), from, 0, 1000, around, detour);
                Soldier walker = new Soldier(i, 0, Soldier.MARCH, -1, 0, 0, 1000);
                if (theirs.distanceTo(from.x, from.z) > 34) for (int t = 0; t <= 1000; t += 2) clear(test, level, band.pose(walker, t).x(), band.pose(walker, t).z(), "a mover of " + faction);
            }
            test.assertTrue(far > 150, "only " + far + " scouts got anywhere");
            test.assertTrue(faction == OWN || waiting > 0, "nobody stopped at the wall of a rival");
            test.assertTrue((round > 0) == (faction == RIVAL), round + " camps of " + faction + " went round");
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
                test.assertTrue(p.stopped() || p.at(1).distanceTo(new Vec3(x, 0, z)) < 0.01, "they end up at " + p.at(1));
                boolean over = z > 55 && Math.abs(x) < 75;
                test.assertTrue(!over || p.stopped() && p.at(1).z < 52, "they went through a gate to " + p.at(1));
            }
        }
        test.succeed();
    }

    /** Camps on the move go round the ends of walls, through their own gates, and nowhere if they are walled in. */
    @GameTest
    public void campsGoTheLongWayRound(GameTestHelper test) {
        Around.Stretch north = new Around.Stretch(-60, -60, 60, -60), east = new Around.Stretch(60, -60, 60, 60),
                south = new Around.Stretch(60, 60, -60, 60), west = new Around.Stretch(-60, 60, -60, -60);
        Vec3 in = new Vec3(5, 0, 3), out = new Vec3(-20, 0, -200);
        List<Vec3> gate = List.of(new Vec3(0, 0, 60));
        for (int open = 0; open < 3; open++) {
            boolean own = open == 2;
            List<Around.Stretch> all = open == 1 ? List.of(north, east, west) : List.of(north, east, south, west);
            Around a = new Around(List.of(new Around.Round(-70, 0, 6, List.of())), List.of(new Around.Line(all, gate, own)));
            for (Vec3[] trip : new Vec3[][] {{in, out}, {out, in}}) {
                Around.Way way = Detour.find(a, trip[0], trip[1]);
                test.assertTrue((way != null) == (open == 1 || own), "case " + open + ": " + (way == null ? "no way" : way.route().points()));
                if (way == null) continue;
                List<Vec3> p = way.route().points();
                test.assertTrue(p.getFirst().equals(trip[0]) && p.getLast().equals(trip[1]) && !way.stopped(), "it goes from " + p.getFirst() + " to " + p.getLast());
                for (int i = 1; i < p.size(); i++) for (Around.Stretch s : all) {
                    double t = Around.crosses(s, p.get(i - 1), p.get(i));
                    boolean through = own && s == south && t <= 1 && p.get(i - 1).lerp(p.get(i), t).distanceTo(gate.getFirst()) < 1;
                    test.assertTrue(t > 1 || through, "through the wall from " + p.get(i - 1) + " to " + p.get(i));
                }
            }
        }
        test.succeed();
    }
}

package dev.clayfolk.city;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.clayfolk.Clayfolk;
import dev.clayfolk.folk.GolemMob;
import dev.clayfolk.folk.SoldierMob;
import dev.clayfolk.mini.MiniBlock;
import dev.clayfolk.mini.MiniBlockEntity;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.EnumSet;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Who gets past a city wall, and how. These hold with the core missing too. */
public final class GateTests {
    private static final int RIVAL = 2;
    private long clock;

    private Site walled(GameTestHelper test, BlockPos at, int tier) {
        Site s = WallTests.site(at);
        Walls walls = new Walls(Clayfolk.cities());
        WallTests.build(test, () -> walls.work(test.getLevel(), s, WallTests.city(tier, 100), clock++), () -> s.ring() != null && s.ring().finished());
        return s;
    }

    /** The middle of a gate, and the way out of it. */
    private static Vec3[] gate(Site s, int which) {
        Ring r = s.ring();
        Vec3 sum = Vec3.ZERO;
        var g = r.gates().get(which);
        for (int i : g.columns) sum = sum.add(Vec3.atBottomCenterOf(r.columns.get(i).pos()));
        Vec3 at = sum.scale(1.0 / g.columns.size());
        return new Vec3[] {at, at.subtract(Vec3.atBottomCenterOf(s.center)).multiply(1, 0, 1).normalize()};
    }

    private static SoldierMob soldier(ServerLevel level, Vec3 at, int faction) {
        return SoldierMob.send(level, at, SoldierMob.Role.WARRIOR, faction, -2, false);
    }

    private static boolean inside(Site s, LivingEntity m) {
        return s.ring().inside(m.getX(), m.getZ());
    }

    /** The lowest wall is no easier than the highest, from any side. */
    private void nobodyClimbs(GameTestHelper test, int x, int tier) {
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, x, 9600, 48);
        Site s = walled(test, at, tier);
        List<SoldierMob> rivals = new ArrayList<>(), own = new ArrayList<>();
        List<GolemMob> giants = new ArrayList<>(), ours = new ArrayList<>();
        for (GolemMob.Kind k : GolemMob.Kind.values()) {
            if (k == GolemMob.Kind.COLOSSUS) continue; // it steps over them, see ColossusTests
            for (int i = 0; i < 4; i++) {
                double a = (i * 2 + 1 + k.ordinal() * 0.4) * Math.PI / 4;
                giants.add(GolemMob.send(level, Vec3.atBottomCenterOf(at).add(new Vec3(Math.cos(a), 0, Math.sin(a)).scale(s.ring().radius + 9)), k, RIVAL, -2, 40, 40));
            }
            Vec3[] w = gate(s, k.ordinal());
            ours.add(GolemMob.send(level, w[0].add(w[1].scale(9)), k, s.faction, -7, 40, 40));
        }
        test.assertTrue(!giants.contains(null) && !ours.contains(null), "no room for a giant");
        for (GolemMob m : giants) m.post = m.home = Vec3.atBottomCenterOf(at);
        for (GolemMob m : ours) m.post = m.home = Vec3.atBottomCenterOf(at);
        for (int i = 0; i < 12; i++) {
            double a = i * Math.PI / 6;
            Vec3 out = new Vec3(Math.cos(a), 0, Math.sin(a));
            rivals.add(soldier(level, Vec3.atBottomCenterOf(at).add(out.scale(s.ring().radius + 7)), RIVAL));
        }
        for (int g = 0; g < 4; g++) {
            Vec3[] w = gate(s, g);
            own.add(soldier(level, w[0].add(w[1].scale(5)), s.faction));
        }
        for (SoldierMob m : rivals) m.post = Vec3.atBottomCenterOf(at);
        for (SoldierMob m : own) m.post = Vec3.atBottomCenterOf(at);
        test.onEachTick(() -> {
            for (SoldierMob m : rivals) {
                test.assertTrue(!inside(s, m), "a rival got over a wall of kind " + tier + " at " + m.position());
                // Hopping does not help either.
                if (m.tickCount % 15 == 0 && m.onGround()) m.setDeltaMovement(m.getDeltaMovement().add(0, 0.42, 0));
            }
            for (GolemMob m : giants) {
                test.assertTrue(!inside(s, m), "a rival " + m.kind() + " stepped over a wall of kind " + tier + " at " + m.position());
                // As when they go for someone: straight at it, whatever the path says.
                if (m.tickCount > 200) m.getMoveControl().setWantedPosition(m.post.x, m.post.y, m.post.z, 1.2);
            }
        });
        test.runAfterDelay(400, () -> {
            for (SoldierMob m : own) test.assertTrue(inside(s, m), "locked out of their own city, at " + m.position().subtract(Vec3.atBottomCenterOf(at)) + " by a wall of kind " + tier);
            for (GolemMob m : ours) test.assertTrue(inside(s, m), "their own " + m.kind() + " is locked out, at " + m.position().subtract(Vec3.atBottomCenterOf(at)) + " by a wall of kind " + tier);
            test.assertTrue(giants.stream().anyMatch(m -> s.ring().outline(s.center).in(m.getX(), m.getZ(), -3)), "the giants never tried");
            giants.forEach(GolemMob::discard);
            ours.forEach(GolemMob::discard);
            test.assertTrue(rivals.stream().anyMatch(m -> s.ring().outline(s.center).in(m.getX(), m.getZ(), -3)), "they never tried");
            rivals.forEach(SoldierMob::discard);
            own.forEach(SoldierMob::discard);
            test.succeed();
        });
    }

    @GameTest(maxTicks = 500)
    public void aFenceStopsRivals(GameTestHelper test) {
        nobodyClimbs(test, 6000, Wall.FENCE);
    }

    @GameTest(maxTicks = 500)
    public void anEarthWallStopsRivals(GameTestHelper test) {
        nobodyClimbs(test, 6400, Wall.EARTH);
    }

    @GameTest(maxTicks = 500)
    public void aStoneWallStopsRivals(GameTestHelper test) {
        nobodyClimbs(test, 6800, Wall.STONE);
    }

    @GameTest(maxTicks = 500)
    public void aGreatWallStopsRivals(GameTestHelper test) {
        nobodyClimbs(test, 7200, Wall.GREAT);
    }

    /** A hole is a way in. */
    @GameTest(maxTicks = 400)
    public void aBrokenGateStopsNobody(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, 7600, 9600, 48);
        Site s = walled(test, at, Wall.STONE);
        Vec3[] w = gate(s, 0);
        for (int i : s.ring().gates().getFirst().columns) Wall.smash(level, s.ring().tier, s.ring().columns.get(i));
        SoldierMob m = soldier(level, w[0].add(w[1].scale(5)), RIVAL);
        m.post = Vec3.atBottomCenterOf(at);
        test.succeedWhen(() -> {
            test.assertTrue(inside(s, m), "still outside");
            m.discard();
        });
    }

    private static int across(ServerLevel level, BlockPos p) {
        // Pieces of the door that stand in the middle of the way.
        int n = 0;
        if (level.getBlockEntity(p) instanceof MiniBlockEntity m) for (int i = 0; i < 16; i++) if ((i % 4 == 1 || i / 4 == 1) && m.grid().get(i % 4, 1, i / 4) != null) n++;
        return n;
    }

    @GameTest(maxTicks = 100)
    public void gatesSwing(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, 8000, 9600, 48);
        Site s = walled(test, at, Wall.GREAT);
        BlockPos g = s.ring().columns.get(s.ring().gates().getFirst().columns.getFirst()).pos();
        int shut = across(level, g);
        test.assertTrue(shut >= 3, "a shut gate with " + shut + " pieces across");
        Gates.tend(level, s, List.of(Vec3.atBottomCenterOf(g)));
        test.assertTrue(across(level, g) < shut && s.ring().gates().stream().filter(x -> x.open).count() == 1, "it did not open, or others did");
        Gates.tend(level, s, List.of());
        test.assertTrue(across(level, g) == shut, "it did not shut");
        // One that is broken down stays down until it is mended.
        Wall.smash(level, Wall.GREAT, s.ring().columns.get(s.ring().gates().getFirst().columns.getFirst()));
        Gates.tend(level, s, List.of(Vec3.atBottomCenterOf(g)));
        Gates.tend(level, s, List.of());
        test.assertTrue(level.getBlockState(g).isAir(), "it mended itself");
        Walls walls = new Walls(Clayfolk.cities());
        for (int i = 0; i < s.ring().columns.size() * 5 + Walls.WAIT + 10; i++) walls.work(level, s, WallTests.city(Wall.GREAT, 100), clock++);
        test.assertTrue(across(level, g) == shut, "nobody mended it");
        test.succeed();
    }

    /** Walls built before they stopped anyone get to work too, but not what players made. */
    @GameTest(maxTicks = 100)
    public void oldWallsAreTakenOver(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, 8400, 9600, 48);
        Site s = walled(test, at, Wall.EARTH);
        for (Wall.Column c : s.ring().columns) {
            var state = level.getBlockState(c.pos());
            if (c.gate()) level.removeBlock(c.pos(), false);
            else level.setBlockAndUpdate(c.pos(), state.setValue(MiniBlock.PART, MiniBlock.Part.NONE));
        }
        Walls walls = new Walls(Clayfolk.cities());
        for (int i = 0; i < s.ring().columns.size() * 5 + 10; i++) walls.work(level, s, WallTests.city(Wall.EARTH, 100), clock++);
        for (Wall.Column c : s.ring().columns) {
            test.assertTrue(MiniBlock.part(level.getBlockState(c.pos())) == (c.gate() ? MiniBlock.Part.GATE : MiniBlock.Part.WALL), "not taken over at " + c.pos());
        }
        // And a dead city's wall is only rubble.
        Walls.decay(level, s, level.getRandom());
        for (Wall.Column c : s.ring().columns) test.assertTrue(MiniBlock.part(level.getBlockState(c.pos())) == MiniBlock.Part.NONE, "still guarded at " + c.pos());
        test.succeed();
    }

    // ---- Raids ----

    private void raid(GameTestHelper test, int x, String way, boolean won, boolean fooled) {
        raid(test, x, way, won, fooled, "{}");
    }

    /** {@code more} is what the news says about engines and fusers. */
    private void raid(GameTestHelper test, int x, String way, boolean won, boolean fooled, String more) {
        raid(test, x, way, won, fooled, more, List.of());
    }

    private void raid(GameTestHelper test, int x, String way, boolean won, boolean fooled, String more, List<Critter> mounts) {
        Cities cities = Clayfolk.cities();
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, x, 9600, 48);
        Site s = walled(test, at, Wall.STONE);
        JsonObject n = JsonParser.parseString("{\"attackers\":6,\"defenders\":6,\"attacking_golems\":[],\"defending_golems\":[]}").getAsJsonObject();
        JsonParser.parseString(more).getAsJsonObject().asMap().forEach(n::add);
        n.addProperty("won", won);
        n.addProperty("fooled", fooled);
        n.addProperty("way", way);
        ServerPlayer p = test.makeMockServerPlayerInLevel();
        p.teleportTo(at.getX(), at.getY() + 20, at.getZ());
        Director director = new Director(cities);
        Siege siege = Siege.lay(cities, director, s, s.ring(), RIVAL, null, way, won, fooled, n, null, mounts);
        test.assertTrue(siege != null && s.siege, "no siege");
        boolean[] seen = new boolean[4]; // someone got in, a horse was there, everything over, someone crossed on an animal
        Set<Critter> ridden = EnumSet.noneOf(Critter.class);
        AABB all = new AABB(at).inflate(48, 20, 48);
        long began = level.getGameTime();
        test.onEachTick(() -> {
            if (seen[2]) return;
            boolean on = siege.tick(level);
            var rivals = level.getEntitiesOfClass(SoldierMob.class, all, m -> m.getFaction() == RIVAL && m.isAlive());
            // Not only on top of it.
            seen[0] |= rivals.stream().anyMatch(m -> inside(s, m) && s.ring().columns.stream().allMatch(c -> Vec3.atBottomCenterOf(c.pos()).subtract(m.position()).horizontalDistance() > 1.5));
            for (SoldierMob m : rivals) {
                if (!m.isPassenger()) continue;
                Critter k = Critter.of(m.getVehicle());
                ridden.add(k);
                // The ring is not round, so what counts is how far the nearest piece of wall is.
                double off = s.ring().columns.stream().mapToDouble(c -> Vec3.atBottomCenterOf(c.pos()).subtract(m.position()).horizontalDistance()).min().orElseThrow();
                seen[3] |= k.crosses() && inside(s, m) && off > 1;
            }
            seen[1] |= !level.getEntitiesOfClass(net.minecraft.world.entity.Display.class, all).isEmpty();
            if (on) return;
            seen[2] = true;
            long down = s.ring().columns.stream().filter(c -> level.getBlockState(c.pos()).isAir()).count();
            long gates = s.ring().columns.stream().filter(c -> c.gate() && level.getBlockState(c.pos()).isAir()).count();
            Clayfolk.LOG.info("Raid by {}: over after {} ticks, {} columns down, left: {}", way, level.getGameTime() - began, down, level.getEntitiesOfClass(SoldierMob.class, all, LivingEntity::isAlive).stream()
                    .map(m -> m.getFaction() + " " + m.role + " " + m.blockPosition().subtract(at).toShortString()).toList());
            int losers = won ? s.faction : RIVAL;
            test.assertTrue(level.getEntitiesOfClass(SoldierMob.class, all, m -> m.isAlive() && m.getFaction() == losers).isEmpty(), "the wrong side won, or nobody did");
            test.assertTrue(seen[0] == won, won ? "they never got in" : "they got in though they lost");
            test.assertTrue((down > 0) == (won && !fooled && !way.equals("ladder")), down + " columns down");
            test.assertTrue((gates > 0) == (won && way.equals("gate")), gates + " gate columns down");
            // The core has already counted these.
            test.assertTrue(s.ring().gaps.size() == down, down + " columns down, and it knows of " + s.ring().gaps);
            test.assertTrue(seen[1] == (way.equals("gift") || n.has("engine")), "horse or engine: " + seen[1]);
            test.assertTrue(level.getEntitiesOfClass(net.minecraft.world.entity.Display.class, all).isEmpty(), "the horse or an engine is still there");
            test.assertTrue(!s.siege, "nobody may mend the wall");
            test.assertTrue(ridden.equals(mounts.isEmpty() ? Set.of() : EnumSet.copyOf(mounts)), "they rode " + ridden);
            test.assertTrue(mounts.isEmpty() || seen[3] == won, "riders got in: " + seen[3]);
            var left = level.getEntitiesOfClass(SoldierMob.class, all, m -> m.isNoAi() || m.isInWall());
            test.assertTrue(left.isEmpty(), "stuck: " + left);
            level.getEntitiesOfClass(SoldierMob.class, all).forEach(SoldierMob::discard);
            dev.clayfolk.test.Steps.leave(p);
            test.succeed();
        });
    }

    @GameTest(maxTicks = 1400)
    public void raidersBreakAGate(GameTestHelper test) {
        raid(test, 9000, "gate", true, false);
    }

    @GameTest(maxTicks = 1400)
    public void aGateHolds(GameTestHelper test) {
        raid(test, 9400, "gate", false, false);
    }

    @GameTest(maxTicks = 1400)
    public void raidersBreakTheWall(GameTestHelper test) {
        raid(test, 9800, "wall", true, false);
    }

    @GameTest(maxTicks = 1400)
    public void aHorseIsLetIn(GameTestHelper test) {
        raid(test, 10_200, "gift", true, true);
    }

    @GameTest(maxTicks = 1400)
    public void aHorseIsLeftOutside(GameTestHelper test) {
        raid(test, 10_600, "gift", false, false);
    }

    @GameTest(maxTicks = 1400)
    public void falseFriendsAreLetIn(GameTestHelper test) {
        raid(test, 11_000, "guests", true, true);
    }

    private static final String ARMS = "\"arms\":[[25,25,25,25],[30,20,40,10]]";

    @GameTest(maxTicks = 1400)
    public void raidersClimbIn(GameTestHelper test) {
        raid(test, 11_400, "ladder", true, false, "{\"engine\":\"ladder\"," + ARMS + "}");
    }

    @GameTest(maxTicks = 1400)
    public void aLadderIsPushedOff(GameTestHelper test) {
        raid(test, 11_800, "ladder", false, false, "{\"engine\":\"ladder\"," + ARMS + "}");
    }

    @GameTest(maxTicks = 1400)
    public void aCatapultMakesAHole(GameTestHelper test) {
        raid(test, 12_200, "catapult", true, false, "{\"engine\":\"catapult\"," + ARMS + "}");
    }

    @GameTest(maxTicks = 1400)
    public void aCatapultIsShotToPieces(GameTestHelper test) {
        raid(test, 12_600, "catapult", false, false, "{\"engine\":\"catapult\",\"wrecked\":true," + ARMS + "}");
    }

    @GameTest(maxTicks = 1400)
    public void fusersMakeAHole(GameTestHelper test) {
        raid(test, 13_000, "fuse", true, false, "{\"fusers\":6,\"through\":4," + ARMS + "}");
    }

    @GameTest(maxTicks = 1400)
    public void fusersAreNotEnough(GameTestHelper test) {
        raid(test, 13_400, "fuse", false, false, "{\"fusers\":6,\"through\":2," + ARMS + "}");
    }

    @GameTest(maxTicks = 1400)
    public void ridersCrossTheWall(GameTestHelper test) {
        raid(test, 13_800, "gate", true, false, "{}", List.of(Critter.SPIDER, Critter.FROG, Critter.BEE));
    }

    @GameTest(maxTicks = 1400)
    public void ridersDigUnderAndRideThrough(GameTestHelper test) {
        raid(test, 14_200, "wall", true, false, "{}", List.of(Critter.CAT, Critter.SILVERFISH));
    }

    @GameTest(maxTicks = 1400)
    public void ridersAreThrownBack(GameTestHelper test) {
        raid(test, 14_600, "gate", false, false, "{}", List.of(Critter.SPIDER, Critter.SILVERFISH, Critter.CAT));
    }

    /** They hurt each other and giants, but no block, and fizzle in water. */
    @GameTest(maxTicks = 400)
    public void fusersHarmNoBlocks(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, 15_000, 9600, 16); // the water would spoil it for others
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-2, 0, -2), at.offset(2, 0, 2))) if (!p.equals(at)) level.setBlockAndUpdate(p, net.minecraft.world.level.block.Blocks.GLASS.defaultBlockState());
        WallTests.ready(test, at, 8, () -> {
            Vec3 mid = Vec3.atBottomCenterOf(at);
            SoldierMob friend = SoldierMob.send(level, mid, SoldierMob.Role.SCOUT, RIVAL, -2, false), foe = SoldierMob.send(level, mid, SoldierMob.Role.SCOUT, 1, -3, false);
            SoldierMob.send(level, mid, SoldierMob.Role.FUSER, RIVAL, -2, false).blow(level);
            test.assertTrue(friend.getHealth() == 4 && foe.getHealth() < 4, "it hurt " + friend.getHealth() + " and " + foe.getHealth());
            test.assertTrue(BlockPos.betweenClosedStream(at.offset(-2, 0, -2), at.offset(2, 0, 2)).filter(p -> level.getBlockState(p).is(net.minecraft.world.level.block.Blocks.GLASS)).count() == 24, "it broke glass");
            friend.discard();
            foe.discard();
            level.setBlockAndUpdate(at, net.minecraft.world.level.block.Blocks.WATER.defaultBlockState());
            SoldierMob wet = SoldierMob.send(level, mid, SoldierMob.Role.FUSER, RIVAL, -2, false);
            test.succeedWhen(() -> test.assertTrue(wet.isRemoved(), "a wet fuse still burns"));
        });
    }

    /** Two with bows and a wall between them do not wait for ever. */
    @GameTest(maxTicks = 4000)
    public void archersFindAWayRound(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        // New ground may take long to load on a slow machine, so their time counts from when they are there.
        long[] began = {Long.MAX_VALUE};
        BlockPos at = WallTests.country(test, 15_400, 9600, 24);
        WallTests.fill(level, at.offset(0, 0, -6), 1, 4, 13, net.minecraft.world.level.block.Blocks.STONE);
        List<SoldierMob> both = new java.util.ArrayList<>();
        WallTests.ready(test, at, 16, () -> {
            for (int side : new int[] {-1, 1}) both.add(SoldierMob.send(level, Vec3.atBottomCenterOf(at.offset(side * 3, 0, 0)), SoldierMob.Role.ARCHER, side < 0 ? 1 : RIVAL, side < 0 ? -3 : -2, false));
            both.get(0).fight(both.get(1));
            both.get(1).fight(both.get(0));
            began[0] = level.getGameTime();
        });
        test.onEachTick(() -> test.assertTrue(level.getGameTime() < began[0] || level.getGameTime() - began[0] < 1100, "after 1100 ticks still " + both));
        test.succeedWhen(() -> {
            test.assertTrue(both.stream().filter(SoldierMob::isAlive).count() == 1, "still " + both);
            both.forEach(SoldierMob::discard);
        });
    }

    /** Whatever they ride, they get near enough to hit somebody. */
    @GameTest(maxTicks = 500)
    public void ridersOfAllKindsHit(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, 15_800, 9600, 48);
        java.util.Map<Critter, List<SoldierMob>> pairs = new java.util.EnumMap<>(Critter.class);
        WallTests.ready(test, at, 46, () -> {
            for (Critter k : Critter.values()) {
                Vec3 p = Vec3.atBottomCenterOf(at.offset(k.ordinal() * 10 - 40, 0, 0));
                SoldierMob m = SoldierMob.send(level, p, SoldierMob.Role.WARRIOR, RIVAL, -2, false), foe = SoldierMob.send(level, p.add(3, 0, 1), SoldierMob.Role.SCOUT, 1, -3, false);
                Stables.ride(level, m, k);
                foe.setNoAi(true);
                m.fight(foe);
                pairs.put(k, List.of(m, foe));
            }
        });
        test.succeedWhen(() -> {
            test.assertTrue(!pairs.isEmpty(), "not begun");
            pairs.forEach((k, p) -> test.assertTrue(!p.get(1).isAlive(), "nobody was hit from a " + k));
            pairs.values().forEach(p -> {
                if (p.get(0).getVehicle() != null) p.get(0).getVehicle().discard();
                p.get(0).discard();
            });
        });
    }

    /** In a great city the look at where everyone is once began again and again, never got to the end, and no gate moved. */
    @GameTest
    public void lookingForPeopleGetsToTheEnd(GameTestHelper test) {
        List<Soldier> people = new ArrayList<>();
        for (int i = 0; i < 50; i++) people.add(new Soldier(i, 0, Soldier.REST, -1, 0, 0, 1));
        List<Integer> asked = new ArrayList<>();
        Gates.Crowd all = new Gates.Crowd(people, p -> {
            asked.add(p.index());
            return p.index() % 5 == 0 ? null : new Vec3(p.index(), 0, 0);
        });
        int looks = 1;
        while (!all.look(System.nanoTime() - 1)) test.assertTrue(looks++ < 50, "it does not get anywhere");
        test.assertTrue(looks == 50 && asked.equals(java.util.stream.IntStream.range(0, 50).boxed().toList()), looks + " looks at " + asked);
        test.assertTrue(all.found.size() == 40 && all.look(System.nanoTime() - 1) && asked.size() == 50, "found " + all.found.size());
        test.succeed();
    }

    /** A ring through these corners, one column after another, with a gate at the one that is {@code gate}. */
    private static Ring ring(BlockPos gate, BlockPos... corners) {
        List<BlockPos> line = new ArrayList<>();
        for (int i = 0; i < corners.length; i++) {
            BlockPos a = corners[i], b = corners[(i + 1) % corners.length];
            int n = a.distManhattan(b), dx = Integer.signum(b.getX() - a.getX()), dz = Integer.signum(b.getZ() - a.getZ());
            for (int k = 0; k < n; k++) line.add(a.offset(dx * k, 0, dz * k));
        }
        List<Wall.Column> wall = Wall.join(line, true);
        Wall.gate(wall, line.indexOf(gate));
        return new Ring(Wall.STONE, 20, wall, 0, wall.size());
    }

    /** Raiders once lined up along the wall, or inside it, where a gate was on a step to the side. */
    @GameTest
    public void theWayOutOfAGateIsOut(GameTestHelper test) {
        BlockPos fire = new BlockPos(0, 64, 0);
        // The west side runs north and south, and moves over by one half way. The gate is right there.
        Ring step = ring(new BlockPos(-20, 64, 0), new BlockPos(-20, 64, 0), new BlockPos(-19, 64, 0), new BlockPos(-19, 64, -20), new BlockPos(20, 64, -20), new BlockPos(20, 64, 20), new BlockPos(-20, 64, 20));
        List<Integer> gate = step.gates().getFirst().columns;
        Vec3 at = Siege.middle(step, gate), out = step.out(gate, fire);
        test.assertTrue(gate.size() == 2 && out.x < -0.9, "out is " + out + " at " + at);
        test.assertTrue(Siege.sides(step, at, out), "they would not stand outside");
        // A plain gate in the same wall is gone through at right angles.
        Ring plain = ring(new BlockPos(-19, 64, -10), new BlockPos(-20, 64, 0), new BlockPos(-19, 64, 0), new BlockPos(-19, 64, -20), new BlockPos(20, 64, -20), new BlockPos(20, 64, 20), new BlockPos(-20, 64, 20));
        out = plain.out(plain.gates().getFirst().columns, fire);
        test.assertTrue(out.x == -1 && out.z == 0, "out of a plain gate is " + out);
        // Here the wall comes back round in front of the gate, five steps out.
        Ring bend = ring(new BlockPos(-10, 64, 0), new BlockPos(-10, 64, 8), new BlockPos(-10, 64, -8), new BlockPos(-13, 64, -8), new BlockPos(-13, 64, 8), new BlockPos(-17, 64, 8), new BlockPos(-17, 64, -20), new BlockPos(20, 64, -20), new BlockPos(20, 64, 20), new BlockPos(-10, 64, 20));
        gate = bend.gates().getFirst().columns;
        test.assertTrue(!Siege.sides(bend, Siege.middle(bend, gate), bend.out(gate, fire)), "no room between two walls");
        test.succeed();
    }
}

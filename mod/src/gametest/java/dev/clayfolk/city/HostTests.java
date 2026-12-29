package dev.clayfolk.city;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.clayfolk.Clayfolk;
import dev.clayfolk.folk.GolemMob;
import dev.clayfolk.folk.SoldierMob;
import dev.clayfolk.test.Steps;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Armies that wait outside a city, and the weapons made before they set out. These hold with the core missing too. */
public final class HostTests {
    private static final int RIVAL = 2;
    private long clock;

    private Site walled(GameTestHelper test, BlockPos at) {
        Site s = WallTests.site(at);
        Walls walls = new Walls(Clayfolk.cities());
        WallTests.build(test, () -> walls.work(test.getLevel(), s, WallTests.city(Wall.STONE, 100), clock++), () -> s.ring() != null && s.ring().finished());
        return s;
    }

    private static Host raise(Director d, Site s, String goal) {
        return Host.raise(Clayfolk.cities(), d, s, new CoreView.Demand(3, goal, Clayfolk.cities().view().now() + 1200, 40, 90, 30), RIVAL, null, new JsonObject());
    }

    private static List<SoldierMob> of(ServerLevel level, BlockPos at, int faction) {
        return level.getEntitiesOfClass(SoldierMob.class, new AABB(at).inflate(48, 20, 48), m -> m.getFaction() == faction && m.isAlive());
    }

    private static double far(Site s, List<SoldierMob> who) {
        return who.stream().mapToDouble(m -> s.fromCenter(m.getX(), m.getZ())).average().orElse(0);
    }

    /** Too tall to miss, and it breaks nothing on the way there or back. */
    @GameTest(maxTicks = 1500)
    public void aColossusComesWithThem(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, 21_500, 10_400, 48);
        Site s = walled(test, at);
        var before = WallTests.snapshot(level, at, 40);
        Director d = new Director(Clayfolk.cities());
        Host h = Host.raise(Clayfolk.cities(), d, s, new CoreView.Demand(3, "rule", Clayfolk.cities().view().now() + 1200, 40, 90, 30), RIVAL, null,
                JsonParser.parseString("{\"golems\":[0,3]}").getAsJsonObject());
        GolemMob big = h == null ? null : h.big();
        test.assertTrue(big != null && big.kind() == GolemMob.Kind.COLOSSUS, "it stayed at home");
        int[] ticks = {0};
        boolean[] over = {false};
        test.onEachTick(() -> {
            if (over[0]) return;
            boolean on = h.tick(level);
            if (big.isAlive()) test.assertTrue(!s.ring().inside(big.getX(), big.getZ()), "it went in without an answer");
            // It waits as long as they do, which can be a minute.
            if (ticks[0] < 1000) test.assertTrue(big.isAlive() && d.showsFor(big) > 0, "it was gone after " + ticks[0]);
            if (++ticks[0] == 1000) h.leave(false);
            if (ticks[0] <= 1000 || on) return;
            over[0] = true;
            test.assertTrue(!big.isAlive() || big.isRemoved(), "it was left behind");
            var after = WallTests.snapshot(level, at, 40);
            before.forEach((p, state) -> test.assertTrue(state.equals(after.get(p)), "it broke " + state + " at " + p));
            test.succeed();
        });
    }

    /** They stay outside, step back when a player stands with the city, and go away again. */
    private void waits(GameTestHelper test, int x, boolean wall) {
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, x, 10_400, 48);
        Site s = wall ? walled(test, at) : WallTests.site(at);
        Host h = raise(new Director(Clayfolk.cities()), s, "rule");
        test.assertTrue(h != null && h.army().size() >= 10 && h.guards().size() == 4, "no army");
        test.assertTrue(h.army().stream().filter(m -> !m.getItemBySlot(EquipmentSlot.HEAD).isEmpty()).count() == 2, "no flags");
        test.assertTrue(!h.army().getFirst().getBubble().isEmpty(), "nobody says what they want");
        java.util.function.Predicate<SoldierMob> in = m -> wall ? s.ring().inside(m.getX(), m.getZ()) : s.fromCenter(m.getX(), m.getZ()) < 13;
        double[] before = new double[1];
        ServerPlayer p = test.makeMockServerPlayerInLevel();
        p.teleportTo(at.getX(), at.getY() + 30, at.getZ() + 45);
        boolean[] over = new boolean[1];
        test.onEachTick(() -> {
            if (!over[0]) over[0] = !h.tick(level);
            for (SoldierMob m : h.army()) test.assertTrue(!in.test(m), "one of them went in");
        });
        test.runAfterDelay(200, () -> {
            before[0] = far(s, h.army());
            test.assertTrue(h.army().stream().allMatch(m -> m.position().distanceTo(m.post) < 0.7), "they do not stand in their places");
            test.assertTrue(h.guards().stream().allMatch(in), "the guards went out");
            p.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 3.5);
        });
        test.runAfterDelay(320, () -> {
            test.assertTrue(far(s, h.army()) > before[0] + 2, "they do not mind a giant: " + before[0] + " and now " + far(s, h.army()));
            test.assertTrue(h.army().stream().allMatch(m -> m.position().distanceTo(m.post) < 0.7), "they do not stand in their new places");
            h.leave(false);
        });
        test.runAfterDelay(760, () -> {
            test.assertTrue(over[0] && of(level, at, RIVAL).isEmpty(), "they are still here");
            if (wall) test.assertTrue(s.ring().columns.stream().noneMatch(c -> level.getBlockState(c.pos()).isAir()), "the wall was harmed");
            of(level, at, s.faction).forEach(SoldierMob::discard);
            Steps.leave(p);
            test.succeed();
        });
    }

    /** Paths may end a block early, so from anywhere near they must still walk the rest. */
    @GameTest(maxTicks = 400)
    public void theyWalkTheLastStep(GameTestHelper test) {
        BlockPos at = WallTests.country(test, 8800, 13_600, 48);
        List<SoldierMob> all = new java.util.ArrayList<>();
        Director d = new Director(Clayfolk.cities());
        WallTests.ready(test, at, 40, () -> {
            for (int i = 0; i < 64; i++) {
                Vec3 post = Vec3.atBottomCenterOf(at).add((i % 8 - 4) * 8 + (i % 5) * 0.2, 0, (i / 8 - 4) * 8 + (i % 3) * 0.3);
                double a = i * 2.4, far = 2.01 + (i % 6) * 0.1;
                SoldierMob m = d.fighter(post.add(Math.cos(a) * far, 0, Math.sin(a) * far), RIVAL, SoldierMob.Role.WARRIOR, 8, Siege.RAIDERS, 4000);
                m.holds = true;
                m.post = post;
                all.add(m);
            }
            test.runAfterDelay(100, () -> {
                List<String> late = all.stream().filter(m -> m.position().distanceTo(m.post) >= 0.7).map(m -> m.position().subtract(m.post).toString()).toList();
                all.forEach(SoldierMob::discard);
                test.assertTrue(late.isEmpty(), late.size() + " stopped before their places: " + late);
                test.succeed();
            });
        });
    }

    @GameTest(maxTicks = 900)
    public void anArmyWaitsBeforeAWall(GameTestHelper test) {
        waits(test, 6000, true);
    }

    @GameTest(maxTicks = 900)
    public void anArmyWaitsBeforeACamp(GameTestHelper test) {
        waits(test, 6400, false);
    }

    /** The people who stood there are the ones who fight. */
    private void fights(GameTestHelper test, int x, boolean won, boolean yielded) {
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, x, 10_400, 48);
        Site s = walled(test, at);
        ServerPlayer p = test.makeMockServerPlayerInLevel();
        p.teleportTo(at.getX(), at.getY() + 30, at.getZ() + 45);
        Director director = new Director(Clayfolk.cities());
        Host[] host = new Host[1];
        JsonObject n = JsonParser.parseString("{\"attackers\":6,\"defenders\":6,\"attacking_golems\":[],\"defending_golems\":[],\"way\":\"gate\",\"won\":" + won + ",\"yielded\":" + yielded + "}").getAsJsonObject();
        Siege[] siege = new Siege[1];
        long[] since = new long[1];
        WallTests.ready(test, at, 32, () -> {
            host[0] = raise(director, s, "rule");
            test.assertTrue(host[0] != null, "no army");
            since[0] = level.getGameTime();
        });
        test.onEachTick(() -> {
            if (since[0] == 0 || level.getGameTime() - since[0] != 150) return;
            Host h = host[0];
            var stood = List.copyOf(h.army());
            siege[0] = Siege.lay(Clayfolk.cities(), director, s, s.ring(), RIVAL, null, "gate", won, false, n, h);
            var now = of(level, at, RIVAL);
            test.assertTrue(siege[0] != null && now.size() == 9 && stood.containsAll(now), now.size() + " raiders, not all from the army");
            test.assertTrue(of(level, at, s.faction).size() == 6, "not six defenders");
        });
        test.onEachTick(() -> {
            if (siege[0] == null || siege[0].tick(level)) return;
            siege[0] = null;
            int us = of(level, at, s.faction).size(), them = of(level, at, RIVAL).size();
            Clayfolk.LOG.info("After waiting: {} of ours and {} of theirs left", us, them);
            if (yielded) test.assertTrue(us > 0 && them > 0, "a fight to the death, " + us + " and " + them);
            else test.assertTrue(won ? us == 0 && them > 0 : us > 0 && them == 0, "the wrong side won, " + us + " and " + them);
            level.getEntitiesOfClass(SoldierMob.class, new AABB(at).inflate(48, 20, 48), LivingEntity::isAlive).forEach(SoldierMob::discard);
            Steps.leave(p);
            test.succeed();
        });
    }

    @GameTest(maxTicks = 1500)
    public void theyAttackAfterWaiting(GameTestHelper test) {
        fights(test, 6800, true, false);
    }

    @GameTest(maxTicks = 1500)
    public void theyFailAfterWaiting(GameTestHelper test) {
        fights(test, 7200, false, false);
    }

    @GameTest(maxTicks = 1500)
    public void aCityGivesInHalfWay(GameTestHelper test) {
        fights(test, 7600, false, true);
    }

    @GameTest(maxTicks = 400)
    public void weaponsPileUp(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, 8000, 10_400, 16);
        Site s = WallTests.site(at);
        Arms arms = new Arms();
        AABB all = new AABB(at).inflate(12);
        WallTests.ready(test, at, 8, () -> {
            int last = 0;
            for (int armed : new int[] {0, 40, 100}) {
                arms.show(level, s, new CoreView.Campaign(3, "riches", "rule", 0, 1000, armed, new int[] {30, 20, 40, 10}, 2, null));
                int up = level.getEntitiesOfClass(Display.class, all).size();
                test.assertTrue(up > last && up == arms.size(s.city), armed + "% of the arms are " + up + " after " + last);
                last = up;
            }
            arms.show(level, s, new CoreView.Campaign(3, "riches", "rule", 0, 1000, 100, new int[] {30, 20, 40, 10}, 2, "catapult"));
            int with = level.getEntitiesOfClass(Display.class, all).size();
            test.assertTrue(with > last + 10, "no catapult: " + with + " after " + last);
            test.assertTrue(level.getEntitiesOfClass(Display.class, all).stream().noneMatch(d -> d.position().distanceTo(Vec3.atBottomCenterOf(at)) < 1), "they lie in the fire");
            arms.show(level, s, null);
            test.assertTrue(level.getEntitiesOfClass(Display.class, all).isEmpty(), "they are not put away");
            test.succeed();
        });
    }

    /** They bring what the news says, and take it away again. */
    @GameTest(maxTicks = 700)
    public void anArmyBringsItsEngine(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, 8400, 10_400, 48);
        Site s = WallTests.site(at);
        AABB all = new AABB(at).inflate(48, 20, 48);
        Host[] h = new Host[1];
        WallTests.ready(test, at, 32, () -> {
            JsonObject n = JsonParser.parseString("{\"golems\":[],\"arms\":[0,50,0,50],\"garrison\":[0,0,100,0],\"fusers\":5,\"engine\":\"catapult\"}").getAsJsonObject();
            h[0] = Host.raise(Clayfolk.cities(), new Director(Clayfolk.cities()), s, new CoreView.Demand(3, "rule", Clayfolk.cities().view().now() + 1200, 40, 90, 30), RIVAL, null, n);
            test.assertTrue(h[0] != null, "no army");
            var roles = h[0].army().stream().collect(java.util.stream.Collectors.groupingBy(m -> m.role, java.util.stream.Collectors.counting()));
            test.assertTrue(roles.size() == 3 && roles.get(SoldierMob.Role.FUSER) == 2 && Math.abs(roles.get(SoldierMob.Role.ARCHER) - roles.get(SoldierMob.Role.PIKE)) <= 1, "the wrong soldiers: " + roles);
            test.assertTrue(h[0].guards().stream().allMatch(m -> m.role == SoldierMob.Role.SHIELD && !m.getOffhandItem().isEmpty()), "guards without shields");
            test.assertTrue(!level.getEntitiesOfClass(Display.class, all).isEmpty(), "no catapult");
            h[0].leave(false);
        });
        test.onEachTick(() -> {
            if (h[0] == null || h[0].tick(level)) return;
            test.assertTrue(level.getEntitiesOfClass(Display.class, all).isEmpty(), "they left the catapult");
            of(level, at, s.faction).forEach(SoldierMob::discard);
            test.succeed();
        });
    }
}

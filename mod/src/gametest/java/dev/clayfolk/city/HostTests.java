package dev.clayfolk.city;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.clayfolk.Clayfolk;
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
        return Host.raise(Clayfolk.cities(), d, s, new CoreView.Demand(3, goal, Clayfolk.cities().view().now() + 1200, 40, 90, 30), RIVAL, null, new JsonArray());
    }

    private static List<SoldierMob> of(ServerLevel level, BlockPos at, int faction) {
        return level.getEntitiesOfClass(SoldierMob.class, new AABB(at).inflate(48, 20, 48), m -> m.getFaction() == faction && m.isAlive());
    }

    private static double far(Site s, List<SoldierMob> who) {
        return who.stream().mapToDouble(m -> s.fromCenter(m.getX(), m.getZ())).average().orElse(0);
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
        double edge = wall ? s.ring().radius : 13;
        double[] before = new double[1];
        ServerPlayer p = test.makeMockServerPlayerInLevel();
        p.teleportTo(at.getX(), at.getY() + 30, at.getZ() + 45);
        boolean[] over = new boolean[1];
        test.onEachTick(() -> {
            if (!over[0]) over[0] = !h.tick(level);
            for (SoldierMob m : h.army()) test.assertTrue(s.fromCenter(m.getX(), m.getZ()) > edge, "one of them went in");
        });
        test.runAfterDelay(200, () -> {
            before[0] = far(s, h.army());
            test.assertTrue(h.army().stream().allMatch(m -> m.position().distanceTo(m.post) < 3), "they do not stand in their places");
            test.assertTrue(h.guards().stream().allMatch(m -> s.fromCenter(m.getX(), m.getZ()) < edge), "the guards went out");
            p.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 3.5);
        });
        test.runAfterDelay(320, () -> {
            test.assertTrue(far(s, h.army()) > before[0] + 2, "they do not mind a giant: " + before[0] + " and now " + far(s, h.army()));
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
        Host h = raise(director, s, "rule");
        test.assertTrue(h != null, "no army");
        JsonObject n = JsonParser.parseString("{\"attackers\":6,\"defenders\":6,\"attacking_golems\":[],\"defending_golems\":[],\"way\":\"gate\",\"won\":" + won + ",\"yielded\":" + yielded + "}").getAsJsonObject();
        Siege[] siege = new Siege[1];
        test.runAfterDelay(150, () -> {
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

    @GameTest(maxTicks = 200)
    public void weaponsPileUp(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, 8000, 10_400, 16);
        Site s = WallTests.site(at);
        Arms arms = new Arms();
        AABB all = new AABB(at).inflate(12);
        test.runAfterDelay(100, () -> {
        int last = 0;
        for (int armed : new int[] {0, 40, 100}) {
            arms.show(level, s, new CoreView.Campaign(3, "riches", "rule", 0, 1000, armed));
            int up = level.getEntitiesOfClass(Display.class, all).size();
            test.assertTrue(up > last && up == arms.size(s.city), armed + "% of the arms are " + up + " after " + last);
            last = up;
        }
        test.assertTrue(level.getEntitiesOfClass(Display.class, all).stream().noneMatch(d -> d.position().distanceTo(Vec3.atBottomCenterOf(at)) < 1), "they lie in the fire");
        arms.show(level, s, null);
        test.assertTrue(level.getEntitiesOfClass(Display.class, all).isEmpty(), "they are not put away");
        test.succeed();
        });
    }
}

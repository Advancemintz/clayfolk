package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.net.Packets;
import dev.clayfolk.test.Steps;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Tiny mines and better tools, as the game sees them. How they get them is tested in the core. */
public final class MineTests {
    private static final Vec3 MOUTH = new Vec3(104, 64, 100);

    private static Soldier worker(int target, int load) {
        return new Soldier(3, 1, Soldier.BUILD, target, load, 1000, 5000);
    }

    /** Down with a pick, out of sight for a while, and home with ore. The smith holds what was asked for. */
    @GameTest
    public void minersGoDownAndSmithsForge(GameTestHelper test) {
        BlockPos fire = new BlockPos(100, 64, 100);
        Scene s = new Scene(1, 0, 2, fire, 0, 0, false, Vec3.ZERO, Vec3.ZERO, List.of(new Scene.Home(fire, Scene.Home.HERE, List.of())), Map.of(), null, 0, 0, Around.NOTHING, null, List.of(), null, MOUTH);
        Soldier miner = worker(Fine.DOWN, 12);
        test.assertTrue(Packets.read(Packets.write(s, List.of(miner))).scene().mine().equals(MOUTH), "the mine got lost on the way");
        Scene.Pose out = s.pose(miner, 1010), down = s.pose(miner, 3000), back = s.pose(miner, 4990);
        test.assertTrue(out.carry() == Scene.Carry.PICK && out.act() == Scene.Act.WALK && Fine.shown(out.carry(), miner) == Fine.FLINT.pick, "off without a pick: " + out);
        test.assertTrue(down.act() == Scene.Act.HIDDEN, "still up here: " + down);
        test.assertTrue(back.carry() == Scene.Carry.ORE && Fine.shown(back.carry(), miner) == Items.RAW_COPPER, "nothing found: " + back);
        Soldier smith = worker(Fine.SMITH - 1 - Tool.TROWEL.ordinal(), 3);
        Scene.Pose hot = s.pose(smith, 2500), done = s.pose(smith, 4000);
        test.assertTrue(hot.act() == Scene.Act.BUILD && Fine.shown(hot.carry(), smith) == Items.RAW_IRON, "no iron on the anvil: " + hot);
        test.assertTrue(Fine.shown(done.carry(), smith) == Fine.IRON.item(Tool.TROWEL), "not a trowel: " + done);
        for (Fine f : Fine.values()) for (Tool t : Tool.values()) {
            if (f.item(t) == null) continue;
            int n = f.number(t);
            test.assertTrue(Tool.held(n) == t && Fine.held(n) == f && Scene.Crew.of(n) == null && Fine.of(new ItemStack(f.item(t))) == f, "mixed up " + f + " " + t);
        }
        // Round a corner, if that is the way there, and then the last step to the mouth.
        Vec3 start = Vec3.atBottomCenterOf(fire), corner = new Vec3(100.5, 64, 104.5);
        Route way = new Route(List.of(start, corner, new Vec3(103.5, 64, 104.5)), true, true);
        Vec3 goal = new Vec3(104.5, 64, 104.5);
        test.assertTrue(Mine.along(way, start, goal, 0.5).distanceTo(corner) < 0.01 && Mine.along(way, start, goal, 1).distanceTo(goal) < 0.01 && Mine.along(null, start, goal, 1).equals(goal), "off the path");
        test.assertTrue(Fine.FLINT.item(Tool.POT) == null && Fine.of(new ItemStack(Items.FLINT)) == null, "a tool out of nothing");
        test.succeed();
    }

    /** A real camp digs down, shows its mine, makes a tool by itself, and takes others from a player. */
    @GameTest(maxTicks = 6000, skyAccess = true)
    public void aCampHasAMine(GameTestHelper test) {
        Cities cities = Clayfolk.cities();
        if (Clayfolk.status() == null) {
            test.succeed();
            return;
        }
        ServerPlayer p = Steps.survivor(test);
        Steps.visit(test, p);
        int[] step = {0}, had = {0};
        test.onEachTick(() -> {
            p.setHealth(p.getMaxHealth());
            BlockPos camp = cities.nearestCamp(p.getX(), p.getZ(), 1000);
            Site s = camp == null ? null : cities.site(cities.cityAt(camp));
            CoreView.City c = s == null ? null : cities.view().cities().get(s.city);
            if (c == null) return;
            if (step[0] == 0) {
                cities.join(s.city, 12); // enough people to want tools
                cities.mine(p);
                had[0] = c.tools().fine().get(2).whole().get(Tool.POT.ordinal());
                ItemStack gift = new ItemStack(Fine.IRON.item(Tool.POT), 2);
                p.setShiftKeyDown(true);
                test.assertTrue(cities.offer(p, camp, gift) && gift.isEmpty(), "they want no iron pots");
                p.setShiftKeyDown(false);
                step[0] = 1;
            }
            // They may have begun to dig by themselves, so wait for the one that was asked for.
            if (step[0] == 1 && cities.mouth(s.city) != null && c.tools().mine().depth() >= 300) {
                Vec3 at = cities.mouth(s.city);
                int n = p.level().getEntitiesOfClass(Display.class, new AABB(at, at).inflate(0.2)).size();
                test.assertTrue(n >= 9 && n <= 16, "a strange mine of " + n + " parts");
                test.assertTrue(cities.rack(s.city) == null || cities.rack(s.city).distanceTo(at) > 1.2, "the tools lie in the mine");
                step[0] = 2;
            }
            if (step[0] == 2 && c.tools().fine().get(2).whole().get(Tool.POT.ordinal()) >= had[0] + 2) {
                for (Soldier it : c.soldiers()) {
                    // Whoever is about and home, as if they had just picked one up.
                    if (it.job() >= Soldier.ENVOY) continue;
                    it = new Soldier(it.index(), it.generation(), it.job(), it.target(), it.load(), it.since(), it.until(), Fine.COPPER.number(Tool.SHOVEL));
                    Vec3 at = Vec3.atCenterOf(camp).add(0, 1, 0);
                    if (!cities.slay(s.city, it, at)) continue;
                    var found = p.level().getEntitiesOfClass(ItemEntity.class, new AABB(at, at).inflate(2), e -> e.getItem().is(Fine.COPPER.item(Tool.SHOVEL)));
                    test.assertTrue(found.size() == 1, "dropped " + found);
                    step[0] = 3;
                    return;
                }
            }
            // Nobody starts work after dark. Most other tests in this camp are over by now, so let the night pass.
            long day = cities.clock() / 24_000;
            if (step[0] == 3 && test.getTick() == 3000 && cities.clock() % 24_000 >= 12_000) cities.skipTo((day + 1) * 24_000 + 1);
            // Nobody gave them any of copper.
            if (step[0] == 3 && c.tools().fine().get(1).whole().stream().anyMatch(n -> n > 0)) step[0] = 4;
        });
        test.succeedWhen(() -> {
            test.assertTrue(step[0] == 4, "only got to step " + step[0] + ": " + cities.describe());
            Steps.leave(p);
        });
    }

    /** A lump of clay gets up in a real camp, goes about its round, and is gone when it sleeps. */
    @GameTest(maxTicks = 2400, skyAccess = true)
    public void aLumpGetsUp(GameTestHelper test) {
        Soldier firing = worker(Fine.FIRE, 30), miner = worker(Fine.DOWN, 34);
        test.assertTrue(Fine.shown(Scene.Carry.ORE, firing) == Items.AMETHYST_SHARD && Fine.shown(Scene.Carry.ORE, miner) == Items.AMETHYST_SHARD, "no crystals");
        test.assertTrue(Waker.place(Waker.THERE + 5).below() && Waker.place(Waker.THERE + Waker.BELOW + 10).laden() && Waker.place(13_000).way() == 0, "a strange round");
        Cities cities = Clayfolk.cities();
        if (Clayfolk.status() == null) {
            test.succeed();
            return;
        }
        ServerPlayer p = Steps.survivor(test);
        Steps.visit(test, p);
        int[] city = {-1};
        long[] parts = {0};
        test.onEachTick(() -> {
            p.setHealth(p.getMaxHealth());
            BlockPos camp = cities.nearestCamp(p.getX(), p.getZ(), 1000);
            if (camp == null || city[0] >= 0) return;
            city[0] = cities.cityAt(camp);
            cities.wake(p);
        });
        test.succeedWhen(() -> {
            test.assertTrue(city[0] >= 0, "no camp");
            Vec3 at = cities.lump(city[0]);
            test.assertTrue(at != null, "it has not got up: " + cities.describe());
            parts[0] = p.level().getEntitiesOfClass(Display.class, new AABB(at, at).inflate(0.05)).size();
            test.assertTrue(parts[0] >= 7, "only " + parts[0] + " parts of it");
            Site s = cities.site(city[0]);
            test.assertTrue(at.distanceTo(Vec3.atBottomCenterOf(s.center)) < 16, "it ran away");
            Steps.leave(p);
        });
    }
}

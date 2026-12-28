package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.test.Steps;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Tiny tools, as the game sees them. What they do for the city is tested in the core. */
public final class ToolTests {
    /** Far from any time at which another test could frighten the city, as everyone hides then. */
    private static final long LATER = 240_000_000;

    private static Soldier who(int job, int target, Tool tool) {
        return new Soldier(3, 1, job, target, 8, LATER + 1000, LATER + 3000, tool == null ? 0 : tool.ordinal() + 1);
    }

    private static Scene.Pose at(CoreView.City c, Site s, Soldier it, long now) {
        return Clayfolk.cities().scene(s, c).pose(it, LATER + now);
    }

    @GameTest
    public void aToolSurvivesTheWire(GameTestHelper test) {
        FriendlyByteBuf b = new FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        Soldier it = who(Soldier.BUILD, -6, Tool.TROWEL);
        it.write(b);
        test.assertTrue(Soldier.read(b).equals(it) && b.readableBytes() == 0, "changed on the way");
        for (Tool t : Tool.values()) test.assertTrue(Tool.held(t.ordinal() + 1) == t && Tool.of(new ItemStack(t.item)) == t, "mixed up " + t);
        test.assertTrue(Tool.held(0) == null && Tool.held(9) == null && Tool.of(new ItemStack(Items.STICK)) == null, "a tool out of nothing");
        test.succeed();
    }

    /** They take new tools, lay them out by the fire, hold what they use, and drop it when they die. */
    @GameTest(maxTicks = 2400, skyAccess = true)
    public void toolsAreRealThings(GameTestHelper test) {
        Cities cities = Clayfolk.cities();
        if (Clayfolk.status() == null) {
            test.succeed();
            return;
        }
        ServerPlayer p = Steps.survivor(test);
        Steps.visit(test, p);
        int[] step = {0};
        int[] had = {0};
        test.onEachTick(() -> {
            p.setHealth(p.getMaxHealth());
            BlockPos camp = cities.nearestCamp(p.getX(), p.getZ(), 1000);
            Site s = camp == null ? null : cities.site(cities.cityAt(camp));
            CoreView.City c = s == null ? null : cities.view().cities().get(s.city);
            if (c == null) return;
            if (step[0] == 0) {
                had[0] = c.tools().whole().get(0);
                ItemStack gift = new ItemStack(Tool.SHOVEL.item, 2);
                p.setShiftKeyDown(true);
                test.assertTrue(cities.offer(p, camp, gift) && gift.isEmpty(), "they want no shovels");
                ItemStack many = new ItemStack(Tool.POT.item, 64);
                cities.offer(p, camp, many);
                test.assertTrue(many.getCount() >= 64 - c.people(), "more pots than people");
                p.setShiftKeyDown(false);
                step[0] = 1;
            }
            if (step[0] == 1 && c.tools().whole().get(0) >= had[0] + 2) {
                Scene.Pose dig = at(c, s, who(Soldier.BUILD, -5, null), 2900), hand = at(c, s, who(Soldier.BUILD, -1, null), 2000), trowel = at(c, s, who(Soldier.BUILD, -1, Tool.TROWEL), 2000);
                test.assertTrue(dig.carry() == Scene.Carry.SHOVEL && dig.act() == Scene.Act.BUILD, "no shovel made: " + dig);
                test.assertTrue(at(c, s, who(Soldier.BUILD, -5, null), 1100).carry() == Scene.Carry.CLAY, "made of nothing");
                test.assertTrue(hand.carry() != Scene.Carry.TROWEL && trowel.carry() == Scene.Carry.TROWEL, "trowels: " + hand + trowel);
                step[0] = 2;
            }
            if (step[0] == 2 && cities.rack(s.city) != null) {
                Vec3 r = cities.rack(s.city);
                List<Display.ItemDisplay> out = p.level().getEntitiesOfClass(Display.ItemDisplay.class, new AABB(r, r).inflate(0.2));
                if (out.stream().noneMatch(d -> d.getItemStack().is(Tool.POT.item))) return;
                test.assertTrue(out.size() <= 9, "too many laid out: " + out.size());
                step[0] = 3;
            }
            if (step[0] != 3) return;
            for (Soldier it : c.soldiers()) {
                if (it.job() >= Soldier.ENVOY) continue; // another test may wait for those who are away
                // Whoever is about, as if they had just picked one up.
                Tool t = Tool.values()[it.index() % 3];
                it = new Soldier(it.index(), it.generation(), it.job(), it.target(), it.load(), it.since(), it.until(), t.ordinal() + 1);
                Vec3 at = Vec3.atCenterOf(camp).add(0, 1, 0);
                if (!cities.slay(s.city, it, at)) continue;
                var found = p.level().getEntitiesOfClass(ItemEntity.class, new AABB(at, at).inflate(2), e -> e.getItem().is(t.item));
                test.assertTrue(found.size() == 1 && found.getFirst().getItem().getCount() == 1, "it held a " + t + " and dropped " + found);
                step[0] = 4;
                return;
            }
        });
        test.succeedWhen(() -> {
            test.assertTrue(step[0] == 4, "only got to step " + step[0] + ": " + cities.describe());
            Steps.leave(p);
        });
    }
}

package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.test.Steps;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Full-size tools that players give them, as the game sees them. */
public final class LoanTests {
    /** Out to clay 30 blocks away, or for wood. {@code tool} counts on from the tiny ones. */
    private static Soldier carrier(int place, int kind) {
        return new Soldier(place, 1, kind == 0 ? Soldier.DIG : Soldier.BUILD, kind == 0 ? 0 : -7 - kind, kind == 0 ? 128 : 40, 0, 4000, 4 + kind * 4 + place);
    }

    @GameTest
    public void fourWalkInALine(GameTestHelper test) {
        BlockPos fire = new BlockPos(100, 64, 100);
        Route way = new Route(List.of(new Vec3(100, 64, 100), new Vec3(130, 64, 100)), true, true);
        Scene s = new Scene(1, 0, 1, fire, 0, 0, false, Vec3.ZERO, Vec3.ZERO, List.of(new Scene.Home(fire, Scene.Home.HERE, List.of())), Map.of(0, way), null, 0, 0, Around.NOTHING, null,
                List.of(new Scene.Big(0, 5, null), new Scene.Big(1, 6, new Vec3(100, 64, 80)), new Scene.Big(2, 7, null)), null);
        var body = dev.clayfolk.net.Packets.read(dev.clayfolk.net.Packets.write(s, List.of(carrier(2, 1))));
        test.assertTrue(body.scene().bigs().equals(s.bigs()) && body.soldiers().equals(List.of(carrier(2, 1))), "changed on the way: " + body.scene().bigs());
        for (int kind = 0; kind < 3; kind++) {
            for (int now = 300; now <= 3700; now += 200) {
                List<Scene.Pose> at = new ArrayList<>();
                for (int place = 0; place < 4; place++) at.add(s.pose(carrier(place, kind), now));
                double long0 = Math.hypot(at.get(0).x() - at.get(3).x(), at.get(0).z() - at.get(3).z());
                test.assertTrue(at.stream().allMatch(p -> p.act() == at.getFirst().act()), "out of step at " + now + ": " + at);
                if (at.getFirst().act() == Scene.Act.WALK) test.assertTrue(Math.abs(long0 - 0.81) < 0.02, "too far apart at " + now + ": " + at);
            }
            test.assertTrue(s.pose(carrier(1, kind), 2000).act() == Scene.Act.DIG, "no work done with " + kind);
        }
        test.assertTrue(s.pose(carrier(1, 1), 2000).z() < 82, "the wrong way to the tree");
        test.succeed();
    }

    @GameTest
    public void theVeryItemIsKept(GameTestHelper test) {
        var ops = test.getLevel().registryAccess().createSerializationContext(NbtOps.INSTANCE);
        ItemStack mine = new ItemStack(Items.DIAMOND_AXE);
        mine.setDamageValue(77);
        test.assertTrue(!Loans.dear(mine), "nothing special yet");
        mine.set(DataComponents.CUSTOM_NAME, Component.literal("Old Faithful"));
        test.assertTrue(Loans.dear(mine) && !Loans.dear(new ItemStack(Items.STICK)), "special after all");
        Loans.Loan l = new Loans.Loan(4, Loans.Kind.of(mine), mine, UUID.randomUUID(), 99);
        Loans.Loan back = Loans.Loan.CODEC.parse(ops, Loans.Loan.CODEC.encodeStart(ops, l).getOrThrow()).getOrThrow();
        test.assertTrue(ItemStack.matches(back.stack(), mine) && back.kind() == Loans.Kind.AXE && back.giver().equals(l.giver()), "changed in store: " + back);
        for (String s : List.of("lent", "full", "back", "busy", "worn")) test.assertTrue(Language.getInstance().has("message.clayfolk.gear." + s), "no words for " + s);
        test.succeed();
    }

    /** Dropped by the fire, planted, asked for, given again, and won from the last of its crew. */
    // A crew may take the shovel first. A trip is 1600 ticks of digging and the way there and back.
    @GameTest(maxTicks = 6000, skyAccess = true)
    public void aToolIsLentAndComesBack(GameTestHelper test) {
        Cities cities = Clayfolk.cities();
        if (Clayfolk.status() == null) {
            test.succeed();
            return;
        }
        ServerPlayer p = Steps.survivor(test);
        Steps.visit(test, p);
        int[] step = {0};
        test.onEachTick(() -> {
            p.setHealth(p.getMaxHealth());
            BlockPos camp = cities.nearestCamp(p.getX(), p.getZ(), 1000);
            Site s = camp == null ? null : cities.site(cities.cityAt(camp));
            CoreView.City c = s == null ? null : cities.view().cities().get(s.city);
            if (c == null) return;
            CoreView.Lent shovel = c.tools().gear().getFirst();
            boolean has = p.getInventory().contains(i -> i.is(Items.IRON_SHOVEL));
            if (step[0] == 0) {
                ItemStack mine = new ItemStack(Items.IRON_SHOVEL);
                mine.setDamageValue(50);
                test.assertTrue(cities.offer(p, camp, mine) && mine.isEmpty(), "they do not want it");
                ItemStack second = new ItemStack(Items.WOODEN_SHOVEL);
                test.assertTrue(!cities.offer(p, camp, second) && second.getCount() == 1, "they took a second one");
                step[0] = 1;
            }
            if (step[0] == 1 && (cities.lent().plantedAt(s.city, Loans.Kind.SHOVEL) != null || shovel != null && shovel.crew() > 0)) step[0] = 2;
            if (step[0] == 2 && !has && shovel != null) {
                p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                p.setShiftKeyDown(true);
                if (cities.clock() % 10 == 0) cities.showCard(p, camp);
                p.setShiftKeyDown(false);
            }
            if (step[0] == 2 && has) {
                for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
                    ItemStack it = p.getInventory().getItem(i);
                    if (!it.is(Items.IRON_SHOVEL)) continue;
                    test.assertTrue(it.getDamageValue() >= 50 && it.getDamageValue() % 8 == 2, "worn to " + it.getDamageValue());
                    test.assertTrue(cities.lent().of(s.city).isEmpty() && cities.lent().plantedAt(s.city, Loans.Kind.SHOVEL) == null, "they have it still");
                    p.getInventory().setItem(i, ItemStack.EMPTY);
                }
                cities.offer(p, camp, new ItemStack(Items.STONE_PICKAXE));
                step[0] = 3;
                return;
            }
            // Whether anyone goes out soon is up to luck, so the core's word for it is made up here.
            if (step[0] == 3) {
                Vec3 at = Vec3.atCenterOf(camp).add(0, 1, 0);
                var kept = cities.lent().of(s.city).getFirst();
                cities.lent().wear(kept, 20);
                test.assertTrue(kept.stack().getMaxDamage() - kept.stack().getDamageValue() == 20, "a city that dies now would hand it back mended");
                cities.lent().struck(s.city, 12, at);
                var n = new com.google.gson.JsonObject();
                n.addProperty("city", s.city);
                n.addProperty("kind", "gear_dropped");
                n.addProperty("gear", "pickaxe");
                n.addProperty("left", 11);
                cities.tell(n);
                var found = p.level().getEntitiesOfClass(ItemEntity.class, new AABB(at, at).inflate(2), e -> e.getItem().is(Items.STONE_PICKAXE));
                test.assertTrue(found.size() == 1 && found.getFirst().getItem().getMaxDamage() - found.getFirst().getItem().getDamageValue() == 11, "found " + found);
                test.assertTrue(cities.lent().of(s.city).isEmpty(), "and kept it");
                found.getFirst().discard();
                step[0] = 4;
            }
        });
        test.succeedWhen(() -> {
            test.assertTrue(step[0] == 4, "only got to step " + step[0] + ": " + cities.lent().describe(p) + ", " + cities.describe());
            Steps.leave(p);
        });
    }
}

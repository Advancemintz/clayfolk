package dev.clayfolk.folk;

import dev.clayfolk.folk.GolemMob.Kind;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Hearts of golems, and clay in water. */
public class HeartTests {
    private static GolemMob golem(GameTestHelper test, int x, int z, Kind kind, Heart heart) {
        GolemMob m = GolemMob.send(test.getLevel(), Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(x, 1, z))), kind, 0, -1, 40, 40);
        test.assertTrue(m != null, "no room for a " + kind);
        m.setHeart(heart);
        return m;
    }

    @GameTest
    public void aHeartIsNoticed(GameTestHelper test) {
        if (dev.clayfolk.Clayfolk.status() == null) {
            test.succeed();
            return;
        }
        floor(test);
        var p = dev.clayfolk.test.Steps.survivor(test);
        Vec3 at = Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(1, 1, 1)));
        p.teleportTo(at.x, at.y, at.z);
        GolemMob m = golem(test, 6, 6, Kind.BRUTE, Heart.FIRE);
        test.onEachTick(() -> p.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, m.getEyePosition()));
        test.succeedWhen(() -> {
            test.assertTrue(Found.has(p, "brute") && Found.has(p, "heart.fire"), "not seen");
            test.assertTrue(!Found.has(p, "heart.sea") && !Found.has(p, "heart"), "too much");
            m.discard();
            dev.clayfolk.test.Steps.leave(p);
        });
    }

    private static void floor(GameTestHelper test) {
        for (int x = 0; x < 8; x++) for (int z = 0; z < 8; z++) test.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
    }

    private static void hurt(GolemMob m, GameTestHelper test) {
        m.hurtServer(test.getLevel(), test.getLevel().damageSources().generic(), 10);
    }

    @GameTest(maxTicks = 100, padding = 8)
    public void waterSoftensRawClay(GameTestHelper test) {
        for (int x = 0; x < 8; x++) for (int z = 0; z < 8; z++) {
            test.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            boolean rim = x == 0 || z == 0 || x == 7 || z == 7;
            test.setBlock(new BlockPos(x, 1, z), rim ? Blocks.STONE : Blocks.WATER);
        }
        List<GolemMob> all = List.of(golem(test, 2, 2, Kind.BRUTE, null), golem(test, 5, 2, Kind.BRUTE, Heart.SEA),
                golem(test, 2, 5, Kind.BRUTE, Heart.FIRE), golem(test, 5, 5, Kind.AVATAR, null));
        test.runAfterDelay(30, () -> {
            for (GolemMob m : all) {
                boolean soft = m == all.getFirst();
                double speed = m.getAttributeValue(Attributes.MOVEMENT_SPEED) / m.getAttributeBaseValue(Attributes.MOVEMENT_SPEED);
                test.assertTrue(m.isInWater() && speed < 0.7 == soft, m.kind() + " with " + m.heart() + " walks at " + speed);
                hurt(m, test);
                test.assertTrue(m.getHealth() == (soft ? 25 : 30), m.kind() + " with " + m.heart() + " has " + m.getHealth());
            }
            // It dries at once.
            GolemMob m = all.getFirst();
            for (int x = 1; x < 7; x++) for (int z = 1; z < 7; z++) test.setBlock(new BlockPos(x, 1, z), Blocks.AIR);
            test.runAfterDelay(25, () -> {
                test.assertTrue(m.getAttributeValue(Attributes.MOVEMENT_SPEED) == m.getAttributeBaseValue(Attributes.MOVEMENT_SPEED), "still wet");
                all.forEach(GolemMob::discard);
                test.succeed();
            });
        });
    }

    @GameTest(maxTicks = 200, padding = 8)
    public void aHeartOfFireBurns(GameTestHelper test) {
        floor(test);
        GolemMob m = golem(test, 2, 2, Kind.GOLEM, Heart.FIRE);
        Mob foe = test.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(5, 1, 5));
        test.assertTrue(m.fireImmune() && !m.hurtServer(test.getLevel(), test.getLevel().damageSources().lava(), 5), "it burns itself");
        m.fight(List.of(foe), 200);
        test.succeedWhen(() -> test.assertTrue(foe.isOnFire() || !foe.isAlive(), "not alight"));
    }

    /** At someone it cannot reach, but not through a wall. */
    @GameTest(maxTicks = 300, padding = 12)
    public void anEchoIsHeardFromAfar(GameTestHelper test) {
        floor(test);
        GolemMob m = golem(test, 1, 4, Kind.GOLEM, Heart.ECHO);
        m.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        Mob foe = test.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(7, 1, 4));
        for (int z = 0; z < 8; z++) for (int y = 1; y < 6; y++) test.setBlock(new BlockPos(4, y, z), Blocks.STONE);
        m.fight(List.of(foe), 300);
        float before = foe.getHealth();
        test.runAfterDelay(80, () -> {
            test.assertTrue(foe.getHealth() == before, "through a wall");
            for (int z = 0; z < 8; z++) for (int y = 1; y < 6; y++) test.setBlock(new BlockPos(4, y, z), Blocks.AIR);
            test.runAfterDelay(20, () -> test.assertTrue(foe.getHealth() == before, "without a warning"));
            test.runAfterDelay(60, () -> {
                test.assertTrue(foe.getHealth() == before - 6, "after one shout it has " + foe.getHealth() + " of " + before);
                m.discard();
                test.succeed();
            });
        });
    }

    @GameTest(maxTicks = 100, padding = 8)
    public void itsHeartIsLeftBehind(GameTestHelper test) {
        floor(test);
        // One dies in the world, the other in a battle the core has settled, where the winner has the heart.
        GolemMob killed = golem(test, 2, 2, Kind.GOLEM, Heart.ECHO), fallen = golem(test, 5, 5, Kind.GOLEM, Heart.SEA);
        killed.hurtServer(test.getLevel(), test.getLevel().damageSources().generic(), 100);
        fallen.perish();
        test.runAfterDelay(30, () -> {
            AABB around = new AABB(test.absolutePos(new BlockPos(4, 2, 4))).inflate(7);
            List<ItemStack> left = test.getLevel().getEntitiesOfClass(ItemEntity.class, around, e -> Heart.of(e.getItem()) != null).stream().map(ItemEntity::getItem).toList();
            test.assertTrue(left.size() == 1 && left.getFirst().is(Items.ECHO_SHARD) && left.getFirst().getCount() == 1, "left " + left);
            test.succeed();
        });
    }
}

package dev.clayfolk.city;

import dev.clayfolk.folk.GolemMob;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** An avatar that comes for a player. */
public final class HuntTests {
    private static final int CITY = 100_400;

    private static void box(GameTestHelper test, int x0, int y0, int z0, int x1, int y1, int z1, Block b) {
        for (BlockPos p : BlockPos.betweenClosed(x0, y0, z0, x1, y1, z1)) test.setBlock(p, b);
    }

    /** A box of planks with a player in it, and an avatar outside. */
    private static ServerPlayer house(GameTestHelper test, Block walls) {
        box(test, 0, 0, 0, 7, 0, 7, Blocks.STONE);
        box(test, 4, 1, 3, 7, 4, 7, walls);
        box(test, 5, 1, 4, 6, 3, 6, Blocks.AIR);
        ServerPlayer p = test.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.SURVIVAL);
        Vec3 at = Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(6, 1, 5)));
        p.snapTo(at.x, at.y, at.z);
        return p;
    }

    private static GolemMob avatar(GameTestHelper test) {
        return GolemMob.send(test.getLevel(), Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(1, 1, 5))), GolemMob.Kind.AVATAR, 0, CITY, 160, 160);
    }

    /** The game's pretend players always count as creative, so it leaves them alone. This is in the same spot. */
    private static LivingEntity standIn(GameTestHelper test, ServerPlayer p) {
        Mob sheep = test.spawnWithNoFreeWill(EntityTypes.SHEEP, 1, 1, 1);
        sheep.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 2000, 4));
        sheep.snapTo(p.getX(), p.getY(), p.getZ());
        return sheep;
    }

    /** Through a wall that a player built, two blocks high and no more, and the planks lie there. */
    @GameTest(maxTicks = 600, padding = 16, skyAccess = true)
    public void itBreaksAWall(GameTestHelper test) {
        ServerPlayer p = house(test, Blocks.OAK_PLANKS);
        GolemMob m = avatar(test);
        m.fight(List.of(standIn(test, p)), 600);
        Chase c = new Chase(m, AvatarWork.tools(3));
        long began = test.getTick();
        long[] first = {0};
        String[] met = {null};
        test.onEachTick(() -> {
            if (m.isRemoved()) return;
            c.tick(test.getLevel(), p);
            if (c.broken == 1 && first[0] == 0) first[0] = test.getTick() - began;
            if (met[0] == null && m.distanceTo(p) < 2.6 && m.hasLineOfSight(p)) {
                met[0] = "met after " + (test.getTick() - began) + " ticks, items: " + test.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(test.absolutePos(new BlockPos(4, 1, 4))).inflate(6));
            }
        });
        test.succeedWhen(() -> {
            test.assertTrue(met[0] != null, "it is " + m.distanceTo(p) + " away with " + c.broken + " broken, foe alive: " + p.isAlive() + ", digging: " + m.digging + ", at " + m.position().subtract(p.position()));
            test.assertTrue(c.broken == 2, "it broke " + c.broken + " blocks");
            // Planks take a player with an iron axe 10 ticks.
            test.assertTrue(first[0] >= 10, "the first plank broke in " + first[0] + " ticks");
            test.assertTrue(met[0].contains("Oak Planks"), "nothing fell out: " + met[0]);
            m.discard();
            p.discard();
        });
    }

    /** It never gets into a house of chests, nor through bedrock, and in time it has had enough. */
    @GameTest(maxTicks = 300, padding = 16, skyAccess = true)
    public void itLeavesChests(GameTestHelper test) {
        ServerPlayer p = house(test, Blocks.BEDROCK);
        box(test, 4, 1, 3, 4, 2, 7, Blocks.CHEST);
        GolemMob m = avatar(test);
        m.fight(List.of(standIn(test, p)), 600);
        Chase c = new Chase(m, AvatarWork.tools(3));
        test.onEachTick(() -> {
            if (!m.isRemoved()) c.tick(test.getLevel(), p);
        });
        test.runAfterDelay(280, () -> {
            for (BlockPos q : BlockPos.betweenClosed(4, 1, 3, 4, 2, 7)) test.assertBlockPresent(Blocks.CHEST, q);
            test.assertTrue(c.broken == 0 && c.slow > 150, c.broken + " broken, " + c.slow + " ticks without getting anywhere");
            m.discard();
            p.discard();
            test.succeed();
        });
    }

    /** Down to someone who dug in, and up to someone on a hill. */
    @GameTest(maxTicks = 900, padding = 16, skyAccess = true)
    public void itDigsDown(GameTestHelper test) {
        box(test, 0, 0, 0, 7, 5, 7, Blocks.DIRT);
        box(test, 6, 1, 5, 6, 2, 6, Blocks.AIR);
        ServerPlayer p = test.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.SURVIVAL);
        Vec3 at = Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(6, 1, 5)));
        p.snapTo(at.x, at.y, at.z);
        GolemMob m = GolemMob.send(test.getLevel(), Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(1, 6, 5))), GolemMob.Kind.AVATAR, 0, CITY, 160, 160);
        m.fight(List.of(standIn(test, p)), 900);
        Chase c = new Chase(m, AvatarWork.tools(3));
        test.onEachTick(() -> {
            if (!m.isRemoved()) c.tick(test.getLevel(), p);
        });
        test.succeedWhen(() -> {
            test.assertTrue(m.distanceTo(p) < 2.6 && m.hasLineOfSight(p), "it is at " + m.position().subtract(p.position()) + " with " + c.broken + " broken");
            m.discard();
            p.discard();
        });
    }

    /** What it may and may not break, and whom it may go for. */
    @GameTest
    public void theRules(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        ServerPlayer p = test.makeMockServerPlayerInLevel();
        BlockPos at = new BlockPos(2, 1, 2);
        for (Block b : List.of(Blocks.OAK_DOOR, Blocks.STONE, Blocks.GLASS, Blocks.OAK_FENCE)) {
            test.setBlock(at, b);
            test.assertTrue(Chase.mayBreak(level, p, test.absolutePos(at)), "it may not break " + b);
        }
        for (Block b : List.of(Blocks.CHEST, Blocks.BARREL, Blocks.FURNACE, Blocks.BEDROCK, Blocks.HOPPER)) {
            test.setBlock(at, b);
            test.assertTrue(!Chase.mayBreak(level, p, test.absolutePos(at)), "it may break " + b);
        }
        p.setGameMode(GameType.SURVIVAL);
        test.assertTrue(Hunts.fair(level, p), "a player in survival is fair game");
        p.setGameMode(GameType.CREATIVE);
        test.assertTrue(!Hunts.fair(level, p) && !Hunts.fair(level, null), "one in creative mode or offline is not");
        p.discard();
        test.succeed();
    }
}

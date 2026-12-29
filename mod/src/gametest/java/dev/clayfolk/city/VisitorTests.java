package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.folk.FolkContent;
import dev.clayfolk.folk.Found;
import dev.clayfolk.folk.Shrinking;
import dev.clayfolk.folk.SoldierMob;
import dev.clayfolk.mini.Cell;
import dev.clayfolk.mini.MiniBlockEntity;
import dev.clayfolk.mini.MiniContent;
import dev.clayfolk.mini.Piece;
import dev.clayfolk.test.Steps;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The shrinking potion: small and big again, and what the clay people make of it. */
public final class VisitorTests {
    private static void drink(ServerPlayer p, int ticks) {
        p.addEffect(new MobEffectInstance(Shrinking.EFFECT, ticks));
    }

    private static boolean near(double a, double b) {
        return Math.abs(a - b) < 1e-4;
    }

    private static boolean fits(ServerPlayer p) {
        return p.level().noCollision(p, p.getBoundingBox().deflate(1e-3));
    }

    /** Everything is as it was afterwards, and what others have done to the same player stays. */
    @GameTest
    public void smallAndBackAgain(GameTestHelper test) {
        ServerPlayer p = Steps.survivor(test);
        Vec3 at = Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(3, 2, 3)));
        p.teleportTo(at.x, at.y, at.z);
        Identifier other = Identifier.fromNamespaceAndPath("other_mod", "taller");
        p.getAttribute(Attributes.SCALE).addPermanentModifier(new AttributeModifier(other, 0.1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        p.getAttribute(Attributes.STEP_HEIGHT).setBaseValue(1);
        ItemStack left = new ItemStack(FolkContent.SHRINKING_POTION).finishUsingItem(test.getLevel(), p);
        test.assertTrue(left.is(Items.GLASS_BOTTLE) && p.hasEffect(Shrinking.EFFECT), "it did nothing, and left " + left);
        boolean[] was = {false};
        test.succeedWhen(() -> {
            if (!was[0]) {
                test.assertTrue(Shrinking.small(p), "not small yet");
                test.assertTrue(near(p.getScale(), 1.1 * Shrinking.SIZE) && p.getBbHeight() < 0.6 && p.getEyeHeight() < 0.5, "size " + p.getScale() + ", " + p.getBbHeight() + " high");
                test.assertTrue(p.blockInteractionRange() < 2 && near(p.maxUpStep(), 0.5) && p.getAttribute(Attributes.SCALE).getPermanentModifiers().size() == 1, "reach " + p.blockInteractionRange());
                p.removeAllEffects(); // as milk does
                was[0] = true;
            }
            test.assertTrue(!Shrinking.small(p), "still small");
            test.assertTrue(near(p.getScale(), 1.1) && near(p.maxUpStep(), 1) && near(p.blockInteractionRange(), 4.5) && near(p.entityInteractionRange(), 3)
                    && near(p.getAttributeValue(Attributes.MOVEMENT_SPEED), 0.1) && near(p.getAttributeValue(Attributes.FALL_DAMAGE_MULTIPLIER), 1), "not as before");
            test.assertTrue(p.getAttribute(Attributes.SCALE).hasModifier(other), "the other one is gone");
            Steps.leave(p);
        });
    }

    /** A block of stone in the sky with a crawlway in it, 60 above the test. */
    private static BlockPos crawlway(GameTestHelper test, boolean open) {
        BlockPos mid = test.absolutePos(new BlockPos(3, 60, 3));
        for (BlockPos b : BlockPos.betweenClosed(mid.offset(-8, -4, -8), mid.offset(8, 6, 8))) test.getLevel().setBlock(b, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
        for (int i = 0; i <= 3; i++) test.getLevel().setBlock(mid.offset(i, 0, 0), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        if (open) test.getLevel().setBlock(mid.offset(3, 1, 0), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        return mid;
    }

    private static void clear(GameTestHelper test) {
        BlockPos mid = test.absolutePos(new BlockPos(3, 60, 3));
        for (BlockPos b : BlockPos.betweenClosed(mid.offset(-8, -4, -8), mid.offset(8, 6, 8))) test.getLevel().setBlock(b, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
    }

    @GameTest(maxTicks = 300)
    public void nobodyGrowsIntoAWall(GameTestHelper test) {
        ServerPlayer p = Steps.survivor(test);
        BlockPos mid = crawlway(test, false);
        Vec3 at = Vec3.atBottomCenterOf(mid);
        drink(p, 2000);
        p.teleportTo(at.x, at.y, at.z);
        test.runAfterDelay(20, () -> p.removeEffect(Shrinking.EFFECT)); // it has run out
        test.runAfterDelay(80, () -> {
            test.assertTrue(!p.hasEffect(Shrinking.EFFECT) && Shrinking.small(p) && p.position().distanceTo(at) < 0.5, "at " + p.position() + ", scale " + p.getScale());
            // Someone digs a hole that is high enough.
            test.getLevel().setBlock(mid.offset(3, 1, 0), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        });
        test.runAfterDelay(110, () -> {
            test.assertTrue(!Shrinking.small(p) && fits(p) && p.blockPosition().equals(mid.offset(3, 0, 0)), "at " + p.position() + ", scale " + p.getScale());
            Steps.leave(p);
            clear(test);
            test.succeed();
        });
    }

    /** Whoever leaves the game in a small place is put where there is room, as the size is not saved. */
    @GameTest(maxTicks = 200)
    public void leavingTheGameIsSafe(GameTestHelper test) {
        ServerPlayer p = Steps.survivor(test);
        BlockPos mid = crawlway(test, true);
        drink(p, 2000);
        test.runAfterDelay(5, () -> {
            test.assertTrue(Shrinking.small(p), "not small");
            p.teleportTo(mid.getX() + 0.5, mid.getY(), mid.getZ() + 0.5);
            Steps.leave(p);
            test.assertTrue(!Shrinking.small(p) && !p.hasEffect(Shrinking.EFFECT) && fits(p) && p.blockPosition().equals(mid.offset(3, 0, 0)), "left at " + p.position() + ", scale " + p.getScale());
            clear(test);
            test.succeed();
        });
    }

    @GameTest(maxTicks = 100)
    public void deathMakesYouBig(GameTestHelper test) {
        ServerPlayer p = Steps.survivor(test);
        p.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket());
        drink(p, 2000);
        test.runAfterDelay(5, () -> {
            test.assertTrue(Shrinking.small(p), "not small");
            p.kill(test.getLevel());
            ServerPlayer again = test.getLevel().getServer().getPlayerList().respawn(p, false, Entity.RemovalReason.KILLED);
            test.assertTrue(!Shrinking.small(again) && !again.hasEffect(Shrinking.EFFECT) && near(again.getScale(), 1) && near(again.blockInteractionRange(), 4.5), "still small after death");
            Steps.leave(again);
            test.succeed();
        });
    }

    @GameTest(maxTicks = 200)
    public void anotherWorldMakesYouBig(GameTestHelper test) {
        ServerPlayer p = Steps.survivor(test);
        ServerLevel nether = test.getLevel().getServer().getLevel(net.minecraft.world.level.Level.NETHER);
        drink(p, 2000);
        test.runAfterDelay(5, () -> {
            test.assertTrue(Shrinking.small(p), "not small");
            p.teleportTo(nether, 0.5, 200, 0.5, java.util.Set.of(), 0, 0, true);
        });
        test.runAfterDelay(60, () -> {
            test.assertTrue(p.level() == nether && !p.hasEffect(Shrinking.EFFECT) && !Shrinking.small(p) && near(p.getScale(), 1), "in " + p.level().dimension() + ", scale " + p.getScale());
            Steps.leave(p);
            test.succeed();
        });
    }

    /** Being small is no way to hide from an avatar. */
    @GameTest(maxTicks = 600)
    public void anAvatarStillFindsThem(GameTestHelper test) {
        ServerPlayer p = Steps.survivor(test);
        p.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket());
        for (BlockPos b : BlockPos.betweenClosed(new BlockPos(0, 1, 0), new BlockPos(7, 1, 7))) test.setBlock(b, Blocks.STONE);
        Vec3 at = Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(1, 2, 1))), there = Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(6, 2, 6)));
        p.teleportTo(at.x, at.y, at.z);
        drink(p, 5000);
        dev.clayfolk.folk.GolemMob[] m = {null};
        test.runAfterDelay(5, () -> {
            m[0] = dev.clayfolk.folk.GolemMob.send(test.getLevel(), there, dev.clayfolk.folk.GolemMob.Kind.AVATAR, 1, -7, 100, 100);
            m[0].fight(List.of(p), 500);
        });
        test.succeedWhen(() -> {
            test.assertTrue(m[0] != null && Shrinking.small(p) && p.getHealth() < p.getMaxHealth(), "not hit yet, " + (m[0] == null ? "" : m[0].distanceTo(p) + " away"));
            m[0].discard();
            Steps.leave(p);
        });
    }

    /** From outside the door to the middle of the floor, as small as a soldier. */
    @GameTest
    public void theirDoorsAreWideEnough(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        EntityDimensions size = EntityDimensions.scalable(0.6f, 1.8f).scale((float) Shrinking.SIZE);
        StringBuilder shut = new StringBuilder();
        for (String plan : List.of("hut", "hut2", "tent", "store", "workshop", "workshop2", "barracks")) {
            BlockPos at = test.absolutePos(new BlockPos(1, 30, 1));
            Site.Building b = new Site.Building(plan, at, 0, Blueprint.get(plan).parts().size());
            for (Blueprint.Part part : b.blueprint().parts()) {
                Cell cell = Builder.cell(b, part);
                if (!level.getBlockState(cell.block()).is(MiniContent.MINI_BLOCK)) level.setBlockAndUpdate(cell.block(), MiniContent.MINI_BLOCK.defaultBlockState());
                MiniBlockEntity m = (MiniBlockEntity) level.getBlockEntity(cell.block());
                m.setGrid(m.grid().with(cell.x(), cell.y(), cell.z(), new Piece(Blocks.BRICKS, part.shape())));
            }
            double x = at.getX() + b.blueprint().width() / 8.0, y = at.getY() + (plan.equals("tent") ? 0 : 0.25), from = b.doorZ(), to = at.getZ() + b.blueprint().depth() / 8.0;
            for (double z = from; z > to; z -= 0.05) {
                AABB box = size.makeBoundingBox(new Vec3(x, y, z)).deflate(1e-4);
                if (level.noCollision(null, box)) continue;
                shut.append(plan).append(" at ").append(Math.round((from - z) * 100)).append(", ");
                break;
            }
            Vec3 in = new Vec3(x, y, to), out = new Vec3(x, y, from), over = new Vec3(x, at.getY() + b.blueprint().height() / 4.0 + 0.1, to);
            // A store is a yard with walls, and has no roof.
            if (Visitors.indoors(level, b, in) == plan.equals("store")) shut.append(plan).append(" is taken for something else, ");
            if (Visitors.indoors(level, b, out) || Visitors.indoors(level, b, over) || Visitors.indoors(level, b, new Vec3(at.getX() + 0.1, y, to))) shut.append(plan).append(" goes on outside, ");
            for (BlockPos c : BlockPos.betweenClosed(at.offset(-1, -1, -1), at.offset(7, 8, 7))) level.setBlock(c, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        test.assertTrue(shut.isEmpty(), "wrong: " + shut);
        test.succeed();
    }

    @GameTest
    public void eachAnswersInItsWay(GameTestHelper test) {
        Map<CoreView.Relation, Visitors.Answer> want = Map.of(
                new CoreView.Relation("study", "unknown", 0, 0, 0), Visitors.Answer.CURIOUS, new CoreView.Relation("trade", "feeder", 30, 0, 0), Visitors.Answer.CURIOUS,
                new CoreView.Relation("trade", "feeder", 70, 0, 0), Visitors.Answer.FRIEND, new CoreView.Relation("avoid", "disaster", -5, 0, 0), Visitors.Answer.SHY,
                new CoreView.Relation("kill", "thief", -50, 0, 0), Visitors.Answer.FIERCE, new CoreView.Relation("drive_off", "disaster", -30, 0, 0), Visitors.Answer.FIERCE);
        want.forEach((r, a) -> test.assertTrue(Visitors.Answer.of(r) == a, r + " gives " + Visitors.Answer.of(r)));
        test.succeed();
    }

    /** At a real camp: they answer once, those who came go home, and a friend is given a potion only now and then. */
    @GameTest(maxTicks = 2400, skyAccess = true)
    public void aCampSeesSomeoneSmall(GameTestHelper test) {
        Cities cities = Clayfolk.cities();
        if (Clayfolk.status() == null) {
            test.succeed();
            return;
        }
        ServerPlayer p = Steps.survivor(test);
        Steps.visit(test, p);
        int[] step = {0};
        test.onEachTick(() -> p.setHealth(p.getMaxHealth()));
        test.succeedWhen(() -> {
            BlockPos camp = cities.nearestCamp(p.getX(), p.getZ(), 100);
            Site s = camp == null ? null : cities.site(cities.cityAt(camp));
            CoreView.City c = s == null ? null : cities.view().cities().get(s.city);
            test.assertTrue(c != null && c.relations().get(p.getStringUUID()) != null, "they have not met yet");
            if (step[0] == 0) {
                drink(p, 20_000);
                step[0]++;
            }
            if (step[0] == 1) {
                test.assertTrue(cities.visitors().came(s, p) >= 0, "nobody noticed");
                test.assertTrue(Found.has(p, "small") && !Found.has(p, "guest"), "found the wrong thing");
                p.removeEffect(Shrinking.EFFECT);
                step[0]++;
            }
            test.assertTrue(!Shrinking.small(p) && cities.visitors().came(s, p) < 0, "it is not over");
            CoreView.City town = new CoreView.City(s.city, 1, 0, 0, 3, 0, false, 60, 0, 0, 0, 0, 0, 0, true, null, false, List.of(), List.of(), List.of(), null, null, Map.of(), null, null, null);
            CoreView.Relation friend = new CoreView.Relation("trade", "feeder", 70, 0, 0), known = new CoreView.Relation("trade", "feeder", 40, 0, 0);
            if (step[0] == 2) {
                test.assertTrue(!cities.visitors().present(s, town, known, p), "for someone they hardly know");
                test.assertTrue(cities.visitors().present(s, town, friend, p) && !cities.visitors().present(s, town, friend, p), "not one, and only one");
                step[0]++;
            }
            test.assertTrue(p.getInventory().contains(new ItemStack(FolkContent.SHRINKING_POTION))
                    || !test.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, p.getBoundingBox().inflate(16), e -> e.getItem().is(FolkContent.SHRINKING_POTION)).isEmpty(), "it has not come yet");
            Steps.leave(p);
        });
    }
}

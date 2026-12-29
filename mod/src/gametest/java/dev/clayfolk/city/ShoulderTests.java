package dev.clayfolk.city;

import dev.clayfolk.folk.GolemMob;
import dev.clayfolk.folk.GolemMob.Kind;
import dev.clayfolk.folk.Shoulders;
import dev.clayfolk.folk.SoldierMob;
import dev.clayfolk.folk.SoldierMob.Role;
import dev.clayfolk.test.Steps;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;

/** Archers on giants, and players on a colossus. These hold with the core missing too. */
public final class ShoulderTests {
    private static final int SIDE = 2;

    /** An army of this city sets off at once, to have others bow to it. Its colossus leads. */
    public static void sendOff(int city) {
        Cities all = dev.clayfolk.Clayfolk.cities();
        for (CoreView.Brief b : all.view().all()) {
            if (!b.alive() || b.id() == city) continue;
            com.google.gson.JsonObject o = new com.google.gson.JsonObject();
            o.addProperty("act", "raid");
            o.addProperty("from", city);
            o.addProperty("to", b.id());
            o.addProperty("goal", "rule");
            all.send(o);
        }
    }

    private static BlockPos plain(GameTestHelper test, int x, int reach) {
        BlockPos at = WallTests.country(test, x, 9600, reach + 8);
        at = at.atY(Math.max(at.getY(), 70));
        WallTests.fill(test.getLevel(), at.offset(-reach, 0, -reach), 2 * reach + 1, 14, 2 * reach + 1, net.minecraft.world.level.block.Blocks.AIR);
        WallTests.fill(test.getLevel(), at.offset(-reach, -1, -reach), 2 * reach + 1, 1, 2 * reach + 1, net.minecraft.world.level.block.Blocks.STONE);
        return at;
    }

    private static List<SoldierMob> archers(ServerLevel level, Vec3 at, int n) {
        List<SoldierMob> out = new ArrayList<>();
        for (int i = 0; i < n; i++) out.add(SoldierMob.send(level, at.add(-2, 0, i * 0.6 - 1), Role.ARCHER, SIDE, -9, false));
        return out;
    }

    private void shoots(GameTestHelper test, int x, Kind kind, int seats) {
        ServerLevel level = test.getLevel();
        BlockPos at = plain(test, x, 22);
        Vec3 mid = Vec3.atBottomCenterOf(at);
        GolemMob g = GolemMob.send(level, mid, kind, SIDE, -9, 400, 400);
        g.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        List<SoldierMob> men = archers(level, mid, seats + 1);
        SoldierMob warrior = SoldierMob.send(level, mid.add(2, 0, 0), Role.WARRIOR, SIDE, -9, false);
        men.addFirst(warrior);
        // Out of reach for a stomp, and for those on the ground.
        Mob foe = EntityTypes.COW.create(level, EntitySpawnReason.MOB_SUMMONED);
        foe.snapTo(mid.add(20, 0, 0));
        foe.setNoAi(true);
        level.addFreshEntity(foe);
        Shoulders.board(g, men);
        test.assertTrue(g.getPassengers().isEmpty(), "they got up in peace");
        g.fight(List.of(foe), 400);
        Shoulders.board(g, men);
        test.assertTrue(g.getPassengers().size() == seats && !warrior.isPassenger(), "up there: " + g.getPassengers());
        for (SoldierMob m : men) if (m.isPassenger()) m.fight(foe);
        boolean[] shot = {false};
        test.onEachTick(() -> {
            if (foe.getLastDamageSource() == null || shot[0] || !(foe.getLastDamageSource().getDirectEntity() instanceof dev.clayfolk.folk.TinyArrow)) return;
            shot[0] = true;
            for (Entity e : g.getPassengers()) test.assertTrue(e.getY() > g.getY() + (kind == Kind.GOLEM ? 1.8 : 5), "it sits at " + (e.getY() - g.getY()));
            g.standDown();
        });
        test.succeedWhen(() -> {
            test.assertTrue(shot[0], "nobody hit anything from up there");
            test.assertTrue(g.getPassengers().isEmpty(), "still up there: " + g.getPassengers());
            for (SoldierMob m : men) test.assertTrue(m.isAlive() && m.getHealth() == m.getMaxHealth() && Math.abs(m.getY() - at.getY()) < 0.1, m + " came down badly");
            men.forEach(Entity::discard);
            foe.discard();
            g.discard();
        });
    }

    @GameTest(maxTicks = 400)
    public void archersShootFromAGolem(GameTestHelper test) {
        shoots(test, 19_000, Kind.GOLEM, 2);
    }

    @GameTest(maxTicks = 400)
    public void archersShootFromAColossus(GameTestHelper test) {
        shoots(test, 19_300, Kind.COLOSSUS, 4);
    }

    /** All the way round, and down again without a scratch. */
    @GameTest(maxTicks = 1200)
    public void aColossusCarriesAPlayer(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = plain(test, 19_600, 32);
        Vec3 mid = Vec3.atBottomCenterOf(at);
        GolemMob g = GolemMob.send(level, mid, Kind.COLOSSUS, SIDE, -9, 400, 400);
        ServerPlayer p = Steps.survivor(test), second = Steps.survivor(test);
        p.teleportTo(mid.x + 2, mid.y, mid.z);
        g.interact(p, InteractionHand.MAIN_HAND, Vec3.ZERO);
        test.assertTrue(!p.isPassenger(), "it took a stranger up");
        test.assertTrue(p.startRiding(g) && !second.startRiding(g), "only one fits");
        Steps.leave(second);
        boolean[] seen = new boolean[4];
        int[] down = {0};
        test.onEachTick(() -> {
            if (down[0] > 0) return;
            Vec3 off = g.position().subtract(mid);
            if (off.horizontalDistance() > 15) seen[(off.x > 0 ? 1 : 0) + (off.z > 0 ? 2 : 0)] = true;
            if (!(seen[0] && seen[1] && seen[2] && seen[3])) return;
            test.assertTrue(p.getVehicle() == g && p.getY() > g.getY() + 4.5, "the player is at " + p.position().subtract(g.position()));
            p.stopRiding();
            down[0] = 1;
        });
        test.succeedWhen(() -> {
            test.assertTrue(down[0] > 0, "it is at " + g.position().subtract(mid));
            test.assertTrue(p.getHealth() == p.getMaxHealth() && Math.abs(p.getY() - at.getY()) < 0.1, "set down at " + p.position().subtract(mid) + " with " + p.getHealth());
            test.assertTrue(g.position().distanceTo(g.home) < 4, "it did not go back to its place");
            Steps.leave(p);
            g.discard();
        });
    }

    /** The game takes a mount away with a player who quits, and brings it back with them. This one belongs to its city. */
    @GameTest
    public void aColossusStaysWhenItsPlayerQuits(GameTestHelper test) {
        BlockPos at = plain(test, 19_900, 8);
        GolemMob g = GolemMob.send(test.getLevel(), Vec3.atBottomCenterOf(at), Kind.COLOSSUS, SIDE, -9, 400, 400);
        ServerPlayer p = Steps.survivor(test);
        p.teleportTo(at.getX() + 2, at.getY(), at.getZ());
        test.assertTrue(p.startRiding(g), "it did not take the player");
        var out = net.minecraft.world.level.storage.TagValueOutput.createWithoutContext(net.minecraft.util.ProblemReporter.DISCARDING);
        p.saveWithoutId(out);
        test.assertTrue(!out.buildResult().contains("RootVehicle"), "it would be saved with the player");
        Steps.leave(p);
        test.assertTrue(!g.isRemoved() && g.getPassengers().isEmpty(), "it left with the player");
        g.discard();
        test.succeed();
    }

    /** When it marches off, the one at home is taken away. That must not be a fall from six blocks up. */
    @GameTest(maxTicks = 200)
    public void aColossusThatLeavesSetsItsPlayerDown(GameTestHelper test) {
        BlockPos at = plain(test, 20_200, 8);
        GolemMob g = GolemMob.send(test.getLevel(), Vec3.atBottomCenterOf(at), Kind.COLOSSUS, SIDE, -9, 400, 400);
        ServerPlayer p = Steps.survivor(test);
        p.teleportTo(at.getX() + 2, at.getY(), at.getZ());
        test.assertTrue(p.startRiding(g), "it did not take the player");
        test.runAfterDelay(10, () -> {
            test.assertTrue(p.getVehicle() == g, "the player fell off");
            g.discard();
            test.assertTrue(!p.isPassenger() && Math.abs(p.getY() - at.getY()) < 0.6, "left " + (p.getY() - at.getY()) + " blocks up");
        });
        test.runAfterDelay(60, () -> {
            test.assertTrue(p.getHealth() == p.getMaxHealth(), "hurt: " + p.getHealth());
            Steps.leave(p);
            test.succeed();
        });
    }
}

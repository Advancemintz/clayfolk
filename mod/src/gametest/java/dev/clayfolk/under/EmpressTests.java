package dev.clayfolk.under;

import dev.clayfolk.test.Steps;
import dev.clayfolk.under.boss.Bosses;
import dev.clayfolk.under.boss.Empress;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The Empress of Kaolin: her likenesses, the blow that counts, three bouts, how the last ends, and her home. */
public final class EmpressTests {
    /** A floor with walls of glass, so that nobody steps out of the test. */
    private static void pen(GameTestHelper test) {
        for (int x = 0; x < 8; x++) {
            for (int z = 0; z < 8; z++) {
                test.setBlock(x, 1, z, Blocks.STONE);
                if (x == 0 || x == 7 || z == 0 || z == 7) for (int y = 2; y < 7; y++) test.setBlock(x, y, z, Blocks.GLASS);
            }
        }
    }

    private static AABB box(GameTestHelper test) {
        return AABB.encapsulatingFullBlocks(test.absolutePos(new BlockPos(0, 1, 0)), test.absolutePos(new BlockPos(7, 7, 7)));
    }

    private static int lying(GameTestHelper test, Item what) {
        return test.getLevel().getEntitiesOfClass(ItemEntity.class, box(test), e -> e.isAlive() && e.getItem().is(what)).stream().mapToInt(e -> e.getItem().getCount()).sum();
    }

    private static ServerPlayer player(GameTestHelper test, double x, double z) {
        ServerPlayer p = Steps.survivor(test);
        p.snapTo(test.absoluteVec(new Vec3(x, 2, z)));
        return p;
    }

    /** The Empress as she is after the world has been saved and opened again. */
    private static Empress again(ServerLevel level, Empress mob) {
        TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
        mob.saveWithoutId(out);
        CompoundTag saved = out.buildResult();
        Empress fresh = Bosses.EMPRESS.create(level, EntitySpawnReason.LOAD);
        fresh.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), saved));
        return fresh;
    }

    /** A blow that would fell anything. */
    private static boolean fell(ServerLevel level, Empress e, ServerPlayer by) {
        e.damageCooldownTime = 0;
        return e.hurtServer(level, level.damageSources().playerAttack(by), 1000);
    }

    private static void clear(GameTestHelper test, ServerPlayer p) {
        Steps.leave(p);
        test.getLevel().getEntities((net.minecraft.world.entity.Entity) null, box(test).inflate(2), e -> e instanceof Empress || e instanceof Empress.Likeness || e instanceof ItemEntity).forEach(net.minecraft.world.entity.Entity::discard);
    }

    @GameTest(maxTicks = 300)
    public void sheStepsApartAndOnlyABlowToHerCounts(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        pen(test);
        ServerPlayer p = player(test, 4, 4);
        Empress e = test.spawn(Bosses.EMPRESS, new BlockPos(2, 2, 2));
        test.assertTrue(e.bout() == 1 && !e.kneels() && !e.yielded() && e.likenesses().isEmpty() && !e.courtHarmed, "a new Empress is in the middle of something");
        e.setTarget(p);
        // Looked at as soon as she has stepped apart, before any of them has walked in.
        test.runAfterDelay(4, () -> {
            List<Empress.Likeness> two = e.likenesses();
            test.assertTrue(two.size() == 2, "in the first bout she has " + two.size() + " likenesses");
            for (Empress.Likeness l : two) {
                test.assertTrue(l.of() == e && l.getTarget() == p && box(test).contains(l.position()) && l.distanceTo(p) <= Empress.RING + 0.5 && l.distanceTo(e) > 1, "a likeness stands at " + l.position() + ", she at " + e.position() + ", after " + l.getTarget());
                test.assertTrue(l.getAttributeValue(Attributes.ATTACK_DAMAGE) == Empress.LIKENESS_HARM && l.getType() == Bosses.LIKENESS && !l.getType().canSerialize(), "a likeness strikes as she does, or is kept in saves");
            }
            // Harm that is no blow is nothing to her.
            float had = e.getHealth();
            boolean any = e.hurtServer(level, level.damageSources().generic(), 5) | e.hurtServer(level, level.damageSources().inFire(), 5) | e.hurtServer(level, level.damageSources().fall(), 5)
                    | e.hurtServer(level, level.damageSources().explosion(null, null), 5);
            test.assertTrue(!any && e.getHealth() == had, "harm that nobody did took " + (had - e.getHealth()) + " off her");
            // She turns an arrow aside. A likeness breaks from it.
            Arrow arrow = EntityTypes.ARROW.create(level, EntitySpawnReason.TRIGGERED);
            test.assertTrue(!e.hurtServer(level, level.damageSources().arrow(arrow, p), 8) && e.getHealth() == had, "an arrow harmed her");
            test.assertTrue(two.get(0).hurtServer(level, level.damageSources().arrow(arrow, p), 8) && two.get(0).isRemoved(), "an arrow did not break a likeness");
            // A blow to a likeness breaks it and does not count.
            test.assertTrue(two.get(1).hurtServer(level, level.damageSources().playerAttack(p), 1) && two.get(1).isRemoved() && e.getHealth() == had && e.likenesses().isEmpty(), "a blow to a likeness counted, or did not break it");
            // A blow to her counts, and a moment later she has stepped apart again.
            test.assertTrue(e.hurtServer(level, level.damageSources().playerAttack(p), 10) && e.getHealth() < had && e.getHealth() > had - 10, "a blow of 10 left her " + e.getHealth() + " of " + had);
            test.assertTrue(e.likenesses().isEmpty(), "she stepped apart in the tick she was struck");
            test.runAfterDelay(Empress.STANDS + 3, () -> {
                List<Empress.Likeness> next = e.likenesses();
                test.assertTrue(next.size() == 2 && !next.contains(two.get(0)) && !next.contains(two.get(1)) && e.getTarget() == p, "after a blow that counted she has " + next.size() + " likenesses");
                // A shout does not stun her or them, and heat and water do not craze her.
                Glazed.shout(level, p, null, 4);
                test.assertTrue(!e.hasEffect(MobEffects.SLOWNESS) && next.stream().noneMatch(l -> l.hasEffect(MobEffects.SLOWNESS)), "a shout stunned her or a likeness");
                Crazing.heat(e);
                test.assertTrue(!Crazing.hot(e) && !Crazing.douse(e) && !Crazing.crazed(e) && Crazing.harm(e, level.damageSources().playerAttack(p), 4) == 4, "heat and water did something to her");
                // When she is gone, so are they.
                e.discard();
                test.runAfterDelay(2, () -> {
                    test.assertTrue(next.stream().allMatch(l -> l.isRemoved()), "likenesses stand without her");
                    clear(test, p);
                    test.succeed();
                });
            });
        });
    }

    @GameTest(maxTicks = 400)
    public void threeBoutsEachHarderAndThenSheFalls(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        pen(test);
        ServerPlayer p = player(test, 4, 4);
        Empress e = test.spawn(Bosses.EMPRESS, new BlockPos(2, 2, 2));
        // Her court was harmed, so nothing that anybody said can follow: she falls.
        e.courtHarmed = true;
        e.setTarget(p);
        double[] speed = new double[3], blow = new double[3];
        int wait = Empress.KNEELS + 15;
        test.runAfterDelay(15, () -> {
            test.assertTrue(e.bout() == 1 && e.likenesses().size() == 2, "the first bout is bout " + e.bout() + " with " + e.likenesses().size() + " likenesses");
            speed[0] = e.getAttributeValue(Attributes.MOVEMENT_SPEED);
            blow[0] = e.getAttributeValue(Attributes.ATTACK_DAMAGE);
            // Her health is gone: she kneels, and for a moment nothing harms her.
            fell(level, e, p);
            test.assertTrue(e.isAlive() && e.kneels() && !e.yielded() && e.bout() == 1 && e.likenesses().isEmpty() && e.getTarget() == null, "at the end of the first bout she does not kneel, or her likenesses stand");
            test.assertTrue(!fell(level, e, p) && e.isAlive() && e.kneels(), "a blow harmed her while she knelt");
        });
        test.runAfterDelay(15 + wait, () -> {
            test.assertTrue(e.bout() == 2 && !e.kneels() && e.getHealth() == e.getMaxHealth() && e.getTarget() == p, "after kneeling she is in bout " + e.bout() + " with " + e.getHealth() + " health, after " + e.getTarget());
            test.assertTrue(e.likenesses().size() == 3, "in the second bout she has " + e.likenesses().size() + " likenesses");
            speed[1] = e.getAttributeValue(Attributes.MOVEMENT_SPEED);
            blow[1] = e.getAttributeValue(Attributes.ATTACK_DAMAGE);
            test.assertTrue(e.likenesses().stream().allMatch(l -> l.getAttributeValue(Attributes.MOVEMENT_SPEED) == speed[1]), "her likenesses are not as quick as she is");
            fell(level, e, p);
            test.assertTrue(e.isAlive() && e.kneels() && e.bout() == 2, "at the end of the second bout she does not kneel");
        });
        test.runAfterDelay(15 + 2 * wait, () -> {
            test.assertTrue(e.bout() == 3 && !e.kneels() && e.getHealth() == e.getMaxHealth() && e.likenesses().size() == 4, "the last bout is bout " + e.bout() + " with " + e.likenesses().size() + " likenesses");
            speed[2] = e.getAttributeValue(Attributes.MOVEMENT_SPEED);
            blow[2] = e.getAttributeValue(Attributes.ATTACK_DAMAGE);
            test.assertTrue(speed[0] < speed[1] && speed[1] < speed[2] && blow[0] < blow[1] && blow[1] < blow[2], "she is not quicker and harder each bout: " + List.of(speed[0], speed[1], speed[2], blow[0], blow[1], blow[2]));
            // Saved in the last bout, she comes back in it.
            Empress read = again(level, e);
            test.assertTrue(read.bout() == 3 && read.courtHarmed && !read.kneels() && read.getAttributeValue(Attributes.MOVEMENT_SPEED) == speed[2], "she does not come back from a save in her last bout");
            read.discard();
            List<Empress.Likeness> last = e.likenesses();
            fell(level, e, p);
            test.assertTrue(e.isDeadOrDying() && !e.yielded(), "at the end of the last bout she did not fall, though her court was harmed");
            int balls = lying(test, Clays.KAOLIN.ball);
            test.assertTrue(lying(test, Cones.WHITE) == 1 && balls >= 8 && balls <= 16, "she left " + lying(test, Cones.WHITE) + " white cones and " + balls + " balls of kaolin");
            test.assertTrue(last.stream().allMatch(l -> l.isRemoved()), "her likenesses stand when she has fallen");
            clear(test, p);
            test.succeed();
        });
    }

    @GameTest(maxTicks = 400)
    public void sheYieldsIfHerCourtWasNotHarmed(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        pen(test);
        ServerPlayer p = player(test, 4, 4);
        Empress e = test.spawn(Bosses.EMPRESS, new BlockPos(2, 2, 2));
        e.setTarget(p);
        int wait = Empress.KNEELS + 15;
        test.runAfterDelay(15, () -> fell(level, e, p));
        test.runAfterDelay(15 + wait, () -> fell(level, e, p));
        test.runAfterDelay(15 + 2 * wait, () -> {
            test.assertTrue(e.bout() == 3 && !e.kneels() && e.isAlive(), "she is not in her last bout: bout " + e.bout());
            // Somebody says what follows. It is put back at once: other tests run beside this one.
            var before = Empress.yields();
            List<ServerPlayer> told = new ArrayList<>();
            List<Empress> who = new ArrayList<>();
            Empress.yields((she, with) -> {
                who.add(she);
                told.add(with);
            });
            fell(level, e, p);
            Empress.yields(before);
            test.assertTrue(e.isAlive() && e.yielded() && e.kneels() && e.getHealth() > 0 && e.likenesses().isEmpty(), "her court was not harmed, and she did not yield");
            test.assertTrue(told.equals(List.of(p)) && who.equals(List.of(e)), "what follows was called " + told.size() + " times, with " + told);
            test.assertTrue(lying(test, Cones.WHITE) == 0, "she left a cone and is still there");
            // Nothing harms her again, and she stays as she is through a save.
            test.assertTrue(!fell(level, e, p) && !e.hurtServer(level, level.damageSources().generic(), 50) && e.isAlive(), "a blow harmed her after she yielded");
            Empress read = again(level, e);
            test.assertTrue(read.yielded() && read.kneels() && read.bout() == 3 && !read.courtHarmed, "she does not come back from a save as one who yielded");
            read.discard();
            test.runAfterDelay(45, () -> {
                test.assertTrue(told.size() == 1 && e.isAlive() && e.kneels() && e.getTarget() == null, "after yielding she got up, or what follows was called again");
                // The game's own way to remove something still removes her.
                e.kill(level);
                test.assertTrue(e.isDeadOrDying(), "she cannot be removed");
                clear(test, p);
                test.succeed();
            });
        });
    }

    @GameTest(maxTicks = 900)
    public void sheKeepsToHerHome(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        pen(test);
        // Her home is the corner she stands in. The player stands in the far corner, outside it.
        ServerPlayer p = player(test, 6.5, 6.5);
        Empress e = test.spawn(Bosses.EMPRESS, new BlockPos(2, 2, 2));
        e.setHomeTo(test.absolutePos(new BlockPos(2, 2, 2)), 3);
        e.setTarget(p);
        test.runAfterDelay(20, () -> {
            test.assertTrue(e.getTarget() == null && e.likenesses().isEmpty() && e.isWithinHome(), "she fights somebody outside her home");
            // A blow from outside is turned aside by nobody: it counts. She still does not come out.
            p.snapTo(test.absoluteVec(new Vec3(3.5, 2, 3.5)));
            e.setTarget(p);
        });
        test.runAfterDelay(30, () -> {
            test.assertTrue(e.getTarget() == p && e.likenesses().size() == 2, "she does not fight somebody inside her home");
            test.assertTrue(e.isWithinHome() && e.likenesses().stream().allMatch(l -> l.isWithinHome() && l.hasHome()), "she or a likeness stepped out of her home: " + e.position() + e.likenesses().stream().map(l -> l.position()).toList());
            // When she steps apart she stands still, as her likenesses do. A step she was in the middle of does not carry her on, out of her home.
            e.setDeltaMovement(0.4, 0, 0.4);
            e.stepApart(level, p);
            test.assertTrue(e.getDeltaMovement().horizontalDistanceSqr() == 0 && e.isWithinHome() && e.likenesses().size() == 2 && e.likenesses().stream().allMatch(l -> l.isWithinHome()), "she stepped apart and on: " + e.getDeltaMovement());
            e.hurtServer(level, level.damageSources().playerAttack(p), 10);
            test.assertTrue(e.getHealth() < e.getMaxHealth(), "a blow did not count");
            // The player steps out. She lets them go.
            p.snapTo(test.absoluteVec(new Vec3(6.5, 2, 6.5)));
        });
        test.runAfterDelay(60, () -> {
            // The blow may have thrown her a step out of her home. She walks back; what counts is that she follows nobody.
            test.assertTrue(e.getTarget() == null && e.blockPosition().closerThan(e.getHomePosition(), 5), "she went after somebody who left her home: " + e.getTarget() + " from " + test.relativeVec(e.position()) + " moving " + e.getDeltaMovement() + " ground " + e.onGround());
            test.assertTrue(e.getHealth() < e.getMaxHealth(), "she was whole again at once");
            // Put out of her home, two blocks past its edge, she walks straight back, and so does a likeness.
            e.snapTo(test.absoluteVec(new Vec3(6.5, 2, 3.5)));
            e.likenesses().get(0).snapTo(test.absoluteVec(new Vec3(3.5, 2, 6.5)));
            test.assertTrue(!e.isWithinHome() && !e.likenesses().get(0).isWithinHome(), "the far side of the pen is in her home");
        });
        test.runAfterDelay(160, () -> test.assertTrue(e.getTarget() == null && e.isWithinHome() && e.likenesses().size() == 2 && e.likenesses().stream().allMatch(l -> l.isWithinHome()),
                "five seconds after she was put out of her home she is at " + test.relativeVec(e.position()) + ", her likenesses at " + e.likenesses().stream().map(l -> test.relativeVec(l.position())).toList()));
        // Left alone for half a minute she is whole, and her likenesses are gone.
        test.runAfterDelay(60 + Empress.RESTS + 60, () -> {
            test.assertTrue(e.getHealth() == e.getMaxHealth() && e.bout() == 1 && e.likenesses().isEmpty() && e.isWithinHome(), "left alone she has " + e.getHealth() + " health and " + e.likenesses().size() + " likenesses, in bout " + e.bout() + ", at " + test.relativeVec(e.position()));
            Empress read = again(level, e);
            test.assertTrue(read.hasHome() && read.getHomePosition().equals(e.getHomePosition()) && read.getHomeRadius() == 3, "her home is not kept in a save");
            read.discard();
            clear(test, p);
            test.succeed();
        });
    }
}

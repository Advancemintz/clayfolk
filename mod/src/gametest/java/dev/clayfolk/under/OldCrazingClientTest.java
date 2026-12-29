package dev.clayfolk.under;

import dev.clayfolk.under.boss.Bosses;
import dev.clayfolk.under.boss.OldCrazing;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Old Crazing to be looked at, by day and by night, whole and with a length struck down. Then its lair as the land made it, and a fight there:
 * it wakes when the player comes, a length is struck down and knocked into a pool, a bucket is poured on another,
 * and when the last has gone the head is ended the same way and leaves the shard cone. It does not wake a second time.
 */
public final class OldCrazingClientTest extends UnderPlay {
    @Override
    void play() {
        fill(-6, 0, -12, 22, 12, 10, "air");
        fill(-6, -1, -12, 22, -1, 10, "minecraft:smooth_stone");
        run("gamemode spectator @a");
        OldCrazing boss = ask(s -> {
            OldCrazing m = Bosses.OLD_CRAZING.create(s.overworld(), EntitySpawnReason.COMMAND);
            m.snapTo(at.getX() + 8.5, at.getY(), at.getZ() - 2.5, 90, 0);
            s.overworld().addFreshEntity(m);
            return m;
        });
        until(100, s -> boss.body().size() == OldCrazing.PARTS, "for it to grow its body");
        // It strolls about, and its body comes after it.
        game.waitTicks(160);
        double[] b = ask(s -> new double[] {boss.getX() - at.getX(), boss.getZ() - at.getZ()});
        look(b[0] + 4, 3.5, b[1] + 8, b[0], 0.6, b[1]);
        shot("crazing-whole");
        look(b[0] + 1.8, 1.4, b[1] + 2.6, b[0], 0.8, b[1]);
        shot("crazing-head");
        // Two lengths are struck down.
        server.runOnServer(s -> {
            for (int i : new int[] {2, 5}) boss.body().get(i).hurtServer(s.overworld(), s.overworld().damageSources().generic(), 1000);
        });
        game.waitTicks(20);
        check(ask(s -> boss.body().stream().filter(OldCrazing.Part::heap).count()) == 2, "two lengths did not fall");
        double[] h = ask(s -> new double[] {boss.body().get(2).getX() - at.getX(), boss.body().get(2).getZ() - at.getZ()});
        look(h[0] + 2.5, 2.2, h[1] + 3.5, h[0], 0.3, h[1]);
        shot("crazing-length-down");
        run("time set 18000");
        game.waitTicks(20);
        b = ask(s -> new double[] {boss.getX() - at.getX(), boss.getZ() - at.getZ()});
        look(b[0] + 4, 3.5, b[1] + 8, b[0], 0.6, b[1]);
        shot("crazing-night");
        run("time set 6000");
        server.runOnServer(s -> boss.discard());
        game.waitTicks(10);
        check(ask(s -> s.overworld().getEntitiesOfClass(OldCrazing.Part.class, new AABB(at).inflate(60)).isEmpty()), "its body stayed when the head went");

        lair();
    }

    /** Puts the feet at one place below and looks at another. */
    private void tp(double x, double y, double z, double tx, double ty, double tz) {
        run(String.format(Locale.ROOT, "execute in clayfolk:underclay run tp @a %.2f %.2f %.2f facing %.2f %.2f %.2f", x, y, z, tx, ty - 1.62, tz));
        game.waitTicks(30);
        world.getConnection().waitForChunksRender();
    }

    private void lair() {
        BlockPos lair = ask(s -> Bosses.lair(s.getLevel(UnderContent.UNDERCLAY)));
        check(lair != null, "this world has no lair");
        double x = lair.getX() + 0.5, y = lair.getY() + 1, z = lair.getZ() + 0.5;
        // From far off and high up, as a spectator. That does not wake it.
        tp(x + 46, y + 30, z + 46, x, y, z);
        game.waitTicks(60);
        world.getConnection().waitForChunksRender();
        shot("lair-from-afar");
        tp(x, y + 44, z + 1, x, y, z);
        shot("lair-from-above");
        tp(x + 4, y + 9, z + 4, x, y, z);
        game.waitTicks(60);
        check(!ask(s -> Bosses.crazingWoke(s.getLevel(UnderContent.UNDERCLAY))), "it woke for somebody who is not there");
        tp(x + 17, y + 0.2, z + 3, x, y + 1, z);
        shot("lair-from-inside");

        // The player comes, in the flesh.
        run("gamemode survival @a");
        run("effect give @a resistance 3600 3 true");
        run("effect give @a regeneration 3600 4 true");
        tp(x + 22, y, z, x, y + 1.2, z);
        until(200, s -> Bosses.crazingWoke(s.getLevel(UnderContent.UNDERCLAY)), "for Old Crazing to wake");
        OldCrazing boss = ask(s -> s.getLevel(UnderContent.UNDERCLAY).getEntitiesOfClass(OldCrazing.class, new AABB(lair).inflate(40)).getFirst());
        until(200, s -> boss.body().size() == OldCrazing.PARTS && boss.getTarget() == me(s), "for it to come for the player");
        game.waitTicks(25);
        game.takeScreenshot("lair-it-comes");
        until(300, s -> me(s).getLastDamageSource() != null && me(s).getLastDamageSource().getEntity() == boss, "for it to reach the player");

        // A length is struck down and knocked into the nearest pool, blow by blow.
        Lands lands = ask(s -> ((UnderGenerator) s.getLevel(UnderContent.UNDERCLAY).getChunkSource().getGenerator()).lands());
        OldCrazing.Part first = ask(s -> boss.body().get(1));
        server.runOnServer(s -> first.hurtServer((ServerLevel) first.level(), first.damageSources().playerAttack(me(s)), 1000));
        game.waitTicks(5);
        check(ask(s -> first.heap() && first.isAlive()), "the length did not fall");
        int[] blows = {0};
        for (int i = 0; i < 60 && ask(s -> first.isAlive()); i++) {
            server.runOnServer(s -> {
                if (!first.onGround() || !first.isAlive()) return;
                BlockPos pool = null;
                for (int k = 0; k < Lair.POOLS; k++) {
                    BlockPos p = Lair.pool(lands, k);
                    if (pool == null || p.distToCenterSqr(first.position()) < pool.distToCenterSqr(first.position())) pool = p;
                }
                // The player stands behind it, away from the pool, and strikes.
                Vec3 to = Vec3.atBottomCenterOf(pool).subtract(first.position()).multiply(1, 0, 1).normalize();
                me(s).teleportTo(first.getX() - to.x * 2, first.getY(), first.getZ() - to.z * 2);
                me(s).lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, first.position());
                first.hurtServer((ServerLevel) first.level(), first.damageSources().playerAttack(me(s)), 6);
                first.risesIn = OldCrazing.DOWN;
                blows[0]++;
            });
            game.waitTicks(8);
            if (i == 2) shot("lair-knocked-along");
        }
        check(!ask(s -> first.isAlive()) && ask(s -> boss.left()) == OldCrazing.PARTS - 1, "the length was not knocked into a pool after " + blows[0] + " blows");
        dev.clayfolk.Clayfolk.LOG.info("Old Crazing client test: {} blows took a length into a pool", blows[0]);
        game.waitTicks(10);
        game.takeScreenshot("lair-one-gone");

        // A bucket poured on another, by hand.
        OldCrazing.Part second = ask(s -> boss.body().getLast());
        server.runOnServer(s -> {
            second.hurtServer((ServerLevel) second.level(), second.damageSources().playerAttack(me(s)), 1000);
            me(s).getInventory().setItem(0, new ItemStack(Items.WATER_BUCKET));
            // The head is held off while the bucket is aimed.
            boss.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        });
        game.runOnClient(mc -> mc.player.getInventory().setSelectedSlot(0));
        game.waitTicks(15);
        double[] at2 = ask(s -> new double[] {second.getX(), second.getY(), second.getZ()});
        tp(at2[0] + 1.7, at2[1], at2[2] + 1.7, at2[0], at2[1] + 0.2, at2[2]);
        shot("lair-length-down");
        game.getInput().pressKey(o -> o.keyUse);
        until(100, s -> !second.isAlive(), "for the bucket to take the heap in");
        check(ask(s -> boss.left()) == OldCrazing.PARTS - 2, "the bucket did not take a length");
        game.waitTicks(10);
        shot("lair-bucket");

        // The rest go the same way, and then the head.
        server.runOnServer(s -> {
            for (OldCrazing.Part part : boss.body()) {
                part.hurtServer((ServerLevel) part.level(), part.damageSources().playerAttack(me(s)), 1000);
                part.doused((ServerLevel) part.level());
            }
        });
        game.waitTicks(15);
        check(ask(s -> boss.left()) == 0, "it still has a body");
        server.runOnServer(s -> boss.hurtServer((ServerLevel) boss.level(), boss.damageSources().playerAttack(me(s)), 1000));
        game.waitTicks(10);
        check(ask(s -> boss.heap() && boss.isAlive()), "the head did not fall");
        double[] hd = ask(s -> new double[] {boss.getX(), boss.getY(), boss.getZ()});
        tp(hd[0] + 2.4, hd[1], hd[2] + 2.4, hd[0], hd[1] + 0.4, hd[2]);
        game.takeScreenshot("lair-head-down");
        server.runOnServer(s -> boss.doused((ServerLevel) boss.level()));
        game.waitTicks(30);
        check(!ask(s -> boss.isAlive()), "the head was not ended");
        check(ask(s -> Bosses.crazingSlain(s.getLevel(UnderContent.UNDERCLAY))), "the world does not know it is slain");
        List<ItemEntity> left = ask(s -> s.getLevel(UnderContent.UNDERCLAY).getEntitiesOfClass(ItemEntity.class, new AABB(lair).inflate(40), e -> e.getItem().is(Cones.SHARD)));
        check(left.size() == 1, "it left " + left.size() + " shard cones");
        game.takeScreenshot("lair-cone");

        // Gone for good: the player goes away and comes back.
        tp(x + 300, y + 40, z, x, y, z);
        game.waitTicks(60);
        tp(x + 10, y, z, x, y + 1, z);
        game.waitTicks(100);
        check(ask(s -> s.getLevel(UnderContent.UNDERCLAY).getEntitiesOfClass(OldCrazing.class, new AABB(lair).inflate(60)).isEmpty()), "it woke a second time");
        run("effect clear @a");
    }
}

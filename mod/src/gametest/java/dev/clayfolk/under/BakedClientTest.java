package dev.clayfolk.under;

import dev.clayfolk.under.beast.Beast;
import dev.clayfolk.under.beast.Beasts;
import dev.clayfolk.under.beast.Crackhound;
import dev.clayfolk.under.beast.Gargoyle;
import dev.clayfolk.under.beast.KilnOx;
import dev.clayfolk.under.beast.Sherdling;
import dev.clayfolk.under.beast.Steam;
import dev.clayfolk.under.beast.Steamer;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;

/**
 * Stands the baked animals and the sherdling in a row to be looked at, whole, hot and crazed, by day and by night. Then lets them at a player:
 * a bottle of water thrown at a hot crackhound, a pack, a steamer that spits, a gargoyle that comes down, an ox that is told where to walk,
 * and a sherdling that is struck down and doused. Last it goes to the Kilnlands and waits for the land to bring some forth.
 */
public final class BakedClientTest extends UnderPlay {
    /** Puts one on the place to build on, looking south at the camera. One that stands still cannot move but keeps its wits, so that it knows it stands. */
    private <T extends Mob> T put(EntityType<T> type, double x, double z, boolean still) {
        return ask(s -> {
            T m = type.create(s.overworld(), EntitySpawnReason.COMMAND);
            m.snapTo(at.getX() + x, at.getY(), at.getZ() + z, 0, 0);
            m.yHeadRot = m.yBodyRot = 0;
            m.setPersistenceRequired();
            if (still) {
                m.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
                if (m.getAttribute(Attributes.FLYING_SPEED) != null) m.getAttribute(Attributes.FLYING_SPEED).setBaseValue(0);
            }
            s.overworld().addFreshEntity(m);
            return m;
        });
    }

    @Override
    void play() {
        fill(-6, 0, -16, 28, 12, 10, "air");
        fill(-6, -1, -16, 28, -1, 10, "minecraft:smooth_stone");
        run("gamemode spectator @a");

        // The row, whole.
        put(Beasts.CRACKHOUND, 0.5, -1.5, true);
        put(Beasts.STEAMER, 3, -1.5, true);
        put(Beasts.KILN_OX, 6.5, -1.5, true);
        put(Beasts.GARGOYLE, 10.5, -1.5, true);
        put(Beasts.SHERDLING, 13.5, -1.5, true);
        Sherdling heap = put(Beasts.SHERDLING, 16, -1.5, true);
        // The soft ones they were, behind them.
        List<Mob> soft = List.of(put(Beasts.HOUND, 0.5, -5.5, true), put(Beasts.POTBELLY, 3, -5.5, true), put(Beasts.URNBACK, 6.5, -5.5, true));
        Mob pigeon = put(Beasts.PIGEON, 10.5, -5.5, true);
        server.runOnServer(s -> {
            soft.forEach(m -> m.setNoAi(true));
            heap.hurtServer(s.overworld(), s.overworld().damageSources().generic(), 1000);
        });
        game.waitTicks(30);
        check(ask(s -> heap.heap() && heap.isAlive()), "the sherdling did not fall into a heap");
        look(8, 3.2, 7.5, 8, 0.4, -2.5);
        shot("baked-row");
        look(2.4, 1.5, 1.8, 1.8, 0.5, -1.5);
        shot("baked-hound-steamer");
        look(9, 2.0, 2.4, 8.4, 0.8, -1.5);
        shot("baked-ox-gargoyle");
        look(15.6, 1.6, 1.6, 14.7, 0.6, -1.5);
        shot("baked-sherdling-heap");
        look(5.5, 1.7, -4.2, 8, 0.6, -1.5);
        shot("baked-behind");
        server.runOnServer(s -> pigeon.discard());

        // Hot, and crazed. The steamer is hot of itself.
        List<Mob> hot = List.of(put(Beasts.CRACKHOUND, 0.5, 3.5, true), put(Beasts.KILN_OX, 6.5, 3.5, true), put(Beasts.GARGOYLE, 10.5, 3.5, true));
        List<Mob> crazed = List.of(put(Beasts.CRACKHOUND, 0.5, 7.5, true), put(Beasts.STEAMER, 3, 7.5, true), put(Beasts.KILN_OX, 6.5, 7.5, true), put(Beasts.GARGOYLE, 10.5, 7.5, true));
        Steamer boils = put(Beasts.STEAMER, 3, 3.5, true);
        game.waitTicks(30);
        server.runOnServer(s -> {
            hot.forEach(Crazing::heat);
            crazed.forEach(Crazing::heat);
            for (Mob m : crazed) check(Crazing.douse(m), "water did not craze " + m);
        });
        game.waitTicks(10);
        check(ask(s -> Crazing.hot(boils) && hot.stream().allMatch(Crazing::hot) && crazed.stream().allMatch(Crazing::crazed)), "they are not hot and crazed");
        // The player's own game has been told.
        check(game.computeOnClient(mc -> {
            int seen = 0;
            for (var e : mc.level.entitiesForRendering()) if (e instanceof Mob m && Crazing.crazed(m)) seen++;
            return seen;
        }) == crazed.size(), "the player's game does not know who is crazed");
        look(6, 3.4, 14.5, 6, 0.4, 5);
        shot("baked-hot-and-crazed");
        look(2.6, 1.5, 10.6, 1.6, 0.5, 7.5);
        shot("baked-crazed-hound-steamer");
        look(9, 2.0, 11.4, 8.4, 0.8, 7.5);
        shot("baked-crazed-ox-gargoyle");
        run("time set 18000");
        game.waitTicks(20);
        look(6, 3.4, 14.5, 6, 0.4, 5);
        shot("baked-hot-and-crazed-night");
        run("time set 6000");
        server.runOnServer(s -> {
            for (Mob m : s.overworld().getEntitiesOfClass(Mob.class, new net.minecraft.world.phys.AABB(at).inflate(40), m -> m instanceof Beast)) m.discard();
        });

        // A bottle of water, thrown by hand at a crackhound that stands in a fire.
        run("gamemode survival @a");
        run("effect give @a resistance 3600 3 true");
        run("effect give @a regeneration 3600 3 true");
        set(8, 0, -8, "minecraft:fire");
        set(8, -1, -8, "minecraft:netherrack");
        Crackhound burning = put(Beasts.CRACKHOUND, 8.5, -7.5, true);
        server.runOnServer(s -> burning.setNoAi(false));
        until(100, s -> Crazing.hot(burning), "for a crackhound in a fire to be hot");
        float whole = ask(s -> burning.getHealth());
        stand(8.5, 0, -3, 8.5, 1.6, -7.5);
        shot("baked-hound-in-fire");
        check(ask(s -> burning.getHealth()) == whole, "fire harmed a crackhound");
        server.runOnServer(s -> me(s).getInventory().setItem(0, PotionContents.createItemStack(Items.SPLASH_POTION, Potions.WATER)));
        game.runOnClient(mc -> mc.player.getInventory().setSelectedSlot(0));
        game.waitTicks(5);
        game.getInput().pressKey(o -> o.keyUse);
        until(60, s -> Crazing.crazed(burning), "for the bottle to craze the crackhound");
        game.waitTicks(6);
        shot("baked-hound-doused");
        server.runOnServer(s -> burning.discard());
        set(8, 0, -8, "air");

        // A pack.
        List<Crackhound> pack = List.of(put(Beasts.CRACKHOUND, 2.5, -12.5, false), put(Beasts.CRACKHOUND, 4.5, -13.5, false), put(Beasts.CRACKHOUND, 6.5, -12.5, false));
        stand(4.5, 0, -2, 4.5, 0.6, -12.5);
        until(200, s -> pack.stream().allMatch(h -> h.getTarget() == me(s)), "for the pack to go for the player");
        game.waitTicks(14);
        shot("baked-pack");
        until(200, s -> me(s).getLastDamageSource() != null && pack.contains(me(s).getLastDamageSource().getEntity()), "for a crackhound to bite");
        server.runOnServer(s -> pack.forEach(Mob::discard));

        // A steamer, from as far as the place is long.
        Steamer steamer = put(Beasts.STEAMER, 24.5, -4.5, true);
        stand(10.5, 0, -4.5, 24.5, 0.6, -4.5);
        until(300, s -> !s.overworld().getEntitiesOfClass(Steam.class, new net.minecraft.world.phys.AABB(at).inflate(40)).isEmpty(), "for the steamer to spit");
        game.waitTicks(7);
        shot("baked-steam");
        until(400, s -> me(s).getLastDamageSource() != null && me(s).getLastDamageSource().getDirectEntity() instanceof Steam, "for steam to reach the player");
        check(ask(s -> me(s).distanceTo(steamer)) > 10, "the steamer came close");
        server.runOnServer(s -> steamer.discard());

        // A gargoyle.
        Gargoyle bird = put(Beasts.GARGOYLE, 20.5, -12.5, false);
        stand(12.5, 0, -4.5, 20.5, 1, -12.5);
        until(400, s -> bird.getY() > at.getY() + 4.5, "for the gargoyle to rise");
        double[] b = ask(s -> new double[] {bird.getX() - at.getX(), bird.getY() - at.getY(), bird.getZ() - at.getZ()});
        stand(12.5, 0, -4.5, b[0], b[1] + 0.5, b[2]);
        shot("baked-gargoyle-over");
        until(600, s -> me(s).getLastDamageSource() != null && me(s).getLastDamageSource().getEntity() == bird, "for the gargoyle to strike");
        double[] c = ask(s -> new double[] {bird.getX() - at.getX(), bird.getY() - at.getY(), bird.getZ() - at.getZ()});
        stand(12.5, 0, -4.5, c[0], c[1] + 0.5, c[2]);
        shot("baked-gargoyle-struck");
        server.runOnServer(s -> bird.discard());

        // An ox goes where it is told, and has no eyes for the player.
        KilnOx ox = put(Beasts.KILN_OX, 2.5, 6.5, false);
        BlockPos to = at.offset(20, 0, 6);
        server.runOnServer(s -> ox.walkTo(to));
        stand(11, 0, 9.5, 8, 0.8, 6.5);
        until(600, s -> ox.getX() > at.getX() + 7, "for the ox to walk");
        shot("baked-ox-walks");
        until(900, s -> ox.arrived(), "for the ox to arrive");
        check(ask(s -> ox.getTarget()) == null, "the ox went for the player");
        server.runOnServer(s -> ox.discard());

        // A sherdling comes, is struck down, lies, and is doused.
        Sherdling sherd = put(Beasts.SHERDLING, 4.5, -10.5, false);
        stand(4.5, 0, -3, 4.5, 1, -10.5);
        until(200, s -> sherd.getTarget() == me(s), "for the sherdling to come");
        game.waitTicks(10);
        shot("baked-sherdling-comes");
        server.runOnServer(s -> sherd.hurtServer(s.overworld(), s.overworld().damageSources().playerAttack(me(s)), 1000));
        game.waitTicks(10);
        check(ask(s -> sherd.heap() && sherd.isAlive()), "the sherdling is not a heap");
        double[] h = ask(s -> new double[] {sherd.getX() - at.getX(), sherd.getZ() - at.getZ()});
        stand(h[0], 0, h[1] + 2.5, h[0], 0.2, h[1]);
        shot("baked-sherdling-down");
        server.runOnServer(s -> me(s).getInventory().setItem(0, PotionContents.createItemStack(Items.SPLASH_POTION, Potions.WATER)));
        game.waitTicks(5);
        game.getInput().pressKey(o -> o.keyUse);
        until(60, s -> !sherd.isAlive(), "for the bottle to take the heap in");
        game.waitTicks(25);
        shot("baked-sherdling-gone");
        run("effect clear @a");

        below();
    }

    /** The Kilnlands as they are, and what comes to live there by itself. */
    private void below() {
        BlockPos spot = ask(s -> {
            ServerLevel under = s.getLevel(UnderContent.UNDERCLAY);
            Lands lands = ((UnderGenerator) under.getChunkSource().getGenerator()).lands();
            double back = Math.atan2(-lands.kilnZ, -lands.kilnX);
            for (int far = 500; far < 1200; far += 60) {
                for (double turn = -0.6; turn <= 0.6; turn += 0.15) {
                    int x = lands.kilnX + (int) (Math.cos(back + turn) * far), z = lands.kilnZ + (int) (Math.sin(back + turn) * far);
                    boolean good = true;
                    for (int dx = -80; dx <= 80 && good; dx += 16) for (int dz = -80; dz <= 80 && good; dz += 16) good = lands.land(x + dx, z + dz) == Lands.Land.KILNLANDS;
                    if (good) return new BlockPos(x, lands.height(x, z) + 1, z);
                }
            }
            return null;
        });
        check(spot != null, "no Kilnlands");
        run("gamemode creative @a");
        run("execute in clayfolk:underclay run tp @a %d %d %d 0 20", spot.getX(), spot.getY() + 6, spot.getZ());
        game.runOnClient(mc -> mc.player.getAbilities().flying = true);
        game.waitTicks(60);
        world.getConnection().waitForChunksRender();
        check(ask(s -> Beasts.wild(me(s).level(), me(s).getBoundingBox().inflate(Beasts.FAR)) == 0), "there are beasts though mobs are not to spawn");
        run("gamerule spawn_mobs true");
        until(2400, s -> Beasts.wild(me(s).level(), me(s).getBoundingBox().inflate(Beasts.FAR)) > 0, "for the Kilnlands to bring forth a beast");
        game.waitTicks(600);
        run("gamerule spawn_mobs false");
        // The animals of the caves are born under the same land. They are not of the dry land, and are counted apart.
        List<Mob> born = ask(s -> me(s).level().getEntitiesOfClass(Mob.class, me(s).getBoundingBox().inflate(Beasts.FAR), m -> m instanceof Beast b && !b.grotto()));
        List<Mob> under = ask(s -> me(s).level().getEntitiesOfClass(Mob.class, me(s).getBoundingBox().inflate(Beasts.FAR), m -> m instanceof Beast b && b.grotto()));
        List<Integer> deep = ask(s -> {
            Lands lands = ((UnderGenerator) s.getLevel(UnderContent.UNDERCLAY).getChunkSource().getGenerator()).lands();
            return under.stream().map(m -> lands.height(m.getBlockX(), m.getBlockZ()) - m.getBlockY()).toList();
        });
        dev.clayfolk.Clayfolk.LOG.info("Baked client test: {} born in the Kilnlands: {}; {} in the caves under them: {}, this many blocks under the land: {}", born.size(), born.stream().map(m -> m.getType().toShortString()).toList(),
                under.size(), under.stream().map(m -> m.getType().toShortString()).toList(), deep);
        check(deep.stream().allMatch(d -> d > 0), "an animal of the caves is on the dry land: " + deep);
        check(!born.isEmpty() && born.size() <= Beasts.DRY_MOST - 1 + 4, born.size() + " beasts were born");
        check(born.stream().allMatch(m -> Beasts.BAKED.contains(m.getType())), "something soft was born in the Kilnlands");
        run("gamemode spectator @a");
        Mob first = born.get(0);
        for (int turn = 0; turn < 2; turn++) {
            double[] p = ask(s -> new double[] {first.getX(), first.getY(), first.getZ()});
            run(String.format(Locale.ROOT, "execute in clayfolk:underclay run tp @a %.2f %.2f %.2f facing %.2f %.2f %.2f", p[0] + (turn == 0 ? 5 : -10), p[1] + (turn == 0 ? 2.5 : 7), p[2] + (turn == 0 ? 5 : 9), p[0], p[1] - 1.2, p[2]));
            game.waitTicks(40);
            world.getConnection().waitForChunksRender();
            shot("baked-wild-" + (turn + 1));
        }
        run(String.format(Locale.ROOT, "execute in clayfolk:underclay run tp @a %d %d %d", spot.getX() + 400, spot.getY() + 30, spot.getZ()));
        game.waitTicks(100);
        check(ask(s -> born.stream().noneMatch(m -> m.isAlive() && !m.isRemoved())), "wild beasts stay when everyone has gone");
    }
}

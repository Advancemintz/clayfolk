package dev.clayfolk.under;

import dev.clayfolk.legion.Legionary;
import dev.clayfolk.under.boss.Bosses;
import dev.clayfolk.under.boss.GlazeRun;
import dev.clayfolk.under.boss.KilnKing;
import dev.clayfolk.under.boss.VentBlock;
import java.util.List;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The Kiln King in a hall as his own is to be: forty-one across, eight vents in a ring twelve from the middle. He is
 * looked at baked, cracking, crazed and overbaked, by day and in the dark. Then a fight: a bottle of water thrown by
 * hand and a bucket poured out put vents out, a lit vent burns the player, he calls the Legion, he stamps, glaze runs
 * from him, he strikes the player, and when he breaks his fire goes out and he leaves his crown, which is put on.
 */
public final class KilnKingClientTest extends UnderPlay {
    private static final int RING = 12, HALL = 19;
    private final BlockPos[] vents = new BlockPos[8];

    private KilnKing put(double x, double z) {
        return ask(s -> {
            KilnKing m = Bosses.KILN_KING.create(s.overworld(), EntitySpawnReason.COMMAND);
            m.snapTo(at.getX() + x, at.getY(), at.getZ() + z, 0, 0);
            m.yHeadRot = m.yBodyRot = 0;
            m.setHomeTo(at, HALL);
            m.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
            s.overworld().addFreshEntity(m);
            return m;
        });
    }

    private void out(int... which) {
        server.runOnServer(s -> {
            for (int i : which) VentBlock.putOut(s.overworld(), vents[i]);
        });
    }

    private int burning() {
        return ask(s -> {
            int n = 0;
            for (BlockPos v : vents) if (VentBlock.lit(s.overworld().getBlockState(v))) n++;
            return n;
        });
    }

    @Override
    void play() {
        // The hall: a floor of dark brick with a wall round it, open above so that it can be looked into.
        fill(-20, 0, -20, 20, 14, 20, "air");
        fill(-20, -1, -20, 20, -1, 20, "minecraft:deepslate_tiles");
        for (int[] w : new int[][] {{-21, -21, 21, -21}, {-21, 21, 21, 21}, {-21, -21, -21, 21}, {21, -21, 21, 21}}) fill(w[0], -1, w[1], w[2], 5, w[3], "clayfolk:baked_umber");
        for (int i = 0; i < 8; i++) {
            double turn = Math.PI * 2 * i / 8;
            vents[i] = at.offset((int) Math.round(Math.cos(turn) * RING), -1, (int) Math.round(Math.sin(turn) * RING));
            run("setblock %d %d %d clayfolk:floor_vent", vents[i].getX(), vents[i].getY(), vents[i].getZ());
        }
        run("gamemode spectator @a");
        var called = KilnKing.calls();
        var then = KilnKing.broken();
        KilnKing.calls(null);
        ServerPlayer[] who = {null};
        int[] told = {0};
        KilnKing.broken((k, by) -> {
            told[0]++;
            who[0] = by;
        });

        // Baked. He has found his vents and lit them all. The player looks on from outside his hall.
        KilnKing king = put(0.5, 0.5);
        look(0.5, 30, 0.5, 0.5, 0, 0.4);
        until(100, s -> king.vents().size() == 8 && king.burning() == 8, "for him to find his eight vents and light them");
        check(ask(s -> king.part() == KilnKing.BAKED && king.enough() == 6 && king.cracks() == 0), "he is not baked, or reckons wrongly");
        look(0.5, 9, 19, 0.5, 2, 0.5);
        shot("king-hall");
        look(0.5, 4.2, 8.5, 0.5, 3.4, 0.5);
        shot("king-baked");
        look(-5, 5, -6, 0.5, 3, 0.5);
        shot("king-baked-behind");
        // A vent that burns and one that is out, side by side.
        set(11, -1, 2, "clayfolk:floor_vent");
        look(11.5, 2.2, 4.5, 11.5, 0, 1);
        shot("vent-lit-and-out");
        set(11, -1, 2, "minecraft:deepslate_tiles");
        run("time set 18000");
        game.waitTicks(20);
        look(0.5, 9, 19, 0.5, 2, 0.5);
        shot("king-hall-night");
        look(0.5, 4.2, 8.5, 0.5, 3.4, 0.5);
        shot("king-baked-night");
        run("time set 6000");

        // His cracks spread as vents go out. He lights them again, so they are kept out here.
        server.runOnServer(s -> king.lightsIn = 100000);
        out(0, 1);
        until(40, s -> king.cracks() == 1, "for the first cracks");
        game.waitTicks(10);
        shot("king-cracks-1");
        out(2, 3, 4);
        server.runOnServer(s -> king.lightsIn = 100000);
        until(40, s -> king.cracks() == 3, "for his cracks to spread");
        check(ask(s -> king.part()) == KilnKing.BAKED, "with five of eight out he is no longer baked");
        game.waitTicks(10);
        shot("king-cracks-3");
        // One more, and he is crazed.
        out(5);
        until(40, s -> king.part() == KilnKing.CRAZED, "for him to craze with six of eight out");
        game.waitTicks(15);
        shot("king-crazed");
        run("time set 18000");
        game.waitTicks(20);
        shot("king-crazed-night");
        run("time set 6000");

        // The fight. The player is in his hall now.
        run("gamemode survival @a");
        run("effect give @a resistance 3600 3 true");
        run("effect give @a regeneration 3600 4 true");
        run("clear @a");
        server.runOnServer(s -> {
            king.stampsIn = 100000;
            king.callsIn = 100000;
        });
        // A bottle of water, thrown by hand at a vent that burns.
        server.runOnServer(s -> me(s).getInventory().setItem(0, PotionContents.createItemStack(Items.SPLASH_POTION, Potions.WATER)));
        game.runOnClient(mc -> mc.player.getInventory().setSelectedSlot(0));
        BlockPos v6 = vents[6].subtract(at), v7 = vents[7].subtract(at);
        stand(v6.getX() + 0.5, 0, v6.getZ() + 4.5, v6.getX() + 0.5, 0.4, v6.getZ() + 0.5);
        check(ask(s -> VentBlock.lit(s.overworld().getBlockState(vents[6]))), "the seventh vent does not burn");
        game.takeScreenshot("vent-before-the-bottle");
        game.getInput().pressKey(o -> o.keyUse);
        until(60, s -> !VentBlock.lit(s.overworld().getBlockState(vents[6])), "for the bottle to put a vent out");
        game.waitTicks(6);
        game.takeScreenshot("vent-put-out-by-a-bottle");
        check(ask(s -> king.getTarget() == me(s)), "he is not after the player in his hall");
        // A lit vent burns whoever stands on it.
        stand(v7.getX() + 0.5, 0, v7.getZ() + 0.5, v7.getX() + 0.5, 1, v7.getZ() - 3);
        until(60, s -> me(s).getRemainingFireTicks() > 0 && me(s).getLastDamageSource() != null, "for a lit vent to burn the player");
        // A bucket of water poured out on it by hand puts it out.
        server.runOnServer(s -> me(s).getInventory().setItem(0, new ItemStack(Items.WATER_BUCKET)));
        stand(v7.getX() + 0.5, 0, v7.getZ() + 2.5, v7.getX() + 0.5, 0.2, v7.getZ() + 0.5);
        game.getInput().pressKey(o -> o.keyUse);
        until(60, s -> !VentBlock.lit(s.overworld().getBlockState(vents[7])), "for the bucket to put a vent out");
        game.waitTicks(10);
        game.takeScreenshot("vent-under-water");
        check(ask(s -> VentBlock.wet(s.overworld(), vents[7]) && !VentBlock.light(s.overworld(), vents[7])), "a vent under water was lit");
        check(burning() == 0, burning() + " vents burn though all eight were put out");

        // He calls the Legion out of the walls.
        KilnKing.calls((l, where) -> Legionary.make(l, Vec3.atBottomCenterOf(where), 0, 0, null, false, false));
        server.runOnServer(s -> king.callsIn = 2);
        stand(0.5, 0, 9, 0.5, 3, 0.5);
        until(60, s -> king.called(s.overworld()) == KilnKing.CALLED, "for him to call two of the Legion");
        List<Mob> legion = ask(s -> s.overworld().getEntitiesOfClass(Mob.class, new AABB(at).inflate(30), m -> m.entityTags().contains(KilnKing.CALLED_TAG)));
        check(legion.stream().allMatch(m -> m instanceof Legionary && Math.sqrt(m.distanceToSqr(Vec3.atBottomCenterOf(at))) > HALL - 4), "what he called is " + legion);
        double[] l0 = ask(s -> new double[] {legion.get(0).getX() - at.getX(), legion.get(0).getZ() - at.getZ()});
        run("gamemode spectator @a");
        look(l0[0] * 0.6, 3.5, l0[1] * 0.6, l0[0], 1, l0[1]);
        shot("king-calls");
        // The Legion would have the player down before the rest is seen. This is about the King.
        KilnKing.calls(null);
        server.runOnServer(s -> legion.forEach(Mob::discard));
        run("gamemode survival @a");

        // He lifts his arms, and a second later the floor shakes.
        stand(0.5, 0, 6, 0.5, 3.4, 0.5);
        server.runOnServer(s -> king.stampsIn = 2);
        until(40, s -> king.lifting(), "for him to lift his arms");
        game.waitTicks(9);
        game.takeScreenshot("king-lifts");
        until(40, s -> !king.lifting() && me(s).getLastDamageSource() != null && me(s).getLastDamageSource().getEntity() == king, "for his stamp to harm the player");
        game.waitTicks(4);
        game.takeScreenshot("king-stamped");
        server.runOnServer(s -> king.stampsIn = 100000);

        // Overbaked: every vent that no water stands on burns again, he slumps, and glaze runs from him.
        server.runOnServer(s -> {
            king.damageCooldownTime = 0;
            king.hurtServer(s.overworld(), s.overworld().damageSources().playerAttack(me(s)), 225);
            king.lightsIn = 100000;
        });
        check(ask(s -> king.part()) == KilnKing.OVERBAKED, "with " + ask(s -> king.getHealth()) + " left he is in part " + ask(s -> king.part()));
        check(burning() == 7, burning() + " vents burn in the hall of an overbaked King, where one is under water");
        stand(3.5, 0, 11, 0.5, 3, 0.5);
        game.waitTicks(40);
        game.takeScreenshot("king-overbaked");
        server.runOnServer(s -> king.runsIn = 2);
        until(60, s -> s.overworld().getEntitiesOfClass(GlazeRun.class, new AABB(at).inflate(30)).size() >= 5, "for a row of glaze to run at the player");
        // It reaches the player, harms and slows.
        until(80, s -> me(s).getLastDamageSource() != null && me(s).getLastDamageSource().is(net.minecraft.world.damagesource.DamageTypes.HOT_FLOOR) && me(s).hasEffect(net.minecraft.world.effect.MobEffects.SLOWNESS), "for glaze to harm and slow the player");
        game.takeScreenshot("king-glaze-at-the-player");
        run("gamemode spectator @a");
        look(10, 9, 10, 1.5, 0, 5);
        shot("king-glaze-runs");
        look(0.5, 4.2, 8.5, 0.5, 3.0, 0.5);
        shot("king-overbaked-near");
        run("time set 18000");
        game.waitTicks(20);
        shot("king-overbaked-night");
        look(0.5, 9, 19, 0.5, 2, 0.5);
        shot("king-hall-overbaked-night");
        run("time set 6000");
        // The floor is as it was: glaze is no block.
        check(ask(s -> BlockPos.betweenClosedStream(at.offset(-20, -1, -20), at.offset(20, -1, 20)).allMatch(p -> s.overworld().getBlockState(p).is(net.minecraft.world.level.block.Blocks.DEEPSLATE_TILES) || s.overworld().getBlockState(p).getBlock() instanceof VentBlock)),
                "the floor of the hall was changed");

        // He comes for the player and strikes, slower than before.
        run("gamemode survival @a");
        stand(0.5, 0, 9, 0.5, 3, 0.5);
        var last = ask(s -> me(s).getLastDamageSource());
        server.runOnServer(s -> king.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.25));
        until(400, s -> me(s).getLastDamageSource() != last && me(s).getLastDamageSource().getDirectEntity() == king, "for him to come and strike the player");
        game.takeScreenshot("king-strikes");

        // The blow that breaks him. His fire goes out, and he leaves his crown.
        server.runOnServer(s -> {
            king.damageCooldownTime = 0;
            king.hurtServer(s.overworld(), s.overworld().damageSources().playerAttack(me(s)), 1000);
        });
        game.waitTicks(30);
        check(!ask(s -> king.isAlive()), "he did not break");
        check(told[0] == 1 && ask(s -> who[0] == me(s)), "when he broke, what follows was called " + told[0] + " times");
        check(burning() == 0, burning() + " vents burn though he is broken");
        check(ask(s -> s.overworld().getEntitiesOfClass(GlazeRun.class, new AABB(at).inflate(30)).isEmpty()), "glaze lies in the hall though he is broken");
        List<ItemEntity> crown = ask(s -> s.overworld().getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(30), e -> e.getItem().is(Bosses.KILN_CROWN)));
        check(crown.size() == 1, "he left " + crown.size() + " crowns");
        double[] c = ask(s -> new double[] {crown.get(0).getX() - at.getX(), crown.get(0).getZ() - at.getZ()});
        run("effect clear @a");
        run("gamemode spectator @a");
        look(c[0] + 0.3, 1.2, c[1] + 2.2, c[0], 0.2, c[1]);
        shot("king-crown-lies");
        look(0.5, 9, 19, 0.5, 2, 0.5);
        shot("king-hall-after");

        // The crown is picked up and put on, and a stand beside the player wears one too.
        run("gamemode survival @a");
        stand(c[0], 0, c[1], c[0], 1, c[1] + 4);
        until(60, s -> me(s).getInventory().countItem(Bosses.KILN_CROWN) == 1, "for the crown to be picked up");
        game.getInput().pressKey(o -> o.keyInventory);
        game.waitTicks(10);
        game.takeScreenshot("crown-in-hand");
        game.getInput().pressKey(o -> o.keyInventory);
        game.waitTicks(5);
        server.runOnServer(s -> {
            me(s).getInventory().clearContent();
            me(s).setItemSlot(EquipmentSlot.HEAD, new ItemStack(Bosses.KILN_CROWN));
            ArmorStand stand = new ArmorStand(s.overworld(), at.getX() + 3.5, at.getY(), at.getZ() + 10.5);
            stand.setYRot(180);
            stand.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Bosses.KILN_CROWN));
            s.overworld().addFreshEntity(stand);
        });
        stand(2.0, 0, 10.5, 2.0, 1.6, 6);
        check(ask(s -> me(s).getArmorValue()) == Bosses.CROWN_GUARDS, "the crown guards " + ask(s -> me(s).getArmorValue()));
        game.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
        game.waitTicks(10);
        shot("crown-worn");
        game.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
        run("gamemode spectator @a");
        look(3.5, 2.4, 8.6, 3.5, 1.7, 10.5);
        shot("crown-on-a-stand");
        KilnKing.calls(called);
        KilnKing.broken(then);
        run("gamemode creative @a");
    }
}

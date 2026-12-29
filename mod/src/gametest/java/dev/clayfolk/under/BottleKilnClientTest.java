package dev.clayfolk.under;

import dev.clayfolk.legion.Legionary;
import dev.clayfolk.under.boss.Bosses;
import dev.clayfolk.under.boss.BottleKiln;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.phys.AABB;

/**
 * The Bottle Kiln to be looked at, alight and out, by day and by night. Then a fight: it comes for the player and
 * spits Legion, a bottle of water thrown by hand puts its fire out, blows bring it down, and it leaves the ember cone.
 */
public final class BottleKilnClientTest extends UnderPlay {
    private BottleKiln put(double x, double z, boolean still) {
        return ask(s -> {
            BottleKiln m = Bosses.BOTTLE_KILN.create(s.overworld(), EntitySpawnReason.COMMAND);
            m.snapTo(at.getX() + x, at.getY(), at.getZ() + z, 0, 0);
            m.yHeadRot = m.yBodyRot = 0;
            if (still) m.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
            s.overworld().addFreshEntity(m);
            return m;
        });
    }

    @Override
    void play() {
        fill(-8, 0, -14, 24, 14, 12, "air");
        fill(-8, -1, -14, 24, -1, 12, "minecraft:smooth_stone");
        run("gamemode spectator @a");
        var before = BottleKiln.spits();
        BottleKiln.spits(null);
        BottleKiln lit = put(4.5, -2.5, true), out = put(10.5, -2.5, true);
        game.waitTicks(20);
        server.runOnServer(s -> {
            out.doused(s.overworld());
            out.outFor = 100000;
        });
        game.waitTicks(40);
        check(ask(s -> lit.lit() && !out.lit()), "one does not burn and one is not out");
        look(7.5, 3.2, 7, 7.5, 1.8, -2.5);
        shot("kiln-lit-and-out");
        look(6.5, 2.2, 1.5, 4.5, 2, -2.5);
        shot("kiln-lit");
        look(1.5, 3.5, -6, 4.5, 1.8, -2.5);
        shot("kiln-behind");
        run("time set 18000");
        game.waitTicks(20);
        look(7.5, 3.2, 7, 7.5, 1.8, -2.5);
        shot("kiln-night");
        run("time set 6000");
        check(ask(s -> lit.spat(s.overworld())) == 0, "it spat though nobody said what");
        server.runOnServer(s -> {
            lit.discard();
            out.discard();
        });

        // The fight. What it spits are the Legion's own.
        run("gamemode survival @a");
        run("effect give @a resistance 3600 3 true");
        run("effect give @a regeneration 3600 4 true");
        run("effect give @a fire_resistance 3600 0 true");
        BottleKiln kiln = put(8.5, -9.5, false);
        double[] k0;
        BottleKiln.spits(l -> Legionary.make(l, kiln.position(), 0, 0, null, false, false));
        server.runOnServer(s -> kiln.spitsIn = 60);
        stand(8.5, 0, 4, 8.5, 2, -9.5);
        until(200, s -> kiln.getTarget() == me(s), "for the kiln to come for the player");
        until(200, s -> kiln.spat((ServerLevel) kiln.level()) > 0, "for it to spit");
        game.waitTicks(6);
        game.takeScreenshot("kiln-spits");
        List<Mob> legion = ask(s -> s.overworld().getEntitiesOfClass(Mob.class, new AABB(at).inflate(40), m -> m.entityTags().contains(BottleKiln.SPAT)));
        check(legion.size() == 1 && legion.get(0) instanceof Legionary, "what it spat is " + legion);
        // The Legion would drive the player off before the kiln is there. This is about the kiln.
        BottleKiln.spits(null);
        server.runOnServer(s -> legion.forEach(Mob::discard));
        k0 = ask(s -> new double[] {kiln.getX() - at.getX(), kiln.getZ() - at.getZ()});
        stand(k0[0], 0, k0[1] + 6, k0[0], 2, k0[1]);
        until(400, s -> me(s).getLastDamageSource() != null && me(s).getLastDamageSource().getEntity() == kiln, "for it to trample the player");
        // While it burns, a blow does nothing.
        float whole = ask(s -> kiln.getHealth());
        server.runOnServer(s -> kiln.hurtServer(s.overworld(), s.overworld().damageSources().playerAttack(me(s)), 20));
        check(ask(s -> kiln.getHealth()) == whole, "a blow harmed it while it burned");
        // A bottle of water, thrown by hand.
        server.runOnServer(s -> {
            kiln.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
            kiln.getNavigation().stop();
            me(s).getInventory().setItem(0, PotionContents.createItemStack(Items.SPLASH_POTION, Potions.WATER));
        });
        game.runOnClient(mc -> mc.player.getInventory().setSelectedSlot(0));
        double[] k = ask(s -> new double[] {kiln.getX() - at.getX(), kiln.getZ() - at.getZ()});
        stand(k[0], 0, k[1] + 5, k[0], 1.5, k[1]);
        game.getInput().pressKey(o -> o.keyUse);
        until(60, s -> !kiln.lit(), "for the bottle to put its fire out");
        game.waitTicks(8);
        game.takeScreenshot("kiln-put-out");
        server.runOnServer(s -> kiln.hurtServer(s.overworld(), s.overworld().damageSources().playerAttack(me(s)), 20));
        check(ask(s -> kiln.getHealth()) < whole, "a blow did not harm it with its fire out");
        game.waitTicks(30);
        game.takeScreenshot("kiln-out-and-struck");

        // It lights itself again.
        server.runOnServer(s -> kiln.outFor = 5);
        until(60, s -> kiln.lit(), "for it to light itself");
        game.waitTicks(20);
        shot("kiln-alight-again");
        // Out once more, and down.
        server.runOnServer(s -> {
            kiln.doused(s.overworld());
            kiln.hurtServer(s.overworld(), s.overworld().damageSources().playerAttack(me(s)), 1000);
        });
        game.waitTicks(30);
        check(!ask(s -> kiln.isAlive()), "it did not fall");
        check(ask(s -> s.overworld().getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(40), e -> e.getItem().is(Cones.EMBER)).size()) == 1, "it did not leave one ember cone");
        game.takeScreenshot("kiln-cone");
        BottleKiln.spits(before);
        run("effect clear @a");
    }
}

package dev.clayfolk.under;

import dev.clayfolk.under.boss.Bosses;
import dev.clayfolk.under.boss.Empress;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * The Empress of Kaolin as a player meets her. She steps apart, and she and a likeness are looked at from near: the blade is
 * in her right hand and in its left. A real blow from the player counts. Then the three bouts, with the bar that names them, her
 * kneeling between them, and both ends: one who yields, and one whose court was harmed and who falls and leaves the white cone.
 */
public final class EmpressClientTest extends UnderPlay {
    private Empress put(double x, double z) {
        return ask(s -> {
            Empress e = Bosses.EMPRESS.create(s.overworld(), EntitySpawnReason.COMMAND);
            e.snapTo(at.getX() + x, at.getY(), at.getZ() + z, 0, 0);
            s.overworld().addFreshEntity(e);
            return e;
        });
    }

    /** Stands this far in front of somebody and looks them in the face. */
    private void face(Mob who, double far, double up) {
        double[] p = ask(s -> new double[] {who.getX() - at.getX(), who.getY() - at.getY(), who.getZ() - at.getZ(), who.yBodyRot});
        double x = p[0] - Mth.sin((float) p[3] * Mth.DEG_TO_RAD) * far, z = p[2] + Mth.cos((float) p[3] * Mth.DEG_TO_RAD) * far;
        look(x, p[1] + up, z, p[0], p[1] + 1.15, p[2]);
    }

    /** A picture from above of her and her likenesses, held still for it. Then the player stands in the middle again and the duel goes on. */
    private void above(Empress e, String name) {
        server.runOnServer(s -> {
            e.setNoAi(true);
            e.likenesses().forEach(l -> l.setNoAi(true));
        });
        run("gamemode spectator @a");
        look(0.5, 10, 7.5, 0.5, 0, 0.5);
        game.takeScreenshot(name);
        run("gamemode survival @a");
        stand(0.5, 0, 0.5, 0.5, 1.62, -6);
        server.runOnServer(s -> {
            e.setNoAi(false);
            e.likenesses().forEach(l -> l.setNoAi(false));
            e.setTarget(me(s));
        });
    }

    private void fell(Empress e) {
        server.runOnServer(s -> {
            e.damageCooldownTime = 0;
            e.hurtServer(s.overworld(), s.overworld().damageSources().playerAttack(me(s)), 1000);
        });
    }

    @Override
    void play() {
        fill(-12, 0, -12, 12, 12, 12, "air");
        fill(-12, -1, -12, 12, -1, 12, "minecraft:polished_deepslate");
        fill(-12, 0, -12, 12, 3, -12, "minecraft:polished_blackstone_bricks");
        fill(-12, 0, 12, 12, 3, 12, "minecraft:polished_blackstone_bricks");
        fill(-12, 0, -12, -12, 3, 12, "minecraft:polished_blackstone_bricks");
        fill(12, 0, -12, 12, 3, 12, "minecraft:polished_blackstone_bricks");
        var before = Empress.yields();
        Empress.yields(null);
        run("gamemode survival @a");
        run("clear @a");
        // Nothing she does harms the one who plays this: the pictures are of her.
        run("effect give @a minecraft:resistance infinite 4 true");
        stand(0.5, 0, 0.5, 0.5, 1.62, -6);
        Empress e = put(0.5, -6.5);
        until(100, s -> e.likenesses().size() == 2, "for her to step apart");
        // They are held still to be looked at.
        List<Empress.Likeness> two = ask(s -> {
            e.setNoAi(true);
            e.likenesses().forEach(l -> l.setNoAi(true));
            return e.likenesses();
        });
        game.waitTicks(10);
        game.takeScreenshot("empress-steps-apart");
        run("gamemode spectator @a");
        look(0.5, 9, 0.6, 0.5, 0, 0.5);
        shot("empress-ring-from-above");
        face(e, 2.6, 1.7);
        shot("empress-herself");
        face(two.get(0), 2.6, 1.7);
        shot("empress-likeness");
        face(e, -2.6, 1.9);
        shot("empress-behind");
        face(e, 5.5, 2.4);
        shot("empress-and-her-hall");

        // A real blow from the player counts.
        run("gamemode survival @a");
        server.runOnServer(s -> me(s).getInventory().setItem(0, new ItemStack(Items.IRON_SWORD)));
        face(e, 2.0, 1.62);
        float had = ask(s -> e.getHealth());
        game.getInput().pressKey(o -> o.keyAttack);
        game.waitTicks(5);
        float has = ask(s -> e.getHealth());
        check(has < had && has > had - 7, "a blow with an iron sword left her " + has + " of " + had);
        game.takeScreenshot("empress-struck");
        // And a moment later she has stepped apart again, all her likenesses new.
        server.runOnServer(s -> {
            e.setNoAi(false);
            e.likenesses().forEach(l -> l.setNoAi(false));
        });
        until(100, s -> e.likenesses().size() == 2 && !e.likenesses().contains(two.get(0)) && !e.likenesses().contains(two.get(1)), "for her to step apart after a blow");
        game.waitTicks(30);
        game.takeScreenshot("empress-fights");
        // A blow to a likeness breaks it.
        server.runOnServer(s -> e.likenesses().get(0).hurtServer(s.overworld(), s.overworld().damageSources().playerAttack(me(s)), 1));
        game.waitTicks(3);
        game.takeScreenshot("empress-likeness-breaks");
        check(ask(s -> e.likenesses().size()) == 1 && ask(s -> e.getHealth()) == has, "a blow to a likeness counted, or did not break it");

        // The first bout ends: she kneels.
        fell(e);
        game.waitTicks(25);
        check(ask(s -> e.kneels() && e.isAlive() && e.likenesses().isEmpty()), "she does not kneel at the end of the first bout");
        face(e, 3.0, 1.62);
        game.takeScreenshot("empress-kneels");
        until(100, s -> e.bout() == 2 && e.likenesses().size() == 3, "for the second bout");
        above(e, "empress-second-bout");
        fell(e);
        until(200, s -> e.bout() == 3 && e.likenesses().size() == 4, "for the last bout");
        above(e, "empress-last-bout");

        // Her court was not harmed, and somebody has said what follows: she yields.
        List<ServerPlayer> told = new ArrayList<>();
        Empress.yields((she, with) -> told.add(with));
        fell(e);
        game.waitTicks(25);
        check(ask(s -> e.yielded() && e.kneels() && e.isAlive() && told.size() == 1 && told.get(0) == me(s)), "she did not yield to the one who struck her last");
        face(e, 3.0, 1.62);
        game.takeScreenshot("empress-yields");
        game.getInput().pressKey(o -> o.keyAttack);
        game.waitTicks(10);
        check(ask(s -> e.isAlive() && e.yielded()), "a blow harmed her after she yielded");
        Empress.yields(null);
        server.runOnServer(s -> e.discard());

        // Another, whose court was harmed: she falls, and leaves the white cone.
        stand(0.5, 0, 0.5, 0.5, 1.62, -6);
        Empress harmed = put(0.5, -5.5);
        server.runOnServer(s -> harmed.courtHarmed = true);
        until(100, s -> harmed.likenesses().size() == 2, "for the second to step apart");
        fell(harmed);
        until(200, s -> harmed.bout() == 2 && !harmed.kneels(), "for her second bout");
        fell(harmed);
        until(200, s -> harmed.bout() == 3 && !harmed.kneels(), "for her last bout");
        fell(harmed);
        game.waitTicks(40);
        check(ask(s -> !harmed.isAlive() && me(s).level().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, me(s).getBoundingBox().inflate(16), i -> i.getItem().is(Cones.WHITE)).size() == 1), "she did not fall and leave one white cone");
        // What she left lies where she fell.
        double[] cone = ask(s -> {
            var lies = me(s).level().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, me(s).getBoundingBox().inflate(16), i -> i.getItem().is(Cones.WHITE)).getFirst();
            return new double[] {lies.getX() - at.getX(), lies.getZ() - at.getZ()};
        });
        run("gamemode spectator @a");
        look(cone[0], 1.4, cone[1] + 2.2, cone[0], 0.2, cone[1]);
        game.takeScreenshot("empress-falls");
        Empress.yields(before);
    }
}

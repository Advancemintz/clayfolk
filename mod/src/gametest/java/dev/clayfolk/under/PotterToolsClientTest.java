package dev.clayfolk.under;

import dev.clayfolk.under.beast.Beasts;
import dev.clayfolk.under.boss.BottleKiln;
import dev.clayfolk.under.boss.Bosses;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * The Wire and the Sponge in a player's own hands. A blow with the Wire does twice to a hound of clay what it does to a pig.
 * The Sponge takes up a block of water, and squeezed out it crazes a hot crackhound, puts a fire out, and puts out the fire of
 * the Bottle Kiln.
 */
public final class PotterToolsClientTest extends UnderPlay {
    /** Somebody who stands still at a place, and looks at the player's side. */
    private <T extends Mob> T put(EntityType<T> type, double x, double z) {
        return ask(s -> {
            T mob = type.create(s.overworld(), EntitySpawnReason.COMMAND);
            mob.snapTo(at.getX() + x, at.getY(), at.getZ() + z, 180, 0);
            mob.setNoAi(true);
            mob.setPersistenceRequired();
            s.overworld().addFreshEntity(mob);
            return mob;
        });
    }

    private void hold(Item what) {
        server.runOnServer(s -> me(s).getInventory().setItem(0, new ItemStack(what)));
        game.waitTicks(5);
    }

    /** One blow by the player's own hand, with a full swing. Says what it took. */
    private float strike(Mob whom) {
        game.waitTicks(30);
        float had = ask(s -> whom.getHealth());
        game.getInput().pressKey(o -> o.keyAttack);
        game.waitTicks(5);
        return had - ask(s -> whom.getHealth());
    }

    private int holds() {
        return ask(s -> Tools.soaked(me(s).getMainHandItem()));
    }

    @Override
    void play() {
        fill(-14, 0, -6, 14, 10, 12, "air");
        fill(-14, -1, -6, 14, -1, 12, "minecraft:smooth_stone");
        run("gamemode survival @a");
        run("clear @a");
        run("effect give @a minecraft:resistance infinite 4 true");
        run("effect give @a minecraft:saturation infinite 0 true");

        // The Wire.
        Mob hound = put(Beasts.HOUND, 0.5, 2.8), pig = put(EntityTypes.PIG, 4.5, 2.8);
        hold(Tools.WIRE);
        stand(0.5, 0, 0.5, 0.5, 0.6, 2.8);
        game.takeScreenshot("wire-in-hand");
        float toClay = strike(hound);
        game.takeScreenshot("wire-strikes-clay");
        stand(4.5, 0, 0.5, 4.5, 0.5, 2.8);
        float toFlesh = strike(pig);
        check(Math.abs(toFlesh - 4) < 0.01f && Math.abs(toClay - 8) < 0.01f, "a blow with the Wire took " + toFlesh + " from a pig and " + toClay + " from a hound of clay");
        server.runOnServer(s -> {
            hound.discard();
            pig.discard();
        });

        // The Sponge takes up a block of water.
        set(-3, -1, 3, "minecraft:water");
        hold(Tools.SPONGE);
        stand(-2.5, 0, 1.2, -2.5, -0.1, 3.5);
        game.takeScreenshot("sponge-dry");
        check(holds() == 0, "a new Sponge is wet");
        game.getInput().pressKey(o -> o.keyUse);
        until(40, s -> me(s).level().getBlockState(at.offset(-3, -1, 3)).isAir(), "for the Sponge to take up the water");
        check(holds() == Tools.SQUEEZES, "from a block of water it holds " + holds());
        game.waitTicks(10);
        game.takeScreenshot("sponge-wet");

        // Squeezed out over a hot one, and over a fire beside it.
        Mob hot = put(Beasts.CRACKHOUND, 8.5, 3.2);
        set(10, -1, 3, "minecraft:netherrack");
        set(10, 0, 3, "minecraft:fire");
        server.runOnServer(s -> Crazing.heat(hot));
        stand(8.5, 0, 0.5, 8.9, 0.9, 3.2);
        check(ask(s -> Crazing.hot(hot)), "the crackhound is not hot");
        game.takeScreenshot("sponge-before-a-hot-one");
        game.getInput().pressKey(o -> o.keyUse);
        game.waitTicks(3);
        game.takeScreenshot("sponge-squeezed");
        until(20, s -> Crazing.crazed(hot), "for the hot one to craze");
        check(ask(s -> me(s).level().getBlockState(at.offset(10, 0, 3)).isAir()), "the fire beside it still burns");
        check(holds() == Tools.SQUEEZES - 1, "after one squeeze it holds " + holds());
        game.waitTicks(15);
        game.takeScreenshot("sponge-crazed-it");
        server.runOnServer(s -> hot.discard());

        // And over the Bottle Kiln, whose fire goes out.
        BottleKiln kiln = (BottleKiln) put(Bosses.BOTTLE_KILN, -9.5, 5.0);
        stand(-9.5, 0, 1.2, -9.5, 1.8, 5.0);
        check(ask(s -> kiln.lit()), "the kiln does not burn");
        game.takeScreenshot("sponge-before-the-kiln");
        game.getInput().pressKey(o -> o.keyUse);
        until(20, s -> !kiln.lit(), "for the kiln's fire to go out");
        game.waitTicks(10);
        game.takeScreenshot("sponge-put-the-kiln-out");
        check(holds() == Tools.SQUEEZES - 2, "after two squeezes it holds " + holds());
        server.runOnServer(s -> kiln.discard());
        run("effect clear @a");
        run("gamemode creative @a");
    }
}

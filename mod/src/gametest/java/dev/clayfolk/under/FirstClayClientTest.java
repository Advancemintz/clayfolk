package dev.clayfolk.under;

import net.minecraft.world.item.ItemStack;

/** First clay as it lies in a pool, by day and in the dark, and in the hand. A loop of kaolin gets its balls out. */
public final class FirstClayClientTest extends UnderPlay {
    @Override
    void play() {
        // A pool of it, four by four, set into a floor of baked umber, with the four clays behind it to tell it from.
        fill(-6, 0, -6, 12, 8, 10, "air");
        fill(-6, -1, -6, 12, -1, 10, "clayfolk:baked_umber");
        fill(0, -1, 0, 3, -1, 3, "clayfolk:first_clay");
        fill(5, 0, 2, 5, 1, 2, "clayfolk:first_clay");
        int x = -4;
        for (Clays.Clay c : Clays.ALL) set(x++, 0, 5, "clayfolk:" + c.name);
        run("gamemode spectator @a");
        look(2, 4.2, -3.5, 2, 0, 2);
        shot("first-clay-pool");
        look(3.2, 1.6, -0.6, 5.5, 1.0, 2.5);
        shot("first-clay-near");
        // A while later the lights have moved.
        game.waitTicks(40);
        shot("first-clay-near-later");
        run("time set 18000");
        game.waitTicks(20);
        look(2, 4.2, -3.5, 2, 0, 2);
        shot("first-clay-pool-at-night");
        run("time set 6000");

        // In the hand: the ball, the block, and the loop that digs it.
        run("gamemode survival @a");
        run("clear @a");
        server.runOnServer(s -> {
            me(s).getInventory().setItem(0, new ItemStack(Clays.KAOLIN.loop));
            me(s).getInventory().setItem(1, new ItemStack(Clays.FIRST.ball, 5));
            me(s).getInventory().setItem(2, new ItemStack(Clays.FIRST.raw, 3));
            me(s).getInventory().setItem(3, new ItemStack(Clays.KAOLIN.ball, 5));
        });
        game.waitTicks(5);
        game.getInput().pressKey(o -> o.keyInventory);
        game.waitTicks(10);
        game.takeScreenshot("first-clay-in-hand");
        game.getInput().pressKey(o -> o.keyInventory);
        game.waitTicks(5);

        // Dug with the loop of kaolin by the player's own hand.
        stand(5.5, 0, 0.3, 5.5, 0.5, 2.5);
        game.takeScreenshot("first-clay-before-the-loop");
        game.getInput().holdKey(o -> o.keyAttack);
        until(200, s -> s.overworld().getBlockState(at.offset(5, 0, 2)).isAir(), "for the loop to dig first clay");
        game.getInput().releaseKey(o -> o.keyAttack);
        // The balls lie where the block was: a step forward picks them up.
        stand(5.5, 0, 1.6, 5.5, 0.5, 4.5);
        until(100, s -> me(s).getInventory().countItem(Clays.FIRST.ball) == 9, "for four balls of first clay to be picked up");
        stand(5.5, 0, -0.8, 5.5, 1.2, 2.5);
        game.takeScreenshot("first-clay-dug");
        run("gamemode creative @a");
    }
}

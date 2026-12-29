package dev.clayfolk.under;

import dev.clayfolk.under.Clays.Clay;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;

/** Digs each clay as a player in survival does, by holding the key down, with the loop that is enough for it and with one that is not. */
public final class LoopClientTest extends UnderPlay {
    @Override
    void play() {
        fill(-3, 0, -6, 12, 6, 4, "air");
        fill(-2, -1, -5, 11, -1, 3, "minecraft:smooth_stone");
        // A post for each clay, with a block of it at the height of the eyes.
        for (Clay c : Clays.ALL) {
            set(c.tier * 3 - 3, 0, -2, "minecraft:smooth_stone");
            set(c.tier * 3 - 3, 1, -2, "clayfolk:" + c.name);
        }
        run("gamemode survival @a");
        run("clear @a");
        server.runOnServer(s -> {
            for (Clay c : Clays.ALL) me(s).getInventory().setItem(c.tier - 1, new ItemStack(c.loop));
        });

        // Grog with a loop of umber: four balls.
        hold(0);
        stand(3.5, 0, 0.3, 3.5, 1.5, -1.5);
        game.takeScreenshot("loop-in-hand");
        check(dig(Clays.GROG) == 4, "a loop of umber got no four balls out of grog");
        game.waitTicks(10);
        game.takeScreenshot("loop-dug-grog");

        // Ironclay with the same loop: the block goes, and nothing is left of it.
        stand(6.5, 0, 0.3, 6.5, 1.5, -1.5);
        check(dig(Clays.IRONCLAY) == 0, "a loop of umber got ironclay out in one piece");
        set(6, 1, -2, "clayfolk:ironclay");
        hold(1);
        check(dig(Clays.IRONCLAY) == 4, "a loop of grog got no four balls out of ironclay");
        // Kaolin with a loop of ironclay.
        hold(2);
        stand(9.5, 0, 0.3, 9.5, 1.5, -1.5);
        check(dig(Clays.KAOLIN) == 4, "a loop of ironclay got no four balls out of kaolin");
        // Umber with the best of them, seen from in front.
        hold(3);
        stand(0.5, 0, 0.8, 0.5, 1.5, -1.5);
        game.getInput().pressKey(o -> o.keyTogglePerspective);
        game.getInput().pressKey(o -> o.keyTogglePerspective);
        game.waitTicks(5);
        shot("loop-held");
        game.getInput().pressKey(o -> o.keyTogglePerspective);
        game.waitTicks(5);
        check(dig(Clays.UMBER) == 4, "a loop of kaolin got no four balls out of umber");
        check(ask(s -> me(s).getInventory().getItem(0).getDamageValue() == 2 && me(s).getInventory().getItem(1).getDamageValue() == 1), "digging did not wear the loops");
    }

    private void hold(int slot) {
        game.runOnClient(mc -> mc.player.getInventory().setSelectedSlot(slot));
        game.waitTicks(3);
    }

    /** Holds the key down until the block before the player is gone, and says how many balls of it lie there. */
    private int dig(Clay c) {
        BlockPos block = at.offset(c.tier * 3 - 3, 1, -2);
        check(ask(s -> s.overworld().getBlockState(block).is(c.raw)), "no block of " + c.name + " to dig");
        game.getInput().holdKey(o -> o.keyAttack);
        try {
            until(200, s -> s.overworld().getBlockState(block).isAir(), "for a block of " + c.name + " to break");
        } finally {
            game.getInput().releaseKey(o -> o.keyAttack);
        }
        game.waitTicks(5);
        return ask(s -> {
            int count = 0;
            for (ItemEntity e : s.overworld().getEntitiesOfClass(ItemEntity.class, new AABB(block).inflate(2.5))) {
                if (!e.getItem().is(c.ball)) continue;
                count += e.getItem().getCount();
                e.discard();
            }
            return count;
        });
    }
}

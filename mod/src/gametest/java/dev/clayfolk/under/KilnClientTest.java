package dev.clayfolk.under;

import dev.clayfolk.client.under.KilnScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.HopperBlockEntity;

/** Opens a kiln as a player, fills it by hand, watches a firing through, and looks at kilns that burn at night, with hoppers and beside a soft wall. */
public final class KilnClientTest extends UnderPlay {
    @Override
    void play() {
        fill(-6, 0, -8, 14, 8, 6, "air");
        fill(-5, -1, -7, 13, -1, 5, "minecraft:smooth_stone");
        set(0, 0, -2, "clayfolk:kiln[facing=south]");
        BlockPos kiln = at.offset(0, 0, -2);

        // By hand.
        run("gamemode survival @a");
        run("clear @a");
        server.runOnServer(s -> {
            me(s).getInventory().setItem(9, new ItemStack(Clays.UMBER.rawTile, 16));
            me(s).getInventory().setItem(10, new ItemStack(Items.COAL, 8));
            me(s).getInventory().setItem(11, new ItemStack(Clays.GROG.ball, 12));
        });
        stand(0.5, 0, 0.5, 0.5, 0.6, -1.5);
        shot("kiln-cold");
        game.getInput().pressKey(o -> o.keyUse);
        for (int i = 0; !game.computeOnClient(mc -> mc.gui.screen() instanceof KilnScreen); i++) {
            check(i < 40, "the kiln did not open");
            game.waitTicks(2);
        }
        game.waitTicks(5);
        game.takeScreenshot("kiln-open");
        // The pack's rows come after the kiln's three places. Shift and a click send each thing where it belongs.
        click(3);
        click(4);
        game.waitTicks(10);
        check(ask(s -> s.overworld().getBlockEntity(kiln) instanceof KilnEntity k && k.getItem(KilnEntity.IN).getCount() == 16 && k.getItem(KilnEntity.FUEL).getCount() == 7 && k.lit()), "a click did not fill and light the kiln");
        game.takeScreenshot("kiln-lit-screen");
        // Half of three minutes. A play test's clock cannot be hurried, so the kiln is told that the time has passed.
        pass(kiln, 1790);
        game.waitTicks(10);
        check(ask(s -> ((KilnEntity) s.overworld().getBlockEntity(kiln)).getItem(KilnEntity.OUT).isEmpty()), "done after half the time");
        game.takeScreenshot("kiln-half-screen");
        pass(kiln, 1780);
        until(200, s -> s.overworld().getBlockEntity(kiln) instanceof KilnEntity k && k.getItem(KilnEntity.OUT).getCount() == 16, "for the firing to end");
        game.waitTicks(10);
        game.takeScreenshot("kiln-done-screen");
        click(KilnEntity.OUT);
        game.waitTicks(5);
        check(ask(s -> me(s).getInventory().countItem(Clays.UMBER.tile) == 16), "the tiles did not come out by a click");
        game.setScreen(() -> null);
        game.waitTicks(5);

        // Burning, by day and by night, with a soft wall beside it and hoppers at another.
        run("gamemode creative @a");
        server.runOnServer(s -> {
            KilnEntity k = (KilnEntity) s.overworld().getBlockEntity(kiln);
            k.setItem(KilnEntity.IN, new ItemStack(Clays.GROG.ball, 12));
            k.setItem(KilnEntity.FUEL, new ItemStack(Items.COAL, 32));
        });
        for (int y = 0; y < 2; y++) for (int z = -3; z <= -1; z++) set(-1, y, z, "clayfolk:" + (z == -2 ? "kaolin" : "umber"));
        set(6, 1, -2, "clayfolk:kiln[facing=south]");
        set(6, 2, -2, "minecraft:hopper[facing=down]");
        set(6, 0, -2, "minecraft:hopper[facing=east]");
        set(7, 0, -2, "minecraft:chest[facing=south]");
        set(5, 1, -2, "minecraft:hopper[facing=east]");
        BlockPos fed = at.offset(6, 1, -2);
        server.runOnServer(s -> {
            ((HopperBlockEntity) s.overworld().getBlockEntity(fed.above())).setItem(0, new ItemStack(Clays.IRONCLAY.raw, 24));
            ((HopperBlockEntity) s.overworld().getBlockEntity(fed.west())).setItem(0, new ItemStack(Items.CHARCOAL, 16));
        });
        run("gamerule random_tick_speed 400");
        until(600, s -> s.overworld().getBlockState(kiln.west()).is(Clays.KAOLIN.baked), "for the soft block beside the lit kiln to bake");
        game.waitTicks(60);
        run("gamerule random_tick_speed 3");
        check(ask(s -> s.overworld().getBlockState(kiln.west().north()).is(Clays.UMBER.raw) && s.overworld().getBlockState(kiln.west().above()).is(Clays.KAOLIN.raw)), "a soft block baked that does not touch the kiln");
        run("gamemode spectator @a");
        look(3, 3.2, 4.5, 3, 1, -2);
        shot("kiln-burning");
        run("time set 18000");
        game.waitTicks(40);
        look(2.2, 2.2, 2.2, 0.5, 0.7, -2);
        shot("kiln-night");
        run("time set 6000");
        // The hoppers' kiln, a firing later: what went in above lies baked in the chest.
        until(600, s -> s.overworld().getBlockEntity(fed) instanceof KilnEntity k && k.getItem(KilnEntity.IN).getCount() == 24, "for the hopper to fill the kiln");
        pass(fed, Baking.FIRING);
        until(600, s -> s.overworld().getBlockEntity(fed.below().east()) instanceof net.minecraft.world.Container chest && chest.countItem(Clays.IRONCLAY.baked.asItem()) >= 24, "for the hoppers to empty the kiln into the chest");
        game.waitTicks(20);
        look(8.5, 3.4, 2, 6.5, 1.2, -2);
        shot("kiln-hoppers");
    }

    /** Lets this much time pass for one kiln only. */
    private void pass(BlockPos kiln, int ticks) {
        server.runOnServer(s -> {
            KilnEntity k = (KilnEntity) s.overworld().getBlockEntity(kiln);
            for (int i = 0; i < ticks; i++) k.tick(s.overworld(), kiln, s.overworld().getBlockState(kiln));
        });
    }

    private void click(int slot) {
        game.runOnClient(mc -> mc.gameMode.handleContainerInput(mc.player.containerMenu.containerId, slot, 0, ContainerInput.QUICK_MOVE, mc.player));
        game.waitTicks(3);
    }
}

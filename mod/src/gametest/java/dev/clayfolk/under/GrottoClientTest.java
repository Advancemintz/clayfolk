package dev.clayfolk.under;

import dev.clayfolk.under.Grottos.Pool;
import java.util.Locale;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * A pool of raw glaze as the land made it, in the dark and with eyes that see in the dark. A glass bottle takes glaze from it by hand,
 * and the bottle and a blaze rod make a jar of tenmoku in the grid of the pack. Then one pool of each colour.
 */
public final class GrottoClientTest extends UnderPlay {
    /** Puts the feet at one place below and looks at another. */
    private void tp(double x, double y, double z, double tx, double ty, double tz) {
        run(String.format(Locale.ROOT, "execute in clayfolk:underclay run tp @a %.2f %.2f %.2f facing %.2f %.2f %.2f", x, y, z, tx, ty - 1.62, tz));
        game.waitTicks(30);
        world.getConnection().waitForChunksRender();
    }

    private void click(int slot, int button, ContainerInput how) {
        game.runOnClient(mc -> mc.gameMode.handleContainerInput(mc.player.inventoryMenu.containerId, slot, button, how, mc.player));
        game.waitTicks(3);
    }

    @Override
    void play() {
        Pool pool = ask(s -> Grottos.nearest(s.getLevel(UnderContent.UNDERCLAY), BlockPos.ZERO, 12));
        check(pool != null, "this world has no pool within twelve squares of its middle");
        BlockPos mid = pool.at();
        double x = mid.getX() + 0.5, y = mid.getY() + 1, z = mid.getZ() + 0.5, out = pool.wide() + 1.2;
        run("gamemode spectator @a");
        // In the dark, as someone finds it: from the hall, and from the rim.
        tp(x + out + 5, y + 3, z + out + 5, x, y - 0.5, z);
        game.waitTicks(60);
        world.getConnection().waitForChunksRender();
        shot("pool-dark");
        dev.clayfolk.Clayfolk.LOG.info("light at the pool {}: {}", mid, ask(s -> {
            var below = s.getLevel(UnderContent.UNDERCLAY);
            StringBuilder sb = new StringBuilder();
            for (int d = 0; d <= 12; d += 4) sb.append(" block ").append(below.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, mid.offset(d, 2, d))).append(" sky ").append(below.getBrightness(net.minecraft.world.level.LightLayer.SKY, mid.offset(d, 2, d)));
            return sb.toString();
        }) + " client " + game.computeOnClient(mc -> mc.level.getBrightness(net.minecraft.world.level.LightLayer.SKY, mid.offset(4, 2, 4)) + " gamma " + mc.options.gamma().get() + " nv " + mc.player.hasEffect(net.minecraft.world.effect.MobEffects.NIGHT_VISION)));
        run("effect give @a minecraft:night_vision 600 0 true");
        game.waitTicks(10);
        shot("pool-seen");
        tp(x - out - 9, y + 6, z + 2, x, y, z);
        shot("pool-hall");
        tp(x, y + 3.5, z + 0.2, x, y - 1, z);
        shot("pool-from-above");
        run("effect clear @a");

        // On the rim, with bottles.
        run("gamemode survival @a");
        run("clear @a");
        server.runOnServer(s -> me(s).getInventory().setItem(0, new ItemStack(Items.GLASS_BOTTLE, 4)));
        game.runOnClient(mc -> mc.player.getInventory().setSelectedSlot(0));
        int[] rim = ask(s -> {
            var below = s.getLevel(UnderContent.UNDERCLAY);
            for (int d = 2; d < 9; d++) {
                BlockPos at = mid.offset(d, 0, 0);
                if (!below.getBlockState(at).is(Glazing.RAW_GLAZE)) return new int[] {d};
            }
            return new int[] {9};
        });
        tp(x + rim[0], y, z, x + rim[0] - 1.5, y - 0.4, z);
        check(ask(s -> me(s).onGround() || me(s).getY() - y < 0.6), "the rim of the pool is nothing to stand on");
        game.waitTicks(10);
        game.takeScreenshot("pool-rim");
        for (int i = 0; i < 2; i++) {
            game.getInput().pressKey(o -> o.keyUse);
            game.waitTicks(8);
        }
        check(ask(s -> me(s).getInventory().countItem(Glazing.RAW_GLAZE_BOTTLE)) == 2 && ask(s -> me(s).getInventory().countItem(Items.GLASS_BOTTLE)) == 2, "two bottles by hand took "
                + ask(s -> me(s).getInventory().countItem(Glazing.RAW_GLAZE_BOTTLE)) + " of glaze");
        game.takeScreenshot("pool-two-taken");
        // Wading in is slow.
        tp(x, y, z, x + 4, y, z);
        game.waitTicks(20);
        double before = ask(s -> me(s).getX());
        game.getInput().holdKeyFor(o -> o.keyUp, 20);
        double waded = ask(s -> me(s).getX()) - before;
        check(waded > 0.2 && waded < 2.2, "in twenty ticks the player waded " + waded + " blocks");

        // The pack: every jar, what they are made of, and a jar made by hand.
        server.runOnServer(s -> {
            var pack = me(s).getInventory();
            for (int i = 0; i < 6; i++) pack.setItem(9 + i, new ItemStack(Glaze.values()[i].jar(), i + 1));
            pack.setItem(18, new ItemStack(Glazing.RAW_GLAZE_BOTTLE, 3));
            pack.setItem(19, new ItemStack(Glazing.MOTH_ASH, 2));
            pack.setItem(20, new ItemStack(Glazing.BEETLE_SHELL, 2));
            pack.setItem(8, new ItemStack(Items.BLAZE_ROD));
        });
        game.waitTicks(5);
        game.setScreen(() -> new InventoryScreen(net.minecraft.client.Minecraft.getInstance().player));
        game.waitTicks(5);
        // Slots 1 to 4 are the grid, 0 what comes out, 36 the first of the belt. The bottles of glaze went to the belt's third place or the pack.
        int from = ask(s -> {
            var menu = me(s).inventoryMenu;
            for (int i = 9; i < menu.slots.size(); i++) if (menu.getSlot(i).getItem().is(Glazing.RAW_GLAZE_BOTTLE) && menu.getSlot(i).getItem().getCount() == 2) return i;
            return -1;
        });
        check(from > 0, "the glaze that was taken is not in the pack");
        click(from, 0, ContainerInput.PICKUP);
        click(1, 1, ContainerInput.PICKUP);
        click(from, 0, ContainerInput.PICKUP);
        click(44, 0, ContainerInput.PICKUP);
        click(2, 0, ContainerInput.PICKUP);
        game.waitTicks(5);
        game.takeScreenshot("pool-jar-in-the-grid");
        click(0, 0, ContainerInput.QUICK_MOVE);
        game.waitTicks(5);
        game.setScreen(() -> null);
        game.waitTicks(5);
        // The empty bottle is left in the grid.
        check(ask(s -> me(s).getInventory().countItem(Glaze.TENMOKU.jar())) == 3 && ask(s -> me(s).inventoryMenu.getSlot(1).getItem().is(Items.GLASS_BOTTLE)), "a bottle of glaze and a blaze rod did not make a jar and leave the bottle");

        // One of each colour, wherever they are.
        run("gamemode spectator @a");
        run("effect give @a minecraft:night_vision 600 0 true");
        java.util.Set<RawGlazeBlock.Colour> seen = new java.util.HashSet<>(java.util.Set.of(pool.colour()));
        for (int i = -14; i <= 14 && seen.size() < 3; i++) {
            for (int j = -14; j <= 14 && seen.size() < 3; j++) {
                int si = i, sj = j;
                Pool other = ask(s -> Grottos.pool(((UnderGenerator) s.getLevel(UnderContent.UNDERCLAY).getChunkSource().getGenerator()).lands(), si, sj));
                if (other == null || !seen.add(other.colour())) continue;
                BlockPos o = other.at();
                // From inside the air that is kept free over a pool.
                tp(o.getX() + 0.5 + other.wide() * 0.7, o.getY() + 4.4, o.getZ() + 0.5 + other.wide() * 0.7, o.getX() + 0.5, o.getY() + 0.5, o.getZ() + 0.5);
                game.waitTicks(60);
                world.getConnection().waitForChunksRender();
                shot("pool-" + other.colour().getSerializedName());
            }
        }
        check(seen.size() == 3, "only " + seen + " within fourteen squares");
        run("effect clear @a");
    }
}

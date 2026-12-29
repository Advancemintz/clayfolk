package dev.clayfolk.under;

import dev.clayfolk.under.Clays.Clay;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;

/** Sets out everything that is built of the four clays, takes it in the hand, and bakes a soft wall with lava. */
public final class BuildClientTest extends UnderPlay {
    @Override
    void play() {
        // Four steps, one for each clay: soft, baked, then bricks and tiles with their stairs, slabs and walls.
        fill(-2, 0, -14, 16, 12, 6, "air");
        int row = 0;
        for (Clay c : Clays.ALL) {
            String n = "clayfolk:" + c.name;
            int y = row, z = -row * 3;
            fill(-1, 0, z - 1, 14, y - 1 < 0 ? 0 : y - 1, z + 1, "minecraft:smooth_stone");
            if (row == 0) fill(-1, 0, z - 1, 14, 0, z + 1, "air");
            set(0, y, z, n);
            set(1, y, z, "clayfolk:baked_" + c.name);
            int x = 3;
            for (String kind : new String[] {"brick", "tile"}) {
                set(x, y, z, n + "_" + kind + "s");
                set(x + 1, y, z, n + "_" + kind + "s");
                set(x + 1, y + 1, z, n + "_" + kind + "_slab");
                set(x + 2, y, z, n + "_" + kind + "_stairs[facing=west]");
                set(x + 3, y, z, n + "_" + kind + "_wall");
                set(x + 4, y, z, n + "_" + kind + "_wall");
                set(x + 4, y + 1, z, n + "_" + kind + "_wall");
                x += 6;
            }
            row++;
        }
        run("gamemode spectator @a");
        look(6.5, 8.6, 9, 6.5, 3.1, -4);
        shot("build-clays");
        look(2.5, 4.2, 4.2, 5, 2.4, 0);
        shot("build-umber");
        look(11, 8.1, -4.5, 6, 4.8, -9);
        shot("build-kaolin");

        // In the hand.
        run("gamemode survival @a");
        run("clear @a");
        server.runOnServer(s -> {
            int slot = 9;
            for (Clay c : Clays.ALL) {
                for (var i : new net.minecraft.world.level.ItemLike[] {c.ball, c.brick, c.rawTile, c.tile, c.raw, c.baked, c.bricks, c.tiles, c.brickStairs}) me(s).getInventory().setItem(slot++ % 36, new ItemStack(i, 1 + slot % 3));
            }
            for (Clay c : Clays.ALL) me(s).getInventory().setItem(c.tier - 1, new ItemStack(c.tileWall));
            for (Clay c : Clays.ALL) me(s).getInventory().setItem(c.tier + 3, new ItemStack(c.brickSlab));
        });
        game.waitTicks(5);
        game.getInput().pressKey(o -> o.keyInventory);
        game.waitTicks(10);
        game.takeScreenshot("build-in-hand");
        game.getInput().pressKey(o -> o.keyInventory);
        game.waitTicks(5);
        run("gamemode creative @a");

        // A soft wall with lava behind half of it. What touches the lava bakes, the rest stays soft.
        int bx = 24;
        fill(bx - 2, 0, -6, bx + 9, 6, 4, "air");
        fill(bx - 1, 0, -3, bx + 8, 0, -1, "minecraft:smooth_stone");
        fill(bx, 1, -2, bx + 3, 1, -2, "minecraft:lava");
        fill(bx - 1, 1, -3, bx + 4, 1, -3, "minecraft:smooth_stone");
        set(bx - 1, 1, -2, "minecraft:smooth_stone");
        set(bx + 4, 1, -2, "minecraft:smooth_stone");
        String[] soft = {"umber", "grog", "ironclay", "kaolin"};
        for (int x = 0; x < 8; x++) for (int y = 1; y <= 2; y++) set(bx + x, y, -1, "clayfolk:" + soft[x % 4]);
        run("gamemode spectator @a");
        look(bx + 3.5, 5.6, 5, bx + 3.5, 2.8, -1);
        shot("build-soft-wall");
        run("gamerule random_tick_speed 300");
        BlockPos first = at.offset(bx, 1, -1);
        until(1200, s -> {
            for (int x = 0; x < 4; x++) if (!s.overworld().getBlockState(first.east(x)).is(Clays.ALL.get(x).baked)) return false;
            return true;
        }, "for the wall to bake");
        run("gamerule random_tick_speed 3");
        check(ask(s -> {
            for (int x = 0; x < 8; x++) {
                // The upper row and the far half touch no lava.
                if (!s.overworld().getBlockState(first.east(x).above()).is(Clays.ALL.get(x % 4).raw)) return false;
                if (x >= 4 && !s.overworld().getBlockState(first.east(x)).is(Clays.ALL.get(x % 4).raw)) return false;
            }
            return true;
        }), "clay baked that touched no lava");
        game.waitTicks(10);
        shot("build-baked-wall");
    }
}

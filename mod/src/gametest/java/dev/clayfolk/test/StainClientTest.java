package dev.clayfolk.test;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.city.Faction;
import dev.clayfolk.city.Ground;
import dev.clayfolk.city.Site;
import dev.clayfolk.folk.CompanionItem;
import dev.clayfolk.folk.Rider;
import dev.clayfolk.folk.SoldierMob;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.DyeColor;

/** A player stains soldiers in the inventory and sets them down, and a town of that colour grows. */
public final class StainClientTest extends Play {
    @Override
    public void runTest(ClientGameTestContext context) {
        if (!wanted(getClass())) return;
        game = context;
        try (TestSingleplayerContext w = game.worldBuilder().create()) {
            world = w;
            game.getInput().resizeWindow(1280, 720);
            run("gamerule spawn_mobs false");
            run("gamerule send_command_feedback false");
            run("gamemode spectator @a");
            run("time set 1000");
            awaitCamps(game, world.getServer());
            run("execute as @p run clayfolk goto");
            waitFor(400, () -> cities(c -> !c.places().isEmpty()), "a camp appeared");
            Site first = cities(c -> c.places().getFirst());
            craft();
            // Two blue, one lime, one plain: blue it is.
            BlockPos spot = first.center.offset(130, 0, 0);
            Site mine = settle(spot, Faction.BLUE, Faction.LIME, null, Faction.BLUE);
            check(mine.faction == Faction.BLUE.ordinal(), "their colour is " + mine.folk());
            // Somebody of another colour does not join them, but one of the same does.
            run("gamemode creative @a");
            tp(mine.center.getX() + 6.5, mine.center.getY(), mine.center.getZ() + 0.5, 90, 40);
            SoldierMob lime = server(p -> SoldierMob.free(p.level(), p.position(), new Rider("Lim", Faction.LIME.ordinal(), -1, 10)));
            SoldierMob blue = server(p -> SoldierMob.free(p.level(), p.position(), new Rider("Blu", Faction.BLUE.ordinal(), -1, 10)));
            waitFor(400, () -> server(p -> blue.isRemoved()), "the blue one joined");
            game.waitTicks(100);
            check(server(p -> !lime.isRemoved()), "the lime one joined a blue camp");
            world.getServer().runOnServer(s -> lime.discard());
            // A colour there is already.
            Site more = settle(first.center.offset(0, 0, -130), first.folk(), first.folk(), first.folk(), first.folk());
            check(more.faction == first.faction, "they are not one of " + first.name());

            tp(mine.center.getX(), mine.center.getY() + 20, mine.center.getZ() + 1, 180, 85);
            run("execute at @p run clayfolk grow 1");
            run("clayfolk skip 8");
            int[] still = {0, -1};
            waitFor(6000, () -> {
                int up = cities(c -> mine.piecesUp());
                still[0] = up == still[1] ? still[0] + 1 : 0;
                still[1] = up;
                game.waitTicks(20);
                return up > 1000 && still[0] > 4;
            }, "the town was built");
            run("gamemode spectator @a");
            run("time set 3000");
            BlockPos c = mine.center;
            tp(c.getX() + 14, c.getY() + 8, c.getZ() + 14, 135, 28);
            game.waitTicks(60);
            world.getConnection().waitForChunksRender();
            picture("stain-town");
            tp(c.getX() + 4, c.getY() + 0.2, c.getZ() + 5, 145, 16);
            game.waitTicks(20);
            picture("stain-street");
        }
        Clayfolk.LOG.info("Stain client test passed");
    }

    /** In the small grid of the inventory, by clicking. */
    private void craft() {
        run("gamemode survival @a");
        Item dye = Items.DYE.pick(DyeColor.BLUE);
        world.getServer().runOnServer(s -> {
            var p = s.getPlayerList().getPlayers().getFirst();
            p.getInventory().clearContent();
            p.getInventory().setItem(0, CompanionItem.stack(new Rider("Dab", -1, -1, 8)));
            p.getInventory().setItem(1, new ItemStack(dye, 2));
        });
        game.waitTicks(5);
        game.setScreen(() -> new InventoryScreen(net.minecraft.client.Minecraft.getInstance().player));
        game.waitTicks(5);
        // Slots 1 to 4 are the grid, 0 what comes out, and 36 on the hotbar.
        for (int[] move : new int[][] {{36, 1}, {37, 2}}) for (int slot : move) click(slot, net.minecraft.world.inventory.ContainerInput.PICKUP);
        game.waitTicks(5);
        game.takeScreenshot("stain-craft");
        click(0, net.minecraft.world.inventory.ContainerInput.QUICK_MOVE);
        click(2, net.minecraft.world.inventory.ContainerInput.QUICK_MOVE); // the dye that is left
        game.waitTicks(5);
        game.setScreen(() -> null);
        game.waitTicks(5);
        Rider r = server(p -> p.getInventory().getNonEquipmentItems().stream().filter(i -> i.getItem() instanceof CompanionItem).map(CompanionItem::rider).findFirst().orElse(null));
        check(new Rider("Dab", Faction.BLUE.ordinal(), -1, 8).equals(r), "out came " + r);
        check(server(p -> p.getInventory().countItem(dye)) == 1, "it did not use one dye");
        run("gamemode spectator @a");
    }

    private void click(int slot, net.minecraft.world.inventory.ContainerInput how) {
        game.runOnClient(mc -> mc.gameMode.handleContainerInput(mc.player.inventoryMenu.containerId, slot, 0, how, mc.player));
        game.waitTicks(3);
    }

    /** Sets four down by key, and returns the camp they start. */
    private Site settle(BlockPos at, Faction... colours) {
        tp(at.getX() + 0.5, at.getY() + 20, at.getZ() + 0.5, 0, 90);
        waitFor(400, () -> server(p -> Ground.loaded(p.level(), at.getX(), at.getZ())), "the ground was there");
        game.waitTicks(20);
        int y = server(p -> Ground.top(p.level(), at.getX(), at.getZ())), before = cities(c -> c.places().size());
        run("gamemode creative @a");
        game.getInput().holdKey(o -> o.keyShift);
        for (Faction f : colours) {
            world.getServer().runOnServer(s -> s.getPlayerList().getPlayers().getFirst().getInventory().setItem(0, CompanionItem.stack(new Rider("Pip", f == null ? -1 : f.ordinal(), -1, 10))));
            tp(at.getX() + 0.5, y, at.getZ() + 0.5, 180, 60);
            game.waitTicks(3);
            press(1);
            game.waitTicks(4);
        }
        game.getInput().releaseKey(o -> o.keyShift);
        game.takeScreenshot("stain-set-down");
        waitFor(1200, () -> cities(c -> c.places().size()) > before, "they started a camp");
        return cities(c -> c.places().getLast());
    }
}

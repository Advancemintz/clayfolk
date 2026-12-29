package dev.clayfolk.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.clayfolk.Clayfolk;
import dev.clayfolk.folk.CompanionItem;
import dev.clayfolk.folk.FolkContent;
import dev.clayfolk.folk.PouchItem;
import dev.clayfolk.folk.Rider;
import dev.clayfolk.folk.SoldierMob;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** Packs a pouch with the mouse, throws everyone out of it, and lets a zombie find out who is in there. */
public final class PouchClientTest extends Play {
    private static final int GUI = 176, HIGH = 166, LEFT = InputConstants.MOUSE_BUTTON_LEFT, RIGHT = InputConstants.MOUSE_BUTTON_RIGHT;

    @Override
    public void runTest(ClientGameTestContext context) {
        if (!wanted(getClass())) return;
        game = context;
        try (TestSingleplayerContext w = game.worldBuilder().create()) {
            world = w;
            game.getInput().resizeWindow(1600, 900);
            world.getConnection().waitForChunksRender();
            run("time set 1000");
            run("gamerule spawn_mobs false");
            run("difficulty normal");
            run("gamemode survival @a");
            run("fill ~-12 ~-1 ~-12 ~12 ~-1 ~12 grass_block");
            run("fill ~-12 ~ ~-12 ~12 ~6 ~12 air");
            server(p -> {
                p.getInventory().clearContent();
                p.getInventory().setItem(0, new ItemStack(FolkContent.POUCH));
                String[] names = {"Pip", "Dab", "Tuck", "Nib", "Loam"};
                for (int i = 0; i < 5; i++) p.getInventory().setItem(9 + i, CompanionItem.stack(new Rider(names[i], i - 1, -1, Rider.MAX_HEALTH, i == 1)));
                return true;
            });
            game.waitTicks(10);
            game.takeScreenshot("pouch-empty");

            // One by one, each picked up and put in with the right button.
            game.setScreen(() -> new InventoryScreen(net.minecraft.client.Minecraft.getInstance().player));
            game.waitTicks(5);
            for (int i = 0; i < 5; i++) {
                click(9 + i, LEFT);
                click(0, RIGHT);
            }
            game.waitTicks(5);
            check(server(p -> PouchItem.riders(pouch(p)).size()) == 5 && server(p -> !p.getInventory().contains(s -> s.is(FolkContent.COMPANION))), "not all of them are in it: " + server(p -> PouchItem.riders(pouch(p))));
            game.takeScreenshot("pouch-packed");
            click(0, RIGHT);
            click(20, LEFT);
            check(server(p -> PouchItem.riders(pouch(p)).size() == 4 && CompanionItem.rider(p.getInventory().getItem(20)).name().equals("Loam")), "nobody came out with the right button");
            click(20, LEFT);
            click(0, RIGHT);
            check(server(p -> PouchItem.riders(pouch(p)).size()) == 5, "it did not go back in");
            game.setScreen(() -> null);
            game.waitTicks(5);

            // Thrown.
            server(p -> {
                p.teleportTo(p.level(), p.getX(), p.getY(), p.getZ(), java.util.Set.of(), 0, 12, true);
                return true;
            });
            game.waitTicks(5);
            game.getInput().holdKeyFor(o -> o.keyUse, 12);
            waitFor(10, () -> server(p -> PouchItem.riders(pouch(p)).isEmpty()), "they were thrown");
            game.waitTicks(5);
            game.takeScreenshot("pouch-thrown");
            waitFor(60, () -> server(p -> out(p) >= 3), "they landed");
            game.takeScreenshot("pouch-out");
            waitFor(600, () -> server(p -> PouchItem.riders(pouch(p)).size() == 5 && out(p) == 0), "they climbed back in");
            Play.found(game, world.getServer(), "pouch");

            // Hurt.
            run("execute at @p run summon zombie ~ ~ ~3 {equipment:{head:{id:\"iron_helmet\"}}}");
            waitFor(300, () -> server(p -> out(p) == 5), "all of them came out for it");
            game.waitTicks(12);
            game.takeScreenshot("pouch-defend");
            waitFor(600, () -> server(p -> p.level().getEntitiesOfClass(Zombie.class, p.getBoundingBox().inflate(40), Zombie::isAlive).isEmpty()), "the zombie is gone");
            waitFor(600, () -> server(p -> out(p) == 0), "they came back");
            int left = server(p -> PouchItem.riders(pouch(p)).size());
            check(left > 0, "nobody is in the pouch");
            check(server(p -> PouchItem.riders(pouch(p)).stream().anyMatch(r -> r.name().equals("Dab") && r.champion())), "the champion was lost");
            Clayfolk.LOG.info("After the zombie {} are in the pouch", left);
        }
        Clayfolk.LOG.info("Pouch client test passed");
    }

    private static ItemStack pouch(ServerPlayer p) {
        return p.getInventory().getItem(0);
    }

    private static int out(ServerPlayer p) {
        return p.level().getEntitiesOfClass(SoldierMob.class, p.getBoundingBox().inflate(40), m -> p.getUUID().equals(m.owner) && m.isAlive()).size();
    }

    /** On a place in the inventory, by its number there, with a mouse button. */
    private void click(int place, int button) {
        double[] at = game.computeOnClient(mc -> {
            InventoryScreen s = (InventoryScreen) mc.gui.screen();
            Slot slot = s.getMenu().slots.stream().filter(x -> x.container == mc.player.getInventory() && x.getContainerSlot() == place).findFirst().orElseThrow();
            double scale = mc.getWindow().getGuiScale();
            return new double[] {((s.width - GUI) / 2 + slot.x + 8) * scale, ((s.height - HIGH) / 2 + slot.y + 8) * scale};
        });
        game.getInput().setCursorPos(at[0], at[1]);
        game.waitTick();
        game.getInput().pressMouse(button);
        game.waitTicks(4);
    }
}

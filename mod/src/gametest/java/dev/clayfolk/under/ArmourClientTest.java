package dev.clayfolk.under;

import java.util.List;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.equipment.ArmorType;

/** Shows the armour of umber and of grog on stands, new, cracked and crazed, wears it as a player, falls in it, and mends a piece by hand. */
public final class ArmourClientTest extends UnderPlay {
    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    private static ItemStack worn(Armour.Set set, int piece, float share) {
        ItemStack s = new ItemStack(set.piece(Armour.PIECES[piece]));
        s.setDamageValue(Math.round(s.getMaxDamage() * share));
        return s;
    }

    @Override
    void play() {
        fill(-4, 0, -6, 14, 20, 6, "air");
        fill(-3, -1, -5, 13, -1, 5, "minecraft:smooth_stone");
        // Six stands: umber new, a half worn and nearly gone, then grog the same.
        float[] wear = {0, 0.5f, 0.9f};
        server.runOnServer(s -> {
            for (int set = 0; set < 2; set++) {
                for (int w = 0; w < 3; w++) {
                    ArmorStand stand = new ArmorStand(s.overworld(), at.getX() + 0.5 + (set * 3 + w) * 1.6 + set, at.getY(), at.getZ() - 1.5);
                    stand.setYRot(0);
                    for (int i = 0; i < 4; i++) stand.setItemSlot(SLOTS[i], worn(Armour.ALL.get(set), i, wear[w]));
                    s.overworld().addFreshEntity(stand);
                }
            }
        });
        game.waitTicks(20);
        look(5, 1.9, 3.6, 5, 0.9, -1.5);
        shot("armour-stands");
        look(2.1, 1.7, 1.7, 2.1, 1.15, -1.5);
        shot("armour-umber-close");
        look(7.9, 1.7, 1.7, 7.9, 1.15, -1.5);
        shot("armour-grog-close");
        look(7.9, 1.9, -4.9, 7.9, 1.15, -1.5);
        shot("armour-grog-behind");

        // Worn by a player, and a fall in it: eleven blocks' worth of harm, and half of that in grog.
        run("gamemode survival @a");
        run("clear @a");
        float[] left = new float[2];
        for (int set = 0; set < 2; set++) {
            int which = set;
            server.runOnServer(s -> {
                for (int i = 0; i < 4; i++) me(s).setItemSlot(SLOTS[i], worn(Armour.ALL.get(which), i, i == 1 ? 0.5f : 0));
                me(s).setHealth(20);
            });
            stand(2.5, 14, 2.5, 2.5, 14, -1.5);
            until(100, s -> me(s).onGround(), "to land");
            game.waitTicks(5);
            left[set] = ask(s -> me(s).getHealth());
            game.waitTicks(30);
        }
        check(Math.abs(left[0] - 9) < 0.01f && Math.abs(left[1] - 14.5f) < 0.01f, "a fall of fourteen left " + left[0] + " in umber and " + left[1] + " in grog");
        check(ask(s -> ClayArmourItem.look(me(s).getItemBySlot(EquipmentSlot.CHEST)) == 1), "the chestplate is not cracked");
        stand(2.5, 0, 2.5, 2.5, 1.62, 8);
        game.getInput().pressKey(o -> o.keyTogglePerspective);
        game.getInput().pressKey(o -> o.keyTogglePerspective);
        game.waitTicks(5);
        shot("armour-worn");
        game.getInput().pressKey(o -> o.keyTogglePerspective);
        game.waitTicks(5);

        // In the pack: each piece at three wears. Then a helmet of grog and two balls in the grid.
        run("clear @a");
        server.runOnServer(s -> {
            for (int set = 0; set < 2; set++) {
                for (int i = 0; i < 4; i++) for (int w = 0; w < 2; w++) me(s).getInventory().setItem(9 + set * 9 + i * 2 + w, worn(Armour.ALL.get(set), i, w == 0 ? 0 : 0.5f));
                for (int i = 0; i < 4; i++) me(s).getInventory().setItem(27 + set * 4 + i, worn(Armour.ALL.get(set), i, 0.9f));
            }
            me(s).getInventory().setItem(0, worn(Armour.GROG, 0, 0.5f));
            me(s).getInventory().setItem(1, new ItemStack(Clays.GROG.ball, 5));
        });
        game.waitTicks(5);
        game.setScreen(() -> new InventoryScreen(net.minecraft.client.Minecraft.getInstance().player));
        game.waitTicks(5);
        game.takeScreenshot("armour-pack");
        // Slots 1 to 4 are the grid, 0 what comes out, and 36 the first of the belt.
        click(36, 0, ContainerInput.PICKUP);
        click(1, 0, ContainerInput.PICKUP);
        click(37, 0, ContainerInput.PICKUP);
        click(2, 1, ContainerInput.PICKUP);
        click(3, 1, ContainerInput.PICKUP);
        click(37, 0, ContainerInput.PICKUP);
        game.waitTicks(5);
        game.takeScreenshot("armour-mend");
        click(0, 0, ContainerInput.QUICK_MOVE);
        game.waitTicks(5);
        game.setScreen(() -> null);
        game.waitTicks(5);
        Item helmet = Armour.GROG.piece(ArmorType.HELMET);
        check(ask(s -> me(s).getInventory().hasAnyMatching(i -> i.is(helmet) && i.getDamageValue() == 0 && i.getCount() == 1) && me(s).getInventory().countItem(Clays.GROG.ball) == 3), "two balls in the grid did not mend the helmet");

        // What a piece says of itself.
        List<String> says = game.computeOnClient(mc -> new ItemStack(helmet).getTooltipLines(Item.TooltipContext.of(mc.level), mc.player, TooltipFlag.NORMAL).stream().map(Component::getString).toList());
        check(says.contains("-12.5% Harm from Blasts and Falls") && says.contains("Mends with Grog Ball in a crafting grid") && says.contains("+2 Armor"), "a helmet of grog says " + says);
    }

    private void click(int slot, int button, ContainerInput how) {
        game.runOnClient(mc -> mc.gameMode.handleContainerInput(mc.player.inventoryMenu.containerId, slot, button, how, mc.player));
        game.waitTicks(3);
    }
}

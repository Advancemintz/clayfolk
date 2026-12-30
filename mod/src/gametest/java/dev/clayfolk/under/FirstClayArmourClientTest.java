package dev.clayfolk.under;

import java.util.List;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.equipment.ArmorType;

/**
 * Armour of first clay on stands: new, half worn and nearly gone, glazed, and beside ironclay and netherite. Then a
 * player wears a worn set: it stays as it is on stone, and mends itself on clay, on mud and in slip. Then the pack,
 * and what a piece says of itself.
 */
public final class FirstClayArmourClientTest extends UnderPlay {
    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    private static final Item[] NETHERITE = {Items.NETHERITE_HELMET, Items.NETHERITE_CHESTPLATE, Items.NETHERITE_LEGGINGS, Items.NETHERITE_BOOTS};

    private static ItemStack worn(Item piece, float share) {
        ItemStack s = new ItemStack(piece);
        s.setDamageValue(Math.round(s.getMaxDamage() * share));
        return s;
    }

    private int wear() {
        return ask(s -> {
            int all = 0;
            for (EquipmentSlot slot : SLOTS) all += me(s).getItemBySlot(slot).getDamageValue();
            return all;
        });
    }

    /** Stands here for five seconds, and says how much wear went from the four pieces together. */
    private int mendedOn(double x, double z) {
        stand(x, 0, z, x, 1, z - 6);
        game.waitTicks(15);
        int before = wear();
        game.waitTicks(100);
        return before - wear();
    }

    @Override
    void play() {
        fill(-4, 0, -6, 16, 12, 10, "air");
        fill(-3, -1, -5, 15, -1, 9, "minecraft:smooth_stone");
        // Patches to stand on: clay, mud, raw kaolin, and slip a block deep.
        fill(1, -1, 4, 2, -1, 5, "minecraft:clay");
        fill(4, -1, 4, 5, -1, 5, "minecraft:mud");
        fill(7, -1, 4, 8, -1, 5, "clayfolk:kaolin");
        fill(10, -2, 4, 11, -2, 5, "minecraft:smooth_stone");
        fill(10, -1, 4, 11, -1, 5, "minecraft:water");
        run("time set 6000");
        // Six stands: ironclay, first clay new, half worn and nearly gone, first clay glazed, netherite.
        server.runOnServer(s -> {
            for (int n = 0; n < 6; n++) {
                ArmorStand stand = new ArmorStand(s.overworld(), at.getX() + 1.5 + n * 2, at.getY(), at.getZ() - 1.5);
                stand.setYRot(0);
                for (int i = 0; i < 4; i++) {
                    Item first = Armour.FIRST.piece(Armour.PIECES[i]);
                    stand.setItemSlot(SLOTS[i], switch (n) {
                        case 0 -> new ItemStack(Armour.IRONCLAY.piece(Armour.PIECES[i]));
                        case 1 -> new ItemStack(first);
                        case 2 -> worn(first, 0.5f);
                        case 3 -> worn(first, 0.9f);
                        case 4 -> Glazed.glazed(new ItemStack(first), Glaze.CELADON);
                        default -> new ItemStack(NETHERITE[i]);
                    });
                }
                s.overworld().addFreshEntity(stand);
            }
        });
        run("gamemode spectator @a");
        game.waitTicks(20);
        look(6.5, 2.4, 5.5, 6.5, 0.9, -1.5);
        shot("first-armour-stands");
        look(3.5, 1.8, 1.4, 3.5, 1.1, -1.5);
        shot("first-armour-new");
        look(6.5, 1.8, 1.6, 6.5, 1.1, -1.5);
        shot("first-armour-worn");
        look(10.5, 1.8, 1.6, 10.5, 1.1, -1.5);
        shot("first-armour-glazed-and-netherite");
        look(3.5, 1.9, -4.6, 3.5, 1.1, -1.5);
        shot("first-armour-behind");
        run("time set 18000");
        game.waitTicks(20);
        look(6.5, 2.4, 5.5, 6.5, 0.9, -1.5);
        shot("first-armour-stands-night");
        run("time set 6000");

        // A player in a worn set. On stone it stays as it is. On clay, on mud, on raw kaolin and in slip it mends a point a second, each piece.
        run("gamemode survival @a");
        run("clear @a");
        server.runOnServer(s -> {
            for (int i = 0; i < 4; i++) me(s).setItemSlot(SLOTS[i], worn(Armour.FIRST.piece(Armour.PIECES[i]), 0.5f));
        });
        game.waitTicks(10);
        check(ask(s -> Math.abs(me(s).getAttributeValue(Attributes.ARMOR) - 20) < 0.01 && Math.abs(me(s).getAttributeValue(Attributes.ARMOR_TOUGHNESS) - 10) < 0.01), "a set of first clay guards " + ask(s -> me(s).getAttributeValue(Attributes.ARMOR)));
        int stone = mendedOn(2, 8), clay = mendedOn(2, 5), mud = mendedOn(5, 5), kaolin = mendedOn(8, 5), slip = mendedOn(11, 5);
        dev.clayfolk.Clayfolk.LOG.info("First clay armour client test: in five seconds four pieces mended {} on stone, {} on clay, {} on mud, {} on kaolin, {} in slip", stone, clay, mud, kaolin, slip);
        check(stone == 0 && clay >= 19 && clay <= 21 && mud >= 19 && mud <= 21 && kaolin >= 19 && kaolin <= 21 && slip >= 19 && slip <= 21,
                "in five seconds four pieces mended " + stone + " on stone, " + clay + " on clay, " + mud + " on mud, " + kaolin + " on kaolin, " + slip + " in slip");
        // The player, from the front, on the clay.
        stand(2, 0, 5, 2, 1, 12);
        game.waitTicks(5);
        game.getInput().pressKey(o -> o.keyTogglePerspective);
        game.getInput().pressKey(o -> o.keyTogglePerspective);
        game.waitTicks(5);
        shot("first-armour-worn-by-the-player");
        game.getInput().pressKey(o -> o.keyTogglePerspective);
        game.waitTicks(5);

        // In the pack: each piece new, half worn and nearly gone, and a set that is glazed.
        server.runOnServer(s -> {
            for (int i = 0; i < 4; i++) {
                Item first = Armour.FIRST.piece(Armour.PIECES[i]);
                me(s).getInventory().setItem(9 + i, new ItemStack(first));
                me(s).getInventory().setItem(18 + i, worn(first, 0.5f));
                me(s).getInventory().setItem(27 + i, worn(first, 0.9f));
                me(s).getInventory().setItem(14 + i, Glazed.glazed(new ItemStack(first), Glaze.COBALT));
                me(s).getInventory().setItem(23 + i, new ItemStack(Armour.IRONCLAY.piece(Armour.PIECES[i])));
            }
            me(s).getInventory().setItem(0, new ItemStack(Clays.FIRST.ball, 16));
        });
        game.waitTicks(5);
        game.setScreen(() -> new InventoryScreen(net.minecraft.client.Minecraft.getInstance().player));
        game.waitTicks(5);
        game.takeScreenshot("first-armour-pack");
        game.setScreen(() -> null);
        game.waitTicks(5);

        // What a piece says of itself.
        Item chest = Armour.FIRST.piece(ArmorType.CHESTPLATE);
        List<String> says = game.computeOnClient(mc -> new ItemStack(chest).getTooltipLines(Item.TooltipContext.of(mc.level), mc.player, TooltipFlag.NORMAL).stream().map(Component::getString).toList());
        dev.clayfolk.Clayfolk.LOG.info("First clay armour client test: a chestplate of first clay says {}", says);
        check(says.contains("First Clay Chestplate") && says.contains("+8 Armor") && says.contains("+2.5 Armor Toughness") && says.contains("Mends itself while you stand on clay or mud") && says.contains("Mends with First Clay Ball in a crafting grid"),
                "a chestplate of first clay says " + says);
    }
}

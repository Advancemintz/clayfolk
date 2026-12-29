package dev.clayfolk.under;

import java.util.List;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.equipment.ArmorType;

/**
 * Shows the armour of ironclay and of porcelain on stands, new, cracked and crazed, beside umber and grog. Wears each as a player:
 * how far a walk of three seconds goes in each, and what a husk gets for striking somebody in porcelain. Then the pack and what a piece says.
 */
public final class RareArmourClientTest extends UnderPlay {
    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    private static ItemStack worn(Armour.Set set, int piece, float share) {
        ItemStack s = new ItemStack(set.piece(Armour.PIECES[piece]));
        s.setDamageValue(Math.round(s.getMaxDamage() * share));
        return s;
    }

    private void wear(Armour.Set set) {
        server.runOnServer(s -> {
            for (int i = 0; i < 4; i++) me(s).setItemSlot(SLOTS[i], set == null ? ItemStack.EMPTY : worn(set, i, 0));
            me(s).setHealth(20);
        });
        game.waitTicks(5);
    }

    /** How far three seconds of walking go. */
    private double walk() {
        stand(0.5, 0, 4.5, 20, 1.62, 4.5);
        game.waitTicks(10);
        double from = ask(s -> me(s).getX());
        game.getInput().holdKeyFor(o -> o.keyUp, 60);
        return ask(s -> me(s).getX()) - from;
    }

    @Override
    void play() {
        fill(-4, 0, -6, 26, 20, 8, "air");
        fill(-3, -1, -5, 25, -1, 7, "minecraft:smooth_stone");
        // Twelve stands: each clay new, half worn and nearly gone.
        float[] wear = {0, 0.5f, 0.9f};
        server.runOnServer(s -> {
            for (int set = 0; set < 4; set++) {
                for (int w = 0; w < 3; w++) {
                    ArmorStand stand = new ArmorStand(s.overworld(), at.getX() + 0.5 + (set * 3 + w) * 1.5 + set, at.getY(), at.getZ() - 1.5);
                    stand.setYRot(0);
                    for (int i = 0; i < 4; i++) stand.setItemSlot(SLOTS[i], worn(Armour.ALL.get(set), i, wear[w]));
                    s.overworld().addFreshEntity(stand);
                }
            }
        });
        game.waitTicks(20);
        look(10.5, 2.2, 6.5, 10.5, 0.9, -1.5);
        shot("rare-armour-stands");
        look(13, 1.7, 1.9, 13, 1.1, -1.5);
        shot("rare-armour-ironclay");
        look(18.5, 1.7, 1.9, 18.5, 1.1, -1.5);
        shot("rare-armour-porcelain");
        look(18.5, 1.9, -5.0, 18.5, 1.1, -1.5);
        shot("rare-armour-porcelain-behind");

        // A walk of three seconds: bare, in ironclay, in porcelain.
        run("gamemode survival @a");
        run("clear @a");
        wear(null);
        double bare = walk();
        wear(Armour.IRONCLAY);
        double heavy = walk();
        wear(Armour.PORCELAIN);
        double light = walk();
        dev.clayfolk.Clayfolk.LOG.info("Rare armour client test: three seconds of walking go {} blocks bare, {} in ironclay, {} in porcelain", bare, heavy, light);
        check(bare > 10 && heavy < bare * 0.93 && heavy > bare * 0.8 && light > bare * 1.07 && light < bare * 1.2, "three seconds of walking go " + bare + " bare, " + heavy + " in ironclay, " + light + " in porcelain");
        check(ask(s -> Math.abs(me(s).getAttributeValue(Attributes.ARMOR) - 18) < 0.01), "porcelain guards " + ask(s -> me(s).getAttributeValue(Attributes.ARMOR)));

        // It strikes somebody in porcelain, and is cut for it.
        stand(2.5, 0, 2.5, 2.5, 1.62, 8);
        // A husk, which the sun does not burn: what it loses, it loses to the shards.
        Husk zombie = ask(s -> {
            Husk z = EntityTypes.HUSK.create(s.overworld(), EntitySpawnReason.COMMAND);
            z.snapTo(at.getX() + 2.5, at.getY(), at.getZ() + 4.2, 180, 0);
            z.setPersistenceRequired();
            for (EquipmentSlot slot : SLOTS) z.setItemSlot(slot, ItemStack.EMPTY);
            s.overworld().addFreshEntity(z);
            return z;
        });
        until(200, s -> me(s).getHealth() < 20, "for the husk to strike");
        float lost = ask(s -> zombie.getMaxHealth() - zombie.getHealth());
        check(lost > 3.5f && lost <= 4 * Armour.SHARDS, "the husk lost " + lost + " to the shards");
        game.takeScreenshot("rare-armour-shards");
        server.runOnServer(s -> zombie.discard());
        game.getInput().pressKey(o -> o.keyTogglePerspective);
        game.getInput().pressKey(o -> o.keyTogglePerspective);
        game.waitTicks(5);
        shot("rare-armour-worn-porcelain");
        wear(Armour.IRONCLAY);
        shot("rare-armour-worn-ironclay");
        game.getInput().pressKey(o -> o.keyTogglePerspective);
        game.waitTicks(5);

        // In the pack: each piece of each clay, new and worn.
        run("clear @a");
        server.runOnServer(s -> {
            for (int set = 0; set < 4; set++) {
                for (int i = 0; i < 4; i++) {
                    me(s).getInventory().setItem(9 + (set % 2) * 5 + i + (set / 2) * 9, worn(Armour.ALL.get(set), i, 0));
                    if (set >= 2) me(s).getInventory().setItem(27 + (set - 2) * 5 + i, worn(Armour.ALL.get(set), i, 0.9f));
                }
            }
        });
        game.waitTicks(5);
        game.setScreen(() -> new InventoryScreen(net.minecraft.client.Minecraft.getInstance().player));
        game.waitTicks(5);
        game.takeScreenshot("rare-armour-pack");
        game.setScreen(() -> null);
        game.waitTicks(5);

        // What a piece says of itself.
        Item chest = Armour.IRONCLAY.piece(ArmorType.CHESTPLATE), boots = Armour.PORCELAIN.piece(ArmorType.BOOTS);
        List<String> heavySays = game.computeOnClient(mc -> new ItemStack(chest).getTooltipLines(Item.TooltipContext.of(mc.level), mc.player, TooltipFlag.NORMAL).stream().map(Component::getString).toList());
        List<String> lightSays = game.computeOnClient(mc -> new ItemStack(boots).getTooltipLines(Item.TooltipContext.of(mc.level), mc.player, TooltipFlag.NORMAL).stream().map(Component::getString).toList());
        dev.clayfolk.Clayfolk.LOG.info("Rare armour client test: a chestplate of ironclay says {}, boots of porcelain say {}", heavySays, lightSays);
        check(heavySays.contains("Ironclay Chestplate") && heavySays.contains("+8 Armor") && heavySays.contains("+2 Armor Toughness") && heavySays.contains("-3% Speed") && heavySays.contains("Mends with Ironclay Ball in a crafting grid"),
                "a chestplate of ironclay says " + heavySays);
        check(lightSays.contains("Porcelain Boots") && lightSays.contains("+3% Speed") && lightSays.contains("Shards fly at whoever strikes you") && lightSays.contains("Mends with Kaolin Ball in a crafting grid"), "boots of porcelain say " + lightSays);
    }
}

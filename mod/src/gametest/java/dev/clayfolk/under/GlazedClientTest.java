package dev.clayfolk.under;

import dev.clayfolk.client.under.KilnScreen;
import java.util.List;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.equipment.ArmorType;

/**
 * Glazed armour as a player meets it. Stands show the six glazes on the four clays, pieces that are only dipped, and glazed pieces
 * that are worn out. Then by hand: a chestplate and a jar in the grid, the dipped piece through the kiln, what it says of itself.
 * Then worn: cobalt shouts at a husk, tenmoku sets a husk alight and stands in fire, celadon heals in a pool.
 */
public final class GlazedClientTest extends UnderPlay {
    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    private static ItemStack piece(Armour.Set set, int i, Glaze glaze, float wear, boolean fired) {
        ItemStack s = new ItemStack(set.piece(Armour.PIECES[i]));
        s.setDamageValue(Math.round(s.getMaxDamage() * wear));
        return fired ? Glazed.glazed(s, glaze) : Glazed.dip(s, glaze);
    }

    private void stand(double x, double z, Armour.Set set, Glaze glaze, float wear, boolean fired) {
        server.runOnServer(s -> {
            ArmorStand stand = new ArmorStand(s.overworld(), at.getX() + x, at.getY(), at.getZ() + z);
            stand.setYRot(0);
            for (int i = 0; i < 4; i++) stand.setItemSlot(SLOTS[i], piece(set, i, glaze, wear, fired));
            s.overworld().addFreshEntity(stand);
        });
    }

    private void wear(Glaze glaze) {
        server.runOnServer(s -> {
            for (int i = 0; i < 4; i++) me(s).setItemSlot(SLOTS[i], piece(Armour.UMBER, i, glaze, 0, true));
            me(s).setHealth(20);
            me(s).removeAllEffects();
        });
        game.waitTicks(15);
    }

    private Husk husk(double x, double z) {
        return ask(s -> {
            Husk h = EntityTypes.HUSK.create(s.overworld(), EntitySpawnReason.COMMAND);
            h.snapTo(at.getX() + x, at.getY(), at.getZ() + z, 180, 0);
            h.setPersistenceRequired();
            for (EquipmentSlot slot : SLOTS) h.setItemSlot(slot, ItemStack.EMPTY);
            s.overworld().addFreshEntity(h);
            return h;
        });
    }

    private void behind() {
        game.getInput().pressKey(o -> o.keyTogglePerspective);
        game.waitTicks(3);
    }

    @Override
    void play() {
        fill(-6, 0, -10, 20, 20, 12, "air");
        fill(-5, -1, -9, 19, -1, 11, "minecraft:smooth_stone");
        run("gamerule natural_health_regeneration false");
        // In front the six glazes, each on another clay. Behind them two that are only dipped, and two that are glazed and worn out.
        Glaze[] glazes = Glaze.values();
        for (int g = 0; g < 6; g++) stand(0.5 + g * 1.7, -1.5, Armour.ALL.get(g % 4), glazes[g], 0, true);
        stand(0.5, -4.5, Armour.UMBER, Glaze.CELADON, 0, false);
        stand(2.2, -4.5, Armour.PORCELAIN, Glaze.COBALT, 0, false);
        stand(5.6, -4.5, Armour.GROG, Glaze.TENMOKU, 0.9f, true);
        stand(7.3, -4.5, Armour.PORCELAIN, Glaze.LUSTRE, 0.5f, true);
        stand(9.0, -4.5, Armour.IRONCLAY, Glaze.CRACKLE, 0.5f, true);
        game.waitTicks(20);
        look(4.75, 2.0, 4.2, 4.75, 1.0, -1.5);
        shot("glazed-stands");
        look(2.2, 1.7, 1.6, 2.2, 1.1, -1.5);
        shot("glazed-celadon-tenmoku-cobalt");
        look(7.3, 1.7, 1.6, 7.3, 1.1, -1.5);
        shot("glazed-ash-crackle-lustre");
        look(7.3, 1.9, 1.2, 7.3, 1.0, -4.5);
        shot("glazed-worn-out");
        look(1.35, 1.7, -1.9, 1.35, 1.1, -4.5);
        shot("glazed-only-dipped");
        look(4.75, 1.9, -5.2, 4.75, 1.1, -1.5);
        shot("glazed-behind");

        // By hand: a chestplate of umber and a jar of cobalt in the grid.
        run("gamemode survival @a");
        run("clear @a");
        Item chest = Armour.UMBER.piece(ArmorType.CHESTPLATE);
        server.runOnServer(s -> {
            me(s).getInventory().setItem(0, new ItemStack(chest));
            me(s).getInventory().setItem(1, new ItemStack(Glaze.COBALT.jar(), 2));
            me(s).getInventory().setItem(2, new ItemStack(Items.COAL, 8));
            for (int g = 0; g < 6; g++) me(s).getInventory().setItem(9 + g, piece(Armour.ALL.get(g % 4), g % 4, glazes[g], 0, true));
            for (int g = 0; g < 6; g++) me(s).getInventory().setItem(18 + g, piece(Armour.ALL.get(g % 4), g % 4, glazes[g], 0, false));
            for (int g = 0; g < 6; g++) me(s).getInventory().setItem(27 + g, piece(Armour.ALL.get((g + 1) % 4), (g + 2) % 4, glazes[g], 0.9f, true));
        });
        set(12, 0, -2, "clayfolk:kiln[facing=south]");
        BlockPos kiln = at.offset(12, 0, -2);
        stand(12.5, 0, 0.5, 12.5, 0.6, -1.5);
        game.setScreen(() -> new InventoryScreen(net.minecraft.client.Minecraft.getInstance().player));
        game.waitTicks(5);
        game.takeScreenshot("glazed-pack");
        // Slots 1 to 4 are the grid, 0 what comes out, and 36 the first of the belt.
        click(36, 0, ContainerInput.PICKUP);
        click(1, 0, ContainerInput.PICKUP);
        click(37, 0, ContainerInput.PICKUP);
        click(2, 1, ContainerInput.PICKUP);
        click(37, 0, ContainerInput.PICKUP);
        game.waitTicks(5);
        game.takeScreenshot("glazed-dip");
        click(0, 0, ContainerInput.QUICK_MOVE);
        game.waitTicks(5);
        game.setScreen(() -> null);
        game.waitTicks(5);
        check(ask(s -> me(s).getInventory().hasAnyMatching(i -> i.is(chest) && Glazed.dipped(i) == Glaze.COBALT) && me(s).getInventory().countItem(Glaze.COBALT.jar()) == 1), "a chestplate and a jar in the grid did not make a dipped chestplate and use one jar up");
        int dippedAt = ask(s -> {
            for (int i = 0; i < 36; i++) if (Glazed.dipped(me(s).getInventory().getItem(i)) == Glaze.COBALT && me(s).getInventory().getItem(i).is(chest)) return i;
            return -1;
        });
        List<String> dippedSays = game.computeOnClient(mc -> mc.player.getInventory().getItem(dippedAt).getTooltipLines(Item.TooltipContext.of(mc.level), mc.player, TooltipFlag.NORMAL).stream().map(Component::getString).toList());
        check(dippedSays.contains("Dipped in Cobalt Glaze. Fire it in a kiln") && !dippedSays.stream().anyMatch(l -> l.contains("Dyed") || l.contains("shouts")), "a dipped chestplate says " + dippedSays);

        // Through the kiln. The dipped piece is put where it stood at first, so that a click sends it in.
        server.runOnServer(s -> {
            ItemStack dipped = me(s).getInventory().getItem(dippedAt).copy();
            me(s).getInventory().setItem(dippedAt, ItemStack.EMPTY);
            me(s).getInventory().setItem(0, dipped);
        });
        game.waitTicks(5);
        game.getInput().pressKey(o -> o.keyUse);
        for (int i = 0; !game.computeOnClient(mc -> mc.gui.screen() instanceof KilnScreen); i++) {
            check(i < 40, "the kiln did not open");
            game.waitTicks(2);
        }
        game.waitTicks(5);
        // The kiln's three places come first, then the pack's three rows, then the belt.
        quick(30);
        quick(32);
        game.waitTicks(10);
        check(ask(s -> s.overworld().getBlockEntity(kiln) instanceof KilnEntity k && Glazed.dipped(k.getItem(KilnEntity.IN)) == Glaze.COBALT && k.lit()), "a click did not put the dipped chestplate in the kiln and light it");
        game.takeScreenshot("glazed-kiln-lit");
        // A play test's clock cannot be hurried, so the kiln is told that the time has passed.
        server.runOnServer(s -> {
            KilnEntity k = (KilnEntity) s.overworld().getBlockEntity(kiln);
            for (int i = 0; i < Baking.FIRING - 30; i++) k.tick(s.overworld(), kiln, s.overworld().getBlockState(kiln));
        });
        until(200, s -> s.overworld().getBlockEntity(kiln) instanceof KilnEntity k && Glazed.of(k.getItem(KilnEntity.OUT)) == Glaze.COBALT, "for the firing to end");
        game.waitTicks(10);
        game.takeScreenshot("glazed-kiln-done");
        quick(KilnEntity.OUT);
        game.waitTicks(5);
        game.setScreen(() -> null);
        game.waitTicks(5);
        int firedAt = ask(s -> {
            for (int i = 0; i < 36; i++) if (Glazed.of(me(s).getInventory().getItem(i)) == Glaze.COBALT && me(s).getInventory().getItem(i).is(chest)) return i;
            return -1;
        });
        check(firedAt >= 0, "the glazed chestplate did not come out by a click");
        List<String> says = game.computeOnClient(mc -> mc.player.getInventory().getItem(firedAt).getTooltipLines(Item.TooltipContext.of(mc.level), mc.player, TooltipFlag.NORMAL).stream().map(Component::getString).toList());
        dev.clayfolk.Clayfolk.LOG.info("Glazed client test: a dipped chestplate says {}, a glazed one {}", dippedSays, says);
        check(says.contains("Cobalt Glaze") && says.contains("Harmed, it shouts, and those about you stand stunned") && says.contains("+6 Armor") && !says.stream().anyMatch(l -> l.contains("Dyed") || l.contains("Dipped")), "a glazed chestplate says " + says);

        // Worn. Cobalt: a husk strikes, the armour shouts, and the husk stands stunned.
        run("clear @a");
        fill(11, 0, -3, 13, 1, -1, "air");
        wear(Glaze.COBALT);
        stand(2.5, 0, 6.5, 2.5, 1.62, 12);
        Husk first = husk(2.5, 8.3);
        until(200, s -> first.hasEffect(MobEffects.SLOWNESS), "for the armour to shout at the husk");
        game.waitTicks(4);
        game.takeScreenshot("glazed-cobalt-shout");
        check(game.computeOnClient(mc -> mc.player.getCooldowns().isOnCooldown(mc.player.getItemBySlot(EquipmentSlot.CHEST))), "the chestplate does not show that it has shouted");
        float after = ask(s -> me(s).getHealth());
        game.waitTicks(60);
        check(ask(s -> me(s).getHealth()) == after, "a stunned husk still hurts");
        server.runOnServer(s -> first.discard());

        // Tenmoku: the husk that strikes burns. Then a fire to stand in, which does nothing.
        wear(Glaze.TENMOKU);
        Husk second = husk(2.5, 8.3);
        until(200, s -> second.getRemainingFireTicks() > 0, "for the husk to burn");
        game.waitTicks(4);
        game.takeScreenshot("glazed-tenmoku-burns");
        server.runOnServer(s -> second.discard());
        set(8, -1, 7, "minecraft:netherrack");
        set(8, 0, 7, "minecraft:fire");
        server.runOnServer(s -> me(s).setHealth(20));
        stand(8.5, 0, 7.5, 8.5, 1.62, 12);
        game.waitTicks(60);
        check(ask(s -> me(s).getHealth()) == 20 && ask(s -> me(s).hurtTime) == 0, "somebody in four pieces of tenmoku has " + ask(s -> me(s).getHealth()) + " after three seconds in a fire");
        behind();
        behind();
        shot("glazed-tenmoku-in-fire");
        behind();
        set(8, 0, 7, "air");

        // Celadon: a pool one deep, and half of one's health gone.
        fill(13, -1, 6, 15, -1, 8, "minecraft:water");
        wear(Glaze.CELADON);
        server.runOnServer(s -> me(s).setHealth(10));
        stand(14.5, -1, 7.5, 14.5, 1.62, 12);
        game.waitTicks(Glazed.HEALS_EVERY * 2);
        float healed = ask(s -> me(s).getHealth()) - 10;
        check(healed >= 7 * Glazed.HEALS && healed <= 9 * Glazed.HEALS, "four pieces of celadon healed " + healed + " in eight seconds in a pool");
        behind();
        behind();
        shot("glazed-celadon-in-water");
        behind();
    }

    private void click(int slot, int button, ContainerInput how) {
        game.runOnClient(mc -> mc.gameMode.handleContainerInput(mc.player.inventoryMenu.containerId, slot, button, how, mc.player));
        game.waitTicks(3);
    }

    private void quick(int slot) {
        game.runOnClient(mc -> mc.gameMode.handleContainerInput(mc.player.containerMenu.containerId, slot, 0, ContainerInput.QUICK_MOVE, mc.player));
        game.waitTicks(3);
    }
}

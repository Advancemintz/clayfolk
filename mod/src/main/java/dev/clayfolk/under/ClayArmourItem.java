package dev.clayfolk.under;

import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.equipment.EquipmentAsset;
import net.minecraft.world.item.equipment.Equippable;
import org.jspecify.annotations.Nullable;

/** A piece of armour of clay. As it wears it looks cracked, in the hand and on the body. A piece of first clay mends itself on clay. */
public final class ClayArmourItem extends Item {
    public final Armour.Set set;

    ClayArmourItem(Armour.Set set, Properties properties) {
        super(properties);
        this.set = set;
    }

    /** 0 whole, 1 cracked, 2 crazed. */
    public static int look(ItemStack piece) {
        int max = piece.getMaxDamage();
        return max <= 0 ? 0 : Math.min(2, piece.getDamageValue() * 3 / max);
    }

    /**
     * How a piece looks when worn is written on the piece itself, so it is set right here whenever the wear has passed a third.
     * Nothing is written while the look is right, which is nearly always.
     */
    @Override
    public void inventoryTick(ItemStack piece, ServerLevel level, Entity owner, @Nullable EquipmentSlot slot) {
        Glazed.tick(piece, level, owner, slot);
        if (set.mendsItself) Armour.mend(piece, level, owner, slot);
        Equippable now = piece.get(DataComponents.EQUIPPABLE);
        if (now == null) return;
        ResourceKey<EquipmentAsset> right = set.looks.get(look(piece));
        if (now.assetId().isPresent() && now.assetId().get() == right) return;
        piece.set(DataComponents.EQUIPPABLE, new Equippable(now.slot(), now.equipSound(), Optional.of(right), now.cameraOverlay(), now.allowedEntities(), now.dispensable(), now.swappable(), now.damageOnHurt(),
                now.equipOnInteract(), now.canBeSheared(), now.shearingSound()));
    }

    @Override
    @SuppressWarnings("deprecation")
    public void appendHoverText(ItemStack piece, TooltipContext context, TooltipDisplay display, Consumer<Component> lines, TooltipFlag flag) {
        Glaze glaze = Glazed.of(piece), dipped = Glazed.dipped(piece);
        // Its glaze, in the glaze's own colour, and what that does. A dark glaze is said in a lighter shade, so that it can be read.
        if (glaze != null) {
            lines.accept(Component.translatable("item.clayfolk.glaze." + glaze.key).withColor(readable(glaze.color)));
            lines.accept(Component.translatable("item.clayfolk.glazed." + glaze.key).withStyle(ChatFormatting.BLUE));
            lines.accept(Component.translatable("item.clayfolk.glazed.pieces").withStyle(ChatFormatting.GRAY));
        } else if (dipped != null) {
            lines.accept(Component.translatable("item.clayfolk.glazed.dipped", Component.translatable("item.clayfolk.glaze." + dipped.key)).withStyle(ChatFormatting.GRAY));
        }
        if (set == Armour.GROG) lines.accept(Component.translatable("item.clayfolk.grog_armour.eases").withStyle(ChatFormatting.BLUE));
        if (set.sharp) lines.accept(Component.translatable("item.clayfolk.kaolin_armour.shards").withStyle(ChatFormatting.BLUE));
        if (set.mendsItself) lines.accept(Component.translatable("item.clayfolk.first_clay_armour.mends_itself").withStyle(ChatFormatting.BLUE));
        lines.accept(Component.translatable("item.clayfolk.clay_armour.mends", Component.translatable(set.clay.ball.getDescriptionId())).withStyle(ChatFormatting.GRAY));
    }

    private static int readable(int colour) {
        int r = colour >> 16 & 255, g = colour >> 8 & 255, b = colour & 255;
        if (Math.max(r, Math.max(g, b)) >= 150) return colour;
        return Math.min(255, r + 110) << 16 | Math.min(255, g + 110) << 8 | Math.min(255, b + 110);
    }
}

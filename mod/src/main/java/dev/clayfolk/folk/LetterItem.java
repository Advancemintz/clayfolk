package dev.clayfolk.folk;

import dev.clayfolk.Clayfolk;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;

/** A letter for you to carry. It points the way while you hold it, and crouching breaks the seal. */
public final class LetterItem extends Item {
    /** Shows what it says. Set on clients only. */
    public static Consumer<Letter> reader = l -> {};

    public LetterItem(Properties properties) {
        super(properties);
    }

    public static ItemStack stack(Letter letter) {
        ItemStack stack = new ItemStack(FolkContent.LETTER);
        write(stack, letter);
        return stack;
    }

    private static void write(ItemStack stack, Letter letter) {
        stack.set(FolkContent.LETTER_DATA, letter);
        if (letter.opened()) stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(List.of(), List.of(), List.of("open"), List.of()));
    }

    public static Letter letter(ItemStack stack) {
        return stack.getOrDefault(FolkContent.LETTER_DATA, Letter.BLANK);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> out, TooltipFlag flag) {
        Letter l = letter(stack);
        out.accept(Component.translatable("tooltip.clayfolk.letter.from", l.from().name()).withStyle(ChatFormatting.GRAY));
        out.accept(Component.translatable("tooltip.clayfolk.letter.to", l.to().name()).withStyle(ChatFormatting.GRAY));
        out.accept(Component.translatable(l.opened() ? "tooltip.clayfolk.letter.opened" : "tooltip.clayfolk.letter.sealed").withStyle(ChatFormatting.DARK_GRAY));
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        Letter l = letter(stack);
        if (!l.opened() && !player.isShiftKeyDown()) {
            if (player instanceof ServerPlayer p) p.sendOverlayMessage(Component.translatable("message.clayfolk.letter.sealed", l.to().name()));
            return InteractionResult.SUCCESS;
        }
        if (level.isClientSide()) {
            reader.accept(l);
        } else if (!l.opened()) {
            write(stack, l.broken());
            if (player instanceof ServerPlayer p) Found.mark(p, "nosy");
            level.playSound(null, player.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1, 0.8f);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public void inventoryTick(ItemStack stack, ServerLevel level, Entity owner, EquipmentSlot slot) {
        if (!(owner instanceof ServerPlayer player) || level.getGameTime() % 20 != 0 || slot != EquipmentSlot.MAINHAND && slot != EquipmentSlot.OFFHAND) return;
        Letter l = letter(stack);
        // They may have moved since it was written.
        BlockPos to = Clayfolk.cities().whereabouts(l.to().city());
        if (to == null || level.dimension() != Level.OVERWORLD) return;
        int far = (int) Math.hypot(to.getX() + 0.5 - player.getX(), to.getZ() + 0.5 - player.getZ());
        if (far > 8) player.sendOverlayMessage(Component.translatable("message.clayfolk.letter.way", l.to().name(), CompanionItem.arrow(player, to), far));
    }
}

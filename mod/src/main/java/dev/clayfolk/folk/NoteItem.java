package dev.clayfolk.folk;

import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;

/** What an interpreter has written for a player. See {@link Note}. */
public final class NoteItem extends Item {
    /** Shows what it says. Set on clients only. */
    public static Consumer<Note> reader = n -> {};

    public NoteItem(Properties properties) {
        super(properties);
    }

    public static ItemStack stack(Note note) {
        ItemStack stack = new ItemStack(FolkContent.NOTE);
        stack.set(FolkContent.NOTE_DATA, note);
        return stack;
    }

    public static Note note(ItemStack stack) {
        return stack.getOrDefault(FolkContent.NOTE_DATA, Note.BLANK);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> out, TooltipFlag flag) {
        Note n = note(stack);
        out.accept(Component.translatable("tooltip.clayfolk.note", n.writer(), n.home()).withStyle(ChatFormatting.GRAY));
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (level.isClientSide()) reader.accept(note(player.getItemInHand(hand)));
        else if (player instanceof ServerPlayer p) {
            Found.mark(p, "note");
            level.playSound(null, player.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.8f, 1.3f);
        }
        return InteractionResult.SUCCESS;
    }
}

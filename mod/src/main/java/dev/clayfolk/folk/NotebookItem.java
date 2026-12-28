package dev.clayfolk.folk;

import dev.clayfolk.Clayfolk;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** Notes about the clay people. Whoever opens it reads what they have seen themselves. */
public final class NotebookItem extends Item {
    public NotebookItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer p) {
            ItemStack stack = p.getItemInHand(hand);
            stack.set(DataComponents.WRITTEN_BOOK_CONTENT, Clayfolk.cities().notes(p));
            p.containerMenu.broadcastChanges(); // or the player would open it before knowing what is in it
            p.openItemGui(stack, hand);
        }
        return InteractionResult.SUCCESS;
    }

    /** The sound of writing, for those who have it with them. */
    static void scribble(ServerPlayer p) {
        if (!p.getInventory().contains(s -> s.is(FolkContent.NOTEBOOK))) return;
        p.level().playSound(null, p.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.4f, 1.3f);
    }
}

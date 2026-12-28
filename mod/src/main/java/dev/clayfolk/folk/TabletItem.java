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

/** Remembers what its bearer had learned when they fell, for whoever reads it. */
public final class TabletItem extends Item {
    public TabletItem(Properties properties) {
        super(properties);
    }

    /** Points of experience written on it. */
    public static int learned(ItemStack stack) {
        return stack.getOrDefault(FolkContent.LEARNED, 0);
    }

    /** Everything from the start to this level and a part of the next. */
    static int points(Player p) {
        int n = p.experienceLevel;
        double all = n <= 16 ? n * n + 6 * n : n <= 31 ? 2.5 * n * n - 40.5 * n + 360 : 4.5 * n * n - 162.5 * n + 2220;
        return (int) Math.min(Integer.MAX_VALUE / 2, all + Math.round(p.experienceProgress * p.getXpNeededForNextLevel()));
    }

    /** They are about to fall. A blank one takes down all they knew, and nothing of that is left lying about. */
    public static void fallen(ServerPlayer p) {
        int all = points(p);
        if (all == 0 || p.isSpectator()) return;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            ItemStack stack = p.getInventory().getItem(i);
            if (!stack.is(FolkContent.MEMORY_TABLET) || learned(stack) > 0) continue;
            stack.set(FolkContent.LEARNED, all);
            p.setExperienceLevels(0);
            p.setExperiencePoints(0);
            return;
        }
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return learned(stack) > 0;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> out, TooltipFlag flag) {
        out.accept((learned(stack) > 0 ? Component.translatable("tooltip.clayfolk.tablet.full", learned(stack)) : Component.translatable("tooltip.clayfolk.tablet")).withStyle(ChatFormatting.GRAY));
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        int all = learned(stack);
        if (all == 0) return InteractionResult.PASS;
        if (player instanceof ServerPlayer p) {
            p.giveExperiencePoints(all);
            // Adding it up level by level can end a hair short of the next one.
            if (p.experienceProgress > 0.999f) p.giveExperiencePoints(1);
            stack.shrink(1); // even in creative, or it could be read again and again
            level.playSound(null, p.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.8f, 0.8f);
        }
        return InteractionResult.SUCCESS;
    }
}

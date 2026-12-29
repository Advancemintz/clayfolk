package dev.clayfolk.folk;

import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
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

/** Pressed onto the companion in your other hand, it makes a champion of them. */
public final class ChampionClayItem extends Item {
    public ChampionClayItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> out, TooltipFlag flag) {
        out.accept(Component.translatable("tooltip.clayfolk.champion_clay").withStyle(ChatFormatting.GRAY));
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack other = player.getItemInHand(hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
        if (!other.is(FolkContent.COMPANION) || CompanionItem.rider(other).champion() || CompanionItem.rider(other).baked()) return InteractionResult.PASS;
        if (level instanceof ServerLevel server) {
            Rider r = CompanionItem.rider(other).crowned();
            other.set(FolkContent.RIDER, r);
            player.getItemInHand(hand).consume(1, player);
            server.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, player.getX(), player.getY(1), player.getZ(), 20, 0.4, 0.3, 0.4, 0.1);
            server.playSound(null, player.blockPosition(), SoundEvents.ANVIL_USE, SoundSource.PLAYERS, 0.6f, 1.6f);
            if (player instanceof ServerPlayer p) p.sendOverlayMessage(Component.translatable("message.clayfolk.champion", r.name()));
        }
        return InteractionResult.SUCCESS;
    }
}

package dev.clayfolk.mini;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Prediction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * Hit a mini block to take out one piece. Use it with something in the other
 * hand to split a block into 64 pieces, change the shape of pieces, or, while
 * sneaking, press 64 pieces back into a block.
 */
public final class ChiselItem extends Item {
    /** Ticks between pieces while the button is held. */
    private static final int SWING = 5;

    public ChiselItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        ItemStack other = player.getOffhandItem();
        ItemStack made;
        int cost;
        if (other.is(MiniContent.PIECE_ITEM)) {
            Piece piece = PieceItem.piece(other);
            if (player.isSecondaryUseActive()) {
                cost = PieceGrid.CELLS;
                if (other.getCount() < cost) {
                    if (level.isClientSide()) player.sendOverlayMessage(Component.translatable("message.clayfolk.need_pieces", cost));
                    return InteractionResult.FAIL;
                }
                made = new ItemStack(piece.material());
            } else {
                cost = other.getCount();
                made = PieceItem.stack(piece.withShape(piece.shape().next()), cost);
            }
        } else if (other.getItem() instanceof BlockItem item && Piece.canBeMadeFrom(item.getBlock())) {
            cost = 1;
            made = PieceItem.stack(new Piece(item.getBlock(), Shape.CUBE), PieceGrid.CELLS);
        } else {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide()) {
            // Always paid for, even in creative, so clay and stone add up.
            other.shrink(cost);
            if (player.getOffhandItem().isEmpty()) {
                player.setItemInHand(InteractionHand.OFF_HAND, made);
            } else {
                player.getInventory().placeItemBackInInventory(made, Prediction.SERVER_ONLY);
            }
        }
        level.playSound(player, player.blockPosition(), SoundEvents.UI_STONECUTTER_TAKE_RESULT, SoundSource.PLAYERS, 0.6f, 1.2f);
        return InteractionResult.SUCCESS;
    }

    /** Called when a mini block is hit with the chisel, on both sides. */
    static InteractionResult hit(Player player, Level level, InteractionHand hand, BlockPos pos) {
        if (!player.getItemInHand(hand).is(MiniContent.CHISEL) || player.isSpectator()
                || !(level.getBlockEntity(pos) instanceof MiniBlockEntity mini)) {
            return InteractionResult.PASS;
        }
        ItemStack chisel = player.getItemInHand(hand);
        if (level.isClientSide() || player.getCooldowns().isOnCooldown(chisel)) return InteractionResult.SUCCESS;
        if (level.mayInteract(player, pos) && player.getAbilities().mayBuild
                && player.pick(player.blockInteractionRange() + 1, 1, false) instanceof BlockHitResult hit
                && hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(pos)
                && remove(level, mini, Cell.hit(level, hit), player)) {
            player.getCooldowns().addCooldown(chisel, SWING);
            if (player instanceof net.minecraft.server.level.ServerPlayer p) dev.clayfolk.Clayfolk.cities().broken(p, pos, false, null);
        }
        return InteractionResult.SUCCESS;
    }

    /** Takes one piece out and drops it, unless the player is in creative. */
    public static boolean remove(Level level, MiniBlockEntity mini, Cell cell, Player player) {
        if (!cell.block().equals(mini.getBlockPos())) return false;
        Piece piece = mini.grid().get(cell.x(), cell.y(), cell.z());
        if (piece == null) return false;
        level.levelEvent(null, LevelEvent.PARTICLES_DESTROY_BLOCK, cell.block(), Block.getId(piece.material().defaultBlockState()));
        MiniBlock.claim(level, cell.block());
        mini.setGrid(mini.grid().with(cell.x(), cell.y(), cell.z(), null));
        if (!player.hasInfiniteMaterials()) Block.popResource(level, cell.block(), PieceItem.stack(piece, 1));
        return true;
    }
}

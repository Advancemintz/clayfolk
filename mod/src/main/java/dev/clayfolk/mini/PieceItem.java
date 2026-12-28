package dev.clayfolk.mini;

import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.sounds.BlockSoundSet;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/** Quarter-size pieces of one material, placed one at a time. */
public final class PieceItem extends Item {
    static final Piece DEFAULT = new Piece(Blocks.CLAY, Shape.CUBE);

    public PieceItem(Properties properties) {
        super(properties);
    }

    public static ItemStack stack(Piece piece, int count) {
        ItemStack stack = new ItemStack(MiniContent.PIECE_ITEM, count);
        stack.set(MiniContent.PIECE, piece.loose());
        return stack;
    }

    public static Piece piece(ItemStack stack) {
        return stack.getOrDefault(MiniContent.PIECE, DEFAULT);
    }

    @Override
    public Component getName(ItemStack stack) {
        Piece p = piece(stack);
        return Component.translatable("item.clayfolk.piece." + p.shape().word(), p.material().getName());
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null) return InteractionResult.PASS;
        BlockHitResult hit = new BlockHitResult(context.getClickLocation(), context.getClickedFace(), context.getClickedPos(), context.isInside());
        Level level = context.getLevel();
        Cell cell = Cell.beside(level, hit);
        ItemStack stack = context.getItemInHand();
        Piece piece = facing(piece(stack), player, hit, cell);
        if (!player.mayUseItemAt(cell.block(), context.getClickedFace(), stack) || !level.mayInteract(player, cell.block())
                || !place(level, cell, piece)) {
            return InteractionResult.FAIL;
        }
        BlockSoundSet sound = piece.material().defaultBlockState().getSounds(level);
        if (level instanceof net.minecraft.server.level.ServerLevel s) dev.clayfolk.city.Placed.add(s, cell.block());
        sound.placeSound().ifPresent(s ->
                level.playSound(player, cell.block(), s, SoundSource.BLOCKS, sound.volume() / 2, sound.pitch() * 1.4f));
        stack.consume(1, player);
        return InteractionResult.SUCCESS;
    }

    /** Turned to suit whoever puts it there. */
    private static Piece facing(Piece piece, Player player, BlockHitResult hit, Cell cell) {
        double up = (hit.getLocation().y - cell.block().getY()) * PieceGrid.SIZE - cell.y();
        boolean high = hit.getDirection() == Direction.DOWN || hit.getDirection() != Direction.UP && up > 0.5;
        return piece.withShape(piece.shape().placed(player.getDirection(), high));
    }

    /** Puts a piece in an empty cell. False if something is in the way. */
    public static boolean place(Level level, Cell cell, Piece piece) {
        BlockState there = level.getBlockState(cell.block());
        boolean mini = there.is(MiniContent.MINI_BLOCK);
        if (!level.isInWorldBounds(cell.block()) || (!mini && !(there.canBeReplaced() && there.getFluidState().isEmpty()))) return false;
        PieceGrid grid = mini && level.getBlockEntity(cell.block()) instanceof MiniBlockEntity e ? e.grid() : PieceGrid.EMPTY;
        if (grid.get(cell.x(), cell.y(), cell.z()) != null) return false;
        PieceGrid one = PieceGrid.EMPTY.with(cell.x(), cell.y(), cell.z(), piece);
        if (!level.isUnobstructed(null, one.shape().move(cell.block()))) return false;
        if (level.isClientSide()) return true;
        if (!mini) level.setBlock(cell.block(), MiniContent.MINI_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
        if (!(level.getBlockEntity(cell.block()) instanceof MiniBlockEntity e)) return false;
        MiniBlock.claim(level, cell.block());
        e.setGrid(grid.with(cell.x(), cell.y(), cell.z(), piece));
        return true;
    }
}

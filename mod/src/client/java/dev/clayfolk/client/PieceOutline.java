package dev.clayfolk.client;

import dev.clayfolk.mini.Cell;
import dev.clayfolk.mini.MiniBlockEntity;
import dev.clayfolk.mini.MiniContent;
import dev.clayfolk.mini.Piece;
import dev.clayfolk.mini.PieceGrid;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.state.level.BlockOutlineRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * With the chisel or a piece in hand, the outline shows the one piece you aim
 * at. With anything else it shows them all, as a hit then breaks them all.
 */
public final class PieceOutline {
    private PieceOutline() {}

    static void register() {
        LevelExtractionEvents.AFTER_BLOCK_OUTLINE_EXTRACTION.register((context, hit) -> {
            Minecraft mc = Minecraft.getInstance();
            LevelRenderState state = context.levelState();
            BlockOutlineRenderState all = state.blockOutlineRenderState;
            if (all == null || mc.player == null) return;
            VoxelShape one = aimed(context.level(), hit, mc.player.getMainHandItem());
            if (one != null) state.blockOutlineRenderState = new BlockOutlineRenderState(all.pos(), all.isTranslucent(), all.highContrast(), one);
        });
    }

    /** The piece aimed at, inside its block, or null to leave the outline as it is. */
    public static @Nullable VoxelShape aimed(BlockGetter level, @Nullable HitResult hit, ItemStack held) {
        if (!held.is(MiniContent.CHISEL) && !held.is(MiniContent.PIECE_ITEM)) return null;
        if (!(hit instanceof BlockHitResult at) || at.getType() != HitResult.Type.BLOCK
                || !(level.getBlockEntity(at.getBlockPos()) instanceof MiniBlockEntity mini)) return null;
        Cell c = Cell.hit(level, at);
        Piece piece = c.block().equals(at.getBlockPos()) ? mini.grid().get(c.x(), c.y(), c.z()) : null;
        return piece == null ? null : PieceGrid.EMPTY.with(c.x(), c.y(), c.z(), piece).shape();
    }
}

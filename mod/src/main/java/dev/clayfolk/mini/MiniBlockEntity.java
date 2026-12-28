package dev.clayfolk.mini;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** Holds the pieces of one mini block. It never ticks. */
public final class MiniBlockEntity extends BlockEntity {
    private PieceGrid grid = PieceGrid.EMPTY;
    /** The faction whose wall it is part of, or -1. */
    private int guard = -1;

    public MiniBlockEntity(BlockPos pos, BlockState state) {
        super(MiniContent.MINI_BLOCK_ENTITY, pos, state);
    }

    public PieceGrid grid() {
        return grid;
    }

    public int guard() {
        return guard;
    }

    /** Makes it part of a faction's wall. Call before {@link #setGrid}, which tells the clients. */
    public void setGuard(int faction) {
        guard = faction;
        setChanged();
    }

    /** Changes the pieces. An empty grid removes the block. */
    public void setGrid(PieceGrid next) {
        grid = next;
        setChanged();
        if (level == null) return;
        if (next.isEmpty()) {
            level.removeBlock(worldPosition, false);
        } else {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_ALL);
        }
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        output.store("pieces", PieceGrid.CODEC, grid);
        if (guard >= 0) output.putInt("guard", guard);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        grid = input.read("pieces", PieceGrid.CODEC).orElse(PieceGrid.EMPTY);
        guard = input.getIntOr("guard", -1);
        if (level != null && level.isClientSide()) {
            // The block itself has not changed, so ask for a redraw.
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_ALL);
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderGetter.Provider registries) {
        return saveCustomOnly(registries);
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    /** Read by the model while chunks are drawn. */
    @Override
    public Object getRenderData() {
        return grid;
    }
}

package dev.clayfolk.mini;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A block made of up to 64 quarter-size pieces. */
public final class MiniBlock extends BaseEntityBlock {
    public MiniBlock(Properties properties) {
        super(properties);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new MiniBlockEntity(pos, state);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return level.getBlockEntity(pos) instanceof MiniBlockEntity mini && !mini.grid().isEmpty()
                ? mini.grid().shape() : Shapes.block();
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state) {
        return true;
    }

    /** Breaking the whole section returns every piece. */
    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        return params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof MiniBlockEntity mini
                ? stacks(mini.grid()) : List.of();
    }

    public static List<ItemStack> stacks(PieceGrid grid) {
        Map<Piece, Integer> counts = new LinkedHashMap<>();
        for (Piece p : grid.pieces()) counts.merge(p, 1, Integer::sum);
        List<ItemStack> out = new ArrayList<>();
        counts.forEach((piece, n) -> out.add(PieceItem.stack(piece, n)));
        return out;
    }

    @Override
    protected ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean includeData) {
        return level.getBlockEntity(pos) instanceof MiniBlockEntity mini && !mini.grid().isEmpty()
                ? PieceItem.stack(mini.grid().pieces().getFirst(), 1) : ItemStack.EMPTY;
    }
}

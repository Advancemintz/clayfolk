package dev.clayfolk.under;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.VegetationBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A thin reed of clay, as stands along the slip. */
public final class ReedBlock extends VegetationBlock {
    private static final VoxelShape SHAPE = box(3, 0, 3, 13, 14, 13);

    public ReedBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected boolean mayPlaceOn(BlockState state, BlockGetter level, BlockPos pos) {
        return state.is(Blocks.MUD) || state.is(Blocks.CLAY) || state.is(UnderContent.UMBER) || state.is(UnderContent.MARL) || state.is(UnderContent.STREAKED_CLAY) || super.mayPlaceOn(state, level, pos);
    }
}

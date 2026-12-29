package dev.clayfolk.under;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** A block of soft clay from below. Next to fire, lava or a lit kiln it slowly bakes hard, so a thing can be built soft and baked where it stands. */
public final class RawClayBlock extends Block {
    public RawClayBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        // The game comes by about once a minute, and every other time is in vain: two minutes or so for a block.
        if (!random.nextBoolean() || !Heat.beside(level, pos)) return;
        Block baked = Clays.baked(this);
        if (baked != null) level.setBlockAndUpdate(pos, baked.defaultBlockState());
    }
}

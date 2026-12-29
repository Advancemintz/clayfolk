package dev.clayfolk.under;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** Where clay from below comes up. Warm from the kilns far under it, so it steams. */
public final class SeepBlock extends Block {
    public SeepBlock(Properties properties) {
        super(properties);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (random.nextInt(6) != 0 || !level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty()) return;
        level.addParticle(ParticleTypes.CLOUD, pos.getX() + 0.2 + random.nextDouble() * 0.6, pos.getY() + 1.05, pos.getZ() + 0.2 + random.nextDouble() * 0.6, 0, 0.03 + random.nextDouble() * 0.03, 0);
    }
}

package dev.clayfolk.folk;

import dev.clayfolk.Clayfolk;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** The fire at the middle of every camp. Gifts are left here. */
public final class HearthBlock extends Block {
    private static final VoxelShape SHAPE = box(3, 0, 3, 13, 4, 13);

    public HearthBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (player instanceof ServerPlayer p) return Clayfolk.cities().offer(p, pos, stack) ? InteractionResult.SUCCESS : InteractionResult.TRY_WITH_EMPTY_HAND;
        return InteractionResult.TRY_WITH_EMPTY_HAND;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer p) Clayfolk.cities().showCard(p, pos);
        return InteractionResult.SUCCESS;
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        double x = pos.getX() + 0.5 + (random.nextDouble() - 0.5) * 0.25, z = pos.getZ() + 0.5 + (random.nextDouble() - 0.5) * 0.25;
        level.addParticle(ParticleTypes.SMALL_FLAME, x, pos.getY() + 0.3, z, 0, 0.01, 0);
        if (random.nextInt(3) == 0) level.addParticle(ParticleTypes.SMOKE, x, pos.getY() + 0.45, z, 0, 0.02, 0);
        if (random.nextInt(12) == 0) {
            level.playLocalSound(x, pos.getY(), z, SoundEvents.CAMPFIRE_CRACKLE, SoundSource.BLOCKS, 0.4f, 1.3f, false);
        }
    }
}

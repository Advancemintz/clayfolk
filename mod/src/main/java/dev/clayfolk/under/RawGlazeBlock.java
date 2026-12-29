package dev.clayfolk.under;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Raw glaze, as it lies in the pools of the grottos: thick, a little light of its own, and of one of three colours.
 * It does not run. Whoever wades into it is slowed. A glass bottle takes it up, one block to a bottle, and what
 * is taken is gone: a pool is not filled again.
 */
public final class RawGlazeBlock extends Block {
    /** The colours a pool can have. Which one it is makes no difference to what is made of it. */
    public enum Colour implements StringRepresentable {
        GREEN, BROWN, BLUE;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    public static final EnumProperty<Colour> COLOUR = EnumProperty.create("colour", Colour.class);
    private static final VoxelShape SHAPE = box(0, 0, 0, 16, 14, 16);

    public RawGlazeBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(COLOUR, Colour.GREEN));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(COLOUR);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    /** Glaze that lies against glaze is one pool. */
    @Override
    protected boolean skipRendering(BlockState state, BlockState neighbour, Direction direction) {
        return neighbour.is(this) || super.skipRendering(state, neighbour, direction);
    }

    @Override
    protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity, InsideBlockEffectApplier effects, boolean precise) {
        entity.makeStuckInBlock(state, new Vec3(0.5, 0.8, 0.5));
    }

    @Override
    protected InteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!held.is(Items.GLASS_BOTTLE)) return super.useItemOn(held, state, level, pos, player, hand, hit);
        level.playSound(player, pos, SoundEvents.BOTTLE_FILL, SoundSource.BLOCKS, 1, 0.7f);
        if (!level.isClientSide()) {
            player.awardStat(Stats.ITEM_USED.get(Items.GLASS_BOTTLE));
            player.setItemInHand(hand, ItemUtils.createFilledResult(held, player, new ItemStack(Glazing.RAW_GLAZE_BOTTLE)));
            level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
            level.gameEvent(player, GameEvent.FLUID_PICKUP, pos);
        }
        return InteractionResult.SUCCESS;
    }
}

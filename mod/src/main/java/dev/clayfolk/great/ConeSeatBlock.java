package dev.clayfolk.great;

import dev.clayfolk.under.Cones;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;

/**
 * A seat for a cone, in the wall by the door of the Great Kiln. It is empty, or holds one of the four: 1 the wet one,
 * 2 the shard one, 3 the ember one, 4 the white one. A cone that is set in it stays.
 */
public final class ConeSeatBlock extends Block {
    public static final IntegerProperty CONE = IntegerProperty.create("cone", 0, 4);

    ConeSeatBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(CONE, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(CONE);
    }

    /** Which of the four a thing in the hand is, from 1, or 0 if it is no cone. */
    public static int cone(ItemStack stack) {
        return Cones.ALL.indexOf(stack.getItem()) + 1;
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        int cone = cone(stack);
        if (cone == 0 || state.getValue(CONE) != 0) return InteractionResult.PASS;
        if (!(level instanceof ServerLevel server) || !(player instanceof ServerPlayer by)) return InteractionResult.SUCCESS;
        return Great.seat(server, pos, cone, by) ? consumed(stack, by) : InteractionResult.FAIL;
    }

    private static InteractionResult consumed(ItemStack stack, ServerPlayer by) {
        if (!by.isCreative()) stack.shrink(1);
        return InteractionResult.SUCCESS;
    }
}

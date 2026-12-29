package dev.clayfolk.folk;

import dev.clayfolk.Clayfolk;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A cloth with what they offer on one side and a space for what they want. */
public final class TradeMatBlock extends BaseEntityBlock {
    private static final VoxelShape SHAPE = box(1, 0, 3, 15, 2, 13);
    static final int LASTS = 2400;

    public TradeMatBlock(Properties properties) {
        super(properties);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new TradeMatEntity(pos, state);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof TradeMatEntity mat) || mat.done() || mat.offer().isEmpty()) return InteractionResult.PASS;
        ItemStack want = mat.want();
        if (!ItemStack.isSameItem(stack, want) || stack.getCount() < want.getCount()) return InteractionResult.TRY_WITH_EMPTY_HAND;
        if (player instanceof ServerPlayer p) {
            stack.consume(want.getCount(), p);
            // A mat in a town below is that town's, which is another simulation's business.
            if (mat.lasting()) Clayfolk.towns().traded(p, mat);
            else Clayfolk.cities().traded(p, mat);
            mat.finish();
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer p && level.getBlockEntity(pos) instanceof TradeMatEntity mat && !mat.done() && !mat.offer().isEmpty()) {
            p.sendOverlayMessage(Component.translatable("message.clayfolk.offer", mat.offer().getCount(), mat.offer().getHoverName(),
                    mat.want().getCount(), mat.want().getHoverName()));
        }
        return InteractionResult.SUCCESS;
    }

    /** Taking the mat takes what is on it. They notice. */
    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        return params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof TradeMatEntity mat && !mat.done() ? List.of(mat.offer().copy()) : List.of();
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (level.getBlockEntity(pos) instanceof TradeMatEntity mat && mat.lasting()) return;
        level.removeBlock(pos, false);
    }
}

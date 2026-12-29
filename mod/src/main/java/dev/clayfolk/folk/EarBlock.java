package dev.clayfolk.folk;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** An ear of clay set in a wall. It hears monsters and raiders long before they are there, tells whoever is home, and gives a signal. */
public final class EarBlock extends HorizontalDirectionalBlock {
    public static final BooleanProperty HEARS = BlockStateProperties.POWERED;
    /** How far it hears, how far those are whom it tells, and ticks between listening. */
    public static final int REACH = 40;
    private static final int TELLS = 48, LISTENS = 40;

    public EarBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(HEARS, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> all) {
        all.add(FACING, HEARS);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction side = context.getClickedFace().getAxis().isHorizontal() ? context.getClickedFace() : context.getHorizontalDirection().getOpposite();
        return defaultBlockState().setValue(FACING, side);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return switch (state.getValue(FACING)) {
            case SOUTH -> box(4, 2, 0, 12, 14, 4);
            case EAST -> box(0, 2, 4, 4, 14, 12);
            case WEST -> box(12, 2, 4, 16, 14, 12);
            default -> box(4, 2, 12, 12, 14, 16);
        };
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (!old.is(this)) level.scheduleTick(pos, this, LISTENS);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        level.scheduleTick(pos, this, LISTENS);
        LivingEntity near = nearest(level, pos);
        boolean hears = near != null;
        if (hears == state.getValue(HEARS)) return;
        level.setBlock(pos, state.setValue(HEARS, hears), Block.UPDATE_ALL);
        if (!hears) return;
        level.playSound(null, pos, SoundEvents.BELL_RESONATE, SoundSource.BLOCKS, 1.5f, 1.4f);
        level.sendParticles(ParticleTypes.NOTE, pos.getX() + 0.5, pos.getY() + 0.9, pos.getZ() + 0.5, 4, 0.3, 0.2, 0.3, 1);
        for (ServerPlayer p : level.players()) {
            if (!p.blockPosition().closerThan(pos, TELLS)) continue;
            p.sendOverlayMessage(Component.translatable("message.clayfolk.ear", near.getDisplayName(), CompanionItem.arrow(p, near.blockPosition()),
                    (int) p.distanceTo(near)).withStyle(ChatFormatting.RED));
        }
    }

    private static LivingEntity nearest(ServerLevel level, BlockPos pos) {
        LivingEntity best = null;
        double least = REACH * REACH;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(pos).inflate(REACH, 16, REACH), e -> e.isAlive() && foe(e))) {
            double d = e.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
            if (d < least) {
                least = d;
                best = e;
            }
        }
        return best;
    }

    /** Only those who came to fight. Guards and envoys are no trouble. */
    private static boolean foe(LivingEntity e) {
        return e instanceof Monster || e instanceof SoldierMob m && m.isFighting() && m.role != SoldierMob.Role.COMPANION || e instanceof GolemMob g && g.isAggressive();
    }

    @Override
    protected java.util.List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        return java.util.List.of(new ItemStack(this));
    }

    @Override
    protected boolean isSignalSource(BlockState state) {
        return true;
    }

    @Override
    protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction side) {
        return state.getValue(HEARS) ? 15 : 0;
    }
}

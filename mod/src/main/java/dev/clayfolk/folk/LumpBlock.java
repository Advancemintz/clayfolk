package dev.clayfolk.folk;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A lump of clay that is awake. It brings clay up from far below for about four days, into a chest beside it if there is one, and then it is only clay again. */
public final class LumpBlock extends Block {
    /** How tired it is. */
    public static final IntegerProperty TIRED = BlockStateProperties.AGE_15;
    /** Ticks for one ball of clay, and how many until it is a little more tired, on average. */
    private static final int TRIP = 400, TRIPS = 15;
    /** It does not dig for a heap that nobody takes away. */
    private static final int HEAP = 64;
    private static final VoxelShape SHAPE = box(3, 0, 3, 13, 9, 13);

    public LumpBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(TIRED, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> all) {
        all.add(TIRED);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (!old.is(this)) level.scheduleTick(pos, this, TRIP);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        level.scheduleTick(pos, this, TRIP);
        if (!store(level, pos, new ItemStack(Items.CLAY_BALL))) return;
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.CLAY.defaultBlockState()), pos.getX() + 0.5, pos.getY() + 0.1, pos.getZ() + 0.5, 8, 0.3, 0, 0.3, 0.05);
        level.playSound(null, pos, SoundEvents.SLIME_JUMP_SMALL, SoundSource.BLOCKS, 0.4f, 1.2f);
        if (random.nextInt(TRIPS) != 0) return;
        if (state.getValue(TIRED) < 15) {
            level.setBlock(pos, state.setValue(TIRED, state.getValue(TIRED) + 1), Block.UPDATE_CLIENTS);
            return;
        }
        level.setBlock(pos, Blocks.CLAY.defaultBlockState(), Block.UPDATE_ALL);
        level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.BLOCKS, 1, 0.6f);
    }

    /** Picked up, it is as tired as it was. */
    @Override
    protected java.util.List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        ItemStack out = new ItemStack(this);
        if (state.getValue(TIRED) > 0) out.set(DataComponents.BLOCK_STATE, BlockItemStateProperties.EMPTY.with(TIRED, state));
        return java.util.List.of(out);
    }

    private static boolean store(ServerLevel level, BlockPos pos, ItemStack ball) {
        for (Direction d : Direction.values()) {
            Container chest = HopperBlockEntity.getContainerAt(level, pos.relative(d));
            if (chest != null && HopperBlockEntity.addItem(null, chest, ball, null).isEmpty()) return true;
        }
        int lying = level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(4), i -> i.getItem().is(Items.CLAY_BALL)).stream().mapToInt(i -> i.getItem().getCount()).sum();
        if (lying >= HEAP) return false;
        popResource(level, pos, ball);
        return true;
    }
}

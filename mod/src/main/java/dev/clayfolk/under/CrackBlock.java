package dev.clayfolk.under;

import java.util.EnumMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The way down, as it looks from above: a block with a hole in one side, two pieces wide and three tall. Nothing
 * checks how big anybody is. Whoever fits in the hole goes through, and a player of the usual size does not fit.
 */
public final class CrackBlock extends Block {
    /** The side the hole is in. */
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    /** In pieces of a sixteenth: how wide the hole is, how tall, and how far in it goes. */
    static final int WIDE = 8, TALL = 12, DEEP = 12;
    private static final Map<Direction, VoxelShape> SOLID = new EnumMap<>(Direction.class), INSIDE = new EnumMap<>(Direction.class);

    static {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            SOLID.put(d, Shapes.join(Shapes.block(), hole(d, 0), BooleanOp.ONLY_FIRST));
            // A step in, so that nobody goes through by brushing past.
            INSIDE.put(d, hole(d, 4));
        }
    }

    public CrackBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    /** The hole in the side {@code d}, without the first {@code skip} sixteenths of it. */
    private static VoxelShape hole(Direction d, int skip) {
        double a = (16 - WIDE) / 2.0, b = 16 - a;
        return switch (d) {
            case SOUTH -> box(a, 0, 16 - DEEP, b, TALL, 16 - skip);
            case WEST -> box(skip, 0, a, DEEP, TALL, b);
            case EAST -> box(16 - DEEP, 0, a, 16 - skip, TALL, b);
            default -> box(a, 0, skip, b, TALL, DEEP);
        };
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> all) {
        all.add(FACING);
    }

    /** The hole looks at whoever sets it down. */
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SOLID.get(state.getValue(FACING));
    }

    @Override
    protected VoxelShape getEntityInsideCollisionShape(BlockState state, BlockGetter level, BlockPos pos, Entity entity) {
        return INSIDE.get(state.getValue(FACING));
    }

    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return false;
    }

    @Override
    protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity, InsideBlockEffectApplier effects, boolean precise) {
        if (entity instanceof ServerPlayer p) Travel.down(p, pos, state.getValue(FACING));
    }

    /** Warm air from below. */
    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (random.nextInt(5) != 0) return;
        Direction d = state.getValue(FACING);
        level.addParticle(ParticleTypes.WHITE_SMOKE, pos.getX() + 0.5 + d.getStepX() * 0.45, pos.getY() + 0.2 + random.nextDouble() * 0.4, pos.getZ() + 0.5 + d.getStepZ() * 0.45,
                d.getStepX() * 0.01, 0.01, d.getStepZ() * 0.01);
    }
}

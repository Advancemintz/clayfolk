package dev.clayfolk.under.boss;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A vent in the floor of the King's hall: a grate over his fire. Lit, it is hot as a kiln is, it glows, and whoever
 * stands on it takes {@link #HARM} and burns for {@link #BURNS} seconds. What fire does not harm, it does not harm.
 *
 * <p>Water puts it out: water or slip that stands or runs over it or against its side, a bottle of water that breaks
 * within four blocks, the Sponge, and rain. It never lights itself. Whoever lights it calls {@link #light}, and that
 * does nothing while water stands on it.
 *
 * <p>Nobody digs it out in survival and no piston moves it.
 */
public final class VentBlock extends Block {
    public static final BooleanProperty LIT = BlockStateProperties.LIT;
    /** What a lit one does to whoever stands on it, each time the game lets them be hurt, and for how many seconds they burn. */
    public static final float HARM = 2;
    public static final int BURNS = 3;
    /** Where water may be to put it out: over it and against its four sides. */
    private static final Direction[] WET = {Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST};

    public VentBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(LIT, false));
    }

    /** Whether this is a vent that burns. */
    public static boolean lit(BlockState state) {
        return state.getBlock() instanceof VentBlock && state.getValue(LIT);
    }

    /** Whether water stands or runs over this place or against it. */
    public static boolean wet(BlockGetter level, BlockPos pos) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (Direction d : WET) if (level.getFluidState(at.setWithOffset(pos, d)).is(FluidTags.WATER)) return true;
        return false;
    }

    /** Lights the vent here. Says whether it burns now: not if there is no vent, and not while water is on it. */
    public static boolean light(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof VentBlock)) return false;
        if (state.getValue(LIT)) return true;
        if (wet(level, pos)) return false;
        level.setBlockAndUpdate(pos, state.setValue(LIT, true));
        level.playSound(null, pos, SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 1, 0.7f);
        level.sendParticles(ParticleTypes.FLAME, pos.getX() + 0.5, pos.getY() + 1.1, pos.getZ() + 0.5, 12, 0.25, 0.2, 0.25, 0.02);
        return true;
    }

    /** Water has reached the vent here. Says whether it put a fire out. */
    public static boolean putOut(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (!lit(state)) return false;
        level.setBlockAndUpdate(pos, state.setValue(LIT, false));
        level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 1, 0.8f);
        level.sendParticles(ParticleTypes.CLOUD, pos.getX() + 0.5, pos.getY() + 1.2, pos.getZ() + 0.5, 16, 0.3, 0.3, 0.3, 0.03);
        return true;
    }

    /** Water has fallen about this point, from a bottle or a sponge. Every lit vent within {@code reach} blocks is out. Says how many. */
    public static int doused(ServerLevel level, Vec3 about, double reach) {
        int far = (int) Math.ceil(reach), out = 0;
        BlockPos middle = BlockPos.containing(about);
        if (!level.hasChunksAt(middle.offset(-far, -far, -far), middle.offset(far, far, far))) return 0;
        for (BlockPos at : BlockPos.betweenClosed(middle.offset(-far, -far, -far), middle.offset(far, far, far))) {
            if (at.distToCenterSqr(about) <= reach * reach && putOut(level, at)) out++;
        }
        return out;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LIT);
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, @Nullable Orientation orientation, boolean moved) {
        if (level instanceof ServerLevel server && state.getValue(LIT) && wet(level, pos)) putOut(server, pos);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moved) {
        if (level instanceof ServerLevel server && state.getValue(LIT) && wet(level, pos)) putOut(server, pos);
    }

    /** The game comes by a lit one now and then, to see whether it rains on it. */
    @Override
    protected boolean isRandomlyTicking(BlockState state) {
        return state.getValue(LIT);
    }

    @Override
    protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (level.isRainingAt(pos.above()) || wet(level, pos)) putOut(level, pos);
    }

    /** Rain that falls on it. */
    @Override
    public void handlePrecipitation(BlockState state, Level level, BlockPos pos, Biome.Precipitation precipitation) {
        if (precipitation == Biome.Precipitation.RAIN && level instanceof ServerLevel server) putOut(server, pos);
    }

    @Override
    public void stepOn(Level level, BlockPos pos, BlockState state, Entity entity) {
        if (state.getValue(LIT) && entity instanceof LivingEntity && !entity.fireImmune()) {
            entity.hurt(level.damageSources().hotFloor(), HARM);
            entity.igniteForSeconds(BURNS);
        }
        super.stepOn(level, pos, state, entity);
    }

    /** Fire through the grate, and a little smoke. */
    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (!state.getValue(LIT)) return;
        double x = pos.getX() + 0.2 + random.nextDouble() * 0.6, z = pos.getZ() + 0.2 + random.nextDouble() * 0.6, y = pos.getY() + 1.02;
        level.addParticle(ParticleTypes.FLAME, x, y, z, 0, 0.03 + random.nextDouble() * 0.04, 0);
        if (random.nextInt(3) == 0) level.addParticle(ParticleTypes.LARGE_SMOKE, x, y + 0.2, z, 0, 0.05, 0);
        if (random.nextInt(4) == 0) level.addParticle(ParticleTypes.LAVA, x, y, z, 0, 0, 0);
        if (random.nextInt(12) == 0) level.playLocalSound(pos.getX() + 0.5, y, pos.getZ() + 0.5, SoundEvents.FIRE_AMBIENT, SoundSource.BLOCKS, 0.8f, 0.6f + random.nextFloat() * 0.3f, false);
    }
}

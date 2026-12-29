package dev.clayfolk.under.beast;

import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/**
 * An urnback that was baked. It pulls the kiln wagons. It is slow and very hard to stop: nothing pushes it, and it
 * takes a great deal of breaking. It goes for nobody who has not gone for it.
 *
 * <p>It can be told where to walk with {@link #walkTo}, and goes there in a straight line as far as the land lets it,
 * however far that is. One that has been told is somebody's, and stays.
 */
public final class KilnOx extends Baked {
    /** It has arrived when it is this near. */
    public static final double NEAR = 3;
    /** It walks this far at a time, and looks again. */
    private static final int HOP = 20;
    private @Nullable BlockPos to;

    public KilnOx(EntityType<? extends KilnOx> type, Level level) {
        super(type, level);
    }

    public static AttributeSupplier.Builder attributes() {
        return PathfinderMob.createMobAttributes().add(Attributes.MAX_HEALTH, 60).add(Attributes.MOVEMENT_SPEED, 0.13).add(Attributes.ATTACK_DAMAGE, 9).add(Attributes.ARMOR, 12)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1).add(Attributes.ATTACK_KNOCKBACK, 1.5).add(Attributes.STEP_HEIGHT, 1.1).add(Attributes.FOLLOW_RANGE, 32);
    }

    @Override
    protected boolean hostile() {
        return false;
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.5, true));
        goalSelector.addGoal(3, new Haul(this));
        goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.8));
        goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 6));
        goalSelector.addGoal(8, new RandomLookAroundGoal(this));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
    }

    /** Tells it where to walk, or with null to walk where it likes again. It remembers this. */
    public void walkTo(@Nullable BlockPos to) {
        this.to = to == null ? null : to.immutable();
    }

    /** Where it has been told to walk, or null. */
    public @Nullable BlockPos walksTo() {
        return to;
    }

    /** Whether it stands where it was told to walk. */
    public boolean arrived() {
        return to != null && distanceToSqr(to.getX() + 0.5, getY(), to.getZ() + 0.5) <= NEAR * NEAR;
    }

    @Override
    public boolean kept() {
        return to != null || super.kept();
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        output.storeNullable("walks_to", BlockPos.CODEC, to);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        to = input.read("walks_to", BlockPos.CODEC).orElse(null);
    }

    @Override
    protected @Nullable SoundEvent getAmbientSound() {
        return SoundEvents.RAVAGER_AMBIENT;
    }

    @Override
    public float getVoicePitch() {
        return 0.5f + random.nextFloat() * 0.1f;
    }

    @Override
    public int getAmbientSoundInterval() {
        return 400;
    }

    @Override
    protected void playStepSound(BlockPos pos, BlockState state) {
        playSound(SoundEvents.RAVAGER_STEP, 0.25f, 0.6f);
    }

    /** Walks to where it was told, a stretch at a time. */
    private static final class Haul extends Goal {
        private final KilnOx ox;
        private int again;

        Haul(KilnOx ox) {
            this.ox = ox;
            setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            return ox.to != null && !ox.arrived();
        }

        @Override
        public void start() {
            again = 0;
        }

        @Override
        public void stop() {
            ox.getNavigation().stop();
        }

        @Override
        public void tick() {
            if (--again > 0 && !ox.getNavigation().isDone()) return;
            again = adjustedTickDelay(40);
            double dx = ox.to.getX() + 0.5 - ox.getX(), dz = ox.to.getZ() + 0.5 - ox.getZ(), far = Math.sqrt(dx * dx + dz * dz), step = Math.min(far, HOP);
            int x = (int) Math.floor(ox.getX() + dx / far * step), z = (int) Math.floor(ox.getZ() + dz / far * step);
            if (!ox.level().isLoaded(new BlockPos(x, ox.getBlockY(), z))) return;
            // The last stretch goes to the spot itself. Before that the ground decides how high.
            int y = step < HOP ? ox.to.getY() : ox.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            ox.getNavigation().moveTo(x + 0.5, y, z + 0.5, 1);
        }
    }
}

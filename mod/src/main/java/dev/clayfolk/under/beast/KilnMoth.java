package dev.clayfolk.under.beast;

import dev.clayfolk.under.Heat;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.FlyingMoveControl;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomFlyingGoal;
import net.minecraft.world.entity.ai.navigation.FlyingPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A moth of the caves, ash-grey and thin as paper. It flies to the nearest fire or lamp within {@link #SEES} blocks
 * and circles it, so whoever follows one comes to a kiln, a camp or somebody's torch. Fire does it no harm. It leaves ash.
 *
 * <p>It does not put torches out, as the plan has it: nothing of ours breaks what a player placed.
 */
public final class KilnMoth extends PathfinderMob implements Beast {
    /** How far off it sees a flame, and how bright something has to be for it to count as one. */
    public static final int SEES = 12, BRIGHT = 12;
    /** How far its wings are out, now and a tick ago. For drawing. */
    public float flap, flapBefore;

    public KilnMoth(EntityType<? extends KilnMoth> type, Level level) {
        super(type, level);
        moveControl = new FlyingMoveControl(this, 10, false);
    }

    public static AttributeSupplier.Builder attributes() {
        return PathfinderMob.createMobAttributes().add(Attributes.MAX_HEALTH, 3).add(Attributes.MOVEMENT_SPEED, 0.2).add(Attributes.FLYING_SPEED, 0.45);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(2, new Flame());
        goalSelector.addGoal(4, new WaterAvoidingRandomFlyingGoal(this, 1));
    }

    @Override
    protected PathNavigation createNavigation(Level level) {
        FlyingPathNavigation flying = new FlyingPathNavigation(this, level);
        flying.setCanOpenDoors(false);
        flying.setCanFloat(true);
        return flying;
    }

    @Override
    public boolean grotto() {
        return true;
    }

    /** Whether a moth takes this for a flame: anything hot, and anything that shines as a torch does. */
    public static boolean flame(BlockState state) {
        return Heat.is(state) || state.getLightEmission() >= BRIGHT;
    }

    /** The flame it circles, or null. */
    public @Nullable BlockPos flame;

    /** Flies to a flame and round it. */
    private final class Flame extends Goal {
        private int look, next;

        Flame() {
            setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            if (--look > 0) return false;
            look = 60 + random.nextInt(60);
            flame = Beasts.nearest(level(), blockPosition(), SEES, 6, KilnMoth::flame);
            return flame != null;
        }

        @Override
        public boolean canContinueToUse() {
            return flame != null && flame(level().getBlockState(flame));
        }

        @Override
        public void tick() {
            if (--next > 0 && !getNavigation().isDone()) return;
            next = 15 + random.nextInt(15);
            // Somewhere close round it, and a little over it.
            double turn = random.nextDouble() * Math.PI * 2, out = 1.2 + random.nextDouble() * 1.2;
            getNavigation().moveTo(flame.getX() + 0.5 + Math.cos(turn) * out, flame.getY() + 1.2 + random.nextDouble() * 1.5, flame.getZ() + 0.5 + Math.sin(turn) * out, 1);
        }

        @Override
        public void stop() {
            flame = null;
        }
    }

    @Override
    public void aiStep() {
        super.aiStep();
        flapBefore = flap;
        flap += ((onGround() ? 0 : 1) - flap) * 0.3f;
        // It flutters down.
        Vec3 v = getDeltaMovement();
        if (!onGround() && v.y < 0) setDeltaMovement(v.multiply(1, 0.6, 1));
    }

    @Override
    public boolean causeFallDamage(double distance, float multiplier, DamageSource source) {
        return false;
    }

    @Override
    protected void checkFallDamage(boolean onGround, BlockState state, BlockPos pos) {}

    @Override
    public boolean removeWhenFarAway(double distance) {
        return !kept();
    }

    @Override
    public void checkDespawn() {
        Beast.vanish(this);
    }

    @Override
    protected @Nullable SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.BAT_HURT;
    }

    @Override
    protected @Nullable SoundEvent getDeathSound() {
        return SoundEvents.BAT_DEATH;
    }

    @Override
    public float getVoicePitch() {
        return 1.7f + random.nextFloat() * 0.2f;
    }

    @Override
    protected float getSoundVolume() {
        return 0.25f;
    }

    @Override
    protected void playStepSound(BlockPos pos, BlockState state) {}
}

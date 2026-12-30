package dev.clayfolk.under.beast;

import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.FlyingMoveControl;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomFlyingGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.navigation.FlyingPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A clay pigeon that was baked, and grew heavy. It hangs in the air over whoever it is after, comes down on them,
 * strikes, and climbs away again to come down once more.
 */
public final class Gargoyle extends Baked {
    /** How high over its prey it hangs, and how far to the side. */
    public static final double OVER = 7, ASIDE = 6;
    /** Ticks between two swoops, at the least. */
    public static final int EVERY = 60;
    /** How far its wings are out, now and a tick ago. For drawing. */
    public float flap, flapBefore;

    public Gargoyle(EntityType<? extends Gargoyle> type, Level level) {
        super(type, level);
        moveControl = new FlyingMoveControl(this, 20, false);
    }

    public static AttributeSupplier.Builder attributes() {
        return PathfinderMob.createMobAttributes().add(Attributes.MAX_HEALTH, 24).add(Attributes.MOVEMENT_SPEED, 0.2).add(Attributes.FLYING_SPEED, 0.6).add(Attributes.ATTACK_DAMAGE, 6)
                .add(Attributes.ARMOR, 6).add(Attributes.FOLLOW_RANGE, 32);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new Swoop(this));
        goalSelector.addGoal(3, new WaterAvoidingRandomFlyingGoal(this, 1));
        goalSelector.addGoal(4, new LookAtPlayerGoal(this, Player.class, 12));
        goalSelector.addGoal(5, new RandomLookAroundGoal(this));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, LivingEntity.class, 10, false, false, (prey, level) -> prey(this, prey, level)));
    }

    @Override
    protected PathNavigation createNavigation(Level level) {
        FlyingPathNavigation flying = new FlyingPathNavigation(this, level);
        flying.setCanOpenDoors(false);
        flying.setCanFloat(true);
        return flying;
    }

    @Override
    public void aiStep() {
        super.aiStep();
        flapBefore = flap;
        // One the fire has gone out of folds its wings and drops like a stone. It lands whole, and stands where it landed.
        boolean cold = cold(this);
        flap += ((onGround() || cold ? 0 : 1) - flap) * 0.3f;
        // It is heavy, but it does not drop like a stone.
        Vec3 v = getDeltaMovement();
        if (!cold && !onGround() && v.y < 0 && !isNoGravity()) setDeltaMovement(v.multiply(1, 0.7, 1));
    }

    @Override
    public boolean causeFallDamage(double distance, float multiplier, DamageSource source) {
        return false;
    }

    @Override
    protected void checkFallDamage(boolean onGround, BlockState state, BlockPos pos) {}

    @Override
    protected @Nullable SoundEvent getAmbientSound() {
        return SoundEvents.PHANTOM_AMBIENT;
    }

    @Override
    public float getVoicePitch() {
        return 0.55f + random.nextFloat() * 0.1f;
    }

    @Override
    protected void playStepSound(BlockPos pos, BlockState state) {}

    /** Over the prey, down on it, and up again. */
    private static final class Swoop extends Goal {
        private final Gargoyle bird;
        /** Ticks until it may come down, and for how long it has been on its way down: 0 while it hangs. */
        private int wait, down;
        /** Which side of its prey it hangs on. */
        private double side;

        Swoop(Gargoyle bird) {
            this.bird = bird;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            LivingEntity prey = bird.getTarget();
            return prey != null && prey.isAlive();
        }

        @Override
        public void start() {
            up(EVERY / 2);
        }

        /** Climbs away, to another side. */
        private void up(int wait) {
            this.wait = wait;
            down = 0;
            side = bird.getRandom().nextDouble() * Math.PI * 2;
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void tick() {
            LivingEntity prey = bird.getTarget();
            if (prey == null) return;
            bird.getLookControl().setLookAt(prey, 30, 30);
            if (down == 0) {
                double x = prey.getX() + Math.cos(side) * ASIDE, y = prey.getY() + OVER, z = prey.getZ() + Math.sin(side) * ASIDE;
                bird.getMoveControl().setWantedPosition(x, y, z, 1);
                // It comes down from where it meant to hang. Under a roof it cannot get there, and comes down from where it is.
                if (--wait <= 0 && (bird.distanceToSqr(x, y, z) < 9 || wait < -EVERY) && bird.hasLineOfSight(prey)) {
                    down = 1;
                    bird.playSound(SoundEvents.PHANTOM_SWOOP, 1, 0.6f);
                }
                // It does not wait for ever for a clear way: it tries another side.
                if (wait < -4 * EVERY) up(0);
                return;
            }
            bird.getMoveControl().setWantedPosition(prey.getX(), prey.getY(0.4), prey.getZ(), 1.8);
            if (bird.isWithinMeleeAttackRange(prey) && bird.level() instanceof ServerLevel level) {
                bird.doHurtTarget(level, prey);
                bird.playSound(SoundEvents.PHANTOM_BITE, 1, 0.6f);
                up(EVERY);
            } else if (++down > EVERY) {
                // It missed.
                up(EVERY / 3);
            }
        }
    }
}

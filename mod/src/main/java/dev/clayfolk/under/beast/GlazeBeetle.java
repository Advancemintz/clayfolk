package dev.clayfolk.under.beast;

import dev.clayfolk.under.Glaze;
import dev.clayfolk.under.Glazing;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/**
 * A beetle of the caves with a shell that shines in the colour of one glaze. It goes to the nearest raw glaze within
 * {@link #SMELLS} blocks, stands at the edge and feeds for a while, then wanders off and comes back. It harms nobody,
 * and leaves its shell.
 */
public final class GlazeBeetle extends PathfinderMob implements Beast {
    private static final EntityDataAccessor<Integer> SHELL = SynchedEntityData.defineId(GlazeBeetle.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> FEEDS = SynchedEntityData.defineId(GlazeBeetle.class, EntityDataSerializers.BOOLEAN);
    /** How far off it finds glaze, and how many ticks it feeds at the least: it can be twice that. */
    public static final int SMELLS = 8, FEEDS_FOR = 200;

    public GlazeBeetle(EntityType<? extends GlazeBeetle> type, Level level) {
        super(type, level);
        entityData.set(SHELL, random.nextInt(Glaze.values().length));
    }

    public static AttributeSupplier.Builder attributes() {
        return PathfinderMob.createMobAttributes().add(Attributes.MAX_HEALTH, 6).add(Attributes.MOVEMENT_SPEED, 0.2).add(Attributes.ARMOR, 6);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder data) {
        super.defineSynchedData(data);
        data.define(SHELL, 0);
        data.define(FEEDS, false);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new PanicGoal(this, 1.5));
        goalSelector.addGoal(3, new Feed());
        goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, 0.9));
        goalSelector.addGoal(6, new RandomLookAroundGoal(this));
    }

    @Override
    public boolean grotto() {
        return true;
    }

    /** The glaze its shell has the colour of. */
    public Glaze shell() {
        return Glaze.values()[Math.floorMod(entityData.get(SHELL), Glaze.values().length)];
    }

    public void shell(Glaze glaze) {
        entityData.set(SHELL, glaze.ordinal());
    }

    /** Whether it stands at glaze with its head down. */
    public boolean feeds() {
        return entityData.get(FEEDS);
    }

    /** Goes to glaze and feeds there. */
    private final class Feed extends Goal {
        private BlockPos glaze;
        private int look, left;

        Feed() {
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            if (--look > 0) return false;
            look = 100 + random.nextInt(100);
            glaze = Beasts.nearest(level(), blockPosition(), SMELLS, 3, s -> s.is(Glazing.RAW_GLAZE));
            return glaze != null;
        }

        @Override
        public void start() {
            left = FEEDS_FOR + random.nextInt(FEEDS_FOR);
            getNavigation().moveTo(glaze.getX() + 0.5, glaze.getY() + 1, glaze.getZ() + 0.5, 1);
        }

        @Override
        public boolean canContinueToUse() {
            return left > 0 && level().getBlockState(glaze).is(Glazing.RAW_GLAZE);
        }

        @Override
        public void tick() {
            double far = distanceToSqr(glaze.getX() + 0.5, getY(), glaze.getZ() + 0.5);
            if (far > 2.6) {
                if (getNavigation().isDone()) {
                    // It cannot get nearer. From here it gives up sooner.
                    getNavigation().moveTo(glaze.getX() + 0.5, glaze.getY() + 1, glaze.getZ() + 0.5, 1);
                    left -= 4;
                }
                return;
            }
            getNavigation().stop();
            getLookControl().setLookAt(glaze.getX() + 0.5, glaze.getY() + 0.5, glaze.getZ() + 0.5);
            if (!feeds()) entityData.set(FEEDS, true);
            left--;
        }

        @Override
        public void stop() {
            entityData.set(FEEDS, false);
            look = 200 + random.nextInt(200);
        }
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return !kept();
    }

    @Override
    public void checkDespawn() {
        Beast.vanish(this);
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        output.putInt("shell", shell().number());
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        Glaze saved = Glaze.of(input.getIntOr("shell", 0));
        if (saved != null) shell(saved);
    }

    @Override
    protected @Nullable SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.DECORATED_POT_INSERT_FAIL;
    }

    @Override
    protected @Nullable SoundEvent getDeathSound() {
        return SoundEvents.TURTLE_EGG_BREAK;
    }

    @Override
    protected void playStepSound(BlockPos pos, BlockState state) {
        playSound(SoundEvents.SPIDER_STEP, 0.08f, 1.8f);
    }
}

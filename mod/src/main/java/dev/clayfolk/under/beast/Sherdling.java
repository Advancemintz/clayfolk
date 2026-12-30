package dev.clayfolk.under.beast;

import dev.clayfolk.under.Crazing;
import dev.clayfolk.under.UnderContent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Shards of someone baked, that nobody mended or ground. It walks and cuts. Struck down, it falls into a heap, and
 * after {@link #RISES} ticks it gets up again, whole. Only water takes it in for good: a heap that lies in water, is
 * rained on, or is reached by a bottle of water is gone, and leaves shards or grog. A blow moves a heap along the ground.
 *
 * <p>Where the King's fire is out it stands still, as all that he baked does. One that is struck down then does not
 * get up, and a heap that lies there breaks at a blow.
 */
public final class Sherdling extends PathfinderMob implements Beast, Crazing.Doused {
    private static final EntityDataAccessor<Boolean> HEAP = SynchedEntityData.defineId(Sherdling.class, EntityDataSerializers.BOOLEAN);
    /** Ticks a heap lies before it gets up: twenty seconds. */
    public static final int RISES = 400;
    private static final EntityDimensions LYING = EntityDimensions.scalable(0.8f, 0.35f);
    /** Ticks until a heap gets up. */
    public int risesIn;
    /** Set when water has it, so that the blow that ends it is not taken for one more fall. */
    private boolean taken;

    public Sherdling(EntityType<? extends Sherdling> type, Level level) {
        super(type, level);
    }

    public static AttributeSupplier.Builder attributes() {
        return PathfinderMob.createMobAttributes().add(Attributes.MAX_HEALTH, 14).add(Attributes.MOVEMENT_SPEED, 0.26).add(Attributes.ATTACK_DAMAGE, 4).add(Attributes.ARMOR, 4).add(Attributes.FOLLOW_RANGE, 20);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder data) {
        super.defineSynchedData(data);
        data.define(HEAP, false);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.2, true));
        goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.8));
        goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 8));
        goalSelector.addGoal(8, new RandomLookAroundGoal(this));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, LivingEntity.class, 10, true, false, (prey, level) -> Baked.prey(this, prey, level)));
    }

    /** They were baked once, whoever they were. */
    @Override
    public boolean baked() {
        return true;
    }

    /** Whether it lies in a heap. */
    public boolean heap() {
        return entityData.get(HEAP);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> accessor) {
        super.onSyncedDataUpdated(accessor);
        if (HEAP.equals(accessor)) refreshDimensions();
    }

    @Override
    protected EntityDimensions getDefaultDimensions(Pose pose) {
        return heap() ? LYING : super.getDefaultDimensions(pose);
    }

    @Override
    protected boolean isImmobile() {
        return heap() || Baked.cold(this) || super.isImmobile();
    }

    @Override
    public void tick() {
        boolean cold = Baked.still(this);
        super.tick();
        if (!(level() instanceof ServerLevel level) || !heap() || !isAlive()) return;
        if (isInWater() || (tickCount + getId()) % 10 == 0 && isInWaterOrRain()) takeIn(level);
        // Where the fire is out, a heap lies as it is.
        else if (!cold && --risesIn <= 0) rise();
    }

    /** Falls into a heap, to get up again in a while. */
    private void fall() {
        setHealth(getMaxHealth());
        entityData.set(HEAP, true);
        risesIn = RISES;
        setTarget(null);
        getNavigation().stop();
        clearFire();
    }

    private void rise() {
        entityData.set(HEAP, false);
        risesIn = 0;
        setHealth(getMaxHealth());
        playSound(SoundEvents.DECORATED_POT_INSERT, 1, 0.5f);
    }

    /** Water has the heap, and nothing gets up from it again. */
    private void takeIn(ServerLevel level) {
        taken = true;
        level.sendParticles(ParticleTypes.SPLASH, getX(), getY() + 0.3, getZ(), 16, 0.3, 0.1, 0.3, 0.1);
        hurtServer(level, damageSources().drown(), Float.MAX_VALUE);
    }

    /** What water takes is gone at once. It does not lie there and turn red. */
    @Override
    protected void tickDeath() {
        if (!level().isClientSide() && !isRemoved()) {
            level().broadcastEntityEvent(this, (byte) 60);
            remove(RemovalReason.KILLED);
        }
    }

    @Override
    public void doused(ServerLevel level) {
        if (heap() && isAlive()) takeIn(level);
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
        if (heap() && !taken && Baked.cold(this) && !source.is(DamageTypeTags.IS_FIRE)) {
            // Nothing holds a cold heap together. A blow breaks it, and it leaves what water would have left.
            taken = true;
            return super.hurtServer(level, source, Float.MAX_VALUE);
        }
        if (heap() && !taken && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            // A heap is only moved by a blow.
            Vec3 from = source.getSourcePosition();
            if (from != null) {
                Vec3 away = new Vec3(getX() - from.x, 0, getZ() - from.z);
                if (away.lengthSqr() > 1e-4) {
                    away = away.normalize();
                    setDeltaMovement(away.x * 0.55, 0.25, away.z * 0.55);
                    needsSync = true;
                    playSound(SoundEvents.DECORATED_POT_INSERT_FAIL, 0.8f, 0.7f);
                }
            }
            return false;
        }
        return super.hurtServer(level, source, damage);
    }

    /** Struck down, it only falls apart for a while. What nothing stands against, and water, end it. */
    @Override
    public void die(DamageSource source) {
        if (level() instanceof ServerLevel level && !taken && !Baked.cold(this) && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, UnderContent.SHARDS.defaultBlockState()), getX(), getY() + 0.6, getZ(), 20, 0.25, 0.4, 0.25, 0.05);
            fall();
            return;
        }
        super.die(source);
    }

    @Override
    public boolean isPushable() {
        return !heap() && !Baked.cold(this) && super.isPushable();
    }

    @Override
    public boolean isPushedByFluid() {
        return !Baked.cold(this) && super.isPushedByFluid();
    }

    @Override
    public void push(double x, double y, double z) {
        if (!Baked.cold(this)) super.push(x, y, z);
    }

    @Override
    public void knockback(double power, double x, double z, DamageSource source, float damage, boolean fromEffect) {
        if (!Baked.cold(this)) super.knockback(power, x, z, source, damage, fromEffect);
    }

    @Override
    public void playAmbientSound() {
        if (!Baked.cold(this)) super.playAmbientSound();
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return !kept() && !Baked.cold(this);
    }

    @Override
    public void checkDespawn() {
        if (!Baked.cold(this)) Beast.vanishHostile(this);
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        output.putInt("rises_in", heap() ? Math.max(1, risesIn) : 0);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        risesIn = input.getIntOr("rises_in", 0);
        entityData.set(HEAP, risesIn > 0);
    }

    @Override
    protected @Nullable SoundEvent getAmbientSound() {
        return heap() ? null : SoundEvents.DECORATED_POT_INSERT;
    }

    @Override
    public float getVoicePitch() {
        return 0.4f + random.nextFloat() * 0.2f;
    }

    @Override
    protected @Nullable SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.DECORATED_POT_INSERT_FAIL;
    }

    @Override
    protected @Nullable SoundEvent getDeathSound() {
        return SoundEvents.DECORATED_POT_SHATTER.value();
    }

    @Override
    protected void playStepSound(BlockPos pos, BlockState state) {
        playSound(SoundEvents.DECORATED_POT_INSERT, 0.15f, 1.6f);
    }
}

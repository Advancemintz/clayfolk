package dev.clayfolk.under.beast;

import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/**
 * A jar like any other, until somebody comes too near. It stands still, square to the world, and waits. When a player
 * who does not sneak comes within {@link #WAKES} blocks, or anyone touches or strikes it, its lid opens and it comes
 * hopping after them and bites. Left alone for {@link #SETTLES} ticks, or when whoever it was after is more than
 * {@link #GIVES_UP} blocks off, it sets itself down again and is a jar. What was in it is left when it breaks.
 *
 * <p>Check before you open: a jar that is one of these shifts its lid now and then, and a sneaking player can walk up to it.
 */
public final class LurkingJar extends PathfinderMob implements Beast {
    private static final EntityDataAccessor<Boolean> AWAKE = SynchedEntityData.defineId(LurkingJar.class, EntityDataSerializers.BOOLEAN);
    public static final double WAKES = 2.5, GIVES_UP = 14;
    public static final int SETTLES = 200;
    /** Ticks since it last had somebody to go for. */
    private int idle;

    public LurkingJar(EntityType<? extends LurkingJar> type, Level level) {
        super(type, level);
    }

    public static AttributeSupplier.Builder attributes() {
        return PathfinderMob.createMobAttributes().add(Attributes.MAX_HEALTH, 20).add(Attributes.MOVEMENT_SPEED, 0.3).add(Attributes.ARMOR, 6).add(Attributes.ATTACK_DAMAGE, 5).add(Attributes.KNOCKBACK_RESISTANCE, 0.6)
                .add(Attributes.FOLLOW_RANGE, 16);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder data) {
        super.defineSynchedData(data);
        data.define(AWAKE, false);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.1, true));
    }

    @Override
    public boolean grotto() {
        return true;
    }

    /** Whether its lid is open and it is after somebody. */
    public boolean awake() {
        return entityData.get(AWAKE);
    }

    /** It stands as a jar stands: square to the world. */
    @Override
    public @Nullable SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason reason, @Nullable SpawnGroupData data) {
        settle();
        return super.finalizeSpawn(level, difficulty, reason, data);
    }

    private void settle() {
        entityData.set(AWAKE, false);
        setTarget(null);
        getNavigation().stop();
        float square = Math.round(getYRot() / 90) * 90;
        setYRot(square);
        yBodyRot = yHeadRot = yRotO = yBodyRotO = yHeadRotO = square;
        setXRot(0);
        idle = 0;
    }

    /** Wakes it and sets it on this one. */
    public void wake(@Nullable LivingEntity on) {
        if (level().isClientSide() || !isAlive()) return;
        if (!awake()) {
            entityData.set(AWAKE, true);
            playSound(SoundEvents.DECORATED_POT_INSERT_FAIL, 1, 0.5f);
            playSound(SoundEvents.EVOKER_FANGS_ATTACK, 0.7f, 0.8f);
        }
        idle = 0;
        if (on != null && on.isAlive() && !(on instanceof Player p && (p.isCreative() || p.isSpectator()))) setTarget(on);
    }

    @Override
    protected boolean isImmobile() {
        return !awake() || super.isImmobile();
    }

    /** It watches while it stands still, which is when the game lets a mob think of nothing. */
    @Override
    public void tick() {
        super.tick();
        if (level() instanceof ServerLevel level && isAlive()) watch(level);
    }

    private void watch(ServerLevel level) {
        if (!awake()) {
            if ((tickCount + getId()) % 5 != 0) return;
            Player near = level.getNearestPlayer(getX(), getY(), getZ(), WAKES, p -> !p.isSpectator() && !((Player) p).isCreative() && !p.isShiftKeyDown());
            // Whoever is hard for a beast to see can come nearer.
            if (near != null && distanceTo(near) <= WAKES * near.getVisibilityPercent(level, this) && near.hasLineOfSight(this)) wake(near);
            return;
        }
        LivingEntity target = getTarget();
        if (target == null || !target.isAlive() || distanceToSqr(target) > GIVES_UP * GIVES_UP || target instanceof Player p && (p.isCreative() || p.isSpectator())) {
            setTarget(null);
            if (++idle >= SETTLES || target != null) settle();
        } else idle = 0;
    }

    @Override
    public void aiStep() {
        super.aiStep();
        // It has no legs. It hops.
        if (!level().isClientSide() && awake() && onGround() && getNavigation().isInProgress()) jumpFromGround();
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (!awake()) {
            wake(player);
            return InteractionResult.SUCCESS;
        }
        return super.mobInteract(player, hand);
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
        boolean hurt = super.hurtServer(level, source, damage);
        if (hurt && isAlive()) wake(source.getEntity() instanceof LivingEntity by ? by : null);
        return hurt;
    }

    /** A jar is not pushed about. */
    @Override
    public boolean isPushable() {
        return awake() && super.isPushable();
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return !kept();
    }

    @Override
    public void checkDespawn() {
        Beast.vanishHostile(this);
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        output.putBoolean("awake", awake());
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        entityData.set(AWAKE, input.getBooleanOr("awake", false));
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
        playSound(SoundEvents.DECORATED_POT_INSERT, 0.5f, 0.7f);
    }
}

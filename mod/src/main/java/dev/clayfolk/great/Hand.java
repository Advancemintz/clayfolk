package dev.clayfolk.great;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * One of the many hands at the First Pool: somebody a town sent to break the floor up and carry slip in. And, once
 * the pool is open, somebody who has just risen from it and walks out into the land. They are shown while a player
 * is there and are not saved: how many come is counted elsewhere. Nothing hurts them.
 */
public final class Hand extends PathfinderMob {
    private static final EntityDataAccessor<Integer> FACTION = SynchedEntityData.defineId(Hand.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> LOOK = SynchedEntityData.defineId(Hand.class, EntityDataSerializers.INT);
    /** Ticks someone who leaves is still to be seen, and how near a player has to be for them not to be gone at once. */
    static final int LINGERS = 900, SEEN_WITHIN = 40;
    /** Where they stand to work, and what they work at. */
    private BlockPos stand, face;
    /** Where they walk to when they go, and for how long they have. */
    private BlockPos away;
    private int leaving;

    public Hand(EntityType<? extends Hand> type, Level level) {
        super(type, level);
    }

    public static AttributeSupplier.Builder attributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 20).add(Attributes.MOVEMENT_SPEED, 0.27).add(Attributes.FOLLOW_RANGE, 64).add(Attributes.STEP_HEIGHT, 1.1);
    }

    static Hand make(ServerLevel level, Vec3 at, int faction, BlockPos stand, BlockPos face) {
        Hand h = GreatContent.HAND.create(level, EntitySpawnReason.EVENT);
        if (h == null) return null;
        h.snapTo(at.x, at.y, at.z, level.getRandom().nextFloat() * 360, 0);
        h.stand = stand;
        h.face = face;
        h.entityData.set(FACTION, faction);
        h.entityData.set(LOOK, level.getRandom().nextInt(1 << 16));
        return level.addFreshEntity(h) ? h : null;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder data) {
        super.defineSynchedData(data);
        data.define(FACTION, 0);
        data.define(LOOK, 0);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
    }

    public int getFaction() {
        return entityData.get(FACTION);
    }

    public int look() {
        return entityData.get(LOOK);
    }

    /** Whether they are at work on the pool, and not on their way out. */
    public boolean works() {
        return away == null;
    }

    /** They go this way, and are gone when nobody is near enough to see, or after a while. */
    void leave(BlockPos away) {
        this.away = away;
    }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        if (away != null) {
            if (leaving++ % 20 == 0) getNavigation().moveTo(away.getX() + 0.5, away.getY(), away.getZ() + 0.5, 1);
            if (leaving > LINGERS || leaving > 60 && level.getNearestPlayer(this, SEEN_WITHIN) == null || blockPosition().closerThan(away, 3)) {
                level.sendParticles(ParticleTypes.POOF, getX(), getY() + 1, getZ(), 8, 0.3, 0.5, 0.3, 0.02);
                discard();
            }
            return;
        }
        if (stand == null) {
            // Nobody knows what they came for: the world was shut while they worked. Whoever is wanted comes again.
            discard();
            return;
        }
        if (!blockPosition().closerThan(stand, 1.6)) {
            if (tickCount % 20 == 3) getNavigation().moveTo(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5, 1);
            return;
        }
        getNavigation().stop();
        getLookControl().setLookAt(face.getX() + 0.5, face.getY() - 1, face.getZ() + 0.5, 30, 30);
        if ((tickCount + getId() * 7) % 30 == 0) {
            swingForAttack(InteractionHand.MAIN_HAND);
            Vec3 to = Vec3.atCenterOf(face).subtract(position()).multiply(1, 0, 1).normalize();
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, GreatContent.CRACKED.defaultBlockState()), getX() + to.x, getY() + 0.3, getZ() + to.z, 5, 0.2, 0.1, 0.2, 0.05);
            if (random.nextInt(3) == 0) playSound(SoundEvents.DECORATED_POT_INSERT_FAIL, 0.5f, 0.7f + random.nextFloat() * 0.3f);
        }
    }

    @Override
    public boolean isInvulnerableTo(ServerLevel level, DamageSource source) {
        return !source.is(DamageTypes.GENERIC_KILL) && !source.is(DamageTypes.FELL_OUT_OF_WORLD);
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return null;
    }
}

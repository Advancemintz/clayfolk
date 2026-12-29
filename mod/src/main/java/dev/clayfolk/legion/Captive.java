package dev.clayfolk.legion;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/**
 * One of the Soft, taken by the Legion and held in the pen of a fort until the kiln is lit for them.
 * Turn to one, or open the gate of the pen, and they are free: they thank whoever did it and make for home.
 */
public final class Captive extends PathfinderMob {
    private static final EntityDataAccessor<Integer> FACTION = SynchedEntityData.defineId(Captive.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> LOOK = SynchedEntityData.defineId(Captive.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> FREE = SynchedEntityData.defineId(Captive.class, EntityDataSerializers.BOOLEAN);
    /** Ticks someone free is still to be seen, and how far they get before they are out of sight. */
    static final int LINGERS = 600, GONE_AT = 36;
    private long fort;
    /** For one taken on a march: who leads them off, and the town they are of. */
    private java.util.UUID leader;
    private int city = -1;
    private int alone;
    /** Where they run to, once free. */
    private BlockPos away;
    private int freeFor;

    public Captive(EntityType<? extends Captive> type, Level level) {
        super(type, level);
    }

    public static AttributeSupplier.Builder attributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 20).add(Attributes.MOVEMENT_SPEED, 0.3).add(Attributes.FOLLOW_RANGE, 48).add(Attributes.STEP_HEIGHT, 1.1);
    }

    public static Captive make(ServerLevel level, Vec3 at, long fort, int faction) {
        Captive c = LegionContent.CAPTIVE.create(level, EntitySpawnReason.EVENT);
        if (c == null) return null;
        c.snapTo(at.x, at.y, at.z, level.getRandom().nextFloat() * 360, 0);
        c.fort = fort;
        c.entityData.set(FACTION, faction);
        c.entityData.set(LOOK, level.getRandom().nextInt(1 << 16));
        c.setPersistenceRequired();
        return level.addFreshEntity(c) ? c : null;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder data) {
        super.defineSynchedData(data);
        data.define(FACTION, 0);
        data.define(LOOK, 0);
        data.define(FREE, false);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 8));
        goalSelector.addGoal(9, new RandomLookAroundGoal(this));
    }

    public int getFaction() {
        return entityData.get(FACTION);
    }

    public int look() {
        return entityData.get(LOOK);
    }

    public boolean free() {
        return entityData.get(FREE);
    }

    public long fort() {
        return fort;
    }

    /** Taken from a town: they walk behind the one who took them. */
    void lead(java.util.UUID leader, int city) {
        this.leader = leader;
        this.city = city;
    }

    public boolean led() {
        return leader != null;
    }

    /** Lets them go. They run this way and are gone when nobody is looking, or after half a minute. */
    public void release(BlockPos away) {
        if (free()) return;
        entityData.set(FREE, true);
        this.away = away;
        leader = null;
        if (level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.HEART, getX(), getY() + 2.1, getZ(), 4, 0.3, 0.2, 0.3, 0);
            level.playSound(null, blockPosition(), SoundEvents.DECORATED_POT_INSERT, getSoundSource(), 1, 1.3f);
        }
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        // Someone who is led off is not let go for the asking. Strike down whoever leads them.
        if (free() || led() || hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (player instanceof ServerPlayer p) Forts.free(this, p);
        return InteractionResult.SUCCESS;
    }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        if (!free() && leader != null && tickCount % 5 == 0) {
            if (Legionary.out.test(level)) {
                // The fire went out in the one who led them. They turn round and go home.
                release(blockPosition().offset(position().subtract(level.getEntity(leader) == null ? position().add(1, 0, 0) : level.getEntity(leader).position()).x > 0 ? 24 : -24, 0, 12));
            } else if (level.getEntity(leader) instanceof Legionary l && l.isAlive()) {
                alone = 0;
                double far = distanceTo(l);
                if (far > 20) snapTo(l.getX(), l.getY(), l.getZ(), getYRot(), 0);
                else if (far > 2.5) getNavigation().moveTo(l, 1.25);
            } else if (++alone > 40) {
                // Whoever led them is nowhere. They are gone with them.
                discard();
            }
        }
        if (!free()) return;
        freeFor++;
        if (away != null && freeFor % 20 == 1) getNavigation().moveTo(away.getX() + 0.5, away.getY(), away.getZ() + 0.5, 1.2);
        boolean far = away == null || level.getNearestPlayer(this, GONE_AT) == null;
        if (freeFor > LINGERS || far && freeFor > 60) {
            level.sendParticles(ParticleTypes.POOF, getX(), getY() + 1, getZ(), 8, 0.3, 0.5, 0.3, 0.02);
            discard();
        }
    }

    @Override
    public boolean isPushable() {
        return free();
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return null;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.SLIME_SQUISH_SMALL;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.SLIME_SQUISH;
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput out) {
        super.addAdditionalSaveData(out);
        out.putLong("fort", fort);
        out.putInt("faction", getFaction());
        out.putInt("look", look());
        out.putBoolean("free", free());
        out.storeNullable("away", BlockPos.CODEC, away);
        out.storeNullable("leader", net.minecraft.core.UUIDUtil.CODEC, leader);
        out.putInt("city", city);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput in) {
        super.readAdditionalSaveData(in);
        fort = in.getLongOr("fort", 0);
        entityData.set(FACTION, in.getIntOr("faction", 0));
        entityData.set(LOOK, in.getIntOr("look", 0));
        entityData.set(FREE, in.getBooleanOr("free", false));
        away = in.read("away", BlockPos.CODEC).orElse(null);
        leader = in.read("leader", net.minecraft.core.UUIDUtil.CODEC).orElse(null);
        city = in.getIntOr("city", -1);
    }
}

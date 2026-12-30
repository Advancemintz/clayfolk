package dev.clayfolk.under.boss;

import dev.clayfolk.under.Crazing;
import dev.clayfolk.under.beast.Baked;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Bottle Kiln: a kiln that got up on four legs and walks. While its fire burns nothing harms it. It tramples
 * whoever it reaches and sets them alight, and every {@link #SPITS} ticks it spits out one of the Legion, as long as
 * fewer than {@link #MOST} of those it spat are about.
 *
 * <p>The rule of the fight: put its fire out with water, then strike. Water is a bottle of it that breaks within four
 * blocks, a bucket poured where it stands, water it is made to walk into, or rain. Its fire stays out for
 * {@link #OUT} ticks, ten seconds. For that long blows harm it as they harm anything, and it spits nothing. Then it
 * lights itself again, unless it still stands in water. It leaves the ember cone.
 *
 * <p>Where the King's fire is out, so is its own, for good. It stands where it is, spits nothing and burns nobody,
 * and blows harm it.
 *
 * <p>What it spits is not made here. Whoever makes the Legion says how with {@link #spits(Function)}. Until
 * somebody has, it spits nothing.
 */
public final class BottleKiln extends PathfinderMob implements Crazing.Doused {
    /** Ticks its fire stays out after water. */
    public static final int OUT = 200;
    /** Ticks between two it spits, and how many of them may be about at once. */
    public static final int SPITS = 200, MOST = 4;
    /** Whoever it tramples burns for this many seconds, and so does whoever stands this near its fire. */
    public static final int BURNS = 4;
    public static final double NEAR = 2.5;
    /** What marks one that it spat. */
    public static final String SPAT = "clayfolk.spat";
    private static final EntityDataAccessor<Boolean> LIT = SynchedEntityData.defineId(BottleKiln.class, EntityDataSerializers.BOOLEAN);

    private static @Nullable Function<ServerLevel, Mob> maker;

    private final ServerBossEvent bar = new ServerBossEvent(Mth.createInsecureUUID(random), getDisplayName(), BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.PROGRESS);
    /** Ticks until its fire is alight again, and until it spits. */
    public int outFor, spitsIn = SPITS;

    public BottleKiln(EntityType<? extends BottleKiln> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        xpReward = 50;
    }

    /**
     * Says what the Bottle Kiln spits: a new one of the Legion for this world, each time it is asked. The Kiln puts
     * it at its mouth and into the world, if it is not in it yet. With null it spits nothing.
     */
    public static void spits(@Nullable Function<ServerLevel, Mob> how) {
        maker = how;
    }

    /** What was last said with {@link #spits(Function)}. */
    public static @Nullable Function<ServerLevel, Mob> spits() {
        return maker;
    }

    public static AttributeSupplier.Builder attributes() {
        return PathfinderMob.createMobAttributes().add(Attributes.MAX_HEALTH, 200).add(Attributes.MOVEMENT_SPEED, 0.17).add(Attributes.ATTACK_DAMAGE, 10).add(Attributes.ARMOR, 10)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1).add(Attributes.ATTACK_KNOCKBACK, 1).add(Attributes.FOLLOW_RANGE, 40).add(Attributes.STEP_HEIGHT, 1.1);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder data) {
        super.defineSynchedData(data);
        data.define(LIT, true);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(2, new MeleeAttackGoal(this, 1, true));
        goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.7));
        goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 16));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, LivingEntity.class, 10, false, false, (prey, level) -> Baked.prey(this, prey, level)));
    }

    /** Whether its fire burns. */
    public boolean lit() {
        return entityData.get(LIT);
    }

    @Override
    protected boolean isImmobile() {
        return Baked.cold(this) || super.isImmobile();
    }

    @Override
    public void tick() {
        boolean cold = Baked.still(this);
        super.tick();
        if (!isAlive()) return;
        if (!(level() instanceof ServerLevel level)) {
            if (!cold) smoke();
            return;
        }
        if (cold != !bar.isVisible()) bar.setVisible(!cold);
        if (cold) {
            // Its fire went out with the King's, and stays out.
            if (lit()) {
                entityData.set(LIT, false);
                clearFire();
            }
            outFor = Math.max(outFor, 1);
        } else if (lit()) {
            if (isInWater() || tickCount % 10 == 0 && isInWaterOrRain()) putOut(level);
            else {
                if (tickCount % 20 == 0) scorch(level);
                if (--spitsIn <= 0) {
                    spitsIn = SPITS;
                    spit(level);
                }
            }
        } else if (--outFor <= 0) {
            // It cannot light itself in water. It tries again in a moment.
            if (isInWaterOrRain()) outFor = 20;
            else light();
        }
        if (tickCount % 10 == 0) bar.setProgress(getHealth() / getMaxHealth());
    }

    /** Smoke from its neck while it burns, and a little steam while it is out. Only the player's own game draws them. */
    private void smoke() {
        if (lit()) {
            if (random.nextInt(3) == 0) level().addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, getX(), getY() + getBbHeight() + 0.1, getZ(), 0, 0.06, 0);
        } else if (random.nextInt(6) == 0) {
            level().addParticle(ParticleTypes.CLOUD, getX() + (random.nextDouble() - 0.5), getY() + 1 + random.nextDouble() * 2, getZ() + (random.nextDouble() - 0.5), 0, 0.04, 0);
        }
    }

    private void putOut(ServerLevel level) {
        entityData.set(LIT, false);
        outFor = OUT;
        clearFire();
        level.sendParticles(ParticleTypes.CLOUD, getX(), getY() + 1.5, getZ(), 40, 0.8, 1.0, 0.8, 0.05);
        playSound(SoundEvents.FIRE_EXTINGUISH, 2, 0.6f);
    }

    private void light() {
        entityData.set(LIT, true);
        outFor = 0;
        spitsIn = SPITS / 2;
        playSound(SoundEvents.FIRECHARGE_USE, 2, 0.6f);
    }

    /** Water from a bottle. */
    @Override
    public void doused(ServerLevel level) {
        if (lit() && isAlive()) putOut(level);
    }

    /** Whoever stands against its fire burns. */
    private void scorch(ServerLevel level) {
        for (LivingEntity near : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(NEAR - 1, 0, NEAR - 1), e -> e.isAlive() && Baked.prey(this, e, level))) {
            near.igniteForSeconds(BURNS);
        }
    }

    /** How many of those it spat are about. */
    public int spat(ServerLevel level) {
        return level.getEntitiesOfClass(Mob.class, new AABB(blockPosition()).inflate(48), m -> m.isAlive() && m.entityTags().contains(SPAT)).size();
    }

    private void spit(ServerLevel level) {
        if (maker == null || spat(level) >= MOST) return;
        Mob one = maker.apply(level);
        if (one == null || one.isRemoved()) return;
        float turn = yBodyRot * Mth.DEG_TO_RAD;
        Vec3 out = new Vec3(-Mth.sin(turn), 0, Mth.cos(turn));
        // Out of its mouth, or beside it if the way is shut.
        Vec3 at = position().add(out.scale(getBbWidth() / 2 + one.getBbWidth() / 2 + 0.3)).add(0, 0.4, 0);
        if (!level.noCollision(one.getType().getSpawnAABB(at.x, at.y, at.z))) at = position().add(0, getBbHeight() + 0.1, 0);
        one.snapTo(at.x, at.y, at.z, yBodyRot, 0);
        one.addTag(SPAT);
        if (level.getEntity(one.getUUID()) != one && !level.addFreshEntity(one)) return;
        one.setDeltaMovement(out.x * 0.5, 0.3, out.z * 0.5);
        one.needsSync = true;
        if (getTarget() != null) one.setTarget(getTarget());
        level.sendParticles(ParticleTypes.FLAME, at.x, at.y + 0.6, at.z, 20, 0.3, 0.4, 0.3, 0.04);
        playSound(SoundEvents.BLAZE_SHOOT.value(), 2, 0.5f);
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return super.hurtServer(level, source, damage);
        // Fire is what it is made for.
        if (source.is(DamageTypeTags.IS_FIRE)) return false;
        if (lit()) {
            // Blows ring on it and do nothing. It knows who struck, all the same.
            if (source.getEntity() instanceof LivingEntity by && Baked.prey(this, by, level) && getTarget() == null) setTarget(by);
            if (source.getDirectEntity() != null) playSound(SoundEvents.ANVIL_LAND, 0.4f, 0.5f);
            return false;
        }
        return super.hurtServer(level, source, damage);
    }

    @Override
    public boolean doHurtTarget(ServerLevel level, Entity target) {
        boolean hit = super.doHurtTarget(level, target);
        if (hit && lit()) target.igniteForSeconds(BURNS);
        return hit;
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        bar.setProgress(0);
    }

    @Override
    public void startSeenByPlayer(ServerPlayer player) {
        super.startSeenByPlayer(player);
        bar.addPlayer(player);
    }

    @Override
    public void stopSeenByPlayer(ServerPlayer player) {
        super.stopSeenByPlayer(player);
        bar.removePlayer(player);
    }

    @Override
    public boolean fireImmune() {
        return true;
    }

    @Override
    public boolean canBreatheUnderwater() {
        return true;
    }

    @Override
    public boolean isPushable() {
        return false;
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
        return false;
    }

    @Override
    public void checkDespawn() {}

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        output.putInt("out_for", lit() ? 0 : Math.max(1, outFor));
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        outFor = input.getIntOr("out_for", 0);
        entityData.set(LIT, outFor <= 0);
        if (hasCustomName()) bar.setName(getDisplayName());
    }

    @Override
    protected @Nullable SoundEvent getAmbientSound() {
        return lit() ? SoundEvents.BLAZE_BURN : null;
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
        playSound(SoundEvents.RAVAGER_STEP, 0.5f, 0.6f);
    }
}

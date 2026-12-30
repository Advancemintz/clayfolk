package dev.clayfolk.under.boss;

import dev.clayfolk.under.Crazing;
import dev.clayfolk.under.Lair;
import dev.clayfolk.under.UnderContent;
import dev.clayfolk.under.beast.Baked;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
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
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.Pose;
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
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Old Crazing: a serpent made of everyone who broke and was never mended. This is its head, and behind it come
 * {@link #PARTS} lengths of body, each a thing of its own that can be hit.
 *
 * <p>The rule of the fight. A length that is struck down falls out of the line and lies in a heap. After {@link #DOWN}
 * ticks it gets up again, whole, and joins on behind. Only slip takes it in for good, and slip is water here: a heap that
 * lies in water, is rained on, or is reached by a bottle of water is gone. A blow moves a heap along the ground, so it can
 * be knocked into one of the pools of the lair, and a bucket poured over it does as well. Nothing harms the head while a
 * length of body is left. When all are gone the head is struck down like the rest, and has to go the same way.
 * Then it leaves the shard cone.
 *
 * <p>There is one bar for all of it: what the head and the lengths that stand have left, of what all of them had.
 * When nobody has been near for half a minute it goes back to where it lay, and what was struck down gets up. What slip took stays gone.
 *
 * <p>Where the King's fire is out, the head and every length stand where they are. A length that is struck down then
 * is gone as if slip had taken it, and so is a heap at the first blow. The head is still not harmed while a length is
 * left, and leaves the shard cone when it breaks.
 */
public final class OldCrazing extends PathfinderMob implements Crazing.Doused {
    /** Lengths of body behind the head. */
    public static final int PARTS = 7;
    /** Ticks a heap lies before it gets up: fifteen seconds. */
    public static final int DOWN = 300;
    /** How far apart the lengths follow each other. */
    private static final double APART = 1.25;
    /** With nobody within this many blocks for this many ticks, it goes home. */
    private static final int LEFT_ALONE = 48, GOES_HOME = 600;
    private static final EntityDataAccessor<Boolean> HEAP = SynchedEntityData.defineId(OldCrazing.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDimensions LYING = EntityDimensions.scalable(1.3f, 0.6f);

    private final ServerBossEvent bar = new ServerBossEvent(Mth.createInsecureUUID(random), getDisplayName(), BossEvent.BossBarColor.YELLOW, BossEvent.BossBarOverlay.NOTCHED_10);
    /** The body, from the neck back. Not saved: the head makes it anew. */
    private final List<Part> body = new ArrayList<>();
    /** How many lengths slip has not taken. */
    private int left = PARTS;
    /** Ticks until a head that was struck down gets up, and how long nobody has been near. */
    public int risesIn;
    private int alone;
    private boolean taken;

    public OldCrazing(EntityType<? extends OldCrazing> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        xpReward = 50;
    }

    public static AttributeSupplier.Builder attributes() {
        return PathfinderMob.createMobAttributes().add(Attributes.MAX_HEALTH, 80).add(Attributes.MOVEMENT_SPEED, 0.27).add(Attributes.ATTACK_DAMAGE, 7).add(Attributes.ARMOR, 8)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.8).add(Attributes.FOLLOW_RANGE, 40).add(Attributes.STEP_HEIGHT, 1.1);
    }

    public static AttributeSupplier.Builder partAttributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 20).add(Attributes.ARMOR, 6).add(Attributes.KNOCKBACK_RESISTANCE, 1).add(Attributes.STEP_HEIGHT, 1.1);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder data) {
        super.defineSynchedData(data);
        data.define(HEAP, false);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(2, new MeleeAttackGoal(this, 1, true));
        goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.6));
        goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 16));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, LivingEntity.class, 10, false, false, (prey, level) -> Baked.prey(this, prey, level)));
    }

    /** Whether the head lies in a heap. */
    public boolean heap() {
        return entityData.get(HEAP);
    }

    /** How many lengths of body slip has not taken. */
    public int left() {
        return left;
    }

    /** How full its bar is, from 0 to 1. */
    public float shown() {
        return bar.getProgress();
    }

    /** The body as it is now, from the neck back. */
    public List<Part> body() {
        return List.copyOf(body);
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
        if (!(level() instanceof ServerLevel level) || !isAlive()) return;
        if (cold != !bar.isVisible()) bar.setVisible(!cold);
        if (heap()) {
            if (isInWater() || tickCount % 10 == 0 && isInWaterOrRain()) takeIn(level);
            // Where the fire is out, a heap lies as it is.
            else if (!cold && --risesIn <= 0) rise();
        }
        if (tickCount % 10 == 0) {
            grow(level);
            show();
            // A statue does not go home and is not made whole.
            if (!cold) home(level);
        }
    }

    /** Makes the lengths of body that should be there and are not: after waking, and after the world was opened again. */
    private void grow(ServerLevel level) {
        body.removeIf(Entity::isRemoved);
        while (body.size() < left) {
            Part part = Bosses.PART.create(level, EntitySpawnReason.MOB_SUMMONED);
            if (part == null) return;
            Entity last = body.isEmpty() ? this : body.getLast();
            double turn = (yBodyRot + 180 + body.size() * 50) * Mth.DEG_TO_RAD;
            part.snapTo(last.getX() - Math.sin(turn) * APART, last.getY(), last.getZ() + Math.cos(turn) * APART, getYRot(), 0);
            part.head = this;
            if (!level.addFreshEntity(part)) return;
            body.add(part);
        }
    }

    private void show() {
        float have = heap() ? 0 : getHealth(), all = getMaxHealth();
        for (Part part : body) {
            if (!part.heap()) have += part.getHealth();
        }
        if (!body.isEmpty()) all += PARTS * body.getFirst().getMaxHealth();
        else all += PARTS * 20;
        bar.setProgress(Math.clamp(have / all, 0, 1));
    }

    /** Counts how long nobody has been near. */
    private void home(ServerLevel level) {
        if (level.hasNearbyAlivePlayer(getX(), getY(), getZ(), LEFT_ALONE)) alone = 0;
        else if ((alone += 10) >= GOES_HOME) {
            alone = 0;
            goHome(level);
        }
    }

    /** Left alone, it goes back to where it lay, and what was struck down gets up. What slip took stays gone. */
    public void goHome(ServerLevel level) {
        if (heap()) rise();
        setHealth(getMaxHealth());
        setTarget(null);
        BlockPos lair = Lair.at(level);
        boolean far = lair != null && level.isLoaded(lair) && distanceToSqr(Vec3.atBottomCenterOf(lair.above())) > 64;
        if (far) {
            getNavigation().stop();
            snapTo(lair.getX() + 0.5, lair.getY() + 1, lair.getZ() + 0.5, getYRot(), 0);
        }
        for (Part part : body) {
            if (part.heap()) part.rise();
            part.setHealth(part.getMaxHealth());
            if (far) part.snapTo(getX(), getY(), getZ(), getYRot(), 0);
        }
    }

    /** The one a length of body follows: the nearest before it that stands, or the head. */
    Entity before(Part part) {
        for (int i = body.indexOf(part) - 1; i >= 0; i--) if (!body.get(i).heap()) return body.get(i);
        return this;
    }

    /** Slip has taken a length of body. */
    void took(Part part) {
        if (body.remove(part)) left = Math.max(0, left - 1);
        show();
    }

    private void fall() {
        setHealth(getMaxHealth());
        entityData.set(HEAP, true);
        risesIn = DOWN;
        setTarget(null);
        getNavigation().stop();
        clearFire();
    }

    private void rise() {
        entityData.set(HEAP, false);
        risesIn = 0;
        setHealth(getMaxHealth());
        playSound(SoundEvents.RAVAGER_ROAR, 1, 0.6f);
    }

    private void takeIn(ServerLevel level) {
        taken = true;
        level.sendParticles(ParticleTypes.SPLASH, getX(), getY() + 0.4, getZ(), 30, 0.5, 0.2, 0.5, 0.1);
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
        if (taken || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return super.hurtServer(level, source, damage);
        if (heap() && Baked.cold(this)) {
            // Nothing holds a cold heap together. A blow ends it, as slip would have.
            if (source.is(DamageTypeTags.IS_FIRE)) return false;
            taken = true;
            return super.hurtServer(level, source, Float.MAX_VALUE);
        }
        if (heap()) {
            shove(this, source);
            return false;
        }
        if (left > 0) {
            // While it has a body, blows ring on the head and do nothing. It knows who struck, all the same.
            if (source.getEntity() instanceof LivingEntity by && Baked.prey(this, by, level) && getTarget() == null) setTarget(by);
            if (source.getDirectEntity() != null) playSound(SoundEvents.DECORATED_POT_INSERT_FAIL, 1, 0.5f);
            return false;
        }
        return super.hurtServer(level, source, damage);
    }

    /** A blow slides a heap along the ground, away from where it came. */
    static void shove(LivingEntity heap, DamageSource source) {
        Vec3 from = source.getSourcePosition();
        if (from == null) return;
        Vec3 away = new Vec3(heap.getX() - from.x, 0, heap.getZ() - from.z);
        if (away.lengthSqr() < 1e-4) return;
        away = away.normalize();
        heap.setDeltaMovement(away.x * 0.6, 0.25, away.z * 0.6);
        heap.needsSync = true;
        heap.playSound(SoundEvents.DECORATED_POT_INSERT_FAIL, 0.8f, 0.6f);
    }

    /** Struck down with no body left, the head falls into a heap as they did. Slip ends it. */
    @Override
    public void die(DamageSource source) {
        if (level() instanceof ServerLevel level && !taken && !Baked.cold(this) && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, UnderContent.SHARDS.defaultBlockState()), getX(), getY() + 0.7, getZ(), 40, 0.5, 0.5, 0.5, 0.05);
            fall();
            return;
        }
        super.die(source);
        if (level() instanceof ServerLevel level) {
            bar.setProgress(0);
            for (Part part : List.copyOf(body)) part.discard();
            Bosses.slain(level);
        }
    }

    @Override
    public void remove(RemovalReason reason) {
        super.remove(reason);
        // The body goes where the head goes, and comes back with it.
        for (Part part : List.copyOf(body)) part.discard();
        body.clear();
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
    public boolean isPushable() {
        return false;
    }

    @Override
    protected void doPush(Entity other) {
        if (!(other instanceof Part)) super.doPush(other);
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

    /** Shards do not breathe. One that stands in a pool comes to no harm: only a heap is taken in. */
    @Override
    public boolean canBreatheUnderwater() {
        return true;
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
        output.putInt("lengths", left);
        output.putInt("rises_in", heap() ? Math.max(1, risesIn) : 0);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        left = Math.clamp(input.getIntOr("lengths", PARTS), 0, PARTS);
        risesIn = input.getIntOr("rises_in", 0);
        entityData.set(HEAP, risesIn > 0);
        if (hasCustomName()) bar.setName(getDisplayName());
    }

    @Override
    protected @Nullable SoundEvent getAmbientSound() {
        return heap() ? null : SoundEvents.RAVAGER_AMBIENT;
    }

    @Override
    public float getVoicePitch() {
        return 0.4f + random.nextFloat() * 0.1f;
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
        playSound(SoundEvents.DECORATED_POT_INSERT, 0.3f, 0.4f);
    }

    /** One length of the body. It follows the one before it, cuts whoever it touches, and can be struck down by itself. */
    public static final class Part extends Mob implements Crazing.Doused {
        private static final EntityDataAccessor<Boolean> DOWN_NOW = SynchedEntityData.defineId(Part.class, EntityDataSerializers.BOOLEAN);
        private static final EntityDimensions FALLEN = EntityDimensions.scalable(1.1f, 0.5f);
        /** What it does to whoever it touches, and the ticks between. */
        public static final float CUTS = 3;
        private static final int CUTS_EVERY = 15;
        @Nullable OldCrazing head;
        public int risesIn;
        private boolean taken;

        public Part(EntityType<? extends Part> type, Level level) {
            super(type, level);
        }

        @Override
        protected void defineSynchedData(SynchedEntityData.Builder data) {
            super.defineSynchedData(data);
            data.define(DOWN_NOW, false);
        }

        public boolean heap() {
            return entityData.get(DOWN_NOW);
        }

        public @Nullable OldCrazing head() {
            return head;
        }

        @Override
        public void onSyncedDataUpdated(EntityDataAccessor<?> accessor) {
            super.onSyncedDataUpdated(accessor);
            if (DOWN_NOW.equals(accessor)) refreshDimensions();
        }

        @Override
        protected EntityDimensions getDefaultDimensions(Pose pose) {
            return heap() ? FALLEN : super.getDefaultDimensions(pose);
        }

        @Override
        protected boolean isImmobile() {
            return heap() || Baked.cold(this) || super.isImmobile();
        }

        @Override
        public void tick() {
            boolean cold = Baked.still(this);
            super.tick();
            if (!(level() instanceof ServerLevel level) || !isAlive()) return;
            // A length with no head is nothing.
            if (head == null || head.isRemoved()) {
                discard();
                return;
            }
            if (heap()) {
                if (isInWater() || (tickCount + getId()) % 10 == 0 && isInWaterOrRain()) takeIn(level);
                else if (!cold && --risesIn <= 0) rise();
                return;
            }
            if (cold) {
                // It stands where it stood, follows nothing and cuts nobody.
                setDeltaMovement(0, getDeltaMovement().y, 0);
                return;
            }
            follow(head.heap() ? null : head.before(this));
            if ((tickCount + getId()) % CUTS_EVERY == 0) cut(level);
        }

        private void follow(@Nullable Entity lead) {
            Vec3 v = getDeltaMovement();
            if (lead == null) {
                setDeltaMovement(0, v.y, 0);
                return;
            }
            double dx = lead.getX() - getX(), dz = lead.getZ() - getZ(), far = Math.sqrt(dx * dx + dz * dz);
            // One that has been left far behind is with the rest again at once.
            if (far > 24 || Math.abs(lead.getY() - getY()) > 12) {
                snapTo(lead.getX(), lead.getY(), lead.getZ(), getYRot(), 0);
                return;
            }
            double go = far > APART ? Math.min(0.7, (far - APART) * 0.6) : 0;
            setDeltaMovement(far < 1e-3 ? 0 : dx / far * go, v.y, far < 1e-3 ? 0 : dz / far * go);
            if (far > 1e-3) {
                setYRot((float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90);
                yBodyRot = yHeadRot = getYRot();
            }
            if (horizontalCollision && onGround() && go > 0) jumpFromGround();
        }

        private void cut(ServerLevel level) {
            for (LivingEntity near : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(0.15), e -> e.isAlive() && Baked.prey(this, e, level))) {
                near.hurtServer(level, damageSources().mobAttack(head), CUTS);
            }
        }

        private void fall() {
            setHealth(getMaxHealth());
            entityData.set(DOWN_NOW, true);
            risesIn = DOWN;
            clearFire();
        }

        void rise() {
            entityData.set(DOWN_NOW, false);
            risesIn = 0;
            setHealth(getMaxHealth());
            playSound(SoundEvents.DECORATED_POT_INSERT, 1, 0.4f);
        }

        private void takeIn(ServerLevel level) {
            taken = true;
            level.sendParticles(ParticleTypes.SPLASH, getX(), getY() + 0.3, getZ(), 24, 0.4, 0.1, 0.4, 0.1);
            level.sendParticles(ParticleTypes.CLOUD, getX(), getY() + 0.3, getZ(), 8, 0.3, 0.1, 0.3, 0.02);
            playSound(SoundEvents.GENERIC_SPLASH, 1, 0.6f);
            if (head != null) head.took(this);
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
            if (taken || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return super.hurtServer(level, source, damage);
            if (heap() && Baked.cold(this)) {
                // Nothing holds a cold heap together. A blow ends it, as slip would have.
                if (source.is(DamageTypeTags.IS_FIRE)) return false;
                taken = true;
                if (head != null) head.took(this);
                return super.hurtServer(level, source, Float.MAX_VALUE);
            }
            if (heap()) {
                shove(this, source);
                return false;
            }
            // The head hears of it.
            if (head != null && source.getEntity() instanceof LivingEntity by && Baked.prey(this, by, level) && head.getTarget() == null && !head.heap()) head.setTarget(by);
            return super.hurtServer(level, source, damage);
        }

        @Override
        public void die(DamageSource source) {
            if (level() instanceof ServerLevel level && !taken && !Baked.cold(this) && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
                level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, UnderContent.SHARDS.defaultBlockState()), getX(), getY() + 0.5, getZ(), 24, 0.4, 0.4, 0.4, 0.05);
                fall();
                return;
            }
            if (head != null && !taken) head.took(this);
            super.die(source);
        }

        @Override
        public boolean isPushable() {
            return false;
        }

        @Override
        protected void doPush(Entity other) {
            if (!(other instanceof Part) && !(other instanceof OldCrazing)) super.doPush(other);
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

        /** Shards do not breathe. */
        @Override
        public boolean canBreatheUnderwater() {
            return true;
        }

        @Override
        public boolean removeWhenFarAway(double distance) {
            return false;
        }

        @Override
        public void checkDespawn() {}

        @Override
        protected @Nullable SoundEvent getHurtSound(DamageSource source) {
            return SoundEvents.DECORATED_POT_INSERT_FAIL;
        }

        @Override
        protected @Nullable SoundEvent getDeathSound() {
            return SoundEvents.DECORATED_POT_SHATTER.value();
        }

        @Override
        protected void playStepSound(BlockPos pos, BlockState state) {}
    }
}

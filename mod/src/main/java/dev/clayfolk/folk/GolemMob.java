package dev.clayfolk.folk;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.city.Ground;
import dev.clayfolk.mini.MiniBlock;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * A clay giant. The simulation owns it: this is only how it looks and fights
 * while a player is near, so it is never saved. It has one health bar and
 * simply dies when that is empty.
 */
public final class GolemMob extends PathfinderMob implements MiniBlock.Walker {
    /** In the core's order. */
    public enum Kind {
        BRUTE(4, 0.4, 0.25, 0.27, 1.1, 24),
        GOLEM(12, 1.2, 0.8, 0.23, 1.6, 36);

        final double damage, knockback, footing, speed, step;
        final int rest;

        Kind(double damage, double knockback, double footing, double speed, double step, int rest) {
            this.damage = damage;
            this.knockback = knockback;
            this.footing = footing;
            this.speed = speed;
            this.step = step;
            this.rest = rest;
        }

        public static Kind of(int i) {
            return values()[Math.floorMod(i, values().length)];
        }

        public EntityType<GolemMob> type() {
            return this == BRUTE ? FolkContent.BRUTE : FolkContent.GOLEM;
        }

        public AttributeSupplier.Builder attributes() {
            return PathfinderMob.createMobAttributes().add(Attributes.MAX_HEALTH, 40).add(Attributes.MOVEMENT_SPEED, speed)
                    .add(Attributes.ATTACK_DAMAGE, damage).add(Attributes.ATTACK_KNOCKBACK, knockback).add(Attributes.KNOCKBACK_RESISTANCE, footing)
                    .add(Attributes.STEP_HEIGHT, step).add(Attributes.FOLLOW_RANGE, 48).add(Attributes.SAFE_FALL_DISTANCE, 16);
        }
    }

    private static final EntityDataAccessor<Integer> FACTION = SynchedEntityData.defineId(GolemMob.class, EntityDataSerializers.INT);
    /** How far it will chase from its post, and how long it holds a grudge. */
    private static final double LEASH = 48;
    private static final int GRUDGE = 400;

    public int city = -1;
    /** Its number in the city's books, or -1 for one that only acts out a battle. */
    public int golem = -1;
    /** Clay blocks left where it falls. */
    public int remains;
    /** Where it stands when there is nobody to fight. */
    public Vec3 post;
    private List<? extends LivingEntity> foes = List.of();
    private int until, nextBlow, hurtAt = -1000;

    public GolemMob(EntityType<? extends GolemMob> type, Level level) {
        super(type, level);
    }

    /** Puts one in the world. Null if there is no room for it. */
    public static GolemMob send(ServerLevel level, Vec3 at, Kind kind, int faction, int city, int health, int most) {
        GolemMob m = kind.type().create(level, EntitySpawnReason.MOB_SUMMONED);
        if (m == null) return null;
        m.snapTo(at.x, Ground.feet(level, at.x, at.z, at.y), at.z, level.getRandom().nextFloat() * 360, 0);
        if (!level.noCollision(m)) return null;
        m.city = city;
        m.entityData.set(FACTION, faction);
        m.getAttribute(Attributes.MAX_HEALTH).setBaseValue(most);
        m.setHealth(health);
        m.post = m.position();
        m.setPersistenceRequired();
        return level.addFreshEntity(m) ? m : null;
    }

    public Kind kind() {
        return getType() == FolkContent.BRUTE ? Kind.BRUTE : Kind.GOLEM;
    }

    public int getFaction() {
        return entityData.get(FACTION);
    }

    /** 0 while whole, up to 2 when close to breaking. */
    public int cracks() {
        float left = getHealth() / getMaxHealth();
        return left > 0.7f ? 0 : left > 0.35f ? 1 : 2;
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder data) {
        super.defineSynchedData(data);
        data.define(FACTION, 0);
    }

    // ---- Walls ----

    @Override
    protected PathNavigation createNavigation(Level level) {
        return new WallPaths(this, level);
    }

    @Override
    public boolean welcome(int faction) {
        return getFaction() == faction;
    }

    /** They step over what they can, wherever it is. */
    @Override
    public boolean small() {
        return false;
    }

    // ---- Fighting ----

    /** Goes for each of these in turn, for this many ticks at most. */
    public void fight(List<? extends LivingEntity> them, int ticks) {
        foes = List.copyOf(them);
        until = tickCount + ticks;
        nextBlow = tickCount + 10;
    }

    public void standDown() {
        foes = List.of();
        setAggressive(false);
        getNavigation().stop();
    }

    public boolean isFighting() {
        return foe() != null;
    }

    /** Hurt a moment ago, so the simulation may not know its health yet. */
    public boolean justHurt() {
        return tickCount - hurtAt < 100;
    }

    private LivingEntity foe() {
        if (tickCount > until) return null;
        for (LivingEntity e : foes) {
            boolean safe = e instanceof Player p && (p.isCreative() || p.isSpectator());
            if (e.isAlive() && !safe && e.level() == level() && (post == null || e.position().distanceTo(post) < LEASH)) return e;
        }
        return null;
    }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        LivingEntity foe = foe();
        if (foe == null) {
            if (!foes.isEmpty()) standDown();
            if (tickCount % 20 == 0 && post != null && distanceToSqr(post) > 9 && getNavigation().isDone()) {
                getNavigation().moveTo(post.x, post.y, post.z, 0.9);
            }
            return;
        }
        setAggressive(true);
        getLookControl().setLookAt(foe, 30, 30);
        if (distanceToSqr(foe) < 9 && getNavigation().isDone()) {
            // Paths end a block short. The last step is on foot.
            getMoveControl().setWantedPosition(foe.getX(), foe.getY(), foe.getZ(), 1.2);
        } else if (tickCount % 10 == 0) {
            getNavigation().moveTo(foe, 1.2);
        }
        double reach = (getBbWidth() + foe.getBbWidth()) / 2 + 0.2 + getBbHeight() * 0.3;
        boolean inFront = foe.getY() < getY() + getBbHeight() && foe.getY(1) > getY() - 0.5;
        if (tickCount >= nextBlow && inFront && position().subtract(foe.position()).horizontalDistance() < reach && hasLineOfSight(foe)) {
            nextBlow = tickCount + kind().rest;
            swingForAttack(InteractionHand.MAIN_HAND);
            doHurtTarget(level, foe);
        }
    }

    @Override
    public boolean doHurtTarget(ServerLevel level, Entity target) {
        boolean hit = super.doHurtTarget(level, target);
        level.playSound(null, blockPosition(), SoundEvents.IRON_GOLEM_ATTACK, SoundSource.HOSTILE, 0.8f, kind() == Kind.BRUTE ? 1.4f : 0.8f);
        return hit;
    }

    private boolean sameSide(Entity e) {
        return city >= 0 && (e instanceof SoldierMob s && s.city == city || e instanceof GolemMob g && g.city == city);
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
        Entity by = source.getEntity();
        if (sameSide(by)) return false;
        if (source.is(DamageTypes.IN_WALL)) return false; // clay does not breathe, and its city may build over it
        if (golem >= 0 && (by instanceof SoldierMob s && s.city < -1 || by instanceof GolemMob g && g.golem < 0)) {
            // A raid being acted out. The simulation has already settled who was hurt.
            playSound(getHurtSound(source), 0.5f, getVoicePitch());
            return false;
        }
        boolean hurt = super.hurtServer(level, source, damage);
        if (!hurt || !isAlive()) return hurt;
        hurtAt = tickCount;
        if (golem >= 0) Clayfolk.cities().golemHurt(this);
        if (by instanceof ServerPlayer p && city >= 0) Clayfolk.cities().deed(p, city, "punch", 1);
        if (by instanceof LivingEntity e && !isFighting()) fight(List.of(e), GRUDGE);
        return true;
    }

    @Override
    public void die(DamageSource source) {
        if (level() instanceof ServerLevel level && !isRemoved() && !dead) {
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.CLAY.defaultBlockState()), getX(), getY(0.5), getZ(),
                    40, getBbWidth() / 2, getBbHeight() / 3, getBbWidth() / 2, 0.05);
            if (golem >= 0) Clayfolk.cities().golemFell(this);
            if (source.getEntity() instanceof ServerPlayer p && city >= 0) Clayfolk.cities().deed(p, city, "kill", 1);
        }
        super.die(source);
    }

    /** Dies where the simulation says it did. The clay is already accounted for. */
    public void perish() {
        golem = -1;
        remains = 0;
        kill((ServerLevel) level());
    }

    @Override
    protected void dropCustomDeathLoot(ServerLevel level, DamageSource source, boolean byPlayer) {
        if (remains > 0) spawnAtLocation(level, new ItemStack(Items.CLAY, remains));
    }

    // ---- Sounds ----

    @Override
    public float getVoicePitch() {
        return kind() == Kind.BRUTE ? 0.9f : 0.5f;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.DECORATED_POT_INSERT_FAIL;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.DECORATED_POT_SHATTER.value();
    }

    @Override
    protected void playStepSound(BlockPos pos, BlockState state) {
        playSound(SoundEvents.IRON_GOLEM_STEP, kind() == Kind.BRUTE ? 0.3f : 0.8f, kind() == Kind.BRUTE ? 1.3f : 0.7f);
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }
}

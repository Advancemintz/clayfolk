package dev.clayfolk.folk;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.city.Ground;
import dev.clayfolk.mini.MiniBlock;
import java.util.List;
import java.util.UUID;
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
import net.minecraft.world.InteractionResult;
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
import net.minecraft.world.phys.AABB;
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
        GOLEM(12, 1.2, 0.8, 0.23, 1.6, 36),
        /** The size of a player, and about a match for one in diamond armour. */
        AVATAR(9, 0.7, 0.6, 0.3, 1.1, 24),
        /** Eight blocks tall. How it walks and fights is in {@link Colossus}. */
        COLOSSUS(18, 0, 1, 0.16, 1.1, 0);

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
            return switch (this) {
                case BRUTE -> FolkContent.BRUTE;
                case GOLEM -> FolkContent.GOLEM;
                case AVATAR -> FolkContent.AVATAR;
                case COLOSSUS -> FolkContent.COLOSSUS;
            };
        }

        public AttributeSupplier.Builder attributes() {
            return PathfinderMob.createMobAttributes().add(Attributes.MAX_HEALTH, 40).add(Attributes.MOVEMENT_SPEED, speed)
                    .add(Attributes.ATTACK_DAMAGE, damage).add(Attributes.ATTACK_KNOCKBACK, knockback).add(Attributes.KNOCKBACK_RESISTANCE, footing)
                    .add(Attributes.STEP_HEIGHT, step).add(Attributes.FOLLOW_RANGE, 48).add(Attributes.SAFE_FALL_DISTANCE, 16);
        }
    }

    private static final EntityDataAccessor<Integer> FACTION = SynchedEntityData.defineId(GolemMob.class, EntityDataSerializers.INT);
    /** The player an avatar looks like, or empty. */
    private static final EntityDataAccessor<String> LIKE = SynchedEntityData.defineId(GolemMob.class, EntityDataSerializers.STRING);
    /** What beats in it, or -1. */
    private static final EntityDataAccessor<Integer> HEART = SynchedEntityData.defineId(GolemMob.class, EntityDataSerializers.INT);
    /** How far it will chase from home, and how long it holds a grudge. An avatar goes further. */
    private static final double LEASH = 48;
    public static final double ROAM = 128;
    private static final int GRUDGE = 400;

    public int city = -1;
    /** Its number in the city's books, or -1 for one that only acts out a battle. */
    public int golem = -1;
    /** Clay blocks left where it falls. */
    public int remains;
    /** Where it stands when there is nobody to fight. */
    public Vec3 post;
    /** Where it came from, and will not stray too far from. */
    public Vec3 home;
    /** A faction whose gates open for it although it is not one of theirs, or -1. */
    public int guestOf = -1;
    /** The player it walks with, or null. */
    public UUID friend;
    /** At work, so it goes where that takes it. */
    public boolean busy;
    /** Getting through something on the way to its foe, so it does not look for a way round. */
    public boolean digging;
    private List<? extends LivingEntity> foes = List.of();
    private int until, nextBlow, hurtAt = -1000;
    /** Ticks until it shouts, or 0, and when it can again. */
    int breath, nextShout;
    private final Colossus colossus;

    public GolemMob(EntityType<? extends GolemMob> type, Level level) {
        super(type, level);
        colossus = type == FolkContent.COLOSSUS ? new Colossus(this) : null;
    }

    /** Null for all others. */
    public Colossus colossus() {
        return colossus;
    }

    /** Puts one in the world. Null if there is no room for it. */
    public static GolemMob send(ServerLevel level, Vec3 at, Kind kind, int faction, int city, int health, int most) {
        GolemMob m = kind.type().create(level, EntitySpawnReason.MOB_SUMMONED);
        if (m == null) return null;
        m.snapTo(at.x, Ground.feet(level, at.x, at.z, at.y), at.z, level.getRandom().nextFloat() * 360, 0);
        if (kind == Kind.COLOSSUS ? !Colossus.room(level, m.position()) : !level.noCollision(m)) return null;
        m.city = city;
        m.entityData.set(FACTION, faction);
        m.getAttribute(Attributes.MAX_HEALTH).setBaseValue(most);
        m.setHealth(health);
        m.post = m.home = m.position();
        m.setPersistenceRequired();
        return level.addFreshEntity(m) ? m : null;
    }

    public Kind kind() {
        return getType() == FolkContent.BRUTE ? Kind.BRUTE : getType() == FolkContent.AVATAR ? Kind.AVATAR : getType() == FolkContent.COLOSSUS ? Kind.COLOSSUS : Kind.GOLEM;
    }

    public int getFaction() {
        return entityData.get(FACTION);
    }

    public String getLike() {
        return entityData.get(LIKE);
    }

    public void setLike(String player) {
        entityData.set(LIKE, player);
    }

    /** Null if it has none. */
    public Heart heart() {
        int h = entityData.get(HEART);
        return h < 0 ? null : Heart.values()[h];
    }

    public void setHeart(Heart heart) {
        entityData.set(HEART, heart == null ? -1 : heart.ordinal());
    }

    @Override
    public boolean fireImmune() {
        return super.fireImmune() || heart() == Heart.FIRE;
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
        data.define(LIKE, "");
        data.define(HEART, -1);
    }

    // ---- Walls ----

    @Override
    protected PathNavigation createNavigation(Level level) {
        return new WallPaths(this, level);
    }

    @Override
    public boolean welcome(int faction) {
        return getFaction() == faction || guestOf == faction;
    }

    @Override
    public boolean giant() {
        return true;
    }

    /** From higher ground a low wall is only one more step, so beside one they mind their feet. */
    @Override
    public float maxUpStep() {
        AABB near = getBoundingBox().inflate(0.6, 0, 0.6).expandTowards(0, -2, 0);
        for (BlockPos p : BlockPos.betweenClosed(BlockPos.containing(near.minX, near.minY, near.minZ), BlockPos.containing(near.maxX, near.minY + 3, near.maxZ))) {
            if (MiniBlock.part(level().getBlockState(p)) == MiniBlock.Part.WALL) return 0.6f;
        }
        return super.maxUpStep();
    }

    @Override
    public void travel(Vec3 input) {
        if (colossus == null) super.travel(input);
        else if (level() instanceof ServerLevel level) colossus.walk(level);
    }

    // ---- Its shoulders ----

    /** Never: the simulation keeps them. It is not said of the whole type, as nobody may ride what is never saved. */
    @Override
    public boolean saveAsPassenger(net.minecraft.world.level.storage.ValueOutput out) {
        return false;
    }

    /** Or it would leave the world together with a player who quits up there. */
    @Override
    public boolean hasExactlyOnePlayerPassenger() {
        return false;
    }

    @Override
    protected boolean canAddPassenger(Entity e) {
        return Shoulders.room(this, e);
    }

    /** Off to war, for one. It sets them down first, as they would fall from up there once it is gone. */
    @Override
    public void remove(RemovalReason reason) {
        if (!level().isClientSide() && !isRemoved()) ejectPassengers();
        super.remove(reason);
    }

    /** It carries them. They do not steer it. */
    @Override
    public LivingEntity getControllingPassenger() {
        return null;
    }

    @Override
    protected Vec3 getPassengerAttachmentPoint(Entity e, net.minecraft.world.entity.EntityDimensions size, float scale) {
        return Shoulders.seat(this, Math.max(0, getPassengers().indexOf(e)), e instanceof Player);
    }

    /** It sets them down between its feet, as it is a long way to fall. */
    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity e) {
        return position();
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (colossus == null || hand != InteractionHand.MAIN_HAND || player.isSecondaryUseActive() || !player.getItemInHand(hand).isEmpty()) return super.mobInteract(player, hand);
        if (player instanceof ServerPlayer p && !isFighting()) {
            if (Clayfolk.cities().isFriend(p, city)) p.startRiding(this);
            else p.sendOverlayMessage(net.minecraft.network.chat.Component.translatable("message.clayfolk.shoulder"));
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public boolean isPushable() {
        return colossus == null && super.isPushable();
    }

    @Override
    public void handleEntityEvent(byte id) {
        if (colossus != null && (id == Colossus.STOMP || id == Colossus.HURL)) {
            colossus.act = id;
            colossus.actAt = tickCount;
        } else {
            super.handleEntityEvent(id);
        }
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

    List<? extends LivingEntity> foes() {
        return foes;
    }

    private LivingEntity foe() {
        if (tickCount > until) return null;
        for (LivingEntity e : foes) {
            boolean safe = e instanceof Player p && (p.isCreative() || p.isSpectator());
            if (e.isAlive() && !safe && e.level() == level() && (home == null || e.position().distanceTo(home) < (kind() == Kind.AVATAR ? ROAM : LEASH))) return e;
        }
        return null;
    }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        if (tickCount % 10 == 0) Heart.beat(this, level);
        LivingEntity foe = foe();
        if (foe == null) {
            breath = 0;
            if (!foes.isEmpty()) standDown();
            if (colossus != null) {
                colossus.think(level, null);
                return;
            }
            if (post == null || busy) return;
            if (distanceToSqr(post) <= 9) {
                if (friend == null) return;
                getNavigation().stop(); // near enough, and not in the way
                if (level.getPlayerByUUID(friend) instanceof Player p) getLookControl().setLookAt(p, 20, 30);
                return;
            }
            boolean far = friend != null && distanceToSqr(post) > 64;
            if (tickCount % 10 == 0 && friend != null || tickCount % 20 == 0 && getNavigation().isDone()) {
                getNavigation().moveTo(post.x, post.y, post.z, far ? 1.3 : 0.9);
            }
            return;
        }
        setAggressive(true);
        if (!digging) Heart.shout(this, level, foe);
        if (colossus != null) {
            colossus.think(level, foe);
            return;
        }
        if (!digging) getLookControl().setLookAt(foe, 30, 30);
        if (digging) {
            // Whoever sent it moves it.
        } else if (distanceToSqr(foe) < 9 && getNavigation().isDone()) {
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
        if (hit && target instanceof LivingEntity e) Heart.struck(this, e);
        level.playSound(null, blockPosition(), SoundEvents.IRON_GOLEM_ATTACK, SoundSource.HOSTILE, 0.8f, kind() == Kind.GOLEM ? 0.8f : 1.4f);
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
        boolean hurt = super.hurtServer(level, source, Heart.felt(this, damage));
        if (!hurt || !isAlive()) return hurt;
        hurtAt = tickCount;
        if (golem >= 0) Clayfolk.cities().golemHurt(this);
        if (by instanceof ServerPlayer p && city >= 0) Clayfolk.cities().deed(p, city, "punch", 1);
        if (by instanceof LivingEntity e && !isFighting() && !e.getUUID().equals(friend)) fight(List.of(e), GRUDGE);
        return true;
    }

    @Override
    public void die(DamageSource source) {
        if (level() instanceof ServerLevel level && !isRemoved() && !dead) {
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.CLAY.defaultBlockState()), getX(), getY(0.5), getZ(),
                    40, getBbWidth() / 2, getBbHeight() / 3, getBbWidth() / 2, 0.05);
            ejectPassengers();
            if (golem >= 0) Clayfolk.cities().golemFell(this);
            if (source.getEntity() instanceof ServerPlayer p && city >= 0) Clayfolk.cities().deed(p, city, "kill", 1);
        }
        super.die(source);
    }

    @Override
    protected void tickDeath() {
        if (colossus == null || deathTime >= Colossus.GONE - 1) {
            super.tickDeath();
            return;
        }
        if (++deathTime == Colossus.FALLS && level() instanceof ServerLevel level) colossus.crash(level);
    }

    /** Dies where the simulation says it did. The clay is already accounted for. */
    public void perish() {
        golem = -1;
        remains = 0;
        setHeart(null); // whoever won has it
        kill((ServerLevel) level());
    }

    @Override
    protected void dropCustomDeathLoot(ServerLevel level, DamageSource source, boolean byPlayer) {
        for (int left = remains; left > 0; left -= 64) spawnAtLocation(level, new ItemStack(Items.CLAY, Math.min(left, 64)));
        if (heart() != null) spawnAtLocation(level, new ItemStack(heart().item));
    }

    // ---- Sounds ----

    @Override
    public float getVoicePitch() {
        return switch (kind()) {
            case BRUTE -> 0.9f;
            case GOLEM -> 0.5f;
            case AVATAR -> 0.7f;
            case COLOSSUS -> 0.3f;
        };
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
        playSound(Voices.STEP, kind() == Kind.GOLEM ? 1.4f : 0.3f, kind() == Kind.GOLEM ? 0.7f : 1.3f);
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }
}

package dev.clayfolk.legion;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.folk.CompanionItem;
import dev.clayfolk.folk.Rider;
import dev.clayfolk.folk.SoldierMob;
import dev.clayfolk.under.Cones;
import dev.clayfolk.under.Heat;
import dev.clayfolk.under.beast.Beasts;
import dev.clayfolk.under.beast.WildLump;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.MoveTowardsRestrictionGoal;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/**
 * The Unshaped: all the clay of the marsh that should have risen as people and animals, run together into one heap
 * because the towers dry the pools. It swallows whoever it reaches, and holds them a while.
 *
 * <p>Wet, it cannot be cut: a blade goes through and the clay closes behind it. By a fire it stiffens, in five
 * seconds, and stays stiff for fifteen. Only then can it be struck. Standing in slip it never stiffens. At each
 * quarter of its health it sheds two wild lumps and is smaller. The numbers are the constants below.
 */
public final class Unshaped extends Monster {
    private static final EntityDataAccessor<Boolean> STIFF = SynchedEntityData.defineId(Unshaped.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> SHED = SynchedEntityData.defineId(Unshaped.class, EntityDataSerializers.INT);
    /** How far it feels a fire, to each side and up and down. */
    public static final int FEELS = 7, FEELS_UP = 3;
    /** Ticks by a fire until it is stiff, and ticks it stays so. */
    public static final int STIFFENS = 100, STIFF_FOR = 300;
    /** Ticks it holds someone, what that does to them each second, and ticks until it can swallow again. */
    public static final int HOLDS = 60, CRUSH = 3, RESTS = 100;
    /** How many times it sheds, how many lumps each time, and how much smaller it is after each. */
    public static final int SHEDS = 3, LUMPS = 2;
    private static final double SHRINK = 0.13;
    /** How far from where it rose it goes. */
    public static final int ROAMS = 40;

    private final ServerBossEvent bar = new ServerBossEvent(java.util.UUID.randomUUID(), Component.translatable("entity.clayfolk.unshaped"), BossEvent.BossBarColor.WHITE, BossEvent.BossBarOverlay.NOTCHED_6);
    private int warm, stiffFor, holds, rests;

    public Unshaped(EntityType<? extends Unshaped> type, Level level) {
        super(type, level);
        xpReward = 120;
    }

    public static AttributeSupplier.Builder attributes() {
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 160).add(Attributes.MOVEMENT_SPEED, 0.2).add(Attributes.ATTACK_DAMAGE, 5)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1).add(Attributes.FOLLOW_RANGE, 40).add(Attributes.STEP_HEIGHT, 1.6);
    }

    /** Lets it rise at a place. It stays within reach of {@code lair}. */
    public static Unshaped rise(ServerLevel level, Vec3 at, BlockPos lair) {
        Unshaped u = LegionContent.UNSHAPED.create(level, EntitySpawnReason.EVENT);
        if (u == null) return null;
        u.snapTo(at.x, at.y, at.z, level.getRandom().nextFloat() * 360, 0);
        u.setHomeTo(lair, ROAMS);
        u.setPersistenceRequired();
        if (!level.addFreshEntity(u)) return null;
        level.playSound(null, u.blockPosition(), SoundEvents.SLIME_SQUISH, u.getSoundSource(), 3, 0.4f);
        level.sendParticles(ParticleTypes.SPLASH, at.x, at.y + 1, at.z, 80, 1.5, 0.8, 1.5, 0.1);
        return u;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder data) {
        super.defineSynchedData(data);
        data.define(STIFF, false);
        data.define(SHED, 0);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(2, new MeleeAttackGoal(this, 1, true));
        goalSelector.addGoal(4, new MoveTowardsRestrictionGoal(this, 1));
        goalSelector.addGoal(6, new RandomStrollGoal(this, 0.7));
        goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 12));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, false));
        targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, SoldierMob.class, false, (LivingEntity e, ServerLevel l) -> e instanceof SoldierMob m && m.role == SoldierMob.Role.COMPANION));
    }

    /** Whether it has stiffened, and can be struck. */
    public boolean stiff() {
        return entityData.get(STIFF);
    }

    /** How many times it has shed lumps. */
    public int shed() {
        return entityData.get(SHED);
    }

    private void stiffen(boolean stiff) {
        if (stiff == stiff()) return;
        entityData.set(STIFF, stiff);
        stiffFor = stiff ? STIFF_FOR : 0;
        warm = 0;
        getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(stiff ? 0.07 : 0.2);
        if (stiff) ejectPassengers();
        playSound(stiff ? SoundEvents.DECORATED_POT_INSERT_FAIL : SoundEvents.SLIME_SQUISH, 2, stiff ? 0.5f : 0.6f);
    }

    private boolean byFire(ServerLevel level) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        BlockPos feet = blockPosition();
        for (int dy = -1; dy <= FEELS_UP; dy++) {
            for (int dx = -FEELS; dx <= FEELS; dx++) {
                for (int dz = -FEELS; dz <= FEELS; dz++) {
                    if (dx * dx + dz * dz <= FEELS * FEELS && Heat.is(level.getBlockState(at.setWithOffset(feet, dx, dy, dz)))) return true;
                }
            }
        }
        return false;
    }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        bar.setProgress(getHealth() / getMaxHealth());
        if (rests > 0) rests--;
        if (tickCount % 10 == 0) {
            boolean wet = isInWater() || level.isRainingAt(blockPosition().above(2));
            if (stiff()) {
                stiffFor -= wet ? 40 : 10;
                if (stiffFor <= 0) stiffen(false);
            } else if (!wet && byFire(level)) {
                warm += 10;
                level.sendParticles(ParticleTypes.CLOUD, getX(), getY() + getBbHeight(), getZ(), 6, getBbWidth() * 0.3, 0.2, getBbWidth() * 0.3, 0.01);
                if (warm >= STIFFENS) stiffen(true);
            } else {
                warm = Math.max(0, warm - (wet ? 30 : 5));
            }
        }
        Entity held = getFirstPassenger();
        if (held != null) {
            holds++;
            if (holds % 20 == 0) held.hurtServer(level, damageSources().mobAttack(this), CRUSH);
            if (holds >= HOLDS) ejectPassengers();
        }
    }

    /** Wet, it takes whoever it reaches into itself. Stiff, it can only knock them about. */
    @Override
    public boolean doHurtTarget(ServerLevel level, Entity target) {
        if (stiff() || rests > 0 || isVehicle() || !(target instanceof LivingEntity) || target instanceof Player p && p.isCreative()) return super.doHurtTarget(level, target);
        if (!target.startRiding(this, true, true)) return super.doHurtTarget(level, target);
        holds = 0;
        playSound(SoundEvents.SLIME_SQUISH, 2, 0.5f);
        return true;
    }

    @Override
    protected void removePassenger(Entity passenger) {
        super.removePassenger(passenger);
        rests = RESTS;
        holds = 0;
    }

    /** Whoever it holds is in the middle of it. */
    @Override
    protected Vec3 getPassengerAttachmentPoint(Entity passenger, EntityDimensions dimensions, float scale) {
        return new Vec3(0, dimensions.height() * 0.15, 0);
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
        if (!stiff() && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            // The blade goes through, and the clay closes behind it.
            if (source.getEntity() != null && tickCount % 4 == 0) {
                playSound(SoundEvents.SLIME_SQUISH, 1, 0.8f);
                level.sendParticles(ParticleTypes.SPLASH, getX(), getY() + getBbHeight() * 0.6, getZ(), 12, getBbWidth() * 0.3, 0.3, getBbWidth() * 0.3, 0.1);
                if (source.getEntity() instanceof ServerPlayer p) p.sendOverlayMessage(Component.translatable("message.clayfolk.unshaped_wet"));
            }
            return false;
        }
        boolean hurt = super.hurtServer(level, source, damage);
        if (hurt && isAlive()) {
            int due = (int) ((1 - getHealth() / getMaxHealth()) * (SHEDS + 1));
            while (shed() < Math.min(due, SHEDS)) shed(level);
        }
        return hurt;
    }

    /** Part of it comes away as wild lumps, and what is left is smaller. */
    private void shed(ServerLevel level) {
        entityData.set(SHED, shed() + 1);
        getAttribute(Attributes.SCALE).setBaseValue(1 - SHRINK * shed());
        for (int i = 0; i < LUMPS; i++) {
            WildLump lump = Beasts.LUMP.create(level, EntitySpawnReason.EVENT);
            if (lump == null) continue;
            double turn = random.nextDouble() * Math.PI * 2;
            lump.snapTo(getX() + Math.cos(turn) * 1.5, getY() + 0.5, getZ() + Math.sin(turn) * 1.5, random.nextFloat() * 360, 0);
            lump.setDeltaMovement(Math.cos(turn) * 0.35, 0.4, Math.sin(turn) * 0.35);
            level.addFreshEntity(lump);
        }
        playSound(SoundEvents.SLIME_SQUISH, 2, 0.7f);
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (level() instanceof ServerLevel level) Towers.unshapedFell(level, this, source.getEntity() instanceof ServerPlayer p ? p : (ServerPlayer) level.getNearestPlayer(this, 32));
    }

    @Override
    protected void dropCustomDeathLoot(ServerLevel level, DamageSource source, boolean byPlayer) {
        super.dropCustomDeathLoot(level, source, byPlayer);
        spawnAtLocation(level, new ItemStack(Cones.WET));
        // The warden of the marsh, whom it swallowed long ago, is whole. He comes with whoever got him out.
        spawnAtLocation(level, CompanionItem.stack(new Rider("Warden", -1, -1, Rider.MAX_HEALTH + 5, true, null, Rider.UMBER, false)));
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
    public boolean isSensitiveToWater() {
        return false;
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return SoundEvents.SLIME_SQUISH_SMALL;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.DECORATED_POT_INSERT_FAIL;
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
        out.putInt("shed", shed());
        out.putInt("stiff_for", stiff() ? stiffFor : 0);
        out.putInt("warm", warm);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput in) {
        super.readAdditionalSaveData(in);
        entityData.set(SHED, in.getIntOr("shed", 0));
        stiffFor = in.getIntOr("stiff_for", 0);
        entityData.set(STIFF, stiffFor > 0);
        warm = in.getIntOr("warm", 0);
        if (stiff()) getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.07);
    }
}

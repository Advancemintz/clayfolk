package dev.clayfolk.legion;

import dev.clayfolk.folk.SoldierMob;
import dev.clayfolk.towns.Dweller;
import dev.clayfolk.under.Clays;
import dev.clayfolk.under.UnderContent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.MoveTowardsRestrictionGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/**
 * One of the Legion: someone baked with the Kiln King's fire, the colour washed off first. As tall as a player.
 * They go for players, for the people of the towns and for clay people who walk about. Rain and fire are nothing to them.
 *
 * <p>Many of them stand in rows and wait. One who stands does nothing until someone comes close, or one of them is
 * struck; then all who stand near wake together. A captain is bigger, and a fort is broken when its captain falls.
 */
public final class Legionary extends Monster {
    private static final EntityDataAccessor<Integer> LOOK = SynchedEntityData.defineId(Legionary.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> CAPTAIN = SynchedEntityData.defineId(Legionary.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> STANDING = SynchedEntityData.defineId(Legionary.class, EntityDataSerializers.BOOLEAN);
    /** How close someone may come to those who stand, and how far the waking spreads. */
    public static final int WAKES_AT = 5, WAKES = 14;
    /** How far from their fort they go. */
    public static final int POST = 40;
    /** The fort they are of, as {@link Fort#key}, or 0 for one who is nobody's. */
    private long fort;

    public Legionary(EntityType<? extends Legionary> type, Level level) {
        super(type, level);
        xpReward = 8;
    }

    public static AttributeSupplier.Builder attributes() {
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 24).add(Attributes.ATTACK_DAMAGE, 5).add(Attributes.ARMOR, 8)
                .add(Attributes.MOVEMENT_SPEED, 0.27).add(Attributes.FOLLOW_RANGE, 28).add(Attributes.KNOCKBACK_RESISTANCE, 0.3).add(Attributes.STEP_HEIGHT, 1.1);
    }

    /** Puts one of a fort's garrison into the world. */
    public static Legionary make(ServerLevel level, Vec3 at, float facing, long fort, BlockPos post, boolean captain, boolean standing) {
        Legionary l = LegionContent.LEGIONARY.create(level, EntitySpawnReason.EVENT);
        if (l == null) return null;
        l.snapTo(at.x, at.y, at.z, facing, 0);
        l.setYHeadRot(facing);
        l.setYBodyRot(facing);
        l.fort = fort;
        l.entityData.set(LOOK, level.getRandom().nextInt(1 << 16));
        l.entityData.set(STANDING, standing);
        if (post != null) l.setHomeTo(post, POST);
        if (captain) l.promote();
        l.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(captain ? Items.IRON_AXE : Items.STONE_SWORD));
        l.setDropChance(EquipmentSlot.MAINHAND, 0);
        l.setPersistenceRequired();
        return level.addFreshEntity(l) ? l : null;
    }

    private void promote() {
        entityData.set(CAPTAIN, true);
        getAttribute(Attributes.MAX_HEALTH).setBaseValue(60);
        getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(7);
        getAttribute(Attributes.SCALE).setBaseValue(1.15);
        getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0.6);
        setHealth(getMaxHealth());
        xpReward = 30;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder data) {
        super.defineSynchedData(data);
        data.define(LOOK, 0);
        data.define(CAPTAIN, false);
        data.define(STANDING, false);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.1, true));
        goalSelector.addGoal(4, new MoveTowardsRestrictionGoal(this, 1));
        goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.8));
        goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 8));
        goalSelector.addGoal(9, new RandomLookAroundGoal(this));
        targetSelector.addGoal(1, new HurtByTargetGoal(this, Legionary.class).setAlertOthers());
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
        targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, Dweller.class, true));
        targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, SoldierMob.class, true, (LivingEntity e, ServerLevel l) -> e instanceof SoldierMob m && m.role == SoldierMob.Role.COMPANION));
    }

    public int look() {
        return entityData.get(LOOK);
    }

    public boolean captain() {
        return entityData.get(CAPTAIN);
    }

    /** Whether they stand in their row and wait. */
    public boolean standing() {
        return entityData.get(STANDING);
    }

    public long fort() {
        return fort;
    }

    /** Wakes this one and all who stand near. */
    public void wake() {
        if (!standing()) return;
        entityData.set(STANDING, false);
        if (level() instanceof ServerLevel level) {
            level.playSound(null, blockPosition(), SoundEvents.DECORATED_POT_INSERT_FAIL, getSoundSource(), 1, 0.6f);
            for (Legionary l : level.getEntitiesOfClass(Legionary.class, getBoundingBox().inflate(WAKES), Legionary::standing)) l.wake();
        }
    }

    @Override
    protected boolean isImmobile() {
        return super.isImmobile() || standing();
    }

    @Override
    public void aiStep() {
        super.aiStep();
        if (standing() && level() instanceof ServerLevel level && (tickCount + getId()) % 10 == 0) {
            Player near = level.getNearestPlayer(getX(), getY(), getZ(), WAKES_AT, e -> e instanceof Player p && !p.isCreative() && !p.isSpectator());
            if (near != null) wake();
        }
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
        boolean hurt = super.hurtServer(level, source, damage);
        if (hurt) wake();
        return hurt;
    }

    @Override
    public boolean isPushable() {
        return !standing() && super.isPushable();
    }

    /** Nothing about them minds the wet. */
    @Override
    public boolean isSensitiveToWater() {
        return false;
    }

    @Override
    protected void dropCustomDeathLoot(ServerLevel level, DamageSource source, boolean byPlayer) {
        super.dropCustomDeathLoot(level, source, byPlayer);
        // What is left of someone baked is shards. A captain carried the loop that digs ironclay, and some of that clay.
        spawnAtLocation(level, new ItemStack(UnderContent.SHARDS_ITEM, 1 + random.nextInt(2)));
        if (captain()) {
            spawnAtLocation(level, new ItemStack(Clays.GROG.loop));
            spawnAtLocation(level, new ItemStack(Clays.IRONCLAY.ball, 4 + random.nextInt(5)));
        }
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return null;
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
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput out) {
        super.addAdditionalSaveData(out);
        out.putLong("fort", fort);
        out.putInt("look", look());
        out.putBoolean("captain", captain());
        out.putBoolean("standing", standing());
    }

    @Override
    protected void readAdditionalSaveData(ValueInput in) {
        super.readAdditionalSaveData(in);
        fort = in.getLongOr("fort", 0);
        entityData.set(LOOK, in.getIntOr("look", 0));
        entityData.set(CAPTAIN, in.getBooleanOr("captain", false));
        entityData.set(STANDING, in.getBooleanOr("standing", false));
    }
}

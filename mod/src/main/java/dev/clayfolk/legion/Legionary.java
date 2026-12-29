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
 * They go for players and for clay people who walk about, and on a march they take the people of towns. Rain is
 * nothing to them, and fire only makes them hot: see {@link dev.clayfolk.under.Crazing}.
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
    /** The fort or tower they are of, as {@link Fort#key}, or 0 for one who is nobody's. */
    private long fort;
    /** For one on a march: the town they were sent to, where its fire is, and where they go when they have someone. */
    private int city = -1;
    private BlockPos toward, away;
    /** The game time at which a march gives up and goes back. */
    private long until;
    /** Whom they lead away. */
    private java.util.UUID leads;
    /** Where one of a kiln party walks. */
    private BlockPos goes;
    /** One who stands in the wall of the King's hall sleeps deeper: nobody coming near wakes them, only his call. */
    private boolean deep;
    /** Where the King's fire is out. There the Legion stands where it is, for good. Whoever keeps how the world ended says so. */
    public static java.util.function.Predicate<ServerLevel> out = level -> false;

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
        return make(level, at, facing, fort, post, POST, captain, standing);
    }

    public static Legionary make(ServerLevel level, Vec3 at, float facing, long fort, BlockPos post, int far, boolean captain, boolean standing) {
        Legionary l = LegionContent.LEGIONARY.create(level, EntitySpawnReason.EVENT);
        if (l == null) return null;
        l.snapTo(at.x, at.y, at.z, facing, 0);
        l.setYHeadRot(facing);
        l.setYBodyRot(facing);
        l.fort = fort;
        l.entityData.set(LOOK, level.getRandom().nextInt(1 << 16));
        l.entityData.set(STANDING, standing);
        if (post != null) l.setHomeTo(post, far);
        if (captain) l.promote();
        l.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(captain ? Items.IRON_AXE : Items.STONE_SWORD));
        l.setDropChance(EquipmentSlot.MAINHAND, 0);
        l.setPersistenceRequired();
        return level.addFreshEntity(l) ? l : null;
    }

    /** As big as the clay people of the land above. */
    public static final double SMALL = 0.27;

    /**
     * One of a kiln party in the land above: as small as the clay people there, and no stronger than their size.
     * Whoever made it says where it goes with {@link #lead}, and takes it away again.
     */
    public static Legionary small(ServerLevel level, Vec3 at, float facing) {
        Legionary l = loose(level);
        if (l == null) return null;
        l.snapTo(at.x, at.y, at.z, facing, 0);
        l.setYHeadRot(facing);
        l.setYBodyRot(facing);
        l.getAttribute(Attributes.SCALE).setBaseValue(SMALL);
        l.getAttribute(Attributes.MAX_HEALTH).setBaseValue(8);
        l.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(2);
        l.getAttribute(Attributes.ARMOR).setBaseValue(4);
        l.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.2);
        l.getAttribute(Attributes.FOLLOW_RANGE).setBaseValue(10);
        l.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0);
        l.setHealth(l.getMaxHealth());
        l.xpReward = 2;
        l.setPersistenceRequired();
        return level.addFreshEntity(l) ? l : null;
    }

    /** Where to walk when there is nobody to fight, or null for wherever they like. Not kept: whoever leads says it again. */
    public void lead(BlockPos to) {
        goes = to == null ? null : to.immutable();
    }

    /** One who belongs to no fort and is not in the world yet: what the Bottle Kiln spits. Left alone, they go as other monsters go. */
    public static Legionary loose(ServerLevel level) {
        Legionary l = LegionContent.LEGIONARY.create(level, EntitySpawnReason.EVENT);
        if (l == null) return null;
        l.entityData.set(LOOK, level.getRandom().nextInt(1 << 16));
        l.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        l.setDropChance(EquipmentSlot.MAINHAND, 0);
        return l;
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
        goalSelector.addGoal(3, new March());
        goalSelector.addGoal(3, new Led());
        goalSelector.addGoal(4, new MoveTowardsRestrictionGoal(this, 1));
        goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.8));
        goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 8));
        goalSelector.addGoal(9, new RandomLookAroundGoal(this));
        targetSelector.addGoal(1, new HurtByTargetGoal(this, Legionary.class).setAlertOthers());
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
        targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, Dweller.class, false, (LivingEntity e, ServerLevel l) -> taking()));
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

    /** Sends this one on a march: to a town's fire, to take one of its people, and back to where they came from. */
    public void march(int city, BlockPos toward, BlockPos away, long until) {
        this.city = city;
        this.toward = toward;
        this.away = away;
        this.until = until;
    }

    /** The town they march on, or -1. */
    public int city() {
        return city;
    }

    public boolean leading() {
        return leads != null;
    }

    /** Whether they are after someone to take. */
    private boolean taking() {
        return city >= 0 && leads == null && level().getGameTime() < until;
    }

    /** One on a march does not strike the people of a town. They take one, and lead them off. */
    @Override
    public boolean doHurtTarget(ServerLevel level, net.minecraft.world.entity.Entity target) {
        if (!(target instanceof Dweller d)) return super.doHurtTarget(level, target);
        if (taking()) {
            Captive c = Captive.make(level, d.position(), fort, d.getFaction());
            if (c != null) {
                c.lead(getUUID(), city);
                leads = c.getUUID();
                d.discard();
                dev.clayfolk.Clayfolk.towns().taken(city);
                level.playSound(null, blockPosition(), SoundEvents.DECORATED_POT_INSERT_FAIL, getSoundSource(), 1, 0.5f);
            }
        }
        setTarget(null);
        return true;
    }

    /** Off the map with whoever they lead. Nobody sees it. */
    private void gone(ServerLevel level) {
        if (leads != null && level.getEntity(leads) instanceof Captive c) c.discard();
        discard();
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (leads != null && level() instanceof ServerLevel level && level.getEntity(leads) instanceof Captive c) Towers.rescued(level, c, city, toward, source);
        leads = null;
    }

    /** Walks to the town, and away again with someone or when it has taken too long. */
    /** Walking where the one who leads a kiln party said. */
    private final class Led extends net.minecraft.world.entity.ai.goal.Goal {
        Led() {
            setFlags(java.util.EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            return goes != null && (getTarget() == null || !getTarget().isAlive());
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void tick() {
            if ((tickCount + getId()) % 10 != 0) return;
            double far = Math.sqrt(goes.distToCenterSqr(getX(), goes.getY() + 0.5, getZ()));
            if (far < 1.5) getNavigation().stop();
            else if (getNavigation().isDone() || tickCount % 40 == 0) getNavigation().moveTo(goes.getX() + 0.5, goes.getY(), goes.getZ() + 0.5, far > 12 ? 1.3 : 1);
        }
    }

    private final class March extends net.minecraft.world.entity.ai.goal.Goal {
        March() {
            setFlags(java.util.EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            return city >= 0 && toward != null && (getTarget() == null || !getTarget().isAlive());
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void tick() {
            if (!(level() instanceof ServerLevel level) || (tickCount + getId()) % 10 != 0) return;
            boolean back = leads != null || level.getGameTime() >= until;
            BlockPos to = back ? away : toward;
            double far = Math.sqrt(to.distToCenterSqr(getX(), to.getY() + 0.5, getZ()));
            if (back) {
                // Out of the town, or long overdue with nobody looking.
                boolean unseen = level.getNearestPlayer(Legionary.this, 24) == null;
                if (far < 4 || unseen && level.getGameTime() >= until + Towers.MARCH_LASTS) {
                    gone(level);
                    return;
                }
            } else if (far < 6) {
                return;
            }
            if (getNavigation().isDone() || tickCount % 40 == 0) getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, back ? 0.9 : 1);
        }
    }

    /** Lets this one stand until {@link #rouse} is called, whoever comes near. */
    public void sleepDeep() {
        deep = true;
        entityData.set(STANDING, true);
    }

    public boolean deep() {
        return deep;
    }

    /** The King calls: this one steps out of the wall, and no other with it. */
    public void rouse() {
        if (level() instanceof ServerLevel level && out.test(level)) return;
        deep = false;
        if (!standing()) return;
        entityData.set(STANDING, false);
        level().playSound(null, blockPosition(), SoundEvents.DECORATED_POT_INSERT_FAIL, getSoundSource(), 1, 0.6f);
    }

    /** Wakes this one and all who stand near. */
    public void wake() {
        if (!standing() || deep || level() instanceof ServerLevel here && out.test(here)) return;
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
        if (!standing() && level() instanceof ServerLevel level && (tickCount + getId()) % 20 == 0 && out.test(level)) {
            // The fire is out of them. They stand as they are.
            entityData.set(STANDING, true);
            setTarget(null);
            getNavigation().stop();
        }
        if (standing() && !deep && level() instanceof ServerLevel level && (tickCount + getId()) % 10 == 0) {
            Player near = level.getNearestPlayer(getX(), getY(), getZ(), WAKES_AT, e -> e instanceof Player p && !p.isCreative() && !p.isSpectator());
            if (near != null) wake();
        }
    }

    /** They keep the rule of the baked: fire does them no harm but makes them hot, and water on a hot one cracks it for a while. */
    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        dev.clayfolk.under.Crazing.tick(this);
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
        float harm = dev.clayfolk.under.Crazing.harm(this, source, damage);
        boolean hurt = harm > 0 && super.hurtServer(level, source, harm);
        // A blow wakes even one who sleeps deep.
        if (hurt && deep) rouse();
        else if (hurt) wake();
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
        if (deep) out.putBoolean("deep", true);
        if (city >= 0) {
            out.putInt("city", city);
            out.putLong("until", until);
            out.storeNullable("toward", BlockPos.CODEC, toward);
            out.storeNullable("away", BlockPos.CODEC, away);
            out.storeNullable("leads", net.minecraft.core.UUIDUtil.CODEC, leads);
        }
    }

    @Override
    protected void readAdditionalSaveData(ValueInput in) {
        super.readAdditionalSaveData(in);
        fort = in.getLongOr("fort", 0);
        entityData.set(LOOK, in.getIntOr("look", 0));
        entityData.set(CAPTAIN, in.getBooleanOr("captain", false));
        entityData.set(STANDING, in.getBooleanOr("standing", false));
        deep = in.getBooleanOr("deep", false);
        city = in.getIntOr("city", -1);
        until = in.getLongOr("until", 0);
        toward = in.read("toward", BlockPos.CODEC).orElse(null);
        away = in.read("away", BlockPos.CODEC).orElse(null);
        leads = in.read("leads", net.minecraft.core.UUIDUtil.CODEC).orElse(null);
    }
}

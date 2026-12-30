package dev.clayfolk.under.boss;

import dev.clayfolk.folk.SoldierMob;
import dev.clayfolk.under.Clays;
import dev.clayfolk.under.Crazing;
import dev.clayfolk.under.Glazed;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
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
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Empress of Kaolin: a duellist of white porcelain, quick, with a blade. She was never baked by the King, so heat
 * and water do nothing to her that they do to his own.
 *
 * <p>The rule of the fight: only a blow to the right one counts. When she has somebody to fight she steps apart: she and
 * her likenesses stand in a ring about them, and nobody saw which of them she is. A likeness is her in a mirror. It holds
 * the blade in its left hand and wears the plate on its right shoulder, where she holds the blade in her right. It
 * breaks at one blow, and its own blows do {@link #LIKENESS_HARM}. A blow to her counts. {@link #STANDS} ticks after it
 * she steps apart again, with all her likenesses new, and so she does if nobody finds her for a while. She turns aside
 * what is shot or thrown at her. A likeness breaks from it, so an arrow tells which is which.
 *
 * <p>She is fought in {@link #BOUTS} bouts. When her health is gone in the first and in the second she kneels, and for
 * {@link #KNEELS} ticks nothing harms her. Then she rises whole and harder: one more likeness, quicker on her feet,
 * quicker to step apart, a harder blow. One bar shows her health and says which bout it is.
 *
 * <p>What the end of the last bout is, somebody else says, with {@link #courtHarmed} and {@link #yields(BiConsumer)}.
 * If her court was not harmed and somebody has said what follows, she does not die: she kneels for good, nothing
 * harms her again, and what follows is called once, with the player who struck her last. Otherwise she dies and
 * leaves the white cone.
 *
 * <p>She does not leave her home, if she was given one with {@link #setHomeTo}: she fights nobody outside it and
 * never steps out of it. When a blow throws her out of it she walks straight back. Left with nobody to fight for {@link #RESTS} ticks she is whole again, and the next duel
 * starts at the first bout.
 */
public final class Empress extends PathfinderMob implements Glazed.Unshaken, Crazing.Spared {
    public static final int BOUTS = 3;
    /** Ticks she kneels between two bouts. */
    public static final int KNEELS = 60;
    /** Ticks from the first blow that counted until she steps apart again. */
    public static final int STANDS = 40;
    /** Ticks with nobody to fight until she is whole again and the duel is over. */
    public static final int RESTS = 600;
    /** She takes up a duel with whoever she sees within this many blocks, and lets go of whoever is further off than the other. */
    public static final double SEES = 16, LETS_GO = 40;
    /** How far from her foe she and her likenesses stand when she steps apart. */
    public static final double RING = 4.5;
    /** What a likeness's blow does. */
    public static final float LIKENESS_HARM = 2;
    /** For each bout: how many likenesses, the ticks until she steps apart unfound, how much quicker she is, and how much harder her blow. */
    private static final int[] LIKENESSES = {2, 3, 4}, STEPS_APART = {300, 240, 180};
    private static final double[] QUICKER = {0, 0.12, 0.25}, HARDER = {0, 1, 2};
    private static final Identifier BOUT_SPEED = Identifier.fromNamespaceAndPath("clayfolk", "empress_bout_speed"), BOUT_BLOW = Identifier.fromNamespaceAndPath("clayfolk", "empress_bout_blow");
    private static final EntityDataAccessor<Boolean> KNEELING = SynchedEntityData.defineId(Empress.class, EntityDataSerializers.BOOLEAN);

    private static @Nullable BiConsumer<Empress, ServerPlayer> then;

    /** Whether anybody of her court was harmed in this duel. Whoever makes her court sets it. It is saved with her. */
    public boolean courtHarmed;

    private final ServerBossEvent bar = new ServerBossEvent(Mth.createInsecureUUID(random), getDisplayName(), BossEvent.BossBarColor.WHITE, BossEvent.BossBarOverlay.PROGRESS);
    private final List<Likeness> likenesses = new ArrayList<>();
    private int bout = 1;
    /** Ticks she still kneels, until she steps apart for a blow that counted, until she steps apart unfound, and that she has had nobody to fight. */
    private int kneelsFor, standsFor, stepsIn, rested;
    private boolean yielded, told;
    /** True from a blow that is to kill her whatever the bout, as the game's own way to remove something is. */
    private boolean mortal;
    private @Nullable UUID lastStruck;
    /** Whom she fought when she knelt: she turns to them again when she rises. Not kept in saves. */
    private @Nullable LivingEntity duels;
    /** How far down she is, for whoever draws her: 0 standing, 1 kneeling. Only the player's own game keeps these. */
    private float down, downBefore;

    public Empress(EntityType<? extends Empress> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        xpReward = 50;
        named();
    }

    /**
     * Says what follows when she yields: it is called once, on the server, with her and the player who struck her
     * last. With null she never yields, and dies at the end of the last bout.
     */
    public static void yields(@Nullable BiConsumer<Empress, ServerPlayer> then) {
        Empress.then = then;
    }

    /** What was last said with {@link #yields(BiConsumer)}. */
    public static @Nullable BiConsumer<Empress, ServerPlayer> yields() {
        return then;
    }

    public static AttributeSupplier.Builder attributes() {
        return PathfinderMob.createMobAttributes().add(Attributes.MAX_HEALTH, 60).add(Attributes.MOVEMENT_SPEED, 0.3).add(Attributes.ATTACK_DAMAGE, 6).add(Attributes.ARMOR, 8)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.4).add(Attributes.FOLLOW_RANGE, 32).add(Attributes.STEP_HEIGHT, 1.1);
    }

    static AttributeSupplier.Builder likenessAttributes() {
        return PathfinderMob.createMobAttributes().add(Attributes.MAX_HEALTH, 1).add(Attributes.MOVEMENT_SPEED, 0.3).add(Attributes.ATTACK_DAMAGE, LIKENESS_HARM)
                .add(Attributes.FOLLOW_RANGE, 32).add(Attributes.STEP_HEIGHT, 1.1);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder data) {
        super.defineSynchedData(data);
        data.define(KNEELING, false);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new Lunge(this));
        goalSelector.addGoal(2, new MeleeAttackGoal(this, 1, true));
        goalSelector.addGoal(4, new Homeward(this, 0.9));
        goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.6));
        goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 12));
    }

    /**
     * Whom she fights: players and their companions that walk about, inside her home. She picks her foe herself, and
     * lets go of one who leaves: the game's own way to pick one holds on to whoever it picked.
     */
    private boolean foe(LivingEntity who) {
        if (!(who instanceof Player) && !(who instanceof SoldierMob s && s.role == SoldierMob.Role.COMPANION)) return false;
        return who.isAlive() && canAttack(who) && isWithinHome(who.blockPosition()) && distanceToSqr(who) < LETS_GO * LETS_GO;
    }

    /** The nearest she can see within {@link #SEES} blocks. */
    private @Nullable LivingEntity seek(ServerLevel level) {
        LivingEntity best = null;
        for (LivingEntity near : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(SEES, SEES / 2, SEES), this::foe)) {
            if ((best == null || distanceToSqr(near) < distanceToSqr(best)) && hasLineOfSight(near)) best = near;
        }
        return best;
    }

    /** Which bout it is: 1 to {@link #BOUTS}. */
    public int bout() {
        return bout;
    }

    /** Whether she kneels now: between two bouts, or for good. */
    public boolean kneels() {
        return entityData.get(KNEELING);
    }

    /** Whether she has yielded. She kneels for good then, and nothing harms her. */
    public boolean yielded() {
        return yielded;
    }

    /** Her likenesses that stand. */
    public List<Likeness> likenesses() {
        likenesses.removeIf(l -> !l.isAlive());
        return List.copyOf(likenesses);
    }

    /** How far down she is, from 0 standing to 1 kneeling, for whoever draws her. */
    public float down(float partial) {
        return Mth.lerp(partial, downBefore, down);
    }

    @Override
    protected boolean isImmobile() {
        return kneels() || super.isImmobile();
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level)) {
            downBefore = down;
            down = Math.clamp(down + (kneels() ? 0.1f : -0.1f), 0f, 1f);
            return;
        }
        if (!isAlive()) return;
        if (yielded) {
            if (!told && tickCount % 20 == 0) tell(level);
            return;
        }
        if (kneelsFor > 0) {
            if (--kneelsFor == 0) rise();
            return;
        }
        LivingEntity foe = getTarget();
        if (foe != null && !foe(foe)) {
            setTarget(null);
            foe = null;
        }
        if (foe == null && (tickCount + getId()) % 10 == 0) {
            foe = seek(level);
            if (foe != null) setTarget(foe);
        }
        if (foe == null) {
            // A duel that was left is over: she is whole, and the next starts at the first bout.
            if ((bout > 1 || getHealth() < getMaxHealth() || !likenesses.isEmpty()) && ++rested >= RESTS) rest();
        } else {
            rested = 0;
            if (standsFor > 0) {
                if (--standsFor == 0) stepApart(level, foe);
            } else if (--stepsIn <= 0) {
                stepApart(level, foe);
            }
        }
        if (tickCount % 10 == 0) bar.setProgress(getHealth() / getMaxHealth());
    }

    /** She and her likenesses, all new, stand in a ring about her foe, and nobody saw which place she took. */
    public void stepApart(ServerLevel level, LivingEntity foe) {
        shatterAll(level);
        int n = LIKENESSES[bout - 1] + 1;
        double turn = random.nextDouble() * Mth.TWO_PI;
        int mine = random.nextInt(n);
        puff(level, position());
        for (int i = 0; i < n; i++) {
            Vec3 spot = spot(level, foe, turn + Mth.TWO_PI * i / n);
            float faces = (float) (Mth.atan2(foe.getZ() - spot.z, foe.getX() - spot.x) * Mth.RAD_TO_DEG) - 90;
            if (i == mine) {
                // She stands as still as her likenesses. A step she was in the middle of would show which she is, and could carry her out of her home.
                getNavigation().stop();
                setDeltaMovement(Vec3.ZERO);
                teleportTo(spot.x, spot.y, spot.z);
                setYRot(faces);
                setYHeadRot(faces);
                setYBodyRot(faces);
            } else {
                Likeness one = Bosses.LIKENESS.create(level, EntitySpawnReason.MOB_SUMMONED);
                if (one == null) continue;
                one.of = this;
                one.snapTo(spot.x, spot.y, spot.z, faces, 0);
                one.setYHeadRot(faces);
                one.setYBodyRot(faces);
                if (hasCustomName()) one.setCustomName(getCustomName());
                if (hasHome()) one.setHomeTo(getHomePosition(), getHomeRadius());
                quicken(one);
                one.setTarget(foe);
                if (level.addFreshEntity(one)) likenesses.add(one);
            }
            puff(level, spot);
        }
        level.playSound(null, getX(), getY(), getZ(), SoundEvents.ILLUSIONER_MIRROR_MOVE, getSoundSource(), 1.5f, 1.2f);
        standsFor = 0;
        stepsIn = STEPS_APART[bout - 1];
    }

    /** A place to stand on the ring about her foe: on the ground, with room, inside her home. Nearer in if there is none, and where the foe stands at the worst. */
    private Vec3 spot(ServerLevel level, LivingEntity foe, double turn) {
        for (double far = RING; far >= 1; far -= 1.5) {
            double x = foe.getX() + Math.cos(turn) * far, z = foe.getZ() + Math.sin(turn) * far;
            for (int dy = 2; dy >= -3; dy--) {
                BlockPos at = BlockPos.containing(x, foe.getY() + dy, z);
                if (!isWithinHome(at) || level.getBlockState(at.below()).getCollisionShape(level, at.below()).isEmpty()) continue;
                Vec3 spot = new Vec3(x, at.getY(), z);
                if (level.noCollision(getType().getSpawnAABB(spot.x, spot.y, spot.z)) && level.getFluidState(at).isEmpty()) return spot;
            }
        }
        return isWithinHome(foe.blockPosition()) ? foe.position() : position();
    }

    private void puff(ServerLevel level, Vec3 at) {
        level.sendParticles(ParticleTypes.POOF, at.x, at.y + 1, at.z, 12, 0.25, 0.7, 0.25, 0.02);
        level.sendParticles(ParticleTypes.END_ROD, at.x, at.y + 1, at.z, 6, 0.25, 0.7, 0.25, 0.02);
    }

    private void shatterAll(ServerLevel level) {
        for (Likeness l : List.copyOf(likenesses)) l.shatter(level);
        likenesses.clear();
    }

    /** As quick and as hard as this bout makes her. A likeness is as quick as she is. */
    private void quicken(Mob who) {
        AttributeInstance speed = who.getAttribute(Attributes.MOVEMENT_SPEED);
        speed.removeModifier(BOUT_SPEED);
        if (QUICKER[bout - 1] > 0) speed.addTransientModifier(new AttributeModifier(BOUT_SPEED, QUICKER[bout - 1], AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        if (who != this) return;
        AttributeInstance blow = getAttribute(Attributes.ATTACK_DAMAGE);
        blow.removeModifier(BOUT_BLOW);
        if (HARDER[bout - 1] > 0) blow.addTransientModifier(new AttributeModifier(BOUT_BLOW, HARDER[bout - 1], AttributeModifier.Operation.ADD_VALUE));
    }

    private void named() {
        bar.setName(Component.translatable("entity.clayfolk.empress.bout_" + bout, getDisplayName()));
    }

    private void kneel(ServerLevel level, boolean forGood) {
        entityData.set(KNEELING, true);
        kneelsFor = forGood ? 0 : KNEELS;
        yielded = forGood;
        standsFor = 0;
        shatterAll(level);
        duels = forGood ? null : getTarget();
        setTarget(null);
        setLastHurtByMob(null);
        getNavigation().stop();
        setDeltaMovement(Vec3.ZERO);
        clearFire();
        playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 2, 0.6f);
        level.sendParticles(ParticleTypes.END_ROD, getX(), getY() + 1, getZ(), 20, 0.4, 0.8, 0.4, 0.03);
        if (forGood) {
            bar.setProgress(0);
            bar.setVisible(false);
            tell(level);
        }
    }

    /** She rises whole, for the next bout. */
    private void rise() {
        bout = Math.min(BOUTS, bout + 1);
        entityData.set(KNEELING, false);
        super.setHealth(getMaxHealth());
        quicken(this);
        named();
        bar.setProgress(1);
        stepsIn = 0;
        if (duels != null && duels.isAlive() && foe(duels)) setTarget(duels);
        duels = null;
        playSound(SoundEvents.ILLUSIONER_PREPARE_MIRROR, 2, 1);
    }

    private void rest() {
        if (level() instanceof ServerLevel level) shatterAll(level);
        bout = 1;
        rested = 0;
        stepsIn = 0;
        standsFor = 0;
        super.setHealth(getMaxHealth());
        quicken(this);
        named();
        bar.setProgress(1);
    }

    /** Calls what follows her yielding, once, as soon as there is a player to call it with. */
    private void tell(ServerLevel level) {
        if (told || then == null) return;
        Player with = lastStruck == null ? null : level.getPlayerByUUID(lastStruck);
        if (!(with instanceof ServerPlayer) || !with.isAlive()) with = level.getNearestPlayer(getX(), getY(), getZ(), 32, p -> !p.isSpectator());
        if (!(with instanceof ServerPlayer player)) return;
        told = true;
        then.accept(this, player);
    }

    /**
     * Where her health would be gone, the bout ends instead: she kneels, and at the end of the last bout she yields,
     * if she may. The game asks this for every harm, whatever armour took off it, so this is the one place that sees
     * exactly when her health is gone.
     */
    @Override
    public void setHealth(float health) {
        if (health <= 0 && !mortal && !yielded && getHealth() > 0 && level() instanceof ServerLevel level) {
            boolean last = bout >= BOUTS;
            if (!last || !courtHarmed && then != null) {
                super.setHealth(1);
                kneel(level, last);
                return;
            }
        }
        super.setHealth(health);
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            mortal = true;
            return super.hurtServer(level, source, damage);
        }
        if (yielded || kneels()) return false;
        // Only a blow counts: fire, a fall, a blast that nobody set off are nothing to her.
        if (!(source.getEntity() instanceof LivingEntity by) || by == this || by instanceof Likeness || by instanceof Empress) return false;
        if (foe(by) && (getTarget() == null || !getTarget().isAlive())) setTarget(by);
        if (source.is(DamageTypeTags.IS_PROJECTILE) || source.is(DamageTypeTags.IS_EXPLOSION)) {
            // She turns it aside.
            playSound(SoundEvents.TRIDENT_HIT, 1, 1.6f);
            swingForAttack(net.minecraft.world.InteractionHand.MAIN_HAND);
            return false;
        }
        boolean hit = super.hurtServer(level, source, damage);
        if (hit) {
            if (by instanceof ServerPlayer p) lastStruck = p.getUUID();
            if (isAlive() && !kneels() && standsFor <= 0) standsFor = STANDS;
        }
        return hit;
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        bar.setProgress(0);
        if (level() instanceof ServerLevel level) shatterAll(level);
    }

    @Override
    public void remove(RemovalReason reason) {
        if (level() instanceof ServerLevel level) shatterAll(level);
        super.remove(reason);
    }

    @Override
    public void setCustomName(@Nullable Component name) {
        super.setCustomName(name);
        named();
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
    public boolean isPushable() {
        return !kneels();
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
        output.putInt("bout", bout);
        output.putInt("kneels_for", kneelsFor);
        output.putBoolean("yielded", yielded);
        output.putBoolean("told", told);
        output.putBoolean("court_harmed", courtHarmed);
        output.storeNullable("last_struck", UUIDUtil.CODEC, lastStruck);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        bout = Math.clamp(input.getIntOr("bout", 1), 1, BOUTS);
        kneelsFor = input.getIntOr("kneels_for", 0);
        yielded = input.getBooleanOr("yielded", false);
        told = input.getBooleanOr("told", false);
        courtHarmed = input.getBooleanOr("court_harmed", false);
        lastStruck = input.read("last_struck", UUIDUtil.CODEC).orElse(null);
        entityData.set(KNEELING, yielded || kneelsFor > 0);
        quicken(this);
        named();
        bar.setVisible(!yielded);
    }

    @Override
    protected @Nullable SoundEvent getAmbientSound() {
        return null;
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
        playSound(SoundEvents.DECORATED_POT_INSERT, 0.15f, 1.5f);
    }

    /**
     * Back into her home, when a blow or a push has put her out of it: straight to the middle, until she is a block
     * inside the edge. The game's own way home looks for a place by chance, and a small home it all but never finds.
     * Her likenesses do it too.
     */
    private static final class Homeward extends Goal {
        private final PathfinderMob mob;
        private final double speed;
        private int waits;

        Homeward(PathfinderMob mob, double speed) {
            this.mob = mob;
            this.speed = speed;
            setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            if (waits > 0) {
                waits--;
                return false;
            }
            return mob.hasHome() && !mob.isWithinHome();
        }

        @Override
        public boolean canContinueToUse() {
            if (mob.getNavigation().isDone()) return false;
            double inside = Math.max(1, mob.getHomeRadius() - 1);
            return mob.getHomePosition().distSqr(mob.blockPosition()) >= inside * inside;
        }

        @Override
        public void start() {
            BlockPos home = mob.getHomePosition();
            mob.getNavigation().moveTo(home.getX() + 0.5, home.getY(), home.getZ() + 0.5, speed);
            // Where there is no way home, she does not look for one every tick.
            waits = reducedTickDelay(20);
        }
    }

    /** A long step at her foe from a few blocks off, as a fencer's. Her likenesses do it too. */
    private static final class Lunge extends Goal {
        private final PathfinderMob mob;
        private int waits;

        Lunge(PathfinderMob mob) {
            this.mob = mob;
            setFlags(EnumSet.of(Flag.JUMP, Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            if (waits > 0) {
                waits--;
                return false;
            }
            LivingEntity foe = mob.getTarget();
            // Never at somebody who has stepped out of her home: the step would carry her out after them.
            if (foe == null || !mob.onGround() || !mob.isWithinHome(foe.blockPosition())) return false;
            double far = mob.distanceToSqr(foe);
            return far >= 9 && far <= 36 && mob.hasLineOfSight(foe) && mob.getRandom().nextInt(reducedTickDelay(8)) == 0;
        }

        @Override
        public boolean canContinueToUse() {
            return !mob.onGround();
        }

        @Override
        public void start() {
            LivingEntity foe = mob.getTarget();
            if (foe == null) return;
            Vec3 to = new Vec3(foe.getX() - mob.getX(), 0, foe.getZ() - mob.getZ());
            // As hard as carries her to where her foe stands and no further: a step from six blocks off is the longest.
            if (to.lengthSqr() > 1.0E-7) to = to.normalize().scale(Math.clamp(to.length() * 0.155, 0.4, 0.85));
            mob.setDeltaMovement(to.x, 0.22, to.z);
            mob.swingForAttack(net.minecraft.world.InteractionHand.MAIN_HAND);
            mob.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 0.7f, 1.5f);
            waits = reducedTickDelay(50);
        }
    }

    /**
     * One of her likenesses: her in a mirror. It fights as she does, its blows do little, and one blow breaks it.
     * It is not kept in saves, and breaks when she falls, kneels or is gone.
     */
    public static final class Likeness extends PathfinderMob implements Glazed.Unshaken, Crazing.Spared {
        @Nullable Empress of;

        public Likeness(EntityType<? extends Likeness> type, Level level) {
            super(type, level);
            xpReward = 0;
        }

        /** Whose likeness it is. */
        public @Nullable Empress of() {
            return of;
        }

        @Override
        protected void registerGoals() {
            goalSelector.addGoal(0, new FloatGoal(this));
            goalSelector.addGoal(1, new Lunge(this));
            goalSelector.addGoal(2, new MeleeAttackGoal(this, 1, true));
            goalSelector.addGoal(4, new Homeward(this, 0.9));
            goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 12));
        }

        @Override
        public void tick() {
            super.tick();
            if (!(level() instanceof ServerLevel level) || !isAlive()) return;
            // A likeness of nobody is nothing.
            if (of == null || of.isRemoved() || !of.isAlive() || of.kneels()) {
                shatter(level);
                return;
            }
            if ((tickCount + getId()) % 10 == 0 && getTarget() != of.getTarget()) setTarget(of.getTarget());
        }

        void shatter(ServerLevel level) {
            if (isRemoved()) return;
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Clays.KAOLIN.baked.defaultBlockState()), getX(), getY() + 1, getZ(), 30, 0.25, 0.7, 0.25, 0.1);
            level.playSound(null, getX(), getY(), getZ(), SoundEvents.DECORATED_POT_SHATTER.value(), getSoundSource(), 1, 1.4f);
            discard();
        }

        /** One blow from anybody breaks it. What is no blow, fire or a fall, does nothing. */
        @Override
        public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
            if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return super.hurtServer(level, source, damage);
            Entity by = source.getEntity() != null ? source.getEntity() : source.getDirectEntity();
            if (by == null || by == this || by instanceof Likeness || by instanceof Empress) return false;
            shatter(level);
            return true;
        }

        @Override
        public boolean fireImmune() {
            return true;
        }

        @Override
        public boolean removeWhenFarAway(double distance) {
            return false;
        }

        @Override
        public void checkDespawn() {}

        @Override
        protected @Nullable SoundEvent getAmbientSound() {
            return null;
        }

        @Override
        protected void playStepSound(BlockPos pos, BlockState state) {
            playSound(SoundEvents.DECORATED_POT_INSERT, 0.15f, 1.5f);
        }
    }
}

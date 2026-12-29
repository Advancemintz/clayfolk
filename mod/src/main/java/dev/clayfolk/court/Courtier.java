package dev.clayfolk.court;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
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
import net.minecraft.world.entity.ai.goal.MoveTowardsRestrictionGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/**
 * One of the Kaolin Court: a noble of white porcelain, thin and tall. They do not fight, and they break easily.
 * They talk of what is perfect. Whoever kills one has harmed the Court, and the Empress will not yield to them.
 */
public final class Courtier extends PathfinderMob {
    private static final EntityDataAccessor<Integer> LOOK = SynchedEntityData.defineId(Courtier.class, EntityDataSerializers.INT);
    /** The things they say, one after the other. */
    public static final int SAYINGS = 5;
    private int said;

    public Courtier(EntityType<? extends Courtier> type, Level level) {
        super(type, level);
    }

    public static AttributeSupplier.Builder attributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 12).add(Attributes.MOVEMENT_SPEED, 0.26).add(Attributes.ARMOR, 4).add(Attributes.STEP_HEIGHT, 1.1);
    }

    public static Courtier make(ServerLevel level, Vec3 at, BlockPos home, int far) {
        Courtier c = CourtContent.COURTIER.create(level, EntitySpawnReason.EVENT);
        if (c == null) return null;
        c.snapTo(at.x, at.y, at.z, level.getRandom().nextFloat() * 360, 0);
        c.entityData.set(LOOK, level.getRandom().nextInt(1 << 16));
        c.said = level.getRandom().nextInt(SAYINGS);
        c.setHomeTo(home, far);
        c.setPersistenceRequired();
        return level.addFreshEntity(c) ? c : null;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder data) {
        super.defineSynchedData(data);
        data.define(LOOK, 0);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new PanicGoal(this, 1.5));
        goalSelector.addGoal(4, new MoveTowardsRestrictionGoal(this, 1));
        goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.7));
        goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 8));
        goalSelector.addGoal(9, new RandomLookAroundGoal(this));
    }

    public int look() {
        return entityData.get(LOOK);
    }

    /** What they say depends on how it stands with the Court and its Empress. */
    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (!(player instanceof ServerPlayer p) || !(level() instanceof ServerLevel level)) return InteractionResult.SUCCESS;
        p.sendOverlayMessage(says(level));
        level.playSound(null, blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, getSoundSource(), 0.8f, 1.4f);
        return InteractionResult.SUCCESS;
    }

    Component says(ServerLevel level) {
        CourtSave save = Court.save(level);
        if (save.harmed) return Component.translatable("message.clayfolk.court_harmed");
        if (save.empress == CourtSave.YIELDED) return Component.translatable("message.clayfolk.court_yielded");
        if (save.empress == CourtSave.FELL) return Component.translatable("message.clayfolk.court_fell");
        return Component.translatable("message.clayfolk.court_" + said++ % SAYINGS);
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (level() instanceof ServerLevel level && source.getEntity() instanceof ServerPlayer by) Court.harmed(level, by);
    }

    @Override
    public boolean isSensitiveToWater() {
        return false;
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
        out.putInt("look", look());
        out.putInt("said", said);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput in) {
        super.readAdditionalSaveData(in);
        entityData.set(LOOK, in.getIntOr("look", 0));
        said = in.getIntOr("said", 0);
    }
}

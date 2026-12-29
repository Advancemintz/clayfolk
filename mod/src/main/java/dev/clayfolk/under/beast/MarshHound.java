package dev.clayfolk.under.beast;

import dev.clayfolk.folk.SoldierMob;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LeapAtTargetGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/**
 * The wolf of the land below: wet clay on long legs. A pack hunts potbellies and the companions of players that walk about.
 * When one of the pack has made a kill, all of it have had enough for a while. It leaves players alone until one hits it.
 */
public final class MarshHound extends PathfinderMob implements Beast {
    /** Ticks for which a pack that has made a kill hunts no more: ten minutes. */
    public static final int SATED = 12000;
    /** How far the others of a pack may be to share a kill. */
    private static final double PACK = 20;
    private static final List<Predicate<LivingEntity>> ALSO = new CopyOnWriteArrayList<>();
    public int sated;

    public MarshHound(EntityType<? extends MarshHound> type, Level level) {
        super(type, level);
    }

    public static AttributeSupplier.Builder attributes() {
        return PathfinderMob.createMobAttributes().add(Attributes.MAX_HEALTH, 16).add(Attributes.MOVEMENT_SPEED, 0.3).add(Attributes.ATTACK_DAMAGE, 4).add(Attributes.FOLLOW_RANGE, 24);
    }

    /**
     * Tells every hound of something else it hunts, such as clay people who walk alone. To be called once, when the mod starts.
     * The answer is asked for often, so it has to be quick.
     */
    public static void alsoHunts(Predicate<LivingEntity> prey) {
        ALSO.add(prey);
    }

    /** Whether a hound that is hungry goes for this one. */
    public static boolean hunts(LivingEntity prey) {
        if (prey instanceof Potbelly) return true;
        if (prey instanceof SoldierMob s && s.role == SoldierMob.Role.COMPANION) return true;
        for (Predicate<LivingEntity> also : ALSO) if (also.test(prey)) return true;
        return false;
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(2, new LeapAtTargetGoal(this, 0.4f));
        goalSelector.addGoal(3, new MeleeAttackGoal(this, 1.3, true));
        goalSelector.addGoal(5, new HerdGoal(this, 1, 10, 4));
        goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.8));
        goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 8));
        goalSelector.addGoal(8, new RandomLookAroundGoal(this));
        targetSelector.addGoal(1, new HurtByTargetGoal(this).setAlertOthers());
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, LivingEntity.class, 20, true, false, (prey, level) -> sated <= 0 && hunts(prey)));
    }

    @Override
    public void aiStep() {
        super.aiStep();
        if (sated > 0 && !level().isClientSide()) sated--;
    }

    @Override
    public void setTarget(@Nullable LivingEntity target) {
        if (target != null && target != getTarget() && !isSilent()) playSound(SoundEvents.FOX_AGGRO, 1, 0.7f);
        super.setTarget(target);
    }

    @Override
    public boolean doHurtTarget(ServerLevel level, Entity target) {
        boolean hit = super.doHurtTarget(level, target);
        if (hit) playSound(SoundEvents.FOX_BITE, 1, 0.8f);
        return hit;
    }

    /** One kill feeds the pack. */
    @Override
    public boolean killedEntity(ServerLevel level, LivingEntity killed, DamageSource source) {
        if (hunts(killed)) {
            for (MarshHound h : level.getEntitiesOfClass(MarshHound.class, getBoundingBox().inflate(PACK))) {
                h.sated = SATED;
                h.heal(6);
                if (h.getTarget() != null && hunts(h.getTarget())) h.setTarget(null);
            }
        }
        return super.killedEntity(level, killed, source);
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return !kept();
    }

    @Override
    public void checkDespawn() {
        Beast.vanish(this);
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        output.putInt("sated", sated);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        sated = input.getIntOr("sated", 0);
    }

    @Override
    protected @Nullable SoundEvent getAmbientSound() {
        return SoundEvents.FOX_AMBIENT;
    }

    @Override
    public float getVoicePitch() {
        return 0.6f + random.nextFloat() * 0.15f;
    }

    @Override
    protected @Nullable SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.FOX_HURT;
    }

    @Override
    protected @Nullable SoundEvent getDeathSound() {
        return SoundEvents.FOX_DEATH;
    }

    @Override
    protected void playStepSound(BlockPos pos, BlockState state) {
        playSound(SoundEvents.WOLF_STEP.value(), 0.15f, 1);
    }
}

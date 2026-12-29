package dev.clayfolk.under.beast;

import dev.clayfolk.under.Crazing;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.RangedAttackGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * A potbelly that was baked. The water inside it boils now, and it spits steam from far off: {@link Steam}.
 * It is hot all the time, so water alone cracks it. When the cracks have closed it is hot again.
 */
public final class Steamer extends Baked implements RangedAttackMob {
    /** How far it spits, and the ticks between two puffs. */
    public static final float REACH = 16;
    public static final int EVERY = 50;

    public Steamer(EntityType<? extends Steamer> type, Level level) {
        super(type, level);
    }

    public static AttributeSupplier.Builder attributes() {
        return PathfinderMob.createMobAttributes().add(Attributes.MAX_HEALTH, 16).add(Attributes.MOVEMENT_SPEED, 0.2).add(Attributes.ARMOR, 6).add(Attributes.FOLLOW_RANGE, 28);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(2, new RangedAttackGoal(this, 1, EVERY, REACH));
        goalSelector.addGoal(5, new HerdGoal(this, 1, 9, 4));
        goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.8));
        goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 8));
        goalSelector.addGoal(8, new RandomLookAroundGoal(this));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, LivingEntity.class, 10, true, false, (prey, level) -> prey(this, prey, level)));
    }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        // It boils, whatever is round it.
        if (tickCount % 20 == 0) Crazing.heat(this);
        super.customServerAiStep(level);
        if (tickCount % 30 == 0 && !Crazing.crazed(this)) level.sendParticles(ParticleTypes.CLOUD, getX(), getY() + getBbHeight() + 0.1, getZ(), 1, 0.05, 0.05, 0.05, 0.01);
    }

    @Override
    public void performRangedAttack(LivingEntity target, float power) {
        if (!(level() instanceof ServerLevel level)) return;
        Steam steam = new Steam(level, this);
        double dx = target.getX() - getX(), dy = target.getY(0.5) - steam.getY(), dz = target.getZ() - getZ();
        steam.shoot(dx, dy + Math.sqrt(dx * dx + dz * dz) * 0.04, dz, Steam.SPEED, 4);
        level.addFreshEntity(steam);
        playSound(SoundEvents.BREEZE_SHOOT, 0.8f, 0.6f + random.nextFloat() * 0.2f);
    }

    @Override
    protected @Nullable SoundEvent getAmbientSound() {
        return SoundEvents.ARMADILLO_AMBIENT;
    }

    @Override
    public float getVoicePitch() {
        return 0.5f + random.nextFloat() * 0.1f;
    }
}

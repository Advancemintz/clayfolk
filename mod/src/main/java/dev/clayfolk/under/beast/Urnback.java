package dev.clayfolk.under.beast;

import dev.clayfolk.under.UnderContent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.TemptGoal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.equine.AbstractChestedHorse;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import org.jspecify.annotations.Nullable;

/**
 * A tortoise under a great urn. It is slow, strong and hard to push. It is tamed, saddled, loaded with a chest
 * and ridden as a donkey is, and what tempts and feeds it is clay reed.
 */
public final class Urnback extends AbstractChestedHorse implements Beast {
    public Urnback(EntityType<? extends Urnback> type, Level level) {
        super(type, level);
    }

    public static AttributeSupplier.Builder attributes() {
        return createBaseChestedHorseAttributes().add(Attributes.MAX_HEALTH, 30).add(Attributes.MOVEMENT_SPEED, 0.09).add(Attributes.JUMP_STRENGTH, 0.42)
                .add(Attributes.ARMOR, 6).add(Attributes.KNOCKBACK_RESISTANCE, 0.6);
    }

    /** Every urnback is as strong and as slow as the next. */
    @Override
    protected void randomizeAttributes(RandomSource random) {}

    @Override
    protected void addBehaviourGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new PanicGoal(this, 1.3));
        goalSelector.addGoal(3, new TemptGoal(this, 1.2, this::isFood, false));
    }

    @Override
    protected boolean canPerformRearing() {
        return false;
    }

    @Override
    public boolean isFood(ItemStack stack) {
        return stack.is(UnderContent.REED_ITEM);
    }

    /** Reed heals it, helps a young one grow, makes a wild one trust the hand, and puts a tame one in the mood. */
    @Override
    protected boolean handleEating(Player player, ItemStack stack) {
        if (!isFood(stack)) return false;
        boolean used = false;
        if (getHealth() < getMaxHealth()) {
            heal(4);
            used = true;
        }
        if (isBaby()) {
            level().addParticle(ParticleTypes.HAPPY_VILLAGER, getRandomX(1), getRandomY() + 0.5, getRandomZ(1), 0, 0, 0);
            if (!level().isClientSide()) ageUp(60);
            used = true;
        }
        if (!isTamed() && getTemper() < getMaxTemper()) {
            if (!level().isClientSide()) modifyTemper(10);
            used = true;
        }
        if (!level().isClientSide() && isTamed() && getAge() == 0 && !isInLove()) {
            setInLove(player);
            used = true;
        }
        if (used) {
            if (!isSilent()) playSound(SoundEvents.GENERIC_EAT.value(), 0.8f, 0.7f);
            gameEvent(GameEvent.EAT);
            if (!level().isClientSide()) setPersistenceRequired();
        }
        return used;
    }

    @Override
    public boolean canMate(Animal partner) {
        return partner != this && partner instanceof Urnback other && canParent() && other.canParent();
    }

    @Override
    public @Nullable AgeableMob getBreedOffspring(ServerLevel level, AgeableMob partner) {
        Urnback young = Beasts.URNBACK.create(level, EntitySpawnReason.BREEDING);
        if (young != null) young.setPersistenceRequired();
        return young;
    }

    @Override
    public boolean kept() {
        return isTamed() || Beast.super.kept();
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
    protected @Nullable SoundEvent getAmbientSound() {
        return SoundEvents.TURTLE_AMBIENT_LAND;
    }

    @Override
    protected @Nullable SoundEvent getAngrySound() {
        return SoundEvents.TURTLE_HURT;
    }

    @Override
    protected @Nullable SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.TURTLE_HURT;
    }

    @Override
    protected @Nullable SoundEvent getDeathSound() {
        return SoundEvents.TURTLE_DEATH;
    }

    @Override
    protected @Nullable SoundEvent getEatingSound() {
        return SoundEvents.GENERIC_EAT.value();
    }

    @Override
    protected void playStepSound(BlockPos pos, BlockState state) {
        playSound(SoundEvents.TURTLE_SHAMBLE, 0.3f, 0.7f);
    }

    @Override
    protected void playJumpSound() {
        playSound(SoundEvents.TURTLE_SHAMBLE, 0.5f, 0.5f);
    }
}

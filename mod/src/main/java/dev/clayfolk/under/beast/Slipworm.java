package dev.clayfolk.under.beast;

import dev.clayfolk.under.Clays;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.BreedGoal;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.FollowParentGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.TemptGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/** A worm of wet clay. It eats its way over mud and clay and leaves a ball behind every few minutes. Mud tempts it, and two that are fed have young. */
public final class Slipworm extends Animal implements Beast {
    /** Ticks between two balls: four to eight minutes. */
    public static final int LEAST = 4800, MOST = 9600;
    public int ballIn;

    public Slipworm(EntityType<? extends Slipworm> type, Level level) {
        super(type, level);
        ballIn = LEAST + random.nextInt(MOST - LEAST);
    }

    public static AttributeSupplier.Builder attributes() {
        return Animal.createAnimalAttributes().add(Attributes.MAX_HEALTH, 4).add(Attributes.MOVEMENT_SPEED, 0.13);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new PanicGoal(this, 1.6));
        goalSelector.addGoal(2, new BreedGoal(this, 1));
        goalSelector.addGoal(3, new TemptGoal(this, 1.2, this::isFood, false));
        goalSelector.addGoal(4, new FollowParentGoal(this, 1.1));
        goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, 1));
        goalSelector.addGoal(6, new RandomLookAroundGoal(this));
    }

    /** The ball a worm leaves on this ground: of the clay it is on, or plain. Nothing where there is no clay to eat. */
    public static @Nullable Item leaves(BlockState ground) {
        for (Clays.Clay c : Clays.ALL) if (ground.is(c.raw)) return c.ball;
        return ground.is(Clays.LOOP_DIGS) ? Items.CLAY_BALL : null;
    }

    @Override
    public void aiStep() {
        super.aiStep();
        if (level() instanceof ServerLevel level && isAlive() && !isBaby() && --ballIn <= 0) {
            Item ball = leaves(level.getBlockState(getBlockPosBelowThatAffectsMyMovement()));
            if (ball == null) {
                // It waits until it is on clay again.
                ballIn = 100;
                return;
            }
            playSound(SoundEvents.SLIME_SQUISH_SMALL, 0.6f, 1.4f);
            spawnAtLocation(level, new ItemStack(ball));
            ballIn = LEAST + random.nextInt(MOST - LEAST);
        }
    }

    @Override
    public boolean isFood(ItemStack stack) {
        return stack.is(Items.MUD);
    }

    @Override
    public void setInLove(net.minecraft.world.entity.player.@Nullable Player player) {
        super.setInLove(player);
        setPersistenceRequired();
    }

    @Override
    public @Nullable AgeableMob getBreedOffspring(ServerLevel level, AgeableMob partner) {
        Slipworm young = Beasts.SLIPWORM.create(level, EntitySpawnReason.BREEDING);
        if (young != null) young.setPersistenceRequired();
        return young;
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
        output.putInt("ball_in", ballIn);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        ballIn = input.getIntOr("ball_in", ballIn);
    }

    @Override
    protected @Nullable SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.SLIME_HURT_SMALL;
    }

    @Override
    protected @Nullable SoundEvent getDeathSound() {
        return SoundEvents.SLIME_DEATH_SMALL;
    }

    @Override
    protected void playStepSound(BlockPos pos, BlockState state) {
        playSound(SoundEvents.SLIME_SQUISH_SMALL, 0.05f, 1.6f);
    }
}

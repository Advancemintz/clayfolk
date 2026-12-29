package dev.clayfolk.under.beast;

import dev.clayfolk.under.Clays;
import dev.clayfolk.under.UnderContent;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/**
 * A crab that lives in a broken cup. It is shy: it keeps {@link #SHY} blocks from players, unless there are shards
 * to fetch. Hit, it turns and pinches, once, and then runs again. It cleans up shards. A block of shards that lies on the ground within {@link #SEES} blocks
 * it fetches and grinds, and after {@link #GRINDS} ticks it leaves {@link #GROG} balls of grog for it. On ground of
 * shards it leaves a ball every four to eight minutes without being given anything, and takes nothing out of the ground.
 */
public final class SherdCrab extends PathfinderMob implements Beast {
    private static final EntityDataAccessor<Boolean> GRINDING = SynchedEntityData.defineId(SherdCrab.class, EntityDataSerializers.BOOLEAN);
    public static final int SHY = 7, SEES = 8;
    /** Ticks it takes to grind one block of shards, and how many balls of grog that gives. */
    public static final int GRINDS = 100, GROG = 2;
    /** Ticks between two balls it leaves by itself on shards: four to eight minutes. */
    public static final int LEAST = 4800, MOST = 9600;
    /** Ticks until the block it holds is ground, and until it leaves a ball by itself. */
    public int grindsIn, ballIn;

    public SherdCrab(EntityType<? extends SherdCrab> type, Level level) {
        super(type, level);
        ballIn = LEAST + random.nextInt(MOST - LEAST);
    }

    public static AttributeSupplier.Builder attributes() {
        return PathfinderMob.createMobAttributes().add(Attributes.MAX_HEALTH, 8).add(Attributes.MOVEMENT_SPEED, 0.25).add(Attributes.ARMOR, 8).add(Attributes.ATTACK_DAMAGE, 3);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder data) {
        super.defineSynchedData(data);
        data.define(GRINDING, false);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new MeleeAttackGoal(this, 1.3, true));
        // Shards come before fear: throw it some and it comes for them.
        goalSelector.addGoal(2, new Fetch());
        goalSelector.addGoal(3, new AvoidEntityGoal<>(this, Player.class, SHY, 1.1, 1.5, EntitySelector.NO_CREATIVE_OR_SPECTATOR));
        goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, 0.9));
        goalSelector.addGoal(6, new RandomLookAroundGoal(this));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
    }

    @Override
    public boolean grotto() {
        return true;
    }

    /** Whether it has shards in its claws that it grinds. */
    public boolean grinding() {
        return entityData.get(GRINDING);
    }

    /** Has it grind for this many ticks, as if it had just taken a block of shards. */
    public void grind(int ticks) {
        grindsIn = ticks;
        entityData.set(GRINDING, true);
        getNavigation().stop();
    }

    /** One pinch is enough for it. */
    @Override
    public boolean doHurtTarget(ServerLevel level, Entity target) {
        boolean hit = super.doHurtTarget(level, target);
        if (hit) {
            setTarget(null);
            setLastHurtByMob(null);
        }
        return hit;
    }

    /** Goes to shards that lie about and takes one block of them. */
    private final class Fetch extends Goal {
        private ItemEntity shards;
        private int look;

        Fetch() {
            setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            if (grinding() || --look > 0) return false;
            look = 30;
            List<ItemEntity> near = level().getEntitiesOfClass(ItemEntity.class, getBoundingBox().inflate(SEES, 2, SEES), i -> i.isAlive() && !i.hasPickUpDelay() && i.getItem().is(UnderContent.SHARDS_ITEM));
            shards = null;
            // The nearest that it can walk to. One behind a wall is left where it lies, or the crab would stand at the wall for good.
            near.sort(java.util.Comparator.comparingDouble(SherdCrab.this::distanceToSqr));
            for (ItemEntity i : near) {
                var way = getNavigation().createPath(i, 1);
                if (way != null && way.canReach()) {
                    shards = i;
                    break;
                }
            }
            return shards != null;
        }

        @Override
        public boolean canContinueToUse() {
            return shards != null && shards.isAlive() && !grinding();
        }

        @Override
        public void tick() {
            double far = distanceToSqr(shards);
            if (far > 1.7) {
                // A way can end a little short of them. The last step is taken without one, or the crab would stand there for good.
                if (far < 4) getMoveControl().setWantedPosition(shards.getX(), shards.getY(), shards.getZ(), 1.1);
                else if (getNavigation().isDone()) getNavigation().moveTo(shards, 1.1);
                return;
            }
            ItemStack stack = shards.getItem();
            stack.shrink(1);
            if (stack.isEmpty()) shards.discard();
            else shards.setItem(stack);
            grind(GRINDS);
            shards = null;
        }

        @Override
        public void stop() {
            shards = null;
        }
    }

    @Override
    public void aiStep() {
        super.aiStep();
        if (!(level() instanceof ServerLevel level) || !isAlive()) return;
        if (grinding()) {
            if (grindsIn % 10 == 0) {
                playSound(SoundEvents.GRINDSTONE_USE, 0.3f, 1.6f);
                level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, UnderContent.SHARDS.defaultBlockState()), getX(), getY() + 0.3, getZ(), 4, 0.15, 0.1, 0.15, 0.02);
            }
            if (--grindsIn <= 0) {
                entityData.set(GRINDING, false);
                spawnAtLocation(level, new ItemStack(Clays.GROG.ball, GROG));
            }
        } else if (--ballIn <= 0) {
            // Only where there are shards under it.
            if (level.getBlockState(getBlockPosBelowThatAffectsMyMovement()).is(UnderContent.SHARDS)) {
                spawnAtLocation(level, new ItemStack(Clays.GROG.ball));
                ballIn = LEAST + random.nextInt(MOST - LEAST);
            } else ballIn = 100;
        }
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
        output.putInt("grinds_in", grinding() ? Math.max(1, grindsIn) : 0);
        output.putInt("ball_in", ballIn);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        grindsIn = input.getIntOr("grinds_in", 0);
        ballIn = input.getIntOr("ball_in", ballIn);
        entityData.set(GRINDING, grindsIn > 0);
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
        playSound(SoundEvents.SPIDER_STEP, 0.1f, 1.4f);
    }
}

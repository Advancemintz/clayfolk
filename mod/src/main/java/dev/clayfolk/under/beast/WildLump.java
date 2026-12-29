package dev.clayfolk.under.beast;

import dev.clayfolk.folk.FolkContent;
import dev.clayfolk.under.Heat;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/**
 * Clay that began to rise as someone and never finished. It creeps to whatever is warm and lies there,
 * and it swallows small things that lie about: they come out again when it dies. It does nobody harm.
 * Gold, the thing that mends, may finish it: then it is a waking lump.
 */
public final class WildLump extends PathfinderMob implements Beast {
    private static final EntityDataAccessor<Boolean> WARM = SynchedEntityData.defineId(WildLump.class, EntityDataSerializers.BOOLEAN);
    /** How many kinds of thing it holds at most. */
    public static final int BELLY = 9;
    /** How far it feels warmth, to each side and up and down, and how far it sees something to swallow. */
    public static final int FEELS = 8, FEELS_UP = 3, SEES = 6;
    /** One gold ingot in this many finishes it. */
    public static final int FINISHES = 3;
    public final NonNullList<ItemStack> belly = NonNullList.withSize(BELLY, ItemStack.EMPTY);

    public WildLump(EntityType<? extends WildLump> type, Level level) {
        super(type, level);
    }

    public static AttributeSupplier.Builder attributes() {
        return PathfinderMob.createMobAttributes().add(Attributes.MAX_HEALTH, 12).add(Attributes.MOVEMENT_SPEED, 0.12).add(Attributes.KNOCKBACK_RESISTANCE, 0.4);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder data) {
        super.defineSynchedData(data);
        data.define(WARM, false);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(2, new Swallow());
        goalSelector.addGoal(3, new Warmth());
        goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, 0.8));
        goalSelector.addGoal(6, new RandomLookAroundGoal(this));
    }

    /** Whether it lies by something warm. Then it sits up a little. */
    public boolean warm() {
        return entityData.get(WARM);
    }

    public boolean empty() {
        for (ItemStack s : belly) if (!s.isEmpty()) return false;
        return true;
    }

    /** Takes as much of this as there is room for, and says whether that was any. */
    public boolean swallow(ItemStack stack) {
        int before = stack.getCount();
        for (int i = 0; i < BELLY && !stack.isEmpty(); i++) {
            ItemStack in = belly.get(i);
            if (in.isEmpty()) {
                belly.set(i, stack.copyAndClear());
            } else if (ItemStack.isSameItemSameComponents(in, stack)) {
                int more = Math.min(stack.getCount(), in.getMaxStackSize() - in.getCount());
                in.grow(more);
                stack.shrink(more);
            }
        }
        return stack.getCount() < before;
    }

    /** Goes to what lies near and takes it in. */
    private final class Swallow extends Goal {
        private ItemEntity thing;
        private int look;

        Swallow() {
            setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            if (--look > 0) return false;
            look = 20;
            List<ItemEntity> near = level().getEntitiesOfClass(ItemEntity.class, getBoundingBox().inflate(SEES, 2, SEES), i -> i.isAlive() && !i.hasPickUpDelay() && !i.getItem().isEmpty());
            thing = near.isEmpty() ? null : near.get(0);
            for (ItemEntity i : near) if (distanceToSqr(i) < distanceToSqr(thing)) thing = i;
            return thing != null;
        }

        @Override
        public boolean canContinueToUse() {
            return thing != null && thing.isAlive();
        }

        @Override
        public void tick() {
            if (distanceToSqr(thing) > 1.7) {
                if (getNavigation().isDone()) getNavigation().moveTo(thing, 1.2);
                return;
            }
            ItemStack stack = thing.getItem();
            if (swallow(stack)) {
                playSound(SoundEvents.GENERIC_EAT.value(), 0.8f, 0.6f);
                playSound(SoundEvents.SLIME_SQUISH, 0.6f, 0.8f);
                if (stack.isEmpty()) thing.discard();
                else thing.setItem(stack);
            }
            thing = null;
        }

        @Override
        public void stop() {
            thing = null;
            look = 20;
        }
    }

    /** Creeps to the nearest warm thing and stays by it. */
    private final class Warmth extends Goal {
        private BlockPos fire;
        private int look;

        Warmth() {
            setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            if (--look > 0) return false;
            look = 100 + random.nextInt(40);
            fire = null;
            BlockPos me = blockPosition();
            BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
            for (int y = -FEELS_UP; y <= FEELS_UP; y++) {
                for (int x = -FEELS; x <= FEELS; x++) {
                    for (int z = -FEELS; z <= FEELS; z++) {
                        p.setWithOffset(me, x, y, z);
                        if (Heat.is(level().getBlockState(p)) && (fire == null || p.distSqr(me) < fire.distSqr(me))) fire = p.immutable();
                    }
                }
            }
            if (fire == null) entityData.set(WARM, false);
            return fire != null;
        }

        @Override
        public boolean canContinueToUse() {
            return fire != null && Heat.is(level().getBlockState(fire));
        }

        @Override
        public void tick() {
            boolean there = fire.distToCenterSqr(position()) < 6.5;
            if (there != warm()) entityData.set(WARM, there);
            if (there) getNavigation().stop();
            else if (getNavigation().isDone()) getNavigation().moveTo(fire.getX() + 0.5, fire.getY(), fire.getZ() + 0.5, 1);
        }

        @Override
        public void stop() {
            fire = null;
            entityData.set(WARM, false);
        }
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        if (!held.is(Items.GOLD_INGOT)) return super.mobInteract(player, hand);
        if (level() instanceof ServerLevel level) {
            held.consume(1, player);
            playSound(SoundEvents.GENERIC_EAT.value(), 1, 0.6f);
            if (random.nextInt(FINISHES) == 0) {
                finish(level);
            } else {
                level.sendParticles(ParticleTypes.SMOKE, getX(), getY(0.7), getZ(), 7, 0.3, 0.2, 0.3, 0.01);
            }
        }
        return InteractionResult.SUCCESS;
    }

    /** It has risen as far as it ever will. What is left lies there as a waking lump, with all it had swallowed. */
    public void finish(ServerLevel level) {
        level.sendParticles(ParticleTypes.HEART, getX(), getY(0.8), getZ(), 7, 0.4, 0.3, 0.4, 0.02);
        playSound(SoundEvents.SLIME_SQUISH, 1, 0.5f);
        spawnAtLocation(level, new ItemStack(FolkContent.WAKING_LUMP));
        dropEquipment(level);
        discard();
    }

    @Override
    protected void dropEquipment(ServerLevel level) {
        super.dropEquipment(level);
        for (int i = 0; i < BELLY; i++) {
            if (!belly.get(i).isEmpty()) spawnAtLocation(level, belly.get(i));
            belly.set(i, ItemStack.EMPTY);
        }
    }

    /** One that holds somebody's things stays. */
    @Override
    public boolean kept() {
        return !empty() || Beast.super.kept();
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
        ContainerHelper.saveAllItems(output.child("belly"), belly);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        ContainerHelper.loadAllItems(input.childOrEmpty("belly"), belly);
    }

    @Override
    protected @Nullable SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.SLIME_HURT;
    }

    @Override
    protected @Nullable SoundEvent getDeathSound() {
        return SoundEvents.SLIME_DEATH;
    }

    @Override
    protected void playStepSound(BlockPos pos, BlockState state) {
        playSound(SoundEvents.SLIME_SQUISH, 0.12f, 0.7f);
    }
}

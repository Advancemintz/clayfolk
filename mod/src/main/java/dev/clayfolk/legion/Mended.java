package dev.clayfolk.legion;

import dev.clayfolk.under.Clays;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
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
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MoveTowardsRestrictionGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/**
 * One of the Mended: someone baked who broke and was joined again with gold. Many were Legion. The King's fire ran
 * out through the cracks, and they woke as themselves. They keep one monastery in the Shardwastes.
 *
 * <p>Their craft of mending is not built yet. For now they talk, they say where Old Crazing lies, and they give
 * grog for gold, of which there is little below.
 */
public final class Mended extends PathfinderMob {
    private static final EntityDataAccessor<Integer> LOOK = SynchedEntityData.defineId(Mended.class, EntityDataSerializers.INT);
    /** What they give for one gold ingot, in balls of grog. */
    public static final int FOR_GOLD = 6;
    /** The things they say, one after the other. */
    public static final int SAYINGS = 5;
    private int said;

    public Mended(EntityType<? extends Mended> type, Level level) {
        super(type, level);
    }

    public static AttributeSupplier.Builder attributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 30).add(Attributes.MOVEMENT_SPEED, 0.22).add(Attributes.ARMOR, 6).add(Attributes.STEP_HEIGHT, 1.1);
    }

    public static Mended make(ServerLevel level, Vec3 at, BlockPos home, int far) {
        Mended m = LegionContent.MENDED.create(level, EntitySpawnReason.EVENT);
        if (m == null) return null;
        m.snapTo(at.x, at.y, at.z, level.getRandom().nextFloat() * 360, 0);
        m.entityData.set(LOOK, level.getRandom().nextInt(1 << 16));
        m.said = level.getRandom().nextInt(SAYINGS);
        m.setHomeTo(home, far);
        m.setPersistenceRequired();
        return level.addFreshEntity(m) ? m : null;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder data) {
        super.defineSynchedData(data);
        data.define(LOOK, 0);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(4, new MoveTowardsRestrictionGoal(this, 1));
        goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.8));
        goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 8));
        goalSelector.addGoal(9, new RandomLookAroundGoal(this));
    }

    public int look() {
        return entityData.get(LOOK);
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (!(player instanceof ServerPlayer p) || !(level() instanceof ServerLevel level)) return InteractionResult.SUCCESS;
        ItemStack held = p.getItemInHand(hand);
        if (held.is(Items.GOLD_INGOT)) {
            held.consume(1, p);
            spawnAtLocation(level, new ItemStack(Clays.GROG.ball, FOR_GOLD));
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER, getX(), getY() + 1.6, getZ(), 8, 0.3, 0.3, 0.3, 0);
            level.playSound(null, blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, getSoundSource(), 1, 1.2f);
            p.sendOverlayMessage(Component.translatable("message.clayfolk.mended_gold"));
            return InteractionResult.SUCCESS;
        }
        // They say their few things in turn. Two of them are where Old Crazing lies and where the Bottle Kiln walks, if anyone knows.
        int line = said++ % SAYINGS;
        Component say = line == 2 ? Monastery.whereCrazingLies(level, blockPosition()) : line == 4 ? Monastery.whereTheKilnWalks(level, blockPosition()) : null;
        p.sendOverlayMessage(say != null ? say : Component.translatable("message.clayfolk.mended_" + (line == 2 ? 0 : line == 4 ? 1 : line)));
        level.playSound(null, blockPosition(), SoundEvents.DECORATED_POT_INSERT, getSoundSource(), 0.8f, 0.8f);
        return InteractionResult.SUCCESS;
    }

    /** They heal by themselves, slowly. */
    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        if (tickCount % 100 == 0 && getHealth() < getMaxHealth()) heal(1);
    }

    /** Nobody can hurt them yet: what they would think of it is not built. */
    @Override
    public boolean isInvulnerableTo(ServerLevel level, DamageSource source) {
        return !source.is(DamageTypes.GENERIC_KILL) && !source.is(DamageTypes.FELL_OUT_OF_WORLD);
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

package dev.clayfolk.under.boss;

import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/**
 * Glaze that has run from the Kiln King onto the floor: a flat pool, molten. It lies for {@link #LASTS} ticks and is
 * gone. It is no block and changes none.
 *
 * <p>Whoever stands in it takes {@link #HARM} every {@link #EVERY} ticks, as from a hot floor, and is slowed. What fire
 * does not harm it does not harm, so it is nothing to the King. It does not harm those he called either. It is not
 * kept in saves.
 */
public final class GlazeRun extends Entity {
    /** Ticks it lies on the floor, and of those, how many it takes to spread and to go dull. */
    public static final int LASTS = 160, SPREADS = 10, FADES = 30;
    /** What it does to whoever stands in it, how often, and for how many ticks they are slow after. */
    public static final float HARM = 3;
    public static final int EVERY = 10, SLOWS = 40;

    public GlazeRun(EntityType<? extends GlazeRun> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder data) {}

    /** How much of it is there, from 0 to 1: it spreads, lies, and goes dull at the end. */
    public float there(float partial) {
        float age = tickCount + partial;
        return Math.clamp(Math.min(age / SPREADS, (LASTS - age) / FADES), 0f, 1f);
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level)) return;
        if (tickCount >= LASTS) {
            discard();
            return;
        }
        if (tickCount < SPREADS || tickCount % EVERY != 0) return;
        for (LivingEntity in : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(0, 0.3, 0), e -> e.isAlive() && e.onGround() && !e.fireImmune() && !e.entityTags().contains(KilnKing.CALLED_TAG))) {
            in.hurtServer(level, damageSources().hotFloor(), HARM);
            in.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, SLOWS, 1, false, false));
        }
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
        return false;
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {}

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {}
}

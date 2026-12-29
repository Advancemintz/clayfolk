package dev.clayfolk.under.beast;

import dev.clayfolk.folk.SoldierMob;
import dev.clayfolk.towns.Dweller;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * What a steamer spits: a puff of steam that flies nearly straight and is gone after a second and a half.
 * It scalds whoever it reaches. Someone of unbaked clay it also dries, and they are slow for a while.
 */
public final class Steam extends Projectile {
    public static final float SPEED = 0.9f, HARM = 4;
    /** Ticks a puff lasts, and ticks for which someone of clay is slow after it. */
    public static final int LASTS = 30, DRIES = 120;

    public Steam(EntityType<? extends Steam> type, Level level) {
        super(type, level);
    }

    Steam(ServerLevel level, LivingEntity from) {
        this(Beasts.STEAM, level);
        setOwner(from);
        setPos(from.getX() - (from.getBbWidth() + 0.6) * 0.5 * Math.sin(from.yBodyRot * Math.PI / 180), from.getY(0.55), from.getZ() + (from.getBbWidth() + 0.6) * 0.5 * Math.cos(from.yBodyRot * Math.PI / 180));
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder data) {}

    @Override
    protected double getDefaultGravity() {
        return 0.01;
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level)) return;
        Vec3 move = getDeltaMovement();
        HitResult hit = ProjectileUtil.getHitResultOnMoveVector(this, this::canHitEntity);
        hitTargetOrDeflectSelf(hit);
        if (isRemoved()) return;
        if (tickCount > LASTS || isInWater()) {
            discard();
            return;
        }
        level.sendParticles(ParticleTypes.CLOUD, getX(), getY(), getZ(), 2, 0.08, 0.08, 0.08, 0.01);
        applyGravity();
        setPos(getX() + move.x, getY() + move.y, getZ() + move.z);
    }

    @Override
    protected boolean canHitEntity(Entity entity) {
        return super.canHitEntity(entity) && !(entity instanceof Beast b && b.baked());
    }

    @Override
    protected void onHitEntity(EntityHitResult hit) {
        super.onHitEntity(hit);
        if (!(level() instanceof ServerLevel level)) return;
        Entity target = hit.getEntity();
        LivingEntity from = getOwner() instanceof LivingEntity l ? l : null;
        target.hurtServer(level, damageSources().mobProjectile(this, from), HARM);
        if (target instanceof SoldierMob s && !s.baked() || target instanceof Dweller) ((LivingEntity) target).addEffect(new MobEffectInstance(MobEffects.SLOWNESS, DRIES, 1), from);
        discard();
    }

    @Override
    protected void onHitBlock(BlockHitResult hit) {
        super.onHitBlock(hit);
        if (level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.CLOUD, getX(), getY(), getZ(), 6, 0.2, 0.2, 0.2, 0.02);
            discard();
        }
    }
}

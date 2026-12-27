package dev.clayfolk.folk;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

/** A companion in flight. Lands on its feet, or on a monster. */
public final class ThrownRider extends ThrowableItemProjectile {
    private static final float DAMAGE = 5;
    private LivingEntity victim;

    public ThrownRider(EntityType<? extends ThrownRider> type, Level level) {
        super(type, level);
    }

    ThrownRider(Level level, LivingEntity owner, ItemStack stack) {
        super(FolkContent.THROWN_RIDER, owner, level, stack);
    }

    @Override
    protected Item getDefaultItem() {
        return FolkContent.COMPANION;
    }

    @Override
    protected void onHitEntity(EntityHitResult hit) {
        super.onHitEntity(hit);
        if (level() instanceof ServerLevel server) {
            hit.getEntity().hurtServer(server, damageSources().thrown(this, getOwner()), DAMAGE);
            if (hit.getEntity() instanceof LivingEntity l && l.isAlive() && l != getOwner()) victim = l;
        }
    }

    @Override
    protected void onHit(HitResult hit) {
        super.onHit(hit);
        if (level() instanceof ServerLevel server && !isRemoved()) {
            Rider rider = getItem().getOrDefault(FolkContent.RIDER, new Rider("Pip", -1, -1, Rider.MAX_HEALTH));
            // Step back from the wall it hit.
            var at = hit.getLocation().subtract(getDeltaMovement().normalize().scale(0.25));
            SoldierMob mob = SoldierMob.companion(server, at, rider, getOwner() instanceof Player p ? p.getUUID() : null);
            mob.fight(victim);
            server.playSound(null, blockPosition(), SoundEvents.DECORATED_POT_SHATTER.value(), SoundSource.NEUTRAL, 0.7f, 1.5f);
            discard();
        }
    }
}

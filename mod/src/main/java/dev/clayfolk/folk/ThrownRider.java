package dev.clayfolk.folk;

import java.util.Comparator;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Monster;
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
    /** How far from where it lands it looks for a fight, if a whole pouch was thrown. */
    private static final double SEES = 8;
    private LivingEntity victim;
    /** Thrown out of a {@link PouchItem}, and goes back there. */
    boolean pouched;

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

    /** Those who have landed already are not in the way. */
    @Override
    protected boolean canHitEntity(Entity e) {
        return super.canHitEntity(e) && !(e instanceof SoldierMob m && m.role == SoldierMob.Role.COMPANION && getOwner() != null && getOwner().getUUID().equals(m.owner));
    }

    @Override
    protected void onHitEntity(EntityHitResult hit) {
        super.onHitEntity(hit);
        if (level() instanceof ServerLevel server) {
            // Someone of grog is heavier in the hand, and it tells. Someone of ironclay is heavier still.
            Rider thrown = getItem().get(FolkContent.RIDER);
            int clay = thrown == null ? Rider.CLAY : thrown.clay();
            hit.getEntity().hurtServer(server, damageSources().thrown(this, getOwner()), clay == Rider.IRONCLAY ? DAMAGE * 2 : clay == Rider.GROG ? DAMAGE + 3 : DAMAGE);
            if (thrown != null && thrown.glazed() == dev.clayfolk.under.Glaze.TENMOKU) hit.getEntity().igniteForSeconds(SoldierMob.TENMOKU_BURNS);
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
            mob.pouched = pouched;
            if (pouched && victim == null) {
                victim = server.getEntitiesOfClass(Monster.class, mob.getBoundingBox().inflate(SEES, 4, SEES), Monster::isAlive).stream().min(Comparator.comparingDouble(mob::distanceToSqr)).orElse(null);
            }
            if (victim != null || !pouched) mob.fight(victim);
            server.playSound(null, blockPosition(), SoundEvents.DECORATED_POT_SHATTER.value(), SoundSource.NEUTRAL, 0.7f, 1.5f);
            discard();
        }
    }
}

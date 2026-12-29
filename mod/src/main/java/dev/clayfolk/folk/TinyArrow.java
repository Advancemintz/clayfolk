package dev.clayfolk.folk;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

/** An arrow the size of a pencil lead. A quarter of a heart each, unless whoever shot it says otherwise. */
public final class TinyArrow extends ThrowableItemProjectile {
    private static final float DAMAGE = 0.5f;
    /** The harm this one does. */
    float harm = DAMAGE;

    public TinyArrow(EntityType<? extends TinyArrow> type, Level level) {
        super(type, level);
    }

    TinyArrow(Level level, LivingEntity owner) {
        super(FolkContent.TINY_ARROW, owner, level, Items.ARROW.getDefaultInstance());
    }

    @Override
    protected Item getDefaultItem() {
        return Items.ARROW;
    }

    @Override
    protected void onHitEntity(EntityHitResult hit) {
        super.onHitEntity(hit);
        if (level() instanceof ServerLevel server) {
            hit.getEntity().hurtServer(server, damageSources().mobProjectile(this, getOwner() instanceof LivingEntity l ? l : null), harm);
        }
    }

    @Override
    protected void onHit(HitResult hit) {
        super.onHit(hit);
        if (!level().isClientSide()) discard();
    }
}

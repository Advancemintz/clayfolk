package dev.clayfolk.folk;

import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.HitResult;

/** What a colossus hurls. It splashes on whatever it hits and leaves no mark on it. */
public final class ClayBoulder extends ThrowableItemProjectile {
    static final double GRAVITY = 0.05, WIDE = 2.5;

    public ClayBoulder(EntityType<? extends ClayBoulder> type, Level level) {
        super(type, level);
    }

    ClayBoulder(Level level, GolemMob owner) {
        super(FolkContent.CLAY_BOULDER, owner, level, Items.CLAY.getDefaultInstance());
    }

    @Override
    protected Item getDefaultItem() {
        return Items.CLAY;
    }

    @Override
    protected double getDefaultGravity() {
        return GRAVITY;
    }

    /** It flies past those on its own side. */
    @Override
    protected boolean canHitEntity(Entity e) {
        return super.canHitEntity(e) && !(getOwner() instanceof GolemMob g && (e instanceof SoldierMob s && g.welcome(s.getFaction()) || e instanceof GolemMob o && g.welcome(o.getFaction())));
    }

    @Override
    protected void onHit(HitResult hit) {
        super.onHit(hit);
        if (!(level() instanceof ServerLevel level)) return;
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.CLAY.defaultBlockState()), hit.getLocation().x, hit.getLocation().y, hit.getLocation().z, 50, 0.8, 0.3, 0.8, 0.1);
        level.playSound(null, blockPosition(), SoundEvents.DECORATED_POT_SHATTER.value(), SoundSource.HOSTILE, 2, 0.6f);
        if (getOwner() instanceof GolemMob g && g.colossus() != null) g.colossus().landed(level, hit.getLocation());
        discard();
    }
}

package dev.clayfolk.under.beast;

import dev.clayfolk.folk.SoldierMob;
import dev.clayfolk.towns.Dweller;
import dev.clayfolk.under.Crazing;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * An animal that the King's fire has been through. It was a soft one once, and has its shape still: pale orange now,
 * and hard. It is his. Nobody tames it, rain is nothing to it, and it keeps the rule of {@link Crazing}: fire does it
 * no harm but makes it hot, and water on a hot one cracks it for a while.
 */
public abstract class Baked extends PathfinderMob implements Beast {
    protected Baked(EntityType<? extends Baked> type, Level level) {
        super(type, level);
    }

    @Override
    public final boolean baked() {
        return true;
    }

    /** Whether it goes for people of itself. One that does is not there in a peaceful world. */
    protected boolean hostile() {
        return true;
    }

    /**
     * Whom the baked animals go for: players, their companions that walk about, and the people of towns.
     * Somebody whom nothing can hurt is left alone, so that no pack stands and bites at a wall.
     */
    public static boolean prey(LivingEntity mob, LivingEntity prey, ServerLevel level) {
        if (prey instanceof Player) return true;
        if (prey instanceof SoldierMob s) return s.role == SoldierMob.Role.COMPANION;
        return prey instanceof Dweller d && !d.isInvulnerableTo(level, level.damageSources().mobAttack(mob));
    }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        Crazing.tick(this);
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
        float harm = Crazing.harm(this, source, damage);
        return harm > 0 && super.hurtServer(level, source, harm);
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return !kept();
    }

    @Override
    public void checkDespawn() {
        if (hostile()) Beast.vanishHostile(this);
        else Beast.vanish(this);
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
        playSound(SoundEvents.DECORATED_POT_INSERT, 0.12f, 0.6f);
    }
}

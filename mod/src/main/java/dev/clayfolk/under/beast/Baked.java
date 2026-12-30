package dev.clayfolk.under.beast;

import dev.clayfolk.folk.SoldierMob;
import dev.clayfolk.towns.Dweller;
import dev.clayfolk.under.Crazing;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * An animal that the King's fire has been through. It was a soft one once, and has its shape still: pale orange now,
 * and hard. It is his. Nobody tames it, rain is nothing to it, and it keeps the rule of {@link Crazing}: fire does it
 * no harm but makes it hot, and water on a hot one cracks it for a while.
 *
 * <p>Where the King's fire is out, the fire is out of all that he baked: these, the sherdling, the Bottle Kiln and Old
 * Crazing. Each stands where it is as a statue. It does not move and does no harm, nothing pushes it, it is not hot,
 * and no new one is born. It can still be broken for what it leaves. One in the air comes down first.
 * {@link #out(Predicate)} says where that is.
 */
public abstract class Baked extends PathfinderMob implements Beast {
    /** Ticks between two looks at whether the King's fire is out. */
    private static final int LOOKS = 20;
    private static Predicate<ServerLevel> out = level -> false;

    protected Baked(EntityType<? extends Baked> type, Level level) {
        super(type, level);
    }

    /**
     * Says where the King's fire is out. There all that he baked stands still as statues, for as long as this holds.
     * Whoever keeps how the world ended says so, once. With null it burns everywhere.
     */
    public static void out(@Nullable Predicate<ServerLevel> when) {
        out = when == null ? level -> false : when;
    }

    /** What was last said with {@link #out(Predicate)}. */
    public static Predicate<ServerLevel> out() {
        return out;
    }

    /** Whether the King's fire is out in this level now. Asked before one of his is born. */
    public static boolean fireOut(ServerLevel level) {
        return out.test(level);
    }

    /** Whether the fire is out of this one, so that it stands as a statue. True on the server and for everyone who sees it. */
    public static boolean cold(LivingEntity mob) {
        return Crazing.cold(mob);
    }

    /**
     * To be called every tick on the server by each of the King's own. It looks now and then whether his fire is out
     * here, and says whether this one is a statue. One that has just come into the world looks at once.
     */
    public static boolean still(Mob mob) {
        boolean was = cold(mob);
        if (!(mob.level() instanceof ServerLevel level) || mob.tickCount > 1 && (mob.tickCount + mob.getId()) % LOOKS != 0) return was;
        boolean now = out.test(level);
        if (now == was) return was;
        Crazing.cold(mob, now);
        if (now) {
            mob.setTarget(null);
            mob.getNavigation().stop();
            mob.setAggressive(false);
            // One that flies falls now.
            mob.setNoGravity(false);
            mob.clearFire();
        }
        return now;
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
    public void aiStep() {
        still(this);
        super.aiStep();
    }

    @Override
    protected boolean isImmobile() {
        return cold(this) || super.isImmobile();
    }

    @Override
    public boolean isPushable() {
        return !cold(this) && super.isPushable();
    }

    @Override
    public boolean isPushedByFluid() {
        return !cold(this) && super.isPushedByFluid();
    }

    @Override
    public void push(double x, double y, double z) {
        if (!cold(this)) super.push(x, y, z);
    }

    @Override
    public void knockback(double power, double x, double z, DamageSource source, float damage, boolean fromEffect) {
        if (!cold(this)) super.knockback(power, x, z, source, damage, fromEffect);
    }

    @Override
    public void playAmbientSound() {
        if (!cold(this)) super.playAmbientSound();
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
        return !kept() && !cold(this);
    }

    /** A statue stays where it stands, in a peaceful world too. */
    @Override
    public void checkDespawn() {
        if (cold(this)) return;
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

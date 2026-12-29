package dev.clayfolk.under.beast;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;

/**
 * An animal of the land below. A wild one is born near players and is gone when all of them are far away,
 * so the land never fills up. One that somebody feeds, tames or names is kept.
 */
public interface Beast {
    /** Whether this one is somebody's and stays. */
    default boolean kept() {
        Mob me = (Mob) this;
        return me.isPersistenceRequired() || me.requiresCustomPersistence() || me.hasCustomName();
    }

    /** Whether the King's fire has been through it. The soft ones are born the natural way. */
    default boolean baked() {
        return false;
    }

    /** Whether it is one of the animals of the caves. Those are counted by themselves: see {@link Beasts#GROTTO_MOST}. */
    default boolean grotto() {
        return false;
    }

    /** The same for one that goes for people: it is not there in a peaceful world either. */
    static void vanishHostile(Mob mob) {
        if (mob.level().getDifficulty() == net.minecraft.world.Difficulty.PEACEFUL && !((Beast) mob).kept()) mob.discard();
        else vanish(mob);
    }

    /** What every beast does in place of the game's own rule for when an animal goes. */
    static void vanish(Mob mob) {
        if (((Beast) mob).kept()) return;
        Player near = mob.level().getNearestPlayer(mob, -1);
        if (near != null && near.distanceToSqr(mob) > Beasts.FAR * Beasts.FAR) mob.discard();
    }
}

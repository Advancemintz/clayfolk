package dev.clayfolk.great;

import dev.clayfolk.legion.Legionary;
import dev.clayfolk.under.boss.Bosses;
import dev.clayfolk.under.boss.KilnKing;
import java.util.Comparator;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The King's hall inside the Great Kiln: its vents, and the King in the middle of it. The King and his fight are
 * the second lane's (`under/boss/KilnKing.java`). Here he is put in his hall once, given the hall as his home, and
 * told two things: whom he calls out of the walls, and what follows when he breaks.
 */
public final class Hall {
    /** How far from the middle of the floor the King's home reaches: all of the hall but the hollows in its wall. */
    static final int HOME = Great.HALL - 1;

    private Hall() {}

    /** What lies in the floor where a vent is. It is not lit: the King lights the vents of his hall himself. */
    static BlockState vent() {
        return Bosses.VENT.defaultBlockState();
    }

    static void register() {
        KilnKing.calls(Hall::call);
        KilnKing.broken((king, by) -> {
            if (king.level() instanceof ServerLevel level) Ending.broke(level, by);
        });
    }

    /** The King of this Great Kiln, if he stands in it and the land is loaded. */
    public static KilnKing king(ServerLevel level, Great g) {
        return level.getEntitiesOfClass(KilnKing.class, new AABB(g.at).inflate(Great.OUT, Great.TOP, Great.OUT), Mob::isAlive).stream().findFirst().orElse(null);
    }

    /** Puts the King in the middle of his hall, facing the door. Once: if he is lost some other way than by being broken, no other comes. */
    static KilnKing throne(ServerLevel level, GreatSave save, Great g) {
        if (save.throned || save.king == GreatSave.BROKEN) return null;
        KilnKing king = Bosses.KILN_KING.create(level, EntitySpawnReason.EVENT);
        if (king == null) return null;
        king.snapTo(g.at.getX() + 0.5, g.at.getY() + 1, g.at.getZ() + 0.5, 0, 0);
        king.yBodyRot = king.yHeadRot = 0;
        king.setHomeTo(g.at.above(), HOME);
        king.setPersistenceRequired();
        if (!level.addFreshEntity(king)) return null;
        save.throned = true;
        save.setDirty();
        return king;
    }

    /**
     * Whom the King calls to a place in his hall: the nearest of those who sleep in the wall, who wakes and walks
     * out. When none of them is left asleep, one more of the Legion comes from where he called.
     */
    static Mob call(ServerLevel level, BlockPos to) {
        Great g = Great.of(level);
        Legionary one = g == null ? null : g.legion(level).stream().filter(l -> l.deep() && l.standing())
                .min(Comparator.comparingDouble(l -> l.distanceToSqr(Vec3.atBottomCenterOf(to)))).orElse(null);
        if (one != null) {
            one.rouse();
            return one;
        }
        return Legionary.make(level, Vec3.atBottomCenterOf(to), 0, 0, to, HOME, false, false);
    }
}

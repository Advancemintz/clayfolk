package dev.clayfolk.under.beast;

import java.util.EnumSet;
import java.util.List;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;

/** Keeps an animal with others of its kind: when the one it follows is too far off, it goes there. All follow the one that was born first. */
final class HerdGoal extends Goal {
    private final PathfinderMob mob;
    private final double speed, tooFar, near;
    private Mob first;
    private int look;

    HerdGoal(PathfinderMob mob, double speed, double tooFar, double near) {
        this.mob = mob;
        this.speed = speed;
        this.tooFar = tooFar;
        this.near = near;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        if (--look > 0) return false;
        look = 40 + mob.getRandom().nextInt(40);
        List<? extends Mob> others = mob.level().getEntitiesOfClass(mob.getClass(), mob.getBoundingBox().inflate(24, 8, 24), o -> o != mob && o.isAlive());
        first = null;
        for (Mob o : others) if (o.getId() < mob.getId() && (first == null || o.getId() < first.getId())) first = o;
        return first != null && mob.distanceToSqr(first) > tooFar * tooFar;
    }

    @Override
    public boolean canContinueToUse() {
        return first != null && first.isAlive() && mob.distanceToSqr(first) > near * near && !mob.getNavigation().isDone();
    }

    @Override
    public void start() {
        mob.getNavigation().moveTo(first, speed);
    }

    @Override
    public void stop() {
        first = null;
        mob.getNavigation().stop();
    }
}

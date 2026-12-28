package dev.clayfolk.folk;

import dev.clayfolk.mini.MiniBlock;
import dev.clayfolk.mini.MiniBlock.Part;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.PathfindingContext;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;

/** Finds paths for clay folk, who can use their own gates and cannot climb the walls of others. */
final class WallPaths extends GroundPathNavigation {
    WallPaths(Mob mob, Level level) {
        super(mob, level);
    }

    @Override
    protected PathFinder createPathFinder(int most) {
        nodeEvaluator = new Eyes();
        return new PathFinder(nodeEvaluator, most);
    }

    private static final class Eyes extends WalkNodeEvaluator {
        private final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();

        @Override
        public PathType getPathType(PathfindingContext context, int x, int y, int z) {
            if (mob instanceof MiniBlock.Walker w) {
                Part here = MiniBlock.part(context.getBlockState(at.set(x, y, z)));
                boolean above = here == Part.NONE;
                Part part = above ? MiniBlock.part(context.getBlockState(at.set(x, y - 1, z))) : here;
                if (part != Part.NONE) {
                    boolean friend = MiniBlock.friend(context.level(), at, w);
                    if (!friend || w.giant() && part == Part.WALL) return PathType.FENCE; // never over it, not even from higher ground
                    if (friend && part == Part.GATE) {
                        boolean foot = !above && MiniBlock.part(context.getBlockState(at.set(x, y - 1, z))) != Part.GATE;
                        return foot ? PathType.WALKABLE : PathType.OPEN;
                    }
                }
            }
            return super.getPathType(context, x, y, z);
        }
    }
}

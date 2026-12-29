package dev.clayfolk.city;

import dev.clayfolk.folk.GolemMob;
import dev.clayfolk.mini.MiniContent;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

/** An avatar on its way to someone it hunts. Where there is no way, it makes one. */
final class Chase {
    private final GolemMob m;
    private final Breaker breaker;
    /** Ticks in which it got no nearer and broke nothing, and how many blocks it broke. */
    int slow, broken;
    private double nearest = Double.MAX_VALUE;
    private Vec3 was = Vec3.ZERO;
    private boolean digs;

    Chase(GolemMob m, ItemStack[] tools) {
        this.m = m;
        breaker = new Breaker(m, tools);
    }

    void tick(ServerLevel level, ServerPlayer p) {
        double far = m.distanceTo(p);
        if (far < nearest - 1 || far < 3 && m.hasLineOfSight(p)) {
            nearest = Math.max(far, 3);
            slow = 0;
        } else {
            slow++;
        }
        if (m.tickCount % 20 == 0) digs = stuck(p);
        m.digging = digs && through(level, p);
        if (!m.digging) breaker.rest(level);
    }

    void rest(ServerLevel level) {
        m.digging = false;
        breaker.rest(level);
    }

    private boolean stuck(ServerPlayer p) {
        boolean moved = m.position().distanceTo(was) > 1.2;
        was = m.position();
        if (m.distanceTo(p) < 2.5 && m.hasLineOfSight(p)) return false;
        if (moved && !digs) return false;
        Path way = m.getNavigation().createPath(p, 1);
        return way == null || !way.canReach();
    }

    /** One tick of getting through what is between them. False if there is nothing it can do about it. */
    private boolean through(ServerLevel level, ServerPlayer p) {
        if (breaker.waits()) return true;
        m.getNavigation().stop();
        for (Direction to : ways(p)) {
            List<BlockPos> cells = cells(to, p);
            BlockPos wall = null;
            boolean open = true;
            for (BlockPos c : cells) {
                if (!solid(level, c)) continue;
                if (!mayBreak(level, p, c)) {
                    open = false;
                    break;
                }
                if (wall == null) wall = c;
            }
            if (!open) continue;
            if (wall == null) {
                if (to == Direction.UP || to == Direction.DOWN) continue;
                BlockPos next = m.blockPosition().relative(to);
                m.getMoveControl().setWantedPosition(next.getX() + 0.5, next.getY() + (rises(p) && solid(level, next) ? 1 : 0), next.getZ() + 0.5, 1);
                if (rises(p) && solid(level, next) && m.onGround()) m.getJumpControl().jump();
                return true;
            }
            BlockPos at = wall;
            if (breaker.hit(level, at, i -> Block.popResource(level, at, i))) {
                broken++;
                slow = 0;
            }
            return true;
        }
        return false;
    }

    private boolean rises(ServerPlayer p) {
        return p.getY() > m.getY() + 0.9;
    }

    /** The way that gets it furthest first. Straight up or down only from right below or above. */
    private List<Direction> ways(ServerPlayer p) {
        double dx = p.getX() - m.getX(), dz = p.getZ() - m.getZ();
        Direction x = dx > 0 ? Direction.EAST : Direction.WEST, z = dz > 0 ? Direction.SOUTH : Direction.NORTH;
        List<Direction> out = new ArrayList<>();
        if (Math.max(Math.abs(dx), Math.abs(dz)) < 1.3) out.add(rises(p) ? Direction.UP : Direction.DOWN);
        out.add(Math.abs(dx) > Math.abs(dz) ? x : z);
        out.add(Math.abs(dx) > Math.abs(dz) ? z : x);
        return out;
    }

    /** What has to be open to go that way, in the order it is dug. */
    private List<BlockPos> cells(Direction to, ServerPlayer p) {
        BlockPos at = m.blockPosition();
        if (to == Direction.UP) {
            // They stand on a pillar. It takes that away from under them, from as high as it can reach.
            List<BlockPos> out = new ArrayList<>();
            for (int y = 2; y <= 4 && at.getY() + y < p.getBlockY(); y++) out.add(at.above(y));
            return out;
        }
        if (to == Direction.DOWN) return List.of(at.below());
        BlockPos next = at.relative(to);
        if (rises(p)) return List.of(at.above(2), next.above(2), next.above());
        if (p.getY() < m.getY() - 0.9) return List.of(next.above(), next, next.below());
        return List.of(next.above(), next);
    }

    private static boolean solid(ServerLevel level, BlockPos p) {
        return !level.getBlockState(p).getCollisionShape(level, p).isEmpty();
    }

    /** Never where something is kept, where someone sleeps, what the clay people built, or what the server protects. */
    static boolean mayBreak(ServerLevel level, ServerPlayer p, BlockPos at) {
        BlockState s = level.getBlockState(at);
        return level.getGameRules().get(Hunts.BREAKS) && level.getGameRules().get(GameRules.MOB_GRIEFING) && s.getDestroySpeed(level, at) >= 0
                && level.getBlockEntity(at) == null && !s.is(BlockTags.BEDS) && !s.is(MiniContent.MINI_BLOCK) && level.mayInteract(p, at);
    }
}

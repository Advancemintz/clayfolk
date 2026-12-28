package dev.clayfolk.city;

import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Breaks blocks the way a player does: with the best of its tools, just as fast, and with cracks to be seen.
 * Which blocks it may break, and whether it can reach them, is up to the caller.
 */
public final class Breaker {
    /** Ticks a player waits after a block that did not break at once. */
    private static final int PAUSE = 6;

    private final Mob m;
    private final ItemStack[] tools;
    private BlockPos cell;
    private int progress, stage = -1, wait;

    /** For tools, see {@link AvatarWork#tools}. */
    public Breaker(Mob m, ItemStack[] tools) {
        this.m = m;
        this.tools = tools;
    }

    /** True while it catches its breath after a block. Call this once a tick, and {@link #hit} only if it is false. */
    public boolean waits() {
        return wait > 0 && wait-- > 0;
    }

    /**
     * One tick of work on this block. True in the tick it breaks. What falls out of it goes to {@code drops},
     * and nothing by itself: {@code i -> Block.popResource(level, p, i)} leaves it lying there.
     */
    public boolean hit(ServerLevel level, BlockPos p, Consumer<ItemStack> drops) {
        if (!p.equals(cell)) {
            rest(level);
            cell = p.immutable();
        }
        BlockState s = level.getBlockState(p);
        if (s.isAir() || s.getDestroySpeed(level, p) < 0) {
            rest(level);
            return false;
        }
        ItemStack tool = AvatarWork.best(tools, s);
        if (!ItemStack.isSameItem(tool, m.getMainHandItem())) m.setItemSlot(EquipmentSlot.MAINHAND, tool.copy());
        m.getLookControl().setLookAt(Vec3.atCenterOf(p));
        int all = AvatarWork.ticks(level, p, s, tool);
        if (progress % 5 == 0) m.swingForAttack(InteractionHand.MAIN_HAND);
        if (++progress < all) {
            int now = progress * 10 / all;
            if (now != stage) level.destroyBlockProgress(m.getId(), p, stage = now);
            return false;
        }
        if (!s.requiresCorrectToolForDrops() || tool.isCorrectToolForDrops(s)) Block.getDrops(s, level, p, level.getBlockEntity(p), m, tool).forEach(drops);
        BlockPos at = cell;
        rest(level);
        if (s.liquid()) level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        else level.destroyBlock(at, false, m);
        wait = all <= 1 ? 0 : PAUSE;
        return true;
    }

    /** Leaves the block it was at, and its cracks close. */
    public void rest(ServerLevel level) {
        if (cell != null) level.destroyBlockProgress(m.getId(), cell, -1);
        cell = null;
        stage = -1;
        progress = 0;
    }
}

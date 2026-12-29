package dev.clayfolk.city;

import dev.clayfolk.mini.MiniBlockEntity;
import dev.clayfolk.mini.MiniContent;
import dev.clayfolk.mini.Piece;
import dev.clayfolk.mini.PieceGrid;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Finds natural ground, looking past trees and plants. */
public final class Ground {
    /** Returned where there is water or nothing to stand on. */
    public static final int NONE = Integer.MIN_VALUE;

    private Ground() {}

    /**
     * Whether this spot can be read at once. {@code hasChunk} is not enough: it
     * is already true for chunks still being made, and reading one of those
     * holds up the whole game until it is ready.
     */
    public static boolean loaded(Level level, int x, int z) {
        return level.getChunkSource().getChunkNow(x >> 4, z >> 4) != null;
    }

    /** The first open y above solid ground. The chunk must be loaded. */
    public static int top(Level level, int x, int z) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1, z);
        for (int i = 0; i < 40; i++, p.move(Direction.DOWN)) {
            BlockState s = level.getBlockState(p);
            if (!s.getFluidState().isEmpty()) return NONE;
            if (s.isAir() || s.canBeReplaced() || s.is(BlockTags.LEAVES) || s.is(BlockTags.LOGS) || s.is(MiniContent.MINI_BLOCK)) continue;
            if (s.isFaceSturdy(level, p, Direction.UP)) return p.getY() + 1;
        }
        return NONE;
    }

    /** The first open y above still water, looking past lily pads and bridges, or {@link #NONE}. */
    static int water(Level level, int x, int z) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1, z);
        for (int i = 0; i < 40; i++, p.move(Direction.DOWN)) {
            BlockState s = level.getBlockState(p);
            if (!s.getFluidState().isEmpty()) return s.getFluidState().is(Fluids.WATER) ? p.getY() + 1 : NONE;
            if (!s.isAir() && !s.canBeReplaced() && !s.is(BlockTags.LEAVES) && !s.is(BlockTags.LOGS) && !s.is(Blocks.LILY_PAD) && !Road.is(s)) return NONE;
        }
        return NONE;
    }

    /** Where someone walking would stand: on the ground, or on a bridge or lily pad over still water. */
    static int way(Level level, int x, int z) {
        int y = top(level, x, z);
        return y == NONE ? water(level, x, z) : y;
    }

    /** No trunk or player's block standing on this spot. Roads and gates do not count. */
    static boolean clear(Level level, int x, int y, int z, int height) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int i = 0; i < height; i++) {
            BlockState s = level.getBlockState(p.set(x, y + i, z));
            if (!s.isAir() && !s.canBeReplaced() && !Road.is(s) && !Wall.isGate(s)) return false;
            if (!s.getFluidState().isEmpty()) return false;
        }
        return true;
    }

    /** The height tiny feet stand at, near {@code hint}. Works on stairs, slabs and mini blocks. */
    public static double feet(Level level, double x, double z, double hint) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        if (!loaded(level, bx, bz)) return hint;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int y = (int) Math.floor(hint + 1.2); y >= hint - 4; y--) {
            BlockState s = level.getBlockState(p.set(bx, y, bz));
            if (!s.getFluidState().isEmpty()) return y + s.getFluidState().getHeight(level, p);
            if (Wall.isGate(s)) {
                // It opens for them, so they walk on the sill.
                int cx = (int) ((x - bx) * PieceGrid.SIZE), cz = (int) ((z - bz) * PieceGrid.SIZE);
                Piece sill = level.getBlockEntity(p) instanceof MiniBlockEntity m ? m.grid().get(cx, 0, cz) : null;
                if (sill == null || Wall.isGate(level.getBlockState(p.below()))) continue;
                return y + sill.shape().top() / PieceGrid.SIZE;
            }
            VoxelShape shape = s.getCollisionShape(level, p);
            if (shape.isEmpty() || s.is(BlockTags.LEAVES)) continue;
            // For this axis it wants z first, and then x.
            double top = shape.max(Direction.Axis.Y, z - bz, x - bx);
            if (top > -1 && y + top <= hint + 1.3) return y + top;
        }
        return hint;
    }
}

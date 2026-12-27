package dev.clayfolk.mini;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** The place of one piece in the world: a block and a cell inside it. */
public record Cell(BlockPos block, int x, int y, int z) {
    private static final double NUDGE = 0.01;

    private static Cell at(Vec3 p) {
        int x = Mth.floor(p.x * PieceGrid.SIZE), y = Mth.floor(p.y * PieceGrid.SIZE), z = Mth.floor(p.z * PieceGrid.SIZE);
        return of(x, y, z);
    }

    /** From whole-world piece coordinates, four to a block. */
    public static Cell of(int x, int y, int z) {
        int n = PieceGrid.SIZE;
        return new Cell(new BlockPos(Math.floorDiv(x, n), Math.floorDiv(y, n), Math.floorDiv(z, n)),
                Math.floorMod(x, n), Math.floorMod(y, n), Math.floorMod(z, n));
    }

    /**
     * The piece a player is looking at. Aim can fall exactly on the line
     * between two pieces, so prefer whichever side has one.
     */
    public static Cell hit(BlockGetter level, BlockHitResult hit) {
        Vec3 p = hit.getLocation().subtract(hit.getDirection().getUnitVec3().scale(NUDGE));
        Cell exact = at(p);
        if (!(level.getBlockEntity(hit.getBlockPos()) instanceof MiniBlockEntity mini)) return exact;
        Direction.Axis face = hit.getDirection().getAxis();
        for (double e : new double[] {0, -NUDGE, NUDGE}) {
            for (double f : new double[] {0, -NUDGE, NUDGE}) {
                Cell c = at(switch (face) {
                    case X -> p.add(0, e, f);
                    case Y -> p.add(e, 0, f);
                    case Z -> p.add(e, f, 0);
                });
                if (c.block.equals(hit.getBlockPos()) && mini.grid().get(c.x, c.y, c.z) != null) return c;
            }
        }
        return exact;
    }

    /** The empty cell next to the face a player is looking at. */
    public static Cell beside(BlockGetter level, BlockHitResult hit) {
        return hit(level, hit).relative(hit.getDirection());
    }

    public Cell relative(Direction d) {
        int n = PieceGrid.SIZE;
        return of(block.getX() * n + x + d.getStepX(), block.getY() * n + y + d.getStepY(), block.getZ() * n + z + d.getStepZ());
    }
}

package dev.clayfolk.mini;

import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * A hand-made village about 12x12 blocks, to look at and to time drawing with.
 * Measurements are in pieces. Later, clay people build from data files.
 */
public final class SampleVillage {
    public static final int WIDTH = 12 * PieceGrid.SIZE;

    private static final Piece STONE = new Piece(Blocks.COBBLESTONE, Shape.CUBE), PLANK = new Piece(Blocks.OAK_PLANKS, Shape.CUBE),
            LOG = new Piece(Blocks.OAK_LOG, Shape.CUBE), GLASS = new Piece(Blocks.GLASS, Shape.CUBE),
            CLAY = new Piece(Blocks.CLAY, Shape.CUBE), TERRACOTTA = new Piece(Blocks.TERRACOTTA, Shape.CUBE),
            ROOF = new Piece(Blocks.BRICKS, Shape.CUBE), PATH = new Piece(Blocks.GRAVEL, Shape.SLAB),
            POST = new Piece(Blocks.OAK_PLANKS, Shape.POST);

    private final Map<Long, Piece> pieces = new LinkedHashMap<>();

    /** Builds in empty space only. Returns the number of pieces placed. */
    public static int build(Level level, BlockPos corner) {
        SampleVillage v = new SampleVillage();
        v.design();
        return v.place(level, corner);
    }

    private void design() {
        // Paths first, so buildings can stand on them.
        fill(22, 0, 1, 25, 0, 46, PATH);
        fill(1, 0, 22, 46, 0, 25, PATH);
        hut(4, 4, 8, 8, TERRACOTTA);
        hut(4, 30, 8, 8, CLAY);
        hut(13, 34, 7, 9, TERRACOTTA);
        hut(30, 4, 8, 7, CLAY);
        hut(13, 3, 7, 8, PLANK);
        hut(28, 30, 16, 12, STONE); // barracks
        tower(38, 14);
        fence();
    }

    private void hut(int x, int z, int w, int d, Piece wall) {
        fill(x, 0, z, x + w - 1, 0, z + d - 1, PLANK);
        for (int y = 1; y <= 4; y++) {
            for (int i = 0; i < w; i++) {
                set(x + i, y, z, wall);
                set(x + i, y, z + d - 1, wall);
            }
            for (int i = 0; i < d; i++) {
                set(x, y, z + i, wall);
                set(x + w - 1, y, z + i, wall);
            }
            for (int cx : new int[] {x, x + w - 1}) for (int cz : new int[] {z, z + d - 1}) set(cx, y, cz, LOG);
        }
        // A soldier is 1.6 pieces tall, so doors are 2 high.
        fill(x + w / 2, 1, z, x + w / 2, 2, z, null);
        fill(x + w / 2, 1, z + d - 1, x + w / 2, 2, z + d - 1, null);
        for (int i = 2; i < d - 2; i += 2) {
            set(x, 3, z + i, GLASS);
            set(x + w - 1, 3, z + i, GLASS);
        }
        // Stepped roof, with gable ends filled in.
        for (int step = 0; step * 2 < w + 1; step++) {
            int left = x - 1 + step, right = x + w - step, y = 5 + step;
            if (left > right) break;
            fill(left, y, z - 1, left, y, z + d, ROOF);
            fill(right, y, z - 1, right, y, z + d, ROOF);
            fill(left + 1, y, z, right - 1, y, z, wall);
            fill(left + 1, y, z + d - 1, right - 1, y, z + d - 1, wall);
        }
    }

    private void tower(int x, int z) {
        for (int y = 0; y < 13; y++) {
            for (int i = 0; i < 6; i++) {
                for (int j = 0; j < 6; j++) {
                    boolean edge = i == 0 || j == 0 || i == 5 || j == 5;
                    if (edge || y % 4 == 0) set(x + i, y, z + j, STONE);
                }
            }
        }
        fill(x, 1, z + 2, x, 2, z + 2, null);
        fill(x - 1, 13, z - 1, x + 6, 13, z + 6, PLANK);
        for (int i = -1; i <= 6; i += 2) {
            for (int[] p : new int[][] {{i, -1}, {i + 1, 6}, {-1, i + 1}, {6, i}}) set(x + p[0], 14, z + p[1], POST);
        }
    }

    private void fence() {
        for (int i = 0; i < WIDTH; i++) {
            if (i >= 21 && i <= 26) continue; // gates
            for (int[] p : new int[][] {{i, 0}, {i, WIDTH - 1}, {0, i}, {WIDTH - 1, i}}) {
                set(p[0], 0, p[1], POST);
                if (i % 2 == 0) set(p[0], 1, p[1], POST);
            }
        }
    }

    private void fill(int x0, int y0, int z0, int x1, int y1, int z1, Piece p) {
        for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) set(x, y, z, p);
    }

    private void set(int x, int y, int z, Piece p) {
        long key = BlockPos.asLong(x, y, z);
        if (p == null) pieces.remove(key);
        else pieces.put(key, p);
    }

    private int place(Level level, BlockPos corner) {
        Map<BlockPos, Piece[]> blocks = new LinkedHashMap<>();
        int n = PieceGrid.SIZE;
        pieces.forEach((key, piece) -> {
            Cell c = Cell.of(corner.getX() * n + BlockPos.getX(key), corner.getY() * n + BlockPos.getY(key), corner.getZ() * n + BlockPos.getZ(key));
            blocks.computeIfAbsent(c.block(), b -> new Piece[PieceGrid.CELLS])[PieceGrid.index(c.x(), c.y(), c.z())] = piece;
        });
        int placed = 0;
        for (var e : blocks.entrySet()) {
            if (!level.isInWorldBounds(e.getKey()) || !level.getBlockState(e.getKey()).isAir()) continue;
            level.setBlock(e.getKey(), MiniContent.MINI_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
            if (level.getBlockEntity(e.getKey()) instanceof MiniBlockEntity mini) {
                PieceGrid grid = PieceGrid.of(e.getValue());
                mini.setGrid(grid);
                placed += grid.count();
            }
        }
        return placed;
    }
}

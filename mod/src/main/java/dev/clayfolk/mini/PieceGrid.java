package dev.clayfolk.mini;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * The 4x4x4 pieces inside one block. Never changes once made, so drawing
 * threads can read it safely; edits make a new grid.
 */
public final class PieceGrid {
    public static final int SIZE = 4;
    public static final int CELLS = SIZE * SIZE * SIZE;
    public static final PieceGrid EMPTY = new PieceGrid(new Piece[CELLS]);

    /** Saved as the pieces in use, then one byte per cell, four to a number. */
    private record Saved(List<Piece> palette, IntStream cells) {}

    public static final Codec<PieceGrid> CODEC = RecordCodecBuilder.<Saved>create(i -> i.group(
            Piece.CODEC.listOf().fieldOf("palette").forGetter(Saved::palette),
            Codec.INT_STREAM.fieldOf("cells").forGetter(Saved::cells)).apply(i, Saved::new))
            .xmap(PieceGrid::load, PieceGrid::save);

    private final @Nullable Piece[] cells;
    private volatile @Nullable VoxelShape shape;

    private PieceGrid(@Nullable Piece[] cells) {
        this.cells = cells;
    }

    /** Takes a copy of 64 cells, some of which may be null. */
    public static PieceGrid of(@Nullable Piece[] cells) {
        return new PieceGrid(Arrays.copyOf(cells, CELLS));
    }

    public static int index(int x, int y, int z) {
        return x + SIZE * (z + SIZE * y);
    }

    public static boolean inside(int x, int y, int z) {
        return (x | y | z) >= 0 && x < SIZE && y < SIZE && z < SIZE;
    }

    public @Nullable Piece get(int x, int y, int z) {
        return cells[index(x, y, z)];
    }

    public PieceGrid with(int x, int y, int z, @Nullable Piece piece) {
        Piece[] copy = cells.clone();
        copy[index(x, y, z)] = piece;
        return new PieceGrid(copy);
    }

    public boolean isEmpty() {
        return count() == 0;
    }

    public int count() {
        int n = 0;
        for (Piece p : cells) if (p != null) n++;
        return n;
    }

    public List<Piece> pieces() {
        List<Piece> out = new ArrayList<>();
        for (Piece p : cells) if (p != null) out.add(p);
        return out;
    }

    /** Outline and collision, merged into few boxes. */
    public VoxelShape shape() {
        VoxelShape s = shape;
        if (s == null) shape = s = buildShape();
        return s;
    }

    private VoxelShape buildShape() {
        VoxelShape all = Shapes.empty();
        List<float[]> small = new ArrayList<>();
        boolean[] done = new boolean[CELLS];
        Predicate<int[]> cube = c -> !done[index(c[0], c[1], c[2])] && isCube(c[0], c[1], c[2]);
        for (int y = 0; y < SIZE; y++) {
            for (int z = 0; z < SIZE; z++) {
                for (int x = 0; x < SIZE; x++) {
                    Piece p = get(x, y, z);
                    if (p == null || done[index(x, y, z)]) continue;
                    if (p.shape() != Shape.CUBE) {
                        for (Shape.Box s : p.shape().boxes) small.add(new float[] {x + s.x0(), y + s.y0(), z + s.z0(), x + s.x1(), y + s.y1(), z + s.z1()});
                        continue;
                    }
                    int[] end = {x + 1, y + 1, z + 1};
                    int[] start = {x, y, z};
                    for (int axis = 0; axis < 3; axis++) {
                        while (end[axis] < SIZE && layer(start, end, axis, cube)) end[axis]++;
                    }
                    for (int b = y; b < end[1]; b++)
                        for (int c = z; c < end[2]; c++)
                            for (int a = x; a < end[0]; a++) done[index(a, b, c)] = true;
                    all = Shapes.or(all, box(x, y, z, end[0], end[1], end[2]));
                }
            }
        }
        // Rows of the same shape, like steps and roofs, become long boxes.
        for (int axis = 0; axis < 3; axis++) join(small, axis);
        for (float[] b : small) all = Shapes.or(all, box(b[0], b[1], b[2], b[3], b[4], b[5]));
        return all;
    }

    /** Joins boxes that meet end to end along this axis and are otherwise the same. */
    private static void join(List<float[]> boxes, int axis) {
        for (int i = 0; i < boxes.size(); i++) {
            float[] a = boxes.get(i);
            for (int j = 0; j < boxes.size(); j++) {
                float[] b = boxes.get(j);
                boolean meet = i != j && a[axis + 3] == b[axis];
                for (int k = 0; meet && k < 3; k++) meet = k == axis || a[k] == b[k] && a[k + 3] == b[k + 3];
                if (!meet) continue;
                a[axis + 3] = b[axis + 3];
                boxes.remove(j);
                if (j < i) i--;
                j = -1; // it may now reach another
            }
        }
    }

    private boolean isCube(int x, int y, int z) {
        Piece p = get(x, y, z);
        return p != null && p.shape() == Shape.CUBE;
    }

    /** Whether the layer just past {@code end} on this axis is all cubes. */
    private static boolean layer(int[] start, int[] end, int axis, Predicate<int[]> cube) {
        int[] lo = start.clone(), hi = end.clone();
        lo[axis] = end[axis];
        hi[axis] = end[axis] + 1;
        for (int y = lo[1]; y < hi[1]; y++)
            for (int z = lo[2]; z < hi[2]; z++)
                for (int x = lo[0]; x < hi[0]; x++) if (!cube.test(new int[] {x, y, z})) return false;
        return true;
    }

    private static VoxelShape box(double x0, double y0, double z0, double x1, double y1, double z1) {
        return Shapes.box(x0 / SIZE, y0 / SIZE, z0 / SIZE, x1 / SIZE, y1 / SIZE, z1 / SIZE);
    }

    private Saved save() {
        List<Piece> palette = new ArrayList<>();
        int[] packed = new int[CELLS / 4];
        for (int i = 0; i < CELLS; i++) {
            if (cells[i] == null) continue;
            int id = palette.indexOf(cells[i]);
            if (id < 0) {
                id = palette.size();
                palette.add(cells[i]);
            }
            packed[i / 4] |= (id + 1) << (8 * (i % 4)); // 0 means empty
        }
        return new Saved(palette, IntStream.of(packed));
    }

    private static PieceGrid load(Saved saved) {
        int[] packed = saved.cells.toArray();
        Piece[] cells = new Piece[CELLS];
        for (int i = 0; i < CELLS && i / 4 < packed.length; i++) {
            int id = (packed[i / 4] >>> (8 * (i % 4))) & 0xFF;
            if (id > 0 && id <= saved.palette.size()) cells[i] = saved.palette.get(id - 1);
        }
        return new PieceGrid(cells);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof PieceGrid g && Arrays.equals(cells, g.cells);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(cells);
    }
}

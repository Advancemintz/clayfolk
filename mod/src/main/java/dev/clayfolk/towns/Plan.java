package dev.clayfolk.towns;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A building of the land below, one block for each place. The door is in the middle of the front, which is the side
 * with the highest z. Letters are turned into blocks by {@link Palette}.
 *
 * <p>{@code door} is the lower half of the doorway and {@code bed} the foot of the first bed, or null. {@code mat} is
 * where goods are laid out and {@code post} where whoever keeps the place stands, or null.
 */
public record Plan(String name, int width, int depth, int height, List<Cell> cells, Cell door, Cell bed, Cell mat, Cell post) {
    /** Letters that stand for something other than a plain block. */
    public static final char AIR = 'a', DOOR = 'D', BED = 'B', LANTERN = 'L', HANGING = 'H', FIRE = 'S', POT = 'k', CARPET = 'c', PANE = 'g', LADDER = 'J', MAT = 't', SLAB = '=';
    /** Kept clear for whoever keeps the place to stand in. */
    public static final char POST = 'K';
    /** Left as it is: the top of a door, the head of a bed. */
    public static final char KEEP = 'u';

    /** One block. {@code facing} counts quarter turns from the front: 0 looks out of the door. */
    public record Cell(int x, int y, int z, char kind, int facing) {
        /** Turned with its building, a quarter {@code turns} times, in a building this wide and deep. */
        Cell turned(int turns, int width, int depth) {
            return switch (turns & 3) {
                case 1 -> new Cell(depth - 1 - z, y, x, kind, facing + 1 & 3);
                case 2 -> new Cell(width - 1 - x, y, depth - 1 - z, kind, facing + 2 & 3);
                case 3 -> new Cell(z, y, width - 1 - x, kind, facing + 3 & 3);
                default -> this;
            };
        }
    }

    /** Across x once it is turned. */
    public int across(int turns) {
        return (turns & 1) == 0 ? width : depth;
    }

    /** Along z once it is turned. */
    public int along(int turns) {
        return (turns & 1) == 0 ? depth : width;
    }

    /** Puts a building together. A later block at the same place takes the place of an earlier one. */
    static final class Draft {
        private final Map<Long, Cell> cells = new LinkedHashMap<>();
        private Cell door, bed, mat, post;

        private static long key(int x, int y, int z) {
            return (long) (x + 512) << 40 | (long) (y + 512) << 20 | z + 512;
        }

        void put(int x, int y, int z, char kind) {
            put(x, y, z, kind, 0);
        }

        void put(int x, int y, int z, char kind, int facing) {
            Cell c = new Cell(x, y, z, kind, facing);
            cells.put(key(x, y, z), c);
            if (kind == DOOR && door == null) door = c;
            if (kind == BED && bed == null) bed = c;
            if (kind == MAT) mat = c;
            if (kind == POST) post = c;
        }

        char at(int x, int y, int z) {
            Cell c = cells.get(key(x, y, z));
            return c == null ? 0 : c.kind;
        }

        /** A flat ring, or a disk if {@code from} is below 0: every block whose middle is that far from the middle. */
        void ring(double cx, double cz, int y, double from, double to, char kind) {
            for (int x = (int) Math.floor(cx - to); x <= Math.ceil(cx + to); x++) {
                for (int z = (int) Math.floor(cz - to); z <= Math.ceil(cz + to); z++) {
                    double d = Math.hypot(x - cx, z - cz);
                    if (d > from && d <= to) put(x, y, z, kind);
                }
            }
        }

        /** Bottom first, and in each layer from the middle out, so that a building grows the way a pot does. */
        Plan done(String name) {
            int x0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE, top = 0;
            for (Cell c : cells.values()) {
                x0 = Math.min(x0, c.x);
                z0 = Math.min(z0, c.z);
                x1 = Math.max(x1, c.x);
                z1 = Math.max(z1, c.z);
                top = Math.max(top, c.y);
            }
            int w = x1 - x0 + 1, d = z1 - z0 + 1, fx = x0, fz = z0;
            double mx = (x0 + x1) / 2.0, mz = (z0 + z1) / 2.0;
            List<Cell> all = new ArrayList<>(cells.values());
            // Air goes first in its layer: what is dug away must not take a wall with it. What hangs on a wall or stands on a floor goes last.
            all.sort(Comparator.<Cell>comparingInt(c -> c.y).thenComparingInt(c -> c.kind == AIR || c.kind == POST ? 0 : fitting(c.kind) ? 2 : 1).thenComparingDouble(c -> Math.hypot(c.x - mx, c.z - mz)));
            List<Cell> moved = new ArrayList<>(all.size());
            for (Cell c : all) moved.add(new Cell(c.x - fx, c.y, c.z - fz, c.kind, c.facing));
            return new Plan(name, w, d, top + 1, List.copyOf(moved), move(door, fx, fz), move(bed, fx, fz), move(mat, fx, fz), move(post, fx, fz));
        }

        private static boolean fitting(char kind) {
            return kind == DOOR || kind == BED || kind == LANTERN || kind == HANGING || kind == FIRE || kind == POT || kind == CARPET || kind == PANE || kind == LADDER || kind == MAT || kind == KEEP;
        }

        private static Cell move(Cell c, int fx, int fz) {
            return c == null ? null : new Cell(c.x - fx, c.y, c.z - fz, c.kind, c.facing);
        }
    }
}

package dev.clayfolk.city;

import dev.clayfolk.mini.Shape;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/** The one great building of a great city, a different one for each faction. In the core's order. */
public enum Marvel {
    /** A tower with a great copper bell, rung when the city is attacked. */
    BELL("copper", Items.COPPER_INGOT, 20, 20),
    /** A striped tower with a light that can be seen from far away. */
    LIGHTHOUSE("glowstone", Items.GLOWSTONE_DUST, 20, 20),
    /** A round arena with rows of seats. */
    COLOSSEUM("gold", Items.GOLD_INGOT, 32, 32),
    /** A hall of books with columns in front. */
    LIBRARY("books", Items.BOOK, 28, 24);

    private static final String PLAN = "wonder/";

    /** What the core calls the rare thing it takes, and what a player gives. */
    public final String good;
    public final Item gift;
    /** In pieces. */
    private final int width, depth;

    Marvel(String good, Item gift, int width, int depth) {
        this.good = good;
        this.gift = gift;
        this.width = width;
        this.depth = depth;
    }

    static boolean is(String plan) {
        return plan.startsWith(PLAN);
    }

    public static Marvel named(String name) {
        return valueOf(name.toUpperCase(Locale.ROOT));
    }

    static Marvel of(String plan) {
        return named(plan.substring(PLAN.length()));
    }

    String plan() {
        return PLAN + id();
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Pieces by place. A later one replaces an earlier one, and '.' leaves it empty. */
    private static final class Sheet {
        final int w, d;
        final List<Blueprint.Part[][]> layers = new ArrayList<>();

        Sheet(int w, int d) {
            this.w = w;
            this.d = d;
        }

        void put(int x, int y, int z, char kind) {
            put(x, y, z, kind, null);
        }

        /** Without a shape it is whatever that kind usually is. */
        void put(int x, int y, int z, char kind, Shape shape) {
            if (x < 0 || z < 0 || y < 0 || x >= w || z >= d) return;
            while (layers.size() <= y) layers.add(new Blueprint.Part[d][w]);
            layers.get(y)[z][x] = kind == '.' ? null : shape == null ? new Blueprint.Part(x, y, z, kind) : new Blueprint.Part(x, y, z, kind, shape);
        }

        /** Steps around a rectangle, rising inwards on all four sides. */
        void steps(int x0, int z0, int x1, int z1, int y, char kind) {
            for (int z = z0; z <= z1; z++) {
                put(x0, y, z, kind, Shape.STAIR_EAST);
                put(x1, y, z, kind, Shape.STAIR_WEST);
            }
            for (int x = x0; x <= x1; x++) {
                put(x, y, z0, kind, Shape.STAIR_SOUTH);
                put(x, y, z1, kind, Shape.STAIR_NORTH);
            }
        }

        /** The same around a circle. */
        void steps(int y, double from, double to, char kind, boolean inwards) {
            for (int z = 0; z < d; z++) {
                for (int x = 0; x < w; x++) {
                    double dx = x + 0.5 - w / 2.0, dz = z + 0.5 - d / 2.0, r = Math.hypot(dx, dz);
                    if (r < from || r >= to) continue;
                    boolean sideways = Math.abs(dx) > Math.abs(dz), more = (sideways ? dx : dz) > 0 != inwards;
                    put(x, y, z, kind, sideways ? more ? Shape.STAIR_EAST : Shape.STAIR_WEST : more ? Shape.STAIR_SOUTH : Shape.STAIR_NORTH);
                }
            }
        }

        /** Glass in a wall along x, or else along z. */
        void glass(int x0, int y0, int z0, int x1, int y1, int z1, boolean alongX) {
            for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) put(x, y, z, 'g', alongX ? Shape.PANE_NORTH : Shape.PANE_EAST);
        }

        /** Both ends included. */
        void box(int x0, int y0, int z0, int x1, int y1, int z1, char kind) {
            for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) put(x, y, z, kind);
        }

        /** The sides of a box, without floor or ceiling. */
        void walls(int x0, int y0, int z0, int x1, int y1, int z1, char kind) {
            box(x0, y0, z0, x1, y1, z0, kind);
            box(x0, y0, z1, x1, y1, z1, kind);
            box(x0, y0, z0, x0, y1, z1, kind);
            box(x1, y0, z0, x1, y1, z1, kind);
        }

        /** Everything between two distances from the middle. */
        void ring(int y, double from, double to, char kind) {
            for (int z = 0; z < d; z++) {
                for (int x = 0; x < w; x++) {
                    double r = Math.hypot(x + 0.5 - w / 2.0, z + 0.5 - d / 2.0);
                    if (r >= from && r < to) put(x, y, z, kind);
                }
            }
        }

        Blueprint finish() {
            List<Blueprint.Part> parts = new ArrayList<>();
            for (int y = 0; y < layers.size(); y++) {
                for (int z = 0; z < d; z++) for (int x = 0; x < w; x++) if (layers.get(y)[z][x] != null) parts.add(layers.get(y)[z][x]);
            }
            return new Blueprint(w, d, layers.size(), List.copyOf(parts), List.of(), false);
        }
    }

    Blueprint draw() {
        Sheet s = new Sheet(width, depth);
        switch (this) {
            case BELL -> bell(s);
            case LIGHTHOUSE -> lighthouse(s);
            case COLOSSEUM -> colosseum(s);
            case LIBRARY -> library(s);
        }
        return s.finish();
    }

    private static void bell(Sheet s) {
        int top = 24;
        s.box(1, 0, 1, 18, 0, 18, 'b');
        s.steps(1, 1, 18, 18, 0, 'b');
        s.box(2, 1, 2, 17, 1, 17, 'b');
        s.steps(2, 2, 17, 17, 1, 'b');
        s.box(3, 2, 3, 16, 2, 16, 'f');
        s.walls(3, 2, 3, 16, top - 1, 16, 'w');
        for (int y = 2; y < top; y++) for (int x : new int[] {3, 16}) for (int z : new int[] {3, 16}) s.put(x, y, z, 'l');
        // Bands, and tall windows between them.
        for (int y : new int[] {9, 16, top - 1}) s.walls(2, y, 2, 17, y, 17, y == top - 1 ? 'r' : 'b');
        for (int y : new int[] {11, 12, 13, 18, 19, 20}) {
            for (int k : new int[] {6, 7, 12, 13}) {
                s.glass(k, y, 3, k, y, 3, true);
                s.glass(k, y, 16, k, y, 16, true);
                s.glass(3, y, k, 3, y, k, false);
                s.glass(16, y, k, 16, y, k, false);
            }
        }
        s.box(3, top, 3, 16, top, 16, 'f');
        s.walls(2, top, 2, 17, top, 17, 'r');
        // The belfry is open on all sides.
        for (int x : new int[] {3, 15}) for (int z : new int[] {3, 15}) s.box(x, top + 1, z, x + 1, top + 10, z + 1, 'l');
        for (int k = 5; k < 15; k++) {
            for (int e : new int[] {3, 16}) {
                s.put(k, top + 1, e, 'p');
                s.put(e, top + 1, k, 'p');
                s.put(k, top + 2, e, 's');
                s.put(e, top + 2, k, 's');
            }
        }
        // The bell, wide at the mouth, hanging from a beam.
        double[] out = {4.6, 4.1, 3.6, 3.3, 3.1, 2.3};
        for (int i = 0; i < out.length; i++) s.ring(top + 3 + i, i == out.length - 1 ? 0 : out[i] - 1.1, out[i], 'C');
        s.box(9, top + 2, 9, 10, top + 4, 10, 'G');
        s.box(9, top + 5, 9, 10, top + 7, 10, 'p');
        s.box(3, top + 9, 9, 16, top + 9, 10, 'l');
        s.walls(3, top + 10, 3, 16, top + 10, 16, 'l');
        for (int i = 0; i < 8; i++) {
            s.steps(2 + i, 2 + i, 17 - i, 17 - i, top + 11 + i, 'r');
            s.walls(Math.min(9, 3 + i), top + 11 + i, Math.min(9, 3 + i), Math.max(10, 16 - i), top + 11 + i, Math.max(10, 16 - i), 'r');
        }
        s.box(9, top + 19, 9, 10, top + 20, 10, 'C');
        door(s, 9, 2, 16, 18, 16);
    }

    private static void lighthouse(Sheet s) {
        int top = 36;
        s.ring(0, 0, 9.9, 'b');
        s.steps(0, 9, 9.9, 'b', true);
        s.ring(1, 0, 9, 'b');
        s.steps(1, 7.9, 9, 'b', true);
        for (int y = 2; y < top; y++) {
            double r = 7.6 - 2.2 * y / top;
            s.ring(y, r - 1.2, r, y / 6 % 2 == 0 ? 'i' : 'w');
        }
        s.ring(2, 0, 6, 'f');
        for (int y = 8; y < top - 3; y += 6) {
            for (int k = 0; k < 2; k++) {
                for (int e = 0; e < 20; e++) {
                    // Whichever pieces of these two rows are wall.
                    for (int[] at : new int[][] {{9 + k, e}, {e, 9 + k}}) {
                        double r = Math.hypot(at[0] + 0.5 - 10, at[1] + 0.5 - 10), wall = 7.6 - 2.2 * (y + 1) / top;
                        if (r >= wall - 1.4 && r < wall) for (int h = 0; h < 2; h++) if (y / 12 % 2 == 0 == (at[0] == 9 + k)) s.put(at[0], y + h, at[1], 'g', at[0] == 9 + k ? Shape.PANE_NORTH : Shape.PANE_EAST);
                    }
                }
            }
        }
        s.ring(top - 1, 5, 7.2, 'b');
        s.ring(top, 0, 8.4, 'r');
        s.ring(top + 1, 7.3, 8.4, 'p');
        s.ring(top + 2, 7.3, 8.4, 's');
        for (int y = top + 1; y < top + 8; y++) {
            s.ring(y, 3.4, 4.6, y == top + 1 || y == top + 7 ? 'l' : 'g');
        }
        s.box(9, top + 1, 9, 10, top + 2, 10, 'b');
        s.box(8, top + 3, 8, 11, top + 5, 11, 'L');
        double[] roof = {6.2, 5.2, 4.2, 3.2, 2.2, 1.2};
        for (int i = 0; i < roof.length; i++) {
            s.ring(top + 8 + i, 0, roof[i], 'r');
            if (i < 5) s.steps(top + 8 + i, roof[i + 1], roof[i], 'r', true);
        }
        s.box(9, top + 14, 9, 10, top + 15, 10, 'p');
        door(s, 9, 2, 14, 18, 16);
    }

    private static void colosseum(Sheet s) {
        double mid = 16;
        s.ring(0, 0, 16, 'b');
        s.ring(1, 0, 8.5, 'o');
        for (int y = 1; y < 15; y++) {
            boolean ledge = y == 5 || y == 10 || y == 14;
            s.ring(y, 13.8, ledge ? 16 : 15.3, ledge ? 'b' : 'w');
            // The seats, lower towards the middle.
            double r = 8.5 + y * 0.6;
            if (y < 9) s.ring(y, r, 13.8, 'b');
            if (y < 9) s.steps(y, r, r + 1.1, 'f', false);
        }
        // Arches in three rows, with pillars between them.
        for (int z = 0; z < 32; z++) {
            for (int x = 0; x < 32; x++) {
                double dx = x + 0.5 - mid, dz = z + 0.5 - mid, r = Math.hypot(dx, dz);
                if (r < 13.8) continue;
                double turn = (Math.atan2(dz, dx) / (Math.PI * 2) + 1) * 20 % 1, off = Math.abs(turn - 0.5);
                if (r >= 15.3) {
                    if (r < 16 && off > 0.36) for (int y = 1; y < 14; y++) s.put(x, y, z, 'b');
                    continue;
                }
                for (int from : new int[] {1, 6, 11}) {
                    int high = from == 11 ? 2 : 4;
                    for (int h = 0; h < high; h++) if (off < (h == high - 1 ? 0.12 : 0.24)) s.put(x, from + h, z, from == 1 || r > 14.6 ? '.' : 'k');
                }
            }
        }
        // Behind the lowest arches it is dark, under the seats.
        for (int y = 1; y < 5; y++) s.ring(y, 13, 13.8, 'k');
        for (int k = 0; k < 20; k += 2) {
            double a = Math.PI * 2 * k / 20;
            int x = (int) Math.floor(mid + Math.cos(a) * 14.5), z = (int) Math.floor(mid + Math.sin(a) * 14.5);
            s.put(x, 15, z, 'l');
            s.put(x, 16, z, 'l');
            s.put(x, 17, z, k % 4 == 0 ? 'G' : 'c');
        }
        // A way in at each end.
        for (int z = 0; z < 32; z++) {
            if (Math.abs(z + 0.5 - mid) < 8) continue;
            for (int x = 14; x < 18; x++) for (int y = 1; y < 6; y++) s.put(x, y, z, y == 5 ? 'b' : x == 14 || x == 17 ? 'l' : '.');
        }
        for (int x = 14; x < 18; x++) for (int z : new int[] {0, 31}) s.put(x, 5, z, 'G');
    }

    private static void library(Sheet s) {
        for (int i = 0; i < 3; i++) {
            s.box(i, i, i, 27 - i, i, 23 - i, 'b');
            s.steps(i, i, 27 - i, 23 - i, i, 'b');
        }
        int f = 3, high = 13;
        s.walls(3, f, 3, 24, high, 17, 'w');
        s.box(4, f - 1, 4, 23, f - 1, 16, 'f');
        // Shelves inside, seen through tall windows.
        for (int x : new int[] {4, 23}) s.box(x, f, 5, x, f + 7, 15, 'B');
        s.box(5, f, 4, 22, f + 7, 4, 'B');
        for (int x : new int[] {8, 18}) s.box(x, f, 8, x + 1, f + 4, 13, 'B');
        for (int k = 5; k < 16; k += 4) for (int x : new int[] {3, 24}) s.glass(x, f + 2, k, x, f + 7, k + 1, false);
        for (int k = 5; k < 23; k += 4) s.glass(k, f + 2, 3, k + 1, f + 7, 3, true);
        for (int x : new int[] {5, 21}) s.glass(x, f + 2, 17, x + 1, f + 7, 17, true);
        for (int x : new int[] {3, 24}) for (int z : new int[] {3, 17}) s.box(x, f, z, x, high, z, 'l');
        s.box(13, f + 5, 10, 14, f + 5, 11, 'L');
        s.box(13, f + 6, 10, 13, high, 10, 'p');
        // The columns in front.
        for (int x = 3; x < 25; x += 4) {
            s.box(x, f, 19, x + 1, high - 1, 20, 'i');
            s.box(x - (x > 3 ? 1 : 0), f, 19, x + 1, f, 20, 'b');
            s.box(x - (x > 3 ? 1 : 0), high - 1, 19, x + 1, high - 1, 20, 'G');
        }
        s.box(2, high + 1, 2, 25, high + 1, 21, 'b');
        s.box(3, high + 2, 21, 24, high + 2, 21, 'n');
        // A gable towards the front, and a roof that steps up to the ridge.
        for (int i = 0; i < 6; i++) {
            int y = high + 2 + i, x0 = 2 + i * 2, x1 = 25 - i * 2;
            s.box(x0 + 1, y, 2, x0 + 1, y, 21, 'r');
            s.box(x1 - 1, y, 2, x1 - 1, y, 21, 'r');
            for (int z = 2; z < 22; z++) {
                s.put(x0, y, z, 'r', Shape.STAIR_EAST);
                s.put(x1, y, z, 'r', Shape.STAIR_WEST);
            }
            for (int z : new int[] {3, 20}) if (x0 + 2 <= x1 - 2) s.box(x0 + 2, y, z, x1 - 2, y, z, 'i');
        }
        s.box(13, high + 4, 20, 14, high + 5, 20, 'G');
        s.box(13, high + 8, 2, 14, high + 8, 21, 'r');
        door(s, 13, 3, 17, 17, 17);
    }

    /** An opening two wide and three high, through everything from {@code z0} to {@code z1}, with open doors at {@code hung}. */
    private static void door(Sheet s, int x, int y, int z0, int z1, int hung) {
        int from = y == 2 ? 3 : y;
        s.box(x, from, z0, x + 1, from + 2, z1, '.');
        for (int h = 0; h < 3; h++) {
            s.put(x, from + h, hung, 'f', Shape.DOOR_WEST);
            s.put(x + 1, from + h, hung, 'f', Shape.DOOR_EAST);
        }
    }
}

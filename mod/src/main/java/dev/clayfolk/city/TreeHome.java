package dev.clayfolk.city;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import net.minecraft.resources.Identifier;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;

/**
 * Plans for homes in and on trees. Every tree is different, so these are worked
 * out from a few numbers, which are also the building's name in the save file.
 * The trunk stands in the middle, with one block free on each side of it, and
 * the way up is in front. {@code gates} are the gaps in the rail that
 * {@link Bridges} start from, each a side and how far along it.
 */
record TreeHome(Kind kind, int level, int wide, String wood, Map<TreeHome.Side, Integer> gates) {
    TreeHome(Kind kind, int level, int wide, String wood) {
        this(kind, level, wide, wood, Map.of());
    }

    /** The sides of a deck. The house or tent is at the back. */
    enum Side {
        LEFT, RIGHT, FRONT;

        private char key() {
            return Character.toLowerCase(name().charAt(0));
        }
    }

    enum Kind {
        /** A room carved out of the foot of the trunk, with a loft. */
        HOLLOW,
        /** A house among the lowest leaves, and three ways up to it. */
        LADDER, STAIRS, STRING,
        /** A deck on top of the leaves, up a long string. */
        LOOKOUT,
        /** A house on top of the leaves of a bent tree, up a string. The trunk is somewhere else, see {@link Crowns}. */
        CROWN;

        /** Whether it stands on the leaves instead of around the trunk. */
        boolean above() {
            return this == LOOKOUT || this == CROWN;
        }

        String key() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** Pieces from the edge to the trunk. */
    private static final int M = 4;
    private static final String START = "tree/";

    static boolean is(String plan) {
        return plan.startsWith(START);
    }

    static TreeHome of(String plan) {
        String[] p = plan.split("/", 5), end = p[4].split("\\+", 2);
        Map<Side, Integer> gates = new EnumMap<>(Side.class);
        if (end.length > 1) {
            for (String g : end[1].split("\\+")) for (Side side : Side.values()) if (side.key() == g.charAt(0)) gates.put(side, Integer.parseInt(g.substring(1)));
        }
        return new TreeHome(Kind.valueOf(p[1].toUpperCase(java.util.Locale.ROOT)), Integer.parseInt(p[2]), Integer.parseInt(p[3]), end[0], gates);
    }

    String plan() {
        StringBuilder s = new StringBuilder(START + kind.key() + "/" + level + "/" + wide + "/" + wood);
        for (Side side : Side.values()) if (gates.containsKey(side)) s.append('+').append(side.key()).append(gates.get(side));
        return s.toString();
    }

    Block trunk() {
        return BuiltInRegistries.BLOCK.getValue(Identifier.parse(wood));
    }

    /** Whether a block of the plan, counted from its corner, is part of the trunk. */
    boolean inTrunk(int x, int z) {
        return x >= 1 && x <= wide && z >= 1 && z <= wide;
    }

    // ---- Gaps in the rail ----

    /** Where the gap on this side is, or -1. */
    int gate(Side side) {
        return gates.getOrDefault(side, -1);
    }

    /** The same home with one more gap. */
    TreeHome open(Side side, int at) {
        Map<Side, Integer> all = new EnumMap<>(Side.class);
        all.putAll(gates);
        all.put(side, at);
        return new TreeHome(kind, level, wide, wood, all);
    }

    /** Where on a side there can be one, two pieces wide with a post on each side of it, clear of the house and of the way up. */
    List<Integer> places(Side side) {
        int n = size(), mid = n / 2;
        return IntStream.rangeClosed(side == Side.FRONT ? 2 : M + 2, n - 2).filter(i -> side != Side.FRONT || Math.abs(i - mid) >= 2).boxed().toList();
    }

    /** The middle of a gap, {@code in} pieces in from the edge. */
    Vec3 gate(Side side, int at, double in) {
        return switch (side) {
            case LEFT -> new Vec3(in, deck(), at);
            case RIGHT -> new Vec3(size() - in, deck(), at);
            case FRONT -> new Vec3(at, deck(), size() - in);
        };
    }

    /** From where they look out to a gap. */
    List<Vec3> way(Side side, int at) {
        double row = size() - 1.6;
        Vec3 view = new Vec3(2.5, deck(), row), out = gate(side, at, 0);
        return switch (side) {
            case LEFT -> List.of(view, new Vec3(2.5, deck(), at), out);
            case RIGHT -> List.of(view, new Vec3(size() - 2, deck(), row), new Vec3(size() - 2, deck(), at), out);
            case FRONT -> List.of(view, new Vec3(at, deck(), row), out);
        };
    }

    /** How high people stand on the deck, in pieces. */
    private int deck() {
        return kind.above() ? level * 4 + 1 : level * 4;
    }

    /** Opens the rail, with a taller post on each side of the gap. */
    private void open(Sheet s) {
        gates.forEach((side, at) -> {
            for (int k = at - 2; k <= at + 1; k++) {
                int x = side == Side.LEFT ? 0 : side == Side.RIGHT ? size() - 1 : k, z = side == Side.FRONT ? size() - 1 : k;
                if (k == at - 2 || k == at + 1) for (int y = 0; y < 2; y++) s.put(x, deck() + y, z, 'p');
                else s.parts.removeIf(p -> p.x() == x && p.z() == z && (p.y() == deck() || p.y() == deck() + 1));
            }
        });
    }

    // ---- Drawing them ----

    /** Pieces across the trunk, and across everything. */
    private int trunkWidth() {
        return wide * 4;
    }

    private int size() {
        return trunkWidth() + 2 * M;
    }

    Blueprint draw() {
        Sheet s = new Sheet();
        switch (kind) {
            case HOLLOW -> hollow(s);
            case LOOKOUT -> lookout(s);
            case CROWN -> crown(s);
            default -> house(s);
        }
        open(s);
        // Lowest first, as with every building.
        s.parts.sort(Comparator.comparingInt(Blueprint.Part::y));
        int high = s.parts.stream().mapToInt(Blueprint.Part::y).max().orElse(0) + 1;
        return new Blueprint(size(), size(), high, List.copyOf(s.parts), List.copyOf(s.way), kind != Kind.HOLLOW);
    }

    private static final class Sheet {
        final List<Blueprint.Part> parts = new ArrayList<>();
        final List<Vec3> way = new ArrayList<>();

        /** The first piece put somewhere stays. */
        void put(int x, int y, int z, char kind) {
            for (Blueprint.Part p : parts) if (p.x() == x && p.y() == y && p.z() == z) return;
            parts.add(new Blueprint.Part(x, y, z, kind));
        }

        void go(double x, double y, double z) {
            way.add(new Vec3(x, y, z));
        }
    }

    private void hollow(Sheet s) {
        int t = trunkWidth(), lo = M, hi = M + t - 1, mid = M + t / 2;
        for (int y = 0; y < 8; y++) {
            for (int x = lo; x <= hi; x++) {
                for (int z = lo; z <= hi; z++) {
                    boolean shell = x == lo || x == hi || z == lo || z == hi, middle = x == mid - 1 || x == mid, side = z == mid - 1 || z == mid;
                    if (!shell) {
                        // The loft, with a hole to climb through at the back.
                        if (y == 3 && !(x == hi - 1 && z == lo + 1)) s.put(x, y, z, 'f');
                    } else if (z == hi && middle && y < 3) {
                        continue; // the door
                    } else if (y == 5 && (z == hi && middle || (x == lo || x == hi) && side)) {
                        s.put(x, y, z, 'g');
                    } else {
                        s.put(x, y, z, 't');
                    }
                }
            }
        }
        // A porch.
        for (int x = mid - 2; x <= mid + 1; x++) for (int z = hi + 1; z <= hi + 2; z++) s.put(x, 3, z, 'r');
        for (int y = 0; y < 3; y++) for (int x : new int[] {mid - 2, mid + 1}) s.put(x, y, hi + 2, 'p');
        s.go(mid, 0, hi + 2);
        s.go(mid, 0, hi - 0.5);
    }

    /** The floor is just below the lowest leaves, so that the house is among them. */
    private void house(Sheet s) {
        int t = trunkWidth(), n = size(), hi = M + t - 1, f = level * 4 - 1, mid = M + t / 2;
        // Ring positions the stairs go through just below the floor, which is open there.
        int side = t + 1, around = side * 4, end = side * 2 + 3, steps = 2 * f + 1;
        List<int[]> open = new ArrayList<>();
        if (kind == Kind.STAIRS) {
            for (int i = 0; i <= steps; i++) {
                int[] at = ring(end - steps + i, side, 0);
                s.put(at[0], i / 2, at[1], (i & 1) == 0 ? 's' : 'f');
                if (i / 2 < f && i / 2 > f - 4) open.add(at);
            }
        } else {
            open.add(new int[] {mid, hi + 2});
            if (kind == Kind.STRING) open.add(new int[] {mid, hi + 3});
            for (int y = 0; y <= f; y++) {
                if (kind == Kind.STRING) {
                    s.put(mid, y, hi + 2, 'q');
                    continue;
                }
                s.put(mid, y, hi + 1, 's');
                s.put(mid - 1, y, hi + 1, 'p');
                s.put(mid + 1, y, hi + 1, 'p');
            }
            if (kind == Kind.STRING) {
                // It hangs from a beam.
                for (int y = f + 1; y <= f + 3; y++) s.put(mid, y, hi + 2, 'q');
                for (int z = hi + 1; z <= hi + 2; z++) s.put(mid, f + 4, z, 'l');
            }
            // Beams that hold up the floor.
            for (int x = M - 1; x <= hi + 1; x++) {
                for (int z = M - 1; z <= hi + 1; z++) if ((x < M || x > hi || z < M || z > hi) && !(z > hi && Math.abs(x - mid) < 2)) s.put(x, f - 1, z, 'l');
            }
        }
        for (int x = 0; x < n; x++) {
            for (int z = 0; z < n; z++) {
                int px = x, pz = z;
                if (x >= M && x <= hi && z >= M && z <= hi || open.stream().anyMatch(o -> o[0] == px && o[1] == pz)) continue;
                s.put(x, f, z, 'f');
            }
        }
        // The house itself is behind the trunk.
        cabin(s, f);
        rail(s, f + 1, M);
        for (int x = mid - 1; x <= mid; x++) for (int y = f - 1; y >= f - 2; y--) s.put(x, y, n - 1, 'c');

        if (kind == Kind.STAIRS) {
            // Round to where they begin, one cell further out, whichever way is shorter.
            int first = Math.floorMod(end - steps, around), out = side + 2, all = out * 4;
            int begin = first / side * out + first % side + 1, front = out * 5 / 2, go = Math.floorMod(begin - front, all);
            if (go > all / 2) go -= all;
            for (int k = 0; k <= Math.abs(go); k++) {
                int[] at = ring(front + k * Integer.signum(go), out, 1);
                s.go(at[0] + 0.5, 0, at[1] + 0.5);
            }
            for (int i = 0; i <= steps; i++) {
                int[] at = ring(end - steps + i, side, 0);
                s.go(at[0] + 0.5, i / 2 + ((i & 1) == 0 ? 0.5 : 1), at[1] + 0.5);
            }
        } else {
            double z = hi + (kind == Kind.STRING ? 3.3 : 2.5);
            s.go(mid + 0.5, 0, z);
            s.go(mid + 0.5, f + 1, z);
        }
        s.go(2.5, f + 1, hi + 3.4);
        s.go(2.5, f + 1, 2);
    }

    /** At the back of the deck, with a door on each side. {@code f} is the floor. */
    private void cabin(Sheet s, int f) {
        int n = size(), mid = n / 2;
        for (int y = f + 1; y <= f + 3; y++) {
            for (int x = 1; x <= n - 2; x++) {
                for (int z = 0; z <= 3; z++) {
                    boolean ends = x == 1 || x == n - 2, front = z == 0 || z == 3;
                    if (!ends && !front || z == 3 && y < f + 3 && (x == 2 || x == n - 3)) continue;
                    boolean window = y == f + 2 && (z == 0 && (x == mid - 2 || x == mid + 1) || ends && z == 1);
                    s.put(x, y, z, window ? 'g' : ends && front ? 'l' : 'w');
                }
            }
        }
        for (int x = 0; x < n; x++) for (int z = 0; z <= 3; z++) s.put(x, f + 4, z, 'r');
    }

    /** A small house at the back of a deck, and the string in front of it. */
    private void crown(Sheet s) {
        int n = size(), f = level * 4, mid = n / 2, z0 = n - 3;
        for (int y = 0; y <= f + 3; y++) s.put(mid, y, z0, 'q');
        for (int x = 0; x < n; x++) for (int z = 0; z < n; z++) if (x != mid || z != z0 && z != z0 + 1) s.put(x, f, z, 'f');
        cabin(s, f);
        for (int z = 4; z <= z0; z++) s.put(mid, f + 4, z, 'l');
        rail(s, f + 1, M);
        s.go(mid + 0.5, 0, z0 + 1.3);
        s.go(mid + 0.5, f + 1, z0 + 1.3);
        s.go(2.5, f + 1, n - 2);
        s.go(2.5, f + 1, 2);
    }

    /** Cells around the trunk, clockwise from the back left, {@code off} further out than right against it. */
    private static int[] ring(int at, int side, int off) {
        int j = Math.floorMod(at, side * 4), k = j % side, lo = M - 1 - off, hi = lo + side;
        return switch (j / side) {
            case 0 -> new int[] {lo + k, lo};
            case 1 -> new int[] {hi, lo + k};
            case 2 -> new int[] {hi - k, hi};
            default -> new int[] {lo, hi - k};
        };
    }

    /** A fence round the deck, from {@code from} to the front. */
    private void rail(Sheet s, int y, int from) {
        int n = size();
        for (int z = from; z < n; z++) for (int x : new int[] {0, n - 1}) s.put(x, y, z, 'p');
        for (int x = 0; x < n; x++) s.put(x, y, n - 1, 'p');
        for (int x : new int[] {0, n - 1}) s.put(x, y + 1, n - 1, 'p');
    }

    private void lookout(Sheet s) {
        int n = size(), f = level * 4, mid = n / 2, z0 = n - 3;
        for (int y = 0; y <= f + 3; y++) s.put(mid, y, z0, 'q');
        for (int x = 0; x < n; x++) for (int z = 0; z < n; z++) if (x != mid || z != z0 && z != z0 + 1) s.put(x, f, z, 'f');
        // A tent at the back, and the beam the string hangs from.
        for (int y = f + 1; y <= f + 3; y++) {
            for (int x = 1; x <= n - 2; x++) s.put(x, y, 0, 'c');
            for (int x : new int[] {1, n - 2}) s.put(x, y, 4, 'l');
        }
        for (int x = 1; x <= n - 2; x++) for (int z = 0; z <= 4; z++) s.put(x, f + 4, z, 'c');
        for (int z = 5; z <= z0; z++) s.put(mid, f + 4, z, 'l');
        rail(s, f + 1, 0);
        // A flag, to be seen from afar.
        for (int y = f + 1; y <= f + 8; y++) s.put(n - 1, y, n - 1, y == f + 1 ? 'l' : 'p');
        for (int y = f + 7; y <= f + 8; y++) for (int x = n - 4; x < n - 1; x++) s.put(x, y, n - 1, 'c');
        s.go(mid + 0.5, 0, z0 + 1.3);
        s.go(mid + 0.5, f + 1, z0 + 1.3);
        s.go(2.5, f + 1, n - 2);
        s.go(2.5, f + 1, 2);
    }
}

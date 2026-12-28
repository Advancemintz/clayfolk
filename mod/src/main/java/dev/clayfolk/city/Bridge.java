package dev.clayfolk.city;

import dev.clayfolk.mini.Shape;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;

/**
 * Plans for bridges between tree homes: boards two pieces wide with a rail on
 * each side. A short one has a fence and is level, and a long one hangs from
 * ropes. As with {@link TreeHome}, a few numbers are the building's name in the
 * save file. All of them are in pieces from its corner.
 *
 * @param alongX which way it runs, always towards higher numbers
 * @param length boards from one deck's rail to the other's, both included
 * @param from   the lower of the two pieces across at the near end, and {@code to} at the far end
 * @param low    the floor of the near deck, and {@code high} of the far one, whichever is higher
 */
record Bridge(boolean rope, boolean alongX, int start, int length, int from, int to, int low, int high) {
    private static final String START = "bridge/";

    static boolean is(String plan) {
        return plan.startsWith(START);
    }

    static Bridge of(String plan) {
        String[] p = plan.split("/");
        int[] n = new int[6];
        for (int i = 0; i < n.length; i++) n[i] = Integer.parseInt(p[i + 3]);
        return new Bridge(p[1].equals("rope"), p[2].equals("x"), n[0], n[1], n[2], n[3], n[4], n[5]);
    }

    String plan() {
        return START + (rope ? "rope/" : "plank/") + (alongX ? "x/" : "z/") + start + "/" + length + "/" + from + "/" + to + "/" + low + "/" + high;
    }

    /** How far the middle hangs down, in half pieces. No board is more than half a piece above the next. */
    private int sag() {
        return rope ? Math.clamp((length - 1 - 2 * Math.abs(high - low)) / 4, 0, length / 6) : 0;
    }

    /** The top of a board, in half pieces. The first and last lie on the decks, where the rails were. */
    int top(int i) {
        double t = i / (double) (length - 1);
        return (int) Math.round(2 * (low + (high - low) * t) - sag() * 4 * t * (1 - t)) + 1;
    }

    /** The lower of the two pieces across that this board covers. */
    int across(int i) {
        return (int) Math.round(from + (to - from) * i / (double) (length - 1));
    }

    /** The layer of pieces a board is in. */
    int layer(int i) {
        return (top(i) + 1) / 2 - 1;
    }

    /** From one end to the other, so that it grows out of the first deck. */
    List<Blueprint.Part> parts() {
        List<Blueprint.Part> out = new ArrayList<>();
        for (int i = 0; i < length; i++) {
            int at = start + i, c = across(i), y = layer(i);
            boolean end = i == 0 || i == length - 1;
            for (int k = 0; k < 2; k++) out.add(part(at, y, c + k, 's', (top(i) & 1) == 1 ? Shape.SLAB : Shape.CUBE));
            for (int side : new int[] {c - 1, c + 2}) {
                if (end) {
                    // Posts for it to hang from.
                    for (int k = 0; k < 2; k++) out.add(part(at, y + k, side, 'p', Shape.POST));
                } else if (!rope) {
                    out.add(part(at, y, side, 's', (top(i) & 1) == 1 ? Shape.SLAB : Shape.CUBE));
                    out.add(part(at, y + 1, side, 'p', Shape.POST));
                } else {
                    if (i % 3 == 0) out.add(part(at, y, side, 'q', Shape.POST));
                    // Thicker below a step, so that the rope is in one piece.
                    boolean step = layer(i - 1) > y || layer(i + 1) > y;
                    out.add(part(at, y + 1, side, 'q', step ? Shape.CUBE : Shape.SLAB));
                }
            }
        }
        return out;
    }

    private Blueprint.Part part(int along, int y, int across, char kind, Shape shape) {
        return new Blueprint.Part(alongX ? along : across, y, alongX ? across : along, kind, shape);
    }

    /** Where feet go, in pieces from the corner. */
    List<Vec3> way() {
        List<Vec3> out = new ArrayList<>();
        for (int i = 0; i < length; i++) {
            double along = start + i + 0.5, over = across(i) + 1;
            out.add(new Vec3(alongX ? along : over, top(i) / 2.0, alongX ? over : along));
        }
        return out;
    }

    Blueprint draw() {
        List<Blueprint.Part> parts = parts();
        int w = 0, d = 0, h = 0;
        for (Blueprint.Part p : parts) {
            w = Math.max(w, p.x() + 1);
            d = Math.max(d, p.z() + 1);
            h = Math.max(h, p.y() + 1);
        }
        return new Blueprint(w, d, h, List.copyOf(parts), List.of(), false);
    }
}

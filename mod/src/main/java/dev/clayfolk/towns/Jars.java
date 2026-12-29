package dev.clayfolk.towns;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The buildings of the Soft, who shape their homes as they shape themselves: round, like pots. Every one is drawn here
 * from a few numbers, and the same name always gives the same building.
 */
public final class Jars {
    private static final Map<String, Plan> ALL = new ConcurrentHashMap<>();
    /** Homes, in the order a town tries them. */
    static final String[] HOMES = {"jar", "pot", "bottle", "jar2", "pot2"};

    private Jars() {}

    public static Plan get(String name) {
        return ALL.computeIfAbsent(name, Jars::draw);
    }

    private static Plan draw(String name) {
        return switch (name) {
            case "shelter" -> shelter();
            case "jar" -> home(name, 4, 4, new double[] {3, 2}, 1, true);
            case "jar2" -> home(name, 4, 5, new double[] {3.2, 2.2}, 1, false);
            case "pot" -> home(name, 5, 3, new double[] {4.4, 3.4, 1.6}, 0, true);
            case "pot2" -> home(name, 5, 4, new double[] {4.2, 2.8}, 0, false);
            case "bottle" -> home(name, 3, 5, new double[] {2.2, 1.4, 1.4, 1.4}, 2, false);
            case "urn" -> urn();
            case "coil" -> coil();
            case "wheel" -> wheel();
            case "teapot" -> teapot();
            case "stall" -> stall();
            case "hearth" -> hearth();
            default -> throw new IllegalArgumentException("no building of the Soft called " + name);
        };
    }

    /**
     * A round body with a floor, walls that are {@code high} and stand {@code r} from the middle, and what is over them:
     * one ring for each of {@code over}, coming in to that far from the middle. The middle is at 0, 0.
     */
    private static int body(Plan.Draft d, int r, int high, double[] over) {
        d.ring(0, 0, 0, -1, r + 0.5, 'f');
        for (int y = 1; y <= high; y++) {
            d.ring(0, 0, y, r - 0.5, r + 0.5, y == 3 ? 'b' : 'w');
            d.ring(0, 0, y, -1, r - 0.5, Plan.AIR);
        }
        double last = r + 0.5;
        int y = high + 1;
        for (double in : over) {
            // A ring as wide as last time means a neck, which stands straight.
            boolean neck = in + 0.5 >= last - 0.05;
            d.ring(0, 0, y, in - 0.5, neck ? in + 0.5 : last, neck ? 'b' : 'r');
            d.ring(0, 0, y, -1, in - 0.5, Plan.AIR);
            last = in + 0.5;
            y++;
        }
        return y;
    }

    /** A way in at the front, two high, with a door, and one step of floor outside. */
    private static void doorway(Plan.Draft d, int r, boolean door) {
        for (int y = 1; y <= 2; y++) d.put(0, y, r, Plan.AIR);
        if (door) {
            d.put(0, 1, r, Plan.DOOR, 0);
            d.put(0, 2, r, Plan.KEEP);
        }
        d.put(0, 0, r + 1, 'f');
        for (int y = 1; y <= 2; y++) d.put(0, y, r + 1, Plan.AIR);
        // A lamp beside the way in, on a post.
        d.put(2, 0, r + 1, 'f');
        d.put(2, 1, r + 1, 'p');
        d.put(2, 2, r + 1, Plan.LANTERN);
    }

    private static void windows(Plan.Draft d, int r, int y) {
        d.put(-r, y, 0, Plan.PANE, 1);
        d.put(r, y, 0, Plan.PANE, 1);
        d.put(0, y, -r, Plan.PANE, 0);
    }

    /** A home: {@code lid} 0 is a flat lid with a knob, 1 a lid that lies in the neck, 2 a mouth left open with a light in it. */
    private static Plan home(String name, int r, int high, double[] over, int lid, boolean rug) {
        Plan.Draft d = new Plan.Draft();
        int y = body(d, r, high, over);
        double top = over[over.length - 1];
        if (lid == 2) {
            d.ring(0, 0, y - 1, -1, top - 0.5, Plan.SLAB);
            d.put(0, y, 0, Plan.LANTERN);
        } else {
            d.ring(0, 0, lid == 1 ? y - 1 : y, -1, top - (lid == 1 ? 0.5 : -0.5), 'r');
            d.put(0, lid == 1 ? y : y + 1, 0, 'b');
        }
        doorway(d, r, true);
        windows(d, r, 2);
        // The bed stands at the back, with its head to the wall.
        d.put(0, 1, -r + 2, Plan.BED, 2);
        d.put(r - 2, 1, -r + 2, Plan.POT);
        d.put(-r + 2, 1, -r + 2, Plan.LANTERN);
        if (rug) d.ring(0, 0, 1, -1, 1.1, Plan.CARPET);
        return d.done(name);
    }

    /** What a camp sleeps under before it has homes: half a bowl, open to the fire. */
    private static Plan shelter() {
        Plan.Draft d = new Plan.Draft();
        d.ring(0, 0, 0, -1, 2.5, 'f');
        for (int y = 1; y <= 3; y++) {
            double r = y == 3 ? 1.5 : 2;
            for (int x = -2; x <= 2; x++) {
                for (int z = -2; z <= 0; z++) {
                    double far = Math.hypot(x, z);
                    if (far > r - 0.5 && far <= r + 0.5 || y == 3 && far <= r + 0.5) d.put(x, y, z, 'w');
                    else if (far <= r - 0.5) d.put(x, y, z, Plan.AIR);
                }
            }
        }
        d.put(0, 1, 0, Plan.CARPET);
        d.put(-1, 1, -1, Plan.POT);
        return d.done("shelter");
    }

    /** A store: a squat urn with a wide mouth, and pots inside. */
    private static Plan urn() {
        Plan.Draft d = new Plan.Draft();
        int y = body(d, 5, 4, new double[] {4, 3, 3});
        d.ring(0, 0, y - 1, -1, 2.5, Plan.SLAB);
        doorway(d, 5, false);
        d.put(1, 1, 5, Plan.AIR);
        d.put(1, 2, 5, Plan.AIR);
        d.put(1, 0, 6, 'f');
        for (int[] p : new int[][] {{-3, -2}, {-2, -3}, {3, -2}, {2, -3}, {0, -4}, {-4, 0}, {4, 0}, {-3, 2}, {3, 2}}) d.put(p[0], 1, p[1], Plan.POT);
        d.put(0, 1, 0, Plan.LANTERN);
        return d.done("urn");
    }

    /** A tower of coiled clay: a ladder inside, and a place to stand at the top with a light. */
    private static Plan coil() {
        Plan.Draft d = new Plan.Draft();
        int r = 3, high = 12;
        d.ring(0, 0, 0, -1, r + 0.5, 'f');
        for (int y = 1; y <= high; y++) {
            d.ring(0, 0, y, r - 0.5, r + 0.5, 'o');
            d.ring(0, 0, y, -1, r - 0.5, Plan.AIR);
            // One band winds up around it.
            double a = y * Math.PI / 4;
            d.put((int) Math.round(Math.cos(a) * r), y, (int) Math.round(Math.sin(a) * r), 'b');
            if (y > 1) d.put(0, y, -r + 1, Plan.LADDER, 0);
        }
        d.put(0, 1, -r + 1, Plan.LADDER, 0);
        d.ring(0, 0, high + 1, -1, r + 1.5, 'f');
        d.put(0, high + 1, -r + 1, Plan.LADDER, 0);
        d.ring(0, 0, high + 2, r + 0.5, r + 1.5, 'b');
        d.ring(0, 0, high + 2, -1, r + 0.5, Plan.AIR);
        d.put(0, high + 2, 0, Plan.LANTERN);
        doorway(d, r, false);
        for (int y = 4; y <= high - 2; y += 4) windows(d, r, y);
        return d.done("coil");
    }

    /** The potter's: a wide pot open at the front, a wheel in the middle, and a bottle of a chimney at the back with a fire in it. */
    private static Plan wheel() {
        Plan.Draft d = new Plan.Draft();
        int r = 5;
        body(d, r, 4, new double[] {4.2, 2.6});
        d.ring(0, 0, 6, -1, 3.1, 'r');
        d.put(0, 7, 0, 'b');
        for (int x = -1; x <= 1; x++) {
            for (int y = 1; y <= 3; y++) {
                d.put(x, y, r, Plan.AIR);
                d.put(x, y, r + 1, Plan.AIR);
            }
            d.put(x, 0, r + 1, 'f');
        }
        windows(d, r, 2);
        // The wheel: a slab on a post, with a pot on it.
        d.put(0, 1, 0, 'p');
        d.put(0, 2, 0, Plan.SLAB);
        d.put(-2, 1, 1, Plan.POT);
        d.put(2, 1, 1, Plan.POT);
        d.put(3, 1, -2, Plan.POT);
        // The chimney stands outside the back wall and is fed from inside.
        for (int y = 0; y <= 8; y++) {
            double w = y < 5 ? 1.5 : 1;
            d.ring(0, -r - 1, y, -1, w, y == 0 ? 'f' : 'h');
        }
        d.put(0, 1, -r - 1, Plan.FIRE);
        for (int y = 2; y <= 8; y++) d.put(0, y, -r - 1, Plan.AIR);
        d.put(0, 1, -r, Plan.AIR);
        d.put(0, 2, -r, Plan.AIR);
        d.put(-3, 1, -2, Plan.LANTERN);
        d.put(0, 1, -2, Plan.POST);
        return d.done("wheel");
    }

    /** The inn: a teapot, with smoke from its spout, a handle at the other side, and beds for whoever comes by. */
    private static Plan teapot() {
        Plan.Draft d = new Plan.Draft();
        int r = 6;
        body(d, r, 5, new double[] {5.2, 4, 2.4});
        d.ring(0, 0, 9, -1, 2.9, 'r');
        d.put(0, 10, 0, 'b');
        d.put(0, 11, 0, 'b');
        doorway(d, r, true);
        windows(d, r, 2);
        d.put(-3, 2, r - 1, Plan.PANE, 0);
        d.put(3, 2, r - 1, Plan.PANE, 0);
        // The spout goes up and out to one side. The fire is in its mouth, so that is where the smoke comes from.
        int x = r + 1, y = 2;
        for (int i = 0; i <= 5; i++) {
            x = r + 1 + i / 2;
            y = 2 + i;
            for (int dz = -1; dz <= 1; dz++) for (int dy = 0; dy <= 1; dy++) d.put(x, y + dy, dz, 'w');
        }
        d.put(r + 1, 1, 0, 'w');
        d.put(x, y, 0, Plan.FIRE);
        d.put(x, y + 1, 0, Plan.AIR);
        // The handle.
        for (int hy = 2; hy <= 6; hy++) d.put(-r - 3, hy, 0, 'b');
        for (int hx = -r - 2; hx <= -r - 1; hx++) {
            d.put(hx, 1, 0, 'b');
            d.put(hx, 7, 0, 'b');
        }
        // Three beds along the back, a table of pots, and light.
        for (int bx = -3; bx <= 3; bx += 3) d.put(bx, 1, -r + 3, Plan.BED, 2);
        d.put(0, 1, 0, 'p');
        d.put(0, 2, 0, Plan.SLAB);
        d.put(-1, 1, 0, Plan.POT);
        d.put(1, 1, 0, Plan.POT);
        d.put(-4, 1, 2, Plan.LANTERN);
        d.put(4, 1, 2, Plan.LANTERN);
        d.ring(0, 2, 1, -1, 1.1, Plan.CARPET);
        d.put(0, 1, -1, Plan.POST);
        return d.done("teapot");
    }

    /** A stall: four posts, a bowl turned over for a roof, and a mat to lay goods on. */
    private static Plan stall() {
        Plan.Draft d = new Plan.Draft();
        d.ring(0, 0, 0, -1, 2.3, 'f');
        for (int[] p : new int[][] {{-1, -1}, {1, -1}, {-1, 1}, {1, 1}}) for (int y = 1; y <= 2; y++) d.put(p[0], y, p[1], 'p');
        d.ring(0, 0, 3, 1.2, 2.3, 'r');
        d.ring(0, 0, 4, -1, 1.5, 'r');
        d.put(0, 1, 0, Plan.MAT);
        d.put(0, 1, -1, Plan.POST);
        d.put(0, 2, -1, Plan.AIR);
        d.put(-2, 1, -1, Plan.POT);
        d.put(2, 1, -1, Plan.POT);
        return d.done("stall");
    }

    /** The fire in the middle of a town, in a bowl of bricks. */
    private static Plan hearth() {
        Plan.Draft d = new Plan.Draft();
        d.ring(0, 0, 0, -1, 2.3, 'h');
        d.ring(0, 0, 1, 1.2, 2.3, Plan.SLAB);
        d.ring(0, 0, 1, -1, 1.2, Plan.AIR);
        d.put(0, 1, 0, Plan.FIRE);
        // Four lamps at the edge of the square.
        for (int[] p : new int[][] {{-5, 0}, {5, 0}, {0, -5}, {0, 5}}) {
            d.put(p[0], 0, p[1], 'h');
            d.put(p[0], 1, p[1], 'p');
            d.put(p[0], 2, p[1], 'p');
            d.put(p[0], 3, p[1], Plan.LANTERN);
        }
        return d.done("hearth");
    }
}

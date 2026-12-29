package dev.clayfolk.city;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.clayfolk.mini.Shape;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.world.phys.Vec3;

/**
 * A building plan: its pieces, lowest first, with the door facing south (+z).
 * {@code way} leads from the door to where nobody can see them, if that is not
 * just inside. {@code watch} means the last but one stop has a view.
 */
public record Blueprint(int width, int depth, int height, List<Part> parts, List<Vec3> way, boolean watch) {
    /** One piece. {@code kind} is a letter that a faction turns into a material. */
    public record Part(int x, int y, int z, char kind, Shape shape) {
        public Part(int x, int y, int z, char kind) {
            this(x, y, z, kind, kind == 'p' || kind == 'q' ? Shape.POST : kind == 's' ? Shape.SLAB : Shape.CUBE);
        }

        /**
         * What a building file means by this. Signs with a direction look the way they face on the page, where the
         * back is at the top. {@code key} has the file's own letters, each a material and then a sign.
         */
        static Part read(int x, int y, int z, char c, JsonObject key) {
            if (key != null && key.has(String.valueOf(c))) {
                String s = key.get(String.valueOf(c)).getAsString();
                if (s.length() != 2 || !SIGNS.containsKey(s.charAt(1))) throw new IllegalArgumentException("a building file says " + c + " is " + s);
                return new Part(x, y, z, s.charAt(0), SIGNS.get(s.charAt(1)));
            }
            Shape shape = SIGNS.get(c);
            if (shape == null || c == '#' || c == '=' || c == '!') return new Part(x, y, z, c);
            return new Part(x, y, z, shape.kind == Shape.Kind.STAIR ? 'r' : shape.kind == Shape.Kind.PANE ? 'g' : 'f', shape);
        }
    }

    /** What the signs in building files stand for. Without a key, stairs are roof, panes glass and doors planks. */
    static final Map<Character, Shape> SIGNS = Map.ofEntries(Map.entry('#', Shape.CUBE), Map.entry('=', Shape.SLAB), Map.entry('!', Shape.POST),
            // Stairs, rising the way they point.
            Map.entry('^', Shape.STAIR_NORTH), Map.entry('>', Shape.STAIR_EAST), Map.entry('v', Shape.STAIR_SOUTH), Map.entry('<', Shape.STAIR_WEST),
            // Upside down.
            Map.entry('A', Shape.EAVE_NORTH), Map.entry(']', Shape.EAVE_EAST), Map.entry('V', Shape.EAVE_SOUTH), Map.entry('[', Shape.EAVE_WEST),
            Map.entry('-', Shape.PANE_NORTH), Map.entry('|', Shape.PANE_EAST),
            // Door leaves, along that side of their place.
            Map.entry('~', Shape.DOOR_NORTH), Map.entry('}', Shape.DOOR_EAST), Map.entry('_', Shape.DOOR_SOUTH), Map.entry('{', Shape.DOOR_WEST));

    /** Plans that have been redrawn. Buildings keep the plan they were begun with, or repairs would scramble them. */
    private static final Map<String, String> NEWER = Map.of("hut", "hut2", "tower", "tower2", "workshop", "workshop2");

    /** The plan to use for a new building of this kind. */
    static String newest(String kind) {
        return NEWER.getOrDefault(kind, kind);
    }

    /** The kind of building a plan is for, however old. */
    static String kind(String plan) {
        for (var e : NEWER.entrySet()) if (e.getValue().equals(plan)) return e.getKey();
        return plan;
    }

    private static final Map<String, Blueprint> ALL = new ConcurrentHashMap<>();

    public static Blueprint get(String name) {
        return ALL.computeIfAbsent(name, n -> TreeHome.is(n) ? TreeHome.of(n).draw() : Marvel.is(n) ? Marvel.of(n).draw() : Cradle.is(n) ? Cradle.draw() : Bridges.is(n) ? Bridges.draw(Bridges.of(n)) : Jetty.is(n) ? Jetty.of(n).draw() : read(n));
    }

    private static Blueprint read(String name) {
        try (InputStream in = Blueprint.class.getResourceAsStream("/clayfolk/buildings/" + name + ".json")) {
            if (in == null) throw new IllegalArgumentException("no building called " + name);
            JsonObject file = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            JsonArray layers = file.getAsJsonArray("layers");
            JsonObject key = file.getAsJsonObject("key");
            List<Part> parts = new ArrayList<>();
            int w = 0, d = 0;
            for (int y = 0; y < layers.size(); y++) {
                JsonArray rows = layers.get(y).getAsJsonArray();
                d = Math.max(d, rows.size());
                for (int z = 0; z < rows.size(); z++) {
                    String row = rows.get(z).getAsString();
                    w = Math.max(w, row.length());
                    for (int x = 0; x < row.length(); x++) if (row.charAt(x) != '.') parts.add(Part.read(x, y, z, row.charAt(x), key));
                }
            }
            return new Blueprint(w, d, layers.size(), List.copyOf(parts), List.of(), false);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Turned a quarter {@code turns} times, so the door can face the hearth. */
    public Part turned(Part p, int turns) {
        Shape s = p.shape.turned(turns);
        return switch (turns & 3) {
            case 1 -> new Part(depth - 1 - p.z, p.y, p.x, p.kind, s); // door faces -x
            case 2 -> new Part(width - 1 - p.x, p.y, depth - 1 - p.z, p.kind, s); // -z
            case 3 -> new Part(p.z, p.y, width - 1 - p.x, p.kind, s); // +x
            default -> p;
        };
    }

    /** The same for a place, in pieces from the corner. */
    Vec3 turned(Vec3 p, int turns) {
        return switch (turns & 3) {
            case 1 -> new Vec3(depth - p.z, p.y, p.x);
            case 2 -> new Vec3(width - p.x, p.y, depth - p.z);
            case 3 -> new Vec3(p.z, p.y, width - p.x);
            default -> p;
        };
    }

    /** Whole blocks covered, across x and z. */
    public int blocksX(int turns) {
        return ((turns & 1) == 0 ? width : depth) + 3 >> 2;
    }

    public int blocksZ(int turns) {
        return ((turns & 1) == 0 ? depth : width) + 3 >> 2;
    }
}

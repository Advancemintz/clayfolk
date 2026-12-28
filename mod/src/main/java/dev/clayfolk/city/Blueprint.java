package dev.clayfolk.city;

import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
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
    public record Part(int x, int y, int z, char kind) {}

    private static final Map<String, Blueprint> ALL = new ConcurrentHashMap<>();

    public static Blueprint get(String name) {
        return ALL.computeIfAbsent(name, n -> TreeHome.is(n) ? TreeHome.of(n).draw() : Marvel.is(n) ? Marvel.of(n).draw() : read(n));
    }

    private static Blueprint read(String name) {
        try (InputStream in = Blueprint.class.getResourceAsStream("/clayfolk/buildings/" + name + ".json")) {
            if (in == null) throw new IllegalArgumentException("no building called " + name);
            JsonArray layers = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("layers");
            List<Part> parts = new ArrayList<>();
            int w = 0, d = 0;
            for (int y = 0; y < layers.size(); y++) {
                JsonArray rows = layers.get(y).getAsJsonArray();
                d = Math.max(d, rows.size());
                for (int z = 0; z < rows.size(); z++) {
                    String row = rows.get(z).getAsString();
                    w = Math.max(w, row.length());
                    for (int x = 0; x < row.length(); x++) if (row.charAt(x) != '.') parts.add(new Part(x, y, z, row.charAt(x)));
                }
            }
            return new Blueprint(w, d, layers.size(), List.copyOf(parts), List.of(), false);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Turned a quarter {@code turns} times, so the door can face the hearth. */
    public Part turned(Part p, int turns) {
        return switch (turns & 3) {
            case 1 -> new Part(depth - 1 - p.z, p.y, p.x, p.kind); // door faces -x
            case 2 -> new Part(width - 1 - p.x, p.y, depth - 1 - p.z, p.kind); // -z
            case 3 -> new Part(p.z, p.y, width - 1 - p.x, p.kind); // +x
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

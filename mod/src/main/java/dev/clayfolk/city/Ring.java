package dev.clayfolk.city;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** A wall around a city. Columns from {@code from} up to {@code done} are standing. */
public final class Ring {
    static final Codec<Ring> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("tier").forGetter(r -> r.tier),
            Codec.INT.fieldOf("radius").forGetter(r -> r.radius),
            Wall.COLUMNS.fieldOf("columns").forGetter(r -> r.columns),
            Codec.INT.fieldOf("from").forGetter(r -> r.from),
            Codec.INT.fieldOf("done").forGetter(r -> r.done),
            SaveGuard.LONGS.optionalFieldOf("line", List.of()).forGetter(r -> r.line.stream().map(BlockPos::asLong).toList()),
            Codec.INT.listOf().optionalFieldOf("gaps", List.of()).forGetter(r -> List.copyOf(r.gaps)))
            .apply(i, (tier, radius, columns, from, done, line, gaps) -> {
                Ring r = new Ring(tier, radius, columns, from, done, line.stream().map(BlockPos::of).toList());
                r.gaps.addAll(gaps);
                return r;
            }));

    public final int tier;
    /** How far from the fire the furthest part of it is. */
    public final int radius;
    public final List<Wall.Column> columns;
    public int from, done;
    /** Where to look next for holes. Not saved. */
    int looked;
    /** Columns with a hole that the core knows of, and which it was last told of. */
    final TreeSet<Integer> gaps = new TreeSet<>();
    /** Pieces missing that were too few to tell the core of. Not saved. */
    double loose;
    /** The one last filled. Not saved. */
    int mended = -1;
    /** When to believe what the core says of them again. Not saved. */
    long told;
    private List<Gate> gates;
    /** The whole way around, with the water and cliffs that do without a wall. Empty if there are none. */
    private final List<BlockPos> line;
    private Outline outline;
    private Set<Long> shore;

    Ring(int tier, int radius, List<Wall.Column> columns, int from, int done) {
        this(tier, radius, columns, from, done, List.of());
    }

    Ring(int tier, int radius, List<Wall.Column> columns, int from, int done, List<BlockPos> line) {
        this.line = line;
        this.tier = tier;
        this.radius = radius;
        this.columns = new ArrayList<>(columns);
        this.from = from;
        this.done = Math.min(done, columns.size());
    }

    /** A path came through here, so it becomes a gate. */
    void open(int i) {
        columns.set(i, columns.get(i).opened());
        gates = null;
    }

    /** Somebody hung the gate in column {@code i} again, so look at it afresh. */
    void touched(int i) {
        for (Gate g : gates()) if (g.columns.contains(i)) g.open = null;
    }

    /** One gate: some columns in a row, and how it was last seen. */
    static final class Gate {
        final List<Integer> columns = new ArrayList<>();
        /** Null until somebody looks. */
        Boolean open;
    }

    /** Every gate, whether or not it is hung yet. */
    List<Gate> gates() {
        if (gates != null) return gates;
        List<Gate> out = new ArrayList<>();
        int n = columns.size(), start = 0;
        // Begin where no gate goes on across the end of the list.
        while (start < n && columns.get(start).gate()) start++;
        Gate now = null;
        for (int k = 0; k < n; k++) {
            int i = (start + k) % n;
            if (!columns.get(i).gate()) {
                now = null;
                continue;
            }
            if (now == null) out.add(now = new Gate());
            now.columns.add(i);
        }
        return gates = out;
    }

    /** The side the door in column {@code i} is hung on. */
    int hinge(int i) {
        int n = columns.size();
        return Wall.hinge(columns.get(i), columns.get(Math.floorMod(i - 1, n)), columns.get((i + 1) % n));
    }

    boolean up(int i) {
        return i >= from && i < done;
    }

    public boolean finished() {
        return done >= columns.size();
    }

    public int standing() {
        return Math.max(0, done - from);
    }

    /** All the way around: walls, gates, water and cliffs. */
    List<BlockPos> line() {
        return line.isEmpty() ? columns.stream().map(Wall.Column::pos).toList() : line;
    }

    /** The water and cliffs it leaves to keep people out, by {@link Wall#key}. */
    Set<Long> shore() {
        if (shore != null) return shore;
        Set<Long> out = new HashSet<>();
        for (BlockPos p : line) out.add(Wall.key(p.getX(), p.getZ()));
        for (Wall.Column c : columns) out.remove(Wall.key(c.pos().getX(), c.pos().getZ()));
        return shore = out;
    }

    /** Its shape, around the fire in the middle, with a block to spare. */
    Outline outline(BlockPos center) {
        if (outline == null) outline = Outline.around(center, line());
        return outline;
    }

    /** The way out through the wall here: straight across it, whichever way it runs. */
    Vec3 out(List<Integer> at, BlockPos center) {
        // Two columns alone may be a step to the side in a wall that runs another way, and then straight out would be along the wall.
        if (columns.get(at.getFirst()).gate()) {
            Vec3 out = across(at.getFirst(), at.getLast(), center), mid = Siege.middle(this, at);
            if (!inside(mid.x + out.x * 2, mid.z + out.z * 2) && inside(mid.x - out.x * 2, mid.z - out.z * 2)) return out;
        }
        int n = columns.size(), first = at.getFirst(), last = at.getLast();
        for (int more = 0; more < 4; more++) {
            if (beside(first - 1, first)) first = Math.floorMod(first - 1, n);
            if (beside(last, last + 1)) last = (last + 1) % n;
        }
        return across(first, last, center);
    }

    /** At right angles to the line between two columns, away from the fire. */
    private Vec3 across(int first, int last, BlockPos center) {
        BlockPos a = columns.get(first).pos(), b = columns.get(last).pos();
        Vec3 along = new Vec3(b.getX() - a.getX(), 0, b.getZ() - a.getZ());
        Vec3 away = Vec3.atLowerCornerOf(a).add(Vec3.atLowerCornerOf(b)).scale(0.5).subtract(Vec3.atLowerCornerOf(center)).multiply(1, 0, 1).normalize();
        if (along.lengthSqr() < 0.5) return away;
        Vec3 across = new Vec3(-along.z, 0, along.x).normalize();
        return across.dot(away) < 0 ? across.scale(-1) : across;
    }

    private boolean beside(int i, int j) {
        BlockPos a = columns.get(Math.floorMod(i, columns.size())).pos(), b = columns.get(Math.floorMod(j, columns.size())).pos();
        return Math.abs(a.getX() - b.getX()) + Math.abs(a.getZ() - b.getZ()) == 1;
    }

    /** Whether a place is on the city's side of it. It is seldom quite round. */
    boolean inside(double x, double z) {
        return inside(line(), x, z);
    }

    static boolean inside(List<BlockPos> line, double x, double z) {
        boolean in = false;
        for (int i = 0, j = line.size() - 1; i < line.size(); j = i++) {
            double ax = line.get(i).getX() + 0.5, az = line.get(i).getZ() + 0.5, bx = line.get(j).getX() + 0.5, bz = line.get(j).getZ() + 0.5;
            if (az > z != bz > z && x < (bx - ax) * (z - az) / (bz - az) + ax) in = !in;
        }
        return in;
    }

    boolean covers(int x0, int z0, int x1, int z1) {
        for (Wall.Column c : columns) {
            BlockPos p = c.pos();
            if (p.getX() >= x0 && p.getX() <= x1 && p.getZ() >= z0 && p.getZ() <= z1) return true;
        }
        return false;
    }
}

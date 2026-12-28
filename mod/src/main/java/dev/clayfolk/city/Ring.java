package dev.clayfolk.city;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;

/** A wall around a city. Columns from {@code from} up to {@code done} are standing. */
public final class Ring {
    static final Codec<Ring> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("tier").forGetter(r -> r.tier),
            Codec.INT.fieldOf("radius").forGetter(r -> r.radius),
            Wall.COLUMNS.fieldOf("columns").forGetter(r -> r.columns),
            Codec.INT.fieldOf("from").forGetter(r -> r.from),
            Codec.INT.fieldOf("done").forGetter(r -> r.done)).apply(i, Ring::new));

    public final int tier, radius;
    public final List<Wall.Column> columns;
    public int from, done;
    /** Where to look next for holes. Not saved. */
    int looked;
    private List<Gate> gates;

    Ring(int tier, int radius, List<Wall.Column> columns, int from, int done) {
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

    /** Whether a place is on the city's side of it. It is seldom quite round. */
    boolean inside(double x, double z) {
        boolean in = false;
        for (int i = 0, j = columns.size() - 1; i < columns.size(); j = i++) {
            double ax = columns.get(i).pos().getX() + 0.5, az = columns.get(i).pos().getZ() + 0.5, bx = columns.get(j).pos().getX() + 0.5, bz = columns.get(j).pos().getZ() + 0.5;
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

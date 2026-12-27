package dev.clayfolk.city;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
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

    Ring(int tier, int radius, List<Wall.Column> columns, int from, int done) {
        this.tier = tier;
        this.radius = radius;
        this.columns = List.copyOf(columns);
        this.from = from;
        this.done = Math.min(done, columns.size());
    }

    public boolean finished() {
        return done >= columns.size();
    }

    public int standing() {
        return Math.max(0, done - from);
    }

    boolean covers(int x0, int z0, int x1, int z1) {
        for (Wall.Column c : columns) {
            BlockPos p = c.pos();
            if (p.getX() >= x0 && p.getX() <= x1 && p.getZ() >= z0 && p.getZ() <= z1) return true;
        }
        return false;
    }
}

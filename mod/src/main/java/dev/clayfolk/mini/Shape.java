package dev.clayfolk.mini;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.StringRepresentable;

/** What one piece looks like. Sizes are fractions of a piece. */
public enum Shape implements StringRepresentable {
    CUBE("cube", 0, 0, 0, 1, 1, 1),
    SLAB("slab", 0, 0, 0, 1, 0.5f, 1),
    POST("post", 0.3125f, 0, 0.3125f, 0.6875f, 1, 0.6875f);

    public static final Codec<Shape> CODEC = StringRepresentable.fromEnum(Shape::values);
    public static final StreamCodec<ByteBuf, Shape> STREAM_CODEC =
            ByteBufCodecs.idMapper(i -> values()[Math.floorMod(i, values().length)], Shape::ordinal);

    private final String name;
    public final float x0, y0, z0, x1, y1, z1;

    Shape(String name, float x0, float y0, float z0, float x1, float y1, float z1) {
        this.name = name;
        this.x0 = x0;
        this.y0 = y0;
        this.z0 = z0;
        this.x1 = x1;
        this.y1 = y1;
        this.z1 = z1;
    }

    public Shape next() {
        return values()[(ordinal() + 1) % values().length];
    }

    @Override
    public String getSerializedName() {
        return name;
    }
}

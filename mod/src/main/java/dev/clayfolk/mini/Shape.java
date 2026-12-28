package dev.clayfolk.mini;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import java.util.Arrays;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.StringRepresentable;
import org.jspecify.annotations.Nullable;

/**
 * What one piece looks like, as a few boxes. Shapes with a direction have one
 * entry for each way they can face. Pieces are saved by name, so names must
 * not change.
 */
public enum Shape implements StringRepresentable {
    CUBE("cube", Kind.CUBE, null, false),
    SLAB("slab", Kind.SLAB, null, false),
    POST("post", Kind.POST, null, false),
    /** Stairs rise towards their direction. */
    STAIR_NORTH("stair_north", Kind.STAIR, Direction.NORTH, false),
    STAIR_EAST("stair_east", Kind.STAIR, Direction.EAST, false),
    STAIR_SOUTH("stair_south", Kind.STAIR, Direction.SOUTH, false),
    STAIR_WEST("stair_west", Kind.STAIR, Direction.WEST, false),
    /** The same, upside down. */
    EAVE_NORTH("eave_north", Kind.STAIR, Direction.NORTH, true),
    EAVE_EAST("eave_east", Kind.STAIR, Direction.EAST, true),
    EAVE_SOUTH("eave_south", Kind.STAIR, Direction.SOUTH, true),
    EAVE_WEST("eave_west", Kind.STAIR, Direction.WEST, true),
    /** A thin upright sheet through the middle, for windows. It can be looked through towards its direction. */
    PANE_NORTH("pane_north", Kind.PANE, Direction.NORTH, false),
    PANE_EAST("pane_east", Kind.PANE, Direction.EAST, false),
    /** A thin leaf along the side it is named after. */
    DOOR_NORTH("door_north", Kind.DOOR, Direction.NORTH, false),
    DOOR_EAST("door_east", Kind.DOOR, Direction.EAST, false),
    DOOR_SOUTH("door_south", Kind.DOOR, Direction.SOUTH, false),
    DOOR_WEST("door_west", Kind.DOOR, Direction.WEST, false);

    /** Shapes that are the same but for the way they face. The chisel goes through these. */
    public enum Kind {
        CUBE, SLAB, POST, STAIR, PANE, DOOR
    }

    /** Part of a piece. Sizes are fractions of a piece. */
    public record Box(float x0, float y0, float z0, float x1, float y1, float z1) {
        /** Turned a quarter, so that what was north is now east. */
        private Box turned() {
            return new Box(1 - z1, y0, x0, 1 - z0, y1, x1);
        }

        private Box flipped() {
            return new Box(x0, 1 - y1, z0, x1, 1 - y0, z1);
        }
    }

    public static final Codec<Shape> CODEC = StringRepresentable.fromEnum(Shape::values);
    public static final StreamCodec<ByteBuf, Shape> STREAM_CODEC =
            ByteBufCodecs.idMapper(i -> values()[Math.floorMod(i, values().length)], Shape::ordinal);

    private final String name;
    public final Kind kind;
    public final @Nullable Direction facing;
    public final boolean flipped;
    public final List<Box> boxes;

    Shape(String name, Kind kind, @Nullable Direction facing, boolean flipped) {
        this.name = name;
        this.kind = kind;
        this.facing = facing;
        this.flipped = flipped;
        List<Box> north = switch (kind) {
            case CUBE -> List.of(new Box(0, 0, 0, 1, 1, 1));
            case SLAB -> List.of(new Box(0, 0, 0, 1, 0.5f, 1));
            case POST -> List.of(new Box(0.3125f, 0, 0.3125f, 0.6875f, 1, 0.6875f));
            case STAIR -> List.of(new Box(0, 0, 0, 1, 1, 0.5f), new Box(0, 0, 0.5f, 1, 0.5f, 1));
            case PANE -> List.of(new Box(0, 0, 0.375f, 1, 1, 0.625f));
            case DOOR -> List.of(new Box(0, 0, 0, 1, 1, 0.1875f));
        };
        if (flipped) north = north.stream().map(Box::flipped).toList();
        for (Direction d = Direction.NORTH; facing != null && d != facing; d = d.getClockWise()) north = north.stream().map(Box::turned).toList();
        boxes = north;
    }

    /** The one of this kind that faces this way. */
    private static Shape of(Kind kind, @Nullable Direction facing, boolean flipped) {
        // A pane looks the same from both sides.
        Direction d = kind != Kind.PANE || facing == null ? facing : facing.getAxis() == Direction.Axis.Z ? Direction.NORTH : Direction.EAST;
        return Arrays.stream(values()).filter(s -> s.kind == kind && s.facing == d && s.flipped == flipped).findFirst().orElseThrow();
    }

    /** What is carried about: the same whichever way it faced. */
    public Shape loose() {
        return facing == null ? this : of(kind, Direction.NORTH, false);
    }

    /** What the chisel makes of it. */
    public Shape next() {
        Kind[] kinds = Kind.values();
        Kind k = kinds[(kind.ordinal() + 1) % kinds.length];
        return of(k, k.ordinal() < Kind.STAIR.ordinal() ? null : Direction.NORTH, false);
    }

    /**
     * How it goes down for somebody looking {@code towards} there. Stairs rise
     * away from them, and a door is on their side. {@code high} means against
     * something above, or on the upper half of a side.
     */
    public Shape placed(Direction towards, boolean high) {
        if (facing == null) return this;
        return of(kind, kind == Kind.DOOR ? towards.getOpposite() : towards, high && kind == Kind.STAIR);
    }

    /** Turned a quarter {@code turns} times, north to east first. */
    public Shape turned(int turns) {
        if (facing == null) return this;
        Direction d = facing;
        for (int i = 0; i < (turns & 3); i++) d = d.getClockWise();
        return of(kind, d, flipped);
    }

    /** How high it reaches. */
    public float top() {
        float y = 0;
        for (Box b : boxes) y = Math.max(y, b.y1);
        return y;
    }

    /** Which name it goes by, whatever way it faces. */
    public String word() {
        return kind.name().toLowerCase(java.util.Locale.ROOT);
    }

    @Override
    public String getSerializedName() {
        return name;
    }
}

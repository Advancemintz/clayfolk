package dev.clayfolk.under;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.clayfolk.mini.MiniContent;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** Every door anybody has gone through: where its crack is above, and where its root stands below. */
public final class Doors extends SavedData {
    /**
     * @param above  the crack
     * @param facing the side of it the hole is in
     * @param below  the left of the two blocks one steps out of below, at the height of one's feet
     */
    public record Door(BlockPos above, Direction facing, BlockPos below) {
        static final Codec<Door> CODEC = RecordCodecBuilder.create(i -> i.group(BlockPos.CODEC.fieldOf("above").forGetter(Door::above),
                Direction.CODEC.fieldOf("facing").forGetter(Door::facing), BlockPos.CODEC.fieldOf("below").forGetter(Door::below)).apply(i, Door::new));
    }

    private static final Codec<Doors> CODEC = Door.CODEC.listOf().fieldOf("doors").codec().xmap(Doors::new, d -> List.copyOf(d.doors));
    private static final SavedDataType<Doors> TYPE = new SavedDataType<>(MiniContent.id("doors"), Doors::new, CODEC, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

    private final List<Door> doors;

    private Doors() {
        this(List.of());
    }

    private Doors(List<Door> doors) {
        this.doors = new ArrayList<>(doors);
    }

    /** They are kept with the world above, which is always there. */
    public static Doors of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE);
    }

    public List<Door> all() {
        return List.copyOf(doors);
    }

    /** The door whose crack is here, or null. */
    public Door above(BlockPos crack) {
        for (Door d : doors) if (d.above.equals(crack)) return d;
        return null;
    }

    /** The door whose root has this block of light in it, or null. */
    public Door below(BlockPos light) {
        Door best = null;
        for (Door d : doors) {
            if (d.below.distManhattan(light) <= 4 && (best == null || d.below.distManhattan(light) < best.below.distManhattan(light))) best = d;
        }
        return best;
    }

    void add(Door door) {
        doors.removeIf(d -> d.above.equals(door.above));
        doors.add(door);
        setDirty();
    }
}

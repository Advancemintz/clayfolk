package dev.clayfolk.towns;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.clayfolk.mini.MiniContent;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** What is kept of the towns below with the world: the simulation, and where each town stands. */
final class TownSave extends SavedData {
    static final Codec<TownSave> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.optionalFieldOf("version", "").forGetter(s -> s.by),
            Codec.BYTE_BUFFER.fieldOf("core").forGetter(s -> ByteBuffer.wrap(s.core)),
            Town.CODEC.listOf().optionalFieldOf("towns", List.of()).forGetter(s -> s.towns),
            Sister.CODEC.listOf().optionalFieldOf("sisters", List.of()).forGetter(s -> s.sisters)).apply(i, TownSave::new));
    static final SavedDataType<TownSave> TYPE = new SavedDataType<>(MiniContent.id("towns"), TownSave::new, CODEC, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

    /** The version that wrote it. */
    String by;
    byte[] core;
    final List<Town> towns;
    final List<Sister> sisters;

    /**
     * The town below of a city above whose mine broke through. {@code below} is -1 until the simulation has founded it.
     * {@code x} and {@code z} are where on the map below it was asked for, and {@code told} is whether it has heard what its city thinks of people.
     */
    record Sister(int above, int below, int x, int z, boolean told) {
        static final Codec<Sister> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.fieldOf("above").forGetter(Sister::above), Codec.INT.fieldOf("below").forGetter(Sister::below),
                Codec.INT.fieldOf("x").forGetter(Sister::x), Codec.INT.fieldOf("z").forGetter(Sister::z),
                Codec.BOOL.fieldOf("told").forGetter(Sister::told)).apply(i, Sister::new));
    }

    TownSave() {
        this("", ByteBuffer.allocate(0), List.of(), List.of());
    }

    private TownSave(String by, ByteBuffer core, List<Town> towns, List<Sister> sisters) {
        this.sisters = new ArrayList<>(sisters);
        this.by = by;
        this.core = new byte[core.remaining()];
        core.duplicate().get(this.core);
        this.towns = new ArrayList<>(towns);
    }

    /** The sister of this city above, or null. */
    Sister sisterOf(int above) {
        for (Sister s : sisters) if (s.above == above) return s;
        return null;
    }

    /** The sister that is this town below, or null. */
    Sister sisterAt(int below) {
        for (Sister s : sisters) if (s.below == below) return s;
        return null;
    }

    Town town(int city) {
        for (Town t : towns) if (t.city == city) return t;
        return null;
    }
}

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
            Town.CODEC.listOf().optionalFieldOf("towns", List.of()).forGetter(s -> s.towns)).apply(i, TownSave::new));
    static final SavedDataType<TownSave> TYPE = new SavedDataType<>(MiniContent.id("towns"), TownSave::new, CODEC, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

    /** The version that wrote it. */
    String by;
    byte[] core;
    final List<Town> towns;

    TownSave() {
        this("", ByteBuffer.allocate(0), List.of());
    }

    private TownSave(String by, ByteBuffer core, List<Town> towns) {
        this.by = by;
        this.core = new byte[core.remaining()];
        core.duplicate().get(this.core);
        this.towns = new ArrayList<>(towns);
    }

    Town town(int city) {
        for (Town t : towns) if (t.city == city) return t;
        return null;
    }
}

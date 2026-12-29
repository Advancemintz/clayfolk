package dev.clayfolk.legion;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.clayfolk.mini.MiniContent;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** What is kept of the Legion with the world: the forts that somebody has come near, and how each is doing. */
final class LegionSave extends SavedData {
    static final Codec<LegionSave> CODEC = RecordCodecBuilder.create(i -> i.group(
            Fort.CODEC.listOf().optionalFieldOf("forts", List.of()).forGetter(s -> s.forts)).apply(i, LegionSave::new));
    static final SavedDataType<LegionSave> TYPE = new SavedDataType<>(MiniContent.id("legion"), LegionSave::new, CODEC, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

    final List<Fort> forts;

    LegionSave() {
        this(List.of());
    }

    private LegionSave(List<Fort> forts) {
        this.forts = new ArrayList<>(forts);
    }

    Fort byKey(long key) {
        for (Fort f : forts) if (f.key() == key) return f;
        return null;
    }
}

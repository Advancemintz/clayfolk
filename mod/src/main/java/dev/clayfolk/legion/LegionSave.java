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
            Fort.CODEC.listOf().optionalFieldOf("forts", List.of()).forGetter(s -> s.forts),
            Tower.CODEC.listOf().optionalFieldOf("towers", List.of()).forGetter(s -> s.towers)).apply(i, LegionSave::new));
    static final SavedDataType<LegionSave> TYPE = new SavedDataType<>(MiniContent.id("legion"), LegionSave::new, CODEC, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

    final List<Fort> forts;
    final List<Tower> towers;

    LegionSave() {
        this(List.of(), List.of());
    }

    private LegionSave(List<Fort> forts, List<Tower> towers) {
        this.forts = new ArrayList<>(forts);
        this.towers = new ArrayList<>(towers);
    }

    Tower tower(long key) {
        for (Tower t : towers) if (t.key() == key) return t;
        return null;
    }

    Fort byKey(long key) {
        for (Fort f : forts) if (f.key() == key) return f;
        return null;
    }
}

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
            Tower.CODEC.listOf().optionalFieldOf("towers", List.of()).forGetter(s -> s.towers),
            Codec.BOOL.optionalFieldOf("unshaped_beaten", false).forGetter(s -> s.beaten), Codec.LONG.optionalFieldOf("unshaped_lair", 0L).forGetter(s -> s.lair),
            Codec.LONG.optionalFieldOf("unshaped_risen", -1L).forGetter(s -> s.risen),
            Monastery.CODEC.optionalFieldOf("monastery").forGetter(s -> java.util.Optional.ofNullable(s.monastery)),
            Codec.BOOL.optionalFieldOf("kiln_out", false).forGetter(s -> s.kilnOut)).apply(i, LegionSave::new));
    static final SavedDataType<LegionSave> TYPE = new SavedDataType<>(MiniContent.id("legion"), LegionSave::new, CODEC, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

    final List<Fort> forts;
    final List<Tower> towers;
    /** The Unshaped: whether it was beaten, the tower it rises by, and when it last rose. There is one in a world. */
    boolean beaten;
    long lair, risen;
    /** The monastery of the Mended, once somebody has come near where it stands. */
    Monastery monastery;
    /** Whether the Bottle Kiln has been put out for good. There is one in a world. */
    boolean kilnOut;

    LegionSave() {
        this(List.of(), List.of(), false, 0, -1, java.util.Optional.empty(), false);
    }

    private LegionSave(List<Fort> forts, List<Tower> towers, boolean beaten, long lair, long risen, java.util.Optional<Monastery> monastery, boolean kilnOut) {
        this.monastery = monastery.orElse(null);
        this.kilnOut = kilnOut;
        this.forts = new ArrayList<>(forts);
        this.towers = new ArrayList<>(towers);
        this.beaten = beaten;
        this.lair = lair;
        this.risen = risen;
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

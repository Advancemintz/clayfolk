package dev.clayfolk.court;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.clayfolk.mini.MiniContent;
import java.util.Optional;
import net.minecraft.core.UUIDUtil;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** What is kept of the Kaolin Court with the world: where it stands, whether anyone of it was killed, and how it went with the Empress. */
final class CourtSave extends SavedData {
    /** The Empress has not been beaten, she took a player for the strength she never had, or she was broken. */
    static final int WAITS = 0, YIELDED = 1, FELL = 2;

    static final Codec<CourtSave> CODEC = RecordCodecBuilder.create(i -> i.group(
            Court.CODEC.optionalFieldOf("court").forGetter(s -> Optional.ofNullable(s.court)),
            Codec.BOOL.optionalFieldOf("harmed", false).forGetter(s -> s.harmed),
            Codec.intRange(WAITS, FELL).optionalFieldOf("empress", WAITS).forGetter(s -> s.empress),
            UUIDUtil.CODEC.optionalFieldOf("sworn").forGetter(s -> Optional.ofNullable(s.sworn)),
            Codec.BOOL.optionalFieldOf("throned", false).forGetter(s -> s.throned)).apply(i, CourtSave::new));
    static final SavedDataType<CourtSave> TYPE = new SavedDataType<>(MiniContent.id("court"), CourtSave::new, CODEC, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

    /** The Court, once somebody has come near where it stands. There is one in a world. */
    Court court;
    /** Whether a player has killed one of the Court. The Empress never yields after that. */
    boolean harmed;
    int empress;
    /** The player the Empress yielded to. */
    java.util.UUID sworn;
    /** Whether the Empress has been put in her hall. That happens once. */
    boolean throned;

    CourtSave() {
        this(Optional.empty(), false, WAITS, Optional.empty(), false);
    }

    private CourtSave(Optional<Court> court, boolean harmed, int empress, Optional<java.util.UUID> sworn, boolean throned) {
        this.court = court.orElse(null);
        this.harmed = harmed;
        this.empress = empress;
        this.sworn = sworn.orElse(null);
        this.throned = throned;
    }
}

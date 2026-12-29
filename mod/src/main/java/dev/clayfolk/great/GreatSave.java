package dev.clayfolk.great;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.clayfolk.mini.MiniContent;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** What is kept of the Great Kiln with the world: where it stands, which cones are in its door, what became of the King, and how far the First Pool is opened. */
final class GreatSave extends SavedData {
    /** The King stands, or a player has broken him. */
    static final int STANDS = 0, BROKEN = 1;

    static final Codec<GreatSave> CODEC = RecordCodecBuilder.create(i -> i.group(
            Great.CODEC.optionalFieldOf("kiln").forGetter(s -> Optional.ofNullable(s.kiln)),
            Codec.intRange(0, 15).optionalFieldOf("cones", 0).forGetter(s -> s.cones),
            Codec.BOOL.optionalFieldOf("open", false).forGetter(s -> s.open),
            Codec.BOOL.optionalFieldOf("throned", false).forGetter(s -> s.throned),
            Codec.intRange(STANDS, BROKEN).optionalFieldOf("king", STANDS).forGetter(s -> s.king),
            UUIDUtil.CODEC.optionalFieldOf("by").forGetter(s -> Optional.ofNullable(s.by)),
            Codec.LONG.optionalFieldOf("ended", 0L).forGetter(s -> s.ended),
            Codec.INT.optionalFieldOf("work", 0).forGetter(s -> s.work),
            Codec.BOOL.optionalFieldOf("pool", false).forGetter(s -> s.pool),
            UUIDUtil.CODEC.listOf().optionalFieldOf("risen", List.of()).forGetter(s -> s.risen)).apply(i, GreatSave::new));
    static final SavedDataType<GreatSave> TYPE = new SavedDataType<>(MiniContent.id("great_kiln"), GreatSave::new, CODEC, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

    /** The Great Kiln, once somebody has come near where it stands. */
    Great kiln;
    /** Which of the four cones are in the door: one bit for each, the wet one lowest. */
    int cones;
    /** Whether the door is open. It does not shut again. */
    boolean open;
    /** Whether the King has been put in his hall. That happens once. */
    boolean throned;
    int king;
    /** Who broke him, and when. */
    UUID by;
    long ended;
    /** How much of the work on the First Pool is done, in tenths of a block. */
    int work;
    /** Whether the First Pool is open. */
    boolean pool;
    /** The players for whom somebody of first clay has risen from the pool. One rises for each. */
    final List<UUID> risen;

    GreatSave() {
        this(Optional.empty(), 0, false, false, STANDS, Optional.empty(), 0, 0, false, List.of());
    }

    private GreatSave(Optional<Great> kiln, int cones, boolean open, boolean throned, int king, Optional<UUID> by, long ended, int work, boolean pool, List<UUID> risen) {
        this.kiln = kiln.orElse(null);
        this.cones = cones;
        this.open = open;
        this.throned = throned;
        this.king = king;
        this.by = by.orElse(null);
        this.ended = ended;
        this.work = work;
        this.pool = pool;
        this.risen = new ArrayList<>(risen);
    }
}

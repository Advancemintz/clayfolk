package dev.clayfolk.folk;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

/**
 * A soldier riding in someone's hand. {@code city} is -1 for a stray, and health 0 means knocked out. {@code seep} is
 * where it came up from below, if it did, and null otherwise.
 */
public record Rider(String name, int faction, int city, int health, boolean champion, BlockPos seep, int clay, boolean baked) {
    public static final int MAX_HEALTH = 10;
    /** What they are made of. Umber and grog are from the land below, and whoever is made of them has half as much health again. */
    public static final int CLAY = 0, UMBER = 1, GROG = 2;
    private static final int STURDY = 15;
    public static final Codec<Rider> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("name").forGetter(Rider::name), Codec.INT.fieldOf("faction").forGetter(Rider::faction),
            Codec.INT.fieldOf("city").forGetter(Rider::city), Codec.intRange(0, STURDY).fieldOf("health").forGetter(Rider::health),
            Codec.BOOL.optionalFieldOf("champion", false).forGetter(Rider::champion),
            BlockPos.CODEC.optionalFieldOf("seep").forGetter(r -> Optional.ofNullable(r.seep)),
            Codec.intRange(CLAY, GROG).optionalFieldOf("clay", CLAY).forGetter(Rider::clay),
            Codec.BOOL.optionalFieldOf("baked", false).forGetter(Rider::baked)).apply(i, (n, f, c, h, k, s, m, b) -> new Rider(n, f, c, h, k, s.orElse(null), m, b)));
    public static final StreamCodec<FriendlyByteBuf, Rider> STREAM_CODEC = StreamCodec.of((b, r) -> {
        b.writeUtf(r.name);
        b.writeVarInt(r.faction + 1);
        b.writeVarInt(r.city + 1);
        b.writeVarInt(r.health);
        b.writeBoolean(r.champion);
        b.writeNullable(r.seep, (to, p) -> to.writeBlockPos(p));
        b.writeVarInt(r.clay);
        b.writeBoolean(r.baked);
    }, b -> new Rider(b.readUtf(), b.readVarInt() - 1, b.readVarInt() - 1, b.readVarInt(), b.readBoolean(), b.readNullable(from -> from.readBlockPos()), b.readVarInt(), b.readBoolean()));

    /** Of a {@link PouchItem}. */
    static final StreamCodec<FriendlyByteBuf, List<Rider>> LIST_CODEC = StreamCodec.of((b, all) -> {
        int n = Math.min(PouchItem.ROOM, all.size());
        b.writeByte(n);
        for (Rider r : all.subList(0, n)) STREAM_CODEC.encode(b, r);
    }, b -> {
        List<Rider> all = new ArrayList<>();
        for (int n = Math.clamp(b.readByte(), 0, PouchItem.ROOM); n > 0; n--) all.add(STREAM_CODEC.decode(b));
        return List.copyOf(all);
    });

    public Rider(String name, int faction, int city, int health) {
        this(name, faction, city, health, false);
    }

    public Rider(String name, int faction, int city, int health, boolean champion) {
        this(name, faction, city, health, champion, null);
    }

    /** One of plain clay that was never in a kiln. */
    public Rider(String name, int faction, int city, int health, boolean champion, BlockPos seep) {
        this(name, faction, city, health, champion, seep, CLAY, false);
    }

    /** As much health as someone of this clay can have. */
    public static int most(int clay) {
        return clay >= UMBER ? STURDY : MAX_HEALTH;
    }

    public int most() {
        return most(clay);
    }

    /** With nothing wrong with them. */
    public Rider whole() {
        return withHealth(most());
    }

    /**
     * What time does for someone who is carried. Soft clay closes up a little every minute. Baked clay does not:
     * whoever is baked is whole again at dawn, all at once, and that is also how they come round when knocked out.
     */
    public Rider rested(long now, long clock) {
        if (health >= most()) return this;
        if (baked) return Math.floorMod(clock, 24_000L) < 100 ? whole() : this;
        return now % 1200 == 0 ? withHealth(health + 1) : this;
    }

    /** Shaped again in another clay. They come out of it whole. */
    public Rider withClay(int c) {
        return new Rider(name, faction, city, most(c), champion, seep, c, baked);
    }

    /** Through the kiln. There is no way back. */
    public Rider fired() {
        return new Rider(name, faction, city, health, champion, seep, clay, true);
    }

    private static final String[] NAMES = {"Pip", "Dab", "Knead", "Tuck", "Slip", "Crock", "Nib", "Loam", "Pinch", "Coil", "Daub", "Grog",
            "Marl", "Bisque", "Spout", "Ewer", "Wedge", "Glint", "Pug", "Shard", "Tam", "Ochre", "Wick", "Bodge"};

    public static String nameFor(int n) {
        return NAMES[Math.floorMod(n, NAMES.length)];
    }

    public Rider withFaction(int f) {
        return new Rider(name, f, city, health, false, seep, clay, baked);
    }

    public Rider withHealth(int h) {
        return new Rider(name, faction, city, Math.clamp(h, 0, most()), champion, seep, clay, baked);
    }

    /** With champion's clay. */
    public Rider crowned() {
        return new Rider(name, faction, city, most(), true, seep, clay, baked);
    }
}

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
public record Rider(String name, int faction, int city, int health, boolean champion, BlockPos seep) {
    public static final int MAX_HEALTH = 10;
    public static final Codec<Rider> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("name").forGetter(Rider::name), Codec.INT.fieldOf("faction").forGetter(Rider::faction),
            Codec.INT.fieldOf("city").forGetter(Rider::city), Codec.intRange(0, MAX_HEALTH).fieldOf("health").forGetter(Rider::health),
            Codec.BOOL.optionalFieldOf("champion", false).forGetter(Rider::champion),
            BlockPos.CODEC.optionalFieldOf("seep").forGetter(r -> Optional.ofNullable(r.seep))).apply(i, (n, f, c, h, k, s) -> new Rider(n, f, c, h, k, s.orElse(null))));
    public static final StreamCodec<FriendlyByteBuf, Rider> STREAM_CODEC = StreamCodec.of((b, r) -> {
        b.writeUtf(r.name);
        b.writeVarInt(r.faction + 1);
        b.writeVarInt(r.city + 1);
        b.writeVarInt(r.health);
        b.writeBoolean(r.champion);
        b.writeNullable(r.seep, (to, p) -> to.writeBlockPos(p));
    }, b -> new Rider(b.readUtf(), b.readVarInt() - 1, b.readVarInt() - 1, b.readVarInt(), b.readBoolean(), b.readNullable(from -> from.readBlockPos())));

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

    private static final String[] NAMES = {"Pip", "Dab", "Knead", "Tuck", "Slip", "Crock", "Nib", "Loam", "Pinch", "Coil", "Daub", "Grog",
            "Marl", "Bisque", "Spout", "Ewer", "Wedge", "Glint", "Pug", "Shard", "Tam", "Ochre", "Wick", "Bodge"};

    public static String nameFor(int n) {
        return NAMES[Math.floorMod(n, NAMES.length)];
    }

    public Rider withFaction(int f) {
        return new Rider(name, f, city, health, false, seep);
    }

    public Rider withHealth(int h) {
        return new Rider(name, faction, city, Math.clamp(h, 0, MAX_HEALTH), champion, seep);
    }

    /** With champion's clay. */
    public Rider crowned() {
        return new Rider(name, faction, city, MAX_HEALTH, true, seep);
    }
}

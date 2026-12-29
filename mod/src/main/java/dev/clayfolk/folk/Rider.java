package dev.clayfolk.folk;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.clayfolk.under.Glaze;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

/**
 * A soldier riding in someone's hand. {@code city} is -1 for a stray, and health 0 means knocked out. {@code seep} is
 * where it came up from below, if it did, and null otherwise. {@code glaze} is the {@link Glaze#number} of the glaze
 * that was fired onto someone baked, the same below zero for one they were dipped in and that is not fired yet, and 0 for none.
 * {@code arms} is what someone of first clay has taken up, who is the only one to change that when asked: see {@link #SWORD}.
 */
public record Rider(String name, int faction, int city, int health, boolean champion, BlockPos seep, int clay, boolean baked, int glaze, int arms) {
    public static final int MAX_HEALTH = 10;
    /**
     * What they are made of. All but the first are from the land below. Whoever is made of umber, grog or ironclay
     * has half as much health again. Someone of kaolin is thin, and has less until they are baked.
     */
    public static final int CLAY = 0, UMBER = 1, GROG = 2, IRONCLAY = 3, KAOLIN = 4;
    /**
     * First clay, from the bottom of the First Pool. Nobody is made of it: one rises from the open pool for each
     * player. It has been everyone, so it knows every weapon, and it is never baked.
     */
    public static final int FIRST = 5;
    /** What someone of first clay fights with. */
    public static final int SWORD = 0, BOW = 1, SHIELD = 2, PIKE = 3;
    private static final int STURDY = 15, THIN = 8, PORCELAIN = 12, OLD = 20;
    public static final Codec<Rider> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("name").forGetter(Rider::name), Codec.INT.fieldOf("faction").forGetter(Rider::faction),
            Codec.INT.fieldOf("city").forGetter(Rider::city), Codec.intRange(0, OLD).fieldOf("health").forGetter(Rider::health),
            Codec.BOOL.optionalFieldOf("champion", false).forGetter(Rider::champion),
            BlockPos.CODEC.optionalFieldOf("seep").forGetter(r -> Optional.ofNullable(r.seep)),
            Codec.intRange(CLAY, FIRST).optionalFieldOf("clay", CLAY).forGetter(Rider::clay),
            Codec.BOOL.optionalFieldOf("baked", false).forGetter(Rider::baked),
            Codec.intRange(-Glaze.values().length, Glaze.values().length).optionalFieldOf("glaze", 0).forGetter(Rider::glaze),
            Codec.intRange(SWORD, PIKE).optionalFieldOf("arms", SWORD).forGetter(Rider::arms))
            .apply(i, (n, f, c, h, k, s, m, b, g, a) -> new Rider(n, f, c, h, k, s.orElse(null), m, b, g, a)));
    public static final StreamCodec<FriendlyByteBuf, Rider> STREAM_CODEC = StreamCodec.of((b, r) -> {
        b.writeUtf(r.name);
        b.writeVarInt(r.faction + 1);
        b.writeVarInt(r.city + 1);
        b.writeVarInt(r.health);
        b.writeBoolean(r.champion);
        b.writeNullable(r.seep, (to, p) -> to.writeBlockPos(p));
        b.writeVarInt(r.clay);
        b.writeBoolean(r.baked);
        b.writeByte(r.glaze);
        b.writeByte(r.arms);
    }, b -> new Rider(b.readUtf(), b.readVarInt() - 1, b.readVarInt() - 1, b.readVarInt(), b.readBoolean(), b.readNullable(from -> from.readBlockPos()), b.readVarInt(), b.readBoolean(), b.readByte(), b.readByte()));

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

    /** Someone with no glaze. */
    public Rider(String name, int faction, int city, int health, boolean champion, BlockPos seep, int clay, boolean baked) {
        this(name, faction, city, health, champion, seep, clay, baked, 0);
    }

    /** Someone who fights with a sword, as everyone does but those of first clay who were asked for something else. */
    public Rider(String name, int faction, int city, int health, boolean champion, BlockPos seep, int clay, boolean baked, int glaze) {
        this(name, faction, city, health, champion, seep, clay, baked, glaze, SWORD);
    }

    /** As much health as someone of this clay can have, baked or not. */
    public static int most(int clay, boolean baked) {
        return clay == FIRST ? OLD : clay == KAOLIN ? (baked ? PORCELAIN : THIN) : clay >= UMBER ? STURDY : MAX_HEALTH;
    }

    public int most() {
        return most(clay, baked);
    }

    /** The glaze that is fired onto them, or null. */
    public Glaze glazed() {
        return Glaze.of(glaze);
    }

    /** The glaze they were dipped in and that no kiln has fired yet, or null. */
    public Glaze dippedIn() {
        return Glaze.of(-glaze);
    }

    /** Whether a jar of glaze is any use to them: only someone baked takes a glaze, and only one in a life. */
    public boolean takesGlaze() {
        return baked && glaze == 0 && health > 0;
    }

    /** Dipped in a glaze. It does nothing until they have been through the kiln again. */
    public Rider dipped(Glaze in) {
        return new Rider(name, faction, city, health, champion, seep, clay, baked, -in.number(), arms);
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
        return new Rider(name, faction, city, most(c, baked), champion, seep, c, baked, glaze, arms);
    }

    /** Whether a kiln does anything to them: someone soft is baked, and someone baked who was dipped gets their glaze. First clay is never baked. */
    public boolean fires() {
        return clay != FIRST && health > 0 && (!baked || glaze < 0);
    }

    /**
     * Through the kiln. There is no way back. Someone soft comes out baked, as well as they went in: one of kaolin,
     * who is thin until then, has more to them after. Someone baked who was dipped comes out glazed.
     */
    public Rider fired() {
        if (baked) return new Rider(name, faction, city, health, champion, seep, clay, true, Math.abs(glaze), arms);
        int after = health == 0 ? 0 : Math.max(1, Math.round(health * most(clay, true) / (float) most(clay, false)));
        return new Rider(name, faction, city, after, champion, seep, clay, true, glaze, arms);
    }

    private static final String[] NAMES = {"Pip", "Dab", "Knead", "Tuck", "Slip", "Crock", "Nib", "Loam", "Pinch", "Coil", "Daub", "Grog",
            "Marl", "Bisque", "Spout", "Ewer", "Wedge", "Glint", "Pug", "Shard", "Tam", "Ochre", "Wick", "Bodge"};

    public static String nameFor(int n) {
        return NAMES[Math.floorMod(n, NAMES.length)];
    }

    public Rider withFaction(int f) {
        return new Rider(name, f, city, health, false, seep, clay, baked, glaze, arms);
    }

    public Rider withHealth(int h) {
        return new Rider(name, faction, city, Math.clamp(h, 0, most()), champion, seep, clay, baked, glaze, arms);
    }

    /** Someone of first clay who has taken up something else. */
    public Rider withArms(int a) {
        return new Rider(name, faction, city, health, champion, seep, clay, baked, glaze, Math.floorMod(a, PIKE + 1));
    }

    /** With champion's clay. */
    public Rider crowned() {
        return new Rider(name, faction, city, most(), true, seep, clay, baked, glaze, arms);
    }
}

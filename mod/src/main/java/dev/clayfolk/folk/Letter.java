package dev.clayfolk.folk;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.clayfolk.city.Faction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

/**
 * A letter between two cities. The core keeps count of real ones, so this is only what it looks like and says.
 *
 * @param id counted by the city that wrote it
 * @param about what it is about, which for clay is a place without a city
 * @param days how long a truce would last
 * @param opened whether the seal is broken
 */
public record Letter(int id, Kind kind, Place from, Place to, Place about, int days, boolean opened) {
    /** What it has to say. The names are those of the core. */
    public enum Kind {
        CLAY, RIVAL, PEACE, AGREED;

        public static Kind of(String name) {
            for (Kind k : values()) if (k.name().equalsIgnoreCase(name)) return k;
            return RIVAL;
        }
    }

    /** A city, or below 0 for none, and where it was when this was written. */
    public record Place(int city, int faction, int x, int z) {
        public static final Place NONE = new Place(-1, 0, 0, 0);
        static final Codec<Place> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.fieldOf("city").forGetter(Place::city), Codec.INT.fieldOf("faction").forGetter(Place::faction),
                Codec.INT.fieldOf("x").forGetter(Place::x), Codec.INT.fieldOf("z").forGetter(Place::z)).apply(i, Place::new));

        public String name() {
            return city < 0 ? "?" : Faction.of(faction).cityName(city);
        }

        void write(FriendlyByteBuf b) {
            b.writeInt(city);
            b.writeInt(faction);
            b.writeInt(x);
            b.writeInt(z);
        }

        static Place read(FriendlyByteBuf b) {
            return new Place(b.readInt(), b.readInt(), b.readInt(), b.readInt());
        }
    }

    public static final Letter BLANK = new Letter(-1, Kind.RIVAL, Place.NONE, Place.NONE, Place.NONE, 0, false);
    public static final Codec<Letter> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("id").forGetter(Letter::id), Codec.STRING.xmap(Kind::of, k -> k.name().toLowerCase(java.util.Locale.ROOT)).fieldOf("kind").forGetter(Letter::kind),
            Place.CODEC.fieldOf("from").forGetter(Letter::from), Place.CODEC.fieldOf("to").forGetter(Letter::to), Place.CODEC.fieldOf("about").forGetter(Letter::about),
            Codec.INT.fieldOf("days").forGetter(Letter::days), Codec.BOOL.fieldOf("opened").forGetter(Letter::opened)).apply(i, Letter::new));
    public static final StreamCodec<FriendlyByteBuf, Letter> STREAM_CODEC = StreamCodec.of((b, l) -> {
        b.writeInt(l.id);
        b.writeByte(l.kind.ordinal());
        l.from.write(b);
        l.to.write(b);
        l.about.write(b);
        b.writeVarInt(l.days);
        b.writeBoolean(l.opened);
    }, b -> new Letter(b.readInt(), Kind.values()[Math.floorMod(b.readByte(), Kind.values().length)], Place.read(b), Place.read(b), Place.read(b), b.readVarInt(), b.readBoolean()));

    Letter broken() {
        return new Letter(id, kind, from, to, about, days, true);
    }
}

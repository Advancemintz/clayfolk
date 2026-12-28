package dev.clayfolk.net;

import dev.clayfolk.city.Scene;
import dev.clayfolk.city.Soldier;
import dev.clayfolk.mini.MiniContent;
import java.util.List;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** What the server and clients tell each other about cities. */
public final class Packets {
    private static final int LARGEST = 1 << 20;

    private Packets() {}

    public static void register() {
        PayloadTypeRegistry.clientboundPlay().registerLarge(City.TYPE, City.CODEC, LARGEST);
        PayloadTypeRegistry.clientboundPlay().registerLarge(Map.TYPE, Map.CODEC, LARGEST);
        PayloadTypeRegistry.clientboundPlay().registerLarge(Envoys.TYPE, Envoys.CODEC, LARGEST);
        PayloadTypeRegistry.clientboundPlay().register(Gone.TYPE, Gone.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Card.TYPE, Card.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Touch.TYPE, Touch.CODEC);
    }

    /**
     * A city and everyone's orders, already written as bytes so that it can be
     * compared with what was sent before. {@code ahead} is the core's clock minus the game's.
     */
    public record City(long ahead, byte[] body) implements CustomPacketPayload {
        public static final Type<City> TYPE = new Type<>(MiniContent.id("city"));
        static final StreamCodec<RegistryFriendlyByteBuf, City> CODEC = StreamCodec.of((b, p) -> {
            b.writeLong(p.ahead);
            b.writeByteArray(p.body);
        }, b -> new City(b.readLong(), b.readByteArray(LARGEST)));

        @Override
        public Type<City> type() {
            return TYPE;
        }
    }

    /** The streets and houses of a city, as written by {@link dev.clayfolk.city.Streets}. Only sent when they have changed, before the orders that go with it. */
    public record Map(int city, byte[] body) implements CustomPacketPayload {
        public static final Type<Map> TYPE = new Type<>(MiniContent.id("map"));
        static final StreamCodec<RegistryFriendlyByteBuf, Map> CODEC = StreamCodec.of((b, p) -> {
            b.writeVarInt(p.city);
            b.writeByteArray(p.body);
        }, b -> new Map(b.readVarInt(), b.readByteArray(LARGEST)));

        @Override
        public Type<Map> type() {
            return TYPE;
        }
    }

    /** Every envoy near the player, as written by {@link dev.clayfolk.city.Trip}. Replaces the last one. */
    public record Envoys(long ahead, byte[] body) implements CustomPacketPayload {
        public static final Type<Envoys> TYPE = new Type<>(MiniContent.id("envoys"));
        static final StreamCodec<RegistryFriendlyByteBuf, Envoys> CODEC = StreamCodec.of((b, p) -> {
            b.writeLong(p.ahead);
            b.writeByteArray(p.body);
        }, b -> new Envoys(b.readLong(), b.readByteArray(LARGEST)));

        @Override
        public Type<Envoys> type() {
            return TYPE;
        }
    }

    /** Too far away, or fallen. */
    public record Gone(int city) implements CustomPacketPayload {
        public static final Type<Gone> TYPE = new Type<>(MiniContent.id("gone"));
        static final StreamCodec<RegistryFriendlyByteBuf, Gone> CODEC = StreamCodec.of((b, p) -> b.writeVarInt(p.city), b -> new Gone(b.readVarInt()));

        @Override
        public Type<Gone> type() {
            return TYPE;
        }
    }

    /** Opens the city screen. {@code jobs} counts resting, digging, hauling, building and out scouting. {@code golems} lists the kinds at home. {@code built} is in percent. {@code shaping} is how far along an avatar is in percent, or -1, and {@code gems} the diamonds kept for one. {@code wonder} is the kind of its wonder or "", {@code raised} how much of it stands in percent or -1, {@code whole} whether it was ever finished, and {@code rare} what is kept for it. {@code health} is overall, then people, food, supply, homes and safety. */
    public record Card(String name, int faction, int stage, int people, int clayBlocks, int pieces, String theory, String approach,
                       int trust, List<Integer> jobs, List<Integer> golems, int wall, int built, String plan, List<Integer> health, List<String> truces,
                       int shaping, int gems, int needed, String wonder, int raised, boolean whole, int rare, int rareNeeded, List<Component> war) implements CustomPacketPayload {
        public static final Type<Card> TYPE = new Type<>(MiniContent.id("card"));
        static final StreamCodec<RegistryFriendlyByteBuf, Card> CODEC = StreamCodec.of((b, p) -> {
            b.writeUtf(p.name);
            b.writeByte(p.faction);
            b.writeByte(p.stage);
            b.writeVarInt(p.people);
            b.writeVarInt(p.clayBlocks);
            b.writeVarInt(p.pieces);
            b.writeUtf(p.theory);
            b.writeUtf(p.approach);
            b.writeInt(p.trust);
            b.writeVarInt(p.jobs.size());
            p.jobs.forEach(b::writeVarInt);
            b.writeVarInt(p.golems.size());
            p.golems.forEach(b::writeVarInt);
            b.writeByte(p.wall);
            b.writeByte(p.built);
            b.writeUtf(p.plan);
            b.writeVarInt(p.health.size());
            p.health.forEach(b::writeVarInt);
            b.writeVarInt(p.truces.size());
            p.truces.forEach(b::writeUtf);
            b.writeByte(p.shaping);
            b.writeVarInt(p.gems);
            b.writeVarInt(p.needed);
            b.writeUtf(p.wonder);
            b.writeByte(p.raised);
            b.writeBoolean(p.whole);
            b.writeVarInt(p.rare);
            b.writeVarInt(p.rareNeeded);
            b.writeVarInt(p.war.size());
            p.war.forEach(c -> ComponentSerialization.STREAM_CODEC.encode(b, c));
        }, b -> new Card(b.readUtf(), b.readByte(), b.readByte(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readUtf(), b.readUtf(), b.readInt(),
                list(b, FriendlyByteBuf::readVarInt), list(b, FriendlyByteBuf::readVarInt), b.readByte(), b.readByte(), b.readUtf(), list(b, FriendlyByteBuf::readVarInt), list(b, FriendlyByteBuf::readUtf),
                b.readByte(), b.readVarInt(), b.readVarInt(), b.readUtf(), b.readByte(), b.readBoolean(), b.readVarInt(), b.readVarInt(),
                list(b, x -> ComponentSerialization.STREAM_CODEC.decode(b))));

        @Override
        public Type<Card> type() {
            return TYPE;
        }
    }

    /** A player hit or picked up a soldier that only exists as a picture. */
    public record Touch(int city, int soldier, int generation, boolean hit) implements CustomPacketPayload {
        public static final Type<Touch> TYPE = new Type<>(MiniContent.id("touch"));
        static final StreamCodec<RegistryFriendlyByteBuf, Touch> CODEC = StreamCodec.of((b, p) -> {
            b.writeVarInt(p.city);
            b.writeVarInt(p.soldier);
            b.writeVarInt(p.generation);
            b.writeBoolean(p.hit);
        }, b -> new Touch(b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readBoolean()));

        @Override
        public Type<Touch> type() {
            return TYPE;
        }
    }

    public static byte[] write(Scene scene, List<Soldier> soldiers) {
        FriendlyByteBuf b = new FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        scene.write(b);
        b.writeVarInt(soldiers.size());
        soldiers.forEach(s -> s.write(b));
        byte[] out = new byte[b.readableBytes()];
        b.readBytes(out);
        return out;
    }

    public record Seen(Scene scene, List<Soldier> soldiers) {}

    public static Seen read(byte[] body) {
        FriendlyByteBuf b = new FriendlyByteBuf(io.netty.buffer.Unpooled.wrappedBuffer(body));
        return new Seen(Scene.read(b), list(b, Soldier::read));
    }

    private static <T> List<T> list(FriendlyByteBuf b, java.util.function.Function<FriendlyByteBuf, T> read) {
        List<T> out = new java.util.ArrayList<>();
        for (int n = Math.min(b.readVarInt(), 4096); n > 0; n--) out.add(read.apply(b));
        return out;
    }
}

package dev.clayfolk.city;

import com.google.gson.JsonObject;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;

/**
 * A day that is not like the others: an evening of dancing when something went well, or a quiet day after a lost raid.
 * It is always a day that has yet to begin, so that nobody has to change what they are doing when they hear of it.
 *
 * @param day the core's clock at its dawn
 * @param rubble in front of the houses that raiders broke, for a quiet day
 */
public record Occasion(boolean feast, long day, List<Vec3> rubble) {
    /** From when to when they dance. They go to bed that much later. */
    static final int BEGINS = 8500, LATER = 3000;
    /** By then everyone is out of bed. */
    private static final int UP = 1000;
    private static final int RUBBLE = 6;

    static final Codec<Occasion> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.BOOL.fieldOf("feast").forGetter(Occasion::feast),
            Codec.LONG.fieldOf("day").forGetter(Occasion::day),
            Vec3.CODEC.listOf().optionalFieldOf("rubble", List.of()).forGetter(Occasion::rubble)).apply(i, Occasion::new));

    /** What the news means to a city: true for a feast, false for a quiet day, null for neither. {@code id} is the city that is asked. */
    static Boolean of(String kind, JsonObject n, int id) {
        return switch (kind) {
            case "district", "truce", "allied" -> n.get("city").getAsInt() == id ? true : null;
            case "raid" -> {
                boolean won = n.get("won").getAsBoolean(), home = n.get("city").getAsInt() == id;
                if (!home && (n.get("from").isJsonNull() || n.get("from").getAsInt() != id)) yield null;
                yield home ? !won && !n.get("yielded").getAsBoolean() : won || n.get("yielded").getAsBoolean();
            }
            default -> null;
        };
    }

    /** Keeps the next day for it. False if there was no need: a loss counts for more than a feast, and there is not one every day. */
    static boolean plan(List<Occasion> all, boolean feast, long now) {
        long day = now - Math.floorMod(now, Scene.DAY) + Scene.DAY;
        if (feast && !all.isEmpty() || all.stream().anyMatch(o -> !o.feast && o.day == day)) return false;
        all.removeIf(o -> o.day == day);
        all.add(new Occasion(feast, day, List.of()));
        return true;
    }

    /** Looks for rubble until the day has begun, and forgets what is long over. Returns what began since the last time, or null. */
    static Occasion think(Site s, long now) {
        long last = s.thought;
        s.thought = now;
        if (s.occasions.isEmpty()) return null;
        // For one day more, as those who are indoors for the rain still count from the day before.
        s.occasions.removeIf(o -> now >= o.day + Scene.DAY * 2 || now < o.day - Scene.DAY * 2);
        s.occasions.replaceAll(o -> {
            if (o.feast || now >= o.day || o.rubble.size() >= RUBBLE) return o;
            List<Vec3> more = new ArrayList<>(o.rubble);
            for (Site.Building b : s.buildings) {
                if (b.gaps.isEmpty() || b.art() || TreeHome.is(b.plan) || more.size() >= RUBBLE) continue;
                Vec3 at = b.door().at();
                if (!more.contains(at)) more.add(at);
            }
            return more.size() == o.rubble.size() ? o : new Occasion(false, o.day, List.copyOf(more));
        });
        // It is said on the day itself, as nobody should hear of a loss before the battle in front of them is over.
        for (Occasion o : s.occasions) if (last < o.day && o.day <= now && now < o.day + Scene.WORK) return o;
        return null;
    }

    /** What is on this day, or null. */
    static Occasion on(List<Occasion> all, long dawn) {
        for (Occasion o : all) if (o.day == dawn) return o;
        return null;
    }

    /** What can be seen of it right now, by the name in {@link dev.clayfolk.folk.Found}: "feast" while they dance, "quiet" while they mourn, or null. */
    static String going(List<Occasion> all, long now) {
        long time = Math.floorMod(now, Scene.DAY);
        Occasion o = on(all, now - time);
        if (o == null) return null;
        if (o.feast) return time >= BEGINS && time < Scene.WORK + LATER ? "feast" : null;
        return time >= UP && time < Scene.WORK ? "quiet" : null;
    }

    static void write(FriendlyByteBuf b, List<Occasion> all) {
        b.writeByte(all.size());
        for (Occasion o : all) {
            b.writeBoolean(o.feast);
            b.writeLong(o.day);
            b.writeByte(o.rubble.size());
            for (Vec3 v : o.rubble) Works.vec(b, v);
        }
    }

    static List<Occasion> read(FriendlyByteBuf b) {
        List<Occasion> out = new ArrayList<>();
        for (int n = b.readByte(); n > 0; n--) {
            boolean feast = b.readBoolean();
            long day = b.readLong();
            List<Vec3> rubble = new ArrayList<>();
            for (int k = b.readByte(); k > 0; k--) rubble.add(Works.vec(b));
            out.add(new Occasion(feast, day, rubble));
        }
        return out;
    }
}

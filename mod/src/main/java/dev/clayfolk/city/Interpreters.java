package dev.clayfolk.city;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.clayfolk.folk.CompanionItem;
import dev.clayfolk.folk.FolkContent;
import dev.clayfolk.folk.Note;
import dev.clayfolk.folk.NoteItem;
import dev.clayfolk.folk.PouchItem;
import dev.clayfolk.folk.Rider;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;

/**
 * Those who have learned to read a giant's hands, and write a few words back: someone in a city that has long known
 * and trusted a player, or a companion, about cities that are not its own. What they write about is true, but how they
 * put it depends on whose people they are. Nobody ever gets further than that, and players stay a riddle to them.
 */
final class Interpreters {
    private static final long DAY = 24_000;
    /** Trust it takes, and below which nobody writes any more. Days they must have known each other, and days to learn. */
    static final int TRUST = 40, LOST = 15, KNOWN = 8, LEARN = 3;
    /** Days from one note to the next, of the city's own and of a companion's about the same city. */
    static final int EVERY = 2, SELDOM = 4;
    /** Ticks after a note until the next if an army has come meanwhile. */
    private static final long URGENT = 2000;
    private static final int NEAR = 24, SPARE = 10, POOR = 40, FAR = 1500;
    /** Instead of a city that a note was about: a city's own interpreter, and a companion who learns. */
    private static final int OURS = -1, RIDES = -2;
    /** Instead of the city a companion is from: someone of first clay, who is from none and knows hands from the first day. */
    static final int FIRST = -3;

    /** Someone who learns or has learned, and what they wrote last. Kept with the world, in the core's time. */
    static final class Tongue {
        static final Codec<Tongue> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.fieldOf("city").forGetter(t -> t.city),
                Codec.STRING.fieldOf("player").forGetter(t -> t.player),
                Codec.INT.optionalFieldOf("about", OURS).forGetter(t -> t.about),
                Codec.LONG.fieldOf("since").forGetter(t -> t.since),
                Codec.LONG.optionalFieldOf("last", 0L).forGetter(t -> t.last),
                Codec.STRING.optionalFieldOf("said", "").forGetter(t -> t.said)).apply(i, Tongue::new));
        /** Where they are from. */
        final int city;
        final String player;
        final int about;
        final long since;
        long last;
        String said;

        Tongue(int city, String player, int about, long since, long last, String said) {
            this.city = city;
            this.player = player;
            this.about = about;
            this.since = since;
            this.last = last;
            this.said = said;
        }
    }

    /** How their people talk, by how often they go raiding in balance.toml. */
    enum Voice {
        GENTLE, PLAIN, FIERCE;

        static Voice of(int faction) {
            return switch (Faction.of(faction)) {
                case WHITE, YELLOW, LIGHT_GRAY, PINK, LIGHT_BLUE -> GENTLE;
                case RED, ORANGE, BLUE, CYAN -> PLAIN;
                case BROWN, BLACK, GREEN, PURPLE, GRAY, MAGENTA, LIME -> FIERCE;
            };
        }

        String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** How two cities stand. */
    enum Side {
        FRIEND, TRUCE, FOE;

        static Side of(CoreView v, int a, int b) {
            if (v.all().get(a).friend(v.all().get(b))) return FRIEND;
            for (CoreView.Truce t : v.truces()) if (t.between(a, b) && t.until() > v.now()) return t.ally() ? FRIEND : TRUCE;
            return FOE;
        }

        String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    private final Cities cities;
    private final List<Tongue> all;

    Interpreters(Cities cities, List<Tongue> all) {
        this.cities = cities;
        this.all = all;
    }

    // ---- What they write ----

    /** What matters most to a city now. */
    static String matter(CoreView.City c) {
        if (c.demand() != null) return "army";
        if (c.hungry() > 0) return "hungry";
        if (c.status().food() < POOR || c.status().supply() < POOR) return "clay";
        if (c.status().safety() < POOR) return "broken";
        if (c.campaign() != null) return "war";
        return "fine";
    }

    /** Whom it thinks of first: who is at the gates, whom it arms against, or the nearest who is no friend, or else the nearest. */
    private static int other(CoreView v, CoreView.City c) {
        if (c.demand() != null) return c.demand().from();
        if (c.campaign() != null) return c.campaign().target();
        return v.all().stream().filter(b -> b.alive() && b.id() != c.id() && Math.hypot(b.x() - c.x(), b.z() - c.z()) < FAR)
                .min(Comparator.<CoreView.Brief>comparingInt(b -> -Side.of(v, c.id(), b.id()).ordinal()).thenComparingDouble(b -> Math.hypot(b.x() - c.x(), b.z() - c.z()))).map(CoreView.Brief::id).orElse(-1);
    }

    private static String name(CoreView v, int city) {
        return Faction.of(v.all().get(city).faction()).cityName(city);
    }

    private static Note.Line line(String say, String... names) {
        return new Note.Line(say, List.of(names));
    }

    /** From a city about itself: what it needs, what it thinks of a neighbour, and what it makes of the player. */
    static List<Note.Line> ours(CoreView v, CoreView.City c, CoreView.Relation r, boolean first) {
        List<Note.Line> out = new ArrayList<>();
        if (first) out.add(line("hello"));
        String matter = matter(c);
        int other = other(v, c);
        String whom = other < 0 ? "?" : name(v, other);
        out.add(line("we." + matter, whom));
        // It has said so already if there is an army.
        if (other >= 0) out.add(line(Side.of(v, c.id(), other).id() + "." + Voice.of(c.faction()).id(), whom));
        out.add(line("you." + r.theory()));
        return out;
    }

    /** From a companion about somebody else's city. {@code r} is what that city thinks of the player, or null. */
    static List<Note.Line> theirs(CoreView v, int home, CoreView.City c, CoreView.Relation r, boolean first) {
        List<Note.Line> out = new ArrayList<>();
        if (home == FIRST) {
            // Someone of first clay takes no side. They have been on all of them.
            if (first) out.add(line("hello.first"));
            out.add(line("they." + matter(c) + ".first", name(v, c.id())));
            if (r != null) out.add(line("they.you." + (r.is("kill") || r.is("drive_off") ? "hate" : r.trust() >= Sights.FRIEND ? "like" : "wonder"), name(v, c.id())));
            return out;
        }
        if (first) out.add(line("hello.rider"));
        Side side = Side.of(v, home, c.id());
        String matter = matter(c), them = name(v, c.id());
        out.add(line("they." + matter + (side == Side.FRIEND ? ".friend" : ".foe"), them));
        out.add(line("beside." + side.id() + "." + Voice.of(v.all().get(home).faction()).id(), them, name(v, home)));
        if (r != null) out.add(line("they.you." + (r.is("kill") || r.is("drive_off") ? "hate" : r.trust() >= Sights.FRIEND ? "like" : "wonder"), them));
        return out;
    }

    // ---- When they write ----

    private Tongue find(int city, String player, int about) {
        for (Tongue t : all) if (t.city == city && t.about == about && t.player.equals(player)) return t;
        return null;
    }

    private Tongue begin(int city, String player, int about, long now) {
        Tongue t = new Tongue(city, player, about, now, 0, "");
        all.add(t);
        cities.changed();
        return t;
    }

    /** Whether it is time for another. An army cannot wait. */
    private static boolean due(Tongue t, String matter, long now, int days) {
        return t.last == 0 || now >= t.last + days * DAY || matter.equals("army") && !t.said.equals(matter) && now >= t.last + URGENT;
    }

    /** Once a second. */
    void think() {
        CoreView v = cities.view();
        long now = v.now();
        if (all.removeIf(t -> t.about == OURS && t.city < v.all().size() && !v.all().get(t.city).alive() || t.about >= 0 && now > t.last + 2 * SELDOM * DAY)) cities.changed();
        for (ServerPlayer p : cities.level().players()) {
            if (p.isSpectator() || !p.isAlive()) continue;
            Rider rider = rider(v, p);
            if (rider != null && find(home(rider), p.getStringUUID(), RIDES) == null) begin(home(rider), p.getStringUUID(), RIDES, now);
            for (Site s : cities.sites()) {
                if (s.ruin || s.distanceTo(p.getX(), p.getZ()) > NEAR) continue;
                CoreView.City c = v.cities().get(s.city);
                if (c == null || !c.alive() || c.march() != null) continue;
                CoreView.Relation r = c.relations().get(p.getStringUUID());
                if (r != null) ours(p, s, v, c, r);
                if (rider != null && rider.city() != s.city) theirs(p, rider, v, c, r);
                break;
            }
        }
    }

    void ours(ServerPlayer p, Site s, CoreView v, CoreView.City c, CoreView.Relation r) {
        long now = v.now();
        Tongue t = find(c.id(), p.getStringUUID(), OURS);
        if (t == null) {
            if (r.trust() < TRUST || now < r.metAt() + KNOWN * DAY || c.people() < SPARE) return;
            begin(c.id(), p.getStringUUID(), OURS, now);
            p.sendOverlayMessage(Component.translatable("message.clayfolk.interpreter.learns", s.name()));
        } else if (r.trust() >= LOST && now >= t.since + LEARN * DAY && now >= r.alarmUntil() && due(t, matter(c), now, EVERY)) {
            write(p, s, v, c, r, t);
        }
    }

    private void write(ServerPlayer p, Site s, CoreView v, CoreView.City c, CoreView.Relation r, Tongue t) {
        // The same one each time.
        String who = Rider.nameFor(c.id() * 7 + p.getUUID().hashCode() + 3);
        cities.hand(p, s, NoteItem.stack(new Note(who, c.faction(), c.id(), ours(v, c, r, t.last == 0))));
        p.sendOverlayMessage(Component.translatable("message.clayfolk.interpreter.note", who, s.name()));
        wrote(t, v.now(), matter(c));
    }

    private void wrote(Tongue t, long now, String matter) {
        t.last = Math.max(1, now);
        t.said = matter;
        cities.changed();
    }

    /** Where a companion is from, for what they write: their city, or {@link #FIRST}. */
    private static int home(Rider r) {
        return r.clay() == Rider.FIRST ? FIRST : r.city();
    }

    /** The first companion with them who is awake and is from a city or of first clay, or null. */
    static Rider rider(CoreView v, ServerPlayer p) {
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            ItemStack stack = p.getInventory().getItem(i);
            for (Rider r : stack.is(FolkContent.COMPANION) ? List.of(CompanionItem.rider(stack)) : PouchItem.riders(stack)) {
                if ((r.clay() == Rider.FIRST || r.city() >= 0 && r.city() < v.all().size()) && r.health() > 0) return r;
            }
        }
        return null;
    }

    void theirs(ServerPlayer p, Rider rider, CoreView v, CoreView.City c, CoreView.Relation r) {
        long now = v.now();
        int home = home(rider);
        Tongue learned = find(home, p.getStringUUID(), RIDES), t = find(home, p.getStringUUID(), c.id());
        // Someone of first clay has nothing to learn: they have read hands before, and write from the first day.
        if (home != FIRST && now < learned.since + LEARN * DAY || t != null && !due(t, matter(c), now, SELDOM)) return;
        ItemStack note = NoteItem.stack(new Note(rider.name(), rider.faction(), rider.city(), theirs(v, home, c, r, learned.last == 0)));
        if (!p.getInventory().add(note)) Block.popResource(cities.level(), p.blockPosition(), note);
        p.sendOverlayMessage(Component.translatable("message.clayfolk.interpreter.rider", rider.name()));
        if (t == null) t = begin(home, p.getStringUUID(), c.id(), now);
        wrote(t, now, matter(c));
        learned.last = t.last;
    }

    /** For trying things out: this city writes to them now, whatever it thinks of them. */
    boolean write(ServerPlayer p, Site s) {
        CoreView v = cities.view();
        CoreView.City c = v.cities().get(s.city);
        if (c == null || !c.alive()) return false;
        CoreView.Relation r = c.relations().getOrDefault(p.getStringUUID(), new CoreView.Relation("study", "unknown", 0, v.now(), 0));
        Tongue t = find(c.id(), p.getStringUUID(), OURS);
        write(p, s, v, c, r, t == null ? begin(c.id(), p.getStringUUID(), OURS, Math.max(0, v.now() - LEARN * DAY)) : t);
        return true;
    }
}

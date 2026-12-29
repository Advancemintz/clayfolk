package dev.clayfolk.city;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.clayfolk.folk.Found;
import dev.clayfolk.mini.MiniContent;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.item.component.WrittenBookContent;

/** What a player's notebook says: only what they have seen, in the words of someone who has to guess at the rest. */
public final class Notes {
    /** A city as it was when they last saw its fire. {@code stage} is below 0 for a ruin, and {@code mood} ends the name of a text. */
    record Place(int city, String name, int x, int z, long day, int stage, String mood) {
        static final Codec<Place> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.fieldOf("city").forGetter(Place::city), Codec.STRING.fieldOf("name").forGetter(Place::name),
                Codec.INT.fieldOf("x").forGetter(Place::x), Codec.INT.fieldOf("z").forGetter(Place::z), Codec.LONG.fieldOf("day").forGetter(Place::day),
                Codec.INT.fieldOf("stage").forGetter(Place::stage), Codec.STRING.fieldOf("mood").forGetter(Place::mood)).apply(i, Place::new));

        private Place now(int stage, String mood) {
            return new Place(city, name, x, z, day, stage, mood);
        }
    }

    /** What belongs on the same pages, in this order. The names are those in {@link Found}. */
    record Chapter(String name, List<String> about) {}

    static final List<Chapter> CHAPTERS = List.of(
            new Chapter("people", List.of("smoke", "person", "role.scout", "role.guard", "role.archer", "role.shield", "role.pike", "role.warrior", "role.fuser", "role.envoy", "city", "tree", "army", "empire", "feast", "quiet")),
            new Chapter("giants", List.of("brute", "golem", "avatar", "heart.fire", "heart.echo", "heart.sea", "like", "hunted")),
            new Chapter("animals", List.of("rider", "animal.chicken", "animal.rabbit", "animal.cat", "animal.fox", "animal.frog", "animal.spider", "animal.bee", "animal.axolotl", "animal.silverfish")),
            new Chapter("walls", List.of("wall.1", "wall.2", "wall.3", "wall.4", "wall.long", "wall.great", "gate")),
            new Chapter("wonders", List.of("wonder.bell", "wonder.lighthouse", "wonder.colosseum", "wonder.library", "history", "made.bell", "made.lighthouse", "made.colosseum", "made.library")),
            new Chapter("me", List.of("wave", "gift", "trade", "friend", "letter", "nosy", "note", "pouch", "stand", "side", "ranks", "heart", "colour", "small", "guest", "stomp")));

    /** Something to wonder about, once they have found {@code after} and until they find {@code until}. */
    record Question(String after, String until) {}

    static final List<Question> QUESTIONS = List.of(new Question("smoke", "person"), new Question("person", "wave"), new Question("person", "gift"), new Question("gift", "trade"), new Question("person", "tree"),
            new Question("person", "golem"), new Question("gift", "gate"), new Question("person", "rider"), new Question("person", "colour"), new Question("golem", "avatar"), new Question("gate", "letter"),
            new Question("city", "wonder"), new Question("friend", "stand"), new Question("friend", "small"), new Question("empire", "side"), new Question("golem", "heart"), new Question("city", "feast"), new Question("small", "guest"), new Question("wonder.library", "history"), new Question("friend", "note"), new Question("friend", "pouch"));

    private static final int WONDERED = 3, CITIES = 40;
    /** About what fits on a page of a book. */
    private static final int LINES = 13, LINE = 19;

    private static final AttachmentType<List<Place>> PLACES = AttachmentRegistry.create(MiniContent.id("places"), b -> b.persistent(Place.CODEC.listOf()).copyOnDeath());

    private Notes() {}

    /** Before any player is loaded, or what they wrote would be lost. */
    public static void register() {}

    static List<Place> places(ServerPlayer p) {
        return p.getAttachedOrElse(PLACES, List.of());
    }

    /** They see a city's fire. {@code c} is null if nobody is left. */
    static void saw(ServerPlayer p, Site s, CoreView.City c, long day) {
        List<Place> all = places(p);
        Place old = all.stream().filter(x -> x.city == s.city).findFirst().orElse(null);
        int stage = c == null ? -1 : c.great() ? 5 : Math.clamp(c.stage(), 0, 4);
        String mood = c == null ? "gone" : mood(c.relations().get(p.getStringUUID()));
        Place now = old == null ? new Place(s.city, s.name(), s.center.getX(), s.center.getZ(), day, stage, mood) : old.now(stage, mood);
        if (now.equals(old)) return;
        List<Place> next = new ArrayList<>(all);
        if (old == null) next.add(now);
        else next.set(all.indexOf(old), now);
        if (next.size() > CITIES) next.removeFirst();
        p.setAttached(PLACES, List.copyOf(next));
    }

    static String mood(CoreView.Relation r) {
        return r == null ? "unknown" : r.trust() >= Sights.FRIEND ? "friend" : r.approach();
    }

    static WrittenBookContent write(ServerPlayer p) {
        List<Component> pages = new ArrayList<>();
        Predicate<String> found = what -> Found.has(p, what);
        List<Place> places = places(p);
        boolean nothing = places.isEmpty() && CHAPTERS.stream().flatMap(c -> c.about.stream()).noneMatch(found);
        pages.add(Component.empty().append(text("title").withStyle(ChatFormatting.BOLD)).append("\n\n").append(text(nothing ? "nothing" : "about")));
        // The latest first.
        for (Place x : places.reversed()) {
            pages.add(Component.empty().append(Component.literal(x.name).withStyle(ChatFormatting.BOLD)).append("\n").append(text("met", x.day, x.x, x.z).withStyle(ChatFormatting.DARK_GRAY))
                    .append("\n\n").append(text(x.stage < 0 ? "stage.gone" : "stage." + x.stage)).append(x.stage < 0 ? Component.empty() : Component.literal("\n\n").append(text("mood." + x.mood))));
        }
        for (Chapter c : CHAPTERS) chapter(pages, c.name, c.about.stream().filter(found).toList());
        chapter(pages, "wonder", QUESTIONS.stream().filter(q -> found.test(q.after) && !found.test(q.until) && !(q.until.equals("wonder") && CHAPTERS.get(4).about.stream().anyMatch(found))).limit(WONDERED).map(q -> "why." + q.until).toList());
        return new WrittenBookContent(Filterable.passThrough(""), p.getPlainTextName(), 0, pages.stream().map(Filterable::passThrough).toList(), true);
    }

    private static void chapter(List<Component> pages, String name, List<String> lines) {
        MutableComponent page = null;
        int used = 0;
        for (String l : lines) {
            Component text = text(l);
            int need = Math.ceilDiv(text.getString().length(), LINE) + 1;
            if (page == null || used + need > LINES) {
                page = Component.empty().append(text("chapter." + name).withStyle(ChatFormatting.BOLD));
                used = 1;
                pages.add(page);
            }
            page.append("\n\n").append(text);
            used += need;
        }
    }

    private static MutableComponent text(String name, Object... with) {
        return Component.translatable("notebook.clayfolk." + name, with);
    }
}

package dev.clayfolk.city;

import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import dev.clayfolk.Clayfolk;
import dev.clayfolk.folk.CompanionItem;
import dev.clayfolk.folk.FolkContent;
import dev.clayfolk.folk.Note;
import dev.clayfolk.folk.NoteItem;
import dev.clayfolk.folk.Rider;
import dev.clayfolk.test.Steps;
import io.netty.buffer.Unpooled;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;

/** Those who read hands and write a few words. */
public final class InterpreterTests {
    private static final CoreView.Relation KIND = new CoreView.Relation("trade", "feeder", 70, 0, 0);

    private static CoreView.City city(int id, int faction, int hungry, int food, int safety, CoreView.Demand demand, CoreView.Campaign war) {
        return new CoreView.City(id, faction, 0, 0, 3, 0, false, 60, 0, 0, 0, 0, hungry, 0, true, null, false, List.of(), List.of(), List.of(), null, new CoreView.Status(80, 100, food, 100, 50, safety, "grow"),
                Map.of(), null, null, null, war, demand, CoreView.Kit.NONE, CoreView.Stable.EMPTY, null, null);
    }

    /** Three cities in a row, the first and the last of one faction. */
    private static CoreView view(int first, int second, List<CoreView.Truce> truces) {
        return new CoreView(100, List.of(new CoreView.Brief(0, first, 0, 0, 3, 60, true), new CoreView.Brief(1, second, 300, 0, 3, 60, true), new CoreView.Brief(2, first, 100, 0, 3, 60, true)),
                Map.of(), List.of(), List.of(), truces, List.of(), List.of(), List.of(), Set.of(), Map.of());
    }

    private static List<String> said(List<Note.Line> lines) {
        return lines.stream().map(Note.Line::say).toList();
    }

    @GameTest
    public void theyWriteAboutWhatIsGoingOn(GameTestHelper test) {
        int brown = Faction.BROWN.ordinal(), pink = Faction.PINK.ordinal();
        CoreView war = view(brown, pink, List.of());
        CoreView.City fine = city(0, brown, 0, 100, 100, null, null);
        var lines = Interpreters.ours(war, fine, KIND, true);
        // Whoever is no friend comes to mind before a friend who lives nearer.
        test.assertTrue(said(lines).equals(List.of("hello", "we.fine", "foe.fierce", "you.feeder")), "wrote " + lines);
        test.assertTrue(lines.get(2).names().equals(List.of(Faction.PINK.cityName(1))), "about " + lines);
        test.assertTrue(said(Interpreters.ours(war, city(0, pink, 0, 100, 100, null, null), KIND, false)).contains("foe.gentle"), "they all talk alike");
        Map<CoreView.City, String> want = Map.of(
                city(0, brown, 0, 20, 100, null, null), "clay", city(0, brown, 2, 0, 100, null, null), "hungry", city(0, brown, 0, 100, 10, null, null), "broken",
                city(0, brown, 0, 100, 100, null, new CoreView.Campaign(1, "riches", "rule", 0, 1000, 50, new int[] {0, 0, 0, 0}, 0, null)), "war",
                city(0, brown, 2, 0, 0, new CoreView.Demand(1, "rule", 1000, 40, 90, 30), null), "army");
        want.forEach((c, w) -> test.assertTrue(Interpreters.matter(c).equals(w), "not " + w + " but " + Interpreters.matter(c)));
        // A truce changes what they say, and to the fierce it is a trick.
        CoreView truce = view(brown, pink, List.of(new CoreView.Truce(0, 1, 500)));
        test.assertTrue(said(Interpreters.ours(truce, fine, KIND, false)).contains("truce.fierce"), "no truce");
        test.assertTrue(said(Interpreters.ours(view(brown, pink, List.of(new CoreView.Truce(0, 1, 50))), fine, KIND, false)).contains("foe.fierce"), "a truce that is over");
        // A companion tells the same of a friend and of a rival, each in its own way.
        CoreView.City poor = city(1, pink, 0, 20, 100, null, null);
        test.assertTrue(said(Interpreters.theirs(war, 0, poor, KIND, false)).equals(List.of("they.clay.foe", "beside.foe.fierce", "they.you.like")), "of a rival " + Interpreters.theirs(war, 0, poor, KIND, false));
        test.assertTrue(said(Interpreters.theirs(war, 0, city(2, brown, 0, 20, 100, null, null), null, true)).equals(List.of("hello.rider", "they.clay.friend", "beside.friend.fierce")), "of a friend");
        // Someone of first clay is from nowhere and takes no side.
        test.assertTrue(said(Interpreters.theirs(war, Interpreters.FIRST, poor, KIND, true)).equals(List.of("hello.first", "they.clay.first", "they.you.like")), "of first clay " + Interpreters.theirs(war, Interpreters.FIRST, poor, KIND, true));
        test.assertTrue(said(Interpreters.theirs(war, Interpreters.FIRST, fine, null, false)).equals(List.of("they.fine.first")), "of first clay, of a city that does not know the player");
        test.succeed();
    }

    @GameTest
    public void everythingTheySayHasWords(GameTestHelper test) {
        Set<String> all = new HashSet<>(List.of("hello", "hello.rider", "hello.first"));
        for (String m : List.of("army", "hungry", "clay", "broken", "war", "fine")) all.addAll(List.of("we." + m, "they." + m + ".friend", "they." + m + ".foe", "they." + m + ".first"));
        // What someone of first clay writes as they rise.
        for (int n = 1; n <= 8; n++) all.add("story." + n);
        for (String t : List.of("unknown", "feeder", "disaster", "guardian", "thief", "weather")) all.add("you." + t);
        for (String t : List.of("hate", "like", "wonder")) all.add("they.you." + t);
        for (Interpreters.Side s : Interpreters.Side.values()) for (Interpreters.Voice v : Interpreters.Voice.values()) all.addAll(List.of(s.id() + "." + v.id(), "beside." + s.id() + "." + v.id()));
        for (String s : all) {
            test.assertTrue(Language.getInstance().has("note.clayfolk." + s), "no words for " + s);
            String text = new Note.Line(s, List.of("Here", "There")).text().getString();
            test.assertTrue(!text.contains("%") && text.length() < 75, "not a short note: " + text);
        }
        for (String s : List.of("learns", "note", "rider")) test.assertTrue(Language.getInstance().has("message.clayfolk.interpreter." + s), "no words for " + s);
        Note n = new Note("Pip", 2, 5, List.of(new Note.Line("we.fine", List.of()), new Note.Line("foe.plain", List.of("There"))));
        FriendlyByteBuf b = new FriendlyByteBuf(Unpooled.buffer());
        Note.STREAM_CODEC.encode(b, n);
        test.assertTrue(Note.STREAM_CODEC.decode(b).equals(n), "changed on the way");
        test.assertTrue(copy(Note.CODEC, n).equals(n), "changed in store");
        test.succeed();
    }

    private static <T> T copy(Codec<T> codec, T x) {
        return codec.parse(JsonOps.INSTANCE, codec.encodeStart(JsonOps.INSTANCE, x).getOrThrow()).getOrThrow();
    }

    /** Whoever goes raiding most talks like it. */
    @GameTest
    public void voicesFitTheirPeople(GameTestHelper test) throws IOException {
        String balance = Cities.readBalance();
        Matcher m = Pattern.compile("(?m)^name = \"(.*)\"\\s+^raid_percent = (\\d+)").matcher(balance);
        List<Integer> raids = new ArrayList<>();
        while (m.find()) raids.add(Integer.parseInt(m.group(2)));
        test.assertTrue(raids.size() == Faction.values().length, raids.size() + " factions");
        for (int i = 0; i < raids.size(); i++) {
            Interpreters.Voice want = raids.get(i) >= 70 ? Interpreters.Voice.FIERCE : raids.get(i) <= 30 ? Interpreters.Voice.GENTLE : Interpreters.Voice.PLAIN;
            test.assertTrue(Interpreters.Voice.of(i) == want, Faction.of(i) + " should be " + want);
        }
        test.succeed();
    }

    /** At a real camp: only for a friend of long standing, only after they have learned, and not all the time. */
    @GameTest(maxTicks = 2400, skyAccess = true)
    public void aCampLearnsToWrite(GameTestHelper test) {
        Cities cities = Clayfolk.cities();
        if (Clayfolk.status() == null) {
            test.succeed();
            return;
        }
        ServerPlayer p = Steps.survivor(test);
        Steps.visit(test, p);
        String me = p.getStringUUID();
        int[] from = {-1};
        test.onEachTick(() -> p.setHealth(p.getMaxHealth()));
        test.onEachTick(() -> {
            if (from[0] >= 0) return;
            BlockPos camp = cities.nearestCamp(p.getX(), p.getZ(), 100);
            Site s = camp == null ? null : cities.site(cities.cityAt(camp));
            CoreView.City c = s == null ? null : cities.view().cities().get(s.city);
            if (c == null) return;
            from[0] = s.city;
            long day = 24_000, now = 100 * day;
            CoreView.City town = city(s.city, c.faction(), 0, 100, 100, null, null);
            CoreView v = at(cities.view(), now);
            List<Interpreters.Tongue> kept = new ArrayList<>();
            Interpreters i = new Interpreters(cities, kept);
            i.ours(p, s, v, town, new CoreView.Relation("trade", "feeder", 70, now - 5 * day, 0));
            test.assertTrue(kept.isEmpty(), "for someone they hardly know");
            i.ours(p, s, v, town, new CoreView.Relation("trade", "feeder", 30, 0, 0));
            test.assertTrue(kept.isEmpty(), "for someone they do not trust");
            i.ours(p, s, v, town, KIND);
            i.ours(p, s, at(v, now + 2 * day), town, KIND);
            test.assertTrue(kept.size() == 1 && kept.getFirst().last == 0, "nobody learns, or too fast");
            i.ours(p, s, at(v, now + 3 * day), town, new CoreView.Relation("avoid", "thief", 10, 0, 0));
            test.assertTrue(kept.getFirst().last == 0, "for someone they trust no more");
            i.ours(p, s, at(v, now + 3 * day), town, KIND);
            long first = kept.getFirst().last;
            test.assertTrue(first == now + 3 * day, "no note");
            i.ours(p, s, at(v, now + 4 * day), town, KIND);
            test.assertTrue(kept.getFirst().last == first, "another one too soon");
            CoreView.City besieged = city(s.city, c.faction(), 0, 100, 100, new CoreView.Demand(s.city, "rule", now + 5 * day, 40, 90, 30), null);
            i.ours(p, s, at(v, now + 4 * day), besieged, KIND);
            i.ours(p, s, at(v, now + 4 * day + 5000), besieged, KIND);
            test.assertTrue(kept.getFirst().last == now + 4 * day && kept.getFirst().said.equals("army"), "an army is worth one note, not " + kept.getFirst().last);
            // As it is after the world was closed and opened.
            Interpreters.Tongue read = copy(Interpreters.Tongue.CODEC, kept.getFirst());
            test.assertTrue(read.city == s.city && read.player.equals(me) && read.since == now && read.last == now + 4 * day && read.said.equals("army") && read.about == kept.getFirst().about, "forgotten");
            // One in a pouch counts too.
            ItemStack pouch = new ItemStack(FolkContent.POUCH);
            pouch.set(FolkContent.POUCH_DATA, List.of(new Rider("Asleep", 0, 0, 0), new Rider("Stray", -1, -1, 10), new Rider("Nib", 0, 0, 9)));
            p.getInventory().add(pouch);
            test.assertTrue(Interpreters.rider(v, p).name().equals("Nib"), "not found in a pouch");
            // A companion from elsewhere.
            CoreView.Brief home = v.all().stream().filter(b -> b.id() != s.city).findFirst().orElseThrow();
            Rider r = new Rider("Oldie", home.faction(), home.id(), Rider.MAX_HEALTH);
            kept.clear();
            kept.add(new Interpreters.Tongue(home.id(), me, -2, now, 0, ""));
            i.theirs(p, r, at(v, now + day), town, KIND);
            test.assertTrue(notes(p).isEmpty(), "it cannot know hands yet");
            i.theirs(p, r, at(v, now + 3 * day), town, KIND);
            i.theirs(p, r, at(v, now + 4 * day), town, KIND);
            test.assertTrue(notes(p).size() == 1 && notes(p).getFirst().writer().equals("Oldie") && notes(p).getFirst().lines().getFirst().say().equals("hello.rider"), "from the companion " + notes(p));
        });
        test.succeedWhen(() -> {
            test.assertTrue(from[0] >= 0, "no camp yet");
            // What the camp wrote is brought over.
            test.assertTrue(test.getLevel().getEntitiesOfClass(ItemEntity.class, p.getBoundingBox().inflate(32), e -> e.getItem().is(FolkContent.NOTE)).stream().anyMatch(e -> NoteItem.note(e.getItem()).city() == from[0]), "nobody brought it");
            Steps.leave(p);
        });
    }

    private static List<Note> notes(ServerPlayer p) {
        List<Note> out = new ArrayList<>();
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) if (p.getInventory().getItem(i).is(FolkContent.NOTE)) out.add(NoteItem.note(p.getInventory().getItem(i)));
        return out;
    }

    private static CoreView at(CoreView v, long now) {
        return new CoreView(now, v.all(), v.cities(), v.deposits(), v.longWalls(), v.truces(), v.envoys(), v.outposts(), v.news(), v.fires(), v.borders());
    }
}

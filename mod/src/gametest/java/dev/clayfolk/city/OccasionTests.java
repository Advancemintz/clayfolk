package dev.clayfolk.city;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.clayfolk.Clayfolk;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.phys.Vec3;

/** Feasts and quiet days: when there is one, and what people do. */
public final class OccasionTests {
    private static final long DAWN = StreetTests.DAWN, DAY = Scene.DAY;

    private static Scene scene(Site s, Streets map, Occasion... days) {
        return StreetTests.scene(s, map, 0, 0).with(new Works(s.buildings.get(1).door().at(), null, List.of(), Map.of(), List.of(days), List.of(), null, null, 0, 0));
    }

    private static Occasion quiet(Site s, long day) {
        return new Occasion(false, day, List.of(s.buildings.get(0).door().at(), s.buildings.get(4).door().at()));
    }

    private static Boolean of(int city, String news) {
        var n = JsonParser.parseString(news).getAsJsonObject();
        return Occasion.of(n.get("kind").getAsString(), n, city);
    }

    @GameTest
    public void newsMeansSomething(GameTestHelper test) {
        String lost = "{kind:raid,city:1,from:2,won:true,yielded:false}", held = "{kind:raid,city:1,from:2,won:false,yielded:false}", gave = "{kind:raid,city:1,from:2,won:false,yielded:true}", strays = "{kind:raid,city:1,from:null,won:true,yielded:false}";
        test.assertTrue(!of(1, lost) && of(2, lost) && of(3, lost) == null, "a lost raid");
        test.assertTrue(of(1, held) && !of(2, held), "one that was held");
        test.assertTrue(!of(1, gave) && of(2, gave), "one who gave in");
        test.assertTrue(!of(1, strays) && of(2, strays) == null, "strays");
        test.assertTrue(of(1, "{kind:district,city:1}") && of(1, "{kind:truce,city:1,with:2}") && of(2, "{kind:truce,city:1,with:2}") == null && of(1, "{kind:stage,city:1}") == null, "the rest");
        test.succeed();
    }

    /** Always a day that has not begun, a loss before a feast, and not a feast every day. */
    @GameTest
    public void aDayIsKeptForIt(GameTestHelper test) {
        List<Occasion> all = new ArrayList<>();
        test.assertTrue(Occasion.plan(all, true, DAWN) && all.getFirst().day() == DAWN + DAY, "at dawn: " + all);
        test.assertTrue(!Occasion.plan(all, true, DAWN + 30_000), "two feasts: " + all);
        test.assertTrue(Occasion.plan(all, false, DAWN + 23_999) && all.size() == 1 && !all.getFirst().feast(), "a loss is not mourned: " + all);
        test.assertTrue(!Occasion.plan(all, true, DAWN + 23_999) && !Occasion.plan(all, false, DAWN + 5), "something else on a quiet day: " + all);
        test.succeed();
    }

    @GameTest
    public void rubbleIsFoundBeforeTheDayBegins(GameTestHelper test) {
        Site s = StreetTests.town(16);
        Occasion.plan(s.occasions, false, DAWN + 100);
        test.assertTrue(Occasion.think(s, DAWN + 200) == null && s.occasions.getFirst().rubble().isEmpty(), "rubble at " + s.occasions);
        s.buildings.get(2).gaps.add(3);
        test.assertTrue(Occasion.think(s, DAWN + 400) == null && s.occasions.getFirst().rubble().equals(List.of(s.buildings.get(2).door().at())), "rubble at " + s.occasions);
        Occasion today = s.occasions.getFirst();
        s.buildings.get(5).gaps.add(3);
        test.assertTrue(Occasion.think(s, DAWN + DAY + 100) == today, "nobody hears of it");
        test.assertTrue(Occasion.think(s, DAWN + DAY + 300) == null && s.occasions.equals(List.of(today)), "it changed on the day itself");
        test.assertTrue(Occasion.think(s, DAWN + DAY * 3) == null && s.occasions.isEmpty(), "never over");
        test.succeed();
    }

    /** Only what can be seen at that hour. */
    @GameTest
    public void whatIsGoingOn(GameTestHelper test) {
        List<Occasion> all = List.of(new Occasion(true, DAWN, List.of()), new Occasion(false, DAWN + DAY, List.of()));
        String[] want = {null, null, "feast", "feast", null, null, "quiet", "quiet", null, null, null};
        long[] at = {0, 5000, 9000, 14_000, 16_000, DAY + 10, DAY + 4000, DAY + 11_000, DAY + 13_000, DAY * 2 + 9000, -DAY + 9000};
        for (int i = 0; i < at.length; i++) test.assertTrue(java.util.Objects.equals(Occasion.going(all, DAWN + at[i]), want[i]), "at " + at[i] + " it is " + Occasion.going(all, DAWN + at[i]));
        test.succeed();
    }

    @GameTest
    public void itSurvivesTheWireAndTheDisk(GameTestHelper test) {
        Site s = StreetTests.town(16);
        s.occasions.add(new Occasion(true, DAWN, List.of()));
        s.occasions.add(quiet(s, DAWN + DAY));
        FriendlyByteBuf b = new FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        Occasion.write(b, s.occasions);
        test.assertTrue(Occasion.read(b).equals(s.occasions), "changed on the wire");
        var ops = RegistryOps.create(JsonOps.INSTANCE, test.getLevel().registryAccess());
        var json = Site.CODEC.encodeStart(ops, s).getOrThrow();
        test.assertTrue(Site.CODEC.parse(ops, json).getOrThrow().occasions.equals(s.occasions), "changed on the disk");
        json.getAsJsonObject().remove("occasions");
        test.assertTrue(Site.CODEC.parse(ops, json).getOrThrow().occasions.isEmpty(), "an older world");
        test.succeed();
    }

    /** All day and all night, on such a day, before one and after one. */
    @GameTest(maxTicks = 100)
    public void nobodyLeapsOnSuchADay(GameTestHelper test) {
        Site s = StreetTests.town(16);
        Streets map = Streets.of(s);
        for (long day : new long[] {DAWN - DAY, DAWN, DAWN + DAY}) {
            for (Occasion o : List.of(new Occasion(true, day, List.of()), quiet(s, day))) StreetTests.everyDay(test, map, () -> scene(s, Streets.of(s), o), () -> scene(s, Streets.read(map.write()), o));
        }
        test.succeed();
    }

    /** From a night's sleep to the next one without a leap, with nothing to do all day. */
    @GameTest(maxTicks = 100)
    public void theyDanceLateAndMournInQuiet(GameTestHelper test) {
        Site s = StreetTests.town(16);
        Streets map = Streets.of(s);
        Scene plain = scene(s, map), feast = scene(s, map, new Occasion(true, DAWN, List.of())), quiet = scene(s, map, quiet(s, DAWN));
        List<Map<Scene.Act, Integer>> all = new ArrayList<>();
        int late = 0, early = 0;
        for (Scene c : List.of(plain, feast, quiet)) {
            Map<Scene.Act, Integer> seen = new EnumMap<>(Scene.Act.class);
            for (int i = 0; i < 60; i++) {
                Soldier it = new Soldier(i, 1, Soldier.REST, -1, 0, DAWN - 9000, DAWN + 40_000);
                Scene.Pose last = null;
                for (long now = DAWN - 1000; now < DAWN + 28_000; now++) {
                    Scene.Pose p = c.pose(it, now);
                    if (last != null && p.act() != Scene.Act.HIDDEN && last.act() != Scene.Act.HIDDEN) test.assertTrue(StreetTests.jump(p, last) < 0.4, i + " leapt at " + (now - DAWN) + " from " + last + " to " + p);
                    last = p;
                    if (now % 100 != 0 || now >= DAWN + DAY) continue;
                    seen.merge(p.act(), 1, Integer::sum);
                    if (now == DAWN + 13_500) {
                        if (c == feast && p.act() != Scene.Act.HIDDEN) late++;
                        if (c == plain && p.act() != Scene.Act.HIDDEN) early++;
                    }
                }
            }
            all.add(seen);
        }
        Clayfolk.LOG.info("A usual day, a feast and a quiet day: {}. Up late: {} and {} of 60", all, early, late);
        test.assertTrue(!all.get(0).containsKey(Scene.Act.DANCE) && !all.get(0).containsKey(Scene.Act.MOURN), "on a usual day: " + all.get(0));
        test.assertTrue(all.get(1).getOrDefault(Scene.Act.DANCE, 0) > 500 && all.get(1).getOrDefault(Scene.Act.CHEER, 0) > 200 && late > 50 && early < 30, "at the feast: " + all.get(1) + ", " + late + " up late");
        test.assertTrue(all.get(2).getOrDefault(Scene.Act.MOURN, 0) > 1500 && all.get(2).getOrDefault(Scene.Act.SWEEP, 0) > 200 && !all.get(2).containsKey(Scene.Act.TALK) && !all.get(2).containsKey(Scene.Act.DANCE), "on the quiet day: " + all.get(2));
        int lit = feast.torches(DAWN + 10_000).size();
        test.assertTrue(lit >= 4 && feast.torches(DAWN + 3000).isEmpty() && feast.torches(DAWN + 20_000).isEmpty() && quiet.torches(DAWN + 10_000).isEmpty() && plain.torches(DAWN + 10_000).isEmpty(), lit + " torches");
        test.succeed();
    }

    /** What the core says reaches the city, and players on the way it is sent. */
    @GameTest
    public void theCityHearsOfIt(GameTestHelper test) {
        Cities cities = Clayfolk.cities();
        Site s = cities.sites().stream().filter(x -> !x.ruin).findFirst().orElse(null);
        if (s == null) {
            test.succeed();
            return;
        }
        List<Occasion> had = List.copyOf(s.occasions);
        s.occasions.clear();
        cities.tell(JsonParser.parseString("{kind:district,city:" + s.city + ",districts:1,great:false}").getAsJsonObject());
        List<Occasion> now = List.copyOf(s.occasions);
        s.occasions.clear();
        s.occasions.addAll(had);
        test.assertTrue(now.size() == 1 && now.getFirst().feast() && now.getFirst().day() > cities.clock(), "planned: " + now);
        test.succeed();
    }
}

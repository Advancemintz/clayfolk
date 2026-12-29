package dev.clayfolk.city;

import com.google.gson.JsonParser;
import dev.clayfolk.Clayfolk;
import dev.clayfolk.folk.Found;
import dev.clayfolk.test.Steps;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Who answers to whom, as the game shows it. Who breaks away is tested in the core. */
public final class EmpireTests {
    private static final List<String> CAUSES = List.of("strain", "hunger", "defeat", "avatar", "neglect");

    @GameTest
    public void thereAreWordsForEverything(GameTestHelper test) {
        for (String c : CAUSES) for (String k : List.of("screen.clayfolk.unrest.", "message.clayfolk.rebelled.")) test.assertTrue(Language.getInstance().has(k + c), "no words for " + k + c);
        for (String k : List.of("screen.clayfolk.capital", "screen.clayfolk.rules", "screen.clayfolk.liege", "screen.clayfolk.unrest.most", "screen.clayfolk.side", "message.clayfolk.rebelled.joined", "message.clayfolk.heir", "message.clayfolk.freed", "message.clayfolk.blamed",
                "message.clayfolk.side.stay", "message.clayfolk.side.go", "message.clayfolk.side.stranger", "message.clayfolk.side.enough",
                "chronicle.clayfolk.rebelled", "chronicle.clayfolk.heir")) test.assertTrue(Language.getInstance().has(k), "no words for " + k);
        test.succeed();
    }

    private static CoreView.City city(int id, CoreView.Bond bond) {
        return new CoreView.City(id, 1, 0, 0, 3, 0, false, 60, 0, 0, 0, 0, 0, 0, true, null, false, List.of(), List.of(), List.of(), null, null, java.util.Map.of(), null, null, null, null, null, null, null, null, bond);
    }

    private static CoreView.Brief brief(int id, int liege, boolean alive) {
        return new CoreView.Brief(id, id, 0, 0, 3, 60, alive, liege);
    }

    private static List<String> keys(Cities cities, CoreView view, CoreView.City c, boolean friend) {
        return Empires.lines(cities, view, c, friend).stream().map(Component::getContents).map(t -> ((TranslatableContents) t).getKey().replace("screen.clayfolk.", "")).toList();
    }

    @GameTest(maxTicks = 400)
    public void onlyFriendsHearHowTheyFeel(GameTestHelper test) {
        Cities cities = Clayfolk.cities();
        if (Clayfolk.status() == null) {
            test.succeed();
            return;
        }
        // Names come from the real world, which has at least two.
        test.succeedWhen(() -> {
            test.assertTrue(cities.seen() != null && cities.seen().all().size() > 1, "no cities yet");
            CoreView view = view(brief(0, 0, true), brief(1, 0, true), brief(2, 0, true), brief(3, 0, false));
            test.assertTrue(Empires.subjects(view, 0).equals(List.of(1, 2)), "rules " + Empires.subjects(view, 0));
            expect(test, keys(cities, view, city(0, null), false), "capital");
            expect(test, keys(cities, view, city(1, new CoreView.Bond(80, "defeat")), false), "liege");
            expect(test, keys(cities, view, city(1, new CoreView.Bond(10, "defeat")), true), "liege");
            expect(test, keys(cities, view, city(1, new CoreView.Bond(40, "defeat")), true), "liege", "unrest.defeat");
            expect(test, keys(cities, view, city(1, new CoreView.Bond(80, "defeat")), true), "liege", "unrest.most");
            expect(test, keys(cities, view(brief(0, 0, true), brief(1, 0, true)), city(0, null), true), "rules");
            expect(test, keys(cities, view(brief(0, 0, true), brief(1, 1, true)), city(0, null), true));
            // What stands of the wall around them.
            for (int done : new int[] {0, 2, 3}) {
                CoreView walled = new CoreView(0, view.all(), java.util.Map.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), java.util.Set.of(), java.util.Map.of(0, new CoreView.Border(done, 3, 900)));
                String[] more = done == 0 ? new String[0] : new String[] {done == 3 ? "great_wall" : "great_wall.part"};
                for (int id : new int[] {0, 1}) {
                    expect(test, keys(cities, walled, city(id, null), true), java.util.stream.Stream.concat(java.util.stream.Stream.of(id == 0 ? "capital" : "liege"), java.util.Arrays.stream(more)).toArray(String[]::new));
                }
            }
        });
    }

    /** A friend of a city with this bond comes with a banner. */
    private static Sides.Answer answer(CoreView view, CoreView.Bond bond, int trust, net.minecraft.world.item.DyeColor dye) {
        CoreView.City c = new CoreView.City(1, 1, 0, 0, 3, 0, false, 60, 0, 0, 0, 0, 0, 0, true, null, false, List.of(), List.of(), List.of(), null, null,
                java.util.Map.of("ann", new CoreView.Relation("trade", "feeder", trust, 0, 0)), null, null, null, null, null, null, null, null, bond);
        return Sides.answer(view, c, "ann", dye.getId());
    }

    @GameTest
    public void theColourOfABannerTellsThemToStayOrGo(GameTestHelper test) {
        CoreView view = view(brief(0, 0, true), brief(1, 0, true));
        var ruler = Faction.of(0).dye;
        var other = Faction.of(1).dye;
        CoreView.Bond uneasy = new CoreView.Bond(50, "defeat");
        test.assertTrue(answer(view, uneasy, 20, ruler) == Sides.Answer.STAY, "not to stay");
        test.assertTrue(answer(view, uneasy, 20, other) == Sides.Answer.GO, "not to go");
        test.assertTrue(answer(view, uneasy, 5, other) == Sides.Answer.STRANGER, "it listens to strangers");
        test.assertTrue(answer(view, new CoreView.Bond(50, "defeat", java.util.Set.of("ann")), 20, other) == Sides.Answer.ENOUGH, "it listens twice");
        test.assertTrue(answer(view, new CoreView.Bond(20, "defeat"), 20, other) == Sides.Answer.NONE, "it is content");
        test.assertTrue(answer(view, null, 20, other) == Sides.Answer.NONE, "it answers to nobody");
        test.succeed();
    }

    @GameTest(maxTicks = 400)
    public void anEmpireFliesOneFlag(GameTestHelper test) {
        BlockPos at = WallTests.country(test, 9200, 13_600, 32);
        CoreView two = view(brief(0, 0, true), brief(1, 0, true)), free = view(brief(0, 0, true), brief(1, 1, true));
        test.assertTrue(Flags.empire(two, 0) == 0 && Flags.empire(two, 1) == 0 && Flags.empire(free, 0) == -1 && Flags.empire(free, 1) == -1 && Flags.empire(two, -7) == -1, "the wrong flag");
        WallTests.ready(test, at, 16, () -> {
            Site s = new Site(1, 1, at, 0, 0, List.of(), 0, false, "", java.util.Map.of(), List.of(), List.of(), List.of());
            Flags flags = new Flags();
            flags.show(test.getLevel(), s, two);
            var up = flags.up(1);
            test.assertTrue(up != null && up.getItemStack().is(net.minecraft.world.item.Items.BANNER.pick(Faction.of(0).dye)), "no flag of its ruler");
            test.assertTrue(up.getItemStack().get(net.minecraft.core.component.DataComponents.BANNER_PATTERNS).layers().size() == 1, "nothing on it");
            flags.show(test.getLevel(), s, two);
            test.assertTrue(flags.up(1) == up, "it put up another");
            flags.show(test.getLevel(), s, view(brief(0, 0, true), brief(1, 2, true), brief(2, 2, true)));
            test.assertTrue(up.isRemoved() && flags.up(1).getItemStack().is(net.minecraft.world.item.Items.BANNER.pick(Faction.of(2).dye)), "still the old flag");
            var last = flags.up(1);
            flags.show(test.getLevel(), s, free);
            test.assertTrue(last.isRemoved() && flags.up(1) == null, "it still flies a flag");
            test.succeed();
        });
    }

    @GameTest
    public void aBorderIsClosed(GameTestHelper test) {
        CoreView.Brief[] all = {brief(0, 0, true), brief(1, 0, true), brief(2, 2, true)};
        for (int done = 0; done <= 4; done++) {
            CoreView v = new CoreView(0, List.of(all), java.util.Map.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), java.util.Set.of(), java.util.Map.of(0, new CoreView.Border(done, 4, 100)));
            test.assertTrue(Empires.closed(v, 0) == (done == 4) && Empires.closed(v, 1) == (done == 4), done + " of 4 stretches");
            test.assertTrue(!Empires.closed(v, 2) && !Empires.closed(v, 7) && !Empires.closed(v, -1), "a wall that is not theirs");
        }
        test.succeed();
    }

    private static CoreView view(CoreView.Brief... all) {
        return new CoreView(0, List.of(all), java.util.Map.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), java.util.Set.of(), java.util.Map.of());
    }

    private static void expect(GameTestHelper test, List<String> got, String... want) {
        test.assertTrue(got.equals(List.of(want)), "it says " + got + " and not " + List.of(want));
    }

    /** In the real world: a camp comes to answer to a rival, and has had enough. */
    @GameTest(maxTicks = 1600, skyAccess = true)
    public void aCampAnswersToARival(GameTestHelper test) {
        Cities cities = Clayfolk.cities();
        if (Clayfolk.status() == null) {
            test.succeed();
            return;
        }
        ServerPlayer p = Steps.survivor(test);
        Steps.visit(test, p);
        int[] us = {-1}, step = {0};
        boolean[] seen = {false};
        test.onEachTick(() -> {
            p.setHealth(p.getMaxHealth());
            if (us[0] >= 0 && cities.flag(us[0]) != null) p.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, cities.flag(us[0]).position().add(0, 1, 0));
            seen[0] |= Found.has(p, "empire");
            if (step[0] == 0 && cities.swear(p)) {
                us[0] = cities.cityAt(cities.nearestCamp(p.getX(), p.getZ(), 1000));
                step[0] = 1;
            }
            if (step[0] == 1 && cities.seen().cities().get(us[0]) instanceof CoreView.City c && c.bond() != null) {
                int liege = cities.seen().all().get(us[0]).liege();
                test.assertTrue(liege != us[0] && Empires.subjects(cities.seen(), liege).contains(us[0]), "it answers to itself");
                test.assertTrue(c.bond().unrest() == 0 && CAUSES.contains(c.bond().cause()), "it feels " + c.bond());
                test.assertTrue(cities.describe().contains("answers to " + cities.name(liege)), cities.describe());
                // Not at the top of it yet, and among friends.
                for (int i = 0; i < 3; i++) cities.deed(p, us[0], "gift", 10);
                com.google.gson.JsonObject o = new com.google.gson.JsonObject();
                o.addProperty("act", "swear");
                o.addProperty("city", us[0]);
                o.addProperty("to", liege);
                o.addProperty("unrest", 50);
                cities.send(o);
                step[0] = 4;
            }
            if (step[0] == 4 && cities.seen().cities().get(us[0]) instanceof CoreView.City c && c.bond() != null && c.bond().unrest() >= 30 && c.relations().get(p.getStringUUID()) instanceof CoreView.Relation r && r.trust() >= Sides.TRUST) {
                int liege = cities.seen().all().get(us[0]).liege();
                ItemStack flags = new ItemStack(Items.BANNER.pick(Faction.of(cities.seen().all().get(liege).faction()).dye), 2);
                BlockPos fire = cities.site(us[0]).center;
                test.assertTrue(cities.offer(p, fire, flags) && flags.getCount() == 1, "they did not take it");
                test.assertTrue(!cities.offer(p, fire, flags) && flags.getCount() == 1, "they took another");
                test.assertTrue(Found.has(p, "side"), "nobody took note of the banner");
                step[0] = 5;
            }
            // Once they are free the flag comes down, so not before it was seen.
            if (step[0] == 5 && seen[0] && cities.seen().cities().get(us[0]) instanceof CoreView.City c && c.bond() != null && c.bond().told().contains(p.getStringUUID())) {
                int liege = cities.seen().all().get(us[0]).liege();
                test.assertTrue(cities.rebel(p), "nobody to rebel");
                tell(cities, "{\"kind\":\"blamed\",\"city\":" + liege + ",\"player\":\"" + p.getStringUUID() + "\",\"of\":" + us[0] + "}");
                tell(cities, "{\"kind\":\"blamed\",\"city\":" + liege + ",\"player\":\"nobody\",\"of\":" + us[0] + "}");
                for (String cause : CAUSES) tell(cities, "{\"kind\":\"rebelled\",\"city\":" + us[0] + ",\"from\":" + liege + ",\"cause\":\"" + cause + "\",\"leader\":" + us[0] + "}");
                tell(cities, "{\"kind\":\"rebelled\",\"city\":" + liege + ",\"from\":" + us[0] + ",\"cause\":\"strain\",\"leader\":" + us[0] + "}");
                tell(cities, "{\"kind\":\"heir\",\"city\":" + us[0] + ",\"of\":" + liege + ",\"cities\":2}");
                tell(cities, "{\"kind\":\"freed\",\"city\":" + us[0] + ",\"cities\":2}");
                step[0] = 2;
            }
            if (step[0] == 2 && (cities.seen().all().get(us[0]).liege() == us[0] || cities.seen().cities().get(us[0]) instanceof CoreView.City c && c.bond() != null && c.bond().unrest() == 100)) step[0] = 3;
        });
        test.succeedWhen(() -> {
            test.assertTrue(seen[0], "they never saw the flag, at step " + step[0] + ". " + (us[0] < 0 ? "No camp" : cities.flag(us[0]) == null ? "It is not up" : "It is at " + cities.flag(us[0]).position() + ", and they are at " + p.position()) + ". " + cities.describe());
            test.assertTrue(step[0] == 3, "only got to step " + step[0] + ": " + cities.describe());
            Steps.leave(p);
        });
    }

    private static void tell(Cities cities, String news) {
        cities.tell(JsonParser.parseString(news).getAsJsonObject());
    }
}

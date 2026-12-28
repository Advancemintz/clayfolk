package dev.clayfolk.city;

import com.google.gson.JsonParser;
import dev.clayfolk.Clayfolk;
import dev.clayfolk.test.Steps;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;

/** Who answers to whom, as the game shows it. Who breaks away is tested in the core. */
public final class EmpireTests {
    private static final List<String> CAUSES = List.of("strain", "hunger", "defeat", "avatar", "neglect");

    @GameTest
    public void thereAreWordsForEverything(GameTestHelper test) {
        for (String c : CAUSES) for (String k : List.of("screen.clayfolk.unrest.", "message.clayfolk.rebelled.")) test.assertTrue(Language.getInstance().has(k + c), "no words for " + k + c);
        for (String k : List.of("screen.clayfolk.capital", "screen.clayfolk.rules", "screen.clayfolk.liege", "screen.clayfolk.unrest.most", "message.clayfolk.rebelled.joined", "message.clayfolk.heir", "message.clayfolk.freed",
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
        });
    }

    private static CoreView view(CoreView.Brief... all) {
        return new CoreView(0, List.of(all), java.util.Map.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), java.util.Set.of());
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
        test.onEachTick(() -> {
            p.setHealth(p.getMaxHealth());
            if (step[0] == 0 && cities.swear(p)) {
                us[0] = cities.cityAt(cities.nearestCamp(p.getX(), p.getZ(), 1000));
                step[0] = 1;
            }
            if (step[0] == 1 && cities.seen().cities().get(us[0]) instanceof CoreView.City c && c.bond() != null) {
                int liege = cities.seen().all().get(us[0]).liege();
                test.assertTrue(liege != us[0] && Empires.subjects(cities.seen(), liege).contains(us[0]), "it answers to itself");
                test.assertTrue(c.bond().unrest() == 0 && CAUSES.contains(c.bond().cause()), "it feels " + c.bond());
                test.assertTrue(cities.describe().contains("answers to " + cities.name(liege)), cities.describe());
                test.assertTrue(cities.rebel(p), "nobody to rebel");
                for (String cause : CAUSES) tell(cities, "{\"kind\":\"rebelled\",\"city\":" + us[0] + ",\"from\":" + liege + ",\"cause\":\"" + cause + "\",\"leader\":" + us[0] + "}");
                tell(cities, "{\"kind\":\"rebelled\",\"city\":" + liege + ",\"from\":" + us[0] + ",\"cause\":\"strain\",\"leader\":" + us[0] + "}");
                tell(cities, "{\"kind\":\"heir\",\"city\":" + us[0] + ",\"of\":" + liege + ",\"cities\":2}");
                tell(cities, "{\"kind\":\"freed\",\"city\":" + us[0] + ",\"cities\":2}");
                step[0] = 2;
            }
            if (step[0] == 2 && (cities.seen().all().get(us[0]).liege() == us[0] || cities.seen().cities().get(us[0]) instanceof CoreView.City c && c.bond() != null && c.bond().unrest() == 100)) step[0] = 3;
        });
        test.succeedWhen(() -> {
            test.assertTrue(step[0] == 3, "only got to step " + step[0] + ": " + cities.describe());
            Steps.leave(p);
        });
    }

    private static void tell(Cities cities, String news) {
        cities.tell(JsonParser.parseString(news).getAsJsonObject());
    }
}

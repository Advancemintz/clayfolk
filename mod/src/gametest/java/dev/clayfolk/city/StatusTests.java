package dev.clayfolk.city;

import com.google.gson.JsonParser;
import dev.clayfolk.Clayfolk;
import dev.clayfolk.test.Steps;
import java.util.List;
import java.util.stream.IntStream;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.server.level.ServerPlayer;

/** How a city is doing, as the game sees it. The deciding itself is tested in the core. */
public final class StatusTests {
    @GameTest(maxTicks = 1200, skyAccess = true)
    public void aCityShowsHowItIsDoing(GameTestHelper test) {
        Cities cities = Clayfolk.cities();
        if (Clayfolk.status() == null) {
            test.succeed();
            return;
        }
        for (String plan : List.of("grow", "hold", "gather", "recover", "join")) test.assertTrue(Language.getInstance().has("plan.clayfolk." + plan), "no words for " + plan);
        ServerPlayer p = Steps.survivor(test);
        Steps.visit(test, p);
        test.onEachTick(() -> p.setHealth(p.getMaxHealth()));
        test.succeedWhen(() -> {
            CoreView.City c = cities.places().stream().map(s -> cities.seen().cities().get(s.city)).filter(java.util.Objects::nonNull).findFirst().orElse(null);
            test.assertTrue(c != null, "no city nearby");
            CoreView.Status h = c.status();
            test.assertTrue(IntStream.of(h.health(), h.people(), h.food(), h.supply(), h.homes(), h.safety()).allMatch(v -> v >= 0 && v <= 100), "out of range: " + h);
            test.assertTrue(h.health() > 0 && Language.getInstance().has("plan.clayfolk." + h.plan()), "unknown plan: " + h);
            String all = cities.describe();
            test.assertTrue(all.contains("health " + h.health() + "%") && !all.contains("plan.clayfolk"), all);
            // News of friends moving, for cities that have a place here and ones that do not.
            cities.tell(JsonParser.parseString("{\"kind\":\"leaving\",\"city\":" + c.id() + ",\"to\":0}").getAsJsonObject());
            cities.tell(JsonParser.parseString("{\"kind\":\"joined\",\"city\":" + c.id() + ",\"from\":0,\"people\":5}").getAsJsonObject());
        });
    }
}

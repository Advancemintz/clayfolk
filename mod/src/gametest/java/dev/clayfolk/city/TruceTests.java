package dev.clayfolk.city;

import com.google.gson.JsonParser;
import dev.clayfolk.Clayfolk;
import dev.clayfolk.test.Steps;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.server.level.ServerPlayer;

/** Truces between rivals, as the game sees them. When they make and break them is tested in the core. */
public final class TruceTests {
    @GameTest(maxTicks = 1200, skyAccess = true)
    public void rivalsMakePeace(GameTestHelper test) {
        Cities cities = Clayfolk.cities();
        if (Clayfolk.status() == null) {
            test.succeed();
            return;
        }
        for (String m : List.of("truce", "truce_over", "betrayed", "refused")) test.assertTrue(Language.getInstance().has("message.clayfolk." + m), "no words for " + m);
        ServerPlayer p = Steps.survivor(test);
        Steps.visit(test, p);
        boolean[] asked = {false};
        test.onEachTick(() -> {
            p.setHealth(p.getMaxHealth());
            if (!asked[0] && cities.nearestCamp(p.getX(), p.getZ(), 1000) != null) asked[0] = cities.truce(p);
        });
        test.succeedWhen(() -> {
            test.assertTrue(asked[0], "nobody to make peace with");
            CoreView view = cities.seen();
            CoreView.Truce t = view.truces().stream().filter(x -> cities.site(x.a()) != null || cities.site(x.b()) != null).findFirst().orElse(null);
            test.assertTrue(t != null, "no truce yet");
            test.assertTrue(t.a() < t.b() && t.until() > view.now() && t.between(t.b(), t.a()), "strange truce " + t);
            test.assertTrue(view.all().get(t.a()).faction() != view.all().get(t.b()).faction(), "a truce between friends");
            int here = cities.site(t.a()) != null ? t.a() : t.b(), there = here == t.a() ? t.b() : t.a();
            // The test for allies has the same city. If it was first, they are more than at peace, and stay so.
            List<String> with = t.ally() ? cities.allies(here) : cities.truces(here);
            test.assertTrue(with.size() == 1 && cities.describe().contains((t.ally() ? "allied with " : "truce with ") + with.getFirst()), cities.describe());
            for (String kind : List.of("truce", "truce_over", "betrayed")) tell(cities, kind, here, "with", there);
            tell(cities, "betrayed", there, "with", here); // the other one has no place in the world
            tell(cities, "refused", here, "from", there);
        });
    }

    private static void tell(Cities cities, String kind, int city, String key, int other) {
        cities.tell(JsonParser.parseString("{\"kind\":\"" + kind + "\",\"city\":" + city + ",\"" + key + "\":" + other + "}").getAsJsonObject());
    }
}

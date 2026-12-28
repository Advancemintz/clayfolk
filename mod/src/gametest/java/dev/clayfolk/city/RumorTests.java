package dev.clayfolk.city;

import com.google.gson.JsonParser;
import dev.clayfolk.Clayfolk;
import dev.clayfolk.test.Steps;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.server.level.ServerPlayer;

/** What the game says about rumors. How they spread is tested in the core. */
public final class RumorTests {
    @GameTest
    public void thereIsAStoryForEverything(GameTestHelper test) {
        for (String tale : new String[] {"giver", "guardian", "killer", "thief"}) {
            for (int i = 1; i <= Rumors.LEVELS; i++) test.assertTrue(Language.getInstance().has("rumor.clayfolk." + tale + "." + i), "no words for " + tale + " " + i);
        }
        for (String m : new String[] {"message.clayfolk.rumor", "message.clayfolk.known", "rumor.clayfolk.someone"}) test.assertTrue(Language.getInstance().has(m), "no words for " + m);
        String tall = Rumors.story("thief", 3, null).getString();
        test.assertTrue(tall.equals("a giant eats houses"), tall);
        test.succeed();
    }

    /** Whoever it is about may have left, or never have been here. */
    @GameTest
    public void newsAboutAnyoneIsFine(GameTestHelper test) {
        Cities cities = Clayfolk.cities();
        if (Clayfolk.status() == null) {
            test.succeed();
            return;
        }
        ServerPlayer p = Steps.survivor(test);
        for (String who : new String[] {p.getStringUUID(), UUID.randomUUID().toString(), "steve"}) {
            cities.tell(JsonParser.parseString("{\"kind\":\"rumor\",\"city\":0,\"by\":1,\"player\":\"" + who + "\",\"tale\":\"killer\",\"level\":2}").getAsJsonObject());
            cities.tell(JsonParser.parseString("{\"kind\":\"known\",\"city\":0,\"player\":\"" + who + "\",\"tale\":\"giver\",\"level\":3}").getAsJsonObject());
        }
        Steps.leave(p);
        test.succeed();
    }
}

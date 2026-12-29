package dev.clayfolk.folk;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;

/** What the clay people sound like is made of sounds that this version of the game has. */
public final class VoiceTests {
    @GameTest
    public void everySoundIsThere(GameTestHelper test) throws java.io.IOException {
        JsonObject all;
        try (var in = new InputStreamReader(VoiceTests.class.getResourceAsStream("/assets/clayfolk/sounds.json"), StandardCharsets.UTF_8)) {
            all = JsonParser.parseReader(in).getAsJsonObject();
        }
        for (SoundEvent s : List.of(Voices.GREET, Voices.AFRAID, Voices.STEP, Voices.TOLL)) test.assertTrue(all.has(s.location().getPath()), "nothing for " + s.location());
        for (String name : all.keySet()) {
            JsonObject o = all.getAsJsonObject(name);
            test.assertTrue(Language.getInstance().has(o.get("subtitle").getAsString()), "no subtitle for " + name);
            for (JsonElement e : o.getAsJsonArray("sounds")) {
                JsonObject x = e.getAsJsonObject();
                test.assertTrue(x.get("type").getAsString().equals("event") && BuiltInRegistries.SOUND_EVENT.containsKey(Identifier.parse(x.get("name").getAsString())), name + " is made of " + x);
                double pitch = x.get("pitch").getAsDouble(), volume = x.get("volume").getAsDouble();
                // Beyond these the game cuts it off, and everyone would sound the same.
                test.assertTrue(pitch >= 0.5 && pitch <= 2 && volume > 0 && volume <= 1, name + " is out of reach: " + x);
            }
        }
        test.succeed();
    }
}

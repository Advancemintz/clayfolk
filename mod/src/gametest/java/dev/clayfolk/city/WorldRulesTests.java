package dev.clayfolk.city;

import com.google.gson.JsonObject;
import dev.clayfolk.Clayfolk;
import dev.clayfolk.mini.MiniContent;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.gamerules.GameRules;

/** What whoever runs the world can choose. */
public final class WorldRulesTests {
    /** The core hears of it once, and of nothing at all where nobody changed anything. All in one tick, as other tests share the world. */
    @GameTest
    public void theCoreIsToldOnlyOfChanges(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        GameRules rules = level.getGameRules();
        List<JsonObject> sent = new ArrayList<>();
        WorldRules w = new WorldRules();
        // Other tests beat the great ones below in this same world. Here nobody has.
        var acts = WorldRules.acts;
        WorldRules.acts = s -> 0;
        try {
            changes(test, level, rules, sent, w);
        } finally {
            WorldRules.acts = acts;
        }
        test.succeed();
    }

    private static void changes(GameTestHelper test, ServerLevel level, GameRules rules, List<JsonObject> sent, WorldRules w) {
        test.assertTrue(!w.tell(level, sent::add) && sent.isEmpty(), "it was told of " + sent);
        try {
            rules.set(WorldRules.WARS, WorldRules.Wars.PEACEFUL, level.getServer());
            rules.set(WorldRules.NEW_CAMPS, WorldRules.Camps.FEW, level.getServer());
            rules.set(WorldRules.MOST_CAMPS, 12, level.getServer());
            rules.set(WorldRules.CAMP_DISTANCE, 800, level.getServer());
            rules.set(WorldRules.AVATARS, false, level.getServer());
            test.assertTrue(w.tell(level, sent::add) && !w.tell(level, sent::add) && sent.size() == 1, "told " + sent.size() + " times");
            JsonObject o = sent.getFirst();
            test.assertTrue(o.toString().equals("{\"act\":\"settings\",\"camps\":40,\"wars\":0,\"avatars\":false,\"most_camps\":12,\"reach\":800}"), o.toString());
        } finally {
            usual(level);
        }
        test.assertTrue(w.tell(level, sent::add) && sent.getLast().size() == 1, "it was not told that all is as usual again: " + sent.getLast());
        // How often the Legion comes up, and how many of the great ones below a player has beaten.
        try {
            rules.set(WorldRules.KILN_PARTIES, WorldRules.Parties.FEW, level.getServer());
            WorldRules.acts = s -> 2;
            test.assertTrue(w.tell(level, sent::add) && sent.getLast().toString().equals("{\"act\":\"settings\",\"kiln_parties\":50,\"acts\":2}"), sent.getLast().toString());
            rules.set(WorldRules.KILN_PARTIES, WorldRules.Parties.NONE, level.getServer());
            WorldRules.acts = s -> 0;
            test.assertTrue(w.tell(level, sent::add) && sent.getLast().toString().equals("{\"act\":\"settings\",\"kiln_parties\":0}"), sent.getLast().toString());
        } finally {
            usual(level);
        }
        test.assertTrue(w.tell(level, sent::add) && sent.getLast().size() == 1, "it was not told that all is as usual again: " + sent.getLast());
        // In the land below the Legion is at home, and nothing comes up.
        WorldRules.acts = s -> 3;
        ServerLevel below = level.getServer().getLevel(dev.clayfolk.under.UnderContent.UNDERCLAY);
        test.assertTrue(w.tell(level, sent::add) && sent.getLast().get("acts").getAsInt() == 3, "the land above was not told of three: " + sent.getLast());
        if (below != null) test.assertTrue(!new WorldRules().tell(below, sent::add), "the land below was told of " + sent.getLast());
    }

    private static void usual(ServerLevel level) {
        GameRules rules = level.getGameRules();
        rules.set(WorldRules.WARS, WorldRules.Wars.USUAL, level.getServer());
        rules.set(WorldRules.NEW_CAMPS, WorldRules.Camps.USUAL, level.getServer());
        rules.set(WorldRules.MOST_CAMPS, WorldRules.MOST, level.getServer());
        rules.set(WorldRules.CAMP_DISTANCE, WorldRules.FAR, level.getServer());
        rules.set(WorldRules.AVATARS, true, level.getServer());
        rules.set(WorldRules.HUNTS, true, level.getServer());
        rules.set(WorldRules.KILN_PARTIES, WorldRules.Parties.USUAL, level.getServer());
    }

    /** The running core takes them, and carries on. */
    @GameTest
    public void theCoreTakesThem(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        Cities cities = Clayfolk.cities();
        boolean core = Clayfolk.status() != null;
        try {
            level.getGameRules().set(WorldRules.WARS, WorldRules.Wars.PEACEFUL, level.getServer());
            level.getGameRules().set(WorldRules.CAMP_DISTANCE, 800, level.getServer());
            test.assertTrue(cities.skip(0) == core, "it stopped");
        } finally {
            usual(level);
        }
        test.assertTrue(cities.skip(0) == core, "it stopped when all was as usual again");
        test.runAfterDelay(5, () -> {
            test.assertTrue((Clayfolk.status() != null) == core, "it stopped later on");
            test.succeed();
        });
    }

    @GameTest
    public void avatarsLeavePlayersAlone(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        ServerPlayer p = test.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.SURVIVAL);
        try {
            test.assertTrue(Hunts.fair(level, p), "no hunts at all");
            level.getGameRules().set(WorldRules.HUNTS, false, level.getServer());
            test.assertTrue(!Hunts.fair(level, p), "it hunts all the same");
            level.getGameRules().set(WorldRules.HUNTS, true, level.getServer());
            level.getGameRules().set(WorldRules.WARS, WorldRules.Wars.PEACEFUL, level.getServer());
            test.assertTrue(!Hunts.fair(level, p), "it hunts in a peaceful world");
        } finally {
            usual(level);
        }
        p.discard();
        test.succeed();
    }

    @GameTest
    public void everyRuleIsExplained(GameTestHelper test) {
        List<String> keys = new ArrayList<>();
        for (String r : List.of("new_camps", "clay_wars", "avatar_hunts", "clay_giants", "clay_avatars", "most_camps", "camp_distance")) {
            test.assertTrue(net.minecraft.core.registries.BuiltInRegistries.GAME_RULE.containsKey(MiniContent.id(r)), "no rule " + r);
            keys.addAll(List.of(r, r + ".description"));
        }
        for (var v : WorldRules.Camps.values()) keys.add("new_camps." + v.name().toLowerCase(java.util.Locale.ROOT));
        for (var v : WorldRules.Wars.values()) keys.add("clay_wars." + v.name().toLowerCase(java.util.Locale.ROOT));
        for (String k : keys) test.assertTrue(Language.getInstance().has("gamerule.clayfolk." + k), "no text for " + k);
        test.succeed();
    }

    /** What a player types is what the texts say, in small letters. */
    @GameTest
    public void theCommandTakesThem(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        var from = level.getServer().createCommandSourceStack().withSuppressedOutput();
        try {
            level.getServer().getCommands().performPrefixedCommand(from, "gamerule clayfolk:clay_wars fierce");
            level.getServer().getCommands().performPrefixedCommand(from, "gamerule clayfolk:new_camps none");
            test.assertTrue(level.getGameRules().get(WorldRules.WARS) == WorldRules.Wars.FIERCE && level.getGameRules().get(WorldRules.NEW_CAMPS) == WorldRules.Camps.NONE, "the command changed nothing");
        } finally {
            usual(level);
        }
        test.succeed();
    }
}

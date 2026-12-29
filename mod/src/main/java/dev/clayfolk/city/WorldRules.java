package dev.clayfolk.city;

import com.google.gson.JsonObject;
import dev.clayfolk.mini.MiniContent;
import java.util.Locale;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.gamerule.v1.GameRuleBuilder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.gamerules.GameRule;
import net.minecraft.world.level.gamerules.GameRuleCategory;
import net.minecraft.world.level.gamerules.GameRules;

/**
 * What whoever runs the world can choose about the clay people. The game keeps the rules, and the core is told of
 * them when a world opens and when one changes. It takes back nothing that is there already: cities, giants and
 * armies on their way stay.
 */
public final class WorldRules {
    /** In percent of the usual. */
    public enum Camps implements StringRepresentable {
        NONE(0), FEW(40), USUAL(100), MANY(200);

        final int percent;

        Camps(int percent) {
            this.percent = percent;
        }

        /** What to type in the command. */
        @Override
        public String toString() {
            return name().toLowerCase(Locale.ROOT);
        }

        @Override
        public String getSerializedName() {
            return toString();
        }
    }

    /** The same for wars. */
    public enum Wars implements StringRepresentable {
        PEACEFUL(0), USUAL(100), FIERCE(300);

        final int percent;

        Wars(int percent) {
            this.percent = percent;
        }

        /** What to type in the command. */
        @Override
        public String toString() {
            return name().toLowerCase(Locale.ROOT);
        }

        @Override
        public String getSerializedName() {
            return toString();
        }
    }

    /** With these the numbers in the balance file count: how many camps there may be, and the edge of the map. */
    static final int MOST = 100, FAR = 5000;

    public static final GameRule<Camps> NEW_CAMPS = GameRuleBuilder.forEnum(Camps.USUAL).codec(StringRepresentable.fromEnum(Camps::values)).category(GameRuleCategory.MOBS).buildAndRegister(MiniContent.id("new_camps"));
    public static final GameRule<Wars> WARS = GameRuleBuilder.forEnum(Wars.USUAL).codec(StringRepresentable.fromEnum(Wars::values)).category(GameRuleCategory.MOBS).buildAndRegister(MiniContent.id("clay_wars"));
    public static final GameRule<Boolean> HUNTS = GameRuleBuilder.forBoolean(true).category(GameRuleCategory.MOBS).buildAndRegister(MiniContent.id("avatar_hunts"));
    public static final GameRule<Boolean> GIANTS = GameRuleBuilder.forBoolean(true).category(GameRuleCategory.MOBS).buildAndRegister(MiniContent.id("clay_giants"));
    public static final GameRule<Boolean> AVATARS = GameRuleBuilder.forBoolean(true).category(GameRuleCategory.MOBS).buildAndRegister(MiniContent.id("clay_avatars"));
    public static final GameRule<Integer> MOST_CAMPS = GameRuleBuilder.forInteger(MOST).range(0, MOST).category(GameRuleCategory.MOBS).buildAndRegister(MiniContent.id("most_camps"));
    public static final GameRule<Integer> CAMP_DISTANCE = GameRuleBuilder.forInteger(FAR).range(200, FAR).category(GameRuleCategory.MOBS).buildAndRegister(MiniContent.id("camp_distance"));

    /** Being tried out: everyone near a player is a real mob, see {@link Bodies}. */
    public static final GameRule<Boolean> REAL = GameRuleBuilder.forBoolean(false).category(GameRuleCategory.MOBS).buildAndRegister(MiniContent.id("real_people"));

    private static final String USUAL = act().toString();
    /** What the core knows. It starts without any. */
    private String told = USUAL;

    /** Called early, so that the rules are there before a world is. */
    public static void register() {}

    void forget() {
        told = USUAL;
    }

    /** Tells the core if anything is different from what it knows. False if not. */
    boolean tell(ServerLevel level, Consumer<JsonObject> core) {
        JsonObject now = of(level.getGameRules());
        if (now.toString().equals(told)) return false;
        told = now.toString();
        core.accept(now);
        return true;
    }

    /** Whoever wants a peaceful world wants to be left alone as well. */
    static boolean hunted(ServerLevel level) {
        GameRules rules = level.getGameRules();
        return rules.get(HUNTS) && rules.get(WARS) != Wars.PEACEFUL;
    }

    static JsonObject of(GameRules rules) {
        JsonObject o = act();
        if (rules.get(NEW_CAMPS) != Camps.USUAL) o.addProperty("camps", rules.get(NEW_CAMPS).percent);
        if (rules.get(WARS) != Wars.USUAL) o.addProperty("wars", rules.get(WARS).percent);
        if (!rules.get(GIANTS)) o.addProperty("giants", false);
        if (!rules.get(AVATARS)) o.addProperty("avatars", false);
        if (rules.get(MOST_CAMPS) < MOST) o.addProperty("most_camps", rules.get(MOST_CAMPS));
        if (rules.get(CAMP_DISTANCE) < FAR) o.addProperty("reach", rules.get(CAMP_DISTANCE));
        return o;
    }

    private static JsonObject act() {
        JsonObject o = new JsonObject();
        o.addProperty("act", "settings");
        return o;
    }
}

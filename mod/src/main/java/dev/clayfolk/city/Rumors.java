package dev.clayfolk.city;

import com.google.gson.JsonObject;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/** What cities tell each other about players. The core decides what they make of it. */
final class Rumors {
    /** How tall a story can get. */
    static final int LEVELS = 3;

    private Rumors() {}

    /** True if this was news about rumors. {@code s} is the city's place in the world, if it has one. */
    static boolean tell(Cities cities, String kind, JsonObject n, Site s) {
        if (!kind.equals("rumor") && !kind.equals("known")) return false;
        ServerPlayer about = player(cities, n.get("player").getAsString());
        Component story = story(n.get("tale").getAsString(), n.get("level").getAsInt(), about);
        int city = n.get("city").getAsInt();
        if (kind.equals("known")) {
            if (about != null) about.sendSystemMessage(Component.translatable("message.clayfolk.known", cities.name(city), story));
        } else if (s != null) {
            cities.near(s, 64, Component.translatable("message.clayfolk.rumor", s.name(), story));
        }
        return true;
    }

    /** Such as "Steve eats houses". */
    static Component story(String tale, int level, ServerPlayer about) {
        return Component.translatable("rumor.clayfolk." + tale + "." + Math.clamp(level, 1, LEVELS),
                about == null ? Component.translatable("rumor.clayfolk.someone") : about.getDisplayName());
    }

    /** Null if they are not here now. Then it is just some giant. */
    private static ServerPlayer player(Cities cities, String id) {
        try {
            return cities.level().getServer().getPlayerList().getPlayer(UUID.fromString(id));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}

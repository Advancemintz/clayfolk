package dev.clayfolk.city;

import com.google.gson.JsonObject;
import dev.clayfolk.folk.Found;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * Players who stand with an army that has come to bring back a city that broke away. The core
 * knows whether they are friends of the army's city, and what their help is worth.
 */
final class Ranks {
    /** How near the front row they have to be, and ticks between telling the core that they still are. */
    static final double NEAR = 9;
    private static final int AGAIN = 100;

    private final Map<UUID, Long> told = new HashMap<>();

    /** Whether someone here stands with the army before {@code front}, and not by the city, which reaches {@code reach} from its fire. */
    static boolean with(Site s, Vec3 front, double reach, Vec3 at) {
        return s.fromCenter(at.x, at.z) > reach && Math.hypot(at.x - front.x, at.z - front.z) <= NEAR && Math.abs(at.y - front.y) < NEAR;
    }

    void look(Cities cities, ServerLevel level, Site s, Vec3 front, double reach, long now) {
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || !p.isAlive() || now - told.getOrDefault(p.getUUID(), -1L * AGAIN) < AGAIN || !with(s, front, reach, p.position())) continue;
            told.put(p.getUUID(), now);
            if (s.city >= 0) cities.cityAct("march", s.city, "player", p.getStringUUID());
        }
    }

    /** The army has let somebody join. */
    static void told(Cities cities, JsonObject n) {
        try {
            if (cities.level().getPlayerByUUID(UUID.fromString(n.get("player").getAsString())) instanceof ServerPlayer p) {
                Found.mark(p, "ranks");
                p.sendSystemMessage(Component.translatable("message.clayfolk.ranks", cities.name(n.get("from").getAsInt()), cities.name(n.get("city").getAsInt())));
            }
        } catch (IllegalArgumentException e) {
            // Not a player this server knows.
        }
    }
}

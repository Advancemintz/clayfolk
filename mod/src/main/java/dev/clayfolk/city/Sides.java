package dev.clayfolk.city;

import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import dev.clayfolk.folk.Found;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.BannerItem;
import net.minecraft.world.item.ItemStack;

/**
 * Taking a side in an empire. A friend lays a banner at the fire of a city that is unhappy with its ruler: one in the
 * ruler's colour asks it to stay, and one in any other tells it to go. What comes of that is up to the core.
 */
final class Sides {
    /** As in the core's settings. */
    static final int UNEASY = 30, TRUST = 15;

    enum Answer { STAY, GO, STRANGER, ENOUGH, NONE }

    /** Until when a city that was just told something is not asked again, as the core takes a moment. */
    private final Map<String, Long> said = new HashMap<>();

    /** What a city says to a banner of this colour. */
    static Answer answer(CoreView view, CoreView.City c, String player, int dye) {
        if (c == null || c.bond() == null || c.bond().unrest() < UNEASY) return Answer.NONE;
        CoreView.Relation r = c.relations().get(player);
        if (r == null || r.trust() < TRUST) return Answer.STRANGER;
        if (c.bond().told().contains(player)) return Answer.ENOUGH;
        int ruler = view.all().get(c.id()).liege();
        return Faction.of(view.all().get(ruler).faction()).dye.getId() == dye ? Answer.STAY : Answer.GO;
    }

    /** Whether they take it. */
    boolean give(Cities cities, Site s, ServerPlayer p, ItemStack stack) {
        if (p == null || !(stack.getItem() instanceof BannerItem b)) return false;
        CoreView view = cities.view();
        Answer a = answer(view, view.cities().get(s.city), p.getStringUUID(), b.getColor().getId());
        long now = p.level().getGameTime();
        String key = s.city + " " + p.getStringUUID();
        if ((a == Answer.STAY || a == Answer.GO) && said.getOrDefault(key, 0L) > now) a = Answer.ENOUGH;
        if (a == Answer.NONE) return false;
        p.sendOverlayMessage(Component.translatable("message.clayfolk.side." + a.name().toLowerCase(java.util.Locale.ROOT), s.name(), cities.name(view.all().get(s.city).liege())));
        if (a != Answer.STAY && a != Answer.GO) return false;
        said.put(key, now + 100);
        Found.mark(p, "side");
        cities.cityAct("side", s.city, "player", p.getStringUUID(), "free", new JsonPrimitive(a == Answer.GO));
        return true;
    }

    /** A ruler found out who was behind it. */
    static void blamed(Cities cities, JsonObject n) {
        try {
            if (cities.level().getPlayerByUUID(UUID.fromString(n.get("player").getAsString())) instanceof ServerPlayer p) {
                p.sendSystemMessage(Component.translatable("message.clayfolk.blamed", cities.name(n.get("city").getAsInt()), cities.name(n.get("of").getAsInt())));
            }
        } catch (IllegalArgumentException e) {
            // Not a player this server knows.
        }
    }

    void clear() {
        said.clear();
    }
}

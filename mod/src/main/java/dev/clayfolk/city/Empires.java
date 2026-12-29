package dev.clayfolk.city;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;

/** Rulers and those who answer to them, as players hear and read about it. The core decides who breaks away. */
final class Empires {
    /** As many subjects make a capital, as in the core. */
    static final int CAPITAL = 2;
    /** Unrest from which friends hear about it, and from which they have had enough. */
    static final int UNEASY = 30, FED_UP = 60;

    private Empires() {}

    /** Those alive who answer to it. */
    static List<Integer> subjects(CoreView view, int city) {
        return view.all().stream().filter(b -> b.alive() && b.id() != city && b.liege() == city).map(CoreView.Brief::id).toList();
    }

    /** For its screen: whom it answers to or how many it rules. Only friends hear how it feels about that. */
    static List<Component> lines(Cities cities, CoreView view, CoreView.City c, boolean friend) {
        List<Component> out = new ArrayList<>();
        if (c.id() >= view.all().size()) return out;
        int liege = view.all().get(c.id()).liege();
        if (liege != c.id()) {
            out.add(Component.translatable("screen.clayfolk.liege", cities.name(liege)));
            if (friend && c.bond() != null && c.bond().unrest() >= UNEASY) {
                // What a friend can do about it.
                Component more = Component.translatable("screen.clayfolk.side", cities.name(liege));
                out.add(Component.translatable("screen.clayfolk.unrest." + (c.bond().unrest() >= FED_UP ? "most" : c.bond().cause())).withStyle(s -> s.withHoverEvent(new HoverEvent.ShowText(more))));
            }
            border(view, liege, out);
            return out;
        }
        int rules = subjects(view, c.id()).size();
        if (rules > 0) out.add(Component.translatable(rules >= CAPITAL ? "screen.clayfolk.capital" : "screen.clayfolk.rules", rules));
        border(view, c.id(), out);
        return out;
    }

    private static void border(CoreView view, int ruler, List<Component> out) {
        CoreView.Border b = view.borders().get(ruler);
        if (b == null || b.done() == 0) return;
        out.add(b.done() == b.all() ? Component.translatable("screen.clayfolk.great_wall", b.blocks()) : Component.translatable("screen.clayfolk.great_wall.part", b.done(), b.all()));
    }

    /** Whether the wall around the empire this city belongs to is finished all the way round. */
    static boolean closed(CoreView view, int city) {
        if (city < 0 || city >= view.all().size()) return false;
        CoreView.Border b = view.borders().get(view.all().get(city).liege());
        return b != null && b.done() > 0 && b.done() == b.all();
    }

    /** For the command, after the other things about a city. */
    static String describe(Cities cities, CoreView view, CoreView.City c) {
        int liege = view.all().get(c.id()).liege();
        if (liege != c.id()) return ", answers to " + cities.name(liege) + (c.bond() == null ? "" : " (unrest " + c.bond().unrest() + " of 100)");
        List<Integer> subjects = subjects(view, c.id());
        return subjects.isEmpty() ? "" : ", rules " + String.join(", ", subjects.stream().map(cities::name).toList());
    }

    /** True if this was news about an empire. */
    static boolean tell(Cities cities, String kind, JsonObject n) {
        int city = n.get("city").getAsInt();
        switch (kind) {
            case "rebelled" -> {
                int from = n.get("from").getAsInt(), leader = n.get("leader").getAsInt();
                cities.both(city, from, leader == city
                        ? Component.translatable("message.clayfolk.rebelled." + n.get("cause").getAsString(), cities.name(city), cities.name(from))
                        : Component.translatable("message.clayfolk.rebelled.joined", cities.name(city), cities.name(leader), cities.name(from)));
            }
            case "heir" -> {
                int of = n.get("of").getAsInt();
                cities.both(city, of, Component.translatable("message.clayfolk.heir", cities.name(city), cities.name(of), n.get("cities").getAsInt()));
            }
            case "freed" -> cities.both(city, city, Component.translatable("message.clayfolk.freed", cities.name(city), n.get("cities").getAsInt()));
            case "great_wall" -> cities.both(city, city, Component.translatable("message.clayfolk.great_wall", cities.name(city), n.get("cities").getAsInt(), n.get("blocks").getAsLong()));
            case "blamed" -> Sides.blamed(cities, n);
            default -> {
                return false;
            }
        }
        return true;
    }
}

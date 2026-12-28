package dev.clayfolk.city;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.clayfolk.folk.SoldierMob.Role;

/** Which weapon each soldier in a line carries, from how many of each kind there are in percent: swords, bows, shields and pikes. */
final class Troops {
    private static final Role[] ROLES = {Role.WARRIOR, Role.ARCHER, Role.SHIELD, Role.PIKE};
    /** For fights the core said nothing about. */
    static final int[] PLAIN = {67, 33, 0, 0};

    private Troops() {}

    static int[] mix(JsonObject n, String key) {
        return n.has(key) ? mix(n.getAsJsonArray(key)) : PLAIN;
    }

    static int[] mix(JsonArray a) {
        int[] mix = new int[ROLES.length];
        int sum = 0;
        for (int i = 0; i < mix.length; i++) sum += mix[i] = a.get(i).getAsInt();
        return sum == 0 ? PLAIN : mix;
    }

    /** Those of one side in a battle: 0 for the attackers. */
    static int[] side(JsonObject n, int side) {
        return n.has("arms") ? mix(n.getAsJsonArray("arms").get(side).getAsJsonArray()) : PLAIN;
    }

    /** What number {@code i} carries, so that any first few are as close to the mix as they can be. */
    static int pick(int[] mix, int i) {
        int[] had = new int[mix.length];
        for (int n = 0; ; n++) {
            int best = 0;
            for (int k = 1; k < mix.length; k++) if (mix[k] * (n + 1) - had[k] * 100 > mix[best] * (n + 1) - had[best] * 100) best = k;
            if (n == i) return best;
            had[best]++;
        }
    }

    static Role role(int[] mix, int i) {
        return ROLES[pick(mix, i)];
    }
}

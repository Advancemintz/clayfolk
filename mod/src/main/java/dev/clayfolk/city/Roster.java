package dev.clayfolk.city;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;

/**
 * Who keeps the stalls, the boats and the gates. In a town with a lot to do the same people work all day and others
 * have hardly anything to do, so these are picked from those who are free, and stay for as long as they are.
 * Everyone else can tell from the list, so nothing has to be sent when they go there.
 */
final class Roster {
    /** Somebody's number, or -1 for nobody. They begin with the first rest after {@code since}, and not in the middle of one. */
    record Duty(int index, long since) {
        static final Duty NOBODY = new Duty(-1, 0);
    }

    /** Ticks between looks, and until everyone who can see them knows. */
    private static final int LOOK = 200, HEARD = 40;
    /** The farthest that anyone lives from what they keep. From further off a rest is too short to go there and back. */
    static final double FAR = 28;

    private List<Duty> duties = List.of();
    private long looked = Long.MIN_VALUE;
    /** How often each of them had nothing to do, one time after the other, and since when they have nothing to do now. */
    private Map<Long, long[]> idle = new HashMap<>();

    /** {@code places} are what there is to keep, in order, and null where there is nothing for now. */
    List<Duty> of(List<Soldier> people, List<Scene.Home> homes, List<Vec3> places, long now) {
        if (looked != Long.MIN_VALUE && now >= looked && now - looked < LOOK && duties.size() == places.size()) return duties;
        looked = now;
        Map<Long, long[]> still = new HashMap<>();
        Map<Integer, Soldier> free = new java.util.TreeMap<>();
        for (Soldier s : people) {
            if (s.job() != Soldier.REST) continue;
            free.put(s.index(), s);
            long[] had = idle.getOrDefault(s.key(), new long[] {0, Long.MIN_VALUE});
            still.put(s.key(), new long[] {had[1] == s.since() ? had[0] : had[0] + 1, s.since()});
        }
        idle = still;
        List<Duty> out = new ArrayList<>();
        Set<Integer> taken = new HashSet<>();
        for (int i = 0; i < places.size(); i++) {
            Duty d = i < duties.size() ? duties.get(i) : Duty.NOBODY;
            // Places move when a wall grows.
            boolean stays = places.get(i) != null && free.containsKey(d.index) && Scene.home(homes, free.get(d.index)).off(places.get(i)) <= FAR && taken.add(d.index);
            out.add(stays ? d : Duty.NOBODY);
        }
        for (int i = 0; i < out.size(); i++) {
            if (out.get(i).index >= 0 || places.get(i) == null) continue;
            Soldier best = null;
            double least = Double.MAX_VALUE;
            for (Soldier s : free.values()) {
                if (taken.contains(s.index())) continue;
                double off = Scene.home(homes, s).off(places.get(i));
                if (off > FAR) continue;
                // Rather someone who is likely to be free for long than someone who lives a little closer.
                double bad = off / 4 - Math.min(4, still.get(s.key())[0]);
                if (bad >= least) continue;
                least = bad;
                best = s;
            }
            if (best == null) continue;
            taken.add(best.index());
            out.set(i, new Duty(best.index(), now + HEARD));
        }
        return duties = List.copyOf(out);
    }

    /** What this person keeps, or -1. Where there is no list everyone has what goes with their number. */
    static int duty(List<Duty> all, Soldier s) {
        if (all == null) return s.index();
        for (int i = 0; i < all.size(); i++) if (all.get(i).index == s.index()) return s.since() >= all.get(i).since ? i : -1;
        return -1;
    }

    static void write(FriendlyByteBuf b, List<Duty> all) {
        b.writeVarInt(all == null ? 0 : all.size() + 1);
        if (all == null) return;
        for (Duty d : all) {
            b.writeVarInt(d.index + 1);
            b.writeVarLong(d.since);
        }
    }

    static List<Duty> read(FriendlyByteBuf b) {
        int n = b.readVarInt() - 1;
        if (n < 0) return null;
        List<Duty> out = new ArrayList<>();
        for (; n > 0; n--) out.add(new Duty(b.readVarInt() - 1, b.readVarLong()));
        return out;
    }
}

package dev.clayfolk.city;

import dev.clayfolk.city.Scene.Act;
import dev.clayfolk.city.Scene.Carry;
import dev.clayfolk.city.Scene.Pose;
import java.util.List;
import net.minecraft.world.phys.Vec3;

/**
 * What people do by day when they have nothing to do. In the morning they sweep and fetch water, at midday they
 * trade and talk in the streets, and in the evening they sit by the fire. A few have a trade of their own.
 */
final class Life {
    /** About how long one of these takes, with the way there and back. */
    private static final double OUTING = 1200;
    /** Until when it is morning, and from when it is evening. */
    static final int NOON = 4000, EVENING = 8500;
    /** How many keep the stalls. They come first in the {@link Roster}. */
    static final int KEEPERS = 4;
    /** Ticks to pick something up or put it down. */
    static final int LIFT = 16;

    private Life() {}

    /** Stalls by the first fire: none in a camp. */
    static int stalls(int stage) {
        return Math.clamp(stage, 0, 3);
    }

    /** From {@code ready} to {@code end} they are free, and by the fire at both ends. {@code here} is how they stand there. */
    static Pose free(Scene c, Soldier s, Scene.Home home, Vec3 base, Pose here, long now, long ready, long end) {
        if (now >= end || now < ready) return here;
        double passed = now - ready, all = end - ready;
        long dawn = now - Math.floorMod(now, Scene.DAY);
        Occasion today = Occasion.on(c.works().occasions(), dawn);
        // On a quiet day nobody trades.
        Pose trade = today != null && !today.feast() && c.works().duty(s) < KEEPERS ? null : keeper(c, s, home, base, passed, all, now);
        if (trade != null) return trade;
        if (today != null && !today.feast()) return Feast.mourn(c, today, s, home, base, now, ready, end);
        if (today != null && end > dawn + Occasion.BEGINS) {
            // Until then it is a day like any other, and they are back at the fire by the end of it.
            if (now >= dawn + Occasion.BEGINS) return Feast.dance(s, home, base, here, now);
            end = dawn + Occasion.BEGINS;
            all = end - ready;
        }
        Pose fish = Harbour.fish(c, s, home, base, passed, all);
        if (fish != null) return fish;
        int outings = Math.max(1, (int) Math.round(all / OUTING)), n = Math.min(outings - 1, (int) (passed * outings / all));
        double one = all / outings, into = passed - n * one;
        long time = Math.floorMod(ready + (long) ((n + 0.5) * one), Scene.DAY);
        int h = s.hash((int) (ready >> 4) + n * 77 + 2000);
        // Two who follow each other by number meet to talk, so they have to have the same idea at the same time.
        int both = mix(s.index() / 2, (int) Math.floorDiv(ready + (long) ((n + 0.5) * one), 1200));
        double wait = h >> 4 & 127;
        into -= wait;
        one -= wait;
        if (time >= EVENING) {
            if ((both & 7) < 2) return talk(c, s, home, base, here, into, one, both, now);
            return (h & 7) < 1 || into < 0 ? here : new Pose(here.x(), here.y(), here.z(), Act.SIT, Carry.NONE, Scene.toFire(home, base));
        }
        Sight sight = Sight.on(c.works().sights(), dawn);
        if (sight != null && (h >> 22 & 3) != 0) {
            Pose p = sight.visit(c, s, home, base, into, one, h, now);
            if (p != null) return p;
        }
        if ((both & 7) < 3) return talk(c, s, home, base, here, into, one, both, now);
        int what = h >> 11 & 3;
        if (time < NOON) {
            Pose p = what == 0 ? sweep(c, s, home, base, into, one) : what == 1 ? water(c, s, home, base, here, into, one) : null;
            if (p != null) return p;
        } else if (what < 2) {
            Pose p = buy(c, s, home, base, here, into, one, h);
            if (p != null) return p;
        }
        return (h & 7) < 2 ? here : stroll(c, s, home, base, here, into, one, h >> 3 & 1, now);
    }

    private static int mix(int a, int b) {
        int h = a * 0x9E3779B9 + b * 0x85EBCA6B;
        h = (h ^ h >>> 15) * 0x2C1B3C6D;
        return h ^ h >>> 13;
    }

    /** Somewhere and back, if there is time enough. {@code least} is how long it has to be worth going for. */
    static Pose visit(Scene c, Soldier s, Walk w, double into, double one, double least, Carry out, Carry back, Errand.Stay stay) {
        double pace = Scene.pace(s), each = Errand.ticks(w, pace);
        if (into < 0 || each * 2 + least > one) return null;
        return new Errand().go(w, false, pace, out).stay(one - each * 2, stay).go(w, true, pace, back).at(into);
    }

    private static Pose or(Pose p, Pose here) {
        return p == null ? here : p;
    }

    private static Pose stroll(Scene c, Soldier s, Scene.Home home, Vec3 base, Pose here, double into, double one, int which, long now) {
        List<Streets.Nook> nooks = c.streets().nooks(home.fire(), c.homes());
        if (nooks.isEmpty()) return here;
        Streets.Nook k = nooks.get(Math.floorMod(s.index() * 2 + which, nooks.size()));
        return or(visit(c, s, c.walk(s, home, base, k.at(), k.at()), into, one, 200, Carry.NONE, Carry.NONE,
                t -> new Pose(k.at().x, k.at().y, k.at().z, Act.IDLE, Carry.NONE, Scene.glance(s, k.face(), now))), here);
    }

    /** Beside a street, face to face with whoever has the next number. */
    private static Pose talk(Scene c, Soldier s, Scene.Home home, Vec3 base, Pose here, double into, double one, int both, long now) {
        List<Streets.Nook> nooks = c.streets().nooks(home.fire(), c.homes());
        if (nooks.isEmpty()) return here;
        int pair = Math.floorMod(s.index() / 2 + (both >> 4 & 1) * 5, nooks.size() / 2);
        Streets.Nook k = nooks.get(pair * 2 + (s.index() & 1));
        return or(visit(c, s, c.walk(s, home, base, k.at(), k.at()), into, one, 200, Carry.NONE, Carry.NONE,
                t -> new Pose(k.at().x, k.at().y, k.at().z, Act.TALK, Carry.NONE, k.face())), here);
    }

    /** To and fro in front of their door. */
    private static Pose sweep(Scene c, Soldier s, Scene.Home home, Vec3 base, double into, double one) {
        Scene.Door door = Scene.door(s, home);
        if (door == null || !door.way().isEmpty()) return null;
        Vec3 at = door.at();
        Streets map = c.streets();
        boolean x = !map.blocked(at.x - 0.45, at.z) && !map.blocked(at.x + 0.45, at.z), z = !map.blocked(at.x, at.z - 0.45) && !map.blocked(at.x, at.z + 0.45);
        if (!x && !z) return null;
        Walk w = c.walk(s, home, base, at, at);
        double stay = one - Errand.ticks(w, Scene.pace(s)) * 2;
        // Whole turns, so that they end where they began.
        double turns = Math.max(1, Math.round(stay / 130));
        return visit(c, s, w, into, one, 250, Carry.NONE, Carry.NONE, t -> {
            double a = Math.PI * 2 * turns * t / stay, off = Math.sin(a) * 0.36, way = Math.cos(a) < 0 ? -1 : 1;
            return x ? new Pose(at.x + off, at.y, at.z, Act.SWEEP, Carry.BROOM, Lane.yaw(way, 0)) : new Pose(at.x, at.y, at.z + off, Act.SWEEP, Carry.BROOM, Lane.yaw(0, way));
        });
    }

    /** With a pot from home to the water, and home with it full. */
    private static Pose water(Scene c, Soldier s, Scene.Home home, Vec3 base, Pose here, double into, double one) {
        Vec3 water = c.works().water();
        Scene.Door door = Scene.door(s, home);
        if (water == null || door == null || !door.way().isEmpty() || home.off(water) > 40) return null;
        Vec3 spot = c.streets().beside(water, s.index());
        Walk in = c.walk(s, home, base, door.at(), door.at()), out = c.walk(s, home, base, water, spot);
        double pace = Scene.pace(s), all = (Errand.ticks(in, pace) + Errand.ticks(out, pace)) * 2 + Errand.ticks(in, pace) * 2 + LIFT * 2 + 40;
        if (into < 0 || all > one) return null;
        Vec3 at = door.at();
        float inside = in.face(in.length(), false);
        return or(new Errand().go(in, false, pace, Carry.NONE).stay(LIFT, at, inside, Act.LIFT, Carry.POT).go(in, true, pace, Carry.POT)
                .go(out, false, pace, Carry.POT).stay(40, spot, out.face(out.length(), false), Act.LIFT, Carry.FULL_POT).go(out, true, pace, Carry.FULL_POT)
                .go(in, false, pace, Carry.FULL_POT).stay(LIFT, at, inside, Act.LIFT, Carry.POT).go(in, true, pace, Carry.NONE).at(into), here);
    }

    /** With some clay to a stall, and home with something for it. */
    private static Pose buy(Scene c, Soldier s, Scene.Home home, Vec3 base, Pose here, double into, double one, int h) {
        List<Streets.Stall> all = c.stalls();
        if (all.isEmpty()) return null;
        Streets.Stall at = all.get(Math.floorMod(h >> 14, all.size()));
        Vec3 spot = at.buyers().get(Math.floorMod(s.index(), at.buyers().size()));
        if (home.off(spot) > 40) return null;
        Walk w = c.walk(s, home, base, spot, spot);
        double stay = Math.min(260 + (h >> 17 & 127), one);
        double pace = Scene.pace(s);
        if (into < 0 || Errand.ticks(w, pace) * 2 + stay > one) return null;
        float face = Lane.yaw(at.table().x - spot.x, at.table().z - spot.z);
        return or(new Errand().go(w, false, pace, Carry.CLAY).stay(stay - LIFT, t -> new Pose(spot.x, spot.y, spot.z, Act.TALK, Carry.CLAY, face))
                .stay(LIFT, spot, face, Act.LIFT, Carry.BRICK).go(w, true, pace, Carry.BRICK).at(into), here);
    }

    /** At the colossus, with clay to put on it. Two at one place stand shoulder to shoulder. */
    static Pose shaping(Scene c, Soldier s, Scene.Home home, Vec3 base, long now) {
        Pose here = new Pose(base.x, base.y, base.z, Act.IDLE, Carry.CLAY);
        List<Streets.Nook> pit = c.works().pit();
        if (pit.isEmpty()) return here;
        Streets.Nook k = pit.get(Math.floorMod(s.index() * 7, pit.size()));
        double yaw = Math.toRadians(k.face()), side = Math.floorMod(s.index() / pit.size(), 3) * 0.35;
        Vec3 at = k.at().add(Math.cos(yaw) * side, 0, Math.sin(yaw) * side);
        double all = Math.max(1, s.until() - s.since()), passed = Math.clamp(now - s.since(), 0, all);
        if (home.off(at) > 48 || c.streets().blocked(at.x, at.z)) return here;
        return or(visit(c, s, c.walk(s, home, base, at, at), passed, all, 200, Carry.CLAY, Carry.NONE, t -> {
            boolean pat = (t + Math.floorMod(s.hash(41), 200)) % 200 < 150;
            return new Pose(at.x, at.y, at.z, pat ? Act.LAY : Act.LIFT, pat ? Carry.TROWEL : Carry.CLAY, k.face());
        }), here);
    }

    /** One of the few who keep a stall or a gate all day, or null. */
    private static Pose keeper(Scene c, Soldier s, Scene.Home home, Vec3 base, double passed, double all, long now) {
        int i = c.works().duty(s);
        if (i < 0) return null;
        if (i < KEEPERS) {
            List<Streets.Stall> stalls = c.stalls();
            if (i >= stalls.size()) return null;
            Streets.Stall k = stalls.get(i);
            if (home.off(k.seller()) > 40) return null;
            // Around the table rather than over it.
            Walk w = c.walk(s, home, base, k.corner(), k.corner()), last = new Walk(k.corner(), k.seller(), null, null, 0);
            double pace = Scene.pace(s), stay = all - (Errand.ticks(w, pace) + Errand.ticks(last, pace)) * 2;
            if (stay < 200) return null;
            return new Errand().go(w, false, pace, Carry.NONE).go(last, false, pace, Carry.NONE).stay(stay, t -> new Pose(k.seller().x, k.seller().y, k.seller().z, Act.TALK, Carry.NONE, k.face()))
                    .go(last, true, pace, Carry.NONE).go(w, true, pace, Carry.NONE).at(passed);
        }
        List<Streets.Nook> posts = c.works().posts();
        i -= KEEPERS + Harbour.PLACES;
        if (i < 0 || i >= posts.size()) return null;
        Streets.Nook k = posts.get(i);
        if (c.streets().blocked(k.at().x, k.at().z)) return null;
        return visit(c, s, c.walk(s, home, base, k.at(), k.at()), passed, all, 200, Carry.SWORD, Carry.SWORD,
                t -> new Pose(k.at().x, k.at().y, k.at().z, Act.GUARD, Carry.SWORD, Scene.glance(s, k.face(), now)));
    }
}

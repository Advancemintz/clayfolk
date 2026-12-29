package dev.clayfolk.city;

import dev.clayfolk.folk.SoldierMob;
import dev.clayfolk.folk.Voices;
import dev.clayfolk.mini.PieceGrid;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * Puts up the great buildings of a great city as the core says clay goes into
 * them, and shows what they do. The core knows only how much clay is in each:
 * when raiders have won some of it falls, and when a player breaks some the core
 * is told.
 */
final class Wonders {
    /** Ticks between putting pieces up, looking it over, and tries to find room for it. */
    private static final int STEP = 4, LOOK = 60, AGAIN = 600;
    /** After telling the core of damage, how long until its answer can be trusted. */
    private static final int WAIT = 60;
    /** How far the light and the bell reach, and from how near a bout is worth holding. */
    private static final int SHINES = 400, RINGS = 160, WATCHED = 48;
    private static final int BOUT = 1800;

    private final Cities cities;
    /** When each may be worked on, or looked for room for, again. */
    private final Map<Which, Long> after = new HashMap<>();
    /** The next bout in each city. */
    private final Map<Integer, Long> bout = new HashMap<>();
    /** The half of the day that each city's bell last knew of. */
    private final Map<Integer, Long> tolled = new HashMap<>();

    private record Which(int city, Marvel kind) {}

    Wonders(Cities cities) {
        this.cities = cities;
    }

    void forget() {
        after.clear();
        bout.clear();
        tolled.clear();
    }

    /** Where that one stands, or null. */
    static Site.Building of(Site s, Marvel kind) {
        for (Site.Building b : s.buildings) if (b.plan.equals(kind.plan())) return b;
        return null;
    }

    /** Clay in it for each of its pieces. */
    private static double clay(CoreView.Wonder w, Site.Building b) {
        return (double) w.most() / b.blueprint().parts().size();
    }

    /** Returns clay newly found missing, for the core to hear of. */
    int work(ServerLevel level, Site s, CoreView.Wonder w, long now) {
        if (now % STEP != 1) return 0;
        Site.Building b = of(s, w.kind());
        Which which = new Which(s.city, w.kind());
        boolean ready = now >= after.getOrDefault(which, 0L);
        if (b == null) {
            if (!ready) return 0;
            b = Builder.site(level, s, w.kind().plan());
            if (b == null) after.put(which, now + AGAIN);
            else s.buildings.add(b);
            return 0;
        }
        if (!Builder.loaded(level, b)) return 0;
        if (now % LOOK == 1) {
            int found = Repair.gone(level, b);
            if (found > 0) {
                after.put(which, now + WAIT);
                return Math.max(1, (int) Math.round(found * clay(w, b)));
            }
        }
        if (!ready) return 0;
        int want = (int) Math.clamp(Math.round(w.clay() / clay(w, b)), 1, b.blueprint().parts().size());
        int up = b.done - b.gaps.size(), few = b.blueprint().parts().size() / 200;
        if (up > want + few && s.razed == 0) {
            fall(level, b, Math.min(12, up - want));
        } else if (up < want) {
            mend(level, s, b, want - up > 400 ? 48 : want - up > 40 ? 6 : 1);
        }
        return 0;
    }

    /** Fills gaps from the bottom, and then builds on. */
    private static void mend(ServerLevel level, Site s, Site.Building b, int n) {
        Map<BlockPos, PieceGrid> changed = new LinkedHashMap<>();
        boolean noisy = n < 48;
        for (Iterator<Integer> it = b.gaps.iterator(); n > 0 && it.hasNext(); n--) {
            if (!Builder.set(level, s, b, it.next(), changed, noisy)) break; // someone is standing there
            noisy = false;
            it.remove();
        }
        Builder.apply(level, changed);
        if (n > 0) Builder.raise(level, s, b, n, noisy, Long.MAX_VALUE);
    }

    /** Pieces come down, mostly from the top. */
    private static void fall(ServerLevel level, Site.Building b, int n) {
        List<Integer> up = new ArrayList<>();
        for (int i = 0; i < b.done; i++) if (!b.gaps.contains(i)) up.add(i);
        for (int k = 0; k < n && !up.isEmpty(); k++) {
            float r = level.getRandom().nextFloat();
            Repair.strike(level, b, up.remove(up.size() - 1 - (int) (up.size() * r * r)), k == 0);
        }
    }

    private static Vec3 middle(Site.Building b, double up) {
        return new Vec3(b.corner.getX() + b.blueprint().blocksX(b.turns) / 2.0, b.corner.getY() + up, b.corner.getZ() + b.blueprint().blocksZ(b.turns) / 2.0);
    }

    /** What the finished ones do, once for each city every tick. */
    void show(ServerLevel level, Site s, CoreView.City c, long now) {
        if (now % 10 != 2) return;
        for (CoreView.Wonder w : c.wonders()) show(level, s, w, now, Math.floorMod(level.getDefaultClockTime(), 24_000L));
    }

    /** {@code time} is the time of day. */
    void show(ServerLevel level, Site s, CoreView.Wonder w, long now, long time) {
        if (!w.finished()) return;
        Site.Building b = of(s, w.kind());
        if (b == null || !Builder.loaded(level, b) || b.done == 0) return;
        boolean works = w.clay() * 2 >= w.most() && b.finished();
        if (w.kind() == Marvel.LIGHTHOUSE) shine(level, b, works, now, time);
        if (w.kind() == Marvel.BELL && works && tolls(s.city, level.getDefaultClockTime()) && !s.siege) toll(level, b);
        if (w.kind() == Marvel.COLOSSEUM && works) spar(level, s, b, now, time);
    }

    /** A light on the tower, and at night a beam that turns slowly. */
    private static void shine(ServerLevel level, Site.Building b, boolean works, long now, long time) {
        Vec3 lamp = middle(b, 10);
        if (now % 100 == 2) {
            BlockPos over = BlockPos.containing(middle(b, (b.blueprint().height() + 3) / 4 + 0.5));
            if (works && level.getBlockState(over).isAir()) level.setBlock(over, Blocks.LIGHT.defaultBlockState(), Block.UPDATE_ALL);
            if (!works && level.getBlockState(over).is(Blocks.LIGHT)) level.removeBlock(over, false);
        }
        if (!works || time < 12_500 || time > 23_500) return;
        double a = now * 0.012;
        for (ServerPlayer p : level.players()) {
            if (p.distanceToSqr(lamp) > SHINES * SHINES) continue;
            for (int side = 0; side < 2; side++) {
                double x = Math.cos(a + side * Math.PI), z = Math.sin(a + side * Math.PI);
                for (double r = 2; r < 22; r += 1.6) {
                    level.sendParticles(p, ParticleTypes.END_ROD, true, true, lamp.x + x * r, lamp.y + r * 0.02, lamp.z + z * r, 1, 0, 0, 0, 0);
                }
            }
        }
    }

    /** Two of them fight for practice while someone is there to watch. */
    private void spar(ServerLevel level, Site s, Site.Building b, long now, long time) {
        if (time > 11_000 || now < bout.getOrDefault(s.city, 0L) || s.siege) return;
        Vec3 mid = middle(b, 0.5);
        if (level.players().stream().noneMatch(p -> p.distanceToSqr(mid) < WATCHED * WATCHED)) return;
        bout.put(s.city, now + BOUT);
        SoldierMob one = cities.fighter(mid.add(1.2, 0.1, 0), s, 500), two = cities.fighter(mid.add(-1.2, 0.1, 0), s, 500);
        if (one == null || two == null) return;
        one.fight(two);
        two.fight(one);
    }

    /** Whether a half of the day has just begun. Only once for each, also when time stands still. */
    boolean tolls(int city, long clock) {
        Long last = tolled.put(city, Math.floorDiv(clock, 12_000L));
        return last != null && last != Math.floorDiv(clock, 12_000L) && Math.floorMod(clock, 12_000L) < 200;
    }

    /** When the day begins and when work is over, softer than when it warns them. */
    private static void toll(ServerLevel level, Site.Building b) {
        Vec3 at = middle(b, 7);
        level.playSound(null, at.x, at.y, at.z, Voices.TOLL, SoundSource.NEUTRAL, 3, 1);
    }

    /** The bell warns everyone when raiders come. */
    static void ring(ServerLevel level, Site s, CoreView.City c) {
        if (c == null || c.wonders().stream().noneMatch(w -> w.kind() == Marvel.BELL && w.finished())) return;
        Site.Building b = of(s, Marvel.BELL);
        if (b == null) return;
        Vec3 at = middle(b, 7);
        for (ServerPlayer p : level.players()) {
            if (p.distanceToSqr(at) < RINGS * RINGS) level.playSound(null, p.blockPosition(), SoundEvents.BELL_BLOCK, SoundSource.NEUTRAL, 2, 0.6f);
        }
    }

    /** Nobody keeps the light any more. */
    static void leave(ServerLevel level, Site s) {
        Site.Building b = of(s, Marvel.LIGHTHOUSE);
        if (b != null && Builder.loaded(level, b)) shine(level, b, false, 2, 0);
    }
}

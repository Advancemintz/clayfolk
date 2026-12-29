package dev.clayfolk.city;


import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/**
 * Holes in walls between cities. As with those around a city, the core is told of each once, and it is
 * filled when builders have brought what that takes. Walls that are left are not mended: they crumble.
 */
final class LongMend {
    /** Columns of one leg to look at each time. */
    private static final int LOOK = 12;

    interface Report {
        void hole(int city, int to, int pieces);
    }

    private LongMend() {}

    static void work(ServerLevel level, Cities cities, List<LongWall> built, List<CoreView.LongWall> all, long now, Report report) {
        for (CoreView.LongWall v : all) {
            List<Long> line = LongWall.line(v);
            for (LongWall w : built) {
                if (w.left || !w.line.equals(line)) continue;
                int lost = work(level, cities, w, v, now);
                if (lost > 0) report.hole(v.city(), v.to(), lost);
            }
        }
    }

    /** What one column counts for in the core, which goes by the length of the straight line. */
    static double worth(CoreView.LongWall v) {
        return v.most() / Math.max(1, Math.hypot(v.x1() - v.x0(), v.z1() - v.z0()));
    }

    /** Returns the pieces in new holes. */
    private static int work(ServerLevel level, Cities cities, LongWall w, CoreView.LongWall v, long now) {
        double worth = worth(v), paid = 1 - v.broken();
        for (LongWall.Stretch s : w.stretches) paid += s.gaps.size() * worth;
        // It takes the core a moment to answer.
        if (paid >= worth && now >= w.told + Walls.WAIT) for (LongWall.Stretch s : w.stretches) if (fill(level, cities, w, s)) break;
        for (LongWall.Stretch s : w.stretches) {
            int n = s.size();
            for (int k = Math.min(LOOK, n); k > 0; k--) {
                int i = s.looked++ % n;
                Wall.Column c = s.column(i);
                if (!here(level, c) || elsewhere(cities, w, s, c)) continue;
                if (!Wall.holed(level, Wall.GREAT, c)) {
                    s.gaps.remove(i); // someone put it back
                } else if (s.gaps.add(i)) {
                    w.loose += worth;
                    w.told = now;
                }
            }
        }
        int lost = (int) w.loose;
        w.loose -= lost;
        return lost;
    }

    /** Fills one hole of this leg, if there is any in reach. */
    private static boolean fill(ServerLevel level, Cities cities, LongWall w, LongWall.Stretch s) {
        for (int tries = s.gaps.size(); tries > 0; tries--) {
            // The next one each time, as someone may be standing in this one.
            Integer i = s.gaps.higher(s.mended);
            if (i == null) i = s.gaps.first();
            s.mended = i;
            Wall.Column c = s.column(i);
            if (!here(level, c)) continue;
            if (c.gate()) Wall.hang(level, Wall.GREAT, c, s.hinges.get(i - s.wall.size()), false, Faction.of(w.faction), w.faction);
            else Wall.mend(level, Wall.GREAT, c, Walls.stuff(cities.site(w.owner()), Faction.of(w.faction), Wall.GREAT), w.faction);
            if (Wall.holed(level, Wall.GREAT, c)) continue;
            s.gaps.remove(i);
            return true;
        }
        return false;
    }

    private static boolean here(ServerLevel level, Wall.Column c) {
        return Ground.loaded(level, c.pos().getX(), c.pos().getZ());
    }

    /** Whether something else puts up this column: the next leg, or the city it ends at. */
    private static boolean elsewhere(Cities cities, LongWall w, LongWall.Stretch s, Wall.Column c) {
        if (same(c.pos(), s.to)) return true;
        if (!same(c.pos(), s.from)) return false;
        for (int id : new int[] {w.owner(), w.other()}) {
            Site at = cities.site(id);
            if (at != null && at.edge() != null && at.edge().columns.stream().anyMatch(o -> same(o.pos(), c.pos()))) return true;
        }
        return false;
    }

    private static boolean same(BlockPos a, BlockPos b) {
        return a.getX() == b.getX() && a.getZ() == b.getZ();
    }
}

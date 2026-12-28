package dev.clayfolk.city;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/**
 * Tells the core who is shut in behind a rival's wall. Only here is it known
 * where walls and gates really stand, and there it is decided what becomes of
 * them: see {@code boxed.rs}.
 */
final class Boxed {
    /** How often a way that may only be out of sight is looked for before they give up on a deposit. */
    private static final int TRIES = 3;

    private static final class March {
        final Around around;
        final long end;
        /** Null if nothing is in the way. */
        final Around.Way way;
        boolean told;

        March(Around around, long end, Around.Way way) {
            this.around = around;
            this.end = end;
            this.way = way;
        }
    }

    private final Cities cities;
    private final Map<Site, March> marches = new HashMap<>();
    private final Map<String, Integer> misses = new HashMap<>();

    Boxed(Cities cities) {
        this.cities = cities;
    }

    void clear() {
        marches.clear();
        misses.clear();
    }

    void forget(Site s) {
        marches.remove(s);
    }

    /** What was found out about the way to a deposit. Goes before anyone starts to use it. */
    void judge(Site s, int holding, int deposit, Route found) {
        CoreView.City c = cities.view().cities().get(s.city);
        CoreView.Holding h = c == null ? null : c.holdings().stream().filter(x -> x.index() == holding && x.deposit() == deposit).findFirst().orElse(null);
        String key = s.city + "/" + holding;
        Route had = s.routes.get(holding);
        if (found.shut == null) {
            misses.remove(key);
            s.routes.remove(Scene.BACK + holding);
            if (h != null && h.shut() && found.complete) {
                JsonObject o = act("let_out", s);
                o.addProperty("deposit", deposit);
                if (had != null && had.shut != null) o.addProperty("away", (int) had.length() + 6);
                cities.send(o);
            }
            return;
        }
        if (h != null && !h.shut()) {
            int by = owner(found.shut);
            JsonArray caught = caught(s, c, holding, found.shut);
            boolean sure = found.shut.inside() != null;
            if (by >= 0 && (sure || misses.merge(key, 1, Integer::sum) >= TRIES)) {
                misses.remove(key);
                JsonObject o = act("cut_off", s);
                o.addProperty("by", by);
                o.addProperty("deposit", deposit);
                o.addProperty("home", sure && found.shut.home());
                o.add("caught", caught);
                cities.send(o);
            }
        }
        s.routes.put(Scene.BACK + holding, found.shut.back());
    }

    /** Those who work there and are on the wrong side now. */
    private JsonArray caught(Site s, CoreView.City c, int holding, Route.Shut shut) {
        JsonArray out = new JsonArray();
        Scene scene = cities.scene(s, c);
        for (Soldier it : c.soldiers()) {
            if (it.target() != holding || it.job() != Soldier.DIG && it.job() != Soldier.HAUL && it.job() != Soldier.BUILD) continue;
            Scene.Pose p = scene.pose(it, cities.clock());
            if (!shut.cutsOff(p.x(), p.z())) continue;
            JsonArray one = new JsonArray();
            one.add(it.index());
            one.add(it.generation());
            out.add(one);
        }
        return out;
    }

    /** The city whose gate it is, or -1. */
    private int owner(Route.Shut shut) {
        LongWall w = Walls.longWall(cities.longWalls(), Wall.key(shut.gate().getX(), shut.gate().getZ()));
        if (w != null) return (int) (long) w.line.getFirst();
        return cities.nearest(shut.guard(), shut.gate());
    }

    // ---- Camps on the move ----

    /** The way round the walls of rivals, or as far as they get. Null if they can go straight on. */
    Around.Way way(Site s, CoreView.March m, Vec3 from, Around around) {
        March k = marches.get(s);
        if (k != null && k.end == m.end() && k.around == around) return k.way;
        Vec3 a = new Vec3(from.x, 0, from.z), b = new Vec3(s.center.getX() + 0.5, 0, s.center.getZ() + 0.5);
        Around.Way straight = around.way(a.x, a.z, b.x, b.z, false), way = null;
        if (straight.stopped()) {
            way = Detour.find(around, a, b);
            if (way == null) way = straight;
        }
        marches.put(s, new March(around, m.end(), way));
        return way;
    }

    /** Tells the core if a camp on the move will not get through, or will after all. Returns a search to do first, or null. */
    Route.Search look(Site s, CoreView.City c, Route.Pass pass) {
        March k = marches.get(s);
        if (c.march() == null || k == null || k.end != c.march().end()) {
            if (c.march() == null) marches.remove(s);
            return null;
        }
        if (k.way == null || !k.way.stopped()) {
            if (c.blocked() && !k.told) cities.send(act("let_out", s));
            k.told = true;
            return null;
        }
        if (k.told) return null;
        BlockPos at = stop(k);
        if (Ground.loaded(cities.level(), at.getX(), at.getZ())) {
            int y = Ground.top(cities.level(), at.getX(), at.getZ());
            if (y != Ground.NONE) return Route.Search.wander(cities.level(), at.atY(y), pass);
        }
        blocked(s, null);
        return null;
    }

    private static BlockPos stop(March k) {
        Vec3 p = k.way.route().end();
        return BlockPos.containing(p.x, 0, p.z);
    }

    /** They get no further than the wall. {@code found} tells whether they are shut in there, if anyone could look. */
    void blocked(Site s, Route found) {
        March k = marches.get(s);
        if (k == null || k.way == null || !k.way.stopped() || k.told) return;
        k.told = true;
        BlockPos at = stop(k);
        boolean in = found != null && found.shut != null;
        int by = in ? owner(found.shut) : nearest(at, s.faction);
        if (by < 0) return;
        JsonObject o = act("blocked", s);
        o.addProperty("by", by);
        if (!in) {
            JsonArray stop = new JsonArray();
            stop.add(cities.coreX(at.getX()));
            stop.add(cities.coreZ(at.getZ()));
            o.add("stop", stop);
        }
        cities.send(o);
    }

    /** Whose long wall they have come to. */
    private int nearest(BlockPos at, int faction) {
        int best = -1;
        double off = Double.MAX_VALUE;
        for (LongWall w : cities.longWalls()) {
            if (w.left || w.faction == faction) continue;
            for (LongWall.Stretch s : w.stretches) for (Wall.Column c : s.columns) {
                double d = c.pos().distSqr(at.atY(c.pos().getY()));
                if (d >= off) continue;
                off = d;
                best = (int) (long) w.line.getFirst();
            }
        }
        return best;
    }

    private static JsonObject act(String kind, Site s) {
        JsonObject o = new JsonObject();
        o.addProperty("act", kind);
        o.addProperty("city", s.city);
        return o;
    }
}

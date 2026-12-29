package dev.clayfolk.city;

import dev.clayfolk.folk.FolkContent;
import dev.clayfolk.folk.SoldierMob;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.phys.Vec3;

/**
 * Gives everyone of a city that is loaded a body: a real mob that goes where their job takes them, and can be met,
 * stopped, hit and killed on the way. {@link Scene} says where they mean to be. The body walks there on its own feet.
 *
 * <p>Those indoors or out of the loaded land have none. Clients draw a picture of anyone they know of who has no
 * body yet, so nobody is missing while a city's people step out one after the other.
 */
public final class Bodies {
    /** Ticks between two looks at where someone means to be. */
    private static final int EVERY = 5;
    /** How far from a player people have bodies, and how much further before they lose them. */
    private static final double NEAR = 96, SLACK = 16;
    /** Time for new bodies in one tick. */
    private static final long BIRTHS = 2_000_000;
    /** Further off than this from where they mean to be, and seen by nobody, they are put there. */
    private static final double LOST = 12, SEEN = 24;
    /** Blocks a tick, for someone who has to catch up. */
    private static final double HURRY = 0.3;

    /** Ticks without getting any nearer before they look for another way, and how many may do so in one tick. */
    private static final int STUCK = 40, SEARCHES = 2, LOST_FOR = 600;

    private int searches;
    /** How often somebody had to be put where they wanted to go, for tests. */
    public int jumps;

    private static final class City {
        final Map<Long, SoldierMob> bodies = new HashMap<>();
        CoreView.City seen;
        Scene scene;
        long drawn = Long.MIN_VALUE;
    }

    private final Cities cities;
    private final Map<Integer, City> all = new HashMap<>();

    Bodies(Cities cities) {
        this.cities = cities;
    }

    void clear() {
        for (City c : all.values()) c.bodies.values().forEach(SoldierMob::discard);
        all.clear();
    }

    /** How many there are, for tests. */
    public int count() {
        return all.values().stream().mapToInt(c -> c.bodies.size()).sum();
    }

    public SoldierMob of(int city, long person) {
        City c = all.get(city);
        return c == null ? null : c.bodies.get(person);
    }

    public List<SoldierMob> of(int city) {
        City c = all.get(city);
        return c == null ? List.of() : List.copyOf(c.bodies.values());
    }

    /** For tests: this many people at least in every city. */
    public static int crowd;

    /** Those there are, and in a test as many more who walk out of the city and back all day, without a rest. The same on both sides. */
    public static List<Soldier> people(List<Soldier> known, long clock) {
        int has = known.size();
        if (crowd <= has) return known;
        List<Soldier> all = new java.util.ArrayList<>(known);
        for (int i = has; i < crowd; i++) {
            long since = Math.floorDiv(clock + i * 37L, WALK) * WALK - i * 37L;
            all.add(new Soldier(i, 77, Soldier.SCOUT, -1, 40, since, since + WALK));
        }
        return all;
    }

    /** Ticks for such a walk, at the pace of everyone else. */
    private static final long WALK = 900;

    void tick(ServerLevel level, long now) {
        if (!level.getGameRules().get(WorldRules.REAL)) {
            if (!all.isEmpty()) clear();
            return;
        }
        searches = SEARCHES;
        long until = System.nanoTime() + BIRTHS;
        for (Site s : cities.sites()) {
            CoreView.City c = s.ruin ? null : cities.view().cities().get(s.city);
            boolean near = c != null && c.alive() && level.players().stream().anyMatch(p -> s.distanceTo(p.getX(), p.getZ()) < NEAR);
            if (near) tend(level, s, c, all.computeIfAbsent(s.city, k -> new City()), now, until);
        }
        if (now % 20 == 0) tidy(level);
    }

    private void tend(ServerLevel level, Site s, CoreView.City c, City city, long now, long until) {
        if (city.seen != c || now - city.drawn >= 20) {
            city.seen = c;
            city.drawn = now;
            city.scene = cities.scene(s, c);
        }
        List<Soldier> people = people(c.soldiers(), cities.clock());
        long then = cities.clock() + EVERY;
        for (int i = (int) Math.floorMod(now, (long) EVERY); i < people.size(); i += EVERY) {
            Soldier it = people.get(i);
            Scene.Pose p = city.scene.pose(it, then);
            SoldierMob m = city.bodies.get(it.key());
            if (m != null && (m.isRemoved() || !m.isAlive())) {
                city.bodies.remove(it.key());
                m = null;
            }
            boolean out = p.act() != Scene.Act.HIDDEN && watched(level, p.x(), p.z(), m == null ? NEAR : NEAR + SLACK) && level.isPositionEntityTicking(BlockPos.containing(p.x(), s.center.getY(), p.z()));
            if (!out) {
                if (m != null) {
                    m.discard();
                    city.bodies.remove(it.key());
                }
                continue;
            }
            if (m == null) {
                if (cities.struck(it)) continue;
                if (System.nanoTime() < until) born(level, s, c, city, it, p);
                continue;
            }
            guide(level, m, p);
        }
    }

    private void born(ServerLevel level, Site s, CoreView.City c, City city, Soldier it, Scene.Pose p) {
        Vec3 at = cities.place(p, s);
        if (at == null) return;
        SoldierMob m = FolkContent.SOLDIER.create(level, EntitySpawnReason.MOB_SUMMONED);
        if (m == null) return;
        m.snapTo(at.x, at.y, at.z, it.roll(12) * 360, 0);
        m.setFaction(c.faction());
        m.person(s.city, it.key());
        m.setPersistenceRequired();
        if (level.addFreshEntity(m)) city.bodies.put(it.key(), m);
    }

    /** Sends a body to where its owner means to be a few ticks from now. */
    private void guide(ServerLevel level, SoldierMob m, Scene.Pose p) {
        double dx = p.x() - m.getX(), dz = p.z() - m.getZ(), d = Math.hypot(dx, dz);
        if (p.act().aloft()) {
            m.feet().lost(0);
            m.feet().climb(new Vec3(p.x(), p.y(), p.z()), Math.max(0.05, m.position().distanceTo(new Vec3(p.x(), p.y(), p.z())) / EVERY));
            return;
        }
        if (d > LOST && !watched(level, m.getX(), m.getZ(), SEEN) && !watched(level, p.x(), p.z(), SEEN)) {
            Vec3 at = cities.place(p, m.getY());
            if (at != null) m.setPos(at);
            return;
        }
        if (m.feet().lost(d) > LOST_FOR) {
            // In the top of a tree, for one, when whatever they stood on is gone.
            Vec3 at = cities.place(p, m.getY());
            if (at != null) m.setPos(at);
            jumps++;
            return;
        }
        double speed = Math.min(HURRY, d / EVERY);
        if (m.follow(Math.max(speed, 0.12))) return;
        if (m.feet().stuck() > STUCK && searches > 0) {
            searches--;
            Vec3 at = cities.place(p, m.getY());
            if (at == null || m.detour(BlockPos.containing(at))) return;
            // Not even up the cliff: whatever is in the way, somebody of the city would know how to get past it.
            if (m.feet().scrambling()) {
                m.setPos(at);
                jumps++;
            } else {
                m.feet().scramble();
            }
            return;
        }
        if (d < 0.02) {
            m.feet().stop();
        } else {
            m.feet().to(new Vec3(p.x(), 0, p.z()), speed);
        }
        if (!Float.isNaN(p.face())) m.feet().face(p.face());
    }

    private static boolean watched(ServerLevel level, double x, double z, double range) {
        for (ServerPlayer p : level.players()) if (Math.abs(p.getX() - x) < range && Math.abs(p.getZ() - z) < range) return true;
        return false;
    }

    /** Lets go of cities that nobody is near any more, and of people who are no longer in them. */
    private void tidy(ServerLevel level) {
        for (Iterator<Map.Entry<Integer, City>> i = all.entrySet().iterator(); i.hasNext(); ) {
            Map.Entry<Integer, City> e = i.next();
            CoreView.City c = cities.view().cities().get(e.getKey());
            City city = e.getValue();
            java.util.Set<Long> there = new java.util.HashSet<>();
            boolean left = c == null || level.getGameTime() - city.drawn > 60;
            if (!left) for (Soldier s : people(c.soldiers(), cities.clock())) there.add(s.key());
            city.bodies.entrySet().removeIf(b -> {
                if (there.contains(b.getKey())) return false;
                b.getValue().discard();
                return true;
            });
            if (left) i.remove();
        }
    }
}

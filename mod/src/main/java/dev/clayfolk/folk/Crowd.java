package dev.clayfolk.folk;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.world.level.Level;

/**
 * Who is where among the fighting clay people of a world, looked up once a tick for all of them. So nobody has to
 * search the world for the nearest enemy, or for those they are about to bump into.
 */
public final class Crowd {
    private static final int CELL = 2;
    private static final Map<Level, Crowd> ALL = new WeakHashMap<>();

    private final List<SoldierMob> members = new ArrayList<>();
    private final Long2ObjectOpenHashMap<List<SoldierMob>> cells = new Long2ObjectOpenHashMap<>();
    private long sorted = Long.MIN_VALUE;
    private int searches;
    /** Looking for a way around something is what takes longest, so only so many may do it in one tick. */
    private static final int SEARCHES = 3;

    public static Crowd of(Level level) {
        return ALL.computeIfAbsent(level, k -> new Crowd());
    }

    public static void clear() {
        ALL.clear();
    }

    /** Whoever fights, or may be fought. They leave by themselves when they are gone. */
    public void add(SoldierMob m) {
        if (m.crowded) return;
        m.crowded = true;
        members.add(m);
    }

    public List<SoldierMob> members() {
        return members;
    }

    private void sort(long now) {
        if (now == sorted) return;
        sorted = now;
        searches = SEARCHES;
        cells.clear();
        members.removeIf(m -> !m.isAlive() || m.isRemoved());
        for (SoldierMob m : members) cells.computeIfAbsent(key(m.getX(), m.getZ()), k -> new ArrayList<>(4)).add(m);
    }

    /** Whether there is time left in this tick to look for a way. */
    boolean search(long now) {
        sort(now);
        return searches-- > 0;
    }

    private static long key(double x, double z) {
        return cell(Math.floorDiv((int) Math.floor(x), CELL), Math.floorDiv((int) Math.floor(z), CELL));
    }

    private static long cell(int x, int z) {
        return (long) x << 32 | z & 0xFFFFFFFFL;
    }

    /** The nearest one of another side within {@code range} who can be got at, or null. */
    SoldierMob foe(SoldierMob m, double range) {
        sort(m.level().getGameTime());
        int cx = Math.floorDiv(m.getBlockX(), CELL), cz = Math.floorDiv(m.getBlockZ(), CELL), rings = (int) Math.ceil(range / CELL);
        SoldierMob best = null;
        double least = range * range;
        for (int r = 0; r <= rings; r++) {
            // Whoever is further out cannot be nearer than this.
            if (best != null && least < (double) (r - 1) * CELL * (r - 1) * CELL) break;
            for (int x = -r; x <= r; x++) {
                for (int z = -r; z <= r; z += Math.abs(x) == r || z == r ? 1 : 2 * r) {
                    List<SoldierMob> here = cells.get(cell(cx + x, cz + z));
                    if (here == null) continue;
                    for (SoldierMob o : here) {
                        if (!m.against(o) || !o.isAlive() || m.gaveUpOn(o)) continue;
                        double d = o.distanceToSqr(m);
                        if (d >= least) continue;
                        least = d;
                        best = o;
                    }
                }
            }
        }
        return best;
    }

    /** Which way to give way, as {x, z}, to those standing in the same place. */
    void apart(SoldierMob m, double[] out) {
        sort(m.level().getGameTime());
        out[0] = out[1] = 0;
        int cx = Math.floorDiv(m.getBlockX(), CELL), cz = Math.floorDiv(m.getBlockZ(), CELL);
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                List<SoldierMob> here = cells.get(cell(cx + x, cz + z));
                if (here == null) continue;
                for (SoldierMob o : here) {
                    if (o == m || Math.abs(o.getY() - m.getY()) > 1) continue;
                    double dx = m.getX() - o.getX(), dz = m.getZ() - o.getZ(), d = dx * dx + dz * dz;
                    if (d >= ROOM * ROOM) continue;
                    if (d < 1e-6) {
                        // In the very same spot, each has to go another way.
                        double a = (m.getId() * 2.4) % (Math.PI * 2);
                        out[0] += Math.cos(a);
                        out[1] += Math.sin(a);
                        continue;
                    }
                    d = Math.sqrt(d);
                    out[0] += dx / d * (1 - d / ROOM);
                    out[1] += dz / d * (1 - d / ROOM);
                }
            }
        }
    }

    private static final double ROOM = 0.34;
}

package dev.clayfolk.city;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/** Looks out for fires in cities, and has people with pots put them out. See {@link BucketLine}. */
class Brigade {
    /** How far from a hearth they mind a fire, and spots looked at for each city at a time. */
    private static final int REACH = 24, SPOTS = 200, CLIMB = 5;
    /** From the last one in the line to the fire, and between two people. */
    private static final double SHORT = 1.4, GAP = 0.9;
    /** Longer than this and they give up, and for how long. */
    private static final int LONGEST = 2400, REST = 1200;
    private static final List<BlockPos> AROUND = around();

    private static final class Watch {
        int next;
        BucketLine line;
        BlockPos hearth, fire;
        /** How many were called, and when. */
        int called;
        long since;
        /** Pots emptied so far, and fires put out. */
        int poured, out;
        long tired;
    }

    private final Cities cities;
    private final Map<Integer, Watch> watches = new HashMap<>();

    Brigade(Cities cities) {
        this.cities = cities;
    }

    ServerLevel level() {
        return cities.level();
    }

    void clear() {
        watches.clear();
    }

    BucketLine line(int city) {
        Watch w = watches.get(city);
        return w == null ? null : w.line;
    }

    /** Fires put out by this line, or by the last one. For tests. */
    int saved(int city) {
        Watch w = watches.get(city);
        return w == null ? 0 : w.out;
    }

    /** What a city is up to, for tests. */
    String describe(int city) {
        Watch w = watches.get(city);
        CoreView.City c = cities.view().cities().get(city);
        return w == null || c == null ? "no watch" : "called " + w.called + ", came " + came(c).size() + ", " + w.out + " out, " + w.poured + " poured, fire at " + w.fire + ", tired until " + w.tired + ", now " + cities.clock() + ", pots " + c.tools().whole() + ", " + w.line;
    }

    private static List<BlockPos> around() {
        List<BlockPos> out = new ArrayList<>();
        for (int x = -REACH; x <= REACH; x++) for (int z = -REACH; z <= REACH; z++) if (x * x + z * z <= REACH * REACH) out.add(new BlockPos(x, 0, z));
        out.sort(Comparator.comparingInt(p -> p.getX() * p.getX() + p.getZ() * p.getZ()));
        return out;
    }

    /** Twice a second. */
    void think() {
        for (Site s : cities.places()) {
            CoreView.City c = cities.view().cities().get(s.city);
            if (s.ruin || c == null || !c.alive()) {
                watches.remove(s.city);
                continue;
            }
            Watch w = watches.computeIfAbsent(s.city, k -> new Watch());
            if (w.line != null) work(s, c, w);
            else if (w.called > 0) gather(s, c, w);
            else if (cities.clock() >= w.tired && c.tools().whole().get(Tool.POT.ordinal()) > 0) look(s, c, w);
        }
    }

    private void look(Site s, CoreView.City c, Watch w) {
        List<BlockPos> hearths = new ArrayList<>(s.quarters);
        hearths.addFirst(s.center);
        for (int i = 0; i < SPOTS; i++) {
            w.next = (w.next + 1) % (AROUND.size() * hearths.size());
            BlockPos hearth = hearths.get(w.next / AROUND.size()), p = hearth.offset(AROUND.get(w.next % AROUND.size()));
            if (!Ground.loaded(level(), p.getX(), p.getZ()) || !inside(s, p.getX() + 0.5, p.getZ() + 0.5)) continue;
            BlockPos fire = fire(p.getX(), p.getZ(), hearth.getY());
            if (fire != null) {
                // Everyone hides from enemies first.
                if (cities.scene(s, c).hiddenUntil() > cities.clock()) return;
                w.hearth = hearth;
                w.fire = fire;
                w.since = cities.clock();
                w.called = Math.clamp((int) Math.ceil(length(s, hearth, fire) / GAP) + 1, BucketLine.LEAST, BucketLine.MOST);
                call(s, w);
                return;
            }
        }
    }

    /** They do not go out of their gates for it. */
    private static boolean inside(Site s, double x, double z) {
        Ring edge = s.edge();
        return edge == null || s.fromCenter(x, z) < edge.radius - 1;
    }

    /** One on the ground here, or in a tree. */
    BlockPos fire(int x, int z, int near) {
        ServerLevel level = level();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int low = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), high = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
        if (Math.abs(low - near) >= 12) return null;
        // It may cling to a trunk next to this spot.
        for (int y = low; y < low + CLIMB; y++) if (burns(level, p.set(x, y, z))) return p.immutable();
        return high >= low + CLIMB && high - near < 12 && burns(level, p.set(x, high, z)) ? p.immutable() : null;
    }

    /** A fireplace that never goes out was meant to be there. */
    static boolean burns(ServerLevel level, BlockPos p) {
        return level.getBlockState(p).is(Blocks.FIRE) && !level.getBlockState(p.below()).is(BlockTags.INFINIBURN_OVERWORLD);
    }

    /** Again and again, as the core lets them go after a while. */
    private void call(Site s, Watch w) {
        cities.changed("call", s.city, "count", w.called, "ticks", 80);
    }

    private static List<Long> came(CoreView.City c) {
        return c.soldiers().stream().filter(BucketLine::came).map(Soldier::key).toList();
    }

    private Vec3 start(Site s, BlockPos hearth, BlockPos fire) {
        Vec3 water = water(s, fire);
        return water == null ? flat(hearth) : water;
    }

    private double length(Site s, BlockPos hearth, BlockPos fire) {
        return start(s, hearth, fire).distanceTo(flat(fire)) - SHORT - 0.8;
    }

    /** Forms a line once they are here. */
    private void gather(Site s, CoreView.City c, Watch w) {
        long now = cities.clock();
        List<Long> came = came(c);
        call(s, w);
        if (came.size() < w.called && now - w.since < 30) return;
        int pots = Math.min(c.tools().whole().get(Tool.POT.ordinal()), (came.size() + 1) / 2);
        if (came.size() < BucketLine.LEAST || pots < 1) {
            w.called = 0;
            w.tired = now + REST;
            return;
        }
        Vec3 at = flat(w.fire), way = start(s, w.hearth, w.fire).subtract(at);
        way = way.length() < 0.1 ? new Vec3(1, 0, 0) : way.normalize();
        // Too few to reach the water: the first one has the pots filled at home already.
        double length = Math.clamp(length(s, w.hearth, w.fire), (came.size() - 1) * 0.6, (came.size() - 1) * GAP);
        Vec3 to = at.add(way.scale(SHORT));
        w.line = new BucketLine(to.add(way.scale(length)), to, now, 0, pots, came);
        w.poured = w.out = 0;
    }

    private static Vec3 flat(BlockPos p) {
        return new Vec3(p.getX() + 0.5, 0, p.getZ() + 0.5);
    }

    /** The nearest to the fire that is inside the city too. */
    private Vec3 water(Site s, BlockPos fire) {
        for (BlockPos d : AROUND) {
            BlockPos p = fire.offset(d);
            if (d.distSqr(BlockPos.ZERO) > 15 * 15) break;
            if (!inside(s, p.getX() + 0.5, p.getZ() + 0.5) || !Ground.loaded(level(), p.getX(), p.getZ())) continue;
            int y = Ground.water(level(), p.getX(), p.getZ());
            if (y != Ground.NONE && Math.abs(y - fire.getY()) < 6) return flat(p);
        }
        return null;
    }

    private void work(Site s, CoreView.City c, Watch w) {
        long now = cities.clock();
        BucketLine line = w.line;
        if (line.done(now)) {
            w.line = null;
            w.called = 0;
            // Look here first for what is left of it.
            w.next = -1;
            return;
        }
        if (line.until() > 0) return;
        if (!cities.loaded(w.fire, 8)) {
            w.line = null;
            w.called = 0;
            return;
        }
        List<Long> came = came(c);
        call(s, w);
        line = w.line = line.filled(came);
        List<BlockPos> burning = burning(w.fire);
        if (burning.isEmpty()) {
            if (w.out > 0) cities.near(s, 32, Component.translatable("message.clayfolk.fire.out", s.name()));
            w.line = line.over(now);
            return;
        }
        if (now - line.since() > LONGEST || came.size() < BucketLine.LEAST || cities.scene(s, c).hiddenUntil() > now) {
            w.line = line.over(now);
            w.tired = now + REST;
            return;
        }
        while (now >= line.arrives(w.poured)) {
            w.poured++;
            if (!burning.isEmpty()) w.out += pour(burning.getFirst());
            burning = burning(w.fire);
        }
    }

    /** Within a pot's throw, the nearest first. */
    private List<BlockPos> burning(BlockPos fire) {
        List<BlockPos> out = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(fire.offset(-3, -3, -3), fire.offset(3, 6, 3))) if (burns(level(), p)) out.add(p.immutable());
        out.sort(Comparator.comparingDouble(p -> p.distSqr(fire)));
        return out;
    }

    private int pour(BlockPos at) {
        ServerLevel level = level();
        int n = 0;
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-1, -1, -1), at.offset(1, 1, 1))) {
            if (p.distManhattan(at) > 1 || !burns(level, p)) continue;
            level.removeBlock(p, false);
            n++;
        }
        Vec3 c = Vec3.atCenterOf(at);
        level.sendParticles(ParticleTypes.SPLASH, c.x, c.y, c.z, 30, 0.4, 0.2, 0.4, 0.1);
        level.sendParticles(ParticleTypes.CLOUD, c.x, c.y, c.z, 6, 0.3, 0.1, 0.3, 0.02);
        level.playSound(null, at, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.4f, 1.6f);
        return n;
    }
}

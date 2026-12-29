package dev.clayfolk.city;

import dev.clayfolk.folk.GolemMob;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * The pit in which an empire makes its colossus: a bank of earth, and in it the giant on its back, growing from
 * below as clay comes in. Nothing is dug away for it, so it never harms the land or what a player built.
 *
 * <p>The core knows only how much clay lies in it. When raiders have won some of it falls, and when a player
 * breaks some the core is told, as with {@link Wonders}.
 */
final class Cradle {
    /** What those who work on it have as target, as in the core. */
    static final int PIT = -20;
    static final String PLAN = "pit/colossus";
    /** In pieces. */
    static final int WIDE = 28, LONG = 36;
    /** Ticks between putting pieces up, looking it over, and tries to find room for it. */
    private static final int STEP = 4, LOOK = 40, AGAIN = 600;
    /** After telling the core of damage, how long until its answer can be trusted. */
    private static final int WAIT = 60;
    /** How far those who work on it stand from the bank, and how far from each other. */
    private static final double OFF = 0.45, APART = 1.5;
    private static final int BANK = bank().size();

    private final Map<Integer, Long> after = new HashMap<>();

    static boolean is(String plan) {
        return plan.equals(PLAN);
    }

    static Site.Building of(Site s) {
        for (Site.Building b : s.buildings) if (is(b.plan)) return b;
        return null;
    }

    void forget() {
        after.clear();
    }

    // ---- What it looks like ----

    /** Two steps of earth all around, with planks to bring clay in over. */
    private static List<Blueprint.Part> bank() {
        List<Blueprint.Part> out = new ArrayList<>();
        for (int y = 0; y < 3; y++) {
            for (int z = 0; z < LONG; z++) {
                for (int x = 0; x < WIDE; x++) {
                    int edge = Math.min(Math.min(x, WIDE - 1 - x), Math.min(z, LONG - 1 - z));
                    if (edge > 1 || edge == 0 && y > 0) continue;
                    boolean plank = z >= LONG / 2 - 2 && z < LONG / 2 + 1 && (y == 2 || edge == 0);
                    out.add(new Blueprint.Part(x, y, z, plank ? 'f' : 'e'));
                }
            }
        }
        return out;
    }

    static Blueprint draw() {
        List<Blueprint.Part> parts = bank();
        for (int y = 0; y < 8; y++) {
            for (int z = 2; z < LONG - 2; z++) for (int x = 2; x < WIDE - 2; x++) if (body(x, y, z)) parts.add(new Blueprint.Part(x, y, z, face(x, y, z) ? 'k' : 'y'));
        }
        return new Blueprint(WIDE, LONG, 8, List.copyOf(parts), List.of(), false);
    }

    /** Eyes and a mouth, looking up. */
    private static boolean face(int x, int y, int z) {
        return y == 6 && (z == 6 && (x == 12 || x == 15) || z == 8 && x > 11 && x < 16);
    }

    /** Half as many pieces as the walking one has dots on its picture, with its head at the low end. */
    private static boolean body(int x, int y, int z) {
        int out = x < WIDE / 2 ? WIDE / 2 - 1 - x : x - WIDE / 2; // from the middle, the same on both sides
        if (z < 4) return y < 6 && out < 4 && (z == 3 || out != 1 && out != 2 && (y == 0 || y == 5 || out == 3)); // battlements
        if (z < 10) return y < 7 && out < 4 && (out < 3 || y < 6);
        if (out < 6 && z < 23) return y < (z < 18 && out < 5 ? 8 : z == 20 ? 6 : 7); // chest and belt
        if (out > 6 && out < 11) {
            if (z >= 10 && z < 14) return y < 7;                    // shoulders
            if (z >= 14 && z < 22) return y < 5 && out < 10;         // arms
            if (z >= 22 && z < 27) return y < 6;                    // fists
        }
        if (out == 6) return z >= 10 && z < 14 && y < 5;            // between the shoulder and the chest
        return out > 0 && out < 6 && z >= 23 && y < (z >= 31 ? 7 : z % 4 == 0 ? 4 : 5); // legs, and feet that point up
    }

    static int bankPieces() {
        return BANK;
    }

    /** How many pieces are to be up when this much clay is in it. The bank comes first. */
    static int pieces(CoreView.Mould m, int all) {
        return BANK + (int) Math.clamp((all - BANK) * m.clay() / Math.max(1, m.cost()), 0, all - BANK);
    }

    // ---- Putting it up ----

    /** Returns clay newly found missing, for the core to hear of. */
    int work(ServerLevel level, Site s, CoreView.Mould m, long now) {
        if (now % STEP != 2) return 0;
        Site.Building b = of(s);
        if (m == null) {
            if (b == null || !Builder.loaded(level, b)) return 0;
            s.buildings.remove(b);
            Builder.clear(level, b);
            s.pit = Vec3.atBottomCenterOf(b.corner.offset(b.blueprint().blocksX(b.turns) / 2, 0, b.blueprint().blocksZ(b.turns) / 2));
            return 0;
        }
        boolean ready = now >= after.getOrDefault(s.city, 0L);
        if (b == null) {
            if (!ready) return 0;
            b = Builder.site(level, s, PLAN);
            if (b == null) after.put(s.city, now + AGAIN);
            else s.buildings.add(b);
            return 0;
        }
        if (!Builder.loaded(level, b)) return 0;
        int all = b.blueprint().parts().size();
        double clay = (double) m.cost() / (all - BANK);
        if (now % LOOK == 2) {
            int bank = (int) b.gaps.stream().filter(i -> i < BANK).count(), found = Repair.gone(level, b);
            // The bank is only earth.
            found -= (int) b.gaps.stream().filter(i -> i < BANK).count() - bank;
            if (found > 0) {
                after.put(s.city, now + WAIT);
                return Math.max(1, (int) Math.round(found * clay));
            }
        }
        if (!ready) return 0;
        int want = pieces(m, all), up = b.done - b.gaps.size();
        if (up > want + 12 && up > BANK) Wonders.fall(level, b, Math.min(12, up - Math.max(BANK, want)));
        else if (up < want) Wonders.mend(level, s, b, want - up > 400 ? 48 : want - up > 40 ? 6 : 1);
        return 0;
    }

    /** It gets up where it lay, in a cloud of dust. Null if it did not lie anywhere. */
    static GolemMob rise(ServerLevel level, Site s, CoreView.Golem g) {
        Vec3 at = s.pit;
        s.pit = null;
        if (at == null) return null;
        GolemMob m = GolemMob.send(level, at, GolemMob.Kind.COLOSSUS, s.faction, s.city, g.health(), g.most());
        if (m == null) return null;
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.CLAY.defaultBlockState()), at.x, at.y + 2, at.z, 200, 2, 2, 2, 0.1);
        level.playSound(null, BlockPos.containing(at), SoundEvents.RAVAGER_ROAR, SoundSource.NEUTRAL, 3, 0.5f);
        return m;
    }

    // ---- Those who work on it ----

    /** Where they stand, all around it and looking in. Nobody if there is nothing to do. */
    static List<Streets.Nook> hands(Site s, CoreView.Mould m) {
        Site.Building b = m == null || !m.busy() ? null : of(s);
        if (b == null || b.done == 0) return List.of();
        double x0 = b.corner.getX(), z0 = b.corner.getZ();
        // Which way its long side lies.
        boolean turned = (b.turns & 1) == 1;
        double sx = (turned ? LONG : WIDE) / 4.0, sz = (turned ? WIDE : LONG) / 4.0;
        List<Streets.Nook> out = new ArrayList<>();
        for (double x = x0 + 1; x < x0 + sx; x += APART) {
            out.add(new Streets.Nook(new Vec3(x, b.corner.getY(), z0 - OFF), Lane.yaw(0, 1)));
            out.add(new Streets.Nook(new Vec3(x, b.corner.getY(), z0 + sz + OFF), Lane.yaw(0, -1)));
        }
        for (double z = z0 + 1; z < z0 + sz; z += APART) {
            out.add(new Streets.Nook(new Vec3(x0 - OFF, b.corner.getY(), z), Lane.yaw(1, 0)));
            out.add(new Streets.Nook(new Vec3(x0 + sx + OFF, b.corner.getY(), z), Lane.yaw(-1, 0)));
        }
        return out;
    }
}

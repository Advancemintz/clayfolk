package dev.clayfolk.city;

import dev.clayfolk.folk.SoldierMob;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.DoubleFunction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * The riders among those who attack a wall. They wait behind the others. When
 * the way is open, spiders climb over, frogs leap, bees fly and silverfish dig
 * under, and the rest ride through the hole. If the attackers are to lose, none
 * of them gets further than the top. They fall off there, and the animal runs
 * away, or a spider would climb right back up.
 */
final class Riders {
    private static final int MOST = 3, TAKES = 36, NEXT = 7;

    private static final class Rider {
        final SoldierMob man;
        final Mob mount;
        final Critter kind;
        /** From where it is to the foot of the wall, the top (or down under) and the end. Null while it stays on the ground. */
        Vec3[] path;
        long at;

        Rider(SoldierMob man, Mob mount, Critter kind) {
            this.man = man;
            this.mount = mount;
            this.kind = kind;
        }

        void hold(boolean on) {
            for (Mob m : new Mob[] {man, mount}) {
                m.setNoAi(on);
                m.setDeltaMovement(Vec3.ZERO);
                m.fallDistance = 0;
            }
        }
    }

    private final List<Rider> all = new ArrayList<>();
    private boolean in;

    /** Up to half of {@code men} get on, archers last. With {@code whole}, there will be no hole in the wall to ride through. */
    Riders(ServerLevel level, List<SoldierMob> men, List<Critter> mounts, boolean whole) {
        List<Critter> kinds = mounts.stream().filter(k -> k.crosses() || !whole).sorted(Comparator.comparing(k -> !k.crosses())).toList();
        List<SoldierMob> able = men.reversed().stream().filter(m -> m.isAlive() && !m.isPassenger() && m.role != SoldierMob.Role.ARCHER).toList();
        int n = Math.min(Math.min(MOST, men.size() / 2), Math.min(able.size(), kinds.size()));
        for (int i = 0; i < n; i++) {
            Stables.ride(level, able.get(i), kinds.get(i));
            if (able.get(i).getVehicle() instanceof Mob m) all.add(new Rider(able.get(i), m, kinds.get(i)));
        }
    }

    boolean has(SoldierMob m) {
        return all.stream().anyMatch(r -> r.man == m);
    }

    /** Off they go. {@code over} gives the way across for someone this far to the side. */
    void cross(ServerLevel level, DoubleFunction<Vec3[]> over, boolean in) {
        this.in = in;
        int i = 0;
        for (Rider r : all) {
            if (!r.kind.crosses() || !r.man.isAlive() || r.man.getVehicle() != r.mount) continue;
            Vec3[] p = over.apply((i % 3 - 1) * 0.9);
            Vec3 from = r.mount.position(), high = r.kind == Critter.SILVERFISH ? new Vec3(p[1].x, p[0].y - 0.9, p[1].z) : p[1];
            r.path = new Vec3[] {from, p[0], high, in ? p[2] : p[0]};
            r.at = level.getGameTime() + 1 + (long) i++ * NEXT; // the first of them on the next tick
        }
    }

    void tick(ServerLevel level) {
        for (Rider r : all) {
            long t = level.getGameTime() - r.at;
            if (r.path == null || t < 0) continue;
            if (t >= TAKES || !r.man.isAlive() || !r.mount.isAlive() || r.man.getVehicle() != r.mount) {
                land(r);
                if (!in) lose(level, r);
                continue;
            }
            if (t == 0) r.hold(true);
            // The ground they pass through does not hurt them.
            r.man.setInvulnerableTime(5);
            r.mount.setInvulnerableTime(5);
            double f = (t + 1) / (double) TAKES * 3;
            int leg = Math.min(2, (int) f);
            Vec3 a = r.path[leg], b = r.path[leg + 1], p = a.lerp(b, f - leg);
            if (r.kind == Critter.FROG || r.kind == Critter.BEE) p = p.add(0, Math.sin((f - leg) * Math.PI) * 0.35, 0);
            Vec3 way = b.subtract(a).multiply(1, 0, 1);
            float yaw = way.lengthSqr() < 0.01 ? r.mount.getYRot() : (float) Math.toDegrees(Math.atan2(-way.x, way.z));
            r.mount.snapTo(p.x, p.y, p.z, yaw, 0);
            r.mount.yBodyRot = r.mount.yHeadRot = yaw;
            if (r.kind == Critter.SILVERFISH && t % 3 == 0) {
                level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.DIRT.defaultBlockState()), p.x, r.path[1].y + 0.1, p.z, 6, 0.2, 0.1, 0.2, 0.05);
            }
            if (t == TAKES / 3) level.playSound(null, r.mount.blockPosition(), r.kind == Critter.FROG ? SoundEvents.FROG_LONG_JUMP : SoundEvents.SPIDER_STEP, SoundSource.HOSTILE, 0.8f, 1.2f);
        }
    }

    private static void land(Rider r) {
        Vec3 end = r.path[3];
        r.path = null;
        r.hold(false);
        // Never left in or under the wall, not even alone.
        Mob low = r.man.getVehicle() == r.mount ? r.mount : r.man;
        low.snapTo(end.x, end.y, end.z);
        if (low == r.man && r.mount.isAlive()) r.mount.snapTo(end.x, end.y, end.z);
    }

    private static void lose(ServerLevel level, Rider r) {
        r.man.stopRiding();
        if (!r.mount.isAlive()) return;
        level.sendParticles(ParticleTypes.POOF, r.mount.getX(), r.mount.getY() + 0.3, r.mount.getZ(), 10, 0.3, 0.2, 0.3, 0.03);
        r.mount.discard();
    }

    /** The show is over. */
    void stop() {
        for (Rider r : all) if (r.path != null) land(r);
    }
}

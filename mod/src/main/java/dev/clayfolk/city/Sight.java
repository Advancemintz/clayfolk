package dev.clayfolk.city;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.clayfolk.city.Scene.Act;
import dev.clayfolk.city.Scene.Carry;
import dev.clayfolk.city.Scene.Pose;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Something new that everybody wants to see: a wonder that was finished, or what was made at its altar. They look,
 * point and talk about it for a day. As with an {@link Occasion}, it is always a day that has yet to begin.
 *
 * @param at the middle of it, and {@code spots} is where there is room to stand around it
 */
public record Sight(Vec3 at, long day, List<Vec3> spots) {
    private static final int MOST = 24, TURN = 160;
    /** Farther than this from the fire nobody walks for it. */
    private static final double FAR = 60;

    static final Codec<Sight> CODEC = RecordCodecBuilder.create(i -> i.group(
            Vec3.CODEC.fieldOf("at").forGetter(Sight::at),
            Codec.LONG.fieldOf("day").forGetter(Sight::day),
            Vec3.CODEC.listOf().fieldOf("spots").forGetter(Sight::spots)).apply(i, Sight::new));

    /** The next day, unless there is something to see already, or no room around it. Most stand where the {@code front} is. */
    static boolean plan(Level level, Site s, BlockPos corner, int width, int depth, Vec3 front, long now) {
        long day = now - Math.floorMod(now, Scene.DAY) + Scene.DAY;
        s.sights.removeIf(o -> now >= o.day + Scene.DAY * 2 || now < o.day - Scene.DAY * 2);
        if (on(s.sights, day) != null) return false;
        List<Vec3> all = new ArrayList<>();
        // Three rows, all the way around.
        for (double out : new double[] {1.5, 2.5, 3.5}) {
            double x0 = corner.getX() - out, z0 = corner.getZ() - out, w = width + out * 2, d = depth + out * 2;
            for (double k = 0; k < (w + d) * 2; k += 1.5) {
                double x = k < w ? x0 + k : k < w + d ? x0 + w : k < w * 2 + d ? x0 + w * 2 + d - k : x0;
                double z = k < w ? z0 : k < w + d ? z0 + k - w : k < w * 2 + d ? z0 + d : z0 + (w + d) * 2 - k;
                int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
                if (!Ground.loaded(level, bx, bz)) continue;
                int y = Ground.top(level, bx, bz);
                if (y != Ground.NONE && Math.abs(y - corner.getY()) <= 2 && Ground.clear(level, bx, y, bz, 1)) all.add(new Vec3(bx + 0.5, y, bz + 0.5));
            }
        }
        if (all.size() < 4) return false;
        List<Vec3> spots = all.stream().distinct().sorted(java.util.Comparator.comparingDouble(v -> v.distanceToSqr(front))).limit(MOST).toList();
        s.sights.add(new Sight(new Vec3(corner.getX() + width / 2.0, corner.getY(), corner.getZ() + depth / 2.0), day, spots));
        return true;
    }

    /** What there is to see on this day, or null. */
    static Sight on(List<Sight> all, long dawn) {
        for (Sight o : all) if (o.day == dawn) return o;
        return null;
    }

    /** There, a while of looking at it, and back. Null if it is too far for them. */
    Pose visit(Scene c, Soldier s, Scene.Home home, Vec3 base, double into, double one, int h, long now) {
        int first = h >> 14 & 255;
        for (int i = 0; i < 4; i++) {
            Vec3 there = spots.get((first + i * 7) % spots.size());
            // Without a way that is known they would go straight through the houses.
            if (home.off(there) > FAR || !c.streets().covers(there.x, there.z) || c.streets().blocked(there.x, there.z)
                    || c.streets().lane(Vec3.atBottomCenterOf(home.fire()), there) == null) continue;
            Vec3 spot = c.streets().beside(there, s.index());
            float face = Lane.yaw(at.x - spot.x, at.z - spot.z);
            int late = h & 127;
            return Life.visit(c, s, c.walk(s, home, base, there, spot), into, one, 200, Carry.NONE, Carry.NONE, t -> {
                int turn = s.hash((int) ((t + late) / TURN) + 5000) & 7;
                return new Pose(spot.x, spot.y, spot.z, turn < 4 ? Act.GAZE : turn < 6 ? Act.POINT : Act.TALK, Carry.NONE, turn < 6 ? face : face + (turn == 6 ? 70 : -70));
            });
        }
        return null;
    }

    static void write(FriendlyByteBuf b, List<Sight> all) {
        b.writeByte(all.size());
        for (Sight o : all) {
            Works.vec(b, o.at);
            b.writeLong(o.day);
            b.writeByte(o.spots.size());
            for (Vec3 v : o.spots) Works.vec(b, v);
        }
    }

    static List<Sight> read(FriendlyByteBuf b) {
        List<Sight> out = new ArrayList<>();
        for (int n = b.readByte(); n > 0; n--) {
            Vec3 at = Works.vec(b);
            long day = b.readLong();
            List<Vec3> spots = new ArrayList<>();
            for (int k = b.readByte(); k > 0; k--) spots.add(Works.vec(b));
            out.add(new Sight(at, day, spots));
        }
        return out;
    }
}

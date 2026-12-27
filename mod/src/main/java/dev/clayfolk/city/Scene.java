package dev.clayfolk.city;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Everything needed to work out where each soldier of a city is at any tick.
 * The server and every client share it, so nobody has to send movement.
 */
public record Scene(int city, int faction, int stage, BlockPos center, long hiddenFrom, long hiddenUntil, boolean raining,
                    Vec3 work, Vec3 wall, List<Vec3> doors, Map<Integer, Route> routes, Vec3 marchFrom, long marchStart, long marchEnd) {
    public enum Act { WALK, IDLE, DIG, BUILD, HIDDEN }

    public enum Carry { NONE, CLAY, BRICK, TOOL, TORCH, SPYGLASS, FLAG }

    /** Where and how a soldier is. {@code y} is only a hint, and NaN where unknown. */
    public record Pose(double x, double y, double z, Act act, Carry carry) {
        boolean near(double px, double pz, double range) {
            return Math.abs(px - x) < range && Math.abs(pz - z) < range;
        }
    }

    private static final long DAY = 24_000, WORK = 12_000;

    public Pose pose(Soldier s, long now) {
        double cx = center.getX() + 0.5, cy = center.getY(), cz = center.getZ() + 0.5;
        double t = Math.clamp((now - s.since()) / (double) Math.max(1, s.until() - s.since()), 0, 1);
        // Each has a patch of ground by the fire that is theirs.
        double angle = s.roll(1) * Mth.TWO_PI, reach = 1.2 + s.roll(2) * 1.8;
        double hx = Math.cos(angle) * reach, hz = Math.sin(angle) * reach;

        Pose p = switch (s.job()) {
            case Soldier.MARCH -> march(s, now, hx, hz);
            case Soldier.ENVOY -> new Pose(cx, cy, cz, Act.HIDDEN, Carry.NONE); // away, see Trip
            case Soldier.SCOUT -> {
                double way = s.roll((int) s.since()) * Mth.TWO_PI, d = s.load() * (t < 0.5 ? t * 2 : 2 - t * 2);
                yield new Pose(cx + hx + Math.cos(way) * d, d < 8 ? cy : Double.NaN, cz + hz + Math.sin(way) * d, Act.WALK, Carry.SPYGLASS);
            }
            case Soldier.DIG, Soldier.HAUL -> trip(s, t, hx, hz);
            case Soldier.BUILD -> s.target() < 0 ? build(s, now, t, cx, cy, cz, hx, hz) : trip(s, t, hx, hz);
            case Soldier.RENEW -> new Pose(cx + hx * 1.5, cy, cz + hz * 1.5, Act.DIG, Carry.TOOL);
            default -> rest(s, now, cx, cy, cz, hx, hz);
        };
        return now >= hiddenFrom && now < hiddenUntil && p.near(cx, cz, 24) && s.job() != Soldier.MARCH ? hide(s, p, now) : p;
    }

    private Pose trip(Soldier s, double t, double hx, double hz) {
        Route r = routes.get(s.target());
        if (r == null) return new Pose(center.getX() + 0.5 + hx, center.getY(), center.getZ() + 0.5 + hz, Act.IDLE, Carry.NONE);
        // Diggers spend real time at the pit. 25 ticks a piece, as in balance.toml.
        double stay = s.job() == Soldier.DIG ? Math.min(0.8, s.load() * 25.0 / Math.max(1, s.until() - s.since())) : 0.02;
        double walk = (1 - stay) / 2;
        double f = t < walk ? t / walk : t > 1 - walk ? (1 - t) / walk : 1;
        double a = s.roll(4) * Mth.TWO_PI, spread = 0.4 + s.roll(5) * 1.6;
        double ox = hx * (1 - f) + Math.cos(a) * spread * f, oz = hz * (1 - f) + Math.sin(a) * spread * f;
        // Keep to the path in the middle, with a little room to pass.
        double edge = Math.abs(f * 2 - 1);
        double squeeze = 0.25 + 0.75 * edge * edge * edge * edge;
        Vec3 p = r.along(f);
        boolean there = f >= 1, back = t > 0.5;
        Carry carry = s.job() == Soldier.HAUL ? (back ? Carry.CLAY : Carry.NONE) : s.job() == Soldier.DIG ? Carry.TOOL : back ? Carry.NONE : Carry.BRICK;
        return new Pose(p.x + ox * squeeze, p.y, p.z + oz * squeeze, there && s.job() == Soldier.DIG ? Act.DIG : Act.WALK, carry);
    }

    private Pose build(Soldier s, long now, double t, double cx, double cy, double cz, double hx, double hz) {
        double a = s.roll((int) s.since()) * Mth.TWO_PI;
        // The core's numbers for the wall count down from -2.
        Vec3 to = s.target() < -1 ? wall : work;
        double tx = to.x + Math.cos(a) * 0.6, tz = to.z + Math.sin(a) * 0.6;
        double f = t < 0.25 ? t * 4 : t > 0.75 ? (1 - t) * 4 : 1;
        return new Pose(Mth.lerp(f, cx + hx, tx), Mth.lerp(f, cy, to.y), Mth.lerp(f, cz + hz, tz), f >= 1 ? Act.BUILD : Act.WALK, t < 0.7 ? Carry.BRICK : Carry.NONE);
    }

    private Pose rest(Soldier s, long now, double cx, double cy, double cz, double hx, double hz) {
        long time = Math.floorMod(now, DAY);
        if (time >= WORK) {
            // Night: most sleep indoors, and a few keep watch by the fire.
            if (s.hash(6) % 5 == 0) return new Pose(cx + hx * 0.7, cy, cz + hz * 0.7, Act.IDLE, Carry.TORCH);
            return hide(s, new Pose(cx + hx, cy, cz + hz, Act.IDLE, Carry.NONE), now, s.since());
        }
        long turn = (now + (s.hash(7) & 255)) / 220, into = (now + (s.hash(7) & 255)) % 220;
        double[] a = spot(s, turn), b = spot(s, turn + 1);
        double f = Math.min(1, into / 50.0);
        return new Pose(cx + Mth.lerp(f, a[0], b[0]), cy, cz + Mth.lerp(f, a[1], b[1]), f < 1 ? Act.WALK : Act.IDLE, Carry.NONE);
    }

    private static double[] spot(Soldier s, long turn) {
        double a = s.roll((int) turn * 2 + 20) * Mth.TWO_PI, r = 0.9 + s.roll((int) turn * 2 + 21) * 2.2;
        return new double[] {Math.cos(a) * r, Math.sin(a) * r};
    }

    private Pose march(Soldier s, long now, double hx, double hz) {
        double cx = center.getX() + 0.5, cz = center.getZ() + 0.5;
        if (marchFrom == null) return new Pose(cx + hx, center.getY(), cz + hz, Act.IDLE, Carry.NONE);
        double f = Math.clamp((now - marchStart) / (double) Math.max(1, marchEnd - marchStart), 0, 1);
        double back = s.roll(8) * 5 / Math.max(6, Math.hypot(cx - marchFrom.x, cz - marchFrom.z));
        f = Math.clamp(f * (1 + back) - back, 0, 1);
        return new Pose(Mth.lerp(f, marchFrom.x, cx) + hx * 0.4, Double.NaN, Mth.lerp(f, marchFrom.z, cz) + hz * 0.4, Act.WALK, s.hash(9) % 3 == 0 ? Carry.CLAY : Carry.BRICK);
    }

    private Pose hide(Soldier s, Pose p, long now) {
        return hide(s, p, now, hiddenFrom);
    }

    private Pose hide(Soldier s, Pose p, long now, long from) {
        if (doors.isEmpty()) return new Pose(p.x, p.y, p.z, now - from > 40 ? Act.HIDDEN : Act.WALK, Carry.NONE);
        Vec3 door = doors.get(Math.floorMod(s.hash(10), doors.size()));
        double f = (now - from) / 40.0;
        if (f >= 1) return new Pose(door.x, door.y, door.z, Act.HIDDEN, Carry.NONE);
        return new Pose(Mth.lerp(f, p.x, door.x), door.y, Mth.lerp(f, p.z, door.z), Act.WALK, Carry.NONE);
    }

    public void write(FriendlyByteBuf b) {
        b.writeVarInt(city);
        b.writeByte(faction);
        b.writeByte(stage);
        b.writeBlockPos(center);
        b.writeLong(hiddenFrom);
        b.writeLong(hiddenUntil);
        b.writeBoolean(raining);
        vec(b, work);
        vec(b, wall);
        b.writeVarInt(doors.size());
        doors.forEach(d -> vec(b, d));
        b.writeVarInt(routes.size());
        routes.forEach((i, r) -> {
            b.writeVarInt(i);
            r.write(b);
        });
        b.writeBoolean(marchFrom != null);
        if (marchFrom != null) {
            vec(b, marchFrom);
            b.writeLong(marchStart);
            b.writeLong(marchEnd);
        }
    }

    public static Scene read(FriendlyByteBuf b) {
        int city = b.readVarInt(), faction = b.readByte(), stage = b.readByte();
        BlockPos center = b.readBlockPos();
        long from = b.readLong(), until = b.readLong();
        boolean raining = b.readBoolean();
        Vec3 work = vec(b), wall = vec(b);
        List<Vec3> doors = new ArrayList<>();
        for (int n = Math.min(b.readVarInt(), 256); n > 0; n--) doors.add(vec(b));
        Map<Integer, Route> routes = new HashMap<>();
        for (int n = Math.min(b.readVarInt(), 64); n > 0; n--) routes.put(b.readVarInt(), Route.read(b));
        boolean march = b.readBoolean();
        return new Scene(city, faction, stage, center, from, until, raining, work, wall, doors, routes,
                march ? vec(b) : null, march ? b.readLong() : 0, march ? b.readLong() : 0);
    }

    private static void vec(FriendlyByteBuf b, Vec3 v) {
        b.writeFloat((float) v.x);
        b.writeFloat((float) v.y);
        b.writeFloat((float) v.z);
    }

    private static Vec3 vec(FriendlyByteBuf b) {
        return new Vec3(b.readFloat(), b.readFloat(), b.readFloat());
    }
}

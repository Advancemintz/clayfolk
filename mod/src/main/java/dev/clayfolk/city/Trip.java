package dev.clayfolk.city;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;

/**
 * Envoys, caravans, robbers, a runner, people from an outpost or soldiers helping an ally, on their way somewhere, there, or on their way home. Like a
 * {@link Scene}, it lets the server and every client work out where they are.
 *
 * @param a where the way begins, which is their own city unless {@code back}
 * @param legs how many equal parts the way is in, and {@code ways} the ones that have been looked at
 * @param about the other city, which for robbers is the one whose caravan they are after
 * @param answer below 0 until there is one, 0 for no and 1 for yes. For robbers, whether they got the load, and for a runner, 1 once the letter is handed over
 * @param party the {@link Soldier#key} of each
 */
public record Trip(What what, int city, int faction, int about, long left, long walk, long stay, int answer, boolean back, Vec3 a, Vec3 b, int legs, Map<Integer, Route> ways, Cargo load, List<Long> party) {
    /** The order matters for sending them. */
    public enum What {
        ENVOYS, CARAVAN, ROBBERS, RUNNER,
        /** On the way between a city and its outpost. */
        CREW,
        /** At home at an outpost, which is no trip at all: from the fire at {@code a} to work at {@code b}. */
        CAMP,
        /** With supplies, to one of their own outposts if {@code about} is their own city, or to a friend. */
        SUPPLY,
        /** Soldiers who help an ally. */
        AID
    }

    /** The {@link #ways} of a camp. */
    static final int TO_WORK = 0, TO_BED = 1;
    static final long WORK = 12_000;
    private static final long DAY = 24_000, TO_BED_TICKS = 40;

    /** They stop this far from the middle of the fire, and walk this far apart. */
    private static final double SHORT = 2, APART = 0.9;
    /** Soldiers stand in rows of this many. */
    private static final int ROW = 4;

    /** How far along the way they are, from 0 at {@code a} to 1. Below 0 before and after. */
    double along(int who, long now) {
        double far = Math.max(1, a.distanceTo(b)), t = now - left, all = 2 * walk + stay;
        if (t < 0 || t > all) return -1;
        // The second walks behind the first, whichever way they go.
        double late = who * APART / far;
        double f = t < walk + stay ? t / walk - late : 1 - (t - walk - stay) / walk + late;
        f = Math.clamp(f, 0, 1);
        return back ? 1 - f : f;
    }

    /** Null once they are home. */
    public Scene.Pose pose(int who, long now) {
        if (what == What.CAMP) return camp(who, now);
        double f = along(who, now);
        if (f < 0) return null;
        boolean talking = now >= left + walk && now < left + walk + stay;
        double on = f * legs;
        int leg = Math.min((int) on, legs - 1);
        Route r = ways.get(leg);
        Vec3 p;
        if (r == null) {
            double edge = Math.min(0.4, SHORT / Math.max(1, a.distanceTo(b)));
            p = a.lerp(b, Math.clamp(f, edge, 1 - edge));
        } else {
            // Paths wind, so stopping short goes by how long they really are.
            double edge = Math.min(0.4, SHORT / Math.max(1, r.length()));
            p = r.along(Math.clamp(on - leg, leg == 0 ? edge : 0, leg == legs - 1 ? 1 - edge : 1));
        }
        // A few stand side by side. Soldiers who came to help stand in rows, one behind the other.
        int row = what == What.AID ? ROW : Math.max(1, party.size()), rank = who / row;
        double side = talking ? who % row - (Math.min(row, party.size() - rank * row) - 1) / 2.0 : 0, behind = talking ? (back ? 1 : -1) * rank : 0;
        Vec3 way = b.subtract(a).multiply(1, 0, 1).normalize();
        Scene.Carry has = what == What.CREW && load.empty() && now < left + walk ? Scene.Carry.TOOL : carry(who);
        return new Scene.Pose(p.x - way.z * side + way.x * behind, r == null ? Double.NaN : p.y, p.z + way.x * side + way.z * behind, talking ? Scene.Act.IDLE : Scene.Act.WALK, has);
    }

    /** By day they dig, and now and then bring some to the fire. At night one keeps watch and the rest sleep. */
    private Scene.Pose camp(int who, long now) {
        long key = party.get(who), time = Math.floorMod(now, DAY);
        Soldier s = new Soldier((int) (key >> 32), (int) key, Soldier.POST, -1, 0, 0, 0);
        double angle = s.roll(1) * Math.PI * 2, x = Math.cos(angle), z = Math.sin(angle);
        Route work = ways.get(TO_WORK), bed = ways.get(TO_BED);
        double by = 1.2, there = 0.5 + s.roll(5) * 1.4;
        // They stop at dusk one after another, and so they start.
        long late = Math.floorMod(s.hash(14), 200), walk = Math.max(20, (long) (work.length() * 10)), rest = 60;
        long day = time - late, since = day < 0 ? DAY : day - WORK;
        if (since >= 0) {
            if (who == 0) return near(work.along(0), x, z, by, Scene.Act.IDLE, Scene.Carry.TORCH);
            double f = since / (double) TO_BED_TICKS;
            // Without a roof they sleep out of sight by the fire.
            if (bed == null || f >= 1) return near(work.along(0), x, z, by, Scene.Act.HIDDEN, Scene.Carry.NONE);
            return near(bed.along(f), x, z, by * (1 - f), Scene.Act.WALK, Scene.Carry.NONE);
        }
        // Each turn begins and ends at the fire, and so does the day.
        long turn = WORK / Math.max(1, WORK / (600 + Math.floorMod(s.hash(15), 300) + 2 * walk)), dig = Math.max(1, turn - rest - 2 * walk), t = day % turn;
        if (t < rest) return near(work.along(0), x, z, by, Scene.Act.IDLE, Scene.Carry.NONE);
        if (t < rest + walk) return go(work, (t - rest) / (double) walk, x, z, by, there, Scene.Carry.TOOL);
        if (t < rest + walk + dig) return near(work.along(1), x, z, there, Scene.Act.DIG, Scene.Carry.TOOL);
        return go(work, Math.max(0, 1 - (t - rest - walk - dig) / (double) walk), x, z, by, there, Scene.Carry.LOAD);
    }

    /** Somewhere between the fire and work, each a little to their own side. */
    private static Scene.Pose go(Route work, double f, double x, double z, double by, double there, Scene.Carry carry) {
        // They keep to the path in the middle.
        double off = f < 0.5 ? Math.max(0.3, by * (1 - 4 * f)) : Math.max(0.3, there * (4 * f - 3));
        return near(work.along(f), x, z, off, Scene.Act.WALK, carry);
    }

    private static Scene.Pose near(Vec3 p, double x, double z, double off, Scene.Act act, Scene.Carry carry) {
        return new Scene.Pose(p.x + x * off, p.y, p.z + z * off, act, carry);
    }

    private Scene.Carry carry(int who) {
        return switch (what) {
            // The first has the flag. Turned away, they put it down.
            // The other has clay with them, if they came to pay for peace.
            case ENVOYS -> who > 0 ? load.empty() ? Scene.Carry.NONE : Scene.Carry.LOAD : answer == 0 ? Scene.Carry.NONE : Scene.Carry.FLAG;
            case AID -> who > 0 ? Scene.Carry.SWORD : Scene.Carry.FLAG;
            case RUNNER -> answer < 0 ? Scene.Carry.LETTER : Scene.Carry.NONE;
            case CARAVAN, CREW -> load.empty() ? Scene.Carry.NONE : Scene.Carry.LOAD;
            // Someone keeps a hand free on the way home, too.
            case ROBBERS -> load.empty() || who == 0 ? Scene.Carry.SWORD : Scene.Carry.LOAD;
            case CAMP -> Scene.Carry.NONE;
            // The last one guards the rest. Those who go to help a friend all do.
            case SUPPLY -> who == party.size() - 1 && who > 1 || load.empty() && about != city && answer < 0 ? Scene.Carry.SWORD
                    : !load.empty() ? Scene.Carry.LOAD : answer < 0 ? Scene.Carry.TOOL : Scene.Carry.NONE;
        };
    }

    public static byte[] write(List<Trip> trips) {
        FriendlyByteBuf b = new FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        b.writeVarInt(trips.size());
        trips.forEach(t -> t.write(b));
        byte[] out = new byte[b.readableBytes()];
        b.readBytes(out);
        return out;
    }

    public static List<Trip> read(byte[] body) {
        FriendlyByteBuf b = new FriendlyByteBuf(io.netty.buffer.Unpooled.wrappedBuffer(body));
        List<Trip> out = new ArrayList<>();
        for (int n = Math.min(b.readVarInt(), 256); n > 0; n--) out.add(read(b));
        return out;
    }

    private void write(FriendlyByteBuf buf) {
        buf.writeByte(what.ordinal());
        buf.writeVarInt(city);
        buf.writeByte(faction);
        buf.writeVarInt(about);
        buf.writeByte(load.good().ordinal());
        buf.writeVarInt(load.count());
        buf.writeLong(left);
        buf.writeVarLong(walk);
        buf.writeVarLong(stay);
        buf.writeByte(answer);
        buf.writeBoolean(back);
        for (Vec3 v : List.of(a, b)) {
            buf.writeDouble(v.x);
            buf.writeDouble(v.z);
        }
        buf.writeVarInt(legs);
        buf.writeVarInt(ways.size());
        ways.forEach((i, r) -> {
            buf.writeVarInt(i);
            r.write(buf);
        });
        buf.writeVarInt(party.size());
        party.forEach(buf::writeLong);
    }

    private static Trip read(FriendlyByteBuf b) {
        What what = What.values()[Math.floorMod(b.readByte(), What.values().length)];
        int city = b.readVarInt(), faction = b.readByte(), about = b.readVarInt();
        Cargo load = new Cargo(Cargo.Good.values()[Math.floorMod(b.readByte(), Cargo.Good.values().length)], b.readVarInt());
        long left = b.readLong(), walk = b.readVarLong(), stay = b.readVarLong();
        int answer = b.readByte();
        boolean back = b.readBoolean();
        Vec3 from = new Vec3(b.readDouble(), 0, b.readDouble()), to = new Vec3(b.readDouble(), 0, b.readDouble());
        int legs = Math.max(1, b.readVarInt());
        Map<Integer, Route> ways = new HashMap<>();
        for (int n = Math.min(b.readVarInt(), 512); n > 0; n--) ways.put(b.readVarInt(), Route.read(b));
        List<Long> party = new ArrayList<>();
        for (int n = Math.min(b.readVarInt(), 16); n > 0; n--) party.add(b.readLong());
        if (what == What.CAMP) ways.putIfAbsent(TO_WORK, new Route(List.of(from, to), true, true));
        return new Trip(what, city, faction, about, left, walk, stay, answer, back, from, to, legs, ways, load, party);
    }
}

package dev.clayfolk.city;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;

/**
 * Envoys, a caravan, robbers, a runner or soldiers helping an ally, on their way somewhere, there, or on their way home. Like a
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
    public enum What { ENVOYS, CARAVAN, ROBBERS, RUNNER, AID }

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
        Scene.Carry has = carry(who);
        return new Scene.Pose(p.x - way.z * side + way.x * behind, r == null ? Double.NaN : p.y, p.z + way.x * side + way.z * behind, talking ? Scene.Act.IDLE : Scene.Act.WALK, has);
    }

    private Scene.Carry carry(int who) {
        return switch (what) {
            // The first has the flag. Turned away, they put it down.
            case ENVOYS -> answer == 0 || who > 0 ? Scene.Carry.NONE : Scene.Carry.FLAG;
            case AID -> who > 0 ? Scene.Carry.SWORD : Scene.Carry.FLAG;
            case RUNNER -> answer < 0 ? Scene.Carry.LETTER : Scene.Carry.NONE;
            case CARAVAN -> load.empty() ? Scene.Carry.NONE : Scene.Carry.LOAD;
            // Someone keeps a hand free on the way home, too.
            case ROBBERS -> load.empty() || who == 0 ? Scene.Carry.SWORD : Scene.Carry.LOAD;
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
        return new Trip(what, city, faction, about, left, walk, stay, answer, back, from, to, legs, ways, load, party);
    }
}

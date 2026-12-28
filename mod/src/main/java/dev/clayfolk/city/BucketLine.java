package dev.clayfolk.city;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * People in a line who pass pots of water along to a fire, and the empty ones back. The core only
 * knows that they were called. The server and every client work out from this where each pot is.
 *
 * @param from where the pots are filled, and {@code to} is where the last one stands
 * @param until when they go back to what they were doing, or 0 while it burns
 * @param people by {@link Soldier#key}, in order
 */
public record BucketLine(Vec3 from, Vec3 to, long since, long until, int pots, List<Long> people) {
    /** Ticks to take their places, and for a pot to change hands. */
    static final int GATHER = 60, PASS = 8;
    static final int LEAST = 3, MOST = 14;

    /** The core's number for people who were called, after those with an axe and a pickaxe. */
    static final int CALLED = -10;

    static boolean came(Soldier s) {
        return s.job() == Soldier.REST && s.target() == CALLED;
    }

    /** Steps from one time that a pot sets out until it does again. */
    private int round() {
        return 2 * (people.size() - 1);
    }

    /** When the pot that is number {@code n} from the start reaches the fire. */
    long arrives(long n) {
        return since + GATHER + (people.size() - 1 + n * round() / pots) * PASS;
    }

    /** What this one does now instead of {@code usual}. */
    Scene.Pose pose(Soldier s, Scene.Pose usual, long now) {
        int place = people.indexOf(s.key());
        if (place < 0 || now < since || !came(s)) return usual;
        double there = until > 0 && now > until ? 1 - (now - until) / (double) GATHER : (now - since) / (double) GATHER;
        if (there <= 0) return usual;
        Vec3 at = from.lerp(to, place / (double) (people.size() - 1));
        if (there < 1) return new Scene.Pose(Mth.lerp(there, usual.x(), at.x), Double.NaN, Mth.lerp(there, usual.z(), at.z), Scene.Act.WALK, Scene.Carry.NONE);
        return new Scene.Pose(at.x, Double.NaN, at.z, Scene.Act.IDLE, pot(place, now));
    }

    private Scene.Carry pot(int place, long now) {
        long step = (now - since - GATHER) / PASS;
        for (int i = 0; i < pots; i++) {
            long mine = step - (long) i * round() / pots;
            if (mine < 0) break; // still to be filled
            int in = (int) (mine % round());
            if (in == place) return Scene.Carry.FULL_POT;
            if (round() - in == place) return Scene.Carry.POT;
        }
        return Scene.Carry.NONE;
    }

    /** Those who are gone are replaced by others who came. */
    BucketLine filled(List<Long> came) {
        if (came.containsAll(people)) return this;
        List<Long> now = new ArrayList<>(people), spare = new ArrayList<>(came);
        spare.removeAll(people);
        for (int i = 0; i < now.size() && !spare.isEmpty(); i++) if (!came.contains(now.get(i))) now.set(i, spare.removeFirst());
        return new BucketLine(from, to, since, until, pots, now);
    }

    BucketLine over(long now) {
        return new BucketLine(from, to, since, now, pots, people);
    }

    boolean done(long now) {
        return until > 0 && now > until + GATHER;
    }

    void write(FriendlyByteBuf b) {
        for (double d : new double[] {from.x, from.z, to.x, to.z}) b.writeDouble(d);
        b.writeVarLong(since);
        b.writeVarLong(until);
        b.writeByte(pots);
        b.writeByte(people.size());
        people.forEach(b::writeLong);
    }

    static BucketLine read(FriendlyByteBuf b) {
        Vec3 from = new Vec3(b.readDouble(), 0, b.readDouble()), to = new Vec3(b.readDouble(), 0, b.readDouble());
        long since = b.readVarLong(), until = b.readVarLong();
        int pots = b.readByte();
        List<Long> people = new ArrayList<>();
        for (int n = b.readByte(); n > 0; n--) people.add(b.readLong());
        return new BucketLine(from, to, since, until, pots, people);
    }
}

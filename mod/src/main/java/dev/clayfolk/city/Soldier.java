package dev.clayfolk.city;

import net.minecraft.network.FriendlyByteBuf;

/** One soldier's current order: do this job, from tick {@code since} to {@code until}. */
public record Soldier(int index, int generation, int job, int target, int load, long since, long until, int tool) {
    // The order of Job in clay-core.
    public static final int REST = 1, MARCH = 2, SCOUT = 3, DIG = 4, HAUL = 5, BUILD = 6, RENEW = 7, ENVOY = 8, SHUT = 9, TRADE = 10, ROB = 11, RUN = 12, POST = 13, FORAY = 14, SUPPLY = 15, AID = 16;

    /** Without a tool. */
    public Soldier(int index, int generation, int job, int target, int load, long since, long until) {
        this(index, generation, job, target, load, since, until, 0);
    }

    /** Stays the same for as long as this soldier lives. */
    public long key() {
        return key(index, generation);
    }

    static long key(int index, int generation) {
        return (long) index << 32 | generation & 0xFFFFFFFFL;
    }

    /** A steady random number for this soldier. */
    public int hash(int salt) {
        int h = index * 0x9E3779B9 + generation * 0x85EBCA6B + salt * 0xC2B2AE35;
        h = (h ^ h >>> 15) * 0x2C1B3C6D;
        h = (h ^ h >>> 12) * 0x297A2D39;
        return h ^ h >>> 15;
    }

    /** Steady, from 0 up to 1. */
    public float roll(int salt) {
        return (hash(salt) & 0xFFFF) / 65536f;
    }

    public void write(FriendlyByteBuf b) {
        b.writeVarInt(index);
        b.writeVarInt(generation);
        b.writeByte(job);
        b.writeVarInt(target + 1);
        b.writeVarInt(load);
        b.writeVarLong(since);
        b.writeVarLong(until - since);
        b.writeByte(tool);
    }

    public static Soldier read(FriendlyByteBuf b) {
        int index = b.readVarInt(), generation = b.readVarInt(), job = b.readByte(), target = b.readVarInt() - 1, load = b.readVarInt();
        long since = b.readVarLong();
        return new Soldier(index, generation, job, target, load, since, since + b.readVarLong(), b.readByte());
    }
}

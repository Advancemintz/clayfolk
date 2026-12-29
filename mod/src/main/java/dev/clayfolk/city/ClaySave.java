package dev.clayfolk.city;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.clayfolk.mini.MiniContent;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** Everything about the clay people that is stored with the world. */
final class ClaySave extends SavedData {
    private static final Codec<ClaySave> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.BYTE_BUFFER.fieldOf("core").forGetter(s -> ByteBuffer.wrap(s.core)),
            BlockPos.CODEC.fieldOf("origin").forGetter(s -> s.origin),
            Site.CODEC.listOf().fieldOf("sites").forGetter(s -> s.sites),
            Pit.CODEC.listOf().fieldOf("pits").forGetter(s -> s.pits),
            LongWall.CODEC.listOf().optionalFieldOf("long_walls", List.of()).forGetter(s -> s.longWalls),
            Highway.CODEC.listOf().optionalFieldOf("roads", List.of()).forGetter(s -> s.roads),
            Chronicle.Entry.CODEC.listOf().optionalFieldOf("chronicle", List.of()).forGetter(s -> s.chronicle),
            Outposts.Camp.CODEC.listOf().optionalFieldOf("outposts", List.of()).forGetter(s -> s.outposts),
            Loans.Loan.CODEC.listOf().optionalFieldOf("loans", List.of()).forGetter(s -> s.loans),
            Dig.CODEC.listOf().optionalFieldOf("digs", List.of()).forGetter(s -> s.digs),
            Hunts.Grudge.CODEC.listOf().optionalFieldOf("grudges", List.of()).forGetter(s -> s.grudges)).apply(i, ClaySave::new));
    static final SavedDataType<ClaySave> TYPE = new SavedDataType<>(MiniContent.id("cities"), ClaySave::new, CODEC, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

    byte[] core;
    /** The world position at the middle of the core's map. */
    BlockPos origin;
    final List<Site> sites;
    final List<Pit> pits;
    final List<LongWall> longWalls;
    final List<Highway> roads;
    /** Oldest first. */
    final List<Chronicle.Entry> chronicle;
    final List<Outposts.Camp> outposts;

    /** Tools that players gave to cities. */
    final List<Loans.Loan> loans;
    /** Where avatars dig. */
    final List<Dig> digs;
    /** Whom avatars may come for. */
    final List<Hunts.Grudge> grudges;

    private ClaySave() {
        this(ByteBuffer.allocate(0), BlockPos.ZERO, List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of());
    }

    private ClaySave(ByteBuffer core, BlockPos origin, List<Site> sites, List<Pit> pits, List<LongWall> longWalls, List<Highway> roads, List<Chronicle.Entry> chronicle, List<Outposts.Camp> outposts, List<Loans.Loan> loans, List<Dig> digs, List<Hunts.Grudge> grudges) {
        this.core = new byte[core.remaining()];
        core.duplicate().get(this.core);
        this.origin = origin;
        this.sites = new ArrayList<>(sites);
        this.pits = new ArrayList<>(pits);
        this.longWalls = new ArrayList<>(longWalls);
        this.roads = new ArrayList<>(roads);
        this.chronicle = new ArrayList<>(chronicle);
        this.outposts = new ArrayList<>(outposts);
        this.loans = new ArrayList<>(loans);
        this.digs = new ArrayList<>(digs);
        this.grudges = new ArrayList<>(grudges);
    }
}

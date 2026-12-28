package dev.clayfolk.test;

import dev.clayfolk.city.Ground;
import dev.clayfolk.city.Scene;
import dev.clayfolk.city.Soldier;
import dev.clayfolk.folk.SoldierMob;
import dev.clayfolk.mini.MiniBlockEntity;
import dev.clayfolk.net.Packets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * What one side of the two-player test sees around a camp, as lines of text
 * that can be compared. The server and both clients use this same code.
 */
final class DuoLook {
    private static final int RADIUS = 28;

    private DuoLook() {}

    /** Sent to a client: do {@code what}, then answer. The packet order means it has seen all that was sent before. */
    record Ask(int id, String what, BlockPos at, long number) implements CustomPacketPayload {
        static final Type<Ask> TYPE = new Type<>(Identifier.fromNamespaceAndPath("clayfolk-test", "ask"));
        static final StreamCodec<RegistryFriendlyByteBuf, Ask> CODEC = StreamCodec.of((b, p) -> {
            b.writeVarInt(p.id);
            b.writeUtf(p.what);
            b.writeBlockPos(p.at);
            b.writeLong(p.number);
        }, b -> new Ask(b.readVarInt(), b.readUtf(), b.readBlockPos(), b.readLong()));

        @Override
        public Type<Ask> type() {
            return TYPE;
        }
    }

    record Answer(int id, List<String> lines) implements CustomPacketPayload {
        static final Type<Answer> TYPE = new Type<>(Identifier.fromNamespaceAndPath("clayfolk-test", "answer"));
        static final StreamCodec<RegistryFriendlyByteBuf, Answer> CODEC = StreamCodec.of((b, p) -> {
            b.writeVarInt(p.id);
            b.writeVarInt(p.lines.size());
            p.lines.forEach(b::writeUtf);
        }, b -> {
            int id = b.readVarInt();
            List<String> lines = new ArrayList<>();
            for (int n = b.readVarInt(); n > 0; n--) lines.add(b.readUtf());
            return new Answer(id, lines);
        });

        @Override
        public Type<Answer> type() {
            return TYPE;
        }
    }

    static void register() {
        PayloadTypeRegistry.clientboundPlay().register(Ask.TYPE, Ask.CODEC);
        PayloadTypeRegistry.serverboundPlay().registerLarge(Answer.TYPE, Answer.CODEC, 1 << 22);
    }

    /** Camps, everyone's orders and places at one moment, real soldiers, and every mini block near {@code center}. */
    static List<String> around(Level level, Collection<Packets.Seen> cities, BlockPos center, long clock) {
        List<String> out = new ArrayList<>();
        for (Packets.Seen seen : cities) {
            Scene s = seen.scene();
            if (!s.center().closerThan(center, 100)) continue; // others come and go with distance
            out.add("camp " + s.city() + " faction " + s.faction() + " stage " + s.stage() + " at " + s.center().toShortString() + " people " + seen.soldiers().size()
                    + " doors " + s.homes().getFirst().doors().size() + " routes " + s.routes().size() + " hidden " + s.hiddenUntil() + " rain " + s.raining());
            for (Soldier it : seen.soldiers()) {
                Scene.Pose p = s.pose(it, clock);
                // Further away a player has no ground to put them on.
                boolean far = Math.hypot(p.x() - center.getX(), p.z() - center.getZ()) > 90;
                double y = far || Double.isNaN(p.y()) || !Ground.loaded(level, (int) Math.floor(p.x()), (int) Math.floor(p.z())) ? 0 : Ground.feet(level, p.x(), p.z(), p.y());
                out.add(String.format(java.util.Locale.ROOT, "soldier %d/%d.%d job %d %s %s at %.2f %.2f %.2f", s.city(), it.index(), it.generation(), it.job(), p.act(), p.carry(), p.x(), y, p.z()));
            }
        }
        for (SoldierMob m : level.getEntitiesOfClass(SoldierMob.class, new AABB(center).inflate(RADIUS), m -> !m.puppet && m.isAlive())) {
            out.add("real soldier " + m.getId() + " faction " + m.getFaction() + " holding " + m.getMainHandItem() + " bubble " + m.getBubble());
        }
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-RADIUS, -10, -RADIUS), center.offset(RADIUS, 12, RADIUS))) {
            BlockState b = level.getBlockState(p);
            if (!BuiltInRegistries.BLOCK.getKey(b.getBlock()).getNamespace().equals("clayfolk")) continue;
            String more = level.getBlockEntity(p) instanceof MiniBlockEntity m ? " pieces " + m.grid().count() + " " + shape(m) : "";
            out.add("block " + p.toShortString() + " " + b + more);
        }
        Collections.sort(out);
        return out;
    }

    /** Which of the 64 cells are filled. Names, because hash codes of blocks differ between processes. */
    private static String shape(MiniBlockEntity m) {
        StringBuilder s = new StringBuilder();
        for (int y = 0; y < 4; y++) for (int z = 0; z < 4; z++) for (int x = 0; x < 4; x++) {
            var p = m.grid().get(x, y, z);
            s.append(p == null ? "-" : BuiltInRegistries.BLOCK.getKey(p.material()).getPath() + "." + p.shape()).append(',');
        }
        return Integer.toHexString(s.toString().hashCode());
    }
}

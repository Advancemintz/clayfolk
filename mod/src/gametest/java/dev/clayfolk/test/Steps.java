package dev.clayfolk.test;

import com.mojang.authlib.GameProfile;
import dev.clayfolk.Clayfolk;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.levelgen.Heightmap;

/** Things several tests need to do. */
public final class Steps {
    private Steps() {}

    /** Takes a pretend player to the nearest city, so that it becomes real. */
    public static void visit(GameTestHelper test, ServerPlayer p) {
        var level = test.getLevel();
        int[] tries = {0};
        boolean[] there = {false};
        test.onEachTick(() -> {
            if (there[0]) return;
            BlockPos city = Clayfolk.cities().nearestCity(0, 0);
            if (city == null) {
                test.assertTrue(tries[0]++ < 200, "no city to visit");
                return;
            }
            there[0] = true;
            for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) level.setChunkForced((city.getX() >> 4) + x, (city.getZ() >> 4) + z, true);
            BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, city.offset(8, 0, 8));
            p.teleportTo(top.getX() + 0.5, top.getY(), top.getZ() + 0.5);
        });
    }

    /** A pretend player that can be fought. The usual one always says it is in creative mode. */
    public static ServerPlayer survivor(GameTestHelper test) {
        var level = test.getLevel();
        var server = level.getServer();
        var cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "test-survivor"), false);
        ServerPlayer p = new ServerPlayer(server, level, cookie.gameProfile(), cookie.clientInformation());
        Connection wire = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(wire);
        server.getPlayerList().placeNewPlayer(wire, p, cookie);
        p.setGameMode(GameType.SURVIVAL);
        return p;
    }

    public static void leave(ServerPlayer p) {
        p.level().getServer().getPlayerList().remove(p);
    }
}

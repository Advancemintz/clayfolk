package dev.clayfolk.test;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.city.Scene;
import dev.clayfolk.city.Soldier;
import dev.clayfolk.client.ClientFolk;
import dev.clayfolk.folk.SoldierMob;
import dev.clayfolk.net.Packets;
import java.util.List;
import java.util.Map;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/** One of the two real game clients in the two-player test. It does as the server asks. */
public final class DuoClient implements ClientModInitializer {
    /** Ticks spent outside a world. Joins at the start, and again after being sent away. */
    private static int outside;

    @Override
    public void onInitializeClient() {
        if (!DuoServer.ON) return;
        String server = System.getProperty("clayfolk.duo.server");
        ClientPlayNetworking.registerGlobalReceiver(DuoLook.Ask.TYPE, (ask, c) -> {
            Minecraft mc = c.client();
            ClientPlayNetworking.send(new DuoLook.Answer(ask.id(), answer(mc, ask)));
        });
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            mc.options.pauseOnLostFocus = false;
            outside = mc.level != null || mc.gui.overlay() != null ? 0 : outside + 1;
            if (outside % 200 != 20) return;
            ConnectScreen.startConnecting(new TitleScreen(), mc, ServerAddress.parseString(server),
                    new ServerData("duo", server, ServerData.Type.OTHER), false, null);
        });
    }

    private static List<String> answer(Minecraft mc, DuoLook.Ask ask) {
        Map<Packets.Seen, Long> known = ClientFolk.known();
        return switch (ask.what()) {
            case "look" -> DuoLook.around(mc.level, known.keySet(), ask.at(), ask.number());
            case "shown" -> List.of("" + ClientFolk.shown());
            // The clock this client really draws each city by.
            case "clock" -> known.entrySet().stream().map(e -> e.getKey().scene().city() + " " + (mc.level.getGameTime() + e.getValue())).sorted().toList();
            // Pictures in the wrong place, or missing.
            case "pictures" -> known.entrySet().stream().flatMap(e -> e.getKey().soldiers().stream().map(s -> astray(mc, e.getKey().scene(), s, mc.level.getGameTime() + e.getValue())))
                    .filter(java.util.Objects::nonNull).toList();
            case "hit" -> {
                SoldierMob m = ClientFolk.picture(ask.at().getX(), ask.number());
                if (m != null) mc.gameMode.attack(mc.player, m);
                yield List.of("" + (m != null));
            }
            case "near" -> List.of("" + (mc.player.distanceToSqr(Vec3.atCenterOf(ask.at())) < 9));
            case "aim" -> {
                mc.player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(ask.at()));
                yield List.of();
            }
            case "break" -> List.of("" + mc.gameMode.startDestroyBlock(ask.at(), Direction.UP));
            default -> throw new IllegalArgumentException(ask.what());
        };
    }

    private static String astray(Minecraft mc, Scene scene, Soldier s, long now) {
        SoldierMob m = ClientFolk.picture(scene.city(), s.key());
        // Drawn at the end of the last tick, so either moment will do.
        for (long at = now - 1; at <= now; at++) {
            Scene.Pose p = scene.pose(s, at);
            double far = Math.hypot(p.x() - mc.player.getX(), p.z() - mc.player.getZ());
            if (p.act() == Scene.Act.HIDDEN || far > 70 ? m == null || far > 70 : m != null && Math.hypot(m.getX() - p.x(), m.getZ() - p.z()) < 0.5) return null;
        }
        return s + (m == null ? " is not drawn" : " is drawn at " + m.position() + " but belongs at " + scene.pose(s, now));
    }
}

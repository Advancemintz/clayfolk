package dev.clayfolk.city;

import com.google.gson.JsonObject;
import dev.clayfolk.Clayfolk;
import dev.clayfolk.mini.MiniBlockEntity;
import dev.clayfolk.net.Packets;
import dev.clayfolk.test.Play;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.zip.Deflater;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;

/** The most there can be in one place: a great city with every wonder, homes in trees and an empire's wall. What it costs to run, to draw and to send. */
public final class GreatCityClientTest implements FabricClientGameTest {
    private static final int SAMPLE = 400, DISTRICTS = 10, TREES = 28, AWAY = 3000;
    private static final int VIEW = 10;

    private static volatile long began;
    private static volatile List<Double> ticks;

    @Override
    public void runTest(ClientGameTestContext game) {
        if (!Play.wanted(getClass())) return;
        ServerTickEvents.START_SERVER_TICK.register(s -> began = System.nanoTime());
        ServerTickEvents.END_SERVER_TICK.register(s -> {
            List<Double> all = ticks;
            if (all != null) all.add((System.nanoTime() - began) / 1e6);
        });
        try (TestSingleplayerContext world = game.worldBuilder().create()) {
            game.getInput().resizeWindow(1600, 900);
            // Tests see less far than players do.
            game.runOnClient(mc -> mc.options.renderDistance().set(VIEW));
            var server = world.getServer();
            server.runCommand("gamerule send_command_feedback false");
            server.runCommand("time set 1000");
            Play.awaitCamps(game, server);
            server.runCommand("execute as @p run clayfolk goto");
            until(game, 300, () -> server.computeOnServer(s -> !Clayfolk.cities().places().isEmpty()), "a camp");
            server.runCommand("gamemode spectator @a");
            Site site = server.computeOnServer(s -> Clayfolk.cities().places().getFirst());
            build(game, server, site);

            BlockPos c = site.center;
            String over = (c.getX() + 60) + " " + (c.getY() + 45) + " " + (c.getZ() + 60) + " 135 35";
            server.runCommand("tp @a " + over);
            game.waitTicks(100);
            game.waitTicks(200);
            game.takeScreenshot("great-city");
            describe(server, site);

            server.runCommand("tp @a " + (c.getX() + AWAY) + " " + (c.getY() + 45) + " " + c.getZ() + " 135 35");
            game.waitTicks(400);
            game.waitTicks(200);
            measure(game, server, "nothing near");
            sent(server, new BlockPos(c.getX() + AWAY, 0, c.getZ()), "nothing near");

            for (int i = 0; i < 3; i++) {
                start(server);
                server.runCommand("tp @a " + over);
                game.waitTicks(SAMPLE);
                report(server, "coming to it, time " + (i + 1));
                if (i == 2) break;
                server.runCommand("tp @a " + (c.getX() + AWAY) + " " + (c.getY() + 45) + " " + c.getZ() + " 135 35");
                game.waitTicks(200);
            }
            game.waitTicks(200);
            measure(game, server, "all of it in view");
            sent(server, c, "all of it");
            server.runCommand("gamemode creative @a");
            server.runCommand("tp @a " + c.getX() + " " + (c.getY() + 1) + " " + (c.getZ() + 3) + " 180 5");
            game.waitTicks(60);
            measure(game, server, "at the fire");
            game.takeScreenshot("great-city-fire");
        }
        Clayfolk.LOG.info("Great city client test passed");
    }

    private static void build(ClientGameTestContext game, TestServerContext server, Site site) {
        BlockPos c = site.center;
        server.runOnServer(s -> {
            for (int k = 0; k < TREES; k++) {
                double a = k * 2.4, r = 13 + k * 1.1;
                int x = c.getX() + (int) (Math.cos(a) * r), z = c.getZ() + (int) (Math.sin(a) * r), y = Ground.top(s.overworld(), x, z);
                if (y != Ground.NONE) TreeTests.grow(s.overworld(), k % 2 == 0 ? "birch" : "oak", new BlockPos(x, y, z));
            }
        });
        String here = "execute positioned " + c.getX() + " " + c.getY() + " " + c.getZ() + " run clayfolk ";
        for (int i = 0; i < TREES; i++) {
            server.runCommand(here + "tree " + new String[] {"ladder", "stairs", "string", "lookout"}[i % 4]);
            game.waitTicks(3);
        }
        for (int i = 0; i < TREES; i++) {
            server.runCommand(here + "tree bridge");
            game.waitTicks(3);
        }
        server.runCommand(here + "grow " + DISTRICTS);
        server.runOnServer(s -> Clayfolk.cities().join(site.city, 250));
        until(game, 300, () -> city(server, site) != null && city(server, site).great(), "a great city");
        for (Marvel m : Marvel.values()) server.runCommand(here + "wonder " + m.id());
        server.runCommand(here + "wall great");
        // Those who answer to it, for the wall around them all.
        for (int i = 0; server.computeOnServer(s -> others(site.city).size()) < 2; i++) {
            if (i > 20) throw new AssertionError("too few rivals");
            int n = i;
            server.runOnServer(s -> {
                CoreView.Brief b = Clayfolk.cities().seen().all().get(site.city);
                JsonObject o = of("found", site.city);
                o.addProperty("x", b.x() + 400 + 100 * n);
                o.addProperty("z", b.z());
                o.addProperty("count", 20);
                Clayfolk.cities().send(o);
            });
            game.waitTicks(20);
        }
        server.runOnServer(s -> {
            List<Integer> all = new ArrayList<>(List.of(site.city));
            all.addAll(others(site.city).subList(0, 2));
            for (int o : all.subList(1, 3)) {
                JsonObject n = of("swear", o);
                n.addProperty("to", site.city);
                n.addProperty("unrest", 0);
                Clayfolk.cities().send(n);
                n = of("expand", o);
                n.addProperty("districts", 0);
                Clayfolk.cities().send(n);
            }
            for (int[] pair : new int[][] {{0, 1}, {1, 2}, {0, 2}}) {
                JsonObject n = of("wall", all.get(pair[0]));
                n.addProperty("tier", 4);
                n.addProperty("to", all.get(pair[1]));
                Clayfolk.cities().send(n);
            }
        });
        until(game, 1200, () -> server.computeOnServer(s -> Arrays.stream(Marvel.values()).allMatch(m -> Wonders.of(site, m) != null && Wonders.of(site, m).finished())), "all four wonders");
        // Until nothing more goes up.
        int last = -1;
        for (int i = 0; i < 40; i++) {
            int now = server.computeOnServer(s -> site.piecesUp());
            if (now == last) break;
            last = now;
            game.waitTicks(200);
        }
    }

    private static void describe(TestServerContext server, Site site) {
        server.runOnServer(s -> {
            CoreView.City c = Clayfolk.cities().seen().cities().get(site.city);
            Clayfolk.LOG.info("Great city: {} people, {} buildings, {} of them in trees, {} bridges, {} wonders, {} walls, {} pieces, {} pieces of long wall", c.people(), site.buildings.size(),
                    site.buildings.stream().filter(b -> TreeHome.is(b.plan)).count(), site.buildings.stream().filter(b -> Bridges.is(b.plan)).count(), c.wonders().size(), site.walls().size(), site.piecesUp(),
                    Clayfolk.cities().longWalls().stream().flatMap(w -> w.stretches.stream()).mapToInt(x -> x.wall.size()).sum());
        });
    }

    // ---- Measuring ----

    private static void start(TestServerContext server) {
        server.runOnServer(s -> Clayfolk.cities().pace().clear());
        ticks = java.util.Collections.synchronizedList(new ArrayList<>());
    }

    private static void report(TestServerContext server, String what) {
        double[] t = ticks.stream().mapToDouble(d -> d).sorted().toArray();
        ticks = null;
        String own = server.computeOnServer(s -> String.format(Locale.ROOT, "%.2f ms on average, 99%% under %.1f, slowest %.1f (%s)", Clayfolk.cities().pace().mean(), Clayfolk.cities().pace().under(0.99), Clayfolk.cities().pace().slowest(), Clayfolk.cities().pace().blame()));
        Clayfolk.LOG.info(String.format(Locale.ROOT, "Great city, %s: ticks of %.2f ms, 99%% under %.1f, slowest %.1f; Clayfolk's own part %s", what, Arrays.stream(t).average().orElse(0), t[t.length * 99 / 100], t[t.length - 1], own));
    }

    private static void measure(ClientGameTestContext game, TestServerContext server, String what) {
        start(server);
        long[] frames = new long[SAMPLE];
        for (int i = 0; i < SAMPLE; i++) {
            frames[i] = game.computeOnClient(mc -> mc.getFrameTimeNs());
            game.waitTick();
        }
        report(server, what);
        Arrays.sort(frames);
        Clayfolk.LOG.info(String.format(Locale.ROOT, "Great city, %s: frames of %.2f ms, 95%% under %.2f", what, frames[SAMPLE / 2] / 1e6, frames[SAMPLE * 95 / 100] / 1e6));
    }

    /** What a player who comes here is sent, as far as it can be told without a network. */
    private static void sent(TestServerContext server, BlockPos at, String what) {
        server.runOnServer(s -> {
            ServerLevel level = s.overworld();
            long raw = 0, small = 0, most = 0, minis = 0;
            for (int dx = -VIEW; dx <= VIEW; dx++) {
                for (int dz = -VIEW; dz <= VIEW; dz++) {
                    LevelChunk chunk = level.getChunk((at.getX() >> 4) + dx, (at.getZ() >> 4) + dz);
                    minis += chunk.getBlockEntities().values().stream().filter(MiniBlockEntity.class::isInstance).count();
                    var b = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
                    ClientboundLevelChunkWithLightPacket.STREAM_CODEC.encode(b, new ClientboundLevelChunkWithLightPacket(chunk, level.getLightEngine(), null, null));
                    byte[] bytes = new byte[b.readableBytes()];
                    b.readBytes(bytes);
                    int packed = packed(bytes);
                    raw += bytes.length;
                    small += packed;
                    most = Math.max(most, packed);
                }
            }
            long people = 0, maps = 0;
            for (Site x : Clayfolk.cities().places()) {
                CoreView.City c = Clayfolk.cities().seen().cities().get(x.city);
                if (c == null || x.distanceTo(at.getX(), at.getZ()) > 160) continue;
                people += packed(Packets.write(Clayfolk.cities().scene(x, c), c.soldiers()));
                maps += packed(x.map(level.getGameTime()).write());
            }
            Clayfolk.LOG.info("Great city, {}: {} chunks take {} KB, {} KB when packed, the largest {} KB; {} blocks of small pieces; people {} bytes, map {} bytes", what, (2 * VIEW + 1) * (2 * VIEW + 1), raw / 1024, small / 1024, most / 1024, minis, people, maps);
        });
    }

    private static int packed(byte[] b) {
        Deflater d = new Deflater();
        d.setInput(b);
        d.finish();
        byte[] out = new byte[8192];
        int n = 0;
        while (!d.finished()) n += d.deflate(out);
        d.end();
        return n;
    }

    // ---- Helpers ----

    private static CoreView.City city(TestServerContext server, Site site) {
        return server.computeOnServer(s -> Clayfolk.cities().seen().cities().get(site.city));
    }

    private static List<Integer> others(int us) {
        return Clayfolk.cities().seen().all().stream().filter(b -> b.alive() && b.id() != us).map(CoreView.Brief::id).toList();
    }

    private static JsonObject of(String act, int city) {
        JsonObject o = new JsonObject();
        o.addProperty("act", act);
        o.addProperty("city", city);
        return o;
    }

    private static void until(ClientGameTestContext game, int tries, BooleanSupplier ok, String what) {
        for (int i = 0; !ok.getAsBoolean(); i++) {
            if (i > tries) throw new AssertionError("never happened: " + what);
            game.waitTicks(5);
        }
    }
}

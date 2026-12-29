package dev.clayfolk.test;

import com.mojang.authlib.GameProfile;
import dev.clayfolk.Clayfolk;
import dev.clayfolk.city.Cities;
import dev.clayfolk.city.CoreView;
import dev.clayfolk.city.Site;
import io.netty.channel.embedded.EmbeddedChannel;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.locks.LockSupport;
import javax.management.ObjectName;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Whether memory stays level in a long game: a great city, and a player who comes by every day and goes far away or
 * leaves the game again. Only runs with {@code ./gradlew runGameTestSoak}, because it changes the whole world.
 */
public final class SoakTests {
    private static final boolean ON = Boolean.getBoolean("clayfolk.soak");
    private static final int DAYS = Math.max(10, Integer.getInteger("clayfolk.soak.days", 60)), HERE = 1800, AWAY = 260;
    private static final BlockPos FAR = new BlockPos(20_000, 0, 0);

    private ServerPlayer player;
    private Connection connection;
    private EmbeddedChannel line;
    private int city = -1, day, wait;
    private boolean here;
    private Map<String, long[]> first;
    private final Map<Integer, Long> used = new TreeMap<>();

    static {
        // Time for chunks to be loaded, saved and let go.
        if (ON) ServerTickEvents.END_SERVER_TICK.register(s -> LockSupport.parkNanos(2_000_000));
    }

    @GameTest(maxTicks = 1_000_000)
    public void memoryStaysLevel(GameTestHelper test) {
        if (!ON) {
            test.succeed();
            return;
        }
        ServerLevel level = test.getLevel();
        Cities cities = Clayfolk.cities();
        // Nobody near a player moves without this.
        level.getServer().getPlayerList().setViewDistance(10);
        level.getServer().getPlayerList().setSimulationDistance(10);
        join(level);
        go(level, FAR);
        cities.skip(45);
        wait = 200;
        test.onEachTick(() -> {
            if (line != null) line.releaseOutbound();
            if (--wait > 0 || cities.status().behind() > 0) return;
            if (city < 0) {
                CoreView.Brief best = cities.seen().all().stream().filter(CoreView.Brief::alive).max(Comparator.comparingLong(CoreView.Brief::people)).orElseThrow();
                city = best.id();
                go(level, cities.where(city));
                here = true;
                wait = HERE;
                return;
            }
            if (here) {
                test.assertTrue(level.isPositionEntityTicking(player.blockPosition()), "nobody moves there");
                BlockPos at = cities.where(city);
                CoreView.City c = cities.seen().cities().get(city);
                if (c != null && c.alive() && !c.great()) cities.grow(at.getX(), at.getZ(), 3);
                if (day % 5 == 0) Clayfolk.LOG.info("Audit soak: day {}: {} people, {} districts, great {}, {} pieces, {} of them out", day, c == null ? 0 : c.people(), c == null ? 0 : c.districts(), c != null && c.great(),
                        cities.places().stream().filter(s -> s.city == city).mapToInt(Site::piecesUp).sum(), folk(level));
                if (day % 2 == 0) go(level, FAR);
                else {
                    // As when somebody really leaves: everyone who keeps something for them is told.
                    connection.disconnect(net.minecraft.network.chat.Component.literal("left"));
                    connection.handleDisconnection();
                    connection = null;
                    player = null;
                    line = null;
                }
                here = false;
                wait = AWAY;
                return;
            }
            if (day % 10 == 0 || day == 5) look(level, cities);
            if (day == DAYS) {
                long early = used.get(10), late = used.get(DAYS);
                Clayfolk.LOG.info("Audit soak: MB in use by day {}", used);
                test.assertTrue(late < early * 1.15 + 20, "memory grew from " + early + " to " + late + " MB");
                test.succeed();
                return;
            }
            day++;
            cities.skip(1);
            if (player == null) join(level);
            go(level, cities.where(city));
            here = true;
            wait = HERE;
        });
    }

    private static int folk(ServerLevel level) {
        int n = 0;
        for (var e : level.getAllEntities()) if (e instanceof dev.clayfolk.folk.SoldierMob) n++;
        return n;
    }

    /** What is left after everything that is not needed has been let go. */
    private void look(ServerLevel level, Cities cities) {
        for (int i = 0; i < 3; i++) {
            System.gc();
            LockSupport.parkNanos(200_000_000);
        }
        long now = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed() >> 20;
        used.put(day, now);
        Map<String, long[]> all = histogram();
        Clayfolk.LOG.info("Audit soak: day {}: {} MB in use, {} MB with the core and Java itself, {} chunks loaded, {} places, {} cities known, {} players held", day, now, whole(), level.getChunkSource().getLoadedChunksCount(),
                cities.places().size(), cities.seen().all().size(), all.getOrDefault("net.minecraft.server.level.ServerPlayer", new long[2])[0]);
        all.entrySet().stream().filter(e -> e.getKey().contains("clayfolk")).sorted((a, b) -> Long.compare(b.getValue()[1], a.getValue()[1])).limit(8)
                .forEach(e -> Clayfolk.LOG.info("Audit soak:   {} of {}, {} KB", e.getValue()[0], e.getKey(), e.getValue()[1] >> 10));
        if (day == 10) first = all;
        if (first == null || day <= 10) return;
        all.entrySet().stream().map(e -> Map.entry(e.getKey(), new long[] {e.getValue()[0] - first.getOrDefault(e.getKey(), new long[2])[0], e.getValue()[1] - first.getOrDefault(e.getKey(), new long[2])[1]}))
                .sorted((a, b) -> Long.compare(b.getValue()[1], a.getValue()[1])).limit(10)
                .forEach(e -> Clayfolk.LOG.info("Audit soak:   since day 10: {} more of {}, {} KB", e.getValue()[0], e.getKey(), e.getValue()[1] >> 10));
    }

    /** How many there are of each class, and their bytes. */
    private static Map<String, long[]> histogram() {
        Map<String, long[]> out = new HashMap<>();
        try {
            String text = (String) ManagementFactory.getPlatformMBeanServer().invoke(new ObjectName("com.sun.management:type=DiagnosticCommand"), "gcClassHistogram",
                    new Object[] {new String[0]}, new String[] {String[].class.getName()});
            for (String l : text.split("\n")) {
                String[] w = l.trim().split("\\s+");
                if (w.length >= 4 && w[0].endsWith(":")) out.put(w[3], new long[] {Long.parseLong(w[1]), Long.parseLong(w[2])});
            }
        } catch (Exception e) {
            Clayfolk.LOG.warn("No list of classes", e);
        }
        return out;
    }

    /** What the whole program has from the system, in MB, or -1. */
    private static long whole() {
        try {
            for (String l : Files.readAllLines(Path.of("/proc/self/status"))) if (l.startsWith("VmRSS")) return Long.parseLong(l.replaceAll("\\D", "")) >> 10;
        } catch (java.io.IOException e) {
            return -1;
        }
        return -1;
    }

    private void join(ServerLevel level) {
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.nameUUIDFromBytes("Ana".getBytes()), "Ana"), false);
        player = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
        Connection c = new Connection(PacketFlow.SERVERBOUND);
        connection = c;
        line = new EmbeddedChannel(c);
        level.getServer().getPlayerList().placeNewPlayer(c, player, cookie);
        player.setGameMode(GameType.CREATIVE);
        player.getAbilities().flying = true;
    }

    private void go(ServerLevel level, BlockPos at) {
        int y = level.getChunk(at).getHeight(Heightmap.Types.MOTION_BLOCKING, at.getX() & 15, at.getZ() & 15);
        player.teleportTo(level, at.getX() + 9.5, y + 8, at.getZ() + 9.5, Set.of(), 135, 30, true);
        level.getChunkSource().move(player);
    }
}

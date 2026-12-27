package dev.clayfolk.test;

import com.mojang.authlib.GameProfile;
import dev.clayfolk.Clayfolk;
import dev.clayfolk.city.Cities;
import dev.clayfolk.city.CoreView;
import dev.clayfolk.city.Pace;
import dev.clayfolk.city.Site;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.GameType;

/**
 * Measures tick times on a dedicated server, with stand-in players so that no
 * game client competes for the processor. Run with {@code ./gradlew bench}.
 * CLAYFOLK_WATCH=1 also names what slow ticks were doing.
 * Set CLAYFOLK_SEEDS to choose the world, and CLAYFOLK_BENCH to "arrive", "crowd" or "control".
 */
public final class BenchServer implements ModInitializer {
    private static final String WHAT = System.getProperty("clayfolk.bench");
    private static final int PEOPLE = 200;
    /** Milliseconds of our own time that make a tick worth explaining. */
    private static final double SLOW = 5;

    private final List<ServerPlayer> players = new ArrayList<>();
    private final List<EmbeddedChannel> lines = new ArrayList<>();
    private final List<Long> whole = new ArrayList<>();
    private final java.util.Map<String, Integer> seen = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.Map<String, Integer> parts = new java.util.concurrent.ConcurrentHashMap<>();
    private MinecraftServer server;
    private long tickBegan;

    @Override
    public void onInitialize() {
        if (WHAT == null) return;
        ServerTickEvents.START_SERVER_TICK.register(s -> tickBegan = System.nanoTime());
        ServerLifecycleEvents.SERVER_STARTED.register(s -> {
            if (!s.isDedicatedServer()) return;
            server = s;
            // Registered late, so that it runs after the mod's own handler.
            ServerTickEvents.END_SERVER_TICK.register(x -> {
                whole.add(System.nanoTime() - tickBegan);
                lines.forEach(EmbeddedChannel::releaseOutbound);
                explain();
            });
            Thread w = new Thread(this::watch, "bench-watch");
            w.setDaemon(true);
            if (System.getenv("CLAYFOLK_WATCH") != null) w.start(); // looking slows things down a little
            Thread t = new Thread(this::play, "bench");
            t.setDaemon(true);
            t.start();
        });
    }

    /** Looks at what the clay people are doing every millisecond or so. */
    private void watch() {
        while (true) {
            try {
                Thread.sleep(1);
            } catch (InterruptedException e) {
                return;
            }
            StackTraceElement[] all = server.getRunningThread().getStackTrace();
            // Every part of the tick, named by its outermost few steps.
            for (int i = 0; i < all.length; i++) {
                if (!all[i].getMethodName().equals("tickServer")) continue;
                StringBuilder part = new StringBuilder();
                for (int j = i - 1; j >= Math.max(0, i - 7); j--) part.append(" > ").append(all[j].getClassName().replaceAll(".*\\.", "")).append('.').append(all[j].getMethodName());
                parts.merge(part.toString(), 1, Integer::sum);
                break;
            }
            int top = -1;
            for (int i = 0; i < all.length; i++) if (all[i].getClassName().endsWith(".Cities") && all[i].getMethodName().equals("tick")) top = i;
            if (top < 0) continue;
            StringBuilder path = new StringBuilder();
            // Our own steps, then the call they were waiting for and a little of what it did.
            for (int i = top - 1; i >= 0; i--) {
                boolean ours = all[i].getClassName().startsWith("dev.clayfolk");
                String name = all[i].getClassName().replaceAll(".*\\.", "") + "." + all[i].getMethodName();
                path.append(ours ? " > " + name + ":" + all[i].getLineNumber() : " > [" + name + "]");
                if (ours) continue;
                for (int j = i - 1; j >= Math.max(0, i - 6); j--) path.append(" < ").append(all[j].getClassName().replaceAll(".*\\.", "")).append('.').append(all[j].getMethodName());
                break;
            }
            seen.merge(path.toString(), 1, Integer::sum);
        }
    }

    /** Names what a slow tick was doing. */
    private void explain() {
        double took = Clayfolk.cities().pace().last();
        if (took > SLOW && !seen.isEmpty()) {
            String top = seen.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(4).map(e -> e.getValue() + "x" + e.getKey()).toList().toString();
            Clayfolk.LOG.info("BENCH slow tick, {} ms: {}", String.format(java.util.Locale.ROOT, "%.1f", took), top);
        }
        seen.clear();
    }

    private void play() {
        try {
            run("time set 1000");
            run("gamerule advance_time false");
            if (WHAT.equals("control")) {
                control();
                Clayfolk.LOG.info("BENCH done");
                server.halt(false);
                return;
            }
            until(30, () -> !Clayfolk.cities().seen().all().isEmpty(), "the core answered");
            if (WHAT.equals("arrive")) arrive();
            else crowd();
            Clayfolk.LOG.info("BENCH done");
        } catch (Throwable t) {
            Clayfolk.LOG.error("BENCH failed", t);
        }
        server.halt(false);
    }

    /** One player finds a camp and watches a week of building at once. This is when spikes happen. */
    private void arrive() throws Exception {
        join("Ana");
        reset();
        on(() -> stand(players.getFirst(), Clayfolk.cities().nearestCity(0, 0)));
        until(60, () -> !Clayfolk.cities().places().isEmpty(), "a camp appeared");
        Thread.sleep(3000);
        report("arriving");
        run("clayfolk skip 7");
        Thread.sleep(25_000);
        report("arriving and a week of building");
    }

    /** One player at each of three cities of different factions, with 200 or more soldiers between them. */
    private void crowd() throws Exception {
        List<CoreView.Brief> picked = List.of();
        for (int days = 0; ; days += 20) {
            picked = on(() -> pick(Clayfolk.cities().seen().all()));
            if (picked.size() == 3 && picked.stream().mapToInt(CoreView.Brief::people).sum() >= PEOPLE * 1.15) break;
            if (days > 400) throw new AssertionError("never found enough people: " + picked);
            run("clayfolk skip 20");
            until(60, () -> Clayfolk.status().behind() < 20, "the core caught up");
            Thread.sleep(700);
        }
        for (String name : new String[] {"Ana", "Ben", "Cy"}) join(name);
        reset();
        for (int i = 0; i < 3; i++) {
            int city = picked.get(i).id(), n = i;
            BlockPos at = on(() -> Clayfolk.cities().where(city));
            Clayfolk.LOG.info("BENCH city {} at {},{}", city, at.getX(), at.getZ());
            on(() -> stand(players.get(n), at));
        }
        until(60, () -> Clayfolk.cities().places().size() >= 3, "three cities appeared");
        // Buildings catch up quickly at first: wait until they stop growing.
        for (int before = -1, now = 0, quiet = 0, i = 0; quiet < 3 && i < 40; i++, before = now) {
            Thread.sleep(1500);
            now = on(() -> Clayfolk.cities().places().stream().mapToInt(Site::piecesUp).sum());
            quiet = now - before < 60 ? quiet + 1 : 0;
        }
        report("three cities appearing");
        reset();
        Thread.sleep(45_000);
        report("three cities, settled");
        profile();
    }

    /** What the whole server spent its time on since the last reset, the mod included. */
    private void profile() {
        int all = parts.values().stream().mapToInt(Integer::intValue).sum();
        parts.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(14)
                .forEach(e -> Clayfolk.LOG.info("BENCH   {}%{}", Math.round(e.getValue() * 100.0 / all), e.getKey()));
    }

    /** The same places with the core missing, to see what Minecraft alone costs. CLAYFOLK_AT is "x,z x,z x,z". */
    private void control() throws Exception {
        String[] at = System.getProperty("clayfolk.bench.at").split(" ");
        for (int i = 0; i < at.length; i++) {
            join("Player" + i);
            int n = i;
            String[] xz = at[i].split(",");
            on(() -> stand(players.get(n), new BlockPos(Integer.parseInt(xz[0]), 0, Integer.parseInt(xz[1]))));
        }
        Thread.sleep(30_000);
        reset();
        Thread.sleep(45_000);
        report("no clay people");
        profile();
    }

    private static List<CoreView.Brief> pick(List<CoreView.Brief> all) {
        List<CoreView.Brief> out = new ArrayList<>();
        Set<Integer> factions = new HashSet<>();
        for (CoreView.Brief b : all.stream().filter(CoreView.Brief::alive).sorted(Comparator.comparingInt(CoreView.Brief::people).reversed()).toList()) {
            if (out.size() < 3 && factions.add(b.faction())) out.add(b);
        }
        return out;
    }

    private void report(String when) throws Exception {
        String text = on(() -> {
            Cities c = Clayfolk.cities();
            Pace p = c.pace();
            long[] all = whole.stream().mapToLong(Long::longValue).sorted().toArray();
            var near = c.seen().cities().values().stream().filter(x -> x.alive() && c.places().stream().anyMatch(s -> s.city == x.id())).toList();
            return String.format(java.util.Locale.ROOT, "%s: %d soldiers in %d cities of %d factions, %d pieces%n"
                            + "BENCH   whole server tick: mean %.2f, half under %.2f, 95%% under %.2f, 99%% under %.2f, slowest %.1f ms over %d ticks%n"
                            + "BENCH   of that, clay people: mean %.2f, 95%% under %.2f, 99%% under %.2f, slowest %.1f ms (mostly %s)",
                    when, near.stream().mapToInt(x -> x.soldiers().size()).sum(), near.size(), near.stream().map(CoreView.City::faction).distinct().count(),
                    c.places().stream().mapToInt(Site::piecesUp).sum(), Arrays.stream(all).average().orElse(0) / 1e6, at(all, 0.5), at(all, 0.95), at(all, 0.99), at(all, 1), all.length,
                    p.mean(), p.under(0.95), p.under(0.99), p.slowest(), p.blame());
        });
        for (String line : text.split(System.lineSeparator())) Clayfolk.LOG.info(line.startsWith("BENCH") ? line : "BENCH " + line);
    }

    private static double at(long[] sorted, double share) {
        return sorted.length == 0 ? 0 : sorted[Math.min(sorted.length - 1, (int) (sorted.length * share))] / 1e6;
    }

    private void reset() throws Exception {
        on(() -> {
            whole.clear();
            parts.clear();
            Clayfolk.cities().pace().clear();
            return null;
        });
    }

    private void join(String name) throws Exception {
        on(() -> {
            CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.nameUUIDFromBytes(name.getBytes()), name), false);
            ServerPlayer p = new ServerPlayer(server, server.overworld(), cookie.gameProfile(), cookie.clientInformation());
            Connection c = new Connection(PacketFlow.SERVERBOUND);
            lines.add(new EmbeddedChannel(c));
            server.getPlayerList().placeNewPlayer(c, p, cookie);
            p.setGameMode(GameType.CREATIVE);
            p.getAbilities().flying = true;
            players.add(p);
            return null;
        });
    }

    private Object stand(ServerPlayer p, BlockPos at) {
        int y = server.overworld().getChunk(at).getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, at.getX() & 15, at.getZ() & 15);
        p.teleportTo(server.overworld(), at.getX() + 9.5, y + 8, at.getZ() + 9.5, Set.of(), 135, 30, true);
        server.overworld().getChunkSource().move(p);
        return null;
    }

    private void run(String command) throws Exception {
        on(() -> {
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command);
            return null;
        });
    }

    private <T> T on(Supplier<T> f) throws Exception {
        return server.submit(f).get(60, TimeUnit.SECONDS);
    }

    private void until(int seconds, Supplier<Boolean> ready, String what) throws Exception {
        long limit = System.nanoTime() + seconds * 1_000_000_000L;
        while (!on(ready)) {
            if (System.nanoTime() > limit) throw new AssertionError("never happened: " + what + "\n" + on(() -> Clayfolk.cities().describe()));
            Thread.sleep(200);
        }
    }
}

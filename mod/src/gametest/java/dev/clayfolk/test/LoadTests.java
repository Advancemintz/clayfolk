package dev.clayfolk.test;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.city.Cities;
import dev.clayfolk.city.CoreView;
import dev.clayfolk.city.Site;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** How long server ticks take with several big cities in view. Only runs with -Dclayfolk.load=true, because it changes the whole world. */
public final class LoadTests {
    private static final boolean ON = Boolean.getBoolean("clayfolk.load");
    private static final int SAMPLE = 400;
    private static long began;
    private static List<Double> times = null;

    static {
        if (ON) {
            ServerTickEvents.START_SERVER_TICK.register(s -> began = System.nanoTime());
            ServerTickEvents.END_SERVER_TICK.register(s -> {
                if (times == null) {
                    java.util.concurrent.locks.LockSupport.parkNanos(4_000_000); // chunks need a moment to load
                    return;
                }
                long took = System.nanoTime() - began;
                times.add(took / 1e6);
                // Tests normally run flat out. Real servers rest between ticks.
                java.util.concurrent.locks.LockSupport.parkNanos(50_000_000 - took);
            });
        }
    }

    @GameTest(maxTicks = 12_000)
    public void threeCitiesAndTwoHundredPeople(GameTestHelper test) {
        if (!ON) {
            test.succeed();
            return;
        }
        ServerLevel level = test.getLevel();
        Cities cities = Clayfolk.cities();
        List<ServerPlayer> players = new ArrayList<>();
        for (int i = 0; i < 3; i++) players.add(test.makeMockServerPlayerInLevel());
        level.getServer().getPlayerList().setViewDistance(10);
        level.getServer().getPlayerList().setSimulationDistance(10);
        for (ServerPlayer p : players) {
            var i = p.clientInformation();
            p.updateOptions(new net.minecraft.server.level.ClientInformation(i.language(), 10, i.chatVisibility(), i.chatColors(), i.modelCustomisation(), i.mainHand(),
                    i.textFilteringEnabled(), i.allowsListing(), i.particleStatus()));
        }
        // Time passes until three factions have cities, then everything around the players loads and is built.
        test.startSequence()
                .thenExecute(() -> spread(level, cities, players, true))
                .thenIdle(300).thenExecute(LoadTests::begin).thenIdle(SAMPLE)
                .thenExecute(() -> report("three players, no cities near"))
                .thenExecute(() -> cities.skip(45))
                .thenWaitUntil(() -> test.assertTrue(cities.status().behind() == 0 && cities.largest(3).size() == 3, "the core is still busy"))
                .thenIdle(40)
                .thenExecute(() -> spread(level, cities, players, false))
                .thenWaitUntil(() -> test.assertTrue(cities.places().size() >= 3, "the cities are not in the world yet: " + cities.places().size() + " of " + cities.largest(3) + ", loaded "
                        + players.stream().map(p -> p.chunkPosition() + " " + level.players().contains(p) + " " + dev.clayfolk.city.Ground.loaded(level, p.getBlockX() + 40, p.getBlockZ())).toList()))
                .thenExecute(() -> cities.places().forEach(s -> cities.join(s.city, 45))) // so there are enough whatever this world did
                .thenIdle(4000)
                .thenExecute(() -> {
                    describe(cities);
                    begin();
                }).thenIdle(SAMPLE)
                .thenExecute(() -> {
                    report("three cities in view");
                    for (ServerPlayer p : players) cities.attempt(p, "kill");
                    begin();
                }).thenIdle(SAMPLE)
                .thenExecute(() -> {
                    double mean = report("three cities, each with a war party out");
                    describe(cities);
                    Clayfolk.LOG.info(String.format(java.util.Locale.ROOT, "Audit load: Clayfolk's own part: %.2f ms on average, %.1f ms at most (mostly %s)", cities.pace().mean(), cities.pace().slowest(), cities.pace().blame()));
                    int people = people(cities);
                    long factions = cities.seen().cities().values().stream().filter(CoreView.City::alive).map(CoreView.City::faction).distinct().count();
                    test.assertTrue(people >= 200, "only " + people + " people were in view");
                    test.assertTrue(factions >= 3, "only " + factions + " factions were in view");
                    test.assertTrue(mean < 25, "ticks took " + mean + " ms");
                }).thenSucceed();
    }

    private static void begin() {
        times = new ArrayList<>();
    }

    /** One player at the largest city of each of three factions, or all of them nowhere near one. */
    private static void spread(ServerLevel level, Cities cities, List<ServerPlayer> players, boolean away) {
        List<BlockPos> at = away ? List.of(new BlockPos(20_000, 0, 0), new BlockPos(20_500, 0, 0), new BlockPos(21_000, 0, 0)) : cities.largest(3);
        for (int i = 0; i < 3; i++) {
            BlockPos p = at.get(i);
            level.getChunk(p);
            players.get(i).teleportTo(level, p.getX() + 6.5, level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, p.getX() + 6, p.getZ()), p.getZ() + 0.5,
                    java.util.Set.of(), 0, 0, true);
            level.getChunkSource().move(players.get(i)); // a real player's own packets would do this
        }
    }

    private static int people(Cities cities) {
        return cities.seen().cities().values().stream().filter(CoreView.City::alive).mapToInt(CoreView.City::people).sum();
    }

    private static void describe(Cities cities) {
        Clayfolk.LOG.info("Audit load: in view: {}; {} pieces built", cities.seen().cities().values().stream().filter(CoreView.City::alive)
                .map(c -> c.people() + " people of faction " + c.faction()).collect(Collectors.joining(", ")), cities.places().stream().mapToInt(Site::piecesUp).sum());
    }

    private static double report(String what) {
        double[] t = times.stream().mapToDouble(d -> d).sorted().toArray();
        times = null;
        double mean = Arrays.stream(t).average().orElse(0);
        Clayfolk.LOG.info(String.format(java.util.Locale.ROOT, "Audit load: %s: mean %.2f ms, 95%% under %.2f, 99%% under %.2f, slowest %.1f (%d ticks, %d processors)",
                what, mean, t[t.length * 95 / 100], t[t.length * 99 / 100], t[t.length - 1], t.length, Runtime.getRuntime().availableProcessors()));
        return mean;
    }
}

package dev.clayfolk.test;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.city.Cities;
import dev.clayfolk.city.CoreView;
import dev.clayfolk.city.Ground;
import dev.clayfolk.city.Site;
import dev.clayfolk.city.WorldRules;
import dev.clayfolk.folk.SoldierMob;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/** What it costs when the people of a big city are real mobs, and whether their battles end. Only runs with -Dclayfolk.real=people or battles. */
public final class RealTests {
    private static final boolean ON = "people".equals(System.getProperty("clayfolk.real"));
    private static final String WHAT = System.getProperty("clayfolk.real");
    private static final int PEOPLE = 700, SAMPLE = 400;
    /** A tick has 50 ms. Some have to be left for everything else on a server. */
    private static final double MOST = 40;
    private static long began;
    private static List<Double> times;
    private static final List<SoldierMob> armies = new ArrayList<>();
    private static int want, fell;
    private static long started;
    private static BlockPos field;
    /** They change sides after every battle, so that the land favours neither. */
    private static boolean swapped;

    static {
        if (WHAT != null) {
            ServerTickEvents.START_SERVER_TICK.register(s -> began = System.nanoTime());
            ServerTickEvents.END_SERVER_TICK.register(s -> {
                if (field != null) refill(s.overworld());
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

    @GameTest(maxTicks = 60_000)
    public void sixHundredRealPeople(GameTestHelper test) {
        if (!ON) {
            test.succeed();
            return;
        }
        ServerLevel level = test.getLevel();
        Cities cities = Clayfolk.cities();
        ServerPlayer player = player(test);
        int[] city = {-1};
        var q = test.startSequence()
                .thenExecute(() -> cities.skip(45))
                .thenWaitUntil(() -> test.assertTrue(cities.status().behind() == 0 && !cities.largest(1).isEmpty(), "the core is still busy"))
                .thenIdle(40)
                .thenExecute(() -> go(level, player, cities.largest(1).getFirst()))
                .thenWaitUntil(() -> test.assertTrue(near(cities, player) != null, "the city is not in the world yet"))
                .thenExecute(() -> {
                    city[0] = near(cities, player).city;
                    cities.join(city[0], PEOPLE);
                })
                .thenIdle(3000)
                .thenExecute(RealTests::begin).thenIdle(SAMPLE)
                .thenExecute(() -> report(people(cities, city[0]) + " people as pictures"))
                .thenExecute(() -> {
                    dev.clayfolk.city.Bodies.crowd = PEOPLE;
                    level.getGameRules().set(WorldRules.REAL, true, level.getServer());
                })
                .thenIdle(1200)
                .thenExecute(() -> {
                    state(cities, level, city[0]);
                    begin();
                }).thenIdle(SAMPLE)
                .thenExecute(() -> {
                    double worst = report(cities.bodies().count() + " real people out and about");
                    state(cities, level, city[0]);
                    test.assertTrue(cities.bodies().count() >= 600, "only " + cities.bodies().count() + " were out");
                    test.assertTrue(worst < MOST, "99% of ticks took up to " + worst + " ms");
                });
        for (int n : new int[] {300, 600}) {
            q = q.thenExecute(() -> muster(level, open(level, cities, city[0]), n, true)).thenIdle(100).thenExecute(RealTests::begin).thenIdle(SAMPLE)
                    .thenExecute(() -> {
                        double worst = report("the same city, and " + armies.size() + " more in a battle, " + fell + " fell");
                        if (n == 300) test.assertTrue(worst < MOST, "99% of ticks took up to " + worst + " ms");
                    });
        }
        long[] who = {0};
        q.thenExecute(() -> {
            field = null;
            armies.forEach(SoldierMob::discard);
            armies.clear();
            dev.clayfolk.city.Bodies.crowd = 0;
        }).thenIdle(40).thenExecute(() -> {
            SoldierMob m = cities.bodies().of(city[0]).stream().filter(x -> x.isAlive() && known(cities, city[0], x.person())).findFirst().orElseThrow();
            who[0] = m.person();
            m.kill(level);
        }).thenIdle(60).thenExecute(() -> {
            test.assertFalse(known(cities, city[0], who[0]), "whoever was killed still lives in the city");
            test.assertTrue(cities.bodies().of(city[0], who[0]) == null, "whoever was killed has a body again");
            level.getGameRules().set(WorldRules.REAL, false, level.getServer());
        }).thenIdle(5).thenExecute(() -> test.assertTrue(cities.bodies().count() == 0, "bodies stayed behind")).thenSucceed();
    }

    /** Far from any city, on flat land, over hills and through a wood. Neither side may be better off, and it has to end. */
    @GameTest(maxTicks = 60_000)
    public void battlesEnd(GameTestHelper test) {
        if (!"battles".equals(WHAT)) {
            test.succeed();
            return;
        }
        ServerLevel level = test.getLevel();
        ServerPlayer player = player(test);
        BlockPos at = new BlockPos(30_000, 0, 30_000);
        int[] won = new int[3];
        var q = test.startSequence().thenExecute(() -> go(level, player, at)).thenIdle(100)
                .thenWaitUntil(() -> test.assertTrue(level.isPositionEntityTicking(at.offset(0, 0, 64)) && level.isPositionEntityTicking(at.offset(0, 0, -64)), "not loaded"))
                .thenExecute(() -> {
                    hill(level, at.offset(0, 0, 40));
                    trees(level, at.offset(0, 0, -40));
                });
        for (String where : List.of("open", "hill", "trees")) {
            for (int n : new int[] {60, 60, 60, 60, 60, 60, 60, 60, 60, 60, 60, 60, 300, 300}) {
                q = q.thenExecute(() -> muster(level, at.offset(0, 0, where.equals("hill") ? 40 : where.equals("trees") ? -40 : 0), n, false))
                        .thenWaitUntil(() -> test.assertTrue(side(1) == 0 || side(2) == 0 || level.getGameTime() - started > 1200, "still fighting"))
                        .thenExecute(() -> {
                            long took = level.getGameTime() - started;
                            won[side(1) == side(2) ? 0 : side(1) > side(2) ? 1 : 2]++;
                            Clayfolk.LOG.info("Audit real: {} against {}, {}: {} and {} left after {} ticks", n / 2, n / 2, where, side(1), side(2), took);
                            for (SoldierMob m : armies) if (took > 1200 && m.isAlive()) Clayfolk.LOG.info("Audit real: left over: {} {} at {}", m.role, m.isFighting(), m.position());
                            test.assertTrue(took <= 1200, "a battle did not end");
                        });
            }
        }
        q.thenExecute(() -> {
            Clayfolk.LOG.info("Audit real: won by the first army {}, by the second {}", won[1], won[2]);
            armies.forEach(SoldierMob::discard);
        }).thenSucceed();
    }

    /** One who sees ten chunks far. */
    private static ServerPlayer player(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        ServerPlayer player = test.makeMockServerPlayerInLevel();
        level.getServer().getPlayerList().setViewDistance(10);
        level.getServer().getPlayerList().setSimulationDistance(10);
        var i = player.clientInformation();
        player.updateOptions(new net.minecraft.server.level.ClientInformation(i.language(), 10, i.chatVisibility(), i.chatColors(), i.modelCustomisation(), i.mainHand(),
                i.textFilteringEnabled(), i.allowsListing(), i.particleStatus()));
        return player;
    }

    // ---- The city ----

    private static boolean known(Cities cities, int city, long person) {
        return cities.seen().cities().get(city).soldiers().stream().anyMatch(s -> s.key() == person);
    }

    private static Site near(Cities cities, ServerPlayer p) {
        return cities.places().stream().filter(s -> !s.ruin && s.center.closerThan(p.blockPosition(), 48)).findFirst().orElse(null);
    }

    private static int people(Cities cities, int city) {
        CoreView.City c = cities.seen().cities().get(city);
        return c == null ? 0 : c.people();
    }

    /** How far everyone is from where their work wants them, and how many are held up. */
    private static void state(Cities cities, ServerLevel level, int city) {
        Site s = cities.places().stream().filter(x -> x.city == city).findFirst().orElseThrow();
        CoreView.City c = cities.seen().cities().get(city);
        var scene = cities.scene(s, c);
        List<Double> off = new ArrayList<>();
        int held = 0, buried = 0, walking = 0;
        for (var it : dev.clayfolk.city.Bodies.people(c.soldiers(), cities.clock())) {
            SoldierMob m = cities.bodies().of(city, it.key());
            if (m == null) continue;
            var p = scene.pose(it, cities.clock());
            off.add(Math.hypot(p.x() - m.getX(), p.z() - m.getZ()));
            if (m.feet().stuck() > 20) held++;
            if (Math.hypot(m.getX() - m.xo, m.getZ() - m.zo) > 0.01) walking++;
            if (level.getBlockState(BlockPos.containing(m.getX(), m.getY() + 0.24, m.getZ())).isSolidRender()) buried++;
        }
        double[] d = off.stream().mapToDouble(x -> x).sorted().toArray();
        if (d.length == 0) return;
        Clayfolk.LOG.info(String.format(Locale.ROOT, "Audit real: %d bodies, %d walking: from where they mean to be: half within %.2f, 90%% %.2f, 99%% %.2f, furthest %.2f; %d held up, %d inside a block",
                d.length, walking, d[d.length / 2], d[d.length * 9 / 10], d[d.length * 99 / 100], d[d.length - 1], held, buried));
    }

    private static void go(ServerLevel level, ServerPlayer p, BlockPos at) {
        level.getChunk(at);
        p.teleportTo(level, at.getX() + 6.5, level.getHeight(Heightmap.Types.MOTION_BLOCKING, at.getX() + 6, at.getZ()), at.getZ() + 0.5, java.util.Set.of(), 0, 0, true);
        level.getChunkSource().move(p); // a real player's own packets would do this
    }

    // ---- Battles ----

    private static long side(int army) {
        return armies.stream().filter(m -> m.isAlive() && m.city == -1 - army).count();
    }

    private static void muster(ServerLevel level, BlockPos at, int n, boolean more) {
        armies.forEach(SoldierMob::discard);
        armies.clear();
        fell = 0;
        swapped = !swapped;
        want = n;
        started = level.getGameTime();
        for (int i = 0; i < n; i++) join(level, at, i);
        field = more ? at : null;
    }

    private static void join(ServerLevel level, BlockPos at, int i) {
        var r = level.getRandom();
        int army = 1 + i % 2;
        double x = at.getX() + (army == 1 ^ swapped ? -7 : 7) + r.nextDouble() * 5 - 2.5, z = at.getZ() + r.nextDouble() * 16 - 8;
        int top = Ground.top(level, (int) Math.floor(x), (int) Math.floor(z));
        SoldierMob m = SoldierMob.send(level, new Vec3(x, top, z), i / 2 % 3 == 0 ? SoldierMob.Role.ARCHER : SoldierMob.Role.WARRIOR, 0, -1 - army, false); // the same faction, as some have better weapons
        if (m == null) return;
        m.enlist(army);
        armies.add(m);
    }

    private static void refill(ServerLevel level) {
        int before = armies.size();
        armies.removeIf(m -> !m.isAlive());
        fell += before - armies.size();
        for (int i = 0; armies.size() < want && i < 20; i++) join(level, field, side(1) <= side(2) ? 0 + 2 * i : 1 + 2 * i);
    }

    private static BlockPos open(ServerLevel level, Cities cities, int city) {
        BlockPos c = cities.places().stream().filter(x -> x.city == city).findFirst().orElseThrow().center;
        return search(level, c, p -> -rough(level, p) * 4 - logs(level, p));
    }

    /** Tests happen on flat land, so the hills have to be put there. Some steps are too high for them. */
    private static BlockPos hill(ServerLevel level, BlockPos at) {
        for (int x = -14; x <= 14; x++) {
            for (int z = -14; z <= 14; z++) {
                BlockPos p = new BlockPos(at.getX() + x, 0, at.getZ() + z);
                int high = (int) Math.round(3 + 2.2 * Math.sin(x * 0.55) + 2 * Math.cos(z * 0.6 + x * 0.2)) + (x * 7 + z * 13 & 15) / 14;
                int y = flat(level, at);
                for (int i = 0; i < high; i++) level.setBlockAndUpdate(p.atY(y + i), Blocks.DIRT.defaultBlockState());
            }
        }
        return at;
    }

    /** A thick wood: a trunk in every third or fourth place, bushes between them, and a wall to get around. */
    private static BlockPos trees(ServerLevel level, BlockPos at) {
        int y = flat(level, at);
        for (int x = -14; x <= 14; x++) {
            for (int z = -14; z <= 14; z++) {
                BlockPos p = new BlockPos(at.getX() + x, y, at.getZ() + z);
                int kind = Math.floorMod(x * 31 + z * 17 + x * z * 5, 11);
                boolean wall = x == 0 && Math.abs(z) < 6;
                for (int i = 0; i < 5; i++) {
                    if (kind < 3 || wall && i < 3) level.setBlockAndUpdate(p.above(i), Blocks.OAK_LOG.defaultBlockState());
                    else if (i == 4 || i == 0 && kind == 5) level.setBlockAndUpdate(p.above(i), Blocks.OAK_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true));
                }
            }
        }
        return at;
    }

    private static int flats = Integer.MIN_VALUE;

    /** The height of the land before anything was put on it. */
    private static int flat(ServerLevel level, BlockPos at) {
        if (flats == Integer.MIN_VALUE) flats = Ground.top(level, at.getX() + 30, at.getZ() + 30);
        return flats;
    }

    private static BlockPos search(ServerLevel level, BlockPos around, java.util.function.ToIntFunction<BlockPos> score) {
        BlockPos best = around;
        int most = Integer.MIN_VALUE;
        for (int x = -96; x <= 96; x += 8) {
            for (int z = -96; z <= 96; z += 8) {
                BlockPos p = around.offset(x, 0, z);
                if (!Ground.loaded(level, p.getX(), p.getZ()) || wet(level, p)) continue;
                int n = score.applyAsInt(p);
                if (n <= most) continue;
                most = n;
                best = p;
            }
        }
        Clayfolk.LOG.info("Audit real: a field at {}, {} up and down, {} trunks", best, rough(level, best), logs(level, best));
        return best;
    }

    private static boolean wet(ServerLevel level, BlockPos p) {
        for (int x = -8; x <= 8; x += 2) {
            for (int z = -8; z <= 8; z += 2) {
                int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, p.getX() + x, p.getZ() + z);
                if (!level.getFluidState(new BlockPos(p.getX() + x, y - 1, p.getZ() + z)).isEmpty()) return true;
            }
        }
        return false;
    }

    /** How much the ground goes up and down there. */
    private static int rough(ServerLevel level, BlockPos p) {
        int n = 0;
        for (int x = -8; x < 8; x++) {
            for (int z = -8; z <= 8; z++) {
                n += Math.abs(Ground.top(level, p.getX() + x, p.getZ() + z) - Ground.top(level, p.getX() + x + 1, p.getZ() + z));
            }
        }
        return n;
    }

    private static int logs(ServerLevel level, BlockPos p) {
        int n = 0;
        for (int x = -8; x <= 8; x++) {
            for (int z = -8; z <= 8; z++) {
                int y = Ground.top(level, p.getX() + x, p.getZ() + z);
                for (int d = -1; d <= 1; d++) if (level.getBlockState(new BlockPos(p.getX() + x, y + d, p.getZ() + z)).is(BlockTags.LOGS)) {
                    n++;
                    break;
                }
            }
        }
        return n;
    }

    // ---- Time ----

    private static void begin() {
        times = new ArrayList<>();
    }

    /** What 99% of ticks stayed under. */
    private static double report(String what) {
        double[] t = times.stream().mapToDouble(d -> d).sorted().toArray();
        times = null;
        Clayfolk.LOG.info(String.format(Locale.ROOT, "Audit real: %s: mean %.2f ms, 95%% under %.2f, 99%% under %.2f, slowest %.1f (%d ticks, %d processors)",
                what, Arrays.stream(t).average().orElse(0), t[t.length * 95 / 100], t[t.length * 99 / 100], t[t.length - 1], t.length, Runtime.getRuntime().availableProcessors()));
        return t[t.length * 99 / 100];
    }
}

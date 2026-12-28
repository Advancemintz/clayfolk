package dev.clayfolk.test;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.city.Cities;
import dev.clayfolk.city.Site;
import dev.clayfolk.city.Soldier;
import dev.clayfolk.folk.SoldierMob;
import dev.clayfolk.mini.MiniBlockEntity;
import dev.clayfolk.net.Packets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * A dedicated server and two real clients at the same camp. Checks that both
 * players see the same people and the same tiny buildings as the server has.
 * Run with {@code ./gradlew duoTest}.
 */
public final class DuoServer implements ModInitializer {
    static final boolean ON = Boolean.getBoolean("clayfolk.duo");
    private static final String[] NAMES = {"Ana", "Ben"};

    private final Map<Integer, CompletableFuture<List<String>>> asked = new ConcurrentHashMap<>();
    private final List<String> problems = new ArrayList<>();
    private MinecraftServer server;
    private int nextAsk, checks;

    @Override
    public void onInitialize() {
        if (!ON) return;
        DuoLook.register();
        ServerPlayNetworking.registerGlobalReceiver(DuoLook.Answer.TYPE, (p, c) -> asked.remove(p.id()).complete(p.lines()));
        ServerLifecycleEvents.SERVER_STARTED.register(s -> {
            if (!s.isDedicatedServer()) return;
            server = s;
            Thread t = new Thread(this::play, "duo-test");
            t.setDaemon(true);
            t.start();
        });
    }

    private void play() {
        try {
            script();
        } catch (Throwable t) {
            problems.add("stopped early: " + t);
            Clayfolk.LOG.error("DUO stopped early", t);
        }
        for (String p : problems) Clayfolk.LOG.error("DUO problem: {}", p);
        Clayfolk.LOG.info("DUO {}: {} checks, {} problems", problems.isEmpty() ? "PASSED" : "FAILED", checks, problems.size());
        server.halt(false);
    }

    private void script() throws Exception {
        until(180, () -> on(() -> server.getPlayerList().getPlayers().size() == 2), "both players joined");
        run("time set 1000");
        run("gamerule spawn_mobs false");
        run("gamemode creative @a");
        run("execute as Ana at Ana run clayfolk goto");
        run("execute as Ben at Ana run tp Ben ~ ~ ~");
        until(60, () -> cities(c -> !c.places().isEmpty()), "a camp appeared");
        Site site = cities(c -> c.places().getFirst());
        BlockPos c = site.center;
        stand("Ana", c, 9, 9);
        stand("Ben", c, -9, -9);
        run("clayfolk skip 1");
        until(30, () -> shown("Ana") >= 3 && shown("Ben") >= 3, "both saw soldiers");
        for (int i = 0; i < 5; i++) {
            moving("camp at work " + i, c);
            Thread.sleep(700);
        }
        still("young camp", c);

        // Small jumps in time, which may change nobody's orders.
        for (int i = 0; i < 8; i++) {
            run("time add 40");
            Thread.sleep(550);
            clocks("after small jump " + i);
        }

        run("clayfolk skip 6");
        for (int i = 0; i < 8; i++) {
            moving("village going up " + i, c);
            Thread.sleep(600);
        }
        run("time set 1000"); // so that nobody is asleep
        Thread.sleep(3000);
        still("village", c);
        clocks("village");
        pictures("village");

        strike(site);
        carve(site);

        // Ben walks away and comes back.
        run("tp Ben " + (c.getX() + 1500) + " 200 " + c.getZ());
        until(20, () -> ask("Ben", "clock", c, 0).stream().noneMatch(l -> l.startsWith(site.city + " ")), "Ben forgot a camp far away");
        Thread.sleep(1500);
        stand("Ben", c, -9, -9);
        settled("after Ben came back from far away", c);

        run("execute in minecraft:the_nether run tp Ben 0 200 0");
        Thread.sleep(2500);
        check(ask("Ben", "clock", c, 0).isEmpty(), "Ben still has cities in the Nether, so one that falls meanwhile would stay for good: " + ask("Ben", "clock", c, 0));
        run("execute in minecraft:overworld run tp Ben " + (c.getX() - 9) + " " + (c.getY() + 6) + " " + (c.getZ() - 9));
        stand("Ben", c, -9, -9);
        settled("after Ben came back from the Nether", c);

        on(() -> {
            player("Ben").connection.disconnect(net.minecraft.network.chat.Component.literal("back soon"));
            return null;
        });
        until(20, () -> on(() -> player("Ben") == null), "Ben left");
        until(60, () -> on(() -> player("Ben") != null), "Ben came back");
        Thread.sleep(1500);
        stand("Ben", c, -9, -9);
        settled("after Ben logged back in", c);

        // Real soldiers, for both to see.
        peace(site);
        run("gamemode survival @a");
        run("effect give @a resistance infinite 4 true");
        run("effect give @a instant_health 1 4 true");
        check(cities(x -> x.attempt(player("Ana"), "kill")), "no war party came for Ana");
        Thread.sleep(700);
        still("war party", c);
        run("gamemode creative @a");

        // A question the core cannot understand is a real way for it to fail.
        long before = on(() -> server.overworld().getGameTime());
        cities(x -> {
            x.deed(player("Ana"), site.city, "nonsense", 1);
            return null;
        });
        Thread.sleep(1500);
        check(cities(Cities::describe).startsWith("Clayfolk cities are paused: "), "/clayfolk does not say cities are paused: " + cities(Cities::describe));
        check(shown("Ana") == 0 && shown("Ben") == 0, "paused cities still show " + shown("Ana") + " and " + shown("Ben") + " soldiers");
        check(on(() -> server.overworld().getGameTime()) > before + 10, "the game stopped with the core");
    }

    // ---- What is compared ----

    /** While things change, both players must have seen exactly the same up to the same packet. */
    private void moving(String when, BlockPos c) throws Exception {
        List<CompletableFuture<List<String>>> both = on(() -> List.of(send("Ana", "look", c, Clayfolk.cities().clock()), send("Ben", "look", c, Clayfolk.cities().clock())));
        same(when, "Ana", get(both.get(0)), "Ben", get(both.get(1)));
    }

    /** With the game frozen, both must match the server too. What changed in the very last tick may not have been sent, so a difference has to last. */
    private void still(String when, BlockPos c) throws Exception {
        for (int i = 0; i < 2; i++) {
            if (look(when, c, false)) return;
            Thread.sleep(1500);
        }
        look(when, c, true);
    }

    private boolean look(String when, BlockPos c, boolean last) throws Exception {
        run("tick freeze");
        Thread.sleep(700);
        List<String> truth = on(() -> {
            Cities cities = Clayfolk.cities();
            return DuoLook.around(server.overworld(), cities.shared().stream().map(Packets::read).toList(), c, cities.clock());
        });
        Clayfolk.LOG.info("DUO {}: {} soldiers, {} blocks, {} real soldiers", when, count(truth, "soldier"), count(truth, "block"), count(truth, "real"));
        long clock = cities(Cities::clock);
        List<List<String>> seen = new ArrayList<>();
        for (String name : NAMES) seen.add(ask(name, "look", c, clock));
        run("tick unfreeze");
        boolean fine = seen.stream().allMatch(truth::equals);
        if (!fine && !last) {
            Clayfolk.LOG.info("DUO not the same yet {}", when);
            return false;
        }
        check(count(truth, "soldier") > 0 && count(truth, "block") > 0, "nothing to compare: " + when);
        for (int i = 0; i < NAMES.length; i++) same(when, "the server", truth, NAMES[i], seen.get(i));
        return true;
    }

    private void settled(String when, BlockPos c) throws Exception {
        until(30, () -> shown("Ben") > 0, "Ben saw soldiers " + when);
        Thread.sleep(1500);
        still(when, c);
        clocks(when);
    }

    private void clocks(String when) throws Exception {
        for (String name : NAMES) {
            long now = cities(Cities::clock);
            for (String l : ask(name, "clock", BlockPos.ZERO, 0)) {
                long off = Long.parseLong(l.split(" ")[1]) - now;
                check(Math.abs(off) <= 10, name + "'s clock is " + off + " ticks out for city " + l.split(" ")[0] + " " + when);
            }
        }
    }

    private void pictures(String when) throws Exception {
        for (String name : NAMES) {
            List<String> wrong = ask(name, "pictures", BlockPos.ZERO, 0);
            check(wrong.isEmpty(), name + " " + when + ": " + wrong.size() + " wrong, such as " + wrong.stream().findFirst().orElse(""));
        }
    }

    /** Some villages take against them and hunt them, and some are being raided. Nobody hunts a spectator, so step back until all have gone home. */
    private void peace(Site site) throws Exception {
        run("gamemode spectator @a");
        until(150, () -> on(() -> server.overworld().getEntitiesOfClass(SoldierMob.class, new net.minecraft.world.phys.AABB(site.center).inflate(64),
                m -> m.isAlive() && (m.role == SoldierMob.Role.WARRIOR || m.role == SoldierMob.Role.ARCHER)).isEmpty()), "the fighters went home");
        run("gamemode creative @a");
    }

    private void strike(Site site) throws Exception {
        peace(site);
        for (int tries = 0; tries < 100; tries++) {
            Soldier it = cities(c -> c.seen().cities().get(site.city).soldiers().stream().filter(s -> s.job() == Soldier.REST || s.job() == Soldier.RENEW).findFirst().orElse(null));
            if (it == null) {
                Thread.sleep(500);
                continue;
            }
            run("tp Ana " + (site.center.getX() + 0.5) + " " + (site.center.getY() + 1) + " " + (site.center.getZ() + 0.5));
            Thread.sleep(300);
            if (ask("Ana", "hit", new BlockPos(site.city, 0, 0), it.key()).getFirst().equals("false")) continue;
            Thread.sleep(1200);
            check(cities(c -> c.seen().cities().get(site.city).soldiers().stream().noneMatch(s -> s.key() == it.key())), "the soldier Ana hit is still alive");
            stand("Ana", site.center, 9, 9);
            still("after Ana struck a soldier", site.center);
            pictures("after Ana struck a soldier");
            return;
        }
        check(false, "Ana never reached a soldier");
    }

    /** One player takes a whole block of pieces, the other a single piece. */
    private void carve(Site site) throws Exception {
        List<BlockPos> minis = on(() -> {
            List<BlockPos> out = new ArrayList<>();
            for (BlockPos p : BlockPos.betweenClosed(site.center.offset(-20, 0, -20), site.center.offset(20, 8, 20))) {
                if (server.overworld().getBlockEntity(p) instanceof MiniBlockEntity m && m.grid().count() > 8 && server.overworld().getBlockState(p.above()).isAir()) out.add(p.immutable());
            }
            return out;
        });
        BlockPos whole = minis.getFirst(), one = minis.getLast();
        for (BlockPos p : List.of(whole, one)) {
            String who = p == whole ? "Ben" : "Ana";
            int had = pieces(p);
            run("item replace entity Ana weapon.mainhand with clayfolk:chisel");
            run("tp " + who + " " + (p.getX() + 0.5) + " " + (p.getY() + 1.6) + " " + (p.getZ() + 0.5));
            until(10, () -> ask(who, "near", p, 0).equals(List.of("true")), who + " got to the pieces");
            // A hit is refused until the server has heard back that they arrived.
            Thread.sleep(300);
            ask(who, "aim", p, 0);
            Thread.sleep(150);
            ask(who, "break", p, 0);
            // Builders may put it back, so look all the time and not just at the end.
            int want = p == whole ? 0 : had - 1, left = had;
            for (long limit = System.nanoTime() + 3_000_000_000L; left != want && System.nanoTime() < limit; Thread.sleep(10)) left = pieces(p);
            var there = on(() -> server.overworld().getBlockState(p));
            check(left == want, who + " left " + left + " of " + had + " pieces of " + there + " at " + p);
        }
        stand("Ana", site.center, 9, 9);
        stand("Ben", site.center, -9, -9);
        still("after both broke something", site.center);
    }

    private int pieces(BlockPos p) throws Exception {
        return on(() -> server.overworld().getBlockEntity(p) instanceof MiniBlockEntity m ? m.grid().count() : 0);
    }

    private void same(String when, String a, List<String> one, String b, List<String> two) {
        List<String> onlyA = new ArrayList<>(one), onlyB = new ArrayList<>(two);
        two.forEach(onlyA::remove);
        one.forEach(onlyB::remove);
        check(onlyA.isEmpty() && onlyB.isEmpty(), when + ": " + a + " and " + b + " differ. Only " + a + " (" + onlyA.size() + "): " + first(onlyA) + ". Only " + b + " (" + onlyB.size() + "): " + first(onlyB));
    }

    private static List<String> first(List<String> l) {
        return l.subList(0, Math.min(3, l.size()));
    }

    private static long count(List<String> lines, String kind) {
        return lines.stream().filter(l -> l.startsWith(kind + " ")).count();
    }

    // ---- Helpers ----

    private void check(boolean ok, String problem) {
        checks++;
        if (!ok) problems.add(problem);
    }

    private void stand(String who, BlockPos c, int dx, int dz) throws Exception {
        run("gamemode spectator " + who); // floating, and nobody hides
        run("tp " + who + " " + (c.getX() + dx) + " " + (c.getY() + 6) + " " + (c.getZ() + dz) + " facing " + c.getX() + " " + c.getY() + " " + c.getZ());
        Thread.sleep(300);
        run("gamemode creative " + who);
    }

    private int shown(String name) throws Exception {
        return Integer.parseInt(ask(name, "shown", BlockPos.ZERO, 0).getFirst());
    }

    private List<String> ask(String name, String what, BlockPos at, long number) throws Exception {
        return get(on(() -> send(name, what, at, number)));
    }

    private static List<String> get(CompletableFuture<List<String>> f) throws Exception {
        return f.get(30, TimeUnit.SECONDS);
    }

    private CompletableFuture<List<String>> send(String name, String what, BlockPos at, long number) {
        int id = nextAsk++;
        CompletableFuture<List<String>> f = new CompletableFuture<>();
        asked.put(id, f);
        ServerPlayNetworking.send(player(name), new DuoLook.Ask(id, what, at, number));
        return f;
    }

    private ServerPlayer player(String name) {
        return server.getPlayerList().getPlayerByName(name);
    }

    private void run(String command) throws Exception {
        on(() -> {
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command);
            return null;
        });
    }

    private <T> T cities(java.util.function.Function<Cities, T> f) throws Exception {
        return on(() -> f.apply(Clayfolk.cities()));
    }

    private <T> T on(Supplier<T> f) throws Exception {
        return server.submit(f).get(60, TimeUnit.SECONDS);
    }

    private interface Ready { boolean now() throws Exception; }

    private void until(int seconds, Ready ready, String what) throws Exception {
        long limit = System.nanoTime() + seconds * 1_000_000_000L;
        while (!ready.now()) {
            if (System.nanoTime() > limit) throw new AssertionError("never happened: " + what + "\n" + cities(Cities::describe));
            Thread.sleep(200);
        }
    }
}

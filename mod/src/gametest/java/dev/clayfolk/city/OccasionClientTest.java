package dev.clayfolk.city;

import com.google.gson.JsonParser;
import dev.clayfolk.Clayfolk;
import dev.clayfolk.client.ClientFolk;
import dev.clayfolk.test.Play;
import java.util.function.Function;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;

/** An evening of dancing in a new district's town, and the day after a lost raid. */
public final class OccasionClientTest implements FabricClientGameTest {
    private ClientGameTestContext game;
    private TestSingleplayerContext world;

    @Override
    public void runTest(ClientGameTestContext context) {
        if (!Play.wanted(getClass())) return;
        game = context;
        try (TestSingleplayerContext w = game.worldBuilder().create()) {
            world = w;
            game.getInput().resizeWindow(1280, 720);
            run("gamerule send_command_feedback false");
            run("gamerule spawn_mobs false");
            run("gamemode spectator @a");
            run("time set 1000");
            Play.awaitCamps(game, world.getServer());
            run("execute as @p run clayfolk goto");
            for (int i = 0; i < 120 && cities(x -> x.places().isEmpty()); i++) game.waitTicks(5);
            Site site = cities(x -> x.places().getFirst());
            BlockPos c = site.center;
            tp(c.getX() + 0.5, c.getY() + 12, c.getZ() + 12, 180, 50);
            run("execute at @p run clayfolk grow 1");
            for (int i = 0; i < 30 && !cities(x -> site.piecesUp() >= x.seen().cities().get(site.city).shown()); i++) game.waitTicks(100);
            game.runOnClient(mc -> ClientFolk.crowd = 120);

            news(site, "{kind:district,city:" + site.city + ",districts:1,great:false}");
            hour(site, 12_000);
            look(c);
            check(torches() >= 4, torches() + " torches at the feast");
            picture("feast");
            near(c);
            picture("feast-near");
            check(doing(Scene.Act.DANCE) > 5 && doing(Scene.Act.CHEER) > 0, doing(Scene.Act.DANCE) + " dance and " + doing(Scene.Act.CHEER) + " cheer");
<<<<<<< HEAD
            check(found("feast"), "nobody took note of the feast");
=======
            game.waitTicks(60);
            check(heard(dev.clayfolk.client.Murmur.Kind.DANCE) > 0, "nobody sings");
>>>>>>> origin/claude/sounds
            hour(site, 14_000);
            near(c);
            check(doing(Scene.Act.DANCE) > 5 && torches() >= 4, doing(Scene.Act.DANCE) + " dance after dark, by " + torches() + " torches");
            picture("feast-late");
            hour(site, 20_000);
            look(c);
            check(torches() == 0 && doing(Scene.Act.DANCE) == 0, "the feast goes on");

            // Raiders took pieces out of the houses around the fire, and the news of it comes as it does from the core.
            cities(x -> {
                site.buildings.stream().filter(b -> b.finished() && !b.art() && !TreeHome.is(b.plan)).sorted(java.util.Comparator.comparingDouble(b -> b.corner.distSqr(c))).limit(4).forEach(b -> {
                    for (int k = 1; k <= 60 && k < b.done; k++) Repair.strike(x.level(), b, b.done - k, false);
                });
                return 0;
            });
            news(site, "{kind:raid,city:" + site.city + ",from:null,won:true,yielded:false}");
            hour(site, 4000);
            look(c);
            picture("mourning");
            near(c);
            picture("mourning-near");
            int rubble = cities(x -> site.occasions.stream().filter(o -> !o.feast()).mapToInt(o -> o.rubble().size()).sum());
            Clayfolk.LOG.info("Audit quiet day: rubble at {} houses, {} mourn, {} sweep", rubble, doing(Scene.Act.MOURN), doing(Scene.Act.SWEEP));
            check(doing(Scene.Act.MOURN) > 5 && doing(Scene.Act.TALK) == 0, doing(Scene.Act.MOURN) + " mourn and " + doing(Scene.Act.TALK) + " talk");
<<<<<<< HEAD
            check(found("quiet"), "nobody took note of the quiet day");
=======
            game.waitTicks(260);
            check(heard(dev.clayfolk.client.Murmur.Kind.MOURN) > 0, "nobody sighs");
            check(heard(dev.clayfolk.client.Murmur.Kind.HAMMER) > 0, "nobody was heard building");
>>>>>>> origin/claude/sounds
            game.runOnClient(mc -> ClientFolk.crowd = 0);
        }
        Clayfolk.LOG.info("Occasion client test passed");
    }

    private void news(Site s, String what) {
        cities(x -> {
            s.occasions.clear();
            // Without the battle, which would be fought here and now.
            var n = JsonParser.parseString(what).getAsJsonObject();
            x.occasion(n.get("kind").getAsString(), n);
            return 0;
        });
        game.waitTicks(250);
        check(cities(x -> s.occasions.size() == 1), "nothing is planned");
    }

    private <T> T cities(Function<Cities, T> f) {
        return world.getServer().computeOnServer(s -> f.apply(Clayfolk.cities()));
    }

    private void run(String command) {
        world.getServer().runCommand(command);
    }

    private void tp(double x, double y, double z, float yaw, float pitch) {
        run(String.format(java.util.Locale.ROOT, "tp @p %f %f %f %f %f", x, y, z, yaw, pitch));
        game.waitTicks(5);
    }

    private void picture(String name) {
        game.getInput().pressKey(o -> o.keyToggleGui);
        game.waitTicks(2);
        game.takeScreenshot(name);
        game.getInput().pressKey(o -> o.keyToggleGui);
        game.waitTicks(1);
    }

    private static void check(boolean ok, String problem) {
        if (!ok) throw new AssertionError(problem);
    }

    private void look(BlockPos c) {
        tp(c.getX() + 0.5, c.getY() + 6, c.getZ() + 9, 180, 38);
        world.getConnection().waitForChunksRender();
        game.waitTicks(60);
    }

    private void near(BlockPos c) {
        tp(c.getX() + 0.5, c.getY() + 0.4, c.getZ() + 2.6, 180, 32);
        game.waitTicks(20);
    }

    private int torches() {
        return game.computeOnClient(mc -> dev.clayfolk.client.Props.torches());
    }

    private long doing(Scene.Act act) {
        return game.computeOnClient(mc -> ClientFolk.all().stream().filter(m -> m.act == act).count());
    }

<<<<<<< HEAD
    /** Spectators find nothing, so for a moment they are not one. */
    private boolean found(String what) {
        run("gamemode creative @a");
        game.waitTicks(45);
        run("gamemode spectator @a");
        return cities(x -> dev.clayfolk.folk.Found.has(x.level().players().getFirst(), what));
=======
    private int heard(dev.clayfolk.client.Murmur.Kind what) {
        return game.computeOnClient(mc -> dev.clayfolk.client.Murmur.heard().getOrDefault(what, 0));
>>>>>>> origin/claude/sounds
    }

    /** So late on the day that was planned. */
    private void hour(Site s, int time) {
        long to = cities(x -> s.occasions.getFirst().day()) + time;
        // They follow the time of day, so it takes a jump for every half.
        for (long left; (left = to - cities(Cities::clock)) > 0; ) {
            run("time add " + Math.min(left, 12_000));
            game.waitTicks(30);
        }
        long now = cities(Cities::clock);
        check(now >= to && now < to + 400, "it is " + now + " for them and not " + to);
    }
}

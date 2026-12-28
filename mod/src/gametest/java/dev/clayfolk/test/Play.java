package dev.clayfolk.test;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.city.Cities;
import dev.clayfolk.city.CoreView;
import dev.clayfolk.city.Site;
import dev.clayfolk.client.ClientFolk;
import dev.clayfolk.folk.FolkContent;
import dev.clayfolk.folk.SoldierMob;
import dev.clayfolk.folk.TradeMatEntity;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** What the tests that play the game have in common. */
public abstract class Play implements FabricClientGameTest {
    ClientGameTestContext game;
    TestSingleplayerContext world;

    /** Set CLAYFOLK_ONLY to a list of tests to run just those: "War" or "WarClientTest". A name that fits none is an error, not a pass. */
    public static boolean wanted(Class<?> test) {
        String only = System.getenv("CLAYFOLK_ONLY");
        boolean all = only == null || only.isBlank(), run = all;
        if (!all) {
            var known = net.fabricmc.loader.api.FabricLoader.getInstance().getEntrypointContainers("fabric-client-gametest", FabricClientGameTest.class)
                    .stream().map(e -> e.getEntrypoint().getClass().getSimpleName()).toList();
            for (String s : only.split(",")) {
                String name = s.endsWith("ClientTest") ? s : s + "ClientTest";
                if (!known.contains(name)) throw new AssertionError("there is no play test called " + s + ", only " + known);
                run |= name.equals(test.getSimpleName());
            }
        }
        if (run) Clayfolk.LOG.info("Play test {} starts", test.getSimpleName());
        return run;
    }

    // ---- Helpers ----

    /** On a busy machine the first camps can take a moment to be known, and until then there is nowhere to go to. */
    public static void awaitCamps(ClientGameTestContext game, net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext server) {
        for (int i = 0; i < 200 && server.computeOnServer(s -> Clayfolk.cities().nearestCity(0, 0) == null); i++) game.waitTicks(5);
    }

    void tell(String when) {
        CoreView.City c = city();
        Clayfolk.LOG.info("State {}: day {} people {} stage {} stock {} buildings {} hungry {} known {} holdings {} jobs {}", when, cities(x -> x.clock() / 24000.0),
                c.people(), c.stage(), c.stock(), c.buildings(), c.hungry(), c.known(), c.holdings(), c.soldiers().stream().map(x -> x.job() + "").sorted().toList());
    }

    void attempt(String approach) {
        check(server(p -> Clayfolk.cities().attempt(p, approach)), "the camp could not try to " + approach + ": " + cities(Cities::describe));
    }

    /** Stands within reach of a soldier who is not walking. */
    SoldierMob approach() {
        run("gamemode survival @a");
        run("effect give @p resistance 60 4 true");
        for (int tries = 0; tries < 20; tries++) {
            SoldierMob m = game.computeOnClient(mc -> ClientFolk.nearest(mc.player));
            if (m != null) {
                Vec3 at = m.position();
                tp(at.x, at.y, at.z + 1.7, 180, 40);
                if (!m.isRemoved() && game.computeOnClient(mc -> m.distanceTo(mc.player)) < 2.6) return m;
            }
            game.waitTicks(8);
        }
        throw new AssertionError("nobody came within reach");
    }

    /** Clicks on somebody who may be walking, as a player does: a little ahead of them, and again after a miss. */
    void touch(int button, java.util.function.BooleanSupplier done, String what) {
        for (int tries = 0; tries < 12; tries++) {
            SoldierMob m = approach();
            aim(game.computeOnClient(mc -> m.position().add((m.getX() - m.xo) * 2, 0.25, (m.getZ() - m.zo) * 2)));
            press(button);
            for (int i = 0; i < 10; i++) {
                if (done.getAsBoolean()) return;
                game.waitTicks(2);
            }
            // A miss may have opened what is behind them.
            game.runOnClient(mc -> mc.gui.setScreen(null));
        }
        throw new AssertionError("never happened: " + what);
    }

    void aim(Vec3 at) {
        game.runOnClient(mc -> mc.player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, at));
        game.waitTicks(1);
    }

    void press(int button) {
        game.getInput().pressKey(o -> button == 0 ? o.keyAttack : o.keyUse);
        game.waitTicks(2);
    }

    CoreView.City city() {
        return cities(c -> c.seen().cities().get(c.places().getFirst().city));
    }

    CoreView.Relation relation() {
        String me = server(ServerPlayer::getStringUUID);
        return city().relations().get(me);
    }

    TradeMatEntity mat() {
        return server(Play::mat);
    }

    static TradeMatEntity mat(ServerPlayer p) {
        for (BlockPos b : BlockPos.betweenClosed(p.blockPosition().offset(-6, -2, -6), p.blockPosition().offset(6, 2, 6))) {
            if (p.level().getBlockEntity(b) instanceof TradeMatEntity m) return m;
        }
        return null;
    }

    <T> T server(Function<ServerPlayer, T> f) {
        return world.getServer().computeOnServer(s -> f.apply(s.getPlayerList().getPlayers().getFirst()));
    }

    <T> T cities(Function<Cities, T> f) {
        return world.getServer().computeOnServer(s -> f.apply(Clayfolk.cities()));
    }

    BlockPos center() {
        return cities(c -> c.places().getFirst().center);
    }

    void run(String command) {
        world.getServer().runCommand(command);
    }

    void tp(double x, double y, double z, float yaw, float pitch) {
        run("tp @a " + x + " " + y + " " + z + " " + yaw + " " + pitch);
        game.waitTicks(3);
    }

    /** A picture from beside the hearth, floating so as not to scare anyone. */
    void shot(double x, double y, double z, float yaw, float pitch, String name) {
        BlockPos c = center();
        run("gamemode spectator @a");
        tp(c.getX() + 0.5 + x, c.getY() + y, c.getZ() + 0.5 + z, yaw, pitch);
        game.waitTicks(20);
        world.getConnection().waitForChunksRender();
        picture(name);
    }

    void picture(String name) {
        game.getInput().pressKey(o -> o.keyToggleGui);
        game.waitTicks(2);
        game.takeScreenshot(name);
        game.getInput().pressKey(o -> o.keyToggleGui);
        game.waitTicks(1);
    }

    void waitFor(int ticks, BooleanSupplier ready, String what) {
        for (int i = 0; i < ticks; i += 5) {
            if (ready.getAsBoolean()) return;
            game.waitTicks(5);
        }
        game.takeScreenshot("failed");
        throw new AssertionError("never happened: " + what + "\n" + cities(Cities::describe));
    }

    static void check(boolean ok, String problem) {
        if (!ok) throw new AssertionError(problem);
    }

    /** Fails unless whoever is looking notices all of these soon. Spectators never do, so they are in creative mode for as long as it takes. */
    public static void found(ClientGameTestContext game, net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext server, String... what) {
        boolean ghost = server.computeOnServer(s -> s.getPlayerList().getPlayers().getFirst().isSpectator());
        if (ghost) server.runCommand("gamemode creative @a");
        for (String w : what) {
            for (int i = 0; !server.computeOnServer(s -> dev.clayfolk.folk.Found.has(s.getPlayerList().getPlayers().getFirst(), w)); i++) {
                if (i > 12) throw new AssertionError("not noticed: " + w);
                game.waitTicks(5);
            }
        }
        if (ghost) server.runCommand("gamemode spectator @a");
    }
}

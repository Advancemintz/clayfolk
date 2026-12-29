package dev.clayfolk.under;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.test.Play;
import java.util.Locale;
import java.util.function.Function;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;

/** What the play tests of the things made below have in common: a flat world, a place to build on, and pictures. */
abstract class UnderPlay implements FabricClientGameTest {
    ClientGameTestContext game;
    TestSingleplayerContext world;
    TestServerContext server;
    /** The first free block over the ground, a little way from where the world starts. */
    BlockPos at;
    private static final double EYES = 1.62;

    /** What the test does once it stands in its world. */
    abstract void play();

    @Override
    public void runTest(ClientGameTestContext game) {
        if (!Play.wanted(getClass())) return;
        this.game = game;
        try (TestSingleplayerContext world = game.worldBuilder().create()) {
            this.world = world;
            server = world.getServer();
            game.getInput().resizeWindow(1600, 900);
            game.runOnClient(mc -> mc.options.fovEffectScale().set(0.0));
            run("gamerule send_command_feedback false");
            run("gamerule spawn_mobs false");
            run("time set 6000");
            run("weather clear");
            run("gamemode creative @a");
            at = server.computeOnServer(s -> s.overworld().getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, me(s).blockPosition().offset(40, 0, 40)));
            play();
        }
        Clayfolk.LOG.info("{} passed", getClass().getSimpleName());
    }

    static ServerPlayer me(MinecraftServer s) {
        return s.getPlayerList().getPlayers().getFirst();
    }

    <T> T ask(Function<MinecraftServer, T> what) {
        return server.computeOnServer(what::apply);
    }

    void run(String command, Object... with) {
        server.runCommand(with.length == 0 ? command : String.format(Locale.ROOT, command, with));
    }

    /** A block, counted from the place to build on. */
    void set(int x, int y, int z, String block) {
        run("setblock %d %d %d %s", at.getX() + x, at.getY() + y, at.getZ() + z, block);
    }

    void fill(int x0, int y0, int z0, int x1, int y1, int z1, String block) {
        run("fill %d %d %d %d %d %d %s", at.getX() + x0, at.getY() + y0, at.getZ() + z0, at.getX() + x1, at.getY() + y1, at.getZ() + z1, block);
    }

    /** Puts the eyes at one place, counted from the place to build on, and looks at another. */
    void look(double x, double y, double z, double tx, double ty, double tz) {
        stand(x, y - EYES, z, tx, ty, tz);
    }

    /** Puts the feet at one place and looks at another. The game aims from the feet, so the aim is lowered by as much as the eyes are higher. */
    void stand(double x, double y, double z, double tx, double ty, double tz) {
        run("tp @a %.2f %.2f %.2f facing %.2f %.2f %.2f", at.getX() + x, at.getY() + y, at.getZ() + z, at.getX() + tx, at.getY() + ty - EYES, at.getZ() + tz);
        game.waitTicks(20);
        world.getConnection().waitForChunksRender();
    }

    /** A picture of the world alone. */
    void shot(String name) {
        game.getInput().pressKey(o -> o.keyToggleGui);
        game.waitTicks(2);
        game.takeScreenshot(name);
        game.getInput().pressKey(o -> o.keyToggleGui);
        game.waitTicks(1);
    }

    void until(int ticks, Predicate<MinecraftServer> done, String what) {
        for (int i = 0; i < ticks; i += 5) {
            if (server.computeOnServer(done::test)) return;
            game.waitTicks(5);
        }
        game.takeScreenshot("failed");
        throw new AssertionError("waited in vain " + what);
    }

    static void check(boolean ok, String problem) {
        if (!ok) throw new AssertionError(problem);
    }
}

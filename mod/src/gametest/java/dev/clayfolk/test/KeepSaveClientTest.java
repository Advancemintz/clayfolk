package dev.clayfolk.test;

import dev.clayfolk.Clayfolk;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Not a test, but how to get a save for {@code SaveTests} from a version that is out: it plays a world with
 * a bit of everything and keeps its cities in the folder that CLAYFOLK_KEEP names. See docs/TESTING.md.
 */
public final class KeepSaveClientTest implements FabricClientGameTest {
    /** Ones that a version doesn't know do nothing. Add whatever is new and saved. */
    private static final String[] BUILD = {"giant golem", "giant brute", "wonder start", "wonder", "streets gravel", "streets stone", "tree hollow", "tree ladder", "tree stairs", "tree string", "tree lookout", "tree bridge",
            "wall fence", "grow 3", "wall great", "truce", "ally", "empire", "outpost", "outpost stone", "caravan", "envoys", "supply", "letter", "note", "tools", "gear", "mine", "animal cat", "animal tame cat", "animal rabbit",
            "wall long", "giant shape", "giant avatar", "runner"};
    /** Things that should be going on when the world is closed. */
    private static final String[] BUSY = {"war", "wall long", "letter", "giant shape", "tree bridge", "caravan", "mine", "breach"};
    private static final int[][] TREES = {{-20, -9}, {2, -9}, {-9, -20}, {-9, 2}, {-17, -17}, {-1, -17}, {-17, -1}};

    @Override
    public void runTest(ClientGameTestContext game) {
        String keep = System.getenv("CLAYFOLK_KEEP");
        if (keep == null || !Play.wanted(getClass())) return;
        Path save;
        try (TestSingleplayerContext world = game.worldBuilder().create()) {
            var server = world.getServer();
            server.runCommand("time set 1000");
            Play.awaitCamps(game, server);
            server.runCommand("clayfolk skip 4");
            game.waitTicks(100);
            server.runCommand("execute as @p run clayfolk goto");
            for (int i = 0; server.computeOnServer(s -> Clayfolk.cities().places().isEmpty()); i++) {
                Play.check(i < 300, "no camp");
                game.waitTicks(5);
            }
            server.runCommand("gamemode creative @a");
            for (int i = 0; i < TREES.length; i++) server.runCommand("execute as @p at @s run place feature minecraft:" + (i % 2 == 0 ? "fancy_oak" : "oak") + " ~" + TREES[i][0] + " ~ ~" + TREES[i][1]);
            for (String c : BUILD) order(game, server, c, c.startsWith("wall") ? 200 : 25);
            UUID me = server.computeOnServer(s -> s.getPlayerList().getPlayers().getFirst().getUUID());
            long a = me.getMostSignificantBits(), b = me.getLeastSignificantBits();
            server.runCommand("execute as @p at @s run summon clayfolk:soldier ~1 ~ ~ {role:\"COMPANION\",pouched:1b,champion:1b,faction:1,city:0,counted:1b,waiting:1b,folk_name:\"Oldie\",PersistenceRequired:1b,seep:[I;40,64,-40],owner:[I;"
                    + (int) (a >> 32) + "," + (int) a + "," + (int) (b >> 32) + "," + (int) b + "]}");
            server.runCommand("clayfolk skip 12");
            game.waitTicks(400);
            for (String c : BUSY) order(game, server, c, 100);
            game.waitTicks(400);
            Play.check(server.computeOnServer(s -> Clayfolk.cities().places().stream().anyMatch(p -> p.buildings.size() > 20 && !p.ruin)), "no city worth keeping: " + server.computeOnServer(s -> Clayfolk.cities().describe()));
            save = world.getWorldSave().getSaveDirectory();
        }
        String version = FabricLoader.getInstance().getModContainer("clayfolk").orElseThrow().getMetadata().getVersion().getFriendlyString();
        Path to = Path.of(keep, version + ".dat");
        try {
            Files.createDirectories(to.getParent());
            Files.copy(save.resolve("dimensions/minecraft/overworld/data/clayfolk/cities.dat"), to, StandardCopyOption.REPLACE_EXISTING);
            Clayfolk.LOG.info("Kept the cities of {} in {}, {} bytes", version, to, Files.size(to));
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    private static void order(ClientGameTestContext game, TestServerContext server, String command, int ticks) {
        server.runCommand("execute as @p at @s run clayfolk " + command);
        game.waitTicks(ticks);
    }
}

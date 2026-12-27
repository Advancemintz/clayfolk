package dev.clayfolk.test;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.city.Site;
import dev.clayfolk.client.ClientFolk;
import dev.clayfolk.mini.MiniBlockEntity;
import java.util.Properties;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;

/**
 * Two real games on one server see the same tiny buildings. Needs both halves running: one with
 * CLAYFOLK_TWO=host, which opens its world to LAN, and one with CLAYFOLK_TWO=guest. Skipped otherwise.
 * CLAYFOLK_TWO=dedicated hosts on a dedicated server instead. That needs Minecraft's EULA accepted
 * in eula.txt in the run folder, which is for the person running it to do.
 */
public final class TwoClientTest implements FabricClientGameTest {
    private static final int PORT = 25599, REACH = 28;

    @Override
    public void runTest(ClientGameTestContext game) {
        String part = System.getenv("CLAYFOLK_TWO");
        if (part == null) return;
        switch (part) {
            case "host" -> lan(game);
            case "dedicated" -> dedicated(game);
            default -> guest(game);
        }
        Clayfolk.LOG.info("Two player test passed ({})", part);
    }

    private static void lan(ClientGameTestContext game) {
        try (TestSingleplayerContext world = game.worldBuilder().create()) {
            world.getServer().runOnServer(s -> {
                s.setUsesAuthentication(false); // two test accounts, no internet
                if (!s.publishServer(MinecraftServer.MultiplayerScope.LAN, false, PORT)) throw new AssertionError("the world could not be opened to LAN");
            });
            host(game, world.getServer());
        }
    }

    private static void dedicated(ClientGameTestContext game) {
        Properties p = new Properties();
        p.setProperty("server-port", "" + PORT);
        p.setProperty("max-players", "4");
        p.setProperty("white-list", "false");
        try (TestDedicatedServerContext server = game.worldBuilder().createServer(p); var here = server.connect()) {
            host(game, server);
        }
    }

    private static void host(ClientGameTestContext game, TestServerContext server) {
        game.getInput().resizeWindow(1000, 600);
        server.runCommand("gamerule spawn_mobs false");
        server.runCommand("time set 1000");
        server.runCommand("gamemode spectator @a");
        Play.awaitCamps(game, server);
        server.runCommand("execute as @p run clayfolk goto");
        for (int i = 0; server.computeOnServer(s -> Clayfolk.cities().places().isEmpty()); i++) {
            if (i > 100) throw new AssertionError("no camp appeared");
            game.waitTicks(5);
        }
        BlockPos c = server.computeOnServer(s -> Clayfolk.cities().places().getFirst().center);
        for (int i = 0; server.computeOnServer(s -> s.getPlayerList().getPlayers().size()) < 2; i++) {
            if (i > 3000) throw new AssertionError("the second player never joined");
            game.waitTicks(5);
        }
        Clayfolk.LOG.info("Audit two: both players are on the server");
        // Building goes on while both watch, which is when things could come apart.
        for (int round = 0; round < 4; round++) {
            server.runCommand("gamemode spectator @a");
            server.runCommand("tp @a " + c.getX() + " " + (c.getY() + 9) + " " + (c.getZ() + 9));
            server.runCommand("clayfolk skip 2");
            game.waitTicks(160);
            if (round == 2) {
                // Half a hut goes missing.
                BlockPos gone = server.computeOnServer(s -> firstMini(s.overworld(), c));
                server.runCommand("setblock " + gone.getX() + " " + gone.getY() + " " + gone.getZ() + " air");
                game.waitTicks(10);
            }
            // Freeze it, so all three are asked about the same moment.
            server.runCommand("tick freeze");
            game.waitTicks(20);
            long truth = server.computeOnServer(s -> print(s.overworld(), c));
            long mine = game.computeOnClient(mc -> print(mc.level, c));
            int people = server.computeOnServer(s -> Clayfolk.cities().seen().cities().get(site().city).people());
            int seen = game.computeOnClient(mc -> ClientFolk.shown());
            server.runCommand("say check " + round + " " + c.getX() + " " + c.getY() + " " + c.getZ() + " " + truth);
            Clayfolk.LOG.info("Audit two: round {} server {} host {} ({} people, {} on show)", round, Long.toHexString(truth), Long.toHexString(mine), people, seen);
            if (truth != mine) throw new AssertionError("the host sees other buildings than the server");
            game.waitTicks(80);
            server.runCommand("tick unfreeze");
        }
        server.runCommand("say done");
        game.waitTicks(60);
    }

    private static Site site() {
        return Clayfolk.cities().places().getFirst();
    }

    private static void guest(ClientGameTestContext game) {
        java.util.List<String> said = new java.util.concurrent.CopyOnWriteArrayList<>();
        net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents.CHAT.register((message, signed, sender, type, time) -> said.add(message.getString()));
        net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents.GAME.register((message, overlay) -> said.add(message.getString()));
        for (int tries = 0; ; tries++) {
            if (tries > 60) throw new AssertionError("could not join the host's server");
            game.runOnClient(mc -> ConnectScreen.startConnecting(new TitleScreen(), mc, ServerAddress.parseString("localhost:" + PORT),
                    new ServerData("host", "localhost:" + PORT, ServerData.Type.OTHER), false, null));
            int waited = 0;
            while (waited++ < 60 && game.computeOnClient(mc -> mc.level == null)) game.waitTicks(5);
            if (game.computeOnClient(mc -> mc.level != null)) break;
            game.setScreen(TitleScreen::new);
            game.waitTicks(20);
        }
        int checked = 0;
        for (int i = 0; i < 6000; i++) {
            for (String line : said) {
                said.remove(line);
                if (line.contains("done")) {
                    if (checked < 4) throw new AssertionError("only " + checked + " rounds were seen");
                    game.runOnClient(mc -> mc.disconnectWithSavingScreen());
                    game.waitFor(mc -> mc.level == null);
                    game.setScreen(TitleScreen::new);
                    return;
                }
                int at = line.indexOf("check ");
                if (at < 0) continue;
                String[] w = line.substring(at).split(" ");
                BlockPos c = new BlockPos(Integer.parseInt(w[2]), Integer.parseInt(w[3]), Integer.parseInt(w[4]));
                long mine = game.computeOnClient(mc -> print(mc.level, c)), truth = Long.parseLong(w[5]);
                Clayfolk.LOG.info("Audit two: round {} guest {} ({} on show)", w[1], Long.toHexString(mine), game.computeOnClient(mc -> ClientFolk.shown()));
                if (mine != truth) throw new AssertionError("the guest sees other buildings than the server");
                checked++;
            }
            game.waitTicks(2);
        }
        throw new AssertionError("the host went quiet after " + checked + " rounds");
    }

    private static BlockPos firstMini(Level level, BlockPos c) {
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-REACH, -8, -REACH), c.offset(REACH, 12, REACH))) {
            if (level.getBlockEntity(p) instanceof MiniBlockEntity m && m.grid().count() > 20) return p.immutable();
        }
        throw new AssertionError("nothing was built");
    }

    /** One number for every piece of every tiny building near the camp. */
    private static long print(Level level, BlockPos c) {
        long h = 1, n = 0;
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-REACH, -8, -REACH), c.offset(REACH, 12, REACH))) {
            if (!(level.getBlockEntity(p) instanceof MiniBlockEntity m)) continue;
            for (int i = 0; i < 64; i++) {
                var piece = m.grid().get(i % 4, i / 16, i / 4 % 4);
                h = h * 31 + (piece == null ? 0 : piece.material().getDescriptionId().hashCode() * 7L + piece.shape().ordinal() + 1);
                if (piece != null) n++;
            }
            h = h * 31 + p.asLong();
        }
        if (n == 0) throw new AssertionError("no tiny buildings here");
        return h;
    }
}

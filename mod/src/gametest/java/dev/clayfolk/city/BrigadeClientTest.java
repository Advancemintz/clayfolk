package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.client.ClientFolk;
import dev.clayfolk.test.Play;
import dev.clayfolk.test.WallClientTest;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Sets a woodpile on fire, and watches them put it out. */
public final class BrigadeClientTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext game) {
        if (!Play.wanted(getClass())) return;
        try (TestSingleplayerContext world = game.worldBuilder().create()) {
            game.getInput().resizeWindow(1600, 900);
            var server = world.getServer();
            server.runCommand("time set 1000");
            Play.awaitCamps(game, server);
            server.runCommand("execute as @p run clayfolk goto");
            server.runCommand("gamemode spectator @a");
            for (int i = 0; server.computeOnServer(s -> Clayfolk.cities().places().isEmpty()); i++) {
                if (i > 200) throw new AssertionError("no camp: " + server.computeOnServer(s -> Clayfolk.cities().describe()));
                game.waitTicks(5);
            }
            server.runCommand("clayfolk skip 1");
            game.waitTicks(20);
            Site site = server.computeOnServer(s -> Clayfolk.cities().places().getFirst());
            server.runOnServer(s -> Clayfolk.cities().join(site.city, 15));
            server.runCommand("execute as @p at @s run clayfolk tools");
            game.waitTicks(20);
            // Nine logs, too much for one pot.
            BlockPos log = server.computeOnServer(s -> {
                int x = site.center.getX() + 8, z = site.center.getZ() - 5;
                BlockPos at = new BlockPos(x, Ground.top(s.overworld(), x, z), z);
                for (BlockPos p : BlockPos.betweenClosed(at.offset(-1, 0, -1), at.offset(1, 0, 1))) s.overworld().setBlockAndUpdate(p, Blocks.OAK_LOG.defaultBlockState());
                return at;
            });
            BucketLine line = null;
            for (int i = 0; line == null; i++) {
                if (i > 200) throw new AssertionError("nobody comes: " + server.computeOnServer(s -> Clayfolk.cities().view().cities().get(site.city).tools() + " " + Clayfolk.cities().describe()));
                light(server, log);
                game.waitTicks(3);
                line = server.computeOnServer(s -> Clayfolk.cities().brigade().line(site.city));
            }
            Clayfolk.LOG.info("Bucket line: {}", line);
            Vec3 mid = line.from().lerp(line.to(), 0.5), way = line.to().subtract(line.from());
            for (int i = 0; i < 17; i++) {
                light(server, log);
                game.waitTicks(4);
            }
            WallClientTest.shoot(game, world, BlockPos.containing(mid.x, log.getY(), mid.z).offset((int) Math.signum(way.x), 0, (int) Math.signum(way.z)), 4.2, 2, Math.atan2(way.z, way.x) + 1.9, new Vec3(0, 0.3, 0), "fire-line");
            long pots = game.computeOnClient(mc -> ClientFolk.all().stream().filter(m -> m.getItemBySlot(EquipmentSlot.HEAD).is(Tool.POT.item)).count());
            if (pots == 0) throw new AssertionError("nobody has a pot");
            WallClientTest.shoot(game, world, log, 4, 1.8, Math.atan2(way.z, way.x) + 2.2, new Vec3(0, 0.8, 0), "fire-pour");
            for (int i = 0; ; i++) {
                BucketLine now = server.computeOnServer(s -> Clayfolk.cities().brigade().line(site.city));
                if (now == null || now.until() > 0) break;
                if (i > 200) throw new AssertionError("still burning: " + now);
                game.waitTicks(5);
            }
            int out = server.computeOnServer(s -> Clayfolk.cities().brigade().saved(site.city));
            if (out == 0) throw new AssertionError("it went out by itself");
            WallClientTest.shoot(game, world, log, 5, 2, Math.atan2(way.z, way.x) + 1.9, new Vec3(0, 0.6, 0), "fire-out");
            double pace = server.computeOnServer(s -> Clayfolk.cities().pace().mean());
            Clayfolk.LOG.info("Brigade: {} ms a tick, {} fires out", pace, out);
        }
        Clayfolk.LOG.info("Brigade client test passed");
    }

    /** Keeps it going until they pour the first one. */
    private static void light(net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext server, BlockPos log) {
        server.runOnServer(s -> {
            if (Clayfolk.cities().places().stream().anyMatch(x -> Clayfolk.cities().brigade().saved(x.city) > 0)) return;
            for (BlockPos p : BlockPos.betweenClosed(log.offset(-1, 1, -1), log.offset(1, 1, 1))) if (s.overworld().getBlockState(p).isAir()) s.overworld().setBlockAndUpdate(p, Blocks.FIRE.defaultBlockState());
        });
    }
}

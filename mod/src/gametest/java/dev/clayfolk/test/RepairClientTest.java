package dev.clayfolk.test;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.city.Site;
import dev.clayfolk.mini.MiniBlock;
import dev.clayfolk.mini.MiniBlockEntity;
import dev.clayfolk.mini.PieceGrid;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;

/** A player smashes a home and raiders wreck more. The city puts it all back. */
public final class RepairClientTest extends Play {
    private Site site;

    @Override
    public void runTest(ClientGameTestContext context) {
        if (!wanted(getClass())) return;
        game = context;
        try (TestSingleplayerContext w = game.worldBuilder().create()) {
            world = w;
            game.getInput().resizeWindow(1280, 720);
            run("gamerule send_command_feedback false");
            run("gamemode spectator @a");
            run("time set 2000");
            awaitCamps(game, world.getServer());
            run("clayfolk skip 12");
            BlockPos at = cities(x -> x.largest(1)).getFirst();
            tp(at.getX(), 10, at.getZ(), 0, 90);
            waitFor(900, () -> cities(x -> x.places().stream().anyMatch(s -> near(s, at))), "a village appeared");
            site = cities(x -> x.places().stream().filter(s -> near(s, at)).findFirst().orElseThrow());
            settle();
            give();
            say("settled");
            Site.Building b = site.buildings.stream().filter(x -> x.kind().equals("hut")).findFirst().orElseThrow();
            Map<BlockPos, PieceGrid> before = hut(b);
            int up = cities(x -> site.piecesUp());
            world.getServer().runOnServer(s -> before.keySet().forEach(p -> s.overworld().removeBlock(p, false)));
            check(!before.isEmpty() && hut(b).isEmpty(), "the hut would not come down");
            waitFor(1500, () -> cities(x -> x.seen().cities().get(site.city).damage()) > 0, "the city felt the loss");
            say("smashed");
            check(cities(x -> site.piecesUp()) < up, "they did not notice");
            view("repair-1-smashed");
            for (int day = 1; day <= 4 && !hut(b).equals(before); day++) {
                run("clayfolk skip 1");
                for (int i = 0; i < 6 && !hut(b).equals(before); i++) game.waitTicks(50);
                say("day " + day);
            }
            check(hut(b).equals(before), "the hut is not as it was");
            view("repair-2-rebuilt");
            raid();
        }
        Clayfolk.LOG.info("Repair client test passed");
    }

    private void raid() {
        // The city grows meanwhile and may beat off several raids, so look for the damage itself.
        int up = 0;
        for (int day = 1; day <= 60 && up == 0; day++) {
            if (day % 3 == 1) {
                // The nearest camp is the one sent. On its own it may be a handful against a whole city.
                world.getServer().runOnServer(s -> {
                    var all = Clayfolk.cities().seen().all();
                    var me = all.get(site.city);
                    all.stream().filter(b -> b.alive() && b.id() != me.id()).min(java.util.Comparator.comparingDouble(b -> Math.hypot(b.x() - me.x(), b.z() - me.z())))
                            .ifPresent(b -> {
                                for (int k = 0; k < 6; k++) Clayfolk.cities().join(b.id(), 50); // 50 is the most at a time
                            });
                });
                game.waitTicks(20);
                run("execute as @p at @s run clayfolk raid");
            }
            run("clayfolk skip 1");
            for (int i = 0; i < 20 && up == 0; i++) {
                game.waitTicks(2);
                up = cities(x -> site.razed() > 0 ? site.piecesUp() : 0);
            }
        }
        check(up > 0, "no raid ever did any damage");
        int whole = up;
        waitFor(1500, () -> cities(x -> site.razed()) == 0, "the raiders finished");
        check(cities(x -> site.piecesUp()) < whole, "the raiders wrecked nothing");
        say("raided");
        view("repair-3-raided");
        int after = cities(x -> site.piecesUp());
        give();
        // They keep a reserve, and rob or trade meanwhile, so this can take some days.
        for (int day = 1; day <= 5 && cities(x -> site.piecesUp()) <= after; day++) {
            run("clayfolk skip 1");
            game.waitTicks(200);
            say("raided, day " + day);
        }
        waitFor(100, () -> cities(x -> site.piecesUp()) > after, "something was mended");
        game.waitTicks(200);
        say("mending");
        view("repair-4-mended");
    }

    private void say(String when) {
        Clayfolk.LOG.info("Audit {}: {} pieces up, {} to go, {}", when, cities(x -> site.piecesUp()), cities(x -> site.razed()),
                cities(x -> {
                    var c = x.seen().cities().get(site.city);
                    return c == null ? "no city" : "stage " + c.stage() + ", plan " + c.status().plan() + ", buildings " + c.buildings() + ", damage " + c.damage() + ", stock " + c.stock();
                }));
    }

    private void give() {
        world.getServer().runOnServer(s -> Clayfolk.cities().gift(s.getPlayerList().getPlayers().getFirst(), site.city, 64 * 60));
        game.waitTicks(20);
    }

    private void settle() {
        waitFor(6000, () -> {
            int n = cities(x -> site.piecesUp());
            game.waitTicks(80);
            return n > 0 && n == cities(x -> site.piecesUp());
        }, "building finished");
    }

    private static boolean near(Site s, BlockPos at) {
        return !s.ruin && Math.hypot(s.center.getX() - at.getX(), s.center.getZ() - at.getZ()) < 45;
    }

    /** Every block of a hut as it stands, without the street outside. */
    private Map<BlockPos, PieceGrid> hut(Site.Building b) {
        return server(p -> {
            Map<BlockPos, PieceGrid> out = new HashMap<>();
            for (BlockPos q : BlockPos.betweenClosed(b.corner, b.corner.offset(1, 3, 1))) {
                if (p.level().getBlockEntity(q) instanceof MiniBlockEntity m && !p.level().getBlockState(q).getValue(MiniBlock.PATH)) out.put(q.immutable(), m.grid());
            }
            return out;
        });
    }

    private void view(String name) {
        BlockPos c = site.center;
        run("gamemode spectator @a");
        run("time set 3000");
        tp(c.getX() + 0.5, c.getY() + 9, c.getZ() + 13.5, 180, 38);
        game.waitTicks(20);
        world.getConnection().waitForChunksRender();
        picture(name);
    }
}

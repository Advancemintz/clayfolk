package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.test.Play;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;

/** Real workers are shut in at their clay pit by a rival's gate. First someone lets them out, and then nobody does. */
public final class ShutClientTest implements FabricClientGameTest {
    private static final int R = 9;
    private ClientGameTestContext game;
    private TestSingleplayerContext world;
    private Site site;
    private int deposit = -1;
    private BlockPos pit;
    private Wall.Column gate;

    @Override
    public void runTest(ClientGameTestContext context) {
        if (!Play.wanted(getClass())) return;
        game = context;
        try (TestSingleplayerContext w = game.worldBuilder().create()) {
            world = w;
            game.getInput().resizeWindow(1600, 900);
            var server = world.getServer();
            server.runCommand("gamerule spawn_mobs false");
            server.runCommand("time set 1000");
            Play.awaitCamps(game, server);
            server.runCommand("execute as @p run clayfolk goto");
            until(300, () -> !Clayfolk.cities().places().isEmpty(), "a camp");
            site = server.computeOnServer(s -> Clayfolk.cities().places().getFirst());
            server.runCommand("gamemode spectator @a");
            until(6000, this::atWork, "people at work in a pit");
            server.runOnServer(s -> fence());
            until(1500, () -> waiting() > 0, "workers shut in");
            int people = server.computeOnServer(s -> city().people());
            game.waitTicks(100);
            BlockPos at = gate.pos();
            server.runCommand("tp @a " + (at.getX() + 0.5) + " " + (at.getY() + 4) + " " + (at.getZ() + 8) + " 180 35");
            game.waitTicks(40);
            game.takeScreenshot("shut-in");
            server.runOnServer(s -> {
                Scene scene = Clayfolk.cities().scene(site, city());
                for (Soldier x : city().soldiers()) {
                    if (x.job() != Soldier.SHUT) continue;
                    Scene.Pose p = scene.pose(x, Clayfolk.cities().clock());
                    if (Math.abs(p.x() - pit.getX()) > R || Math.abs(p.z() - pit.getZ()) > R) throw new AssertionError("they wait outside, at " + p);
                }
            });
            // Somebody takes the gate away.
            server.runOnServer(s -> Wall.unhang(level(), Wall.STONE, gate));
            until(1500, () -> waiting() == 0 && !holding().shut(), "workers let out");
            server.runOnServer(s -> check(city().people() >= people, "some were lost"));
            // And hangs it again.
            until(6000, this::atWork, "people at work again");
            server.runOnServer(s -> hang());
            until(1500, () -> waiting() > 0, "workers shut in again");
            long left = server.computeOnServer(s -> waiting());
            server.runOnServer(s -> Clayfolk.cities().skipTo(Clayfolk.cities().clock() + 13_000));
            until(1500, () -> Clayfolk.cities().seen().cities().get(site.city) == null || waiting() == 0 && holding() == null, "it was decided");
            Clayfolk.LOG.info("Shut client test passed, {} were left behind", left);
        }
    }

    private static void check(boolean fine, String what) {
        if (!fine) throw new AssertionError(what);
    }

    private static ServerLevel level() {
        return Clayfolk.cities().level();
    }

    private CoreView.City city() {
        return Clayfolk.cities().seen().cities().get(site.city);
    }

    private CoreView.Holding holding() {
        return city().holdings().stream().filter(h -> h.deposit() == deposit).findFirst().orElse(null);
    }

    private long waiting() {
        return city().soldiers().stream().filter(s -> s.job() == Soldier.SHUT).count();
    }

    /** Someone is right in the middle of a pit that is not too near home. */
    private boolean atWork() {
        CoreView.City c = city();
        Scene scene = Clayfolk.cities().scene(site, c);
        for (CoreView.Holding h : c.holdings()) {
            Route r = site.routes.get(h.index());
            if (r == null || !r.found || r.shut != null || deposit >= 0 && h.deposit() != deposit) continue;
            BlockPos end = BlockPos.containing(r.end());
            if (site.distanceTo(end.getX(), end.getZ()) < 2 * R) continue;
            for (Soldier s : c.soldiers()) {
                if (s.target() != h.index() || s.job() != Soldier.DIG) continue;
                Scene.Pose p = scene.pose(s, Clayfolk.cities().clock());
                if (p.act() != Scene.Act.DIG || s.until() - Clayfolk.cities().clock() < 260) continue;
                deposit = h.deposit();
                pit = end;
                return true;
            }
        }
        return false;
    }

    /** Tree trunks all round, which nobody climbs, and one gate of a rival. */
    private void fence() {
        // Two thick, as only every other step of a path is looked at.
        for (int x = -R - 1; x <= R + 1; x++) for (int z = R + 1; z >= -R - 1; z--) {
            if (Math.max(Math.abs(x), Math.abs(z)) < R || gate != null && z == -R - 1 && pit.getX() + x == gate.pos().getX()) continue;
            BlockPos p = pit.offset(x, 0, z);
            int y = Ground.top(level(), p.getX(), p.getZ());
            if (y == Ground.NONE) y = level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, p.getX(), p.getZ());
            if (gate == null && z == -R && Math.abs(x) < R && level().getBlockState(p.atY(y - 1)).isFaceSturdy(level(), p.atY(y - 1), net.minecraft.core.Direction.UP)) {
                gate = new Wall.Column(p.atY(y), 10).opened();
                continue;
            }
            for (int up = 0; up < 4; up++) level().setBlockAndUpdate(p.atY(y + up), Blocks.OAK_LOG.defaultBlockState());
        }
        check(gate != null, "nowhere to put a gate");
        for (int up = 0; up < 4; up++) level().removeBlock(gate.pos().above(up), false);
        hang();
    }

    private void hang() {
        int rival = Clayfolk.cities().seen().all().stream().filter(b -> b.alive() && b.faction() != site.faction).findFirst().orElseThrow().faction();
        check(Wall.hang(level(), Wall.STONE, gate, 0, false, Faction.of(rival), rival) && Wall.isGate(level().getBlockState(gate.pos())), "no gate at " + gate.pos());
    }

    private void until(int ticks, BooleanSupplier done, String what) {
        for (int i = 0; i < ticks; i += 5) {
            if (world.getServer().computeOnServer(s -> done.getAsBoolean())) return;
            game.waitTicks(5);
        }
        String now = world.getServer().computeOnServer(s -> city() == null ? "gone" : city().holdings() + ", at " + pit + ", gate " + gate + ", routes " + site.routes.values().stream().map(r -> r.found + " " + r.complete + " " + r.length() + " " + (r.shut == null ? null : r.shut.gate() + " " + r.shut.guard() + " " + (r.shut.inside() == null ? null : r.shut.inside().size())) + " to " + r.end()).toList() + ", jobs " + List.copyOf(city().soldiers().stream().map(Soldier::job).toList()));
        throw new AssertionError("Waited in vain: " + what + "; " + now);
    }
}

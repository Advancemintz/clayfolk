package dev.clayfolk.legion;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.test.Play;
import dev.clayfolk.under.UnderContent;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Goes to the nearest fort of the Legion in a real game, waits for it to be put up and manned, takes pictures, and opens the pen. */
public final class LegionClientTest implements FabricClientGameTest {
    private ClientGameTestContext game;
    private TestSingleplayerContext world;
    private TestServerContext server;

    @Override
    public void runTest(ClientGameTestContext game) {
        if (!Play.wanted(getClass())) return;
        this.game = game;
        var builder = game.worldBuilder().setUseConsistentSettings(false).adjustSettings(w -> {
            w.setSeed(System.getenv().getOrDefault("CLAYFOLK_SEEDS", "clay").split(",")[0]);
            w.setGameMode(net.minecraft.client.gui.screens.worldselection.WorldCreationUiState.SelectedGameMode.CREATIVE);
            w.setAllowCommands(true);
        });
        try (TestSingleplayerContext world = builder.create()) {
            this.world = world;
            game.getInput().resizeWindow(1600, 900);
            game.runOnClient(mc -> mc.options.fovEffectScale().set(0.0));
            server = world.getServer();
            server.runCommand("gamerule send_command_feedback false");
            server.runCommand("time set 6000");
            server.runCommand("weather clear");
            server.runCommand("execute as @p run clayfolk below fort");
            game.waitTicks(40);
            until(600, s -> !Forts.all(below(s)).isEmpty(), "for a fort to be found");
            Fort f = server.computeOnServer(s -> Forts.all(below(s)).getFirst());
            until(1200, s -> f.built(), "for the fort to be put up");
            // Its people are born when someone is nearer: on the way before the gate.
            Vec3 mid = Vec3.atBottomCenterOf(f.at.above());
            eyes(at(f, 0, 2.63, Fort.REACH + 6.5), at(f, 0, 2.6, Fort.REACH));
            until(600, s -> Forts.garrison(below(s), f).size() >= 1 + Forts.GUARDS + Forts.RANKS && Forts.held(below(s), f).size() >= Forts.HELD, "for the garrison and the captives");
            Clayfolk.LOG.info("Legion client test: the fort at {} turned {} has {} of the Legion and holds {}", f.at, f.turns,
                    server.computeOnServer(s -> Forts.garrison(below(s), f).size()), server.computeOnServer(s -> Forts.held(below(s), f).size()));
            game.waitTicks(20);
            shot("fort-gate");
            // From here on as a ghost: it stays where it is put, nobody is woken and nothing is pushed.
            server.runCommand("gamemode spectator @a");
            eyes(at(f, -Fort.REACH - 10, 16, Fort.REACH + 22), mid);
            shot("fort-from-the-gate");
            eyes(at(f, Fort.REACH + 20, 26, Fort.REACH + 20), mid);
            shot("fort-from-above");
            eyes(at(f, -3, 2.2, 4), at(f, Fort.RANKS_X0 + 3, 1.3, 0));
            shot("fort-ranks");
            eyes(at(f, Fort.RANKS_X0 + 5.5, 1.7, 0.5), at(f, Fort.RANKS_X0 + 2.5, 1.5, -0.5));
            shot("fort-legionary");
            eyes(at(f, 4.6, 2.3, -8.5), at(f, Fort.PEN_X0 + 3, 1.2, -1));
            shot("fort-pen");
            eyes(at(f, 2.5, 2, 11), at(f, 0, 5, 0));
            shot("fort-kiln");
            List<Double> captain = server.computeOnServer(s -> Forts.garrison(below(s), f).stream().filter(Legionary::captain).findFirst().map(l -> List.of(l.getX(), l.getY(), l.getZ())).orElseThrow());
            Vec3 c = new Vec3(captain.get(0), captain.get(1), captain.get(2));
            eyes(c.add(at(f, 0, 0, 3).subtract(at(f, 0, 0, 0))).add(0, 1.7, 0), c.add(0, 1.4, 0));
            shot("fort-captain");

            // The gate of the pen is opened. They run for the gate of the fort, and the ranks wake.
            server.runCommand("gamemode creative @a");
            eyes(at(f, 0, 2.63, Fort.REACH + 6.5), at(f, 0, 2.6, Fort.REACH));
            server.runOnServer(s -> {
                BlockPos gate = f.penGate();
                below(s).setBlock(gate, below(s).getBlockState(gate).setValue(net.minecraft.world.level.block.FenceGateBlock.OPEN, true), 3);
            });
            until(200, s -> f.freed() >= Forts.HELD, "for the captives to be free");
            server.runCommand("gamemode spectator @a");
            eyes(at(f, 0, 9, Fort.REACH - 2), at(f, 4, 1, 0));
            shot("fort-freed");
            if (!server.computeOnServer(s -> Forts.garrison(below(s), f).stream().noneMatch(Legionary::standing))) throw new AssertionError("the ranks slept through it");
            eyes(at(f, Fort.REACH + 18, 24, Fort.REACH + 16), mid);
            server.runCommand("time set 18000");
            game.waitTicks(60);
            shot("fort-at-night");
            server.runCommand("time set 6000");

            // The monastery of the Mended.
            server.runCommand("gamemode creative @a");
            server.runCommand("execute as @p run clayfolk below monastery");
            game.waitTicks(40);
            until(600, s -> Monastery.of(below(s)) != null && Monastery.of(below(s)).built(), "for the monastery to be put up");
            Monastery m = server.computeOnServer(s -> Monastery.of(below(s)));
            until(400, s -> m.people(below(s), true).size() >= Monastery.PEOPLE, "for the Mended");
            Vec3 bell = Vec3.atBottomCenterOf(m.at.above());
            server.runCommand("gamemode spectator @a");
            eyes(bell.add(6, 9, Monastery.REACH + 14), bell.add(0, 2, 0));
            shot("monastery");
            eyes(bell.add(-16, 22, -12), bell);
            shot("monastery-from-above");
            eyes(bell.add(0.5, 2.6, Monastery.REACH - 1.5), bell.add(0, 2.5, 0));
            shot("monastery-yard");
            // Whoever is nearest the open ground between the great urn and the gate.
            BlockPos open = m.at.offset(0, 1, 7);
            List<Double> who = server.computeOnServer(s -> m.people(below(s), true).stream().min(java.util.Comparator.comparingDouble(x -> x.distanceToSqr(Vec3.atCenterOf(open))))
                    .map(x -> List.of(x.getX(), x.getY(), x.getZ())).orElseThrow());
            Vec3 w = new Vec3(who.get(0), who.get(1), who.get(2));
            Vec3 back = Vec3.atCenterOf(open).subtract(w).multiply(1, 0, 1);
            back = back.lengthSqr() < 0.3 ? new Vec3(0, 0, 1) : back.normalize();
            eyes(w.add(back.scale(2.2)).add(0, 1.9, 0), w.add(0, 1.3, 0));
            shot("mended");

            // The fort nearest the Great Kiln, where the Bottle Kiln walks.
            server.runCommand("gamemode creative @a");
            server.runCommand("execute as @p run clayfolk below kiln");
            game.waitTicks(40);
            BlockPos kilnAt = server.computeOnServer(s -> Forts.kilnFort(((dev.clayfolk.under.UnderGenerator) below(s).getChunkSource().getGenerator()).lands()));
            until(1200, s -> Forts.all(below(s)).stream().anyMatch(x -> x.at.equals(kilnAt) && x.built()), "for the Bottle Kiln's fort to be put up");
            Fort kf = server.computeOnServer(s -> Forts.all(below(s)).stream().filter(x -> x.at.equals(kilnAt)).findFirst().orElseThrow());
            // A fort's people are born for somebody who is there, not for a spectator.
            eyes(at(kf, 0, 2.63, Fort.REACH + 6.5), at(kf, 0, 2.6, Fort.REACH));
            net.minecraft.world.phys.AABB yard = new net.minecraft.world.phys.AABB(kilnAt).inflate(64);
            until(600, s -> !below(s).getEntitiesOfClass(dev.clayfolk.under.boss.BottleKiln.class, yard).isEmpty(), "for the Bottle Kiln");
            server.runCommand("gamemode spectator @a");
            game.waitTicks(40);
            List<Double> kiln = server.computeOnServer(s -> below(s).getEntitiesOfClass(dev.clayfolk.under.boss.BottleKiln.class, yard).stream().findFirst().map(x -> List.of(x.getX(), x.getY(), x.getZ())).orElseThrow());
            Vec3 k = new Vec3(kiln.get(0), kiln.get(1), kiln.get(2));
            Clayfolk.LOG.info("Legion client test: the Bottle Kiln stands at {} in the fort at {}", k, kilnAt);
            eyes(at(kf, 0, 3.2, Fort.REACH + 5.5), k.add(0, 2, 0));
            shot("bottle-kiln-through-the-gate");
            eyes(at(kf, 9, 14, Fort.REACH + 2), k.add(0, 1, 0));
            shot("bottle-kiln-in-its-fort");
        }
        Clayfolk.LOG.info("LegionClientTest passed");
    }

    private static ServerLevel below(MinecraftServer s) {
        return s.getLevel(UnderContent.UNDERCLAY);
    }

    /** A place in the fort's own measure, with the gate at +z. */
    private static Vec3 at(Fort f, double lx, double dy, double lz) {
        BlockPos o = f.world(0, 0, 0), x = f.world(1, 0, 0), z = f.world(0, 0, 1);
        return new Vec3(o.getX() + 0.5 + lx * (x.getX() - o.getX()) + lz * (z.getX() - o.getX()), o.getY() + dy, o.getZ() + 0.5 + lx * (x.getZ() - o.getZ()) + lz * (z.getZ() - o.getZ()));
    }

    /** Puts the eyes at one place and looks at another. The game aims from the feet, so both are lowered by as much as the eyes are higher. */
    private void eyes(Vec3 from, Vec3 at) {
        server.runCommand(String.format(Locale.ROOT, "execute as @a at @s run tp @s %.2f %.2f %.2f facing %.2f %.2f %.2f", from.x, from.y - 1.62, from.z, at.x, at.y - 1.62, at.z));
        game.waitTicks(20);
        world.getConnection().waitForChunksRender();
    }

    private void shot(String name) {
        game.getInput().pressKey(o -> o.keyToggleGui);
        game.waitTicks(2);
        game.takeScreenshot(name);
        game.getInput().pressKey(o -> o.keyToggleGui);
        game.waitTicks(1);
    }

    private void until(int tries, java.util.function.Predicate<MinecraftServer> done, String what) {
        for (int i = 0; i < tries; i++) {
            if (server.computeOnServer(done::test)) return;
            game.waitTicks(5);
        }
        game.takeScreenshot("failed");
        throw new AssertionError("waited in vain " + what);
    }
}

package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.legion.Legionary;
import dev.clayfolk.test.Play;
import dev.clayfolk.test.WallClientTest;
import dev.clayfolk.under.beast.KilnOx;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

/**
 * In a real world with the real core: a camp is given a kiln, and a kiln party of the Legion comes up at the seep
 * nearest to it. Looks at both, breaks one soldier and then the ox, and sees that the core's party goes with them.
 */
public final class KilnPartyClientTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext game) {
        if (!Play.wanted(getClass())) return;
        var builder = game.worldBuilder().setUseConsistentSettings(false).adjustSettings(w -> {
            w.setSeed(System.getenv().getOrDefault("CLAYFOLK_SEEDS", "clay").split(",")[0]);
            w.setGameMode(net.minecraft.client.gui.screens.worldselection.WorldCreationUiState.SelectedGameMode.CREATIVE);
            w.setAllowCommands(true);
        });
        try (TestSingleplayerContext world = builder.create()) {
            game.getInput().resizeWindow(1600, 900);
            TestServerContext server = world.getServer();
            server.runCommand("time set 1000");
            server.runCommand("weather clear");
            server.runCommand("difficulty normal");
            Play.awaitCamps(game, server);
            server.runCommand("execute as @p run clayfolk goto");
            for (int i = 0; server.computeOnServer(s -> Clayfolk.cities().places().isEmpty()); i++) {
                if (i > 200) throw new AssertionError("no camp");
                game.waitTicks(5);
            }
            Site site = server.computeOnServer(s -> Clayfolk.cities().places().getFirst());
            int city = site.city;

            // The camp's kiln.
            server.runCommand("execute as @p at @s run clayfolk kilnparty kiln");
            for (int i = 0; server.computeOnServer(s -> Clayfolk.cities().kilnAt(city) == null); i++) {
                if (i > 200) throw new AssertionError("no kiln: the core says " + server.computeOnServer(s -> Clayfolk.cities().view().cities().get(city).kiln()));
                game.waitTicks(5);
            }
            Vec3 kiln = server.computeOnServer(s -> Clayfolk.cities().kilnAt(city));
            server.runCommand("gamemode spectator @a");
            double way = Math.atan2(site.center.getZ() + 0.5 - kiln.z, site.center.getX() + 0.5 - kiln.x);
            WallClientTest.shoot(game, world, BlockPos.containing(kiln), 5, 2.4, way + 0.2, Vec3.ZERO, "town-with-a-kiln");
            WallClientTest.shoot(game, world, BlockPos.containing(kiln), 1.7, 0.7, way + 0.4, new Vec3(0, 0.3, 0), "town-kiln");

            // The party. It comes up at the open seep nearest the camp, which may be a long way off.
            server.runCommand("gamemode creative @a");
            BlockPos seep = server.computeOnServer(s -> Clayfolk.cities().nearestSeep(site.center.getX(), site.center.getZ(), 6000));
            if (seep == null) throw new AssertionError("no seep within 6,000 blocks of the camp");
            server.runCommand("execute as @p at @s run clayfolk kilnparty");
            server.runCommand(String.format(Locale.ROOT, "tp @a %d 140 %d", seep.getX() + 6, seep.getZ() + 6));
            for (int i = 0; server.computeOnServer(s -> Clayfolk.cities().view().parties().isEmpty()); i++) {
                if (i > 300) throw new AssertionError("the core has no kiln party near the seep at " + seep);
                game.waitTicks(5);
            }
            CoreView.Party party = server.computeOnServer(s -> Clayfolk.cities().view().parties().getFirst());
            Clayfolk.LOG.info("Kiln party client test: party {} of {} for city {}, {} blocks from the camp", party.id(), party.soldiers(), party.to(),
                    (int) Math.hypot(seep.getX() - site.center.getX(), seep.getZ() - site.center.getZ()));
            if (party.to() != city || party.soldiers() != 12) throw new AssertionError("the party is " + party);
            // Down to where it is, so that the land there is loaded and they are shown.
            Vec3 at = server.computeOnServer(s -> Clayfolk.cities().spot(party.x(), party.z()));
            server.runCommand(String.format(Locale.ROOT, "tp @a %.1f 120 %.1f", at.x + 5, at.z + 5));
            for (int i = 0; server.computeOnServer(s -> of(s, party.id()).size()) < 13; i++) {
                if (i > 300) throw new AssertionError("only " + server.computeOnServer(s -> of(s, party.id()).size()) + " of the party are shown");
                game.waitTicks(5);
            }
            game.waitTicks(30);
            server.runCommand("gamemode spectator @a");
            BlockPos ox = server.computeOnServer(s -> of(s, party.id()).stream().filter(KilnOx.class::isInstance).findFirst().orElseThrow().blockPosition());
            WallClientTest.shoot(game, world, ox, 4.5, 2.2, 0.8, Vec3.ZERO, "kiln-party");
            ox = server.computeOnServer(s -> of(s, party.id()).stream().filter(KilnOx.class::isInstance).findFirst().orElseThrow().blockPosition());
            WallClientTest.shoot(game, world, ox, 1.8, 0.7, 2.2, new Vec3(0, 0.2, 0), "kiln-party-close");
            ox = server.computeOnServer(s -> of(s, party.id()).stream().filter(KilnOx.class::isInstance).findFirst().orElseThrow().blockPosition());
            WallClientTest.shoot(game, world, ox, 1.2, 0.45, 4.2, new Vec3(0, 0.25, 0), "kiln-ox");

            // Someone who is there: the party is not shown to one who only watches from afar. One soldier is broken.
            server.runCommand("gamemode creative @a");
            game.waitTicks(40);
            // Whatever the land did to them on their way, the core knows of.
            int before = server.computeOnServer(s -> left(party.id()));
            Clayfolk.LOG.info("Kiln party client test: {} of 12 are left after their walk", before);
            if (before < 10) throw new AssertionError("only " + before + " of 12 are left, and nobody touched them");
            server.runOnServer(s -> of(s, party.id()).stream().filter(Legionary.class::isInstance).findFirst().orElseThrow().kill(s.overworld()));
            for (int i = 0; server.computeOnServer(s -> left(party.id())) != before - 1; i++) {
                if (i > 200) throw new AssertionError("the core's party has " + server.computeOnServer(s -> left(party.id())) + " soldiers after one of " + before + " was broken");
                game.waitTicks(5);
            }
            game.waitTicks(40);
            int shown = server.computeOnServer(s -> (int) of(s, party.id()).stream().filter(Legionary.class::isInstance).count());
            if (shown != before - 1) throw new AssertionError(shown + " soldiers are shown of " + (before - 1));
            // The ox is broken, and they all go.
            server.runOnServer(s -> of(s, party.id()).stream().filter(KilnOx.class::isInstance).findFirst().orElseThrow().kill(s.overworld()));
            for (int i = 0; server.computeOnServer(s -> left(party.id()) >= 0 || !of(s, party.id()).isEmpty()); i++) {
                if (i > 200) throw new AssertionError("with its ox broken the core's party has " + server.computeOnServer(s -> left(party.id())) + " soldiers, and "
                        + server.computeOnServer(s -> of(s, party.id()).size()) + " are shown");
                game.waitTicks(5);
            }

            // Another one, which is left to walk to the camp. That is three days for the 456 blocks.
            server.runCommand("execute as @p run clayfolk goto");
            game.waitTicks(40);
            server.runCommand("execute as @p at @s run clayfolk kilnparty");
            int people = server.computeOnServer(s -> Clayfolk.cities().view().cities().get(city).people());
            for (int day = 0; server.computeOnServer(s -> Clayfolk.cities().kilned == null); day++) {
                if (day > 8) throw new AssertionError("after 8 days no kiln party has reached the camp");
                if (!server.computeOnServer(s -> Clayfolk.cities().skip(1))) throw new AssertionError("the simulation stopped");
                game.waitTicks(40);
            }
            game.waitTicks(40);
            String how = server.computeOnServer(s -> Clayfolk.cities().kilned);
            int after = server.computeOnServer(s -> Clayfolk.cities().view().cities().get(city).people());
            Clayfolk.LOG.info("Kiln party client test: the party that reached the camp: {}. The camp had {} people and has {}", how, people, after);
            if (server.computeOnServer(s -> Clayfolk.cities().paused())) throw new AssertionError("the simulation stopped when the party arrived");
            if (how.startsWith("baked") && after >= people + 6) throw new AssertionError("the camp lost nobody: " + people + " before, " + after + " after");
            server.runCommand("gamemode spectator @a");
            WallClientTest.shoot(game, world, site.center, 6, 3, way + Math.PI + 0.3, Vec3.ZERO, "town-after-a-kiln-party");
        }
        Clayfolk.LOG.info("Kiln party client test passed");
    }

    private static List<Mob> of(MinecraftServer s, int party) {
        List<Mob> out = new java.util.ArrayList<>();
        for (Entity e : s.overworld().getAllEntities()) if (e instanceof Mob m && m.isAlive() && m.entityTags().contains(KilnParties.TAG + party)) out.add(m);
        return out;
    }

    /** How many soldiers the core's party has, or -1 if there is no such party any more. */
    private static int left(int party) {
        return Clayfolk.cities().view().parties().stream().filter(p -> p.id() == party).mapToInt(CoreView.Party::soldiers).findFirst().orElse(-1);
    }

    static ServerPlayer me(MinecraftServer s) {
        return s.getPlayerList().getPlayers().getFirst();
    }
}

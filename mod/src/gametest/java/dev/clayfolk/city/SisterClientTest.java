package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.test.Play;
import dev.clayfolk.towns.Dweller;
import dev.clayfolk.towns.Town;
import dev.clayfolk.towns.Towns;
import dev.clayfolk.under.Travel;
import dev.clayfolk.under.UnderContent;
import java.util.Locale;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * A camp of a real world breaks through. Its sister town is asked for below, takes the camp's word for the player,
 * and is standing by the foot of the door when the player goes down through the camp's own crack.
 */
public final class SisterClientTest implements FabricClientGameTest {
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
            Towns towns = Clayfolk.towns();
            if (!server.computeOnServer(s -> towns.running())) throw new AssertionError("the towns below are not running in a real world");

            // A camp that knows the player for their gifts, and digs through.
            server.runCommand("execute as @p run clayfolk goto");
            server.runCommand("gamemode spectator @a");
            until(200, s -> !Clayfolk.cities().places().isEmpty(), "for a camp");
            int city = server.computeOnServer(s -> Clayfolk.cities().places().getFirst().city);
            int faction = server.computeOnServer(s -> Clayfolk.cities().places().getFirst().faction);
            String me = server.computeOnServer(s -> me(s).getStringUUID());
            server.runOnServer(s -> {
                Clayfolk.cities().join(city, 25);
                for (int i = 0; i < 4; i++) Clayfolk.cities().deed(me(s), city, "gift", 5);
            });
            until(200, s -> Clayfolk.cities().trusts(city) != null && Clayfolk.cities().trusts(city).getOrDefault(me, 0) > 0, "for the camp to think well of a giver");
            int trust = server.computeOnServer(s -> Clayfolk.cities().trusts(city).get(me));
            server.runCommand("execute as @p at @s run clayfolk mine");
            until(60, s -> Clayfolk.cities().mouth(city) != null, "for a mine");
            server.runOnServer(s -> Clayfolk.cities().cityAct("breach", city));
            until(100, s -> Clayfolk.cities().laidSeeps().stream().anyMatch(Seeps.Laid::breach), "for the mine to break through");
            Seeps.Laid breach = server.computeOnServer(s -> Clayfolk.cities().laidSeeps().stream().filter(Seeps.Laid::breach).findFirst().orElseThrow());

            // Its town below is asked for, and hears what the camp thinks.
            until(400, s -> towns.sister(city) >= 0, "for a sister town");
            int sister = server.computeOnServer(s -> towns.sister(city));
            CoreView.Brief b = server.computeOnServer(s -> towns.view().all().stream().filter(x -> x.id() == sister).findFirst().orElseThrow());
            if (b.faction() != faction) throw new AssertionError("a sister town of faction " + b.faction() + " for a camp of " + faction);
            int sx = server.computeOnServer(s -> towns.worldX(b.x())), sz = server.computeOnServer(s -> towns.worldZ(b.z()));
            double far = Math.hypot(sx - breach.crack().getX(), sz - breach.crack().getZ());
            Clayfolk.LOG.info("Sister client test: camp {} of faction {} at {}, its town {} below at {} {}, {} blocks from the foot of the door", city, faction, breach.crack(), sister, sx, sz, (int) far);
            if (far > 80) throw new AssertionError("the sister town is " + (int) far + " blocks from the foot of its door");

            // Down through the camp's own crack.
            server.runCommand("gamemode creative @a");
            server.runOnServer(s -> Travel.down(me(s), breach.crack(), breach.facing()));
            until(100, s -> me(s).level().dimension() == UnderContent.UNDERCLAY, "to be below");
            game.waitTicks(40);
            world.getConnection().waitForChunksRender();
            Vec3 root = server.computeOnServer(s -> me(s).position());
            // Out in the open, not in the dark under the land.
            int sky = server.computeOnServer(s -> me(s).level().getBrightness(net.minecraft.world.level.LightLayer.SKY, me(s).blockPosition().above()));
            int land = server.computeOnServer(s -> new dev.clayfolk.under.Lands(me(s).level().getSeed()).height((int) root.x, (int) root.z));
            Clayfolk.LOG.info("Sister client test: came out at {} where the land is {} high, sky light {}", root, land, sky);
            if (root.y < land - 3 || sky < 8) throw new AssertionError("came out at " + root + " where the land is " + land + " high, sky light " + sky);
            until(400, s -> towns.town(sister) != null, "for the sister town to be founded");
            // A camp that has only just come down has a fire and two shelters, and nothing else yet.
            until(1200, s -> towns.town(sister).lots.size() >= 3 && towns.town(sister).lots.stream().allMatch(Town.Lot::finished), "for the sister town to be built");
            until(400, s -> !towns.people(sister).isEmpty(), "for its people");
            Town t = server.computeOnServer(s -> towns.town(sister));
            Vec3 fire = Vec3.atCenterOf(t.hearth.above());
            // It thinks of the player what the camp above does.
            until(200, s -> towns.view().cities().get(sister) != null && towns.view().cities().get(sister).relations().containsKey(me), "for the sister town to hear of the player");
            int below = server.computeOnServer(s -> towns.view().cities().get(sister).relations().get(me).trust());
            String told = server.computeOnServer(s -> t.lots.size() + " buildings, " + towns.people(sister).size() + " people shown, the fire " + (int) Math.sqrt(t.hearth.distToCenterSqr(root)) + " blocks from where the player came out");
            Clayfolk.LOG.info("Sister client test: trusted {} above and {} below. {}", trust, below, told);
            if (Math.abs(below - trust) > 3) throw new AssertionError("trusted " + trust + " above and " + below + " below");
            Dweller one = server.computeOnServer(s -> towns.people(sister).getFirst());
            if (one.getFaction() != faction) throw new AssertionError("its people are of faction " + one.getFaction());
            // Nothing was built over the way back up.
            if (!server.computeOnServer(s -> me(s).level().getBlockState(BlockPos.containing(root)).isAir())) throw new AssertionError("something was built where the player came out");

            look(root.add(0, 0.2, 0), fire);
            shot("sister-from-the-door");
            Vec3 back = root.subtract(fire).multiply(1, 0, 1).normalize();
            look(root.add(back.scale(6)).add(0, 12, 0), fire);
            shot("sister-door-and-town");
            look(fire.add(back.scale(-20)).add(0, 24, 0), fire);
            shot("sister-from-above");
            Vec3 someone = server.computeOnServer(s -> towns.people(sister).stream().min(java.util.Comparator.comparingDouble(d -> d.distanceToSqr(fire))).orElseThrow().position());
            Vec3 aside = fire.subtract(someone).multiply(1, 0, 1).normalize();
            look(someone.add(aside.scale(3)).add(0, 0.4, 0), someone.add(0, 1.3, 0));
            shot("sister-person");
        }
        Clayfolk.LOG.info("Sister client test passed");
    }

    private static ServerPlayer me(MinecraftServer s) {
        return s.getPlayerList().getPlayers().getFirst();
    }

    private void look(Vec3 from, Vec3 at) {
        server.runCommand(String.format(Locale.ROOT, "execute as @a at @s run tp @s %.2f %.2f %.2f facing %.2f %.2f %.2f", from.x, from.y, from.z, at.x, at.y, at.z));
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
        throw new AssertionError("waited in vain " + what + ": " + server.computeOnServer(s -> Clayfolk.towns().describe(me(s)) + " / " + Clayfolk.cities().describe()));
    }
}

package dev.clayfolk.towns;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.city.CoreView;
import dev.clayfolk.test.Play;
import java.util.Locale;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** Goes to a town below in a real game, waits for it to be built, and takes pictures of it, its people and the inside of a home. */
public final class TownClientTest implements FabricClientGameTest {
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
            // Some weeks pass down there before anyone comes.
            int days = Integer.parseInt(System.getenv().getOrDefault("CLAYFOLK_DAYS", "45"));
            server.runCommand("clayfolk below skip " + days);
            until(600, s -> towns.behind() == 0, "for " + days + " days to pass below");
            game.waitTicks(30);
            // The biggest town there is.
            CoreView.Brief b = server.computeOnServer(s -> towns.view().all().stream().filter(CoreView.Brief::alive).max(java.util.Comparator.comparingInt(CoreView.Brief::people)).orElseThrow());
            int x = server.computeOnServer(s -> towns.worldX(b.x())), z = server.computeOnServer(s -> towns.worldZ(b.z()));
            Clayfolk.LOG.info("Town client test: town {} of {} people at {} {}, day {}", b.id(), b.people(), x, z, server.computeOnServer(s -> towns.day()));
            server.runCommand(String.format("execute in clayfolk:underclay run tp @a %d 140 %d", x, z));
            game.waitTicks(40);
            until(400, s -> towns.town(b.id()) != null, "for the town to be founded");
            // Built as far as it will be from here: a big town reaches further than a player standing in it can see.
            long[] last = {-1, 0};
            until(2400, s -> {
                long built = towns.town(b.id()).built();
                last[1] = built == last[0] ? last[1] + 1 : 0;
                last[0] = built;
                return built > 0 && last[1] > 30;
            }, "for the town to be built");
            until(400, s -> towns.people(b.id()).size() >= 6, "for its people");
            Town t = server.computeOnServer(s -> towns.town(b.id()));
            String told = server.computeOnServer(s -> {
                CoreView.City c = towns.view().cities().get(b.id());
                return t.lots.stream().filter(Town.Lot::finished).count() + " of " + t.lots.size() + " buildings finished, " + t.built() + " blocks for " + c.shown() + " owed, " + towns.people(b.id()).size() + " of " + c.people() + " people shown, stage " + c.stage()
                        + ", " + String.format(Locale.ROOT, "%.2f", towns.cost()) + " ms a tick";
            });
            Clayfolk.LOG.info("Town client test: {}", told);
            Vec3 fire = Vec3.atCenterOf(t.hearth.above());
            int reach = server.computeOnServer(s -> t.reach());

            look(fire.add(reach * 0.5, 34, reach * 0.5), fire);
            shot("town-from-above");
            look(fire.add(-reach * 0.45, 20, reach * 0.3), fire);
            shot("town-from-the-side");
            look(fire.add(5, 1.2, 6), fire.add(0, 1, 0));
            shot("town-square");
            Town.Lot home = t.lots.stream().filter(l -> l.finished() && l.home()).findFirst().orElseThrow();
            Vec3 step = Vec3.atBottomCenterOf(home.doorstep()), bed = Vec3.atBottomCenterOf(home.bedside());
            look(step.add((fire.x - step.x) * 0.6, 1, (fire.z - step.z) * 0.6), step.add(0, 1.5, 0));
            shot("town-home");
            // Inside, from just within the door and from beside the bed. As a ghost, so that nothing is pushed about.
            server.runCommand("gamemode spectator @a");
            Vec3 in = bed.subtract(step).normalize();
            look(step.add(in.scale(1.6)).add(0, 0.3, 0), bed.add(0, 1.2, 0));
            shot("town-home-inside");
            look(bed.add(in.scale(0.3)).add(0, 0.3, 0), step.add(0, 1.4, 0));
            shot("town-home-to-the-door");
            server.runCommand("gamemode creative @a");
            for (String kind : new String[] {"teapot", "wheel", "coil", "urn", "stall", "shelter"}) {
                Town.Lot l = t.lots.stream().filter(k -> k.plan.equals(kind) && k.finished()).findFirst().orElse(null);
                if (l == null) continue;
                Vec3 door = Vec3.atBottomCenterOf(l.doorstep());
                Vec3 middle = Vec3.atCenterOf(l.corner.offset(l.plan().across(l.turns) / 2, l.plan().height() / 2, l.plan().along(l.turns) / 2));
                Vec3 out = door.subtract(middle).multiply(1, 0, 1).normalize();
                look(door.add(out.scale(12)).add(out.z * 6, 4, -out.x * 6), middle);
                shot("town-" + kind);
            }
            // Those who keep the stall, the potter's and the inn, at their posts. The one at the stall holds up what they want for what is on the mat.
            for (String kind : new String[] {"stall", "wheel", "teapot"}) {
                Town.Lot l = t.lots.stream().filter(k -> k.plan.equals(kind) && k.finished()).findFirst().orElse(null);
                if (l == null) continue;
                Vec3 post = Vec3.atBottomCenterOf(l.post()), door = Vec3.atBottomCenterOf(l.doorstep());
                until(600, s -> towns.people(b.id()).stream().anyMatch(d -> d.lot() == l && d.position().distanceTo(post) < 1.5), "for someone to keep the " + kind);
                Vec3 inward = post.subtract(door).multiply(1, 0, 1).normalize();
                if (kind.equals("stall")) {
                    look(post.subtract(inward.scale(5.5)).add(0, 0.6, 0), post.add(0, 0.8, 0));
                    game.waitTicks(30);
                } else {
                    server.runCommand("gamemode spectator @a");
                    look(door.add(inward.scale(1.2)).add(0, 0.3, 0), post.add(0, 1.2, 0));
                    if (kind.equals("wheel")) {
                        // Ask the potter what a clay person costs.
                        server.runOnServer(s -> towns.people(b.id()).stream().filter(d -> d.lot() == l).findFirst().orElseThrow().interact(me(s), net.minecraft.world.InteractionHand.MAIN_HAND, post));
                        game.waitTicks(5);
                    } else {
                        server.runOnServer(s -> {
                            Dweller host = towns.people(b.id()).stream().filter(d -> d.lot() == l).findFirst().orElseThrow();
                            host.interact(me(s), net.minecraft.world.InteractionHand.MAIN_HAND, post);
                        });
                        game.waitTicks(5);
                    }
                }
                shot("town-keeper-" + kind);
                server.runCommand("gamemode creative @a");
            }
            // Its people: whoever is nearest the fire, from the fire.
            Vec3 someone = server.computeOnServer(s -> towns.people(b.id()).stream().min(java.util.Comparator.comparingDouble(d -> d.distanceToSqr(fire))).orElseThrow().position());
            Vec3 back = fire.subtract(someone).multiply(1, 0, 1).normalize();
            look(someone.add(back.scale(3)).add(0, 0.4, 0), someone.add(0, 1.3, 0));
            shot("town-person");
            look(fire.add(0, 16, 0), fire.add(3, 0, 3));
            shot("town-people-from-above");
            // And at night, when the lights are on.
            server.runCommand("time set 18000");
            look(fire.add(reach * 0.5, 30, -reach * 0.5), fire);
            game.waitTicks(40);
            shot("town-at-night");
        }
        Clayfolk.LOG.info("Town client test passed");
    }

    private static ServerPlayer me(MinecraftServer s) {
        return s.getPlayerList().getPlayers().getFirst();
    }

    /** Stands with their feet at one place and looks at another. */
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
        throw new AssertionError("waited in vain " + what + ": " + server.computeOnServer(s -> Clayfolk.towns().describe(me(s))));
    }
}

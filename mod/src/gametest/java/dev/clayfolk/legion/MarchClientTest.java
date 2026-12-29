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

/** Goes to a drying tower in a real game and takes pictures of it, then to a town, and watches the Legion march on it. */
public final class MarchClientTest implements FabricClientGameTest {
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
            dev.clayfolk.towns.Towns towns = Clayfolk.towns();
            server.runCommand("clayfolk below skip 45");
            until(600, s -> towns.behind() == 0, "for 45 days to pass below");

            // The nearest drying tower to the middle of the map.
            server.runCommand("execute as @p run clayfolk below tower");
            game.waitTicks(40);
            until(600, s -> Towers.all(below(s)).stream().anyMatch(Tower::built), "for a tower to be put up");
            Tower t = server.computeOnServer(s -> Towers.all(below(s)).stream().filter(Tower::built).findFirst().orElseThrow());
            until(400, s -> Towers.guards(below(s), t).size() >= Towers.GUARDS, "for the guards of the tower");
            Vec3 fire = Vec3.atCenterOf(t.fire());
            server.runCommand("gamemode spectator @a");
            eyes(fire.add(16, 9, 20), fire.add(0, 5, 0));
            // The smoke takes a while to come out at the top.
            game.waitTicks(240);
            shot("tower");
            eyes(fire.add(-22, 26, -14), fire.add(0, 2, 0));
            shot("tower-from-above");
            eyes(fire.add(4.5, 1.2, 0.5), fire);
            shot("tower-fire");
            eyes(fire.add(0, 60, 80), fire.add(0, 20, 0));
            shot("tower-from-afar");
            Clayfolk.LOG.info("March client test: the tower at {} has {} guards", t.at, server.computeOnServer(s -> Towers.guards(below(s), t).size()));
            server.runCommand("gamemode creative @a");

            // The biggest town, and a tower two hundred blocks from it that sends a march.
            dev.clayfolk.city.CoreView.Brief b = server.computeOnServer(s -> towns.view().all().stream().filter(dev.clayfolk.city.CoreView.Brief::alive)
                    .max(java.util.Comparator.comparingInt(dev.clayfolk.city.CoreView.Brief::people)).orElseThrow());
            int x = server.computeOnServer(s -> towns.worldX(b.x())), z = server.computeOnServer(s -> towns.worldZ(b.z()));
            server.runCommand(String.format("execute in clayfolk:underclay run tp @a %d 140 %d", x, z));
            game.waitTicks(40);
            until(400, s -> towns.town(b.id()) != null, "for the town to be founded");
            long[] last = {-1, 0};
            until(2400, s -> {
                long built = towns.town(b.id()).built();
                last[1] = built == last[0] ? last[1] + 1 : 0;
                last[0] = built;
                return built > 0 && last[1] > 30;
            }, "for the town to be built");
            until(400, s -> towns.people(b.id()).size() >= 6, "for its people");
            dev.clayfolk.towns.Town town = server.computeOnServer(s -> towns.town(b.id()));
            Vec3 hearth = Vec3.atCenterOf(town.hearth.above());
            int reach = server.computeOnServer(s -> town.reach());
            server.runCommand(String.format(Locale.ROOT, "execute as @a at @s run tp @s %.2f %.2f %.2f", hearth.x + 3, hearth.y, hearth.z));
            game.waitTicks(10);
            boolean out = server.computeOnServer(s -> Towers.march(below(s), Towers.found(below(s), town.hearth.offset(-200, 0, 0)), below(s).getGameTime()));
            if (!out) throw new AssertionError("no march set out for the town");
            server.runCommand("gamemode spectator @a");
            eyes(hearth.add(-reach - 8, 12, 14), hearth.add(-reach - 26, 0, 0));
            shot("march-sets-out");
            // They walk in, each takes somebody, and they lead them off.
            eyes(hearth.add(-reach * 0.5, 16, reach * 0.5), hearth);
            until(600, s -> below(s).getEntitiesOfClass(Legionary.class, new net.minecraft.world.phys.AABB(town.hearth).inflate(reach + 60), Legionary::leading).size() >= 2, "for two of the town to be taken");
            List<Double> taker = server.computeOnServer(s -> below(s).getEntitiesOfClass(Legionary.class, new net.minecraft.world.phys.AABB(town.hearth).inflate(reach + 60), Legionary::leading)
                    .stream().findFirst().map(l -> List.of(l.getX(), l.getY(), l.getZ())).orElseThrow());
            Vec3 c = new Vec3(taker.get(0), taker.get(1), taker.get(2));
            eyes(c.add(1.5, 8, 4), c.add(0, 1, 0));
            shot("march-leads-one-off");
            eyes(hearth.add(-reach * 0.5, 22, reach * 0.6), hearth.add(-reach * 0.5, 0, 0));
            game.waitTicks(60);
            shot("march-from-above");
            Clayfolk.LOG.info("March client test: {} of the Legion in town, {} lead somebody", server.computeOnServer(s -> below(s).getEntitiesOfClass(Legionary.class, new net.minecraft.world.phys.AABB(town.hearth).inflate(reach + 60)).size()),
                    server.computeOnServer(s -> below(s).getEntitiesOfClass(Legionary.class, new net.minecraft.world.phys.AABB(town.hearth).inflate(reach + 60), Legionary::leading).size()));
            // Left alone, they are gone with those they took.
            long from = server.computeOnServer(s -> below(s).getGameTime());
            until(1200, s -> below(s).getEntitiesOfClass(Legionary.class, new net.minecraft.world.phys.AABB(town.hearth).inflate(reach + 60), l -> l.city() >= 0).isEmpty(), "for the march to leave");
            Clayfolk.LOG.info("March client test: the march was gone {} ticks later", server.computeOnServer(s -> below(s).getGameTime()) - from);
        }
        Clayfolk.LOG.info("MarchClientTest passed");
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

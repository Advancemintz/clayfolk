package dev.clayfolk.test;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.city.Ring;
import dev.clayfolk.city.Site;
import dev.clayfolk.city.Wall;
import dev.clayfolk.mini.MiniContent;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/** Takes pictures of each kind of wall and of the clay giants, on open ground. */
public final class WallClientTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext game) {
        if (!Play.wanted(getClass())) return;
        try (TestSingleplayerContext world = game.worldBuilder().create()) {
            game.getInput().resizeWindow(1600, 900);
            var server = world.getServer();
            server.runCommand("time set 1000");
            Play.awaitCamps(game, server);
            server.runCommand("execute as @p run clayfolk goto");
            for (int i = 0; server.computeOnServer(s -> Clayfolk.cities().places().isEmpty()); i++) {
                if (i > 200) throw new AssertionError("no camp: " + server.computeOnServer(s -> Clayfolk.cities().describe()));
                game.waitTicks(5);
            }
            Site site = server.computeOnServer(s -> Clayfolk.cities().places().getFirst());
            BlockPos c = site.center;
            server.runCommand("gamemode spectator @a");
            for (String kind : new String[] {"fence", "earth", "stone", "great"}) {
                server.runCommand("execute as @p at @s run clayfolk wall " + kind);
                int tier = java.util.List.of("fence", "earth", "stone", "great").indexOf(kind) + 1;
                for (int i = 0; !server.computeOnServer(s -> done(site, tier)); i++) {
                    if (i > 200) throw new AssertionError("the " + kind + " wall never got finished: " + server.computeOnServer(s -> state(site)));
                    game.waitTicks(5);
                }
                Clayfolk.LOG.info("Photographing the {} wall of {}", kind, site.name());
                double out = site.ring().radius;
                shoot(game, world, c, out + 8, 12, 0.9, new Vec3(0, 0, 0), "wall-" + kind);
                shoot(game, world, c, out + 5, 2.5, 0.2, new Vec3(out, 0.5, 0), "wall-" + kind + "-gate");
            }
            mend(game, world, site);
            // Giants are only at home to someone they can see.
            server.runCommand("gamemode creative @a");
            server.runCommand("execute as @p at @s run clayfolk giant golem");
            server.runCommand("execute as @p at @s run clayfolk giant brute");
            game.waitTicks(60);
            shoot(game, world, c, 9, 0, 0.6, new Vec3(0, 1, 0), "giants");
            server.runCommand("clayfolk skip 6");
            server.runCommand("execute as @p at @s run clayfolk wall long");
            game.waitTicks(200);
            server.runCommand("gamemode spectator @a");
            // Look along whichever long wall there is.
            double way = server.computeOnServer(s -> {
                var w = Clayfolk.cities().seen().longWalls();
                if (w.isEmpty()) throw new AssertionError("no long wall");
                return Math.atan2(w.getFirst().z1() - w.getFirst().z0(), w.getFirst().x1() - w.getFirst().x0());
            });
            Vec3 along = new Vec3(Math.cos(way), 0, Math.sin(way));
            shoot(game, world, c, 12, 24, way + Math.PI, along.scale(50), "wall-long");
            Vec3 gate = server.computeOnServer(s -> Clayfolk.cities().longGate(Vec3.atBottomCenterOf(c)));
            if (gate == null) throw new AssertionError("no gate in the long wall");
            BlockPos at = BlockPos.containing(gate);
            shoot(game, world, at, 5, 3, way + Math.PI / 2 + 0.5, new Vec3(0, 0.5, 0), "wall-long-gate");
            mendLong(game, world, site, at, way);
            // Players are let through.
            server.runCommand("gamemode creative @a");
            shoot(game, world, at, 2, 1, way + Math.PI / 2 + 0.3, new Vec3(0, 0.3, 0), "wall-long-gate-open");
            String said = server.computeOnServer(s -> Clayfolk.cities().describe());
            Clayfolk.LOG.info("Walls: {}", said);
        }
        Clayfolk.LOG.info("Wall client test passed");
    }

    /** A hole costs them something, and is filled once they have brought it. */
    private static void mend(ClientGameTestContext game, TestSingleplayerContext world, Site site) {
        var server = world.getServer();
        BlockPos c = site.center;
        Ring r = site.ring();
        List<BlockPos> hit = r.columns.stream().filter(k -> !k.gate()).map(Wall.Column::pos).sorted(java.util.Comparator.comparingDouble(p -> p.distToCenterSqr(c.getX() + r.radius, c.getY(), c.getZ() + 8))).limit(3).toList();
        server.runOnServer(s -> hit.forEach(p -> {
            for (int up = 0; up < 8; up++) if (s.overworld().getBlockState(p.above(up)).is(MiniContent.MINI_BLOCK)) s.overworld().removeBlock(p.above(up), false);
        }));
        Vec3 at = Vec3.atLowerCornerOf(hit.getFirst().subtract(c));
        double way = Math.atan2(at.z, at.x), far = Math.hypot(at.x, at.z);
        await(game, server, () -> site.ring() != null && broken(site) >= hit.size() * 50, site, "the core never heard of the hole");
        long most = server.computeOnServer(s -> broken(site));
        shoot(game, world, c, far + 7, 5, way, at, "wall-hole");
        // One at a time, and each is about a column.
        server.runOnServer(s -> {
            Clayfolk.cities().join(site.city, 20); // a camp alone is slow
            for (int i = 0; i < 4; i++) Clayfolk.cities().offer(s.getPlayerList().getPlayers().getFirst(), c, new ItemStack(Items.COBBLESTONE));
        });
        await(game, server, () -> broken(site) == 0 && hit.stream().noneMatch(p -> server.computeOnServer(s -> s.overworld().getBlockState(p).isAir())), site, "nobody mended the hole");
        shoot(game, world, c, far + 7, 5, way, at, "wall-mended");
        Clayfolk.LOG.info("A hole of {} columns was {} pieces, and is mended", hit.size(), most);
    }

    /** The same beside the gate of a long wall. */
    private static void mendLong(ClientGameTestContext game, TestSingleplayerContext world, Site site, BlockPos gate, double way) {
        var server = world.getServer();
        List<BlockPos> hit = server.computeOnServer(s -> BlockPos.betweenClosedStream(gate.offset(-7, -3, -7), gate.offset(7, 5, 7)).map(BlockPos::immutable)
                .filter(p -> dev.clayfolk.mini.MiniBlock.part(s.overworld().getBlockState(p)) == dev.clayfolk.mini.MiniBlock.Part.WALL && p.distManhattan(gate) < 6).toList());
        if (hit.size() < 4) throw new AssertionError("no wall beside the gate: " + hit);
        server.runOnServer(s -> hit.forEach(p -> s.overworld().removeBlock(p, false)));
        java.util.function.LongSupplier broken = () -> Clayfolk.cities().seen().longWalls().stream().mapToLong(dev.clayfolk.city.CoreView.LongWall::broken).sum();
        await(game, server, () -> server.computeOnServer(s -> broken.getAsLong()) > 12, site, "the core never heard of the hole in the long wall");
        shoot(game, world, gate, 5, 3, way + Math.PI / 2 + 0.5, new Vec3(0, 0.5, 0), "wall-long-hole");
        long most = server.computeOnServer(s -> broken.getAsLong());
        server.runOnServer(s -> {
            for (int i = 0; i < 6; i++) Clayfolk.cities().offer(s.getPlayerList().getPlayers().getFirst(), site.center, new ItemStack(Items.COBBLESTONE));
        });
        // Homes come first, and a village has plenty of those to build.
        for (int days = 0; days < 12 && server.computeOnServer(s -> broken.getAsLong()) > 0; days++) {
            server.runCommand("clayfolk skip 1");
            game.waitTicks(60);
        }
        await(game, server, () -> server.computeOnServer(s -> broken.getAsLong() == 0 && hit.stream().noneMatch(p -> s.overworld().getBlockState(p).isAir())), site, "nobody mended the long wall");
        shoot(game, world, gate, 5, 3, way + Math.PI / 2 + 0.5, new Vec3(0, 0.5, 0), "wall-long-mended");
        Clayfolk.LOG.info("A hole of {} blocks in a long wall was {} pieces or more, and is mended", hit.size(), most);
    }

    private static long broken(Site s) {
        var c = Clayfolk.cities().seen().cities().get(s.city);
        return c == null ? -1 : c.wall().broken();
    }

    private static void await(ClientGameTestContext game, net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext server, java.util.function.BooleanSupplier done, Site site, String otherwise) {
        for (int i = 0; !done.getAsBoolean(); i++) {
            if (i > 600) throw new AssertionError(otherwise + ": " + server.computeOnServer(s -> state(site)));
            game.waitTicks(10);
        }
    }

    private static String state(Site s) {
        Ring r = s.ring();
        var c = Clayfolk.cities().seen().cities().get(s.city);
        return (r == null ? "no ring" : "ring " + r.tier + ", " + r.standing() + " of " + r.columns.size()) + ", ruin " + s.ruin + ", core " + (c == null ? "silent" : c.wall());
    }

    private static boolean done(Site s, int tier) {
        Ring r = s.ring();
        return r != null && r.tier == tier && r.finished() && s.rings.size() == 1;
    }

    /** From {@code away} blocks out in direction {@code way}, above the ground there, looking at a point near the fire. */
    public static void shoot(ClientGameTestContext game, TestSingleplayerContext world, BlockPos c, double away, double up, double way, Vec3 at, String name) {
        Vec3 look = Vec3.atBottomCenterOf(c).add(at);
        double x = c.getX() + 0.5 + Math.cos(way) * away, z = c.getZ() + 0.5 + Math.sin(way) * away;
        double y = world.getServer().computeOnServer(s -> Math.max(c.getY(), s.overworld().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) x, (int) z)) + up);
        Vec3 d = look.subtract(x, y, z);
        double yaw = Math.toDegrees(Math.atan2(d.z, d.x)) - 90, pitch = -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z)));
        world.getServer().runCommand(String.format(java.util.Locale.ROOT, "tp @a %.2f %.2f %.2f %.1f %.1f", x, up == 0 ? y : y - 1.62, z, yaw, pitch));
        game.waitTicks(40);
        world.getConnection().waitForChunksRender();
        game.getInput().pressKey(o -> o.keyToggleGui);
        game.waitTicks(2);
        game.takeScreenshot(name);
        game.getInput().pressKey(o -> o.keyToggleGui);
        game.waitTicks(1);
    }
}

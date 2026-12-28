package dev.clayfolk.city;

import com.google.gson.JsonParser;
import dev.clayfolk.Clayfolk;
import dev.clayfolk.folk.SoldierMob;
import dev.clayfolk.test.Play;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Takes pictures of gates and of each kind of raid on a walled city, played out as in a real game. */
public final class SiegeClientTest implements FabricClientGameTest {
    private ClientGameTestContext game;
    private TestSingleplayerContext world;
    private Site site;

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
            until(200, () -> !Clayfolk.cities().places().isEmpty(), "a camp");
            site = server.computeOnServer(s -> Clayfolk.cities().places().getFirst());
            server.runCommand("gamemode spectator @a");
            for (int tier : new int[] {Wall.FENCE, Wall.STONE, Wall.GREAT}) {
                server.runCommand("execute as @p at @s run clayfolk wall " + (tier == 1 ? "fence" : tier == 3 ? "stone" : "great"));
                until(300, () -> site.ring() != null && site.ring().tier == tier && site.ring().finished() && site.rings.size() == 1, "a wall of kind " + tier);
                game.waitTicks(40);
                look(6, 2.2, 3, "gate-" + tier + "-shut");
                SoldierMob m = server.computeOnServer(s -> SoldierMob.send(s.overworld(), at(2), SoldierMob.Role.SCOUT, site.faction, site.city, false));
                server.runOnServer(s -> m.post = at(1));
                game.waitTicks(25);
                look(6, 2.2, 3, "gate-" + tier + "-open");
                server.runOnServer(s -> m.discard());
            }
            raid("gate", true, false, 90, 130, 175);
            raid("gate", false, false, 170);
            raid("wall", true, false, 90, 170);
            raid("gift", true, true, 40, 150, 200, 265);
            raid("gift", false, false, 100);
            raid("guests", true, true, 50, 110);
            String arms = ",\"arms\":[[25,25,25,25],[30,20,40,10]]";
            raid("ladder", true, false, arms + ",\"engine\":\"ladder\"", 45, 100, 150, 175);
            raid("ladder", false, false, arms + ",\"engine\":\"ladder\"", 132);
            raid("catapult", true, false, arms + ",\"engine\":\"catapult\"", 30, 56, 101, 180);
            raid("catapult", false, false, arms + ",\"engine\":\"catapult\",\"wrecked\":true", 54, 62);
            raid("fuse", true, false, arms + ",\"fusers\":6,\"through\":5", 20, 45, 60);
            ride = List.of(Critter.SPIDER, Critter.FROG, Critter.BEE);
            raid("gate", true, false, 60, 135, 145, 152, 160);
            ride = List.of(Critter.SILVERFISH, Critter.CAT);
            raid("wall", true, false, 140, 150, 165);
        }
        Clayfolk.LOG.info("Siege client test passed");
    }

    /** One raid from start to finish, with pictures at these ticks. */
    private void raid(String way, boolean won, boolean fooled, int... shots) {
        raid(way, won, fooled, "", shots);
    }

    /** What the raiders ride. */
    private List<Critter> ride = List.of();

    private void raid(String way, boolean won, boolean fooled, String more, int... shots) {
        var server = world.getServer();
        until(600, () -> !site.siege && site.ring().finished() && site.ring().gates().stream().allMatch(g -> g.columns.stream()
                .allMatch(i -> Wall.isGate(server().getBlockState(site.ring().columns.get(i).pos())))), "the wall was whole again");
        server.runCommand("time set 2000");
        Vec3 out = server.computeOnServer(s -> at(1).subtract(at(0)));
        server.runOnServer(s -> Clayfolk.cities().director().riding(site.city, ride));
        server.runOnServer(s -> Clayfolk.cities().director().battle(site, JsonParser.parseString("{\"from\":null,\"attackers\":6,\"defenders\":6,\"attacking_golems\":[],\"defending_golems\":[],\"way\":\""
                + way + "\",\"won\":" + won + ",\"fooled\":" + fooled + more + "}").getAsJsonObject()));
        if (!server.computeOnServer(s -> site.siege)) throw new AssertionError("no siege");
        int t = 0;
        String name = (ride.isEmpty() ? "siege-" : "siege-riders-") + way + (won ? "" : "-fails");
        for (int shot : shots) {
            game.waitTicks(Math.max(1, shot - t - 6));
            t = shot;
            // The raiders choose the gate, so follow them.
            Vec3 mid = server.computeOnServer(s -> {
                List<Vec3> all = new java.util.ArrayList<>();
                if (site.cart != null) all.add(site.cart);
                s.overworld().getEntitiesOfClass(net.minecraft.world.entity.Display.class, new AABB(site.center).inflate(50, 20, 50)).forEach(d -> all.add(d.position()));
                if (all.isEmpty()) s.overworld().getEntitiesOfClass(SoldierMob.class, new AABB(site.center).inflate(50, 20, 50), m -> m.city == -2 && m.isAlive()).forEach(m -> all.add(m.position()));
                return all.isEmpty() ? at(0) : all.stream().reduce(Vec3.ZERO, Vec3::add).scale(1.0 / all.size());
            });
            Vec3 o = mid.subtract(Vec3.atBottomCenterOf(site.center)).multiply(1, 0, 1).normalize();
            view(mid.add(o.scale(4.5)).add(-o.z * 5, 3.5, o.x * 5), mid.add(0, 0.4, 0), name + "-" + shot, 3);
        }
        until(400, () -> !site.siege, way + " ended");
        long left = server.computeOnServer(s -> (long) s.overworld().getEntitiesOfClass(net.minecraft.world.entity.Display.class, new AABB(site.center).inflate(50, 20, 50)).size());
        if (left > 0) throw new AssertionError("the horse or an engine is still there");
        Clayfolk.LOG.info("Siege by {} {} done", way, out);
    }

    private net.minecraft.server.level.ServerLevel server() {
        return Clayfolk.cities().level();
    }

    /** A spot this far outside the first gate. */
    private Vec3 at(double far) {
        Ring r = site.ring();
        var g = r.gates().getFirst();
        Vec3 sum = Vec3.ZERO;
        for (int i : g.columns) sum = sum.add(Vec3.atBottomCenterOf(r.columns.get(i).pos()));
        Vec3 mid = sum.scale(1.0 / g.columns.size());
        Vec3 out = mid.subtract(Vec3.atBottomCenterOf(site.center)).multiply(1, 0, 1).normalize();
        Vec3 p = mid.add(out.scale(far));
        return new Vec3(p.x, Ground.top(server(), (int) Math.floor(p.x), (int) Math.floor(p.z)), p.z);
    }

    private void look(double far, double up, double side, String name) {
        Vec3 mid = world.getServer().computeOnServer(s -> at(0)), from = world.getServer().computeOnServer(s -> at(1)).subtract(mid).multiply(1, 0, 1);
        view(mid.add(from.scale(far)).add(-from.z * side, up, from.x * side), mid.add(0, 0.5, 0), name, 15);
    }

    private void view(Vec3 eye, Vec3 to, String name, int wait) {
        double y = world.getServer().computeOnServer(s -> Math.max(eye.y, s.overworld().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(eye.x), (int) Math.floor(eye.z)) + 1.0));
        Vec3 d = to.subtract(eye.x, y, eye.z);
        double yaw = Math.toDegrees(Math.atan2(d.z, d.x)) - 90, pitch = -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z)));
        world.getServer().runCommand(String.format(java.util.Locale.ROOT, "tp @a %.2f %.2f %.2f %.1f %.1f", eye.x, y - 1.62, eye.z, yaw, pitch));
        game.waitTicks(wait);
        game.takeScreenshot(name);
    }

    private void until(int fives, java.util.function.BooleanSupplier done, String what) {
        for (int i = 0; !world.getServer().computeOnServer(s -> done.getAsBoolean()); i++) {
            if (i > fives) throw new AssertionError("never got: " + what);
            game.waitTicks(5);
        }
    }
}

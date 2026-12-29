package dev.clayfolk.test;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.city.CoreView;
import dev.clayfolk.city.ShoulderTests;
import dev.clayfolk.city.Site;
import dev.clayfolk.folk.GolemMob;
import dev.clayfolk.folk.GolemMob.Kind;
import dev.clayfolk.folk.Shoulders;
import dev.clayfolk.folk.SoldierMob;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Archers up on giants, and a ride around a town on the shoulder of its colossus. */
public final class ShoulderClientTest extends Play {
    private static final int FLOOR = -60, Z = 1100;

    @Override
    public void runTest(ClientGameTestContext context) {
        if (!wanted(getClass())) return;
        game = context;
        try (TestSingleplayerContext w = game.worldBuilder().create()) {
            world = w;
            game.getInput().resizeWindow(1600, 900);
            run("gamerule spawn_mobs false");
            run("gamerule send_command_feedback false");
            run("time set 3000");
            archers();
            ride();
        }
        Clayfolk.LOG.info("Shoulder client test passed");
    }

    private void archers() {
        run("gamemode survival @a");
        run("effect give @p resistance 120 4 true");
        tp(1.5, FLOOR, Z + 13, 180, -5);
        game.waitTicks(20);
        world.getServer().runOnServer(s -> {
            Player p = s.getPlayerList().getPlayers().getFirst();
            for (int i = 0; i < 2; i++) {
                GolemMob g = GolemMob.send(s.overworld(), new Vec3(i * 6 - 2, FLOOR, Z), i == 0 ? Kind.GOLEM : Kind.COLOSSUS, 3, -9, 400, 400);
                g.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED).setBaseValue(0);
                List<SoldierMob> men = new ArrayList<>();
                for (int k = 0; k < 4; k++) men.add(SoldierMob.send(s.overworld(), g.position().add(k * 0.6 - 1, 0, 2.5), SoldierMob.Role.ARCHER, 3, -9, false));
                g.fight(List.of(p), 2000);
                Shoulders.board(g, men);
                men.forEach(m -> m.fight(p));
                if (i == 0) men.stream().filter(m -> !m.isPassenger()).forEach(SoldierMob::discard);
            }
        });
        game.waitTicks(50);
        picture("shoulder-archers");
        run("kill @e[type=clayfolk:golem]");
        run("kill @e[type=clayfolk:colossus]");
        run("kill @e[type=clayfolk:soldier]");
    }

    private void ride() {
        run("gamemode creative @a");
        awaitCamps(game, world.getServer());
        run("execute as @p run clayfolk goto");
        waitFor(600, () -> cities(x -> !x.places().isEmpty()), "a camp appeared");
        Site site = cities(x -> x.places().getFirst());
        tp(site.center.getX() + 0.5, site.center.getY() + 8, site.center.getZ() + 20, 180, 25);
        run("execute at @p run clayfolk grow 1");
        waitFor(400, () -> view(site) != null && view(site).stage() == 4, "it became a city");
        int[] up = {0, 0};
        waitFor(6000, () -> {
            int now = cities(x -> site.piecesUp());
            up[1] = now == up[0] ? up[1] + 1 : 0;
            up[0] = now;
            game.waitTicks(20);
            return up[1] > 4;
        }, "the town was built");
        run("execute at @p run clayfolk giant colossus");
        waitFor(1200, () -> guard(site) != null, "it stands in its city");
        GolemMob m = guard(site);
        run("gamemode survival @a");
        run("effect clear @a");
        Vec3 at = server(p -> m.position());
        tp(at.x + 3, at.y, at.z, 90, -20);
        world.getServer().runOnServer(s -> m.interact(s.getPlayerList().getPlayers().getFirst(), InteractionHand.MAIN_HAND, Vec3.ZERO));
        check(server(p -> !p.isPassenger()), "it took a stranger up");
        world.getServer().runOnServer(s -> {
            for (int i = 0; i < 8; i++) Clayfolk.cities().deed(s.getPlayerList().getPlayers().getFirst(), site.city, "guard", 1);
        });
        waitFor(200, () -> server(p -> Clayfolk.cities().isFriend(p, site.city)), "they came to like the player");
        // With a real click this time.
        Vec3 near = server(p -> m.position());
        tp(near.x + 3, near.y, near.z, 90, 0);
        press(1);
        waitFor(60, () -> server(p -> p.getVehicle() == m), "it took a friend up");
        int before = cities(x -> site.piecesUp());
        float full = server(Player::getHealth);
        Vec3 fire = Vec3.atBottomCenterOf(site.center);
        waitFor(900, () -> server(p -> m.position().subtract(fire).horizontalDistance() > 20 && m.tickCount % 100 < 6), "they left");
        aim(fire);
        game.waitTicks(3);
        picture("shoulder-view");
        game.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
        game.waitTicks(5);
        picture("shoulder-ride");
        game.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
        Vec3 half = server(p -> m.position());
        waitFor(1200, () -> server(p -> m.position().subtract(half).horizontalDistance()) > 35, "they came to the other side");
        check(server(p -> p.getVehicle() == m), "the player fell off");
        world.getServer().runOnServer(s -> s.getPlayerList().getPlayers().getFirst().stopRiding());
        game.waitTicks(20);
        check(server(p -> p.getHealth()) >= full && server(p -> p.getY() < m.getY() + 1.5), "it was a hard landing");
        check(cities(c -> site.piecesUp()) >= before, "it broke something");

        // It goes to war with their army, and does not take the player along or drop them.
        // By then their rivals have found some clay to fight over.
        run("clayfolk skip 6");
        waitFor(400, () -> guard(site) != null, "it is at home");
        GolemMob leader = guard(site);
        world.getServer().runOnServer(s -> s.getPlayerList().getPlayers().getFirst().startRiding(leader));
        game.waitTicks(20);
        check(server(p -> p.getVehicle() == leader), "it did not take them up again");
        waitFor(60, () -> {
            boolean gone = server(p -> leader.isRemoved());
            if (!gone) world.getServer().runOnServer(s -> ShoulderTests.sendOff(site.city));
            game.waitTicks(20);
            return gone;
        }, "it left with their army");
        game.waitTicks(30);
        check(server(p -> !p.isPassenger() && p.onGround()) && server(p -> p.getHealth()) >= full, "the player was dropped: " + server(p -> p.getHealth()));
        picture("shoulder-left");
    }

    private CoreView.City view(Site site) {
        return cities(x -> x.seen().cities().get(site.city));
    }

    private GolemMob guard(Site site) {
        return server(p -> p.level().getEntitiesOfClass(GolemMob.class, new AABB(site.center).inflate(48), m -> m.isAlive() && m.kind() == Kind.COLOSSUS && m.golem >= 0).stream().findFirst().orElse(null));
    }
}

package dev.clayfolk.test;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.city.CoreView;
import dev.clayfolk.city.Site;
import dev.clayfolk.folk.GolemMob;
import dev.clayfolk.folk.GolemMob.Kind;
import dev.clayfolk.folk.Heart;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The colossus beside a player, a house and a wall, and at work in its city. */
public final class ColossusClientTest extends Play {
    private static final int FLOOR = -60, Z = 900;

    @Override
    public void runTest(ClientGameTestContext context) {
        if (!wanted(getClass())) return;
        game = context;
        try (TestSingleplayerContext w = game.worldBuilder().create()) {
            world = w;
            game.getInput().resizeWindow(1600, 900);
            run("gamerule spawn_mobs false");
            run("gamerule send_command_feedback false");
            run("gamemode spectator @a");
            run("time set 3000");
            looks();
            fights();
            guards();
        }
        Clayfolk.LOG.info("Colossus client test passed");
    }

    private GolemMob stand(double x, int faction, int health, Heart heart) {
        return server(p -> {
            GolemMob m = GolemMob.send(p.level(), new Vec3(x, FLOOR, Z), Kind.COLOSSUS, faction, -1, health, 400);
            m.setNoAi(true);
            m.setHeart(heart);
            m.snapTo(m.getX(), m.getY(), m.getZ(), 0, 0);
            m.setYBodyRot(0);
            m.setYHeadRot(0);
            return m;
        });
    }

    private void looks() {
        tp(0, FLOOR + 1, Z + 14, 180, 0);
        game.waitTicks(20);
        // Beside one of the others, a man-sized stand and a house of the usual size.
        List<GolemMob> all = List.of(stand(-7, 0, 400, null), stand(1, 4, 90, Heart.FIRE), stand(9, 3, 400, Heart.ECHO));
        server(p -> GolemMob.send(p.level(), new Vec3(-3, FLOOR, Z + 2), Kind.GOLEM, 0, -1, 40, 40)).setNoAi(true);
        run("summon armor_stand 4.5 " + FLOOR + " " + (Z + 3) + " {ShowArms:1b,equipment:{head:{id:iron_helmet},chest:{id:iron_chestplate},legs:{id:iron_leggings},feet:{id:iron_boots}}}");
        run("fill 14 " + FLOOR + " " + (Z - 3) + " 20 " + (FLOOR + 3) + " " + (Z + 3) + " oak_planks hollow");
        run("fill 13 " + (FLOOR + 4) + " " + (Z - 4) + " 21 " + (FLOOR + 4) + " " + (Z + 4) + " spruce_slab");
        tp(3, FLOOR + 3, Z + 18, 180, 2);
        game.waitTicks(40);
        picture("colossus-size");
        tp(-7, FLOOR + 6.2, Z + 6, 180, 2);
        game.waitTicks(10);
        picture("colossus-close");
        tp(1.5, FLOOR, Z + 5, 170, -40);
        picture("colossus-below");
        world.getServer().runOnServer(s -> all.forEach(GolemMob::discard));
        run("kill @e[type=clayfolk:golem]");
    }

    private void fights() {
        run("gamemode survival @a");
        run("effect give @p resistance 60 4 true");
        tp(0, FLOOR, Z + 18, 180, -10);
        GolemMob m = stand(0, 0, 400, null);
        world.getServer().runOnServer(s -> {
            m.setNoAi(false);
            m.fight(List.of((Player) s.getPlayerList().getPlayers().getFirst()), 2000);
        });
        waitFor(200, () -> server(p -> m.colossus().busy() && m.colossus().hurls()), "it raised an arm");
        game.waitTicks(12);
        picture("colossus-throws");
        game.waitTicks(18);
        picture("colossus-hit");
        waitFor(400, () -> server(p -> m.colossus().busy() && !m.colossus().hurls()), "it raised a foot");
        game.waitTicks(12);
        picture("colossus-stomps");
        run("gamemode spectator @a");
        tp(12, FLOOR + 3, server(p -> m.getZ()) + 6, 120, 5);
        world.getServer().runOnServer(s -> check(m.hurtServer(s.overworld(), s.overworld().damageSources().generic(), 5000), "it was not hurt"));
        game.waitTicks(28);
        picture("colossus-falls");
        waitFor(100, () -> server(p -> m.isRemoved()), "it was gone");
    }

    private void guards() {
        awaitCamps(game, world.getServer());
        run("execute as @p run clayfolk goto");
        waitFor(600, () -> cities(x -> !x.places().isEmpty()), "a camp appeared");
        Site site = cities(x -> x.places().getFirst());
        run("gamemode spectator @a");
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
        run("gamemode creative @a"); // nothing comes out for those who only watch
        run("effect clear @a");
        run("execute at @p run clayfolk giant colossus");
        waitFor(1200, () -> guard(site) != null, "it stands in its city");
        run("time set 3000");
        GolemMob m = guard(site);
        check(server(p -> m.golem >= 0 && m.getMaxHealth() == 400 && m.remains == 75), "the core gave it other numbers");
        // Over the wall, right across the town, and out over the wall on the other side.
        run("execute at @p run clayfolk wall great");
        waitFor(6000, () -> cities(x -> site.ring() != null && site.ring().finished()), "the wall was built");
        Vec3 middle = Vec3.atBottomCenterOf(site.center), from = server(p -> m.position());
        Vec3 way = from.subtract(middle).multiply(1, 0, 1).normalize(), side = new Vec3(-way.z, 0, way.x);
        double wide = site.ring().radius + 8;
        for (int leg = 0; leg < 2; leg++) {
            Vec3 to = middle.add(way.scale(leg == 0 ? wide : -wide));
            int before = cities(x -> site.piecesUp());
            world.getServer().runOnServer(s -> m.post = to);
            if (leg == 1) {
                waitFor(600, () -> server(p -> m.position().subtract(middle).horizontalDistance()) < wide - 6, "it came to the wall");
                see(server(p -> m.position()), way.add(side.scale(1.3)).normalize().scale(15), 5, "colossus-wall");
                waitFor(600, () -> server(p -> m.position().subtract(middle).horizontalDistance()) < 5, "it came by the fire");
                see(middle, way.add(side).normalize().scale(20), 10, "colossus-town");
            }
            waitFor(900, () -> server(p -> m.position().subtract(to).multiply(1, 0, 1).length()) < 4, "it got there");
            check(cities(c -> site.piecesUp()) >= before, "it broke something");
        }
    }

    /** From beside something, looking at it. */
    private void see(Vec3 what, Vec3 from, double up, String name) {
        Vec3 eye = what.add(from), look = what.add(0, 3.5, 0).subtract(eye.x, eye.y + up + 1.6, eye.z);
        tp(eye.x, eye.y + up, eye.z, (float) Math.toDegrees(Math.atan2(-look.x, look.z)), (float) -Math.toDegrees(Math.atan2(look.y, look.horizontalDistance())));
        picture(name);
    }

    private CoreView.City view(Site site) {
        return cities(x -> x.seen().cities().get(site.city));
    }

    private GolemMob guard(Site site) {
        return server(p -> p.level().getEntitiesOfClass(GolemMob.class, new AABB(site.center).inflate(48), m -> m.isAlive() && m.kind() == Kind.COLOSSUS && m.golem >= 0).stream().findFirst().orElse(null));
    }
}

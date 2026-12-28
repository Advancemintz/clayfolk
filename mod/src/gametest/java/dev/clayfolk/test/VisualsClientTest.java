package dev.clayfolk.test;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.city.Site;
import dev.clayfolk.folk.SoldierMob;
import dev.clayfolk.folk.SoldierMob.Role;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Takes the pictures in docs/visuals. Only runs when asked for with CLAYFOLK_ONLY, since it checks little. */
public final class VisualsClientTest extends Play {
    /** Where the posed pictures are taken. */
    private static final int X = 0, Y = -60, Z = 700;

    @Override
    public void runTest(ClientGameTestContext context) {
        if (System.getenv("CLAYFOLK_ONLY") == null || !wanted(getClass())) return;
        game = context;
        try (TestSingleplayerContext w = game.worldBuilder().create()) {
            world = w;
            game.getInput().resizeWindow(1600, 900);
            run("gamerule spawn_mobs false");
            run("gamerule send_command_feedback false");
            run("gamemode spectator @a");
            run("time set 3000");
            posed();
            places();
        }
        Clayfolk.LOG.info("Visuals taken");
    }

    private void posed() {
        look(0, 1.1, 4, 180, 8);
        // Left to right: the four factions, then a stray.
        for (int i = 0; i < 5; i++) stand((i - 2) * 0.7, 0, i == 4 ? Role.STRAY : Role.WARRIOR, i == 4 ? -1 : i);
        look(0, 0.75 - EYES, 2.4, 180, 10);
        picture("soldiers");
        // The same five beside things everybody knows the size of.
        run("summon minecraft:mannequin 2.7 -60 700.0 {Rotation:[0f,0f]}");
        run("summon minecraft:zombie -2.6 -60 700.0 {NoAI:1b,Rotation:[0f,0f],PersistenceRequired:1b,equipment:{head:{id:\"minecraft:leather_helmet\"}}}");
        run("summon minecraft:chicken -3.9 -60 700.4 {NoAI:1b,Rotation:[0f,0f]}");
        run("setblock 4 -60 699 grass_block");
        run("setblock 5 -60 699 oak_planks");
        look(0.6, 1.2 - EYES, 5.2, 180, 6);
        picture("size");
        look(0.6, 3 - EYES, 16, 180, 8);
        picture("far-16-blocks");
        look(0.6, 5 - EYES, 32, 180, 8);
        picture("far-32-blocks");
        clear();
        // An archer, close up, drawing the bow at someone across the way.
        SoldierMob archer = stand(-0.6, 0, Role.ARCHER, 1), target = stand(6, 0, Role.WARRIOR, 2);
        stand(-1.4, 0.3, Role.ARCHER, 0);
        world.getServer().runOnServer(s -> {
            archer.setNoAi(false);
            archer.fight(target);
        });
        look(-0.5, 0.6 - EYES, 1.7, 180, 12);
        game.waitTicks(12);
        picture("archer");
        clear();
        fight();
    }

    /** One blow after another, and a fall. */
    private void fight() {
        SoldierMob a = stand(-0.35, 0, Role.WARRIOR, 1), b = stand(0.35, 0, Role.WARRIOR, 2);
        look(0, 0.6 - EYES, 1.6, 180, 10);
        world.getServer().runOnServer(s -> {
            a.setYRot(-90);
            a.setYBodyRot(-90);
            a.setYHeadRot(-90);
            b.setYRot(90);
            b.setYBodyRot(90);
            b.setYHeadRot(90);
        });
        game.waitTicks(10);
        world.getServer().runOnServer(s -> a.swingForAttack(net.minecraft.world.InteractionHand.MAIN_HAND));
        game.waitTicks(3);
        game.getInput().pressKey(o -> o.keyToggleGui);
        game.takeScreenshot("attack");
        world.getServer().runOnServer(s -> b.hurtServer(s.overworld(), s.overworld().damageSources().mobAttack(a), 100));
        game.waitTicks(5);
        game.takeScreenshot("death-1-hit");
        game.waitTicks(9);
        game.takeScreenshot("death-2-falling");
        game.waitTicks(8);
        game.takeScreenshot("death-3-clay");
        game.getInput().pressKey(o -> o.keyToggleGui);
        clear();
    }

    private void places() {
        awaitCamps(game, world.getServer());
        run("execute as @p run clayfolk goto");
        waitFor(400, () -> cities(c -> !c.places().isEmpty()), "a camp appeared");
        BlockPos c = center();
        run("setblock " + (c.getX() - 3) + " " + c.getY() + " " + (c.getZ() + 1) + " oak_planks");
        game.waitTicks(200);
        shot(3.6, 1.2 , 3.6, 135, 33, "camp");
        run("setblock " + (c.getX() - 3) + " " + c.getY() + " " + (c.getZ() + 1) + " air");
        run("clayfolk skip 24");
        List<BlockPos> seen = new java.util.ArrayList<>();
        for (int n = 0; n < 4; n++) {
            // Asked anew each time, as a camp may move on while another has its picture taken.
            BlockPos at = cities(x -> x.largest(16)).stream().filter(b -> seen.stream().allMatch(o -> o.distSqr(b) > 100 * 100)).findFirst().orElseThrow();
            seen.add(at);
            tp(at.getX(), Y + 14, at.getZ(), 0, 90);
            waitFor(600, () -> cities(x -> x.places().stream().anyMatch(s -> Math.hypot(s.center.getX() - at.getX(), s.center.getZ() - at.getZ()) < 40)), "a village appeared");
            Site s = cities(x -> x.places().stream().filter(p -> Math.hypot(p.center.getX() - at.getX(), p.center.getZ() - at.getZ()) < 40).findFirst().orElseThrow());
            waitFor(4000, () -> {
                long up = cities(x -> (long) s.piecesUp());
                game.waitTicks(60);
                return up > 0 && up == cities(x -> (long) s.piecesUp());
            }, "building finished");
            run("time set 3000");
            run("weather clear");
            BlockPos h = s.center;
            // A full oak log and a player's figure, for scale.
            run("summon minecraft:mannequin " + (h.getX() + 2.5) + " " + h.getY() + " " + (h.getZ() + 2.5) + " {Rotation:[-45f,0f]}");
            tp(h.getX() + 9, h.getY() + 6.5, h.getZ() + 9, 135, 36);
            game.waitTicks(60);
            picture("village-" + s.folk().name().toLowerCase(java.util.Locale.ROOT));
            tp(h.getX() + 5, h.getY() - 1.0, h.getZ() + 4, 130, 14);
            game.waitTicks(20);
            picture("street-" + s.folk().name().toLowerCase(java.util.Locale.ROOT));
        }
    }

    private static final double EYES = 1.62;

    private void look(double x, double y, double z, float yaw, float pitch) {
        tp(X + x, Y + y, Z + z, yaw, pitch);
        game.waitTicks(15);
        world.getConnection().waitForChunksRender();
    }

    private SoldierMob stand(double x, double z, Role role, int faction) {
        return world.getServer().computeOnServer(s -> {
            SoldierMob m = SoldierMob.send(s.overworld(), new Vec3(X + x, Y, Z + z), role, faction, -1, false);
            m.setNoAi(true);
            m.setPersistenceRequired();
            m.setYRot(0);
            m.setYBodyRot(0);
            m.setYHeadRot(0);
            return m;
        });
    }

    private void clear() {
        world.getServer().runOnServer(s -> s.overworld().getEntitiesOfClass(net.minecraft.world.entity.Entity.class, new AABB(X - 20, Y - 2, Z - 20, X + 20, Y + 10, Z + 20),
                e -> !(e instanceof net.minecraft.world.entity.player.Player)).forEach(net.minecraft.world.entity.Entity::discard));
        run("fill 3 -60 698 6 -60 700 air");
        game.waitTicks(3);
    }
}

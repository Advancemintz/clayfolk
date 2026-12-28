package dev.clayfolk.test;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.city.Site;
import dev.clayfolk.folk.GolemMob;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

/** A great city hates a player, who sits in a wooden house far away at night. Its avatar comes and breaks in. */
public final class HuntClientTest extends Play {
    @Override
    public void runTest(ClientGameTestContext context) {
        if (!wanted(getClass())) return;
        game = context;
        try (TestSingleplayerContext w = game.worldBuilder().create()) {
            world = w;
            game.getInput().resizeWindow(1280, 720);
            run("gamerule send_command_feedback false");
            run("gamerule spawn_mobs false");
            run("gamerule natural_health_regeneration true");
            run("gamemode spectator @a");
            run("time set 2000");
            awaitCamps(game, world.getServer());
            BlockPos at = cities(x -> x.largest(1)).getFirst();
            tp(at.getX(), 10, at.getZ(), 0, 90);
            waitFor(900, () -> cities(x -> x.places().stream().anyMatch(s -> near(s, at))), "a camp appeared");
            Site site = cities(x -> x.places().stream().filter(s -> near(s, at)).findFirst().orElseThrow());
            BlockPos c = site.center;
            tp(c.getX(), c.getY() + 20, c.getZ() + 1, 180, 85);
            run("execute at @p run clayfolk grow 3");
            run("execute at @p run clayfolk giant avatar");
            waitFor(1200, () -> cities(x -> x.seen().cities().get(site.city)) != null && cities(x -> x.seen().cities().get(site.city)).golems().stream().anyMatch(g -> g.kind() == GolemMob.Kind.AVATAR.ordinal()), "it has an avatar");
            world.getServer().runOnServer(s -> {
                for (int i = 0; i < 14; i++) Clayfolk.cities().deed(s.getPlayerList().getPlayers().getFirst(), site.city, "kill", 2);
            });
            game.waitTicks(100);

            // Home is 200 blocks off, with a chest beside the bed.
            int x = c.getX() + 200, y = c.getY(), z = c.getZ();
            tp(x, y + 8, z, 0, 60);
            game.waitTicks(60);
            fill(x - 3, y, z - 3, x + 3, y + 3, z + 3, "oak_planks");
            fill(x - 2, y, z - 2, x + 2, y + 2, z + 2, "air");
            fill(x - 3, y + 1, z, x - 3, y + 1, z, "glass");
            fill(x + 2, y, z + 2, x + 2, y, z + 2, "chest");
            fill(x + 1, y, z - 2, x + 1, y, z - 2, "torch");
            int whole = planks(x, y, z);
            tp(x + 0.5, y, z + 0.5, 90, 0);
            for (String a : java.util.List.of("head:helmet", "chest:chestplate", "legs:leggings", "feet:boots")) run("item replace entity @a armor." + a.split(":")[0] + " with diamond_" + a.split(":")[1]);
            run("gamemode survival @a");
            run("effect give @a resistance 600 4 true");
            run("effect give @a night_vision infinite 0 true");
            run("time set 13500");
            game.waitTicks(20);
            run("execute as @p at @s run clayfolk hunt");
            waitFor(1200, () -> avatar(x, y, z) != null, "it came");
            GolemMob m = avatar(x, y, z);
            double far = server(p -> (double) m.distanceTo(p));
            Clayfolk.LOG.info("Audit hunt: it is {} away, seen: {}", far, server(p -> p.hasLineOfSight(m)));
            check(far > 18, "it came out of nowhere");
            game.waitTicks(40);
            picture("hunt-1-inside");
            waitFor(1600, () -> planks(x, y, z) < whole, "it broke in");
            picture("hunt-2-breaks-in");
            waitFor(600, () -> server(p -> m.distanceTo(p) < 2.2), "it got to the player");
            Clayfolk.LOG.info("Audit hunt: {} of {} planks left", planks(x, y, z), whole);
            check(whole - planks(x, y, z) <= 6, "it tore the house down");
            check(server(p -> p.level().getBlockState(new BlockPos(x + 2, y, z + 2)).is(Blocks.CHEST)), "the chest is gone");
            game.waitTicks(20);
            run("gamemode spectator @a");
            tp(x - 6, y + 2, z + 5, -130, 18);
            game.waitTicks(20);
            picture("hunt-3-the-hole");
            waitFor(600, () -> avatar(x, y, z) == null, "it left when the player was no longer fair game");
            check(cities(k -> k.seen().cities().get(site.city) == null || k.seen().cities().get(site.city).golems().stream().anyMatch(g -> g.kind() == GolemMob.Kind.AVATAR.ordinal())), "the city lost it");
        }
        Clayfolk.LOG.info("Hunt client test passed");
    }

    private void fill(int x0, int y0, int z0, int x1, int y1, int z1, String block) {
        run("fill " + x0 + " " + y0 + " " + z0 + " " + x1 + " " + y1 + " " + z1 + " " + block);
    }

    private int planks(int x, int y, int z) {
        return server(p -> (int) BlockPos.betweenClosedStream(x - 3, y, z - 3, x + 3, y + 3, z + 3).filter(q -> p.level().getBlockState(q).is(Blocks.OAK_PLANKS)).count());
    }

    private GolemMob avatar(int x, int y, int z) {
        return world.getServer().computeOnServer(s -> s.overworld().getEntitiesOfClass(GolemMob.class, new AABB(new BlockPos(x, y, z)).inflate(80),
                m -> m.isAlive() && m.kind() == GolemMob.Kind.AVATAR).stream().findFirst().orElse(null));
    }

    private static boolean near(Site s, BlockPos at) {
        return !s.ruin && Math.hypot(s.center.getX() - at.getX(), s.center.getZ() - at.getZ()) < 45;
    }
}

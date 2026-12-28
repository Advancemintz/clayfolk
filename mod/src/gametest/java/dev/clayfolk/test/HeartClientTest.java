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
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** A city puts the heart it was given into its golem, and whoever kills that one can have it back. */
public final class HeartClientTest extends Play {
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
            given();
        }
        Clayfolk.LOG.info("Heart client test passed");
    }

    private void looks() {
        int z = 700, floor = -60;
        tp(0, floor + 1, z + 4, 180, 8);
        game.waitTicks(20);
        Heart[] hearts = {null, Heart.FIRE, Heart.ECHO, Heart.SEA};
        // Dark, bright and white clay, as the glow must show on all of them.
        int[] factions = {0, 4, 3, 5};
        for (int i = 0; i < 4; i++) {
            int k = i;
            world.getServer().runOnServer(s -> {
                GolemMob m = GolemMob.send(s.overworld(), new Vec3((k - 1.5) * 3.2, floor, z), Kind.GOLEM, factions[k], -1, 40, 40);
                m.setNoAi(true);
                m.setHeart(hearts[k]);
                m.snapTo(m.getX(), m.getY(), m.getZ(), 0, 0);
                m.setYBodyRot(0);
                m.setYHeadRot(0);
            });
        }
        tp(0, floor + 1.4, z + 8.5, 180, 4);
        game.waitTicks(40);
        picture("heart-day");
        run("time set 18000");
        game.waitTicks(40);
        picture("heart-night");
        run("time set 3000");
        run("weather rain");
        game.waitTicks(200);
        picture("heart-rain");
        run("weather clear");
        // Awake, and with someone to shout at.
        run("gamemode survival @a");
        run("effect give @p resistance 60 4 true");
        tp(1.6, floor, z + 9.5, 180, -4);
        world.getServer().runOnServer(s -> {
            for (GolemMob m : s.overworld().getEntitiesOfClass(GolemMob.class, new AABB(-9, -64, z - 9, 9, -50, z + 9))) {
                if (m.heart() != Heart.ECHO) {
                    m.discard();
                    continue;
                }
                m.setNoAi(false);
                m.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED).setBaseValue(0);
                m.fight(List.of(s.getPlayerList().getPlayers().getFirst()), 400);
            }
        });
        float full = server(p -> p.getHealth());
        waitFor(100, () -> server(p -> p.getLastDamageSource() != null || p.getHealth() < full || p.getDeltaMovement().length() > 0.3), "it shouted");
        game.waitTicks(2);
        picture("heart-shout");
        run("kill @e[type=clayfolk:golem]");
        run("gamemode spectator @a");
    }

    private void given() {
        awaitCamps(game, world.getServer());
        run("execute as @p run clayfolk goto");
        waitFor(600, () -> cities(x -> !x.places().isEmpty()), "a camp appeared");
        Site site = cities(x -> x.places().getFirst());
        run("gamemode creative @a");
        tp(site.center.getX() + 0.5, site.center.getY() + 1, site.center.getZ() + 12, 180, 15);
        ItemStack stack = new ItemStack(Items.ECHO_SHARD, 5);
        check(server(p -> !Clayfolk.cities().offer(p, site.center, stack)), "a camp took a heart");
        run("execute at @p run clayfolk grow 1");
        waitFor(400, () -> view(site) != null && view(site).stage() == 4, "it became a city");
        run("gamemode survival @a"); // others keep what they give
        game.waitTicks(5);
        check(server(p -> Clayfolk.cities().offer(p, site.center, stack)) && stack.getCount() == 4, "they did not take one");
        waitFor(100, () -> view(site).gems().hearts() == 1, "it was put away");
        run("gamemode spectator @a");
        tp(site.center.getX() + 0.5, site.center.getY() + 6, site.center.getZ() + 12, 180, 25);
        run("gamemode creative @a");
        run("execute at @p run clayfolk giant golem");
        // Only once it is there, or the days pass without it. They set the heart in on the next day.
        waitFor(200, () -> view(site).golems().stream().anyMatch(g -> g.kind() == Kind.GOLEM.ordinal()), "the golem was made");
        run("clayfolk skip 2");
        try {
            waitFor(1200, () -> golem(site) != null, "it beats in their golem");
        } catch (AssertionError e) {
            throw new AssertionError(e.getMessage() + "\nIts giants: " + view(site).golems() + ", hearts put away: " + view(site).gems().hearts(), e);
        }
        // It moves when they build on the spot where it stands, so wait until they are done.
        int[] up = {0, 0};
        waitFor(6000, () -> {
            int now = cities(x -> site.piecesUp());
            up[1] = now == up[0] ? up[1] + 1 : 0;
            up[0] = now;
            game.waitTicks(20);
            return up[1] > 4;
        }, "the town was built");
        GolemMob first = golem(site);
        Vec3 at = server(p -> first.position());
        run("time set 13000");
        tp(at.x, at.y + 5, at.z + 6, 180, 35);
        world.getServer().runOnServer(s -> {
            first.setYBodyRot(0);
            first.setYHeadRot(0);
        });
        game.waitTicks(30);
        picture("heart-city");
        GolemMob m = golem(site);
        Clayfolk.LOG.info("Audit heart: the same golem as before the picture: {}", first == m);
        world.getServer().runOnServer(s -> check(m.hurtServer(s.overworld(), s.overworld().damageSources().generic(), 1000) && m.isDeadOrDying(), "it did not die"));
        waitFor(100, () -> server(p -> !p.level().getEntitiesOfClass(ItemEntity.class, new AABB(m.blockPosition()).inflate(6), i -> i.getItem().is(Items.ECHO_SHARD)).isEmpty()
                || p.getInventory().countItem(Items.ECHO_SHARD) > 0), "it left its heart");
        waitFor(200, () -> view(site).golems().stream().noneMatch(g -> g.id() == m.golem), "the core heard of it");
    }

    private CoreView.City view(Site site) {
        return cities(x -> x.seen().cities().get(site.city));
    }

    /** The one with the heart. They may have made another golem by themselves. */
    private GolemMob golem(Site site) {
        return server(p -> p.level().getEntitiesOfClass(GolemMob.class, new AABB(site.center).inflate(24), m -> m.isAlive() && m.heart() == Heart.ECHO && m.golem >= 0).stream().findFirst().orElse(null));
    }
}

package dev.clayfolk.test;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.city.Cities;
import dev.clayfolk.city.CoreView;
import dev.clayfolk.city.Site;
import dev.clayfolk.client.ClientFolk;
import dev.clayfolk.folk.FolkContent;
import dev.clayfolk.folk.SoldierMob;
import dev.clayfolk.folk.TradeMatEntity;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Plays the real game: visits a camp and deals with the people in it. */
public final class FolkClientTest extends Play {
    @Override
    public void runTest(ClientGameTestContext context) {
        if (!wanted(getClass())) return;
        game = context;
        var save = game.worldBuilder().create();
        int city, pieces, people;
        long day;
        try (TestSingleplayerContext w = save) {
            world = w;
            game.getInput().resizeWindow(1600, 900);
            world.getConnection().waitForChunksRender();
            run("time set 1000");
            run("gamerule spawn_mobs false");
            run("gamemode creative @a");
            awaitCamps(game, world.getServer());
            run("execute as @p run clayfolk goto");
            waitFor(300, () -> cities(c -> !c.places().isEmpty()), "a camp appeared");
            city = cities(c -> c.places().getFirst().city);
            run("clayfolk skip 1");
            waitFor(200, () -> game.computeOnClient(mc -> ClientFolk.shown()) >= 3, "soldiers came into view");
            watchThemWork();
            giveClay();
            trade();
            game.getInput().holdKey(o -> o.keyShift); // or they hide
            companion();
            strike();
            game.getInput().releaseKey(o -> o.keyShift);
            tell("before danger");
            danger();
            tell("after danger");
            run("clayfolk skip 6");
            game.waitTicks(200);
            shot(9, 6, 9, 135, 30, "village");
            game.waitTicks(20);
            tell("a week later");
            pieces = cities(c -> c.places().getFirst().piecesUp());
            people = city().people();
            day = cities(c -> c.status().tick());
            check(cities(c -> c.places().getFirst().buildings.stream().filter(b -> b.done > 0 && b.done < 20 && !b.plan.startsWith("mural")).count()) <= 1, "more than one building was started at once");
            check(pieces > 1000, "only " + pieces + " pieces after a week");
        }
        try (TestSingleplayerContext w = save.getWorldSave().open()) {
            world = w;
            world.getConnection().waitForChunksRender();
            waitFor(200, () -> cities(c -> !c.seen().cities().isEmpty()), "the city was remembered");
            Site site = cities(c -> c.places().getFirst());
            check(site.city == city, "another city stands there");
            check(cities(c -> c.status().tick()) >= day, "time went backwards");
            check(Math.abs(city().people() - people) < 12, people + " people became " + city().people());
            // They may be hiding from the player who just turned up, for 400 ticks.
            for (int i = 0; i < 40 && game.computeOnClient(mc -> ClientFolk.shown()) < 3; i++) {
                game.waitTicks(20);
                // On some days nearly all of them are on the road to a pit far away, so go where they are.
                Vec3 at = i < 25 ? null : game.computeOnClient(mc -> ClientFolk.known().entrySet().stream().filter(e -> e.getKey().scene().city() == site.city).flatMap(e -> e.getKey().soldiers().stream()
                        .map(s -> e.getKey().scene().pose(s, mc.level.getGameTime() + e.getValue()))).filter(p -> p.act() == dev.clayfolk.city.Scene.Act.WALK).findFirst().map(p -> new Vec3(p.x(), site.center.getY() + 8, p.z())).orElse(null));
                if (at != null) tp(at.x, at.y, at.z, 180, 60);
            }
            check(game.computeOnClient(mc -> ClientFolk.shown()) >= 3, "soldiers did not come back into view");
            check(site.piecesUp() >= pieces, pieces + " pieces became " + site.piecesUp());
        }
        Clayfolk.LOG.info("Clay folk client test passed");
    }

    private void watchThemWork() {
        shot(2.2, 0.7, 2.2, 135, 14, "camp");
        Vec3 fire = Vec3.atBottomCenterOf(center());
        run("gamemode spectator @a");
        for (int i = 0; i < 40; i++) {
            Vec3 at = game.computeOnClient(mc -> {
                for (Entity e : mc.level.entitiesForRendering()) if (e instanceof SoldierMob m && m.puppet && m.position().distanceTo(fire) > 8) return e.position();
                return null;
            });
            if (at != null) {
                tp(at.x + 1.6, at.y + 0.9, at.z + 1.6, 135, 24);
                game.waitTicks(4);
                picture("worker");
                return;
            }
            game.waitTicks(10);
        }
        throw new AssertionError("nobody left the camp to work");
    }

    private void giveClay() {
        BlockPos c = center();
        run("gamemode survival @a");
        run("item replace entity @p weapon.mainhand with clay 3");
        tp(c.getX() + 0.5, c.getY(), c.getZ() + 2.5, 180, 40);
        game.waitTicks(5);
        aim(new Vec3(c.getX() + 0.5, c.getY() + 0.2, c.getZ() + 0.5));
        press(1);
        game.waitTicks(20);
        check(server(p -> p.getMainHandItem().getCount()) == 2, "the hearth did not take one clay block");
        check(relation() != null && relation().trust() > 0, "the gift was not noticed");
        run("item replace entity @p weapon.mainhand with air");
        run("execute as @p run clayfolk truce");
        waitFor(100, () -> cities(x -> !x.seen().truces().isEmpty()), "a truce was made");
        press(1);
        game.waitTicks(10);
        check(game.computeOnClient(mc -> mc.gui.screen() != null), "the city screen did not open");
        game.takeScreenshot("city-screen");
        game.runOnClient(mc -> mc.gui.setScreen(null));
    }

    private void trade() {
        run("effect give @p resistance 60 4 true");
        BlockPos c = center();
        tp(c.getX() + 0.5, c.getY(), c.getZ() + 9.5, 180, 25);
        attempt("trade");
        waitFor(500, () -> mat() != null, "an envoy laid a mat");
        game.waitTicks(15);
        TradeMatEntity mat = server(p -> mat(p));
        aim(Vec3.atLowerCornerOf(mat.getBlockPos()).add(0.5, 0.1, 0.5));
        game.waitTicks(3);
        game.takeScreenshot("trade");
        ItemStack want = server(p -> mat(p).want().copy()), offer = server(p -> mat(p).offer().copy());
        world.getServer().runOnServer(s -> s.getPlayerList().getPlayers().getFirst().getInventory().setItem(0, want.copy()));
        game.waitTicks(5);
        press(1);
        waitFor(100, () -> server(p -> p.getInventory().countItem(offer.getItem())) >= offer.getCount(), "the trade paid out " + offer);
        check(server(p -> p.getInventory().countItem(want.getItem())) == 0, "the payment was not taken");
        run("clear @a");
    }

    private void companion() {
        touch(1, () -> server(p -> p.getMainHandItem().is(FolkContent.COMPANION)), "a soldier was picked up");
        aim(Vec3.atBottomCenterOf(center()).add(0, 2, 0));
        game.waitTicks(10);
        game.takeScreenshot("in-hand");
        // Throw it at a zombie, and wait for it to come back.
        int zombie = server(p -> {
            Mob z = EntityTypes.HUSK.create(p.level(), EntitySpawnReason.COMMAND);
            Vec3 at = p.position().add(0, 0, 5);
            z.snapTo(at.x, at.y, at.z, 180, 0);
            z.setNoAi(true);
            p.level().addFreshEntity(z);
            return z.getId();
        });
        game.waitTicks(5);
        aim(server(p -> p.level().getEntity(zombie).position().add(0, 1.3, 0)));
        game.getInput().holdKeyFor(o -> o.keyUse, 22);
        game.waitTicks(12);
        check(server(p -> ((Mob) p.level().getEntity(zombie)).getHealth()) < 20, "the thrown soldier did not hurt the zombie");
        check(server(p -> p.getMainHandItem().isEmpty()), "the thrown soldier is still in the hand");
        game.takeScreenshot("thrown");
        world.getServer().runOnServer(s -> s.overworld().getEntity(zombie).discard());
        try {
            waitFor(500, () -> server(p -> p.getMainHandItem().is(FolkContent.COMPANION)), "the companion came back");
        } catch (AssertionError e) {
            // Seen once in seven runs. Say where it got to.
            Clayfolk.LOG.info("Companions near {}: {}, inventory has {}", (Object) server(p -> p.position()),
                    server(p -> p.level().getEntitiesOfClass(SoldierMob.class, p.getBoundingBox().inflate(64), m -> m.role == SoldierMob.Role.COMPANION).stream()
                            .map(m -> m.position() + " health " + m.getHealth() + " age " + m.tickCount + " fighting " + m.isFighting() + " walking " + !m.getNavigation().isDone()).toList()),
                    server(p -> p.getInventory().countItem(FolkContent.COMPANION)));
            throw e;
        }
        run("clear @a");
    }

    private void strike() {
        int before = city().people();
        touch(0, () -> server(p -> !p.level().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                p.getBoundingBox().inflate(8), e -> e.getItem().is(Items.CLAY_BALL)).isEmpty() || p.getInventory().countItem(Items.CLAY_BALL) > 0), "a struck soldier left clay behind");
        game.waitTicks(25);
        check(city().people() <= before, "nobody was lost: " + before + " and " + city().people());
        check(relation().trust() < 20, "they did not mind: " + relation());
    }

    private void danger() {
        BlockPos c = center();
        run("clayfolk skip 3");
        game.waitTicks(60);
        run("effect clear @a");
        tp(c.getX() + 0.5, c.getY(), c.getZ() + 12.5, 180, 12);
        attempt("kill");
        waitFor(300, () -> server(p -> p.getHealth() < p.getMaxHealth()), "a war party drew blood");
        game.takeScreenshot("war-party");
        run("effect give @p instant_health 1 4 true");
        run("gamemode creative @a");
        // Raiders, a fox, and rain.
        run("execute as @p run clayfolk raid");
        game.waitTicks(20);
        run("clayfolk skip 1"); // it is a long walk
        run("weather rain");
        world.getServer().runOnServer(s -> EntityTypes.FOX.spawn(s.overworld(), c.offset(6, 0, 6), EntitySpawnReason.COMMAND));
        waitFor(200, () -> server(p -> p.level().getEntitiesOfClass(SoldierMob.class, new AABB(c).inflate(20), m -> m.city == -2).size()) > 0, "raiders came");
        shot(5, 2.6, 5, 135, 28, "raid-and-rain");
        run("weather clear");
        run("kill @e[type=fox]");
    }
}

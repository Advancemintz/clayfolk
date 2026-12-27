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
public final class FolkClientTest implements FabricClientGameTest {
    private ClientGameTestContext game;
    private TestSingleplayerContext world;

    @Override
    public void runTest(ClientGameTestContext context) {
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
            waitFor(200, () -> game.computeOnClient(mc -> ClientFolk.shown()) >= 3, "soldiers came back into view");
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
        game.waitTicks(5);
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
        SoldierMob near = approach();
        aim(near.position().add(0, 0.25, 0));
        press(1);
        waitFor(60, () -> server(p -> p.getMainHandItem().is(FolkContent.COMPANION)), "a soldier was picked up");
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
        waitFor(500, () -> server(p -> p.getMainHandItem().is(FolkContent.COMPANION)), "the companion came back");
        run("clear @a");
    }

    private void strike() {
        SoldierMob near = approach();
        int before = city().people();
        aim(near.position().add(0, 0.25, 0));
        press(0);
        waitFor(60, () -> server(p -> !p.level().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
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

    // ---- Helpers ----

    private void tell(String when) {
        CoreView.City c = city();
        Clayfolk.LOG.info("State {}: day {} people {} stage {} stock {} buildings {} hungry {} known {} holdings {} jobs {}", when, cities(x -> x.clock() / 24000.0),
                c.people(), c.stage(), c.stock(), c.buildings(), c.hungry(), c.known(), c.holdings(), c.soldiers().stream().map(x -> x.job() + "").sorted().toList());
    }

    private void attempt(String approach) {
        check(server(p -> Clayfolk.cities().attempt(p, approach)), "the camp could not try to " + approach + ": " + cities(Cities::describe));
    }

    /** Stands within reach of a soldier who is not walking. */
    private SoldierMob approach() {
        run("gamemode survival @a");
        run("effect give @p resistance 60 4 true");
        for (int tries = 0; tries < 20; tries++) {
            SoldierMob m = game.computeOnClient(mc -> ClientFolk.nearest(mc.player));
            if (m != null) {
                Vec3 at = m.position();
                tp(at.x, at.y, at.z + 1.7, 180, 40);
                if (!m.isRemoved() && game.computeOnClient(mc -> m.distanceTo(mc.player)) < 2.6) return m;
            }
            game.waitTicks(8);
        }
        throw new AssertionError("nobody came within reach");
    }

    private void aim(Vec3 at) {
        game.runOnClient(mc -> mc.player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, at));
        game.waitTicks(1);
    }

    private void press(int button) {
        game.getInput().pressKey(o -> button == 0 ? o.keyAttack : o.keyUse);
        game.waitTicks(2);
    }

    private CoreView.City city() {
        return cities(c -> c.seen().cities().get(c.places().getFirst().city));
    }

    private CoreView.Relation relation() {
        String me = server(ServerPlayer::getStringUUID);
        return city().relations().get(me);
    }

    private TradeMatEntity mat() {
        return server(FolkClientTest::mat);
    }

    private static TradeMatEntity mat(ServerPlayer p) {
        for (BlockPos b : BlockPos.betweenClosed(p.blockPosition().offset(-6, -2, -6), p.blockPosition().offset(6, 2, 6))) {
            if (p.level().getBlockEntity(b) instanceof TradeMatEntity m) return m;
        }
        return null;
    }

    private <T> T server(Function<ServerPlayer, T> f) {
        return world.getServer().computeOnServer(s -> f.apply(s.getPlayerList().getPlayers().getFirst()));
    }

    private <T> T cities(Function<Cities, T> f) {
        return world.getServer().computeOnServer(s -> f.apply(Clayfolk.cities()));
    }

    private BlockPos center() {
        return cities(c -> c.places().getFirst().center);
    }

    private void run(String command) {
        world.getServer().runCommand(command);
    }

    private void tp(double x, double y, double z, float yaw, float pitch) {
        run("tp @a " + x + " " + y + " " + z + " " + yaw + " " + pitch);
        game.waitTicks(3);
    }

    /** A picture from beside the hearth, floating so as not to scare anyone. */
    private void shot(double x, double y, double z, float yaw, float pitch, String name) {
        BlockPos c = center();
        run("gamemode spectator @a");
        tp(c.getX() + 0.5 + x, c.getY() + y, c.getZ() + 0.5 + z, yaw, pitch);
        game.waitTicks(20);
        world.getConnection().waitForChunksRender();
        picture(name);
    }

    private void picture(String name) {
        game.getInput().pressKey(o -> o.keyToggleGui);
        game.waitTicks(2);
        game.takeScreenshot(name);
        game.getInput().pressKey(o -> o.keyToggleGui);
        game.waitTicks(1);
    }

    private void waitFor(int ticks, BooleanSupplier ready, String what) {
        for (int i = 0; i < ticks; i += 5) {
            if (ready.getAsBoolean()) return;
            game.waitTicks(5);
        }
        game.takeScreenshot("failed");
        throw new AssertionError("never happened: " + what + "\n" + cities(Cities::describe));
    }

    private static void check(boolean ok, String problem) {
        if (!ok) throw new AssertionError(problem);
    }
}

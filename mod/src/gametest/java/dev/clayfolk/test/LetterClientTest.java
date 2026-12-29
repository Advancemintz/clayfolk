package dev.clayfolk.test;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.city.Trip;
import dev.clayfolk.client.ClientFolk;
import dev.clayfolk.client.LetterScreen;
import dev.clayfolk.folk.FolkContent;
import dev.clayfolk.folk.Letter;
import dev.clayfolk.folk.LetterItem;
import dev.clayfolk.folk.SoldierMob;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** Is given a letter, carries it to where it belongs, and is nosy about the next one. */
public final class LetterClientTest extends Play {
    @Override
    public void runTest(ClientGameTestContext context) {
        if (!wanted(getClass())) return;
        game = context;
        try (TestSingleplayerContext w = game.worldBuilder().create()) {
            world = w;
            game.getInput().resizeWindow(1600, 900);
            world.getConnection().waitForChunksRender();
            run("time set 1000");
            run("gamerule spawn_mobs false");
            run("gamemode creative @a");
            awaitCamps(game, world.getServer());
            run("execute as @p run clayfolk goto");
            waitFor(300, () -> cities(c -> !c.places().isEmpty()), "a camp appeared");
            run("clayfolk skip 6"); // a new camp cannot spare anyone
            game.waitTicks(20);
            for (Letter.Kind k : Letter.Kind.values()) show(k);

            BlockPos home = center();
            Letter l = given();
            Clayfolk.LOG.info("Letters: given {}", l);
            press(1);
            game.waitTicks(5);
            check(game.computeOnClient(mc -> mc.gui.screen() == null) && !held().opened(), "a sealed letter opened by itself");
            // To those it is for, and into their fire.
            deliver(l.to().city(), l.to().x(), l.to().z());
            waitFor(200, () -> relationWith(l.to().city()) > 0, "they were glad of it");

            Play.found(game, world.getServer(), "letter");
            // The next one is read on the way.
            run("clayfolk skip 3");
            tp(home.getX() + 4, home.getY() + 1, home.getZ() + 4, 135, 20);
            game.waitTicks(40);
            Letter second = given();
            game.getInput().holdKey(o -> o.keyShift);
            game.waitTicks(5);
            press(1);
            waitFor(40, () -> game.computeOnClient(mc -> mc.gui.screen() instanceof LetterScreen s && s.letter.id() == second.id()), "the letter was shown");
            game.getInput().releaseKey(o -> o.keyShift);
            game.waitTicks(5);
            game.takeScreenshot("letter-real");
            game.setScreen(() -> null);
            game.waitTicks(5);
            check(held().opened() && held().id() == second.id(), "the seal still holds");
            Play.found(game, world.getServer(), "nosy");
            // Which need not be to the same city.
            // They may have heard of the player before, and think well of them already.
            int glad = deliver(second.to().city(), second.to().x(), second.to().z());
            waitFor(200, () -> relationWith(second.to().city()) < glad, "they saw that it had been opened");

            runner(home);
            double pace = cities(c -> c.pace().mean());
            Clayfolk.LOG.info("Letters: {} ms a tick", pace);
        }
        Clayfolk.LOG.info("Letter client test passed");
    }

    /** What each kind looks like. */
    private void show(Letter.Kind kind) {
        Letter.Place us = new Letter.Place(1, 0, 0, 0), them = new Letter.Place(2, kind == Letter.Kind.PEACE || kind == Letter.Kind.AGREED ? 2 : 0, 620, -240);
        Letter.Place about = kind == Letter.Kind.CLAY ? new Letter.Place(-1, 0, 340, 210) : kind == Letter.Kind.RIVAL ? new Letter.Place(5, 3, 0, 0) : Letter.Place.NONE;
        game.runOnClient(mc -> LetterItem.reader.accept(new Letter(1, kind, us, them, about, 14, true)));
        game.waitTicks(3);
        game.takeScreenshot("letter-" + kind.name().toLowerCase(java.util.Locale.ROOT));
        game.setScreen(() -> null);
        game.waitTicks(2);
    }

    /** Waits for one of them to come over with a letter, and takes it in hand. */
    private Letter given() {
        run("clear @a");
        BlockPos c = center();
        tp(c.getX() - 4, c.getY(), c.getZ() + 1.5, -110, 25);
        run("execute as @p at @s run clayfolk letter");
        waitFor(200, () -> server(p -> !p.level().getEntitiesOfClass(SoldierMob.class, p.getBoundingBox().inflate(16), m -> m.role == SoldierMob.Role.ENVOY).isEmpty()) || server(LetterClientTest::has), "someone set out with a letter");
        game.waitTicks(4);
        if (!server(LetterClientTest::has)) {
            SoldierMob m = server(p -> p.level().getEntitiesOfClass(SoldierMob.class, p.getBoundingBox().inflate(16), x -> x.role == SoldierMob.Role.ENVOY).stream().findFirst().orElse(null));
            if (m != null) aim(m.position().add(0, 0.4, 0));
            picture("letter-handed");
        }
        waitFor(500, () -> server(LetterClientTest::has), "the letter arrived");
        server(p -> {
            for (int i = 0; i < 9; i++) if (p.getInventory().getItem(i).is(FolkContent.LETTER)) {
                ItemStack s = p.getInventory().getItem(i);
                p.getInventory().setItem(i, ItemStack.EMPTY);
                p.getInventory().setItem(p.getInventory().getSelectedSlot(), s);
                break;
            }
            return true;
        });
        game.waitTicks(25);
        picture("letter-in-hand");
        return held();
    }

    private static boolean has(ServerPlayer p) {
        return p.getInventory().contains(s -> s.is(FolkContent.LETTER));
    }

    private Letter held() {
        return server(p -> LetterItem.letter(p.getMainHandItem()));
    }

    private int relationWith(int city) {
        return server(p -> {
            var c = Clayfolk.cities().seen().cities().get(city);
            var r = c == null ? null : c.relations().get(p.getStringUUID());
            return r == null ? 0 : r.trust();
        });
    }

    /** Goes there, and uses the letter on the fire. Returns what they thought of the player until then. */
    private int deliver(int city, int x, int z) {
        Letter l = held();
        run("gamemode creative @a");
        tp(x + 3, -40, z + 3, 135, 40);
        waitFor(400, () -> cities(c -> c.places().stream().anyMatch(s -> s.city == city)), "their city appeared");
        BlockPos fire = cities(c -> c.places().stream().filter(s -> s.city == city).findFirst().orElseThrow().center);
        tp(fire.getX() + 0.5, fire.getY(), fire.getZ() + 2.4, 180, 40);
        game.waitTicks(20);
        waitFor(200, () -> server(p -> {
            var c = Clayfolk.cities().seen().cities().get(city);
            return c != null && c.relations().containsKey(p.getStringUUID());
        }), "they saw the player");
        int before = relationWith(city);
        aim(Vec3.atBottomCenterOf(fire).add(0, 0.12, 0));
        press(1);
        // They may have given an answer to bring home.
        waitFor(60, () -> server(p -> !p.getInventory().contains(i -> i.is(FolkContent.LETTER) && LetterItem.letter(i).equals(l))), "the letter was taken at the fire");
        game.waitTicks(10);
        picture("letter-delivered");
        return before;
    }

    private void runner(BlockPos home) {
        tp(home.getX() + 6, home.getY() + 1, home.getZ() + 6, 135, 20);
        game.waitTicks(40);
        run("gamemode spectator @a");
        // One may have set out by itself, and be far away by now.
        cities(c -> {
            c.trips().stream().filter(t -> t.what() == Trip.What.RUNNER).findFirst().ifPresent(t -> c.skipTo(t.left() + 2 * t.walk() + t.stay() + 100));
            return true;
        });
        game.waitTicks(20);
        run("execute as @p at @s run clayfolk runner");
        waitFor(300, () -> game.computeOnClient(mc -> !ClientFolk.travellers(Trip.What.RUNNER).isEmpty()), "a runner is to be seen");
        game.waitTicks(60);
        SoldierMob m = game.computeOnClient(mc -> ClientFolk.travellers(Trip.What.RUNNER).getFirst());
        check(m.getItemBySlot(EquipmentSlot.MAINHAND).is(FolkContent.LETTER), "a runner without a letter");
        Vec3 at = m.position();
        tp(at.x + 1.8, at.y + 0.6 - 1.62, at.z + 1.4, 135, 0);
        aim(m.position().add(0, 0.25, 0));
        picture("letter-runner");
    }
}

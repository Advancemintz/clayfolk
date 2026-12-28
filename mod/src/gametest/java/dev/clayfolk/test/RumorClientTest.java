package dev.clayfolk.test;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.city.Trip;
import java.util.concurrent.atomic.AtomicBoolean;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.contents.TranslatableContents;

/** Gives one city clay, and is known for it in the next. */
public final class RumorClientTest extends Play {
    @Override
    public void runTest(ClientGameTestContext context) {
        if (!wanted(getClass())) return;
        game = context;
        AtomicBoolean told = new AtomicBoolean();
        ClientReceiveMessageEvents.GAME.register((text, overlay) -> {
            if (text.getContents() instanceof TranslatableContents t && t.getKey().equals("message.clayfolk.known")) told.set(true);
        });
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
            int home = cities(c -> c.cityAt(center()));
            for (int i = 0; i < 3; i++) server(p -> {
                Clayfolk.cities().deed(p, home, "gift", 8);
                return true;
            });
            game.waitTicks(20);
            run("execute as @p at @s run clayfolk runner");
            waitFor(200, () -> cities(c -> runner(c.trips()) != null), "a runner set out");
            Trip t = cities(c -> runner(c.trips()));
            int there = t.about();
            check(relationWith(there) == 0, "they have met already");
            server(p -> {
                Clayfolk.cities().skipTo(t.left() + t.walk() + 20);
                return true;
            });
            game.waitTicks(20);
            BlockPos to = cities(c -> c.whereabouts(there));
            tp(to.getX() + 3, -40, to.getZ() + 3, 135, 40);
            waitFor(400, () -> cities(c -> c.places().stream().anyMatch(s -> s.city == there)), "the other camp appeared");
            BlockPos fire = cities(c -> c.places().stream().filter(s -> s.city == there).findFirst().orElseThrow().center);
            tp(fire.getX() + 4, fire.getY() + 1, fire.getZ() + 4, 135, 20);
            waitFor(400, () -> relationWith(there) >= 20, "they had heard of the player");
            waitFor(200, told::get, "the player was told so");
            game.waitTicks(10);
            game.takeScreenshot("rumor-known"); // with what they say
        }
        Clayfolk.LOG.info("Rumor client test passed");
    }

    private int relationWith(int city) {
        return server(p -> {
            var c = Clayfolk.cities().seen().cities().get(city);
            var r = c == null ? null : c.relations().get(p.getStringUUID());
            return r == null ? 0 : r.trust();
        });
    }

    private static Trip runner(java.util.Collection<Trip> trips) {
        return trips.stream().filter(t -> t.what() == Trip.What.RUNNER).findFirst().orElse(null);
    }
}

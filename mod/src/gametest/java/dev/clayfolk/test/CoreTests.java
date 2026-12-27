package dev.clayfolk.test;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.bridge.ClayCore;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

/** Runs inside a real server. With the core missing, checks that it copes. */
public final class CoreTests {
    private static final boolean MISSING = System.getProperty("clayfolk.core") != null;

    @GameTest(maxTicks = 200)
    public void simulationKeepsPaceWithTheGame(GameTestHelper test) {
        ClayCore.Status before = Clayfolk.status();
        if (MISSING) {
            test.assertTrue(before == null, "cities should be paused");
        } else {
            test.assertTrue(before != null, "cities should be running");
        }
        // Reaching this point at all shows the server is still ticking.
        test.runAfterDelay(100, () -> {
            ClayCore.Status after = Clayfolk.status();
            if (MISSING) {
                test.assertTrue(after == null, "cities should stay paused");
            } else {
                long moved = after.wantedTick() - before.wantedTick();
                test.assertTrue(moved >= 99 && moved <= 101, "100 game ticks asked for " + moved);
                test.assertTrue(after.behind() < 20, "the core is " + after.behind() + " ticks behind");
                test.assertTrue(after.people() > 0 && after.cities() > 0, "nobody lives here: " + after);
            }
            test.succeed();
        });
    }

    @GameTest
    public void commandAnswers(GameTestHelper test) {
        var server = test.getLevel().getServer();
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "clayfolk");
        String says = Clayfolk.cities().describe();
        if (MISSING) {
            test.assertTrue(says.contains("cities are paused: Could not load the Clayfolk core on ") && says.contains("missing"), "unclear: " + says);
        } else {
            test.assertTrue(says.startsWith("Clayfolk day "), "not running: " + says);
        }
        test.succeed();
    }
}

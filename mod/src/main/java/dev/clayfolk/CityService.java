package dev.clayfolk;

import dev.clayfolk.bridge.ClayCore;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * Runs the city simulation alongside one Minecraft server. If the core cannot
 * load or fails, cities pause and the game carries on.
 */
final class CityService {
    private ClayCore core;
    private String paused = "no world is running";

    void start(long seed) {
        stop();
        try {
            // Half the processors, so the game always has room.
            int threads = Math.max(1, Runtime.getRuntime().availableProcessors() / 2);
            core = ClayCore.start(readBalance(), seed, threads);
            Clayfolk.LOG.info("Clayfolk core started");
        } catch (IOException e) {
            pause(e.getMessage(), e);
        }
    }

    void tick() {
        if (core == null) return;
        try {
            if (!core.tick()) pause("the simulation stopped after an internal error", null);
        } catch (IllegalStateException e) {
            pause(e.getMessage(), e);
        }
    }

    void stop() {
        if (core == null) return;
        ClayCore.Status s = core.status();
        close();
        paused = "no world is running";
        Clayfolk.LOG.info("Clayfolk core stopped at tick {}", s.tick());
    }

    ClayCore.Status status() {
        return core == null ? null : core.status();
    }

    String describe() {
        if (core == null) return "Clayfolk cities are paused: " + paused;
        ClayCore.Status s = core.status();
        return "Clayfolk day " + s.tick() / 24_000 + " (tick " + s.tick() + ", " + s.behind() + " behind): "
                + s.cities() + " camps and cities, " + s.people() + " people, " + s.strays() + " strays";
    }

    private void pause(String reason, Throwable cause) {
        close();
        paused = reason;
        Clayfolk.LOG.error("Clayfolk cities are paused: {}", reason, cause);
    }

    private void close() {
        if (core == null) return;
        ClayCore c = core;
        core = null;
        c.close();
    }

    private static String readBalance() throws IOException {
        try (InputStream in = CityService.class.getResourceAsStream("/clayfolk/balance.toml")) {
            if (in == null) throw new IOException("This Clayfolk jar does not include its balance file");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}

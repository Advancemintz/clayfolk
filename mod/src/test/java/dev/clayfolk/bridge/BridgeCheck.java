package dev.clayfolk.bridge;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Runs the real native core from plain Java, without Minecraft.
 * Arguments: library file, balance file.
 */
public final class BridgeCheck {
    public static void main(String[] args) throws Exception {
        Path lib = Path.of(args[0]);
        String config = Files.readString(Path.of(args[1]));

        expect(NativeFiles.resourceName("Windows 11", "amd64").equals("natives/windows-x86_64/clay_ffi.dll"), "Windows name");
        expect(NativeFiles.resourceName("Mac OS X", "aarch64").equals("natives/macos-aarch64/libclay_ffi.dylib"), "Mac name");
        fails(() -> NativeFiles.resourceName("Linux", "riscv64"), "riscv64");
        fails(() -> ClayCore.start(lib.resolveSibling("missing.so"), config, 1, 1), "Could not load");
        fails(() -> ClayCore.start(lib, "nonsense", 1, 1), "did not start");

        ClayCore.Status first = run(lib, config, 1);
        ClayCore.Status again = run(lib, config, 4);
        expect(first.equals(again), "same seed gave " + first + " then " + again);
        expect(first.clayError() == 0, "clay is conserved");
        System.out.println("After 20 days: " + first);

        ClayCore core = ClayCore.start(lib, config, 1, 1);
        core.close();
        core.close();
        expect(!core.tick(), "a closed core refuses ticks");
        System.out.println("Bridge check passed");
    }

    private static ClayCore.Status run(Path lib, String config, int threads) throws Exception {
        int ticks = 20 * 24_000;
        try (ClayCore core = ClayCore.start(lib, config, 7, threads)) {
            long worst = 0, start = System.nanoTime();
            for (int i = 0; i < ticks; i++) {
                long t = System.nanoTime();
                expect(core.tick(), "core kept running");
                worst = Math.max(worst, System.nanoTime() - t);
            }
            long each = (System.nanoTime() - start) / ticks;
            System.out.printf("%d threads: %d ns per tick call, slowest %d us%n", threads, each, worst / 1000);
            long limit = System.nanoTime() + 30_000_000_000L;
            while (core.status().behind() > 0) {
                expect(System.nanoTime() < limit, "core caught up");
                Thread.sleep(1);
            }
            return core.status();
        }
    }

    private interface Action { void run() throws Exception; }

    private static void fails(Action a, String reason) throws Exception {
        try {
            a.run();
        } catch (IOException e) {
            expect(e.getMessage().contains(reason), "reason was: " + e.getMessage());
            return;
        }
        throw new AssertionError("expected a failure mentioning " + reason);
    }

    private static void expect(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }
}

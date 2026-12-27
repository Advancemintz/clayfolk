package dev.clayfolk.bridge;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Runs the real native core from plain Java, without Minecraft.
 * Arguments: library file, or "bundled" for the one in the jar, and balance file.
 */
public final class BridgeCheck {
    public static void main(String[] args) throws Exception {
        Path lib = args[0].equals("bundled") ? null : Path.of(args[0]);
        String config = Files.readString(Path.of(args[1]));

        expect(NativeFiles.resourceName("Windows 11", "amd64").equals("natives/windows-x86_64/clay_ffi.dll"), "Windows name");
        expect(NativeFiles.resourceName("Mac OS X", "aarch64").equals("natives/macos-aarch64/libclay_ffi.dylib"), "Mac name");
        fails(() -> NativeFiles.resourceName("Linux", "riscv64"), "riscv64");
        fails(() -> ClayCore.start(Path.of("missing.so").toAbsolutePath(), config, 1, 1), "Could not load");
        fails(() -> ClayCore.start(lib, "nonsense", 1, 1), "did not start");

        ClayCore.Status first = run(lib, config, 1);
        ClayCore.Status again = run(lib, config, 4);
        expect(first.equals(again), "same seed gave " + first + " then " + again);
        expect(first.clayError() == 0, "clay is conserved");
        System.out.println("After 20 days: " + first);

        ClayCore core = ClayCore.start(lib, config, 1, 1);
        core.close();
        core.close();
        expect(!core.tick(1), "a closed core refuses ticks");
        remembers(lib, config);
        System.out.println("Bridge check passed");
    }

    /** A core started from another's save carries on exactly as the first one does. */
    private static void remembers(Path lib, String config) throws Exception {
        String ask = "{\"cities\":[0],\"spots\":[[5000,5000]],\"range\":2000}";
        String land = "0".repeat(50) + "1".repeat(9950); // the far edge is sea
        try (ClayCore a = ClayCore.start(lib, config, ClayCore.how(3, 2, land), new byte[0])) {
            a.tick(10 * 24_000);
            act(a, "[{\"act\":\"deed\",\"city\":0,\"player\":\"me\",\"deed\":\"gift\",\"weight\":2},{\"act\":\"give\",\"city\":0,\"pieces\":64}]");
            byte[] saved = wait(a::save);
            fails(() -> ClayCore.start(lib, config, ClayCore.how(3, 2, ""), "junk".getBytes()), "did not start");
            try (ClayCore b = ClayCore.start(lib, config, ClayCore.how(3, 1, ""), saved)) {
                expect(b.status().tick() == 10 * 24_000, "saved partway, at tick " + b.status().tick());
                for (ClayCore c : new ClayCore[] {a, b}) {
                    wait(() -> c.view(ask)); // drops old news, which is not saved
                    c.tick(5 * 24_000);
                }
                // Answers can come from partway through, so let both finish.
                wait(() -> a.status().behind() == 0 && b.status().behind() == 0 ? true : null);
                String one = wait(() -> a.view(ask)), two = wait(() -> b.view(ask));
                expect(one.contains("\"player\":\"me\""), "the gift was forgotten: " + one);
                int at = 0;
                while (at < Math.min(one.length(), two.length()) && one.charAt(at) == two.charAt(at)) at++;
                int from = Math.max(0, at - 200);
                expect(one.equals(two), "the reloaded core went another way:\n" + one.substring(from, Math.min(one.length(), at + 200))
                        + "\n" + two.substring(from, Math.min(two.length(), at + 200)));
            }
            try {
                act(a, "nonsense");
                throw new AssertionError("nonsense was accepted");
            } catch (IllegalStateException e) {
                expect(a.status() != null, "bad input stopped the core");
            }
        }
    }

    private static void act(ClayCore core, String json) throws Exception {
        wait(() -> core.act(json) ? true : null);
    }

    private static <T> T wait(java.util.function.Supplier<T> ask) throws Exception {
        long limit = System.nanoTime() + 30_000_000_000L;
        for (T answer; ; Thread.sleep(1)) {
            if ((answer = ask.get()) != null) return answer;
            expect(System.nanoTime() < limit, "the core answered");
        }
    }

    private static ClayCore.Status run(Path lib, String config, int threads) throws Exception {
        int ticks = 20 * 24_000;
        try (ClayCore core = ClayCore.start(lib, config, 7, threads)) {
            long worst = 0, start = System.nanoTime();
            for (int i = 0; i < ticks; i++) {
                long t = System.nanoTime();
                expect(core.tick(1), "core kept running");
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

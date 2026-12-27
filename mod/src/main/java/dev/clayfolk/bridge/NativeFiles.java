package dev.clayfolk.bridge;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/** Finds the right native library inside the jar and unpacks it. */
final class NativeFiles {
    private static final String PREFIX = "clayfolk-core-";

    private NativeFiles() {}

    /** For example {@code natives/linux-x86_64/libclay_ffi.so}. */
    static String resourceName(String os, String arch) throws IOException {
        String o = os.toLowerCase(Locale.ROOT);
        String a = switch (arch.toLowerCase(Locale.ROOT)) {
            case "amd64", "x86_64" -> "x86_64";
            case "aarch64", "arm64" -> "aarch64";
            default -> throw new IOException("Clayfolk has no core for processor type " + arch);
        };
        if (o.contains("win")) return "natives/windows-" + a + "/clay_ffi.dll";
        if (o.contains("mac")) return "natives/macos-" + a + "/libclay_ffi.dylib";
        if (o.contains("linux")) return "natives/linux-" + a + "/libclay_ffi.so";
        throw new IOException("Clayfolk has no core for " + os);
    }

    /** Where to try unpacking to. Some hosts forbid running anything from their temporary folder. */
    static List<Path> places() {
        return List.of(Path.of(System.getProperty("java.io.tmpdir")), Path.of(".clayfolk").toAbsolutePath());
    }

    static Path unpack(Path place) throws IOException {
        String name = resourceName(System.getProperty("os.name"), System.getProperty("os.arch"));
        try (InputStream in = NativeFiles.class.getClassLoader().getResourceAsStream(name)) {
            if (in == null) throw new IOException("This Clayfolk jar does not include " + name);
            Files.createDirectories(place);
            String file = name.substring(name.lastIndexOf('/') + 1);
            tidy(place, file);
            Path dir = Files.createTempDirectory(place, PREFIX);
            Path path = dir.resolve(file);
            dir.toFile().deleteOnExit();
            path.toFile().deleteOnExit(); // last in, first deleted
            Files.copy(in, path);
            return path;
        }
    }

    /** Windows cannot delete a library while it is loaded, so clear up after earlier games instead. */
    private static void tidy(Path place, String file) {
        if (!file.endsWith(".dll")) return;
        try (DirectoryStream<Path> old = Files.newDirectoryStream(place, PREFIX + "*")) {
            for (Path dir : old) {
                try {
                    // Fails, harmlessly, for a game that is still running.
                    if (Files.deleteIfExists(dir.resolve(file))) Files.deleteIfExists(dir);
                } catch (IOException e) {
                    // Left for next time.
                }
            }
        } catch (IOException | DirectoryIteratorException e) {
            // Only tidying: never a reason not to start.
        }
    }
}

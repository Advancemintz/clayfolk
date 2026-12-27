package dev.clayfolk.bridge;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/** Finds the right native library inside the jar and unpacks it. */
final class NativeFiles {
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

    static Path unpack() throws IOException {
        String name = resourceName(System.getProperty("os.name"), System.getProperty("os.arch"));
        try (InputStream in = NativeFiles.class.getClassLoader().getResourceAsStream(name)) {
            if (in == null) throw new IOException("This Clayfolk jar does not include " + name);
            Path dir = Files.createTempDirectory("clayfolk");
            Path file = dir.resolve(name.substring(name.lastIndexOf('/') + 1));
            Files.copy(in, file);
            file.toFile().deleteOnExit();
            dir.toFile().deleteOnExit();
            return file;
        }
    }
}

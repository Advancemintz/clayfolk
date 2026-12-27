package dev.clayfolk.bridge;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_BYTE;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

/**
 * One running simulation in the Rust core. Use it from a single thread. Knows
 * nothing about Minecraft, so it can be tested alone.
 */
public final class ClayCore implements AutoCloseable {
    /** Must match VERSION in clay-ffi. */
    private static final int VERSION = 1;
    private static final int STATUS_LEN = 7;
    private static final int ERROR_LEN = 512;

    /** What the simulation last reported. It may lag the game slightly. */
    public record Status(long tick, long wantedTick, long cities, long people, long strays, long events, long clayError) {
        public long behind() {
            return Math.max(0, wantedTick - tick);
        }
    }

    /** The native functions. Loaded once and kept until the game exits. */
    private record Library(MethodHandle create, MethodHandle tick, MethodHandle status, MethodHandle destroy) {}

    private static Library library;

    private final Library lib;
    private final Arena arena = Arena.ofConfined();
    private final MemorySegment statusBuffer = arena.allocate(JAVA_LONG, STATUS_LEN);
    private MemorySegment handle;

    private ClayCore(Library lib, MemorySegment handle) {
        this.lib = lib;
        this.handle = handle;
    }

    /**
     * Starts a simulation with the library bundled in the jar, or the file
     * named by {@code -Dclayfolk.core=...}.
     */
    public static ClayCore start(String config, long seed, int threads) throws IOException {
        String file = System.getProperty("clayfolk.core");
        return start(load(file == null ? null : Path.of(file)), config, seed, threads);
    }

    /** Starts a simulation with a library file, for tests. */
    static ClayCore start(Path file, String config, long seed, int threads) throws IOException {
        return start(load(file), config, seed, threads);
    }

    private static ClayCore start(Library lib, String config, long seed, int threads) throws IOException {
        try (Arena temp = Arena.ofConfined()) {
            byte[] text = config.getBytes(StandardCharsets.UTF_8);
            MemorySegment error = temp.allocate(ERROR_LEN);
            MemorySegment handle = (MemorySegment) lib.create.invokeExact(
                    temp.allocateFrom(JAVA_BYTE, text), (long) text.length, seed, threads, error, (long) ERROR_LEN);
            if (handle.equals(MemorySegment.NULL)) {
                throw new IOException("The Clayfolk core did not start: " + error.getString(0));
            }
            return new ClayCore(lib, handle);
        } catch (IOException e) {
            throw e;
        } catch (Throwable t) {
            throw new IOException("Could not call the Clayfolk core", t);
        }
    }

    private static synchronized Library load(Path file) throws IOException {
        if (library != null) return library;
        try {
            Path path = file != null ? file : NativeFiles.unpack();
            SymbolLookup symbols = SymbolLookup.libraryLookup(path, Arena.global());
            Linker linker = Linker.nativeLinker();
            int version = (int) bind(linker, symbols, "clay_version", FunctionDescriptor.of(JAVA_INT)).invokeExact();
            if (version != VERSION) {
                throw new IOException("Clayfolk core is version " + version + ", expected " + VERSION);
            }
            ValueLayout.OfLong size = JAVA_LONG;
            library = new Library(
                    bind(linker, symbols, "clay_create", FunctionDescriptor.of(ADDRESS, ADDRESS, size, JAVA_LONG, JAVA_INT, ADDRESS, size)),
                    bind(linker, symbols, "clay_tick", FunctionDescriptor.of(JAVA_INT, ADDRESS)),
                    bind(linker, symbols, "clay_status", FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, JAVA_INT)),
                    bind(linker, symbols, "clay_destroy", FunctionDescriptor.ofVoid(ADDRESS)));
            return library;
        } catch (IOException e) {
            throw e;
        } catch (Throwable t) {
            throw new IOException("Could not load the Clayfolk core", t);
        }
    }

    private static MethodHandle bind(Linker linker, SymbolLookup symbols, String name, FunctionDescriptor type) throws IOException {
        MemorySegment symbol = symbols.find(name).orElseThrow(() -> new IOException("Clayfolk core is missing " + name));
        return linker.downcallHandle(symbol, type);
    }

    /** Asks for one more tick and returns at once. False once the core has failed. */
    public boolean tick() {
        if (handle == null) return false;
        try {
            return (int) lib.tick.invokeExact(handle) == 1;
        } catch (Throwable t) {
            throw new IllegalStateException("Clayfolk core call failed", t);
        }
    }

    public Status status() {
        if (handle == null) throw new IllegalStateException("The Clayfolk core is closed");
        try {
            int n = (int) lib.status.invokeExact(handle, statusBuffer, STATUS_LEN);
            if (n != STATUS_LEN) throw new IllegalStateException("Clayfolk core sent " + n + " values");
        } catch (RuntimeException e) {
            throw e;
        } catch (Throwable t) {
            throw new IllegalStateException("Clayfolk core call failed", t);
        }
        return new Status(at(0), at(1), at(2), at(3), at(4), at(5), at(6));
    }

    private long at(int i) {
        return statusBuffer.getAtIndex(JAVA_LONG, i);
    }

    /** Stops the simulation. Safe to call twice. */
    @Override
    public void close() {
        if (handle == null) return;
        MemorySegment h = handle;
        handle = null;
        try {
            lib.destroy.invokeExact(h);
        } catch (Throwable t) {
            throw new IllegalStateException("Clayfolk core call failed", t);
        } finally {
            arena.close();
        }
    }
}

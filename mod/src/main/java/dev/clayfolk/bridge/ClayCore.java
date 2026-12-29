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
import java.nio.file.InvalidPathException;
import java.nio.file.Path;

/**
 * One running simulation in the Rust core. Use it from a single thread. Knows
 * nothing about Minecraft, so it can be tested alone.
 */
public final class ClayCore implements AutoCloseable {
    /** Must match VERSION in clay-ffi. */
    private static final int VERSION = 2;
    private static final int STATUS_LEN = 7;
    private static final int ERROR_LEN = 512;
    private static final int ACT = 1, VIEW = 2, SAVE = 3, BUSY = -1;

    /** What the simulation last reported. It may lag the game slightly. */
    public record Status(long tick, long wantedTick, long cities, long people, long strays, long events, long clayError) {
        public long behind() {
            return Math.max(0, wantedTick - tick);
        }
    }

    /** The native functions. Loaded once and kept until the game exits. */
    private record Library(MethodHandle create, MethodHandle tick, MethodHandle call, MethodHandle status, MethodHandle destroy) {}

    private static Library library;

    private final Library lib;
    private final Arena arena = Arena.ofConfined();
    private final MemorySegment statusBuffer = arena.allocate(JAVA_LONG, STATUS_LEN);
    private final MemorySegment answer = arena.allocate(ADDRESS);
    private final MemorySegment answerLength = arena.allocate(JAVA_LONG);
    private MemorySegment handle;

    private ClayCore(Library lib, MemorySegment handle) {
        this.lib = lib;
        this.handle = handle;
    }

    /**
     * Starts a simulation with the library bundled in the jar, or the file
     * named by {@code -Dclayfolk.core=...}.
     */
    public static ClayCore start(String config, String how, byte[] saved) throws IOException {
        String file = System.getProperty("clayfolk.core");
        try {
            return start(load(file == null ? null : Path.of(file)), config, how, saved);
        } catch (InvalidPathException e) {
            throw new IOException("-Dclayfolk.core is not a file name: " + file, e);
        }
    }

    /** How to start a new world. {@code land} is a square of '1' for dry and '0' for wet, or empty. */
    public static String how(long seed, int threads, String land) {
        return how(seed, threads, land, false);
    }

    /** The same for the world below, which has numbers of its own in the balance file. */
    public static String how(long seed, int threads, String land, boolean below) {
        return "{\"seed\":" + Long.toUnsignedString(seed) + ",\"threads\":" + threads + ",\"land\":\"" + land + "\",\"below\":" + below + "}";
    }

    /** Starts a simulation with a library file, for tests. */
    static ClayCore start(Path file, String config, long seed, int threads) throws IOException {
        return start(load(file), config, how(seed, threads, ""), new byte[0]);
    }

    static ClayCore start(Path file, String config, String how, byte[] saved) throws IOException {
        return start(load(file), config, how, saved);
    }

    private static ClayCore start(Library lib, String config, String how, byte[] saved) throws IOException {
        try (Arena temp = Arena.ofConfined()) {
            byte[] text = config.getBytes(StandardCharsets.UTF_8);
            byte[] start = how.getBytes(StandardCharsets.UTF_8);
            MemorySegment error = temp.allocate(ERROR_LEN);
            MemorySegment handle = (MemorySegment) lib.create.invokeExact(
                    temp.allocateFrom(JAVA_BYTE, text), (long) text.length, temp.allocateFrom(JAVA_BYTE, start), (long) start.length,
                    temp.allocateFrom(JAVA_BYTE, saved), (long) saved.length, error, (long) ERROR_LEN);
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
            SymbolLookup symbols = file != null ? open(file) : openBundled();
            Linker linker = Linker.nativeLinker();
            int version = (int) bind(linker, symbols, "clay_version", FunctionDescriptor.of(JAVA_INT)).invokeExact();
            if (version != VERSION) {
                throw new IOException("Clayfolk core is version " + version + ", expected " + VERSION);
            }
            ValueLayout.OfLong size = JAVA_LONG;
            library = new Library(
                    bind(linker, symbols, "clay_create", FunctionDescriptor.of(ADDRESS, ADDRESS, size, ADDRESS, size, ADDRESS, size, ADDRESS, size)),
                    bind(linker, symbols, "clay_tick", FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT)),
                    bind(linker, symbols, "clay_call", FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT, ADDRESS, size, ADDRESS, ADDRESS)),
                    bind(linker, symbols, "clay_status", FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, JAVA_INT)),
                    bind(linker, symbols, "clay_destroy", FunctionDescriptor.ofVoid(ADDRESS)));
            return library;
        } catch (IOException e) {
            throw e;
        } catch (Throwable t) {
            throw new IOException("Could not load the Clayfolk core on " + machine() + ": " + reason(t), t);
        }
    }

    private static SymbolLookup openBundled() throws IOException {
        IOException failed = null;
        for (Path place : NativeFiles.places()) {
            try {
                return open(NativeFiles.unpack(place));
            } catch (IOException e) {
                if (failed == null) failed = e;
                else failed.addSuppressed(e);
            }
        }
        throw failed;
    }

    private static SymbolLookup open(Path path) throws IOException {
        try {
            return SymbolLookup.libraryLookup(path, Arena.global());
        } catch (IllegalArgumentException e) { // what Java throws for a library the system refuses
            throw new IOException("Could not load the Clayfolk core on " + machine() + ": the system refused " + path, e);
        }
    }

    private static String machine() {
        return System.getProperty("os.name") + " (" + System.getProperty("os.arch") + ")";
    }

    private static String reason(Throwable t) {
        return t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
    }

    private static MethodHandle bind(Linker linker, SymbolLookup symbols, String name, FunctionDescriptor type) throws IOException {
        MemorySegment symbol = symbols.find(name).orElseThrow(() -> new IOException("Clayfolk core is missing " + name));
        return linker.downcallHandle(symbol, type);
    }

    /** Reports things that happened in the game, as a JSON list. False if the core is busy: try again next tick. */
    public boolean act(String json) {
        return call(ACT, json) != null;
    }

    /** Asks about cities and deposits. Null if the core is busy: try again next tick. */
    public String view(String json) {
        byte[] b = call(VIEW, json);
        return b == null ? null : new String(b, StandardCharsets.UTF_8);
    }

    /** The whole simulation, to pass to {@link #start} later. Null if the core is busy. */
    public byte[] save() {
        // Partway through a skipped night, the rest of it would be lost.
        Status now = status();
        if (now == null || now.behind() > 0) return null;
        return call(SAVE, "");
    }

    private byte[] call(int kind, String json) {
        if (handle == null) throw new IllegalStateException("The Clayfolk core is closed");
        try (Arena temp = Arena.ofConfined()) {
            byte[] text = json.getBytes(StandardCharsets.UTF_8);
            int code = (int) lib.call.invokeExact(handle, kind, temp.allocateFrom(JAVA_BYTE, text), (long) text.length, answer, answerLength);
            if (code == BUSY) return null;
            byte[] b = answer.get(ADDRESS, 0).reinterpret(answerLength.get(JAVA_LONG, 0)).toArray(JAVA_BYTE);
            if (code != 0) throw new IllegalStateException("Clayfolk core: " + new String(b, StandardCharsets.UTF_8));
            return b;
        } catch (RuntimeException e) {
            throw e;
        } catch (Throwable t) {
            throw new IllegalStateException("Clayfolk core call failed", t);
        }
    }

    /** Asks for more ticks and returns at once. False once the core has failed. */
    public boolean tick(int n) {
        if (handle == null) return false;
        try {
            return (int) lib.tick.invokeExact(handle, n) == 1;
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

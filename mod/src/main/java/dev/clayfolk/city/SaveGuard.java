package dev.clayfolk.city;

import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Decoder;
import com.mojang.serialization.DynamicOps;
import dev.clayfolk.Clayfolk;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.TreeMap;
import java.util.function.Function;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.SemanticVersion;
import net.fabricmc.loader.api.Version;
import net.fabricmc.loader.api.VersionParsingException;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.LevelResource;

/**
 * Keeps saved cities safe. Minecraft starts afresh when it cannot read a file, and
 * the next save would write over the cities, so whatever is not understood here
 * pauses them instead, and the file stays as it is.
 */
final class SaveGuard {
    /**
     * Versions before 0.17.0 look at no version number, and would drop whatever they
     * don't know. They read the core first and expect a list here, so they stop at
     * this text, show it, and leave the save alone.
     */
    private static final byte[] BEFORE = "{\"deposits\":\"this world was last played with Clayfolk 0.17.0 or newer, so please use that version\",\"world\":".getBytes(StandardCharsets.UTF_8);

    /** Many numbers, kept small. A stream must never be the default for a missing field, as it can be used only once. */
    static final Codec<List<Long>> LONGS = Codec.LONG_STREAM.xmap(s -> s.boxed().toList(), l -> l.stream().mapToLong(x -> x));

    private static final String PLAYED = "this world was last played with Clayfolk ";

    private static final String BEFORE_VERSION = ".before-";
    private static final int COPIES = 3;

    private SaveGuard() {}

    static byte[] wrap(byte[] core) {
        if (core.length == 0) return core;
        byte[] out = Arrays.copyOf(BEFORE, BEFORE.length + core.length + 1);
        System.arraycopy(core, 0, out, BEFORE.length, core.length);
        out[out.length - 1] = '}';
        return out;
    }

    /** Older saves are not wrapped. */
    static byte[] unwrap(byte[] saved) {
        boolean wrapped = saved.length > BEFORE.length && Arrays.equals(saved, 0, BEFORE.length, BEFORE, 0, BEFORE.length);
        return wrapped ? Arrays.copyOfRange(saved, BEFORE.length, saved.length - 1) : saved;
    }

    /** The version that is running, such as "0.17.0". */
    static String version() {
        return FabricLoader.getInstance().getModContainer("clayfolk").orElseThrow().getMetadata().getVersion().getFriendlyString();
    }

    /** Whether a save by {@code by} may hold what {@code here} does not know. The last number is only for fixes. */
    static boolean newer(String by, String here) {
        try {
            return Version.parse(by) instanceof SemanticVersion a && Version.parse(here) instanceof SemanticVersion b
                    && (a.getVersionComponent(0) != b.getVersionComponent(0) ? a.getVersionComponent(0) > b.getVersionComponent(0) : a.getVersionComponent(1) > b.getVersionComponent(1));
        } catch (VersionParsingException e) {
            return false;
        }
    }

    /** Reads all of it, or gives what {@code failed} makes of the reason. */
    static <T> Codec<T> strict(Codec<T> codec, Function<String, T> failed) {
        return Codec.of(codec, new Decoder<T>() {
            @Override
            public <R> DataResult<Pair<T, R>> decode(DynamicOps<R> ops, R in) {
                // First, as a newer save may well be unreadable too.
                String by = ops.get(in, "version").flatMap(ops::getStringValue).result().orElse("");
                if (newer(by, version())) return DataResult.success(Pair.of(failed.apply(PLAYED + by + ", which is newer than " + version()), in));
                DataResult<Pair<T, R>> read = codec.decode(ops, in);
                return read.error().map(e -> DataResult.success(Pair.of(failed.apply("the saved cities could not be read: " + e.message()), in))).orElse(read);
            }
        });
    }

    /** A list without those that make no sense any more, such as a tool from a mod that is gone. */
    static <T> Codec<List<T>> forgiving(Codec<T> codec) {
        return Codec.of(codec.listOf(), new Decoder<List<T>>() {
            @Override
            public <R> DataResult<Pair<List<T>, R>> decode(DynamicOps<R> ops, R in) {
                return ops.getStream(in).map(all -> {
                    List<T> out = new ArrayList<>();
                    all.forEach(x -> codec.parse(ops, x).resultOrPartial(e -> Clayfolk.LOG.warn("Left something out of the saved cities: {}", e)).ifPresent(out::add));
                    return Pair.of(out, in);
                });
            }
        });
    }

    static ClaySave read(ServerLevel level) throws IOException {
        var storage = level.getDataStorage();
        Path file = storage.getDataFile(ClaySave.TYPE.id());
        ClaySave save = storage.get(ClaySave.TYPE);
        // Either there was none, or it was no use at all.
        if (save == null && !Files.exists(file)) return storage.computeIfAbsent(ClaySave.TYPE);
        String wrong = save == null ? "the file with the saved cities is damaged" : save.wrong;
        if (wrong == null) {
            if (save.by != null && !save.by.equals(version())) copy(file, version());
            return save;
        }
        if (wrong.contains(PLAYED)) throw new IOException(wrong + ". Install that version or a newer one to go on");
        Path copy = file.resolveSibling(file.getFileName() + ".broken");
        if (!Files.exists(copy)) Files.copy(file, copy);
        Path inside = level.getServer().getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().relativize(file.toAbsolutePath().normalize());
        throw new IOException(wrong + ". To go on, close the world and put a backup of " + inside + " in its place, in the folder of this world, or delete that file to start with new cities. A copy of it is beside it, called " + copy.getFileName());
    }

    /**
     * Keeps the file as an older version left it, before this one writes over it: if the cities turn out wrong,
     * that is the way back. Only the newest {@link #COPIES} stay.
     */
    static void copy(Path file, String version) {
        String start = file.getFileName() + BEFORE_VERSION;
        try {
            Files.copy(file, file.resolveSibling(start + version), StandardCopyOption.REPLACE_EXISTING);
            TreeMap<SemanticVersion, Path> all = new TreeMap<>();
            try (var files = Files.list(file.getParent())) {
                for (Path f : files.filter(f -> f.getFileName().toString().startsWith(start)).toList()) {
                    try {
                        all.put(SemanticVersion.parse(f.getFileName().toString().substring(start.length())), f);
                    } catch (VersionParsingException e) {
                        // Not one of these, so not ours to delete.
                    }
                }
            }
            while (all.size() > COPIES) Files.delete(all.pollFirstEntry().getValue());
            Clayfolk.LOG.info("These cities were last saved by another version of Clayfolk. A copy from before {} is in {}", version, file.resolveSibling(start + version));
        } catch (IOException e) {
            Clayfolk.LOG.warn("Could not keep a copy of the saved cities from before {}", version, e);
        }
    }
}

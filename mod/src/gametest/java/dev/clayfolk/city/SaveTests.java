package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.bridge.ClayCore;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CollectionTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;

/** What becomes of saved cities when versions change or files break. */
public final class SaveTests {
    private static final int DAY = 24_000;

    /** Every version whose save is kept, as each file in the folder counts. */
    private static List<String> versions() throws IOException {
        Path folder = FabricLoader.getInstance().getModContainer("clayfolk-test").orElseThrow().findPath("old").orElseThrow();
        try (var files = Files.list(folder)) {
            return files.map(f -> f.getFileName().toString()).filter(f -> f.endsWith(".dat")).map(f -> f.substring(0, f.length() - 4)).sorted().toList();
        }
    }

    /** Each was made and saved by that version's own game. */
    static CompoundTag old(String version) throws IOException {
        try (InputStream in = SaveTests.class.getResourceAsStream("/old/" + version + ".dat")) {
            return NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap()).getCompoundOrEmpty("data");
        }
    }

    private static ClaySave read(GameTestHelper test, Tag tag) {
        return ClaySave.CODEC.parse(test.getLevel().registryAccess().createSerializationContext(NbtOps.INSTANCE), tag).getOrThrow();
    }

    private static CompoundTag write(GameTestHelper test, ClaySave save) {
        return (CompoundTag) ClaySave.CODEC.encodeStart(test.getLevel().registryAccess().createSerializationContext(NbtOps.INSTANCE), save).getOrThrow();
    }

    /** Everything that {@code was} holds must still be there. The core has tests of its own. */
    private static void kept(GameTestHelper test, Tag was, Tag is, String at) {
        if (was instanceof CompoundTag a && is instanceof CompoundTag b) {
            for (String k : a.keySet()) {
                if (at.isEmpty() && (k.equals("core") || k.equals("version"))) continue;
                // Long walls from before there were gates are gone over once more, to give them some.
                if (at.startsWith(".long_walls[") && k.equals("done") && !a.contains("stretches")) continue;
                if (!b.contains(k) && a.get(k) instanceof CollectionTag c && c.isEmpty()) continue;
                test.assertTrue(b.contains(k), at + "." + k + " is gone, it was " + a.get(k));
                kept(test, a.get(k), b.get(k), at + "." + k);
            }
        } else if (was instanceof ListTag a && is instanceof ListTag b) {
            test.assertTrue(a.size() == b.size(), at + " had " + a.size() + " and has " + b.size());
            for (int i = 0; i < a.size(); i++) kept(test, a.get(i), b.get(i), at + "[" + i + "]");
        } else test.assertTrue(was.equals(is), at + " was " + was + " and is " + is);
    }

    @GameTest(maxTicks = 100)
    public void oldWorldsGoOn(GameTestHelper test) throws IOException {
        if (Clayfolk.cities().paused()) {
            test.succeed();
            return;
        }
        String config = Cities.readBalance();
        List<String> versions = versions();
        test.assertTrue(versions.containsAll(List.of("0.10.0", "0.11.0", "0.12.0", "0.13.0", "0.14.0", "0.15.0", "0.16.0")), "saves are missing, only " + versions);
        for (String version : versions) {
            CompoundTag was = old(version);
            ClaySave save = read(test, was);
            test.assertTrue(save.wrong == null, version + ": " + save.wrong);
            test.assertTrue(!save.sites.isEmpty() && save.sites.stream().anyMatch(s -> s.buildings.size() > 20), version + " has no city worth the name");
            kept(test, was, write(test, save), "");
            byte[] core = save.core;
            for (int turn = 0; turn < 2; turn++) {
                try (ClayCore c = ClayCore.start(config, ClayCore.how(1, 2, ""), core)) {
                    long before = c.status().cities();
                    test.assertTrue(before > 0, version + ": nobody is left");
                    for (int day = 0; day < 10; day++) {
                        c.tick(DAY);
                        await(c);
                        test.assertTrue(c.status().clayError() == 0, version + ": clay went wrong by " + c.status().clayError());
                    }
                    Clayfolk.LOG.info("A world from {}: {} cities, 10 days later {}", version, before, c.status());
                    core = c.save();
                }
            }
        }
        test.succeed();
    }

    private static void await(ClayCore c) {
        for (long end = System.nanoTime() + 20_000_000_000L; c.status().behind() > 0; ) {
            if (System.nanoTime() > end) throw new IllegalStateException("the core is too slow");
            Thread.onSpinWait();
        }
    }

    @GameTest
    public void nothingUnreadableIsTakenForNew(GameTestHelper test) throws IOException {
        // One city is damaged. It used to be dropped, or all of them with it.
        CompoundTag tag = old("0.16.0");
        tag.getListOrEmpty("sites").getCompoundOrEmpty(0).remove("center");
        String wrong = read(test, tag).wrong;
        test.assertTrue(wrong != null && wrong.contains("could not be read") && wrong.contains("center"), "not noticed: " + wrong);
        test.succeed();
    }

    @GameTest
    public void newerWorldsAreLeftAlone(GameTestHelper test) throws IOException {
        CompoundTag tag = old("0.16.0");
        tag.putString("version", "99.0.0");
        tag.remove("sites"); // who knows what they will look like
        String wrong = read(test, tag).wrong;
        test.assertTrue(wrong != null && wrong.contains("last played with Clayfolk 99.0.0"), "not noticed: " + wrong);
        String[][] pairs = {{"0.18.0", "0.17.0"}, {"0.17.1", "0.17.0"}, {"0.17.0", "0.17.0"}, {"0.9.0", "0.17.0"}, {"1.0.0", "0.17.0"}, {"0.17.0", "1.0.0"}, {"", "0.17.0"}};
        boolean[] newer = {true, false, false, false, true, false, false};
        for (int i = 0; i < pairs.length; i++) test.assertTrue(SaveGuard.newer(pairs[i][0], pairs[i][1]) == newer[i], String.join(" and ", pairs[i]));
        test.succeed();
    }

    /** They have no such check, but they expect a list of deposits before anything else. */
    @GameTest
    public void versionsBeforeThisStopAtTheCore(GameTestHelper test) throws IOException {
        ClaySave save = read(test, old("0.16.0"));
        CompoundTag tag = write(test, save);
        test.assertTrue(tag.getStringOr("version", "").equals(SaveGuard.version()), "saved without a version");
        String text = new String(tag.getByteArray("core").orElseThrow(), StandardCharsets.UTF_8);
        test.assertTrue(text.startsWith("{\"deposits\":\"this world was last played with Clayfolk 0.17.0 or newer"), text.substring(0, 80));
        test.assertTrue(java.util.Arrays.equals(read(test, tag).core, save.core), "the core came back changed");
        // One that was never started stays empty, which is how a new world is told from others.
        test.assertTrue(read(test, write(test, new ClaySave())).core.length == 0, "an empty core came back full");
        test.succeed();
    }

    @GameTest
    public void otherModsMayGo(GameTestHelper test) throws IOException {
        CompoundTag tag = old("0.16.0");
        ListTag loans = tag.getListOrEmpty("loans");
        test.assertTrue(!loans.isEmpty(), "nothing was lent");
        loans.getCompoundOrEmpty(0).getCompoundOrEmpty("stack").putString("id", "gone:shovel");
        CompoundTag gifts = tag.getListOrEmpty("sites").getCompoundOrEmpty(0).getCompoundOrEmpty("donated");
        gifts.putInt("gone:marble", 3);
        gifts.putInt("minecraft:oak_log", 7);
        ClaySave save = read(test, tag);
        test.assertTrue(save.wrong == null, "paused: " + save.wrong);
        test.assertTrue(save.loans.size() == loans.size() - 1, save.loans.size() + " tools left");
        test.assertTrue(save.sites.getFirst().donated.get(net.minecraft.world.level.block.Blocks.OAK_LOG) == 7 && save.sites.getFirst().donated.size() == gifts.size() - 1, "gifts: " + save.sites.getFirst().donated);
        test.succeed();
    }

    @GameTest
    public void onlyTheNewestCopiesStay(GameTestHelper test) throws IOException {
        Path folder = Files.createTempDirectory("clayfolk"), file = folder.resolve("cities.dat");
        Files.writeString(folder.resolve("cities.dat.before-mine"), "a player's own");
        for (String v : List.of("0.9.0", "0.10.0", "0.17.0", "0.18.0", "0.18.0")) {
            Files.writeString(file, "last saved before " + v);
            SaveGuard.copy(file, v);
        }
        try (var files = Files.list(folder)) {
            List<String> left = files.map(f -> f.getFileName().toString()).sorted().toList();
            test.assertTrue(left.equals(List.of("cities.dat", "cities.dat.before-0.10.0", "cities.dat.before-0.17.0", "cities.dat.before-0.18.0", "cities.dat.before-mine")), "left: " + left);
        }
        test.assertTrue(Files.readString(folder.resolve("cities.dat.before-0.17.0")).equals("last saved before 0.17.0"), "the wrong copy");
        try (var files = Files.list(folder)) {
            for (Path f : files.toList()) Files.delete(f);
        }
        Files.delete(folder);
        test.succeed();
    }
}

package dev.clayfolk.test;

import dev.clayfolk.Clayfolk;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;

/** Opens a world whose saved cities are damaged or too new. They must pause, say so, and stay in the file as they are. */
public final class SaveClientTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext game) {
        if (!Play.wanted(getClass())) return;
        TestWorldSave save;
        long people;
        try (TestSingleplayerContext world = game.worldBuilder().create()) {
            game.getInput().resizeWindow(1600, 900);
            Play.awaitCamps(game, world.getServer());
            world.getServer().runCommand("clayfolk skip 3");
            game.waitTicks(100);
            people = world.getServer().computeOnServer(s -> Clayfolk.status().people());
            save = world.getWorldSave();
        }
        Path file = save.getSaveDirectory().resolve("dimensions/minecraft/overworld/data/clayfolk/cities.dat");
        try {
            byte[] good = Files.readAllBytes(file);
            untouched(game, save, file, Arrays.copyOf(good, good.length / 2), "put a backup of dimensions/minecraft/overworld/data/clayfolk/cities.dat in its place", "save-damaged");
            Path copy = file.resolveSibling("cities.dat.broken");
            Play.check(Arrays.equals(Files.readAllBytes(copy), Arrays.copyOf(good, good.length / 2)), "no copy of the damaged file");
            untouched(game, save, file, Arrays.copyOf(good, good.length / 3), "is damaged", "save-damaged-again");
            Play.check(Files.size(copy) == good.length / 2, "the first copy was replaced");
            Files.delete(copy);
            Files.write(file, good);
            CompoundTag tag = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
            tag.getCompoundOrEmpty("data").putString("version", "99.0.0");
            NbtIo.writeCompressed(tag, file);
            untouched(game, save, file, Files.readAllBytes(file), "last played with Clayfolk 99.0.0", "save-newer");
            Play.check(!Files.exists(copy), "a copy, though nothing is broken");
            Path before = file.resolveSibling("cities.dat.before-" + version());
            Play.check(!Files.exists(before), "a copy, though no other version was here");
            // One from before 0.17.0 names no version.
            tag.getCompoundOrEmpty("data").remove("version");
            NbtIo.writeCompressed(tag, file);
            byte[] older = Files.readAllBytes(file);
            for (int turn = 0; turn < 2; turn++) {
                try (TestSingleplayerContext world = save.open()) {
                    game.waitTicks(20);
                    Play.check(!world.getServer().computeOnServer(s -> Clayfolk.cities().paused()), "an older world is paused");
                }
                Play.check(Arrays.equals(Files.readAllBytes(before), older), "opening " + turn + " kept no copy of the older save");
            }
            Files.write(file, good);
        } catch (IOException e) {
            throw new AssertionError(e);
        }
        try (TestSingleplayerContext world = save.open()) {
            game.waitTicks(20);
            long now = world.getServer().computeOnServer(s -> Clayfolk.cities().paused() ? -1 : Clayfolk.status().people());
            Play.check(now > people * 9 / 10, people + " people before, and " + now + " with the good file back");
        }
        Clayfolk.LOG.info("Save client test passed");
    }

    private static String version() {
        return net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer("clayfolk").orElseThrow().getMetadata().getVersion().getFriendlyString();
    }

    private static void untouched(ClientGameTestContext game, TestWorldSave save, Path file, byte[] bytes, String why, String picture) throws IOException {
        Files.write(file, bytes);
        try (TestSingleplayerContext world = save.open()) {
            game.waitTicks(20);
            String says = world.getServer().computeOnServer(s -> Clayfolk.cities().describe());
            Play.check(says.contains("cities are paused") && says.contains(why), "it says: " + says);
            world.getServer().runCommand("save-all flush");
            // Whatever a player may try while they are paused.
            for (String c : new String[] {"clayfolk", "clayfolk skip 2", "execute as @p at @s run clayfolk wall great", "execute as @p at @s run clayfolk found", "execute as @p at @s run setblock ~ ~-1 ~ clay"}) world.getServer().runCommand(c);
            game.waitTicks(20);
            world.getServer().runCommand("save-all flush");
            game.waitTicks(20);
            game.takeScreenshot(picture);
        }
        Play.check(Arrays.equals(Files.readAllBytes(file), bytes), "the file was written over");
    }
}

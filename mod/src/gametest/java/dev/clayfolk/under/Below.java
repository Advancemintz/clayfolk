package dev.clayfolk.under;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.storage.DerivedLevelData;

/** The server that runs the tests starts without the land under the map. This opens it there, from the same file a real world reads. */
public final class Below {
    private Below() {}

    public static synchronized ServerLevel open(MinecraftServer server) {
        ServerLevel there = server.getLevel(UnderContent.UNDERCLAY);
        if (there != null) return there;
        try (var in = Below.class.getResourceAsStream("/data/clayfolk/dimension/underclay.json")) {
            var json = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            LevelStem stem = LevelStem.CODEC.parse(RegistryOps.create(JsonOps.INSTANCE, server.registryAccess()), json).getOrThrow();
            there = new ServerLevel(server, server.executor, server.storageSource, new DerivedLevelData(server.getWorldData(), server.getWorldData().overworldData()), UnderContent.UNDERCLAY, stem, List.of(), false);
            server.levels.put(UnderContent.UNDERCLAY, there);
            return there;
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }
}

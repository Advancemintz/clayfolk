package dev.clayfolk;

import dev.clayfolk.bridge.ClayCore;
import dev.clayfolk.mini.MiniContent;
import dev.clayfolk.mini.SampleVillage;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class Clayfolk implements ModInitializer {
    public static final Logger LOG = LoggerFactory.getLogger("clayfolk");

    private static final CityService CITIES = new CityService();

    /** For tests. Null while cities are paused. */
    public static ClayCore.Status status() {
        return CITIES.status();
    }

    @Override
    public void onInitialize() {
        MiniContent.register();
        ServerLifecycleEvents.SERVER_STARTED.register(server -> CITIES.start(server.overworld().getSeed()));
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> CITIES.stop());
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.tickRateManager().runsNormally()) CITIES.tick();
        });
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) ->
                dispatcher.register(Commands.literal("clayfolk").executes(context -> {
                    context.getSource().sendSuccess(() -> Component.literal(CITIES.describe()), false);
                    return 1;
                }).then(Commands.literal("village").requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS)).executes(context -> {
                    BlockPos at = BlockPos.containing(context.getSource().getPosition()).offset(2, 0, 2);
                    int pieces = SampleVillage.build(context.getSource().getLevel(), at);
                    context.getSource().sendSuccess(() -> Component.literal("Built a sample village from " + pieces + " pieces"), true);
                    return pieces;
                }))));
    }
}

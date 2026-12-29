package dev.clayfolk.client;

import dev.clayfolk.Clayfolk;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.gui.components.OptionsList;
import net.minecraft.client.gui.screens.options.SoundOptionsScreen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/** How loud the clay people are. The slider is below the game's own for sounds, and is kept in a file of ours. */
public final class Loudness {
    private static final String KEY = "voices";

    public static final OptionInstance<Double> OPTION = new OptionInstance<>("options.clayfolk.voices", OptionInstance.cachedConstantTooltip(Component.translatable("options.clayfolk.voices.about")),
            (name, x) -> CommonComponents.optionNameValue(name, x == 0 ? CommonComponents.OPTION_OFF : Component.literal(Math.round(x * 100) + "%")), OptionInstance.UnitDouble.INSTANCE, 1.0, x -> {});

    private Loudness() {}

    static float get() {
        return (float) (double) OPTION.get();
    }

    static void register() {
        load();
        ScreenEvents.AFTER_INIT.register((mc, screen, width, height) -> {
            if (!(screen instanceof SoundOptionsScreen)) return;
            for (var part : screen.children()) {
                if (!(part instanceof OptionsList list) || list.findOption(OPTION) != null) continue;
                list.addSmall(OPTION);
                ScreenEvents.remove(screen).register(s -> save());
            }
        });
    }

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("clayfolk-client.properties");
    }

    public static void load() {
        if (!Files.exists(file())) return;
        try (var in = Files.newBufferedReader(file())) {
            Properties p = new Properties();
            p.load(in);
            OPTION.set(Math.clamp(Double.parseDouble(p.getProperty(KEY, "1")), 0.0, 1.0));
        } catch (IOException | IllegalArgumentException e) {
            Clayfolk.LOG.warn("Could not read {}: {}", file(), e.toString());
        }
    }

    public static void save() {
        Properties p = new Properties();
        p.setProperty(KEY, String.valueOf(OPTION.get()));
        try {
            Files.createDirectories(file().getParent());
            try (var out = Files.newBufferedWriter(file())) {
                p.store(out, "Clayfolk, on this computer only");
            }
        } catch (IOException e) {
            Clayfolk.LOG.warn("Could not write {}: {}", file(), e.toString());
        }
    }
}

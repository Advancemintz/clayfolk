package dev.clayfolk.client;

import com.mojang.blaze3d.platform.NativeImage;
import dev.clayfolk.Clayfolk;
import dev.clayfolk.city.Faction;
import dev.clayfolk.mini.MiniContent;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.PlayerSkin;

/** Makes players' skins over in clay. */
public final class ClaySkins {
    private static final int SIZE = 64;
    /** The clay of each faction, as in their soldiers. */
    private static final int[] CLAY = {0xB9614A, 0xD58A5B, 0x8A6B50, 0xEEF1F4};
    /** Pictures of skins that came from the internet. The game itself keeps them only on the graphics card. */
    private static final Map<Identifier, int[]> DOWNLOADED = new ConcurrentHashMap<>();
    private static final Map<UUID, PlayerSkin> SEEN = new HashMap<>();
    private static final Map<String, Identifier> MADE = new HashMap<>();

    private ClaySkins() {}

    /** Called for every skin the game downloads. */
    public static void downloaded(Identifier texture, NativeImage image) {
        if (image.getWidth() == SIZE && image.getHeight() == SIZE) DOWNLOADED.put(texture, image.getPixels());
    }

    public static boolean has(Identifier texture) {
        return DOWNLOADED.containsKey(texture);
    }

    static PlayerSkin remember(UUID player, PlayerSkin skin) {
        SEEN.put(player, skin);
        return skin;
    }

    /** How a player who is not here now looked when they were. */
    static PlayerSkin last(UUID player, PlayerSkin otherwise) {
        return SEEN.getOrDefault(player, otherwise);
    }

    /** The texture for an avatar like this skin, or like one of its makers if that is null. */
    static Identifier get(Identifier skin, int faction, int cracks) {
        int f = Math.floorMod(faction, Faction.values().length);
        return MADE.computeIfAbsent(f + "_" + cracks + "_" + skin, k -> make(skin, f, cracks));
    }

    private static Identifier make(Identifier skin, int faction, int cracks) {
        int[] from = skin == null ? null : read(skin);
        boolean own = from == null;
        if (own) {
            from = read(MiniContent.id("textures/entity/golem/" + Faction.values()[faction].name().toLowerCase(Locale.ROOT) + "_" + cracks + ".png"));
            if (from == null) from = new int[SIZE * SIZE];
            // Drawn for a simpler shape, with one arm and one leg for both sides.
            copy(from, 40, 16, 32, 48);
            copy(from, 0, 16, 16, 48);
        }
        Identifier id = MiniContent.id("avatar/" + MADE.size());
        try (NativeImage image = new NativeImage(SIZE, SIZE, true)) {
            for (int i = 0; i < from.length; i++) image.setPixel(i % SIZE, i / SIZE, own ? from[i] : clay(from[i], CLAY[faction], i));
            if (!own) crack(image, cracks, CLAY[faction]);
            var texture = TextureResources.from2dImage(id::toString, image);
            Minecraft.getInstance().getTextureManager().registerProvider(id, new ExternalTextureProvider(texture));
        }
        return id;
    }

    private static void copy(int[] p, int fromX, int fromY, int toX, int toY) {
        for (int y = 0; y < 16; y++) System.arraycopy(p, (fromY + y) * SIZE + fromX, p, (toY + y) * SIZE + toX, 16);
    }

    /** The light and dark of the skin, and a hint of its colour, in clay. */
    private static int clay(int pixel, int clay, int seed) {
        int r = pixel >> 16 & 255, g = pixel >> 8 & 255, b = pixel & 255;
        double light = (0.3 * r + 0.59 * g + 0.11 * b) / 255;
        double shade = (0.42 + 0.75 * Math.sqrt(light)) * (0.95 + (seed * 0x9E3779B1 >>> 24) / 2550.0);
        return pixel & 0xFF000000 | mix(clay >> 16 & 255, shade, r) << 16 | mix(clay >> 8 & 255, shade, g) << 8 | mix(clay & 255, shade, b);
    }

    private static int mix(int clay, double shade, int was) {
        return (int) Math.clamp(clay * shade * 0.88 + was * 0.12, 0, 255);
    }

    private static void crack(NativeImage image, int cracks, int clay) {
        RandomSource random = RandomSource.create(17);
        int dark = 0xFF000000 | (clay >> 16 & 255) / 3 << 16 | (clay >> 8 & 255) / 3 << 8 | (clay & 255) / 3;
        for (int n = 0; n < cracks * 22; n++) {
            int x = random.nextInt(SIZE), y = random.nextInt(SIZE);
            for (int i = 0; i < 4 + cracks * 3; i++) {
                if (image.getPixel(x, y) >>> 24 != 0) image.setPixel(x, y, dark);
                x = Math.floorMod(x + random.nextInt(3) - 1, SIZE);
                y = Math.min(SIZE - 1, y + random.nextInt(2));
            }
        }
    }

    private static int[] read(Identifier texture) {
        int[] kept = DOWNLOADED.get(texture);
        if (kept != null) return kept.clone();
        var resource = Minecraft.getInstance().getResourceManager().getResource(texture);
        if (resource.isEmpty()) return null;
        try (InputStream in = resource.get().open(); NativeImage image = NativeImage.read(in)) {
            return image.getWidth() == SIZE && image.getHeight() == SIZE ? image.getPixels() : null;
        } catch (IOException e) {
            Clayfolk.LOG.warn("Could not read the skin {}", texture, e);
            return null;
        }
    }
}

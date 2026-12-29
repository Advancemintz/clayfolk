package dev.clayfolk.client;

import com.mojang.blaze3d.platform.NativeImage;
import dev.clayfolk.Clayfolk;
import dev.clayfolk.city.Faction;
import dev.clayfolk.folk.Heart;
import dev.clayfolk.mini.MiniContent;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.PlayerSkin;

/**
 * Makes the skins of all clay people from Minecraft's own clay texture, or that of a resource pack, and the
 * dye of their faction. Avatars like a player get that player's skin made over in the same clay.
 */
public final class ClaySkins {
    private static final int SIZE = 64;
    /** How many different ones there are of each colour. No two hands press clay the same way. */
    public static final int LOOKS = 4;
    private static final Identifier TEXTURE = Identifier.withDefaultNamespace("textures/block/clay.png");
    private static final int CLAY = 16;
    /** Where the parts of a body are on a skin: x, y, width, height, depth. */
    private static final int[] HEAD = {0, 0, 8, 8, 8};
    private static final int[][] LIMBS = {{16, 16, 8, 12, 4}, {40, 16, 4, 12, 4}, {32, 48, 4, 12, 4}, {0, 16, 4, 12, 4}, {16, 48, 4, 12, 4}};
    /** Pictures of skins that came from the internet. The game itself keeps them only on the graphics card. */
    private static final Map<Identifier, int[]> DOWNLOADED = new ConcurrentHashMap<>();
    private static final Map<UUID, PlayerSkin> SEEN = new HashMap<>();
    private static final Map<String, Identifier> MADE = new HashMap<>();

    /** How light each spot of the clay texture is, 1 on average. Null until it is needed. */
    private static float[] grain;
    private static int made;

    private ClaySkins() {}

    /** Another resource pack may have other clay. */
    static void reload() {
        grain = null;
        MADE.values().forEach(Minecraft.getInstance().getTextureManager()::release);
        MADE.clear();
    }

    /** The texture for someone small. */
    static Identifier person(int faction, int look) {
        return person(faction, look, 0, false);
    }

    /** The same of another clay, which shows through whatever they are stained with, and baked or not. */
    static Identifier person(int faction, int look, int clay, boolean baked) {
        return person(faction, look, clay, baked, 0);
    }

    /**
     * The same with a glaze: its number as {@code Rider} keeps it. Fired on, it covers them, shines, and lets a
     * little of what they are show at the edges. Only dipped, it is a dull coat of the same colour.
     */
    static Identifier person(int faction, int look, int clay, boolean baked, int glaze) {
        int f = Math.max(-1, faction), l = Math.floorMod(look, LOOKS);
        return MADE.computeIfAbsent("person_" + f + "_" + l + "_" + clay + (baked ? "b" : "") + (glaze == 0 ? "" : "_g" + glaze), k -> upload(glazed(body(f, l, false, clay, baked), glaze, l), f, 0));
    }

    private static int[] glazed(int[] skin, int number, int look) {
        dev.clayfolk.under.Glaze glaze = dev.clayfolk.under.Glaze.of(Math.abs(number));
        if (glaze == null) return skin;
        boolean fired = number > 0;
        RandomSource random = RandomSource.create(look * 13L + number);
        for (int i = 0; i < skin.length; i++) {
            int c = skin[i];
            if (c >>> 24 == 0) continue;
            int r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255;
            double light = (r * 0.3 + g * 0.59 + b * 0.11) / 150.0;
            // Dipped, the coat is flat and chalky. Fired, the dark runs deeper and the light is brighter, as glass is.
            double shade = fired ? Math.clamp(0.45 + (light - 0.6) * 1.9, 0.35, 1.7) : Math.clamp(0.8 + (light - 0.6) * 0.35, 0.7, 1.0);
            int coat = fired ? glaze.color : mix(glaze.color, 0xB9B4A8, 0.55);
            int over = paint(coat, shade) & 0xFFFFFF;
            // Where the glaze ran thin, the clay shows.
            double much = fired ? (random.nextInt(11) == 0 ? 0.45 : 0.86) : 0.7;
            skin[i] = 0xFF000000 | mix(c & 0xFFFFFF, over, much);
        }
        if (fired && glaze == dev.clayfolk.under.Glaze.CRACKLE) {
            // Fine dark cracks all over.
            for (int n = 0; n < 60; n++) {
                int x = random.nextInt(SIZE), y = random.nextInt(SIZE);
                for (int step = 0; step < 5; step++) {
                    if (x < 0 || y < 0 || x >= SIZE || y >= SIZE || skin[y * SIZE + x] >>> 24 == 0) break;
                    skin[y * SIZE + x] = 0xFF000000 | mix(skin[y * SIZE + x] & 0xFFFFFF, 0x4A4438, 0.6);
                    x += random.nextInt(3) - 1;
                    y += random.nextInt(2);
                }
            }
        }
        return skin;
    }

    static Identifier giant(int faction, int cracks) {
        return MADE.computeIfAbsent("giant_" + faction + "_" + cracks, k -> upload(body(faction, 0, true), faction, cracks));
    }

    /** Only the hole in a golem's chest, and what glows in it. */
    static Identifier heart(Heart heart) {
        return MADE.computeIfAbsent("heart_" + heart, k -> upload(glow(heart.color), 0, 0));
    }

    private static int[] glow(int color) {
        int[] out = new int[SIZE * SIZE];
        String[] rows = {".####.", "##oo##", "#oOOo#", "#oOOo#", "##oo##", ".####."};
        for (int y = 0; y < rows.length; y++) for (int x = 0; x < rows[y].length(); x++) {
            double light = switch (rows[y].charAt(x)) {
                case '#' -> 0.35;
                case 'o' -> 0.85;
                case 'O' -> 1.35;
                default -> 0;
            };
            // On the front of the body.
            if (light > 0) out[(22 + y) * SIZE + 21 + x] = 0xFF000000 | shade(color >> 16 & 255, light) << 16 | shade(color >> 8 & 255, light) << 8 | shade(color & 255, light);
        }
        return out;
    }

    /** Something bigger than a skin, made once and again for every resource pack. */
    static Identifier picture(String name, int wide, java.util.function.Supplier<int[]> pixels) {
        return MADE.computeIfAbsent(name, k -> upload(pixels.get(), wide));
    }

    static int color(int faction) {
        return faction < 0 ? Faction.STRAY_COLOR : Faction.of(faction).color;
    }

    /** A whole skin of clay, with a face pressed into it and the thumb marks of whoever made it. */
    public static int[] body(int faction, int look, boolean giant) {
        return body(faction, look, giant, 0, false);
    }

    private static int mix(int a, int b, double much) {
        int out = 0;
        for (int shift = 0; shift <= 16; shift += 8) out |= (int) Math.round((a >> shift & 255) * (1 - much) + (b >> shift & 255) * much) << shift;
        return out;
    }

    /** The colour of the Legion: every colour washed off, and then baked. */
    static final int LEGION = 0xE89A5C;

    /** One of the Legion. All of them are the same pale orange, and only the thumb marks differ. */
    static Identifier legion(int look) {
        return legion(look, 0);
    }

    /** One of the Legion as the heat has them: 0 as they are, 1 hot and red, 2 crazed, with cracks of light. */
    static Identifier legion(int look, int heat) {
        int l = Math.floorMod(look, LOOKS);
        return MADE.computeIfAbsent("legion_" + l + "_" + heat, k -> {
            int[] skin = shaped(heat == 1 ? mix(LEGION, 0xF0481C, 0.4) : LEGION, l, false, 0, true);
            if (heat == 2) {
                RandomSource random = RandomSource.create(53 + l);
                for (int n = 0; n < 34; n++) {
                    int x = random.nextInt(SIZE), y = random.nextInt(SIZE);
                    for (int step = 0; step < 8; step++) {
                        if (x < 0 || y < 0 || x >= SIZE || y >= SIZE || skin[y * SIZE + x] >>> 24 == 0) break;
                        skin[y * SIZE + x] = random.nextInt(3) == 0 ? 0xFFFFF3B0 : 0xFFFFB03A;
                        x += random.nextInt(3) - 1;
                        y += random.nextInt(3) == 0 ? 0 : 1;
                    }
                }
            }
            return upload(skin, 0, 0);
        });
    }

    /** One of the Mended: baked, pale, and joined with gold where they broke. */
    static Identifier mended(int look) {
        int l = Math.floorMod(look, LOOKS);
        return MADE.computeIfAbsent("mended_" + l, k -> {
            int[] skin = shaped(0xCDB39A, l, false, 0, true);
            RandomSource random = RandomSource.create(977 + l);
            // Seams: each starts somewhere on them and runs on a few steps, mostly downward.
            for (int n = 0; n < 26; n++) {
                int x = random.nextInt(SIZE), y = random.nextInt(SIZE);
                for (int step = 0; step < 7; step++) {
                    if (x < 0 || y < 0 || x >= SIZE || y >= SIZE || skin[y * SIZE + x] >>> 24 == 0) break;
                    // The face is left alone.
                    if (!(x >= 8 && x < 16 && y >= 8 && y < 16)) skin[y * SIZE + x] = random.nextInt(4) == 0 ? 0xFFFFE27A : 0xFFE8B230;
                    x += random.nextInt(3) - 1;
                    y += random.nextInt(3) == 0 ? 0 : 1;
                }
            }
            return upload(skin, 0, 0);
        });
    }

    /** One of the Kaolin Court: white porcelain, painted with a little cobalt at the collar, the cuffs and the hem. No two wear the same sign. */
    static Identifier courtier(int look) {
        int l = Math.floorMod(look, LOOKS);
        return MADE.computeIfAbsent("courtier_" + l, k -> {
            int[] skin = shaped(0xF3F0E8, l, false, 4, false);
            // Glazed: light where the light falls, and never dull.
            for (int i = 0; i < skin.length; i++) if (skin[i] >>> 24 != 0) skin[i] = 0xFF000000 | mix(skin[i] & 0xFFFFFF, 0xFFFFFF, 0.3);
            int blue = 0xFF2B4FA8, pale = 0xFF6F8FD6;
            // Bands, each a row right round: collar and hem, both cuffs, both ankles, and the back of the head.
            int[][] bands = {{16, 20, 24}, {16, 31, 24}, {40, 30, 16}, {32, 62, 16}, {0, 29, 16}, {16, 61, 16}, {0, 9, 8}, {16, 9, 16}};
            for (int[] b : bands) for (int x = b[0]; x < b[0] + b[2]; x++) if (skin[b[1] * SIZE + x] >>> 24 != 0) skin[b[1] * SIZE + x] = (x + l) % 5 == 0 ? pale : blue;
            // Their sign, on the chest: a diamond, a bar, a cross or three dots.
            int[][][] signs = {{{3, 3}, {4, 3}, {2, 4}, {5, 4}, {3, 5}, {4, 5}, {3, 4}, {4, 4}}, {{2, 4}, {3, 4}, {4, 4}, {5, 4}}, {{3, 3}, {3, 4}, {3, 5}, {2, 4}, {4, 4}}, {{2, 4}, {4, 4}, {6, 4}}};
            for (int[] s : signs[l % signs.length]) skin[(22 + s[1]) * SIZE + 20 + s[0]] = blue;
            return upload(skin, 0, 0);
        });
    }

    /** Umber is red-brown and grog is grey with grit in it. Baking turns any clay towards brick and makes it hard at the edges. */
    public static int[] body(int faction, int look, boolean giant, int clay, boolean baked) {
        int color = color(faction);
        double much = faction < 0 ? 0.85 : 0.45;
        if (clay == 1) color = mix(color, 0x8A4B2E, much);
        if (clay == 2) color = mix(color, 0x857B70, much);
        // Ironclay is dark red and heavy. Kaolin is white, whatever it is stained with.
        if (clay == 3) color = mix(color, 0x6B2A22, much);
        if (clay == 4) color = mix(color, 0xEEEAE0, faction < 0 ? 0.92 : 0.6);
        // First clay is nearly black, whatever it is stained with.
        if (clay == 5) color = mix(color, 0x2A2733, faction < 0 ? 0.94 : 0.8);
        if (baked) color = mix(color, 0xB4552B, 0.35);
        return shaped(color, look, giant, clay, baked);
    }

    private static int[] shaped(int color, int look, boolean giant, int clay, boolean baked) {
        float[] light = new float[SIZE * SIZE];
        RandomSource random = RandomSource.create(look * 31L + (giant ? 7 : 1));
        shape(light, HEAD);
        for (int[] limb : LIMBS) shape(light, limb);
        for (int[] limb : LIMBS) for (int side = 0; side < 4; side++) for (int n = 0; n < (giant ? 3 : 2); n++) if (random.nextInt(5) < 3) thumb(light, limb, side, random, giant);
        // Not on the face, which is side 1.
        for (int side : new int[] {0, 2, 3}) thumb(light, HEAD, side, random, giant);
        face(light, random, giant);
        if (clay == 2) {
            // Grit: bits of old pots, some light and some dark.
            RandomSource grit = RandomSource.create(look * 17L + 5);
            for (int i = 0; i < light.length; i++) if (light[i] > 0 && grit.nextInt(7) == 0) light[i] *= grit.nextBoolean() ? 0.62f : 1.3f;
        }
        if (baked) for (int i = 0; i < light.length; i++) if (light[i] > 0) light[i] = Math.max(0.2f, 1 + (light[i] - 1) * 1.7f);
        int[] out = new int[SIZE * SIZE];
        for (int i = 0; i < out.length; i++) if (light[i] > 0) out[i] = 0xFF000000 | shade(color >> 16 & 255, light[i]) << 16 | shade(color >> 8 & 255, light[i]) << 8 | shade(color & 255, light[i]);
        if (clay == 5) {
            // Small lights in it, pale and gold, as in the clay at the bottom of the pool.
            RandomSource lights = RandomSource.create(look * 13L + 9);
            for (int i = 0; i < out.length; i++) if (light[i] > 0 && lights.nextInt(19) == 0) out[i] = lights.nextInt(3) == 0 ? 0xFFFFE2A0 : 0xFFBFE6FF;
        }
        return out;
    }

    static int paint(int color, double light) {
        return 0xFF000000 | shade(color >> 16 & 255, light) << 16 | shade(color >> 8 & 255, light) << 8 | shade(color & 255, light);
    }

    private static int shade(int c, double light) {
        return (int) Math.clamp(c * light, 0, 255);
    }

    /** Covers a part in clay, a little darker towards the bottom. */
    private static void shape(float[] light, int[] part) {
        int u = part[0], v = part[1], w = part[2], h = part[3], d = part[4];
        for (int x = 0; x < 2 * w; x++) for (int y = 0; y < d; y++) light[(v + y) * SIZE + u + d + x] = grain(u + x, v + y) * (x < w ? 1.04f : 0.85f);
        for (int x = 0; x < 2 * (w + d); x++) {
            // Rounded off at the corners, so that arms and legs stand out.
            int in = x % (w + d) < d ? x % (w + d) : x % (w + d) - d, wide = x % (w + d) < d ? d : w;
            float edge = in == 0 || in == wide - 1 ? 0.88f : 1.02f;
            for (int y = 0; y < h; y++) light[(v + d + y) * SIZE + u + x] = grain(u + x, v + d + y) * edge * (1.03f - 0.11f * y / h);
        }
    }

    /** One dent: dark where its upper edge throws a shadow, and light on the lower one. Sides go right, front, left, back. */
    private static void thumb(float[] light, int[] part, int side, RandomSource random, boolean deep) {
        int w = part[2], h = part[3], d = part[4], wide = side % 2 == 0 ? d : w;
        int left = part[0] + new int[] {0, d, d + w, 2 * d + w}[side], top = part[1] + d;
        int x = random.nextInt(wide - 1), y = 1 + random.nextInt(h - 4);
        for (int dx = 0; dx < 2; dx++) {
            light[(top + y) * SIZE + left + x + dx] *= deep ? 0.76f : 0.83f;
            light[(top + y + 1) * SIZE + left + x + dx] *= deep ? 0.86f : 0.91f;
            light[(top + y + 2) * SIZE + left + x + dx] *= 1.09f;
        }
    }

    /** Two dents for eyes and one for a mouth. */
    private static void face(float[] light, RandomSource random, boolean giant) {
        int x = HEAD[0] + HEAD[4], y = HEAD[1] + HEAD[4], mouth = 2 + random.nextInt(3);
        for (int eye : new int[] {1, 5}) for (int dx = 0; dx < 2; dx++) {
            light[(y + 3) * SIZE + x + eye + dx] = 0.24f;
            light[(y + 4) * SIZE + x + eye + dx] = 0.38f;
            light[(y + 5) * SIZE + x + eye + dx] *= 1.13f;
        }
        for (int dx = 0; dx < (giant ? 4 : 2); dx++) light[(y + 6) * SIZE + x + (giant ? 2 : mouth) + dx] = 0.5f;
        // A heavy brow.
        if (giant) for (int dx = 1; dx < 7; dx++) light[(y + 2) * SIZE + x + dx] *= 0.7f;
    }

    static float grain(int x, int y) {
        if (grain == null) grain = readGrain();
        return grain[Math.floorMod(y, CLAY) * CLAY + Math.floorMod(x, CLAY)];
    }

    private static float[] readGrain() {
        float[] out = new float[CLAY * CLAY];
        java.util.Arrays.fill(out, 1);
        var resource = Minecraft.getInstance().getResourceManager().getResource(TEXTURE);
        if (resource.isEmpty()) return out;
        try (InputStream in = resource.get().open(); NativeImage image = NativeImage.read(in)) {
            // Packs may have finer textures, and moving ones with the pictures below each other.
            int size = Math.min(image.getWidth(), image.getHeight());
            float sum = 0;
            for (int i = 0; i < out.length; i++) {
                int x0 = i % CLAY * size / CLAY, y0 = i / CLAY * size / CLAY, step = Math.max(1, size / CLAY);
                float light = 0;
                for (int x = 0; x < step; x++) for (int y = 0; y < step; y++) light += light(image.getPixel(x0 + x, y0 + y));
                sum += out[i] = light / (step * step);
            }
            // Seen from further away than a block, so the pattern is made a little stronger.
            float mean = Math.max(0.01f, sum / out.length);
            for (int i = 0; i < out.length; i++) out[i] = Math.clamp(1 + (out[i] / mean - 1) * 1.5f, 0.6f, 1.4f);
        } catch (IOException e) {
            Clayfolk.LOG.warn("Could not read the clay texture", e);
            java.util.Arrays.fill(out, 1);
        }
        return out;
    }

    private static float light(int pixel) {
        return (0.3f * (pixel >> 16 & 255) + 0.59f * (pixel >> 8 & 255) + 0.11f * (pixel & 255)) / 255;
    }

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

    /** The texture for an avatar like this skin, or like nobody if that is null. */
    static Identifier get(Identifier skin, int faction, int cracks) {
        return MADE.computeIfAbsent("avatar_" + faction + "_" + cracks + "_" + skin, k -> make(skin, faction, cracks));
    }

    private static Identifier make(Identifier skin, int faction, int cracks) {
        int[] from = skin == null ? null : read(skin);
        if (from == null) return upload(body(faction, 0, false), faction, cracks);
        for (int i = 0; i < from.length; i++) from[i] = clay(from[i], color(faction), grain(i % SIZE, i / SIZE));
        return upload(from, faction, cracks);
    }

    private static Identifier upload(int[] pixels, int faction, int cracks) {
        Identifier id = MiniContent.id("clay/" + made++);
        try (NativeImage image = new NativeImage(SIZE, SIZE, true)) {
            for (int i = 0; i < pixels.length; i++) image.setPixel(i % SIZE, i / SIZE, pixels[i]);
            crack(image, cracks, color(faction));
            var texture = TextureResources.from2dImage(id::toString, image);
            Minecraft.getInstance().getTextureManager().registerProvider(id, new ExternalTextureProvider(texture));
        }
        return id;
    }

    private static Identifier upload(int[] pixels, int wide) {
        Identifier id = MiniContent.id("clay/" + made++);
        try (NativeImage image = new NativeImage(wide, pixels.length / wide, true)) {
            for (int i = 0; i < pixels.length; i++) image.setPixel(i % wide, i / wide, pixels[i]);
            Minecraft.getInstance().getTextureManager().registerProvider(id, new ExternalTextureProvider(TextureResources.from2dImage(id::toString, image)));
        }
        return id;
    }

    /** The light and dark of the skin, and a hint of its colour, in clay. */
    private static int clay(int pixel, int clay, float grain) {
        int r = pixel >> 16 & 255, g = pixel >> 8 & 255, b = pixel & 255;
        double shade = (0.42 + 0.75 * Math.sqrt(light(pixel))) * grain;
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

package dev.clayfolk.client;

import dev.clayfolk.city.Faction;
import dev.clayfolk.folk.CompanionItem;
import dev.clayfolk.folk.Letter;
import dev.clayfolk.folk.Rider;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** A letter, drawn by people who cannot write. */
public final class LetterScreen extends Screen {
    private static final int WIDTH = 216, HEIGHT = 164, INK = 0xFF3B2F2A, FAINT = 0xFFB9A585, RED = 0xFFB5442E;

    public final Letter letter;

    LetterScreen(Letter letter) {
        super(Component.literal(letter.from().name() + " \u2192 " + letter.to().name()));
        this.letter = letter;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g) {
        super.extractBackground(g);
        int x = (width - WIDTH) / 2, y = (height - HEIGHT) / 2;
        g.fill(x + 3, y + 3, x + WIDTH + 3, y + HEIGHT + 3, 0x60000000);
        g.fill(x, y, x + WIDTH, y + HEIGHT, 0xFFD8C49C);
        g.fill(x + 2, y + 2, x + WIDTH - 2, y + HEIGHT - 2, 0xFFF0E4C8);
        // Where it was folded.
        g.fill(x + 2, y + HEIGHT / 3, x + WIDTH - 2, y + HEIGHT / 3 + 1, 0xFFE4D5B2);
        g.fill(x + 2, y + HEIGHT * 2 / 3, x + WIDTH - 2, y + HEIGHT * 2 / 3 + 1, 0xFFE4D5B2);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        super.extractRenderState(g);
        int x = (width - WIDTH) / 2, y = (height - HEIGHT) / 2, mid = x + WIDTH / 2;
        g.text(font, title, mid - font.width(title) / 2, y + 8, INK, false);
        switch (letter.kind()) {
            case CLAY -> map(g, x + 12, y + 22, WIDTH - 24, HEIGHT - 34);
            case RIVAL -> {
                // Us, them with a sword, and no.
                big(g, folk(letter.from()), x + 14, y + 52, 3);
                big(g, new ItemStack(Items.STONE_SWORD), x + 84, y + 60, 2.5f);
                big(g, folk(letter.about()), x + 150, y + 52, 3);
                cross(g, x + 146, y + 46, 56);
                band(g, letter.about(), y);
            }
            case PEACE -> {
                big(g, folk(letter.from()), x + 14, y + 56, 3);
                big(g, new ItemStack(Items.BANNER.pick(DyeColor.WHITE)), x + 82, y + 44, 3);
                big(g, folk(letter.to()), x + 154, y + 56, 3);
                cross(g, x + 94, y + 110, 24);
                g.item(new ItemStack(Items.STONE_SWORD), x + 98, y + 114);
            }
            case AGREED -> {
                big(g, folk(letter.from()), x + 40, y + 36, 3);
                big(g, folk(letter.to()), x + 128, y + 36, 3);
                big(g, new ItemStack(Items.POPPY), x + 92, y + 42, 2);
                // A sun for every day of it.
                int n = Math.clamp(letter.days(), 1, 24), row = Math.min(n, 12), from = mid - row * 8;
                for (int i = 0; i < n; i++) sun(g, from + i % 12 * 16 + 8, y + 108 + i / 12 * 18);
            }
        }
    }

    private static ItemStack folk(Letter.Place p) {
        return CompanionItem.stack(new Rider("", p.faction(), p.city(), Rider.MAX_HEALTH));
    }

    private static void big(GuiGraphicsExtractor g, ItemStack stack, int x, int y, float size) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(size, size);
        g.item(stack, 0, 0);
        g.pose().popMatrix();
    }

    private void band(GuiGraphicsExtractor g, Letter.Place p, int y) {
        Component name = Component.literal(p.name());
        int mid = width / 2, w = font.width(name) / 2 + 6;
        g.fill(mid - w, y + HEIGHT - 30, mid + w, y + HEIGHT - 16, 0xFF000000 | Faction.of(p.faction()).color);
        boolean pale = Faction.of(p.faction()) == Faction.PORCELAIN;
        g.text(font, name, mid - font.width(name) / 2, y + HEIGHT - 27, pale ? INK : 0xFFFFFFFF, !pale);
    }

    private static void cross(GuiGraphicsExtractor g, int x, int y, int size) {
        for (int i = 0; i < size; i++) {
            g.fill(x + i, y + i, x + i + 3, y + i + 2, RED);
            g.fill(x + size - i, y + i, x + size - i + 3, y + i + 2, RED);
        }
    }

    private static void sun(GuiGraphicsExtractor g, int x, int y) {
        int c = 0xFFE0A02A;
        g.fill(x - 3, y - 3, x + 3, y + 3, c);
        g.fill(x - 1, y - 6, x + 1, y - 4, c);
        g.fill(x - 1, y + 4, x + 1, y + 6, c);
        g.fill(x - 6, y - 1, x - 4, y + 1, c);
        g.fill(x + 4, y - 1, x + 6, y + 1, c);
    }

    /** Both fires and the clay, with north at the top and a dot for every 50 blocks to walk. */
    private void map(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        Letter.Place a = letter.to(), b = letter.from(), c = letter.about();
        double x0 = Math.min(a.x(), Math.min(b.x(), c.x())), x1 = Math.max(a.x(), Math.max(b.x(), c.x()));
        double z0 = Math.min(a.z(), Math.min(b.z(), c.z())), z1 = Math.max(a.z(), Math.max(b.z(), c.z()));
        double scale = Math.min((w - 40) / Math.max(1, x1 - x0), (h - 40) / Math.max(1, z1 - z0));
        double ox = x + w / 2.0 - (x0 + x1) / 2 * scale, oz = y + h / 2.0 - (z0 + z1) / 2 * scale;
        int ax = (int) (ox + a.x() * scale), az = (int) (oz + a.z() * scale), bx = (int) (ox + b.x() * scale), bz = (int) (oz + b.z() * scale);
        int cx = (int) (ox + c.x() * scale), cz = (int) (oz + c.z() * scale);
        int steps = Math.clamp((int) (Math.hypot(a.x() - c.x(), a.z() - c.z()) / 50), 2, 24);
        for (int i = 1; i < steps; i++) {
            int px = ax + (cx - ax) * i / steps, pz = az + (cz - az) * i / steps;
            g.fill(px - 1, pz - 1, px + 1, pz + 1, INK);
        }
        // North, for those who hold it upside down.
        g.fill(x + w - 5, y + 4, x + w - 4, y + 18, FAINT);
        g.fill(x + w - 7, y + 6, x + w - 2, y + 7, FAINT);
        g.fill(x + w - 6, y + 5, x + w - 3, y + 6, FAINT);
        for (Letter.Place p : new Letter.Place[] {b, a}) {
            int px = p == a ? ax : bx, pz = p == a ? az : bz;
            g.fill(px - 10, pz + 8, px + 10, pz + 10, 0xFF000000 | Faction.of(p.faction()).color);
            g.item(new ItemStack(Items.CAMPFIRE), px - 8, pz - 8);
        }
        g.item(folk(a), ax - 8, az - 20);
        big(g, new ItemStack(Items.CLAY), cx - 12, cz - 12, 1.5f);
        cross(g, cx - 8, cz + 13, 6);
    }
}

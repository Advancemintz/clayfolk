package dev.clayfolk.client;

import dev.clayfolk.city.Faction;
import dev.clayfolk.folk.CompanionItem;
import dev.clayfolk.folk.Note;
import dev.clayfolk.folk.Rider;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/** A scrap with a few words on it, by someone who has only just learned to write. */
public final class NoteScreen extends Screen {
    private static final int WIDTH = 176, EDGE = 14, ROW = 11, GAP = 7, INK = 0xFF3B2F2A;

    public final Note note;

    NoteScreen(Note note) {
        super(Component.translatable("tooltip.clayfolk.note", note.writer(), note.home()));
        this.note = note;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private int tall() {
        int h = EDGE * 2 + 34;
        for (Note.Line l : note.lines()) h += font.split(l.text(), WIDTH - EDGE * 2 - 6).size() * ROW + GAP;
        return h;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g) {
        super.extractBackground(g);
        int x = (width - WIDTH) / 2, h = tall(), y = (height - h) / 2;
        g.fill(x + 3, y + 3, x + WIDTH + 3, y + h + 3, 0x60000000);
        g.fill(x, y, x + WIDTH, y + h, 0xFFD8C49C);
        g.fill(x + 2, y + 2, x + WIDTH - 2, y + h - 2, 0xFFF0E4C8);
        // Torn off something.
        for (int i = 0; i < WIDTH; i += 6) g.fill(x + i, y + h - 2 - i * 7 % 4, x + Math.min(WIDTH, i + 6), y + h, 0xFFD8C49C);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        super.extractRenderState(g);
        int x = (width - WIDTH) / 2, h = tall(), y = (height - h) / 2, row = y + EDGE, n = 0;
        for (Note.Line l : note.lines()) {
            for (FormattedCharSequence s : font.split(l.text(), WIDTH - EDGE * 2 - 6)) {
                // Not one line of it is straight.
                g.text(font, s, x + EDGE + n * 5 % 7, row, INK, false);
                row += ROW;
                n++;
            }
            row += GAP;
        }
        int foot = y + h - 34;
        g.fill(x + EDGE, foot, x + WIDTH - EDGE, foot + 1, 0xFF000000 | Faction.of(note.faction()).color);
        g.item(CompanionItem.stack(new Rider(note.writer(), note.faction(), note.city(), Rider.MAX_HEALTH)), x + EDGE, foot + 8);
        g.text(font, title, x + EDGE + 22, foot + 12, INK, false);
    }
}

package dev.clayfolk.client;

import dev.clayfolk.city.Faction;
import dev.clayfolk.folk.GolemMob;
import dev.clayfolk.net.Packets;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** What you can tell about a city by crouching at its fire. */
final class CityScreen extends Screen {
    private static final int WIDTH = 232, HEIGHT = 234, INK = 0xFF3B2F2A, FAINT = 0xFF7A6A5E;
    private static final Item[] JOBS = {Items.CAMPFIRE, Items.STONE_SHOVEL, Items.CLAY_BALL, Items.BRICK, Items.SPYGLASS};
    private static final String[] JOB_NAMES = {"rest", "dig", "haul", "build", "scout"};

    private static final String[] MEASURES = {"people", "food", "supply", "homes", "safety"};

    private final Packets.Card card;

    CityScreen(Packets.Card card) {
        super(Component.literal(card.name()));
        this.card = card;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g) {
        super.extractBackground(g);
        int x = (width - WIDTH) / 2, y = (height - HEIGHT) / 2, color = 0xFF000000 | Faction.of(card.faction()).color;
        g.fill(x - 3, y - 3, x + WIDTH + 3, y + HEIGHT + 3, 0xFF2A211D);
        g.fill(x - 2, y - 2, x + WIDTH + 2, y + HEIGHT + 2, color);
        g.fill(x, y, x + WIDTH, y + HEIGHT, 0xFFE9DCC6);
        g.fill(x, y, x + WIDTH, y + 24, color);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        super.extractRenderState(g);
        int x = (width - WIDTH) / 2, y = (height - HEIGHT) / 2;
        boolean pale = Faction.of(card.faction()).pale();
        g.text(font, title, x + 8, y + 8, pale ? INK : 0xFFFFFFFF, !pale);
        Component kind = Component.translatable("screen.clayfolk.kind", Faction.of(card.faction()).title, Component.translatable("stage.clayfolk." + card.stage()));
        g.text(font, kind, x + WIDTH - 8 - font.width(kind), y + 8, pale ? INK : 0xFFFFFFFF, !pale);

        int row = y + 32;
        g.text(font, Component.translatable("screen.clayfolk.people", card.people()), x + 8, row, INK, false);
        g.text(font, Component.translatable("screen.clayfolk.clay", card.clayBlocks()), x + 84, row, INK, false);
        g.text(font, Component.translatable("screen.clayfolk.pieces", card.pieces()), x + 154, row, INK, false);
        health(g, x + 8, y + 168);
        boolean avatar = card.golems().contains(GolemMob.Kind.AVATAR.ordinal());
        if (avatar || card.shaping() >= 0 || card.gems() > 0) {
            g.text(font, avatar ? Component.translatable("screen.clayfolk.avatar") : card.shaping() >= 0 ? Component.translatable("screen.clayfolk.avatar.shaping", card.shaping())
                    : Component.translatable("screen.clayfolk.avatar.gems", card.gems(), card.needed()), x + 8, y + HEIGHT - 30, INK, false);
        }
        int mouseX = (int) minecraft.mouseHandler.getScaledXPos(minecraft.getWindow()), mouseY = (int) minecraft.mouseHandler.getScaledYPos(minecraft.getWindow());
        if (!card.wonders().isEmpty()) {
            Component wonder = card.wonders().getFirst();
            int from = x + WIDTH - 8 - font.width(wonder), top = y + HEIGHT - 30;
            g.text(font, wonder, from, top, INK, false);
            // One line has no room for all of them.
            if (card.wonders().size() > 2 && mouseX >= from && mouseX < x + WIDTH - 8 && mouseY >= top - 1 && mouseY < top + 9) {
                g.setComponentTooltipForNextFrame(font, card.wonders().subList(1, card.wonders().size()), mouseX, mouseY);
            }
        }
        int brutes = (int) card.golems().stream().filter(k -> k == GolemMob.Kind.BRUTE.ordinal()).count();
        if (card.golems().size() > (avatar ? 1 : 0)) {
            int golems = (int) card.golems().stream().filter(k -> k == GolemMob.Kind.GOLEM.ordinal()).count();
            boolean colossus = card.golems().contains(GolemMob.Kind.COLOSSUS.ordinal());
            g.text(font, Component.translatable(colossus ? "screen.clayfolk.golems.colossus" : "screen.clayfolk.golems", brutes, golems), x + 8, y + HEIGHT - 20, INK, false);
        }
        if (!card.truces().isEmpty()) {
            Component truce = card.truces().size() == 1 ? Component.translatable("screen.clayfolk.truce", card.truces().getFirst()) : Component.translatable("screen.clayfolk.truces", card.truces().size());
            g.text(font, truce, x + WIDTH - 8 - font.width(truce), y + HEIGHT - 20, INK, false);
        }
        if (card.wall() > 0) {
            Component wall = Component.translatable("wall.clayfolk." + card.wall());
            g.text(font, card.built() < 100 ? Component.translatable("screen.clayfolk.wall.part", wall, card.built()) : Component.translatable("screen.clayfolk.wall", wall), x + 8, y + HEIGHT - 10, INK, false);
        }

        for (int i = 0; i < JOBS.length && i < card.jobs().size(); i++) {
            int cx = x + 10 + i * 44;
            g.item(new ItemStack(JOBS[i]), cx, y + 48);
            g.text(font, "" + card.jobs().get(i), cx + 19, y + 53, INK, false);
            g.text(font, Component.translatable("screen.clayfolk.job." + JOB_NAMES[i]), cx - 1, y + 67, FAINT, false);
        }

        g.fill(x + 8, y + 82, x + WIDTH - 8, y + 83, 0xFFC9B89D);
        g.item(new ItemStack(picture()), x + 10, y + 91);
        g.text(font, Component.translatable("theory.clayfolk." + card.theory()), x + 32, y + 90, INK, false);
        g.text(font, Component.translatable("approach.clayfolk." + card.approach()), x + 32, y + 102, FAINT, false);
        bar(g, x + 10, y + 122);
        // What there is to say about war matters more than how to give presents.
        for (int i = 0; i < 2; i++) {
            if (card.war().isEmpty()) g.text(font, Component.translatable("screen.clayfolk.hint." + (i + 1)), x + 8, y + 142 + i * 11, FAINT, false);
            else if (i < card.war().size()) {
                Component line = card.war().get(i);
                g.text(font, line, x + 8, y + 142 + i * 11, INK, false);
                boolean on = mouseX >= x + 8 && mouseX < x + 8 + font.width(line) && mouseY >= y + 141 + i * 11 && mouseY < y + 151 + i * 11;
                if (on && line.getStyle().getHoverEvent() instanceof net.minecraft.network.chat.HoverEvent.ShowText more) g.setTooltipForNextFrame(font, font.split(more.value(), WIDTH - 20), mouseX, mouseY);
            }
        }
    }

    /** How they are doing, and what they mean to do about it. */
    private void health(GuiGraphicsExtractor g, int x, int y) {
        g.fill(x, y - 3, x + WIDTH - 16, y - 2, 0xFFC9B89D);
        int all = card.health().getFirst();
        g.text(font, Component.translatable("screen.clayfolk.health", all), x, y + 3, shade(all), false);
        Component plan = Component.translatable("plan.clayfolk." + card.plan());
        g.text(font, plan, x + WIDTH - 16 - font.width(plan), y + 3, INK, false);
        for (int i = 0; i < MEASURES.length; i++) {
            int cx = x + i * 44, v = card.health().get(i + 1);
            g.text(font, Component.translatable("screen.clayfolk.health." + MEASURES[i]), cx, y + 16, FAINT, false);
            g.fill(cx, y + 27, cx + 38, y + 33, 0xFFC9B89D);
            g.fill(cx, y + 28, cx + 38 * v / 100, y + 32, shade(v));
        }
    }

    private static int shade(int v) {
        return v < 35 ? 0xFFB5442E : v < 70 ? 0xFFB07A1E : 0xFF4B8236;
    }

    /** Trust, from fear on the left to friendship on the right. */
    private void bar(GuiGraphicsExtractor g, int x, int y) {
        int w = WIDTH - 20, mid = x + w / 2, end = mid + card.trust() * (w / 2) / 100;
        g.fill(x, y, x + w, y + 8, 0xFFC9B89D);
        g.fill(Math.min(mid, end), y + 1, Math.max(mid, end), y + 7, card.trust() < 0 ? 0xFFB5442E : 0xFF5E9A45);
        g.fill(mid, y - 1, mid + 1, y + 9, INK);
    }

    private Item picture() {
        return switch (card.theory()) {
            case "feeder" -> Items.BREAD;
            case "disaster" -> Items.TNT;
            case "guardian" -> Items.SHIELD;
            case "thief" -> Items.CHEST;
            case "weather" -> Items.WATER_BUCKET;
            default -> Items.ENDER_EYE;
        };
    }
}

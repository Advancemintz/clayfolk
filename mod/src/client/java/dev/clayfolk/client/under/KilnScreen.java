package dev.clayfolk.client.under;

import dev.clayfolk.under.KilnMenu;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;

/** A kiln, opened. It borrows the furnace's picture, and says how long the firing still takes. */
public final class KilnScreen extends AbstractContainerScreen<KilnMenu> {
    private static final Identifier PICTURE = Identifier.withDefaultNamespace("textures/gui/container/furnace.png"),
            FLAME = Identifier.withDefaultNamespace("container/furnace/lit_progress"), ARROW = Identifier.withDefaultNamespace("container/furnace/burn_progress");

    public KilnScreen(KilnMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 176, 166);
    }

    @Override
    public void init() {
        super.init();
        titleLabelX = (imageWidth - font.width(title)) / 2;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics) {
        super.extractBackground(graphics);
        int x = leftPos, y = topPos;
        graphics.blit(GuiPipeline.TEXTURED, PICTURE, x, y, 0, 0, imageWidth, imageHeight, 256, 256);
        if (menu.lit()) {
            int high = Mth.ceil(menu.fuelLeft() * 13) + 1;
            graphics.blitSprite(GuiPipeline.TEXTURED, FLAME, 14, 14, 0, 14 - high, x + 56, y + 36 + 14 - high, 14, high);
        }
        graphics.blitSprite(GuiPipeline.TEXTURED, ARROW, 24, 16, 0, 0, x + 79, y + 34, Mth.ceil(menu.fired() * 24), 16);
        if (menu.fired() > 0) {
            int left = menu.secondsLeft();
            Component time = Component.literal(left / 60 + ":" + (left % 60 < 10 ? "0" : "") + left % 60);
            graphics.text(font, time, x + 91 - font.width(time) / 2, y + 54, 0xFF404040, false);
        }
    }
}

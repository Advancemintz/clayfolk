package dev.clayfolk.client.under;

import dev.clayfolk.mini.MiniContent;
import dev.clayfolk.under.Baking;
import dev.clayfolk.under.KilnMenu;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.core.Registry;

/** What the player's own game needs for the things made below. */
public final class UnderClient {
    private UnderClient() {}

    public static void register() {
        MenuScreens.ScreenConstructor<KilnMenu, KilnScreen> kiln = KilnScreen::new;
        Registry.register(BuiltInClientRegistries.MENU_SCREEN, MiniContent.id("kiln"), kiln);
        BeastRenderers.register();
        BossRenderers.register();
    }
}

package dev.clayfolk.under;

import java.util.List;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

/**
 * The four cones. The Kiln King sealed the door of the Great Kiln with them from inside and gave them to the four he
 * trusted most. Each is with a boss now: the wet one in the Unshaped, the shard one in Old Crazing, the ember one
 * with the Bottle Kiln and the white one with the Empress. Fire does nothing to a cone.
 */
public final class Cones {
    private static final class Cone extends Item {
        Cone(Properties properties) {
            super(properties);
        }

        @Override
        public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> out, TooltipFlag flag) {
            out.accept(Component.translatable("tooltip.clayfolk.cone").withStyle(ChatFormatting.GRAY));
        }
    }

    public static final Item WET = cone("wet"), SHARD = cone("shard"), EMBER = cone("ember"), WHITE = cone("white");
    public static final List<Item> ALL = List.of(WET, SHARD, EMBER, WHITE);

    private static Item cone(String name) {
        return UnderContent.item(name + "_cone", Cone::new, new Item.Properties().stacksTo(1).fireResistant().rarity(Rarity.RARE));
    }

    static void register() {
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(out -> ALL.forEach(out::accept));
    }

    private Cones() {}
}

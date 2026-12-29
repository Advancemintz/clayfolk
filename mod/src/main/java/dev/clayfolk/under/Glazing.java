package dev.clayfolk.under;

import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

/**
 * What glazes are made of. Raw glaze lies in pools in the {@link Grottos} and is taken up with a glass bottle.
 * A bottle of it and one more thing make a jar of one of the six {@link Glaze}s, in any crafting grid:
 * a heart of the sea for celadon, which is enough for four bottles, a blaze rod for tenmoku, an echo shard for cobalt, the ash of a kiln
 * moth for ash, shards and gunpowder for crackle, the shell of a glaze beetle and gold for lustre.
 */
public final class Glazing {
    private Glazing() {}

    /** Raw glaze as a block. It gives a little light. */
    public static final Block RAW_GLAZE = UnderContent.block("raw_glaze", RawGlazeBlock::new, BlockBehaviour.Properties.of().mapColor(s -> switch (s.getValue(RawGlazeBlock.COLOUR)) {
        case GREEN -> MapColor.COLOR_LIGHT_GREEN;
        case BROWN -> MapColor.COLOR_BROWN;
        case BLUE -> MapColor.COLOR_BLUE;
    }).strength(0.4f).noCollision().noOcclusion().noLootTable().lightLevel(s -> 7).sound(BlockSoundSets.HONEY_BLOCK).pushReaction(PushReaction.POPPED).isSuffocating((s, l, p) -> false)
            .isViewBlocking((s, l, p, box) -> false));
    /** The same in a bottle. */
    public static final Item RAW_GLAZE_BOTTLE = UnderContent.item("raw_glaze_bottle", Item::new, new Item.Properties().stacksTo(16).craftRemainder(Items.GLASS_BOTTLE));
    /** What is left of a kiln moth, and what a glaze beetle leaves. */
    public static final Item MOTH_ASH = UnderContent.item("kiln_moth_ash", Item::new), BEETLE_SHELL = UnderContent.item("beetle_shell", Item::new);

    static void register() {
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(out -> {
            out.accept(RAW_GLAZE_BOTTLE);
            out.accept(MOTH_ASH);
            out.accept(BEETLE_SHELL);
        });
    }
}

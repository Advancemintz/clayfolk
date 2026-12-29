package dev.clayfolk.under;

import static dev.clayfolk.mini.MiniContent.id;

import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeBookCategory;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.MapColor;

/** The kiln and what it bakes. */
public final class Baking {
    /** How long a firing takes, in ticks: three minutes. A furnace takes ten seconds. */
    public static final int FIRING = 3600;

    /**
     * Something a kiln bakes that is no recipe: a clay person, for one. A guest is asked before any recipe is.
     * Register one with {@link #guest} when the mod starts, on both sides.
     */
    public interface Guest {
        /** Whether a kiln takes this at all. Asked by the server and by the player's own game, so it may only look at the stack. A kiln lights no fire for what it does not take. */
        boolean takes(ItemStack in);

        /** What comes out of this kiln after a whole firing. The stack that went in is then gone. Never empty for a stack that {@link #takes} said yes to. */
        ItemStack bake(ItemStack in, ServerLevel level, BlockPos kiln);
    }

    private static final List<Guest> GUESTS = new CopyOnWriteArrayList<>();

    public static final RecipeType<BakingRecipe> TYPE = Registry.register(BuiltInRegistries.RECIPE_TYPE, id("baking"), new RecipeType<BakingRecipe>() {
        @Override
        public String toString() {
            return "clayfolk:baking";
        }
    });
    public static final RecipeSerializer<BakingRecipe> SERIALIZER = Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, id("baking"), BakingRecipe.SERIALIZER);
    /** Kept apart from the furnace's, so that a furnace's book never offers what only a kiln can do. */
    public static final RecipeBookCategory CATEGORY = Registry.register(BuiltInRegistries.RECIPE_BOOK_CATEGORY, id("kiln"), new RecipeBookCategory());
    /** Everything a recipe bakes. The player's own game has no recipes, so it asks this. */
    public static final TagKey<Item> BAKES = TagKey.create(Registries.ITEM, id("kiln_bakes"));

    public static final Block KILN = UnderContent.block("kiln", KilnBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_BROWN).requiresCorrectToolForDrops().strength(3.5f, 6)
            .sound(BlockSoundSets.STONE).noOcclusion().lightLevel(s -> s.getValue(BlockStateProperties.LIT) ? 13 : 0));
    public static final Item KILN_ITEM = UnderContent.item(KILN);
    public static final BlockEntityType<KilnEntity> KILN_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("kiln"), new BlockEntityType<>(KilnEntity::new, Set.of(KILN)));
    public static final MenuType<KilnMenu> MENU = Registry.register(BuiltInRegistries.MENU, id("kiln"), new MenuType<>(KilnMenu::new, FeatureFlags.VANILLA_SET));

    private Baking() {}

    static void register() {
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(out -> out.accept(KILN_ITEM));
    }

    /** Lets kilns bake something that is no recipe. */
    public static void guest(Guest guest) {
        GUESTS.add(guest);
    }

    /** Who bakes this, if it is no matter for a recipe. */
    static Guest guestFor(ItemStack in) {
        for (Guest g : GUESTS) if (g.takes(in)) return g;
        return null;
    }

    /** Whether a kiln has any use for this. */
    public static boolean takes(ItemStack in) {
        return !in.isEmpty() && (in.is(BAKES) || guestFor(in) != null);
    }
}

package dev.clayfolk.under;

import com.mojang.serialization.MapCodec;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

/**
 * Dips one piece of clay armour in one jar of glaze, in any crafting grid. The jar is used up. The piece keeps its wear,
 * its name and what is enchanted on it. A piece that has been in a jar before makes nothing.
 */
public final class DipRecipe extends CustomRecipe {
    public static final DipRecipe INSTANCE = new DipRecipe();
    public static final MapCodec<DipRecipe> MAP_CODEC = MapCodec.unit(INSTANCE);
    public static final StreamCodec<RegistryFriendlyByteBuf, DipRecipe> STREAM_CODEC = StreamCodec.unit(INSTANCE);
    public static final RecipeSerializer<DipRecipe> SERIALIZER = new RecipeSerializer<>(MAP_CODEC, STREAM_CODEC);

    /** The dipped piece, or nothing if this is not one piece that can be dipped and one jar. */
    private static ItemStack dipped(CraftingInput input) {
        ItemStack piece = ItemStack.EMPTY;
        Glaze glaze = null;
        for (ItemStack s : input.items()) {
            if (s.isEmpty()) continue;
            Glaze jar = Glaze.of(s);
            if (jar != null && glaze == null) glaze = jar;
            else if (jar == null && piece.isEmpty() && Glazed.takes(s)) piece = s;
            else return ItemStack.EMPTY;
        }
        return piece.isEmpty() || glaze == null ? ItemStack.EMPTY : Glazed.dip(piece, glaze);
    }

    @Override
    public boolean matches(CraftingInput input, Level level) {
        return !dipped(input).isEmpty();
    }

    @Override
    public ItemStack assemble(CraftingInput input) {
        return dipped(input);
    }

    @Override
    public RecipeSerializer<DipRecipe> getSerializer() {
        return SERIALIZER;
    }
}

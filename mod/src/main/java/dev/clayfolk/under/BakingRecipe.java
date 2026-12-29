package dev.clayfolk.under;

import com.mojang.serialization.MapCodec;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeBookCategory;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;

/** What a kiln makes of one thing. Written like a furnace's recipe, with the type {@code clayfolk:baking}. The time is that of a whole firing. */
public final class BakingRecipe extends AbstractCookingRecipe {
    public static final MapCodec<BakingRecipe> MAP_CODEC = cookingMapCodec(BakingRecipe::new);
    public static final StreamCodec<RegistryFriendlyByteBuf, BakingRecipe> STREAM_CODEC = cookingStreamCodec(BakingRecipe::new);
    public static final RecipeSerializer<BakingRecipe> SERIALIZER = new RecipeSerializer<>(MAP_CODEC, STREAM_CODEC);

    public BakingRecipe(Recipe.CommonInfo common, AbstractCookingRecipe.CookingBookInfo book, Ingredient ingredient, ItemStackTemplate result, float experience, int time) {
        super(common, book, ingredient, result, experience, time);
    }

    @Override
    protected Item furnaceIcon() {
        return Baking.KILN_ITEM;
    }

    @Override
    public RecipeSerializer<BakingRecipe> getSerializer() {
        return SERIALIZER;
    }

    @Override
    public RecipeType<BakingRecipe> getType() {
        return Baking.TYPE;
    }

    @Override
    public RecipeBookCategory recipeBookCategory() {
        return Baking.CATEGORY;
    }
}

package dev.clayfolk.folk;

import com.mojang.serialization.MapCodec;
import dev.clayfolk.under.Glaze;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

/**
 * A baked clay person and a jar of glaze: the same one, dipped. The glaze does nothing until a kiln has fired it on.
 * Only someone baked takes a glaze, and only one in a life.
 */
public final class DipRecipe extends CustomRecipe {
    private static final DipRecipe INSTANCE = new DipRecipe();
    public static final RecipeSerializer<DipRecipe> SERIALIZER = new RecipeSerializer<>(MapCodec.unit(INSTANCE), StreamCodec.unit(INSTANCE));

    private DipRecipe() {}

    @Override
    public boolean matches(CraftingInput input, Level level) {
        return !assemble(input).isEmpty();
    }

    /** Empty if this is not one baked clay person who has no glaze and one jar. */
    @Override
    public ItemStack assemble(CraftingInput input) {
        ItemStack person = ItemStack.EMPTY;
        Glaze glaze = null;
        for (ItemStack s : input.items()) {
            if (s.isEmpty()) continue;
            if (s.is(FolkContent.COMPANION) && person.isEmpty()) person = s;
            else if (Glaze.of(s) != null && glaze == null) glaze = Glaze.of(s);
            else return ItemStack.EMPTY;
        }
        if (person.isEmpty() || glaze == null || !CompanionItem.rider(person).takesGlaze()) return ItemStack.EMPTY;
        ItemStack out = person.copyWithCount(1);
        out.set(FolkContent.RIDER, CompanionItem.rider(person).dipped(glaze));
        return out;
    }

    @Override
    public RecipeSerializer<DipRecipe> getSerializer() {
        return SERIALIZER;
    }
}

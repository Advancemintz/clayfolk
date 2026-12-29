package dev.clayfolk.folk;

import com.mojang.serialization.MapCodec;
import dev.clayfolk.city.Faction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

/** A clay soldier and any dye: the same one in another colour. Those who have a city keep the colour of that. */
public final class StainRecipe extends CustomRecipe {
    private static final StainRecipe INSTANCE = new StainRecipe();
    public static final RecipeSerializer<StainRecipe> SERIALIZER = new RecipeSerializer<>(MapCodec.unit(INSTANCE), StreamCodec.unit(INSTANCE));

    private StainRecipe() {}

    @Override
    public boolean matches(CraftingInput input, Level level) {
        return !assemble(input).isEmpty();
    }

    /** Empty if this is not one soldier and one dye that makes a difference. */
    @Override
    public ItemStack assemble(CraftingInput input) {
        ItemStack soldier = ItemStack.EMPTY;
        DyeColor dye = null;
        for (ItemStack s : input.items()) {
            if (s.isEmpty()) continue;
            if (s.is(FolkContent.COMPANION) && soldier.isEmpty()) soldier = s;
            else if (s.get(DataComponents.DYE) != null && dye == null) dye = s.get(DataComponents.DYE);
            else return ItemStack.EMPTY;
        }
        if (soldier.isEmpty() || dye == null) return ItemStack.EMPTY;
        Rider r = CompanionItem.rider(soldier);
        int faction = Faction.of(dye).ordinal();
        if (r.city() >= 0 || r.faction() == faction || r.baked()) return ItemStack.EMPTY;
        ItemStack out = soldier.copyWithCount(1);
        out.set(FolkContent.RIDER, r.withFaction(faction));
        return out;
    }

    @Override
    public RecipeSerializer<StainRecipe> getSerializer() {
        return SERIALIZER;
    }
}

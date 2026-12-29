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
 * Mends a worn piece of clay armour with balls of its own clay, in any crafting grid.
 * It costs nothing else, and the piece keeps its name and what is enchanted on it.
 */
public final class MendRecipe extends CustomRecipe {
    public static final MendRecipe INSTANCE = new MendRecipe();
    public static final MapCodec<MendRecipe> MAP_CODEC = MapCodec.unit(INSTANCE);
    public static final StreamCodec<RegistryFriendlyByteBuf, MendRecipe> STREAM_CODEC = StreamCodec.unit(INSTANCE);
    public static final RecipeSerializer<MendRecipe> SERIALIZER = new RecipeSerializer<>(MAP_CODEC, STREAM_CODEC);

    /** How much wear one ball takes off this piece. */
    public static int mends(ItemStack piece) {
        return piece.getItem() instanceof ClayArmourItem armour ? Math.max(1, Math.round(piece.getMaxDamage() * armour.set.mends)) : 0;
    }

    /** The mended piece, or nothing if this is not one worn piece and balls of its clay, or if it is more balls than it needs. */
    private static ItemStack mended(CraftingInput input) {
        ItemStack piece = ItemStack.EMPTY;
        for (ItemStack s : input.items()) {
            if (s.getItem() instanceof ClayArmourItem) {
                if (!piece.isEmpty()) return ItemStack.EMPTY;
                piece = s;
            }
        }
        if (piece.isEmpty() || !piece.isDamaged()) return ItemStack.EMPTY;
        ClayArmourItem armour = (ClayArmourItem) piece.getItem();
        int balls = 0;
        for (ItemStack s : input.items()) {
            if (s.isEmpty() || s == piece) continue;
            if (!s.is(armour.set.clay.ball)) return ItemStack.EMPTY;
            balls++;
        }
        int each = mends(piece);
        if (balls == 0 || (balls - 1) * each >= piece.getDamageValue()) return ItemStack.EMPTY;
        ItemStack out = piece.copyWithCount(1);
        out.setDamageValue(Math.max(0, piece.getDamageValue() - balls * each));
        return out;
    }

    @Override
    public boolean matches(CraftingInput input, Level level) {
        return !mended(input).isEmpty();
    }

    @Override
    public ItemStack assemble(CraftingInput input) {
        return mended(input);
    }

    @Override
    public RecipeSerializer<MendRecipe> getSerializer() {
        return SERIALIZER;
    }
}

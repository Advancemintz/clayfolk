package dev.clayfolk.folk;

import dev.clayfolk.city.Faction;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.phys.Vec3;

/** Soldiers can be stained, and start a camp of the colour most of them have. */
public class StainTests {
    private static ItemStack craft(GameTestHelper test, ItemStack... in) {
        CraftingInput input = CraftingInput.of(in.length, 1, List.of(in));
        return test.getLevel().recipeAccess().getRecipeFor(RecipeType.CRAFTING, input, test.getLevel()).map(r -> r.value().assemble(input)).orElse(ItemStack.EMPTY);
    }

    private static ItemStack soldier(int faction, int city) {
        return CompanionItem.stack(new Rider("Dab", faction, city, 6));
    }

    @GameTest
    public void anyDyeStainsASoldier(GameTestHelper test) {
        for (DyeColor dye : DyeColor.VALUES) {
            Rider r = CompanionItem.rider(craft(test, new ItemStack(Items.DYE.pick(dye)), soldier(-1, -1)));
            test.assertTrue(r.equals(new Rider("Dab", Faction.of(dye).ordinal(), -1, 6)), dye + " made " + r);
        }
        ItemStack red = new ItemStack(Items.DYE.pick(DyeColor.RED));
        test.assertTrue(CompanionItem.rider(craft(test, soldier(Faction.LIME.ordinal(), -1), red)).faction() == 0, "it cannot be stained again");
        Rider crowned = CompanionItem.rider(craft(test, CompanionItem.stack(new Rider("Dab", -1, -1, 6).crowned()), red));
        test.assertTrue(crowned.champion() && crowned.faction() == 0, "a champion lost the clay of one: " + crowned);
        test.assertTrue(craft(test, soldier(0, -1), red).isEmpty(), "wastes dye on one who is red");
        test.assertTrue(craft(test, soldier(3, 2), red).isEmpty(), "stains someone who has a city");
        test.assertTrue(craft(test, soldier(-1, -1), red, red).isEmpty() && craft(test, soldier(-1, -1), soldier(-1, -1), red).isEmpty(), "takes too much");
        test.succeed();
    }

    @GameTest
    public void mostOfThemPickTheColour(GameTestHelper test) {
        Vec3 at = Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(1, 2, 1)));
        int lime = Faction.LIME.ordinal(), blue = Faction.BLUE.ordinal();
        List<SoldierMob> band = new ArrayList<>();
        for (int f : new int[] {-1, -1}) band.add(SoldierMob.free(test.getLevel(), at, new Rider("Pip", f, -1, 10)));
        test.assertTrue(SoldierMob.colour(band) == null, "plain ones have a colour");
        for (int f : new int[] {lime, blue, blue}) band.add(SoldierMob.free(test.getLevel(), at, new Rider("Pip", f, -1, 10)));
        test.assertTrue(SoldierMob.colour(band) == Faction.BLUE, "most are blue, not " + SoldierMob.colour(band));
        test.assertTrue(band.getLast().rider().faction() == blue && band.getLast().rider().name().equals("Pip"), "lost its colour when set down: " + band.getLast().rider());
        band.forEach(SoldierMob::discard);
        test.succeed();
    }
}

package dev.clayfolk.under;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** The six glazes and their jars. */
public final class GlazeTests {
    @GameTest
    public void everyGlazeHasAJarAndEveryJarItsGlaze(GameTestHelper test) {
        // The order is kept in saves.
        String[] order = {"celadon", "tenmoku", "cobalt", "ash", "crackle", "lustre"};
        test.assertTrue(Glaze.values().length == order.length, "there are " + Glaze.values().length + " glazes");
        for (int i = 0; i < order.length; i++) {
            Glaze g = Glaze.values()[i];
            test.assertTrue(g.key.equals(order[i]) && g.number() == i + 1 && Glaze.of(i + 1) == g, g + " is not number " + (i + 1));
            String id = BuiltInRegistries.ITEM.getKey(g.jar()).toString();
            test.assertTrue(id.equals("clayfolk:" + g.key + "_glaze_jar"), "the jar of " + g + " is " + id);
            test.assertTrue(Glaze.of(new ItemStack(g.jar())) == g && Glaze.of(new ItemStack(g.jar(), 7)) == g, "a jar of " + g + " is not known for one");
            for (Glaze other : Glaze.values()) test.assertTrue(other == g || other.jar() != g.jar(), g + " and " + other + " share a jar");
        }
        test.assertTrue(Glaze.of(0) == null && Glaze.of(7) == null, "a number nobody knows is a glaze");
        test.assertTrue(Glaze.of(ItemStack.EMPTY) == null && Glaze.of(new ItemStack(Items.GLASS_BOTTLE)) == null && Glaze.of(new ItemStack(Items.HONEY_BOTTLE)) == null, "something that is no jar has a glaze");
        test.succeed();
    }
}

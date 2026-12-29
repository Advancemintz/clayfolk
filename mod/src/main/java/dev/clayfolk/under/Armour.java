package dev.clayfolk.under;

import static dev.clayfolk.mini.MiniContent.id;

import dev.clayfolk.under.Clays.Clay;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.equipment.ArmorMaterial;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.equipment.EquipmentAsset;
import net.minecraft.world.item.equipment.EquipmentAssets;

/**
 * Armour of baked tiles. It protects like iron and wears faster, the cracks show as it wears,
 * and a ball of its own clay mends it in the crafting grid at no other cost.
 */
public final class Armour {
    private Armour() {}

    /** The four pieces, from the head down. */
    public static final ArmorType[] PIECES = {ArmorType.HELMET, ArmorType.CHESTPLATE, ArmorType.LEGGINGS, ArmorType.BOOTS};
    private static final EquipmentSlot[] WORN = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    /** How a piece looks: whole, cracked from a third worn, crazed from two thirds. */
    public static final String[] LOOKS = {"", "_cracked", "_crazed"};

    /** What each piece of grog takes off the harm of a blast or a fall. All four take off half. */
    public static final float GROG_EASES = 0.125f;

    /** A set of one clay. */
    public static final class Set {
        public final Clay clay;
        public final ArmorMaterial material;
        /** How much of a whole piece one ball mends. */
        public final float mends;
        public final Map<ArmorType, Item> pieces = new EnumMap<>(ArmorType.class);
        final List<ResourceKey<EquipmentAsset>> looks = new ArrayList<>();

        Set(Clay clay, int wear, int enchants, float mends) {
            this.clay = clay;
            this.mends = mends;
            for (String look : LOOKS) looks.add(ResourceKey.create(EquipmentAssets.ROOT_ID, id(clay.name + look)));
            TagKey<Item> ball = TagKey.create(Registries.ITEM, id("repairs_" + clay.name + "_armor"));
            Map<ArmorType, Integer> guards = new EnumMap<>(Map.of(ArmorType.BOOTS, 2, ArmorType.LEGGINGS, 5, ArmorType.CHESTPLATE, 6, ArmorType.HELMET, 2, ArmorType.BODY, 5));
            material = new ArmorMaterial(wear, guards, enchants, BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.DECORATED_POT_INSERT), 0, 0, ball, looks.get(0));
            for (ArmorType type : PIECES) {
                pieces.put(type, UnderContent.item(clay.name + "_" + type.getName(), p -> new ClayArmourItem(this, p), new Item.Properties().humanoidArmor(material, type)));
            }
        }

        public Item piece(ArmorType type) {
            return pieces.get(type);
        }
    }

    // Iron wears at 15. Umber is the cheap one to mend: a ball mends half a piece.
    public static final Set UMBER = new Set(Clays.UMBER, 8, 12, 0.5f);
    public static final Set GROG = new Set(Clays.GROG, 10, 10, 0.25f);
    public static final List<Set> ALL = List.of(UMBER, GROG);

    public static final RecipeSerializer<MendRecipe> MENDING = Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, id("mending"), MendRecipe.SERIALIZER);

    /** How many pieces of this set someone wears. */
    public static int worn(LivingEntity who, Set set) {
        int n = 0;
        for (EquipmentSlot slot : WORN) {
            if (who.getItemBySlot(slot).getItem() instanceof ClayArmourItem piece && piece.set == set) n++;
        }
        return n;
    }

    /** What is left of this harm for someone who wears grog. Asked after armour and enchantments have had their part. */
    public static float eased(LivingEntity who, DamageSource source, float harm) {
        if (harm <= 0 || !(source.is(DamageTypeTags.IS_EXPLOSION) || source.is(DamageTypeTags.IS_FALL))) return harm;
        int n = worn(who, GROG);
        return n == 0 ? harm : harm * (1 - GROG_EASES * n);
    }

    static void register() {
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(out -> {
            for (Set set : ALL) for (ArmorType type : PIECES) out.accept(set.piece(type));
        });
    }
}

package dev.clayfolk.under;

import static dev.clayfolk.mini.MiniContent.id;

import dev.clayfolk.under.Clays.Clay;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.equipment.ArmorMaterial;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.equipment.EquipmentAsset;
import net.minecraft.world.item.equipment.EquipmentAssets;
import net.minecraft.world.level.block.Block;
import org.jspecify.annotations.Nullable;

/**
 * Armour of baked tiles. Umber and grog protect like iron and wear faster, the cracks show as it wears,
 * and a ball of its own clay mends it in the crafting grid at no other cost.
 *
 * <p>Ironclay guards as diamond does and is heavy: each piece makes its wearer {@link #HEAVY} slower and harder to push.
 * Porcelain lies between iron and diamond and is light: each piece makes its wearer {@link #LIGHT} faster, and shards
 * fly at whoever strikes them, {@link #SHARDS} of harm for each piece. It is thin, and wears fastest of all.
 *
 * <p>First clay is not baked. A piece of it is a piece of ironclay with first clay worked over it. It guards just under
 * netherite, weighs nothing, and mends itself: a point of wear every {@link #MENDS_EVERY} ticks while its wearer stands
 * on clay or mud, or in slip.
 */
public final class Armour {
    private Armour() {}

    /** The four pieces, from the head down. */
    public static final ArmorType[] PIECES = {ArmorType.HELMET, ArmorType.CHESTPLATE, ArmorType.LEGGINGS, ArmorType.BOOTS};
    static final EquipmentSlot[] WORN = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    /** How a piece looks: whole, cracked from a third worn, crazed from two thirds. */
    public static final String[] LOOKS = {"", "_cracked", "_crazed"};

    /** What each piece of grog takes off the harm of a blast or a fall. All four take off half. */
    public static final float GROG_EASES = 0.125f;
    /** How much of their speed each piece of ironclay takes from its wearer, and each piece of porcelain adds. */
    public static final double HEAVY = 0.03, LIGHT = 0.03;
    /** How much of a push each piece of ironclay takes off. Netherite takes off 0.1. */
    public static final float FIRM = 0.15f;
    /** The harm that each piece of porcelain does to whoever strikes its wearer by hand. */
    public static final float SHARDS = 1;
    /** A worn piece of first clay mends one point of wear in this many ticks, while its wearer stands on what {@link #MENDS_ON} names. */
    public static final int MENDS_EVERY = 20;
    /** Clay and mud, raw clay of every tier, and slip, which is water. */
    public static final TagKey<Block> MENDS_ON = TagKey.create(Registries.BLOCK, id("mends_first_clay"));

    /** A set of one clay. */
    public static final class Set {
        public final Clay clay;
        public final ArmorMaterial material;
        /** How much of a whole piece one ball mends. */
        public final float mends;
        public final Map<ArmorType, Item> pieces = new EnumMap<>(ArmorType.class);
        final List<ResourceKey<EquipmentAsset>> looks = new ArrayList<>();

        /** Whether shards fly from it at whoever strikes its wearer. */
        public final boolean sharp;
        /** Whether it mends itself on clay. Only first clay does. */
        public final boolean mendsItself;

        /** As iron guards, and no more to it. */
        Set(Clay clay, int wear, int enchants, float mends) {
            this(clay, wear, enchants, mends, new int[] {2, 6, 5, 2, 5}, 0, 0, 0, false);
        }

        /** {@code guards} is for the head, the chest, the legs, the feet, and an animal's body. {@code speed} is what each piece adds to its wearer's, as a part of it. */
        Set(Clay clay, int wear, int enchants, float mends, int[] guards, float tough, float firm, double speed, boolean sharp) {
            this.clay = clay;
            this.mends = mends;
            this.sharp = sharp;
            mendsItself = clay == Clays.FIRST;
            for (String look : LOOKS) looks.add(ResourceKey.create(EquipmentAssets.ROOT_ID, id(clay.name + look)));
            TagKey<Item> ball = TagKey.create(Registries.ITEM, id("repairs_" + clay.name + "_armor"));
            Map<ArmorType, Integer> each = new EnumMap<>(Map.of(ArmorType.HELMET, guards[0], ArmorType.CHESTPLATE, guards[1], ArmorType.LEGGINGS, guards[2], ArmorType.BOOTS, guards[3], ArmorType.BODY, guards[4]));
            material = new ArmorMaterial(wear, each, enchants, BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.DECORATED_POT_INSERT), tough, firm, ball, looks.get(0));
            for (ArmorType type : PIECES) {
                Item.Properties made = new Item.Properties().humanoidArmor(material, type);
                if (speed != 0) {
                    made = made.attributes(material.createAttributes(type).withModifierAdded(Attributes.MOVEMENT_SPEED,
                            new AttributeModifier(id("armor." + type.getName() + ".weight"), speed, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL), EquipmentSlotGroup.bySlot(type.getSlot())));
                }
                Item.Properties with = made;
                pieces.put(type, UnderContent.item(clay.name + "_" + type.getName(), p -> new ClayArmourItem(this, p), with));
            }
        }

        public Item piece(ArmorType type) {
            return pieces.get(type);
        }
    }

    // Iron wears at 15. Umber is the cheap one to mend: a ball mends half a piece.
    public static final Set UMBER = new Set(Clays.UMBER, 8, 12, 0.5f);
    public static final Set GROG = new Set(Clays.GROG, 10, 10, 0.25f);
    // Diamond wears at 33 and guards 3, 8, 6 and 3 with a toughness of 2.
    public static final Set IRONCLAY = new Set(Clays.IRONCLAY, 22, 9, 0.25f, new int[] {3, 8, 6, 3, 11}, 2, FIRM, -HEAVY, false);
    // Baked kaolin is porcelain. Iron guards 15 in all and diamond 20: this guards 18, and is the thinnest there is.
    public static final Set PORCELAIN = new Set(Clays.KAOLIN, 7, 15, 0.34f, new int[] {3, 7, 6, 2, 7}, 1, 0, LIGHT, true);
    // Netherite wears at 37 and guards as diamond does, with a toughness of 3 and 0.1 off a push for each piece.
    public static final Set FIRST = new Set(Clays.FIRST, 35, 12, 0.25f, new int[] {3, 8, 6, 3, 11}, 2.5f, 0, 0, false);
    /** The four that are made of baked tiles. First clay is not among them, as it is not among the clays that are built with. */
    public static final List<Set> ALL = List.of(UMBER, GROG, IRONCLAY, PORCELAIN);

    public static final RecipeSerializer<MendRecipe> MENDING = Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, id("mending"), MendRecipe.SERIALIZER);

    /** Whether somebody stands on clay or mud, or in slip: where armour of first clay mends itself. */
    public static boolean onClay(Entity who) {
        return who.getInBlockState().is(MENDS_ON) || who.onGround() && who.getBlockStateOn().is(MENDS_ON);
    }

    /** A worn piece of first clay mends itself. Asked every tick for each piece a player has. */
    public static void mend(ItemStack piece, ServerLevel level, Entity owner, @Nullable EquipmentSlot slot) {
        if (slot == null || !slot.isArmor() || !piece.isDamaged() || (level.getGameTime() + slot.ordinal() * 5L) % MENDS_EVERY != 0 || !onClay(owner)) return;
        piece.setDamageValue(piece.getDamageValue() - 1);
    }

    /** How many pieces of this set someone wears. */
    public static int worn(LivingEntity who, Set set) {
        int n = 0;
        for (EquipmentSlot slot : WORN) {
            if (who.getItemBySlot(slot).getItem() instanceof ClayArmourItem piece && piece.set == set) n++;
        }
        return n;
    }

    /**
     * What is left of this harm for someone who wears armour of clay, and what the armour does to whoever did it.
     * Asked once for each blow, after armour and enchantments have had their part.
     */
    public static float eased(LivingEntity who, DamageSource source, float harm) {
        if (harm <= 0) return harm;
        shards(who, source);
        harm = Glazed.struck(who, source, harm);
        if (!(source.is(DamageTypeTags.IS_EXPLOSION) || source.is(DamageTypeTags.IS_FALL))) return harm;
        int n = worn(who, GROG);
        return n == 0 ? harm : harm * (1 - GROG_EASES * n);
    }

    /** Porcelain: shards at whoever struck by hand. What is done with shards and thorns does not set off more of them. */
    private static void shards(LivingEntity who, DamageSource source) {
        if (!(who.level() instanceof ServerLevel level) || !(source.getDirectEntity() instanceof LivingEntity by) || by == who || source.is(DamageTypeTags.AVOIDS_GUARDIAN_THORNS)) return;
        int n = 0;
        for (Set set : ALL) if (set.sharp) n += worn(who, set);
        if (n == 0) return;
        by.hurtServer(level, who.damageSources().thorns(who), SHARDS * n);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Clays.KAOLIN.baked.defaultBlockState()), who.getX(), who.getY(0.6), who.getZ(), 6 * n, 0.3, 0.3, 0.3, 0.1);
        level.playSound(null, who.blockPosition(), SoundEvents.DECORATED_POT_SHATTER.value(), who.getSoundSource(), 0.5f, 1.7f);
    }

    static void register() {
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(out -> {
            for (Set set : ALL) for (ArmorType type : PIECES) out.accept(set.piece(type));
            for (ArmorType type : PIECES) out.accept(FIRST.piece(type));
        });
    }
}

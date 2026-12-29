package dev.clayfolk.under;

import static dev.clayfolk.mini.MiniContent.id;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.component.MobVisibility;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.level.gamerules.GameRules;
import org.jspecify.annotations.Nullable;

/**
 * Glaze on armour of baked clay. A piece and a jar of glaze in a crafting grid make a dipped piece: it looks dull and does
 * nothing more. A dipped piece that goes through a whole firing in a kiln is glazed for good. It shows the colour of its
 * glaze and has that glaze's power. A piece has one glaze for life: one that was dipped is never dipped again.
 *
 * <p>Every power is by the piece. One piece does a quarter of what all four do:
 * <ul>
 * <li>Celadon: in water or rain each piece heals {@link #HEALS} every {@link #HEALS_EVERY} ticks.
 * <li>Tenmoku: each piece takes {@link #FIRE_EASES} off the harm of fire, so all four take all of it. Whoever strikes the
 * wearer by hand burns for {@link #BURNS} seconds for each piece.
 * <li>Cobalt: when somebody harms the wearer, the armour shouts, no more often than every {@link #SHOUT_EVERY} ticks. What
 * goes for people within {@link #SHOUT_REACH} blocks and one more for each piece stands stunned for a second and one more
 * for each piece. Nothing with more than {@link #STUNS_UP_TO} health is stunned.
 * <li>Ash: each piece lets the beasts of the land below see the wearer from {@link #UNSEEN} as far. All four: a tenth.
 * <li>Crackle: each piece takes {@link #BLAST_EASES} off the harm of a blast, and {@link #BLAST_BACK} of it goes back to
 * whoever set it off.
 * <li>Lustre: each piece gives one chance in eight that what the wearer kills leaves its loot twice.
 * </ul>
 */
public final class Glazed {
    private Glazed() {}

    /** Something that a shout does not stun, whatever its health. */
    public interface Unshaken {}

    /** What is written on a piece that has been in a jar: the number of its glaze, and whether it has been fired since. */
    public record Coat(int glaze, boolean fired) {
        public static final Codec<Coat> CODEC = RecordCodecBuilder.create(i -> i.group(Codec.INT.fieldOf("glaze").forGetter(Coat::glaze), Codec.BOOL.optionalFieldOf("fired", false).forGetter(Coat::fired)).apply(i, Coat::new));
        public static final StreamCodec<ByteBuf, Coat> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Coat::glaze, ByteBufCodecs.BOOL, Coat::fired, Coat::new);
    }

    public static final DataComponentType<Coat> COAT = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, id("glaze"),
            DataComponentType.<Coat>builder().persistent(Coat.CODEC).networkSynchronized(Coat.STREAM_CODEC).build());
    public static final RecipeSerializer<DipRecipe> DIPPING = Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, id("dipping"), DipRecipe.SERIALIZER);
    /** The beasts that ash glaze hides its wearer from. */
    public static final TagKey<EntityType<?>> FOOLED = TagKey.create(Registries.ENTITY_TYPE, id("ash_glaze_fools"));

    public static final int HEALS_EVERY = 80;
    public static final float HEALS = 0.5f;
    public static final float FIRE_EASES = 0.25f;
    public static final int BURNS = 2;
    public static final int SHOUT_EVERY = 200, SHOUT_REACH = 3, STUNS = 20;
    public static final float STUNS_UP_TO = 100;
    public static final float UNSEEN = 0.55f;
    public static final float BLAST_EASES = 0.125f, BLAST_BACK = 0.1f;
    public static final float LOOT = 0.125f;
    /** The pale grey that raw glaze has before the fire has brought its colour out. */
    private static final int RAW = 0xB4AEA4;

    /** When each wearer's armour last shouted. Not kept in saves: after a restart it can shout at once. */
    private static final Map<LivingEntity, Long> SHOUTED = new WeakHashMap<>();

    /** The glaze this piece has for good, or null: also for a piece that is only dipped. */
    public static @Nullable Glaze of(ItemStack piece) {
        Coat coat = piece.get(COAT);
        return coat != null && coat.fired ? Glaze.of(coat.glaze) : null;
    }

    /** The glaze this piece was dipped in and has not been fired with yet, or null. */
    public static @Nullable Glaze dipped(ItemStack piece) {
        Coat coat = piece.get(COAT);
        return coat != null && !coat.fired ? Glaze.of(coat.glaze) : null;
    }

    /** Whether this can be dipped: a piece of armour of baked clay that has never been in a jar. */
    public static boolean takes(ItemStack piece) {
        return piece.getItem() instanceof ClayArmourItem && !piece.has(COAT);
    }

    /** One of this piece as it comes out of a jar. The piece that went in is not changed. */
    public static ItemStack dip(ItemStack piece, Glaze glaze) {
        ItemStack out = piece.copyWithCount(1);
        out.set(COAT, new Coat(glaze.number(), false));
        // Mostly the grey of raw glaze, with a breath of what it will be.
        show(out, mix(RAW, glaze.color, 0.25f));
        return out;
    }

    /** One of this dipped piece as it comes out of a kiln: glazed for good. Something that was not dipped comes back as it is. */
    public static ItemStack fire(ItemStack piece) {
        Glaze glaze = dipped(piece);
        ItemStack out = piece.copyWithCount(1);
        if (glaze == null) return out;
        out.set(COAT, new Coat(glaze.number(), true));
        show(out, glaze.color);
        if (glaze == Glaze.ASH) BuiltInRegistries.ENTITY_TYPE.get(FOOLED).ifPresent(beasts -> out.set(DataComponents.MOB_VISIBILITY, new MobVisibility(beasts, UNSEEN)));
        return out;
    }

    /** A piece dipped and fired at once, for whoever hands out glazed armour. */
    public static ItemStack glazed(ItemStack piece, Glaze glaze) {
        return takes(piece) ? fire(dip(piece, glaze)) : piece.copyWithCount(1);
    }

    /** The colour is shown as a dye is, on the piece in the hand and on the body. The game is not to call the piece dyed. */
    private static void show(ItemStack piece, int colour) {
        piece.set(DataComponents.DYED_COLOR, new DyedItemColor(colour));
        piece.set(DataComponents.TOOLTIP_DISPLAY, piece.getOrDefault(DataComponents.TOOLTIP_DISPLAY, TooltipDisplay.DEFAULT).withHidden(DataComponents.DYED_COLOR, true).withHidden(DataComponents.MOB_VISIBILITY, true));
    }

    private static int mix(int a, int b, float much) {
        int out = 0;
        for (int shift = 0; shift <= 16; shift += 8) out |= Math.round((a >> shift & 255) * (1 - much) + (b >> shift & 255) * much) << shift;
        return out;
    }

    /** How many pieces glazed with this somebody wears. */
    public static int worn(LivingEntity who, Glaze glaze) {
        int n = 0;
        for (EquipmentSlot slot : Armour.WORN) if (of(who.getItemBySlot(slot)) == glaze) n++;
        return n;
    }

    /** What is left of this harm for somebody in glazed armour, and what the glaze does about it. Asked once for each blow. */
    static float struck(LivingEntity who, DamageSource source, float harm) {
        if (!(who.level() instanceof ServerLevel level)) return harm;
        int fire = 0, shout = 0, blast = 0;
        for (EquipmentSlot slot : Armour.WORN) {
            Glaze glaze = of(who.getItemBySlot(slot));
            if (glaze == Glaze.TENMOKU) fire++;
            else if (glaze == Glaze.COBALT) shout++;
            else if (glaze == Glaze.CRACKLE) blast++;
        }
        if (fire + shout + blast == 0) return harm;
        // What the armour itself did to somebody sets nothing off.
        boolean answer = !source.is(DamageTypes.THORNS);
        if (fire > 0) {
            if (source.is(DamageTypeTags.IS_FIRE)) {
                harm *= 1 - FIRE_EASES * fire;
                if (fire >= 4) who.clearFire();
            }
            if (answer && source.getDirectEntity() instanceof LivingEntity by && by != who) by.igniteForSeconds(BURNS * fire);
        }
        if (blast > 0 && source.is(DamageTypeTags.IS_EXPLOSION)) {
            float back = harm * BLAST_BACK * blast;
            harm *= 1 - BLAST_EASES * blast;
            if (source.getEntity() instanceof LivingEntity by && by != who && by.isAlive()) by.hurtServer(level, who.damageSources().thorns(who), back);
        }
        if (shout > 0 && answer && source.getEntity() instanceof LivingEntity by && by != who) shout(level, who, by, shout);
        return harm;
    }

    /** The shout of cobalt, at whoever did the harm and those about. Says whether there was one: there is none while the last still rings. */
    public static boolean shout(ServerLevel level, LivingEntity who, @Nullable LivingEntity at, int pieces) {
        long now = level.getGameTime();
        Long last = SHOUTED.get(who);
        if (pieces <= 0 || last != null && now >= last && now - last < SHOUT_EVERY) return false;
        SHOUTED.put(who, now);
        if (who instanceof Player p) {
            // The pieces show how long until the next.
            for (EquipmentSlot slot : Armour.WORN) if (of(who.getItemBySlot(slot)) == Glaze.COBALT) p.getCooldowns().addCooldown(who.getItemBySlot(slot), SHOUT_EVERY);
        }
        int ticks = STUNS * (1 + pieces);
        for (Mob m : level.getEntitiesOfClass(Mob.class, who.getBoundingBox().inflate(SHOUT_REACH + pieces), m -> stuns(m, who, at))) {
            m.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, ticks, 6, false, true), who);
            m.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, ticks, 2, false, true), who);
            m.getNavigation().stop();
        }
        level.playSound(null, who.blockPosition(), SoundEvents.BELL_BLOCK, who.getSoundSource(), 1.2f, 0.5f);
        level.playSound(null, who.blockPosition(), SoundEvents.BELL_RESONATE, who.getSoundSource(), 1, 1.4f);
        level.sendParticles(ParticleTypes.SONIC_BOOM, who.getX(), who.getY(0.6), who.getZ(), 1, 0, 0, 0, 0);
        return true;
    }

    /** Whom a shout stuns: whoever did the harm, what goes for people, and whatever is after the wearer. Not the wearer's own, and nothing great. */
    private static boolean stuns(Mob m, LivingEntity who, @Nullable LivingEntity at) {
        if (m == who || !m.isAlive() || m.getMaxHealth() > STUNS_UP_TO || m instanceof Unshaken || m instanceof OwnableEntity pet && pet.getOwner() == who) return false;
        return m == at || m.getType().getCategory() == MobCategory.MONSTER || m.getTarget() == who;
    }

    /** Celadon heals in water, and four pieces of tenmoku keep fire off altogether. Asked for every piece that is worn, every tick. */
    static void tick(ItemStack piece, ServerLevel level, Entity owner, @Nullable EquipmentSlot slot) {
        if (slot == null || !slot.isArmor() || !(owner instanceof LivingEntity who)) return;
        long now = level.getGameTime();
        // Each piece heals in its own tick, so that four do not heal in one.
        boolean heals = (now + slot.ordinal() * 20L) % HEALS_EVERY == 0, fire = slot == EquipmentSlot.CHEST && now % 10 == 0;
        if (!heals && !fire) return;
        Glaze glaze = of(piece);
        Equippable fits = piece.get(DataComponents.EQUIPPABLE);
        if (glaze == null || fits == null || fits.slot() != slot) return;
        if (heals && glaze == Glaze.CELADON && who.isInWaterOrRain() && who.getHealth() < who.getMaxHealth()) who.heal(HEALS);
        if (fire && glaze == Glaze.TENMOKU && worn(who, Glaze.TENMOKU) >= 4) {
            // The game's own way to say that fire does nothing. Without it every flame would still be felt as a blow of no harm.
            who.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 30, 0, true, false, false));
            if (!who.isInLava()) who.clearFire();
        }
    }

    /** Lustre: now and then what the wearer kills leaves its loot once more. Never a cone, of which there is one each. */
    private static void loot(LivingEntity dead, DamageSource source) {
        if (!(dead instanceof Mob mob) || mob.isBaby() || !(dead.level() instanceof ServerLevel level) || !(source.getEntity() instanceof LivingEntity by) || by == dead) return;
        int n = worn(by, Glaze.LUSTRE);
        if (n == 0 || !level.getGameRules().get(GameRules.MOB_DROPS) || level.getRandom().nextFloat() >= LOOT * n) return;
        mob.getLootTable().ifPresent(table -> mob.dropFromLootTable(level, source, by instanceof Player, table, stack -> {
            if (!Cones.ALL.contains(stack.getItem())) mob.spawnAtLocation(level, stack);
        }));
    }

    static void register() {
        Baking.guest(new Baking.Guest() {
            @Override
            public boolean takes(ItemStack in) {
                return dipped(in) != null;
            }

            @Override
            public ItemStack bake(ItemStack in, ServerLevel level, BlockPos kiln) {
                return fire(in);
            }
        });
        ServerLivingEntityEvents.AFTER_DEATH.register(Glazed::loot);
    }
}

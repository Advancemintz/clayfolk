package dev.clayfolk.under;

import static dev.clayfolk.mini.MiniContent.id;

import com.mojang.serialization.Codec;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ToolMaterial;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractCandleBlock;
import net.minecraft.world.level.block.BucketPickup;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Two of the potter's tools.
 *
 * <p>The Wire is a sword, thin and quick. It does {@link #MORE} times the harm to anything of clay, soft or baked:
 * every person, animal and monster that this mod brings is clay.
 *
 * <p>The Sponge takes up one block of water, or of slip, which is water: used on it, as a bucket is. It then holds
 * {@link #SQUEEZES} squeezes. Used on anything else it is squeezed out over what is in front of whoever holds it.
 * Within {@link #WIDE} blocks of a point {@link #REACH} blocks before their eyes, that is water for everything: a hot
 * baked thing is crazed, a heap of shards is taken in, the Bottle Kiln's fire is out, whatever burns stops burning, and
 * fire, candles, campfires and the vents in the floor of the King's hall go out.
 */
public final class Tools {
    private Tools() {}

    /** The Wire does this many times the harm to clay. */
    public static final float MORE = 2;
    /** How many times a wet Sponge can be squeezed, how far before the eyes the water falls, and how far about. */
    public static final int SQUEEZES = 3;
    public static final double REACH = 2.5, WIDE = 2.5;
    /** Ticks between two squeezes. */
    private static final int RESTS = 10;

    /** How many squeezes a Sponge still holds. A dry one has none of this. */
    public static final DataComponentType<Integer> SOAKED = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, id("soaked"),
            DataComponentType.<Integer>builder().persistent(Codec.intRange(1, SQUEEZES)).networkSynchronized(ByteBufCodecs.VAR_INT).build());

    public static final Item WIRE = UnderContent.item("wire", Wire::new, new Item.Properties().sword(ToolMaterial.IRON, 1, -2.0f));
    public static final Item SPONGE = UnderContent.item("potters_sponge", Sponge::new, new Item.Properties().stacksTo(1));

    /** Whether this is of clay: any living thing that this mod brings. */
    public static boolean ofClay(Entity what) {
        return what instanceof LivingEntity && BuiltInRegistries.ENTITY_TYPE.getKey(what.getType()).getNamespace().equals("clayfolk");
    }

    /** How many squeezes this Sponge holds. */
    public static int soaked(ItemStack sponge) {
        return sponge.getOrDefault(SOAKED, 0);
    }

    private static final class Wire extends Item {
        Wire(Properties properties) {
            super(properties);
        }

        /** The game adds this to the harm of a blow, for a player's blow and for a mob's. */
        @Override
        public float getAttackDamageBonus(Entity victim, float damage, DamageSource source) {
            return ofClay(victim) ? damage * (MORE - 1) : 0;
        }

        @Override
        @SuppressWarnings("deprecation")
        public void appendHoverText(ItemStack wire, TooltipContext context, TooltipDisplay display, Consumer<Component> lines, TooltipFlag flag) {
            lines.accept(Component.translatable("item.clayfolk.wire.clay").withStyle(ChatFormatting.BLUE));
        }
    }

    private static final class Sponge extends Item {
        Sponge(Properties properties) {
            super(properties);
        }

        @Override
        public InteractionResult use(Level level, Player player, InteractionHand hand) {
            ItemStack sponge = player.getItemInHand(hand);
            int holds = soaked(sponge);
            BlockHitResult hit = getPlayerPOVHitResult(level, player, ClipContext.Fluid.SOURCE_ONLY);
            if (holds < SQUEEZES && hit.getType() == HitResult.Type.BLOCK) {
                BlockPos at = hit.getBlockPos();
                BlockState state = level.getBlockState(at);
                if (state.getFluidState().is(FluidTags.WATER) && state.getBlock() instanceof BucketPickup water && level.mayInteract(player, at) && player.mayUseItemAt(at, hit.getDirection(), sponge)) {
                    // Taken up as a bucket takes it: the block of water is gone.
                    if (!level.isClientSide() && !water.pickupBlock(player, level, at, state).isEmpty()) {
                        sponge.set(SOAKED, SQUEEZES);
                        level.playSound(null, at, SoundEvents.SPONGE_ABSORB, SoundSource.PLAYERS, 1, 1);
                    }
                    return InteractionResult.SUCCESS;
                }
            }
            if (holds <= 0) return InteractionResult.PASS;
            if (level instanceof ServerLevel server) {
                squeeze(server, player);
                if (!player.hasInfiniteMaterials()) {
                    if (holds > 1) sponge.set(SOAKED, holds - 1);
                    else sponge.remove(SOAKED);
                }
                player.getCooldowns().addCooldown(sponge, RESTS);
            }
            return InteractionResult.SUCCESS;
        }

        @Override
        @SuppressWarnings("deprecation")
        public void appendHoverText(ItemStack sponge, TooltipContext context, TooltipDisplay display, Consumer<Component> lines, TooltipFlag flag) {
            int holds = soaked(sponge);
            lines.accept((holds > 0 ? Component.translatable("item.clayfolk.potters_sponge.wet", holds) : Component.translatable("item.clayfolk.potters_sponge.dry")).withStyle(ChatFormatting.GRAY));
            lines.accept(Component.translatable("item.clayfolk.potters_sponge.does").withStyle(ChatFormatting.BLUE));
        }
    }

    /** Water falls before somebody's eyes, on everything about. Says how many living things it reached. */
    public static int squeeze(ServerLevel level, LivingEntity who) {
        Vec3 over = who.getEyePosition().add(who.getLookAngle().scale(REACH));
        int reached = 0;
        for (LivingEntity near : level.getEntitiesOfClass(LivingEntity.class, AABB.ofSize(over, WIDE * 2, WIDE * 2, WIDE * 2), e -> e.isAlive() && e != who && e.getBoundingBox().distanceToSqr(over) < WIDE * WIDE)) {
            near.clearFire();
            Crazing.douse(near);
            if (near instanceof Crazing.Doused d) d.doused(level);
            reached++;
        }
        who.clearFire();
        int far = (int) Math.ceil(WIDE);
        for (BlockPos at : BlockPos.betweenClosed(BlockPos.containing(over).offset(-far, -far, -far), BlockPos.containing(over).offset(far, far, far))) {
            if (at.distToCenterSqr(over) > WIDE * WIDE) continue;
            BlockState state = level.getBlockState(at);
            if (state.is(BlockTags.FIRE)) {
                level.destroyBlock(at, false, who);
            } else if (AbstractCandleBlock.isLit(state)) {
                AbstractCandleBlock.extinguish(null, state, level, at);
            } else if (CampfireBlock.isLitCampfire(state)) {
                level.levelEvent(null, 1009, at, 0);
                CampfireBlock.douse(who, level, at, state);
                level.setBlockAndUpdate(at, state.setValue(CampfireBlock.LIT, false));
            }
        }
        dev.clayfolk.under.boss.VentBlock.doused(level, over, WIDE);
        level.sendParticles(ParticleTypes.SPLASH, over.x, over.y, over.z, 60, WIDE * 0.4, 0.5, WIDE * 0.4, 0.2);
        level.sendParticles(ParticleTypes.FALLING_WATER, over.x, over.y + 0.3, over.z, 30, WIDE * 0.4, 0.3, WIDE * 0.4, 0);
        level.playSound(null, who.getX(), who.getY(), who.getZ(), SoundEvents.GENERIC_SPLASH, SoundSource.PLAYERS, 0.6f, 1.4f);
        return reached;
    }

    static void register() {
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(out -> out.accept(WIRE));
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(out -> out.accept(SPONGE));
    }
}

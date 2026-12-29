package dev.clayfolk.folk;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.city.Faction;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** A soldier in your hand: hold to aim, let go to throw. It also keeps watch behind you. */
public final class CompanionItem extends Item {
    private static final int LONGEST = 72_000, FULL_PULL = 20, BALL_HEALS = 5;

    public CompanionItem(Properties properties) {
        super(properties);
    }

    public static ItemStack stack(Rider rider) {
        ItemStack stack = new ItemStack(FolkContent.COMPANION);
        stack.set(FolkContent.RIDER, rider);
        return stack;
    }

    /**
     * Lets a clay person be baked in a kiln, one at a time and at the end of a full firing. Whoever is knocked out
     * stays out of it, and nobody goes through twice.
     */
    public static void kiln() {
        dev.clayfolk.under.Baking.guest(new dev.clayfolk.under.Baking.Guest() {
            @Override
            public boolean takes(ItemStack in) {
                return in.is(FolkContent.COMPANION) && rider(in).fires();
            }

            @Override
            public ItemStack bake(ItemStack in, ServerLevel level, net.minecraft.core.BlockPos kiln) {
                ItemStack out = in.copyWithCount(1);
                out.set(FolkContent.RIDER, rider(in).fired());
                return out;
            }
        });
    }

    /** The clays by the numbers {@link Rider} has for them, as they are spelt in ids. */
    public static final String[] CLAYS = {"clay", "umber", "grog", "ironclay", "kaolin", "first_clay"};

    public static Rider rider(ItemStack stack) {
        return stack.getOrDefault(FolkContent.RIDER, new Rider("Pip", -1, -1, Rider.MAX_HEALTH));
    }

    @Override
    public Component getName(ItemStack stack) {
        return Component.literal(rider(stack).name());
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> out, TooltipFlag flag) {
        Rider r = rider(stack);
        out.accept((r.city() < 0 && r.faction() >= 0 ? Component.translatable("tooltip.clayfolk.stained", Component.translatable("color.minecraft." + Faction.of(r.faction()).dye.getName()))
                : r.city() < 0 ? Component.translatable("tooltip.clayfolk.stray")
                : Component.translatable("tooltip.clayfolk.from", Faction.of(r.faction()).cityName(r.city()))).withStyle(ChatFormatting.GRAY));
        if (r.city() < 0 && r.faction() < 0) out.accept(Component.translatable("tooltip.clayfolk.plain").withStyle(ChatFormatting.DARK_GRAY));
        if (r.city() < 0) out.accept(Component.translatable("tooltip.clayfolk.free").withStyle(ChatFormatting.DARK_GRAY));
        if (r.champion()) out.accept(Component.translatable("tooltip.clayfolk.champion").withStyle(ChatFormatting.GOLD));
        if (r.clay() != Rider.CLAY) out.accept(Component.translatable("tooltip.clayfolk.of_" + CLAYS[r.clay()]).withStyle(ChatFormatting.GRAY));
        if (r.baked()) out.accept(Component.translatable("tooltip.clayfolk.baked").withStyle(ChatFormatting.RED));
        if (r.glazed() != null) out.accept(Component.translatable("tooltip.clayfolk.glazed." + r.glazed().key).withStyle(ChatFormatting.AQUA));
        if (r.dippedIn() != null) out.accept(Component.translatable("tooltip.clayfolk.dipped", Component.translatable("glaze.clayfolk." + r.dippedIn().key)).withStyle(ChatFormatting.DARK_AQUA));
        if (r.health() == 0) out.accept(Component.translatable("tooltip.clayfolk.hurt").withStyle(ChatFormatting.RED));
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return rider(stack).health() < rider(stack).most();
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        return Math.round(13f * rider(stack).health() / rider(stack).most());
    }

    @Override
    public int getBarColor(ItemStack stack) {
        return Mth.hsvToRgb(rider(stack).health() / (3f * rider(stack).most()), 1, 1);
    }

    @Override
    public ItemUseAnimation getUseAnimation(ItemStack stack) {
        return ItemUseAnimation.TRIDENT;
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity user) {
        return LONGEST;
    }

    @Override
    public void onCraftedBy(ItemStack stack, Player player) {
        super.onCraftedBy(stack, player);
        // The recipe says which clay it was. Who it is, is new each time.
        Rider plan = stack.get(FolkContent.RIDER);
        stack.set(FolkContent.RIDER, new Rider(Rider.nameFor(player.getRandom().nextInt(1000)), -1, -1, Rider.MAX_HEALTH).withClay(plan == null ? Rider.CLAY : plan.clay()));
    }

    /** Crouching sets one that belongs to no city down, to live its own life. */
    @Override
    public InteractionResult useOn(net.minecraft.world.item.context.UseOnContext context) {
        return setDown(context.getItemInHand(), context.getPlayer(), context.getLevel(), Vec3.atBottomCenterOf(context.getClickedPos().relative(context.getClickedFace())));
    }

    /** Those already set down walk about, and one may be standing right where the next should go. */
    @Override
    public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity to, InteractionHand hand) {
        return to instanceof SoldierMob m && m.role == SoldierMob.Role.STRAY ? setDown(stack, player, player.level(), m.position()) : InteractionResult.PASS;
    }

    private static InteractionResult setDown(ItemStack stack, Player player, Level in, Vec3 at) {
        Rider r = rider(stack);
        if (player == null || !player.isShiftKeyDown() || r.city() >= 0 || r.health() == 0) return InteractionResult.PASS;
        if (in instanceof ServerLevel level) {
            if (SoldierMob.free(level, at, r) == null) return InteractionResult.FAIL;
            stack.shrink(1);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        Rider r = rider(stack);
        ItemStack other = player.getItemInHand(hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
        if (r.baked() && r.health() < r.most() && other.is(Items.CLAY_BALL)) {
            // Wet clay does not stick to baked clay.
            if (player instanceof ServerPlayer p) p.sendOverlayMessage(Component.translatable("message.clayfolk.baked_no_clay", r.name()));
            return InteractionResult.FAIL;
        }
        if (r.health() < r.most() && other.is(Items.CLAY_BALL)) {
            if (level instanceof ServerLevel server) {
                stack.set(FolkContent.RIDER, r.withHealth(r.health() + BALL_HEALS));
                other.consume(1, player);
                server.playSound(null, player.blockPosition(), SoundEvents.SLIME_SQUISH_SMALL, SoundSource.PLAYERS, 0.8f, 1.3f);
            }
            return InteractionResult.SUCCESS;
        }
        if (r.health() == 0) {
            if (player instanceof ServerPlayer p) p.sendOverlayMessage(Component.translatable(r.baked() ? "message.clayfolk.knocked_out_baked" : "message.clayfolk.knocked_out", r.name()));
            return InteractionResult.FAIL;
        }
        player.startUsingItem(hand);
        return InteractionResult.CONSUME;
    }

    @Override
    public boolean releaseUsing(ItemStack stack, Level level, LivingEntity user, int left) {
        int held = getUseDuration(stack, user) - left;
        if (!(user instanceof Player player) || held < 4) return false;
        if (level instanceof ServerLevel server) {
            float power = Math.min(1, held / (float) FULL_PULL) * 1.3f + 0.2f;
            // Leaves the hand even in creative, since there is only one of them.
            ItemStack thrown = stack.split(1);
            ThrownRider shot = new ThrownRider(level, player, thrown);
            Projectile.spawnProjectile(shot, server, thrown, s -> s.shootFromRotation(player, player.getXRot(), player.getYRot(), 0, power, 0.5f));
            level.playSound(null, player.blockPosition(), Voices.GREET, SoundSource.PLAYERS, 1, 1);
        }
        return true;
    }

    /** Heals slowly, warns of danger behind, and points the way when you crouch. */
    @Override
    public void inventoryTick(ItemStack stack, ServerLevel level, Entity owner, EquipmentSlot slot) {
        if (!(owner instanceof ServerPlayer player)) return;
        long now = level.getGameTime();
        Rider r = rider(stack);
        Rider rested = r.rested(now, level.getOverworldClockTime());
        if (rested != r) stack.set(FolkContent.RIDER, rested);
        if (r.health() == 0 || now % 30 != 0 || slot != EquipmentSlot.MAINHAND && slot != EquipmentSlot.OFFHAND) return;
        for (Monster m : level.getEntitiesOfClass(Monster.class, player.getBoundingBox().inflate(12, 6, 12), Monster::isAlive)) {
            var to = m.position().subtract(player.position());
            if (to.normalize().dot(player.getLookAngle()) > 0.2) continue;
            player.sendOverlayMessage(Component.translatable("message.clayfolk.behind", r.name(), m.getDisplayName()).withStyle(ChatFormatting.RED));
            level.playSound(null, player.blockPosition(), Voices.AFRAID, SoundSource.PLAYERS, 1, 1);
            return;
        }
        if (!player.isShiftKeyDown()) return;
        BlockPos clay = Clayfolk.cities().nearestClay(player.getX(), player.getZ());
        // One who came up from below shows the way back there too, by turns.
        if (r.seep() != null && (clay == null || now / 30 % 2 == 0)) {
            player.sendOverlayMessage(Component.translatable("message.clayfolk.came_up", r.name(), arrow(player, r.seep()),
                    (int) Math.hypot(r.seep().getX() - player.getX(), r.seep().getZ() - player.getZ())));
        } else if (clay != null) {
            player.sendOverlayMessage(Component.translatable("message.clayfolk.clay", r.name(), arrow(player, clay),
                    (int) Math.hypot(clay.getX() - player.getX(), clay.getZ() - player.getZ())));
        }
    }

    /** An arrow relative to where the player is facing. */
    static String arrow(Player player, BlockPos to) {
        double yaw = Math.toDegrees(Math.atan2(-(to.getX() + 0.5 - player.getX()), to.getZ() + 0.5 - player.getZ()));
        int i = Math.floorMod(Math.round((float) (yaw - player.getYRot()) / 45), 8);
        return new String[] {"↑", "↗", "→", "↘", "↓", "↙", "←", "↖"}[i];
    }
}

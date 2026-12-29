package dev.clayfolk.folk;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Room for five companions. They jump out together when it is thrown or their giant is hurt, and climb back in. */
public final class PouchItem extends Item {
    public static final int ROOM = 5;
    /** With less health than this they do not jump out by themselves. */
    static final int FIT = 4;
    private static final int LONGEST = 72_000, FULL_PULL = 20, BALL_HEALS = 5, BAR = 0xC98F5A;
    /** Between one and the next in the air, in degrees. */
    private static final float SPREAD = 7;

    public PouchItem(Properties properties) {
        super(properties);
    }

    public static List<Rider> riders(ItemStack stack) {
        return stack.getOrDefault(FolkContent.POUCH_DATA, List.of());
    }

    static void fill(ItemStack stack, List<Rider> riders) {
        stack.set(FolkContent.POUCH_DATA, List.copyOf(riders));
        if (riders.isEmpty()) stack.remove(DataComponents.CUSTOM_MODEL_DATA);
        else stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(List.of(), List.of(), List.of("full"), List.of()));
    }

    /** False if there is no room. */
    static boolean add(ItemStack pouch, Rider r) {
        List<Rider> all = new ArrayList<>(riders(pouch));
        if (all.size() >= ROOM) return false;
        all.add(r);
        fill(pouch, all);
        return true;
    }

    /** The one who got in last, as an item, or nothing. */
    static ItemStack last(ItemStack pouch) {
        List<Rider> all = new ArrayList<>(riders(pouch));
        if (all.isEmpty()) return ItemStack.EMPTY;
        ItemStack out = CompanionItem.stack(all.removeLast());
        fill(pouch, all);
        return out;
    }

    /** Takes out everyone this is true for. */
    private static List<Rider> leave(ItemStack pouch, Predicate<Rider> who) {
        List<Rider> stay = new ArrayList<>(), go = new ArrayList<>();
        for (Rider r : riders(pouch)) (who.test(r) ? go : stay).add(r);
        if (!go.isEmpty()) fill(pouch, stay);
        return go;
    }

    /** Someone who came out of a pouch is back. False if the player has none with room. */
    static boolean back(Player player, Rider r) {
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack s = player.getInventory().getItem(i);
            if (s.is(FolkContent.POUCH) && add(s, r)) return true;
        }
        return false;
    }

    /** Something has hurt their giant. Nobody fights their own people. */
    public static void defend(ServerPlayer player, LivingEntity foe) {
        if (foe == player || !player.isAlive() || !foe.isAlive() || foe instanceof SoldierMob m && player.getUUID().equals(m.owner)) return;
        ServerLevel level = player.level();
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack s = player.getInventory().getItem(i);
            if (!s.is(FolkContent.POUCH)) continue;
            List<Rider> out = leave(s, r -> r.health() >= FIT && !kin(r, foe));
            if (out.isEmpty()) continue;
            for (int n = 0; n < out.size(); n++) {
                double a = Math.PI * 2 * n / out.size();
                Vec3 way = new Vec3(Math.cos(a), 0, Math.sin(a));
                SoldierMob m = SoldierMob.companion(level, player.position().add(way.scale(0.7)), out.get(n), player.getUUID());
                m.pouched = true;
                m.setDeltaMovement(way.scale(0.15).add(0, 0.3, 0));
                m.fight(foe);
            }
            level.playSound(null, player.blockPosition(), Voices.GREET, SoundSource.PLAYERS, 1, 0.9f);
            if (out.size() == ROOM) Found.mark(player, "pouch");
        }
    }

    private static boolean kin(Rider r, LivingEntity foe) {
        return foe instanceof SoldierMob m && r.faction() >= 0 && m.getFaction() == r.faction() || foe instanceof GolemMob g && r.city() >= 0 && g.city == r.city();
    }

    // ---- In the hand ----

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack pouch = player.getItemInHand(hand);
        ItemStack other = player.getItemInHand(hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
        List<Rider> all = riders(pouch);
        if (other.is(FolkContent.COMPANION) && all.size() < ROOM) {
            if (!level.isClientSide()) {
                add(pouch, CompanionItem.rider(other));
                other.shrink(1);
                level.playSound(null, player.blockPosition(), SoundEvents.BUNDLE_INSERT, SoundSource.PLAYERS, 0.8f, 1.2f);
            }
            return InteractionResult.SUCCESS;
        }
        // A ball of clay is no use to the baked.
        Rider worst = all.stream().filter(r -> !r.baked()).min(java.util.Comparator.comparingInt(r -> r.health() - r.most())).orElse(null);
        if (other.is(Items.CLAY_BALL) && worst != null && worst.health() < worst.most()) {
            if (!level.isClientSide()) {
                List<Rider> next = new ArrayList<>(all);
                next.set(all.indexOf(worst), worst.withHealth(worst.health() + BALL_HEALS));
                fill(pouch, next);
                other.consume(1, player);
                level.playSound(null, player.blockPosition(), SoundEvents.SLIME_SQUISH_SMALL, SoundSource.PLAYERS, 0.8f, 1.3f);
            }
            return InteractionResult.SUCCESS;
        }
        if (player.isShiftKeyDown() && !all.isEmpty()) {
            if (!level.isClientSide()) {
                player.getInventory().placeItemBackInInventory(last(pouch), net.minecraft.util.Prediction.SERVER_ONLY);
                level.playSound(null, player.blockPosition(), SoundEvents.BUNDLE_REMOVE_ONE, SoundSource.PLAYERS, 0.8f, 1.2f);
            }
            return InteractionResult.SUCCESS;
        }
        if (all.stream().allMatch(r -> r.health() == 0)) {
            if (player instanceof ServerPlayer p) p.sendOverlayMessage(Component.translatable(all.isEmpty() ? "message.clayfolk.pouch.empty" : "message.clayfolk.pouch.hurt"));
            return InteractionResult.FAIL;
        }
        player.startUsingItem(hand);
        return InteractionResult.CONSUME;
    }

    @Override
    public ItemUseAnimation getUseAnimation(ItemStack stack) {
        return ItemUseAnimation.TRIDENT;
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity user) {
        return LONGEST;
    }

    /** Everyone flies, and the pouch stays in the hand. */
    @Override
    public boolean releaseUsing(ItemStack stack, Level level, LivingEntity user, int left) {
        int held = getUseDuration(stack, user) - left;
        if (!(user instanceof Player player) || held < 4) return false;
        if (level instanceof ServerLevel server) {
            float power = Math.min(1, held / (float) FULL_PULL) * 1.3f + 0.2f;
            List<Rider> out = leave(stack, r -> r.health() > 0);
            for (int i = 0; i < out.size(); i++) {
                ItemStack one = CompanionItem.stack(out.get(i));
                ThrownRider shot = new ThrownRider(level, player, one);
                shot.pouched = true;
                float turn = (i - (out.size() - 1) / 2f) * SPREAD;
                Projectile.spawnProjectile(shot, server, one, s -> s.shootFromRotation(player, player.getXRot(), player.getYRot() + turn, 0, power, 0.5f));
            }
            level.playSound(null, player.blockPosition(), Voices.GREET, SoundSource.PLAYERS, 1, 0.9f);
            if (out.size() == ROOM && player instanceof ServerPlayer p) Found.mark(p, "pouch");
        }
        return true;
    }

    /** They get better in there as they do anywhere else. */
    @Override
    public void inventoryTick(ItemStack stack, ServerLevel level, Entity owner, EquipmentSlot slot) {
        boolean dawn = level.getOverworldClockTime() % 24_000 < 100;
        if (level.getGameTime() % 1200 != 0 && !dawn || riders(stack).stream().allMatch(r -> r.health() == r.most())) return;
        boolean soft = level.getGameTime() % 1200 == 0;
        fill(stack, riders(stack).stream().map(r -> r.baked() ? dawn ? r.whole() : r : soft ? r.withHealth(r.health() + 1) : r).toList());
    }

    // ---- In a chest or the inventory, much like a bundle ----

    @Override
    public boolean overrideOtherStackedOnMe(ItemStack pouch, ItemStack other, Slot slot, ClickAction click, Player player, SlotAccess held) {
        if (click != ClickAction.SECONDARY || !slot.allowModification(player)) return false;
        if (other.isEmpty()) {
            ItemStack out = last(pouch);
            if (out.isEmpty()) return false;
            held.set(out);
            player.playSound(SoundEvents.BUNDLE_REMOVE_ONE, 0.8f, 1.2f);
            return true;
        }
        if (!other.is(FolkContent.COMPANION)) return false;
        if (add(pouch, CompanionItem.rider(other))) {
            other.shrink(1);
            player.playSound(SoundEvents.BUNDLE_INSERT, 0.8f, 1.2f);
        }
        return true;
    }

    @Override
    public boolean overrideStackedOnOther(ItemStack pouch, Slot slot, ClickAction click, Player player) {
        if (click != ClickAction.SECONDARY || !slot.allowModification(player)) return false;
        ItemStack there = slot.getItem();
        if (there.is(FolkContent.COMPANION) && riders(pouch).size() < ROOM) {
            add(pouch, CompanionItem.rider(slot.safeTake(1, 1, player)));
            player.playSound(SoundEvents.BUNDLE_INSERT, 0.8f, 1.2f);
            return true;
        }
        List<Rider> all = riders(pouch);
        if (!there.isEmpty() || all.isEmpty() || !slot.mayPlace(CompanionItem.stack(all.getLast()))) return false;
        slot.safeInsert(last(pouch));
        player.playSound(SoundEvents.BUNDLE_REMOVE_ONE, 0.8f, 1.2f);
        return true;
    }

    /** Fire takes the pouch, and not those in it. */
    @Override
    public void onDestroyed(ItemEntity e) {
        List<Rider> all = riders(e.getItem());
        fill(e.getItem(), List.of());
        ItemUtils.onContainerDestroyed(e, all.stream().map(CompanionItem::stack));
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> out, TooltipFlag flag) {
        for (Rider r : riders(stack)) {
            out.accept(r.health() == 0 ? Component.translatable("tooltip.clayfolk.pouch.hurt", r.name()).withStyle(ChatFormatting.RED) : Component.literal(r.name()).withStyle(ChatFormatting.GRAY));
        }
        out.accept(Component.translatable("tooltip.clayfolk.pouch", riders(stack).size(), ROOM).withStyle(ChatFormatting.DARK_GRAY));
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return !riders(stack).isEmpty();
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        return Math.round(13f * riders(stack).size() / ROOM);
    }

    @Override
    public int getBarColor(ItemStack stack) {
        return BAR;
    }
}

package dev.clayfolk.towns;

import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.OpenDoorGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

/**
 * Someone who lives in a town below. Down there they are as tall as a player. They are shown while somebody is near
 * and are not saved: how many there are is the simulation's business, and these are the ones you happen to see.
 *
 * <p>By day they walk between the fire and the doors of the town. At night they go home.
 */
public final class Dweller extends PathfinderMob {
    private static final EntityDataAccessor<Integer> FACTION = SynchedEntityData.defineId(Dweller.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> LOOK = SynchedEntityData.defineId(Dweller.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<ItemStack> BUBBLE = SynchedEntityData.defineId(Dweller.class, EntityDataSerializers.ITEM_STACK);
    private static final int BUBBLE_TICKS = 80;

    private Town town;
    /** Beside their bed, or null for someone who sleeps by the fire. */
    private BlockPos home;
    private int bubbleLeft;
    /** The stall, potter's or inn they keep, or null. */
    private Town.Lot lot;
    /** How often they have been asked for news. */
    private int asked;

    public Dweller(EntityType<? extends Dweller> type, Level level) {
        super(type, level);
        getNavigation().setCanOpenDoors(true);
    }

    public static AttributeSupplier.Builder attributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 20).add(Attributes.MOVEMENT_SPEED, 0.23).add(Attributes.FOLLOW_RANGE, 48).add(Attributes.STEP_HEIGHT, 1.1);
    }

    /** Puts one person of this town into the world, at home if they have one. */
    static Dweller make(ServerLevel level, Town town, int faction, int number, Town.Lot lot) {
        Dweller d = TownContent.DWELLER.create(level, EntitySpawnReason.EVENT);
        if (d == null) return null;
        d.town = town;
        d.home = lot == null ? null : lot.bedside();
        BlockPos at = d.home != null ? d.home : town.hearth.offset(2 + number % 3, 1, 3);
        d.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.getRandom().nextFloat() * 360, 0);
        d.entityData.set(FACTION, faction);
        d.entityData.set(LOOK, town.city * 131 + number);
        d.setPersistenceRequired();
        return level.addFreshEntity(d) ? d : null;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder data) {
        super.defineSynchedData(data);
        data.define(FACTION, -1);
        data.define(LOOK, 0);
        data.define(BUBBLE, ItemStack.EMPTY);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new OpenDoorGoal(this, true));
        goalSelector.addGoal(2, new Day(this));
        goalSelector.addGoal(3, new LookAtPlayerGoal(this, Player.class, 6));
        goalSelector.addGoal(4, new RandomLookAroundGoal(this));
    }

    public int getFaction() {
        return entityData.get(FACTION);
    }

    /** Which of their faction's faces they have. */
    public int getLook() {
        return entityData.get(LOOK);
    }

    /** A picture held up over the head. The Soft speak in these, as their kin do above. */
    public ItemStack getBubble() {
        return entityData.get(BUBBLE);
    }

    public Town town() {
        return town;
    }

    public BlockPos home() {
        return home;
    }

    public Town.Lot lot() {
        return lot;
    }

    /** From now on they keep this place, and stand in it by day. */
    void keep(Town.Lot lot) {
        this.lot = lot;
    }

    /** Counts up each time, so that they have something else to tell. */
    int asked() {
        return asked++;
    }

    /** Holds a picture up for a while. */
    void show(ItemStack what, int ticks) {
        if (!ItemStack.matches(entityData.get(BUBBLE), what)) entityData.set(BUBBLE, what);
        bubbleLeft = Math.max(bubbleLeft, ticks);
    }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        if (bubbleLeft > 0 && --bubbleLeft == 0) entityData.set(BUBBLE, ItemStack.EMPTY);
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (level().isClientSide() || hand != InteractionHand.MAIN_HAND) return InteractionResult.SUCCESS;
        getNavigation().stop();
        getLookControl().setLookAt(player, 30, 30);
        // Most say whose they are. Who keeps a stall says what they want, the potter works, and at the inn there is news.
        entityData.set(BUBBLE, dev.clayfolk.Clayfolk.towns().talk(this, (net.minecraft.server.level.ServerPlayer) player));
        bubbleLeft = BUBBLE_TICKS;
        playSound(SoundEvents.DECORATED_POT_INSERT, 0.8f, 0.8f + random.nextFloat() * 0.4f);
        return InteractionResult.SUCCESS;
    }

    /** Nobody can hurt them yet: what a town thinks of someone who does is not built. */
    @Override
    public boolean isInvulnerableTo(ServerLevel level, DamageSource source) {
        return !source.is(DamageTypes.GENERIC_KILL) && !source.is(DamageTypes.FELL_OUT_OF_WORLD);
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    public boolean isPushable() {
        return true;
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return null;
    }

    /** What they do with their day. */
    private static final class Day extends Goal {
        private final Dweller who;
        private int wait;
        private BlockPos to;

        Day(Dweller who) {
            this.who = who;
            setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            if (who.town == null || --wait > 0) return false;
            Town t = who.town;
            boolean night = who.level().isDarkOutside();
            if (night) {
                to = who.home != null ? who.home : t.hearth.offset(2, 1, 2);
                wait = 100;
                return !to.closerToCenterThan(who.position(), 2.5);
            }
            BlockPos post = who.lot == null ? null : who.lot.post();
            if (post != null) {
                to = post;
                wait = 40;
                return !to.closerToCenterThan(who.position(), 1.2);
            }
            wait = 100 + who.random.nextInt(260);
            // To the fire, to somebody's door, or just about.
            int choice = who.random.nextInt(10);
            if (choice < 3 || t.lots.size() < 2) {
                double a = who.random.nextDouble() * Math.PI * 2, r = 3 + who.random.nextInt(Town.SQUARE - 3);
                to = BlockPos.containing(t.hearth.getX() + 0.5 + Math.cos(a) * r, t.hearth.getY() + 1, t.hearth.getZ() + 0.5 + Math.sin(a) * r);
            } else {
                Town.Lot l = t.lots.get(1 + who.random.nextInt(t.lots.size() - 1));
                if (!l.finished()) return false;
                to = l.doorstep();
            }
            return true;
        }

        @Override
        public void start() {
            who.getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, who.level().isDarkOutside() ? 1.1 : 0.8 + who.random.nextDouble() * 0.3);
        }

        @Override
        public boolean canContinueToUse() {
            return !who.getNavigation().isDone();
        }
    }
}

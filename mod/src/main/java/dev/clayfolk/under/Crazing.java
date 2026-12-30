package dev.clayfolk.under;

import static dev.clayfolk.mini.MiniContent.id;

import dev.clayfolk.folk.SoldierMob;
import dev.clayfolk.towns.Dweller;
import dev.clayfolk.under.beast.Beast;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;

/**
 * The one rule for fighting the baked: heat them, then hit them with cold water, and they crack.
 *
 * <p>Anything baked can use it. Its mob calls {@link #tick} from its tick on the server, and passes what would hurt it
 * through {@link #harm}. Nothing else is needed, and nothing is saved.
 *
 * <p>The numbers. Fire, lava, or a hot block within a block of it make it hot at once: what {@link Heat} calls hot,
 * so fire, magma, a lit kiln or campfire. It stays hot for {@link #HOT} ticks after, fifteen seconds. Fire and lava
 * do it no harm: it has been through worse. Water on a hot one crazes it for {@link #CRAZED} ticks, ten seconds, and
 * takes the heat out of it: standing in water, a bucket poured where it stands, rain, or a splash or lingering bottle
 * of water that breaks within four blocks. While it is crazed, every blow does {@link #HARM} times the harm. Water on
 * a cold one does nothing. When the cracks have closed it has to be heated again.
 *
 * <p>A soft clay person or animal is never hot and never crazed, whoever calls this for them. Nor is anything that
 * is {@link Spared}: the Empress of Kaolin, whom the King never baked.
 */
public final class Crazing {
    /** Ticks it stays hot after the last touch of fire. */
    public static final int HOT = 300;
    /** Ticks it stays crazed. */
    public static final int CRAZED = 200;
    /** A blow does this many times the harm to one that is crazed. */
    public static final float HARM = 3;
    /** Ticks between two looks at the blocks around it and at the rain. Fire, lava and water it stands in are seen every tick. */
    private static final int LOOK = 10;
    /** A bottle of water reaches this far, as it does in the game. */
    private static final double SPLASH = 4;

    /** Something that water from a bottle does more to than put it out: a heap of shards, a kiln on legs. */
    public interface Doused {
        void doused(ServerLevel level);
    }

    /** Something fired that the King never baked: it is never hot and never crazed, as if it were soft. */
    public interface Spared {}

    /** How long it is still hot and still crazed. Only the server knows, and it is not saved. */
    private static final class State {
        int hot, crazed;
    }

    private static final AttachmentType<State> STATE = AttachmentRegistry.create(id("crazing"));
    /** What everyone who sees it is told: 1 for hot, 2 for crazed, 3 for one the fire has gone out of, and nothing for none of these. */
    private static final AttachmentType<Byte> SEEN = AttachmentRegistry.create(id("crazed"), b -> b.syncWith(ByteBufCodecs.BYTE, AttachmentSyncPredicate.all()));
    private static final byte IS_HOT = 1, IS_CRAZED = 2, IS_COLD = 3;

    private Crazing() {}

    /** Makes the game know of this on both sides before anything is sent. */
    static void register() {}

    /** Whether this one is unbaked clay, which heat and water do other things to. */
    public static boolean soft(LivingEntity mob) {
        if (mob instanceof SoldierMob s) return !s.baked();
        return mob instanceof Dweller || mob instanceof Beast b && !b.baked();
    }

    /** Whether heat and water leave this one as it is. */
    private static boolean spared(LivingEntity mob) {
        return mob instanceof Spared || soft(mob);
    }

    /** Whether cracks of light show on it now. True on the server and for everyone who sees it. */
    public static boolean crazed(LivingEntity mob) {
        Byte seen = mob.getAttached(SEEN);
        return seen != null && seen == IS_CRAZED;
    }

    /** Whether it is hot enough for water to craze it. True on the server and for everyone who sees it. */
    public static boolean hot(LivingEntity mob) {
        Byte seen = mob.getAttached(SEEN);
        return seen != null && seen == IS_HOT;
    }

    /**
     * Whether the fire has gone out of it for good, where the King's fire is out. Such a one is never hot and never
     * crazed. True on the server and for everyone who sees it.
     */
    public static boolean cold(LivingEntity mob) {
        Byte seen = mob.getAttached(SEEN);
        return seen != null && seen == IS_COLD;
    }

    /** Says that the fire has gone out of it, or that it is back. Whoever knows where the King's fire is out says so. */
    public static void cold(LivingEntity mob, boolean cold) {
        if (mob.level().isClientSide() || cold(mob) == cold) return;
        State s = mob.getAttached(STATE);
        if (s != null) s.hot = s.crazed = 0;
        if (cold) mob.setAttached(SEEN, IS_COLD);
        else mob.removeAttached(SEEN);
    }

    /** To be called every tick on the server by a baked mob. Keeps how hot it is, and crazes it when water reaches it. */
    public static void tick(LivingEntity mob) {
        if (!(mob.level() instanceof ServerLevel level) || spared(mob) || !mob.isAlive() || cold(mob)) return;
        State s = mob.getAttachedOrCreate(STATE, State::new);
        if (s.crazed > 0) {
            if (--s.crazed == 0) show(mob, s);
            return;
        }
        boolean look = (mob.tickCount + mob.getId()) % LOOK == 0;
        if (mob.isOnFire() || mob.isInLava() || look && byHeat(level, mob)) {
            boolean was = s.hot > 0;
            s.hot = HOT;
            if (!was) show(mob, s);
        } else if (s.hot > 0 && --s.hot == 0) {
            show(mob, s);
        }
        if (s.hot > 0 && (mob.isInWater() || look && mob.isInWaterOrRain())) douse(mob);
    }

    /** Makes it hot now, as fire would. */
    public static void heat(LivingEntity mob) {
        if (mob.level().isClientSide() || spared(mob) || cold(mob)) return;
        State s = mob.getAttachedOrCreate(STATE, State::new);
        if (s.crazed > 0) return;
        boolean was = s.hot > 0;
        s.hot = HOT;
        if (!was) show(mob, s);
    }

    /** Water has reached it. A hot one is crazed, and this says so. A cold one, a soft one and one that is crazed already are left as they are. */
    public static boolean douse(LivingEntity mob) {
        if (!(mob.level() instanceof ServerLevel level) || spared(mob) || cold(mob)) return false;
        State s = mob.getAttached(STATE);
        if (s == null || s.hot <= 0 || s.crazed > 0) return false;
        s.hot = 0;
        s.crazed = CRAZED;
        mob.clearFire();
        show(mob, s);
        level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.HOSTILE, 1, 0.7f);
        level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.TURTLE_EGG_CRACK, SoundSource.HOSTILE, 1.2f, 0.6f);
        level.sendParticles(ParticleTypes.CLOUD, mob.getX(), mob.getY(0.6), mob.getZ(), 14, mob.getBbWidth() * 0.4, mob.getBbHeight() * 0.3, mob.getBbWidth() * 0.4, 0.04);
        return true;
    }

    /**
     * What a blow does to a baked mob, to be asked from its {@code hurtServer}. Fire and lava do nothing but heat it,
     * and a blow to a crazed one does more. If this gives back nothing, the mob was not hurt.
     */
    public static float harm(LivingEntity mob, DamageSource source, float damage) {
        if (mob.level().isClientSide() || spared(mob)) return damage;
        if (source.is(DamageTypeTags.IS_FIRE)) {
            heat(mob);
            return 0;
        }
        return crazed(mob) ? damage * HARM : damage;
    }

    /** A bottle of water has broken here. Called by the game's own bottle, through a mixin. */
    public static void splashed(ServerLevel level, Entity bottle) {
        AABB box = bottle.getBoundingBox().inflate(SPLASH, SPLASH / 2, SPLASH);
        for (LivingEntity near : level.getEntitiesOfClass(LivingEntity.class, box, e -> e.isAlive() && bottle.distanceToSqr(e) < SPLASH * SPLASH)) {
            douse(near);
            if (near instanceof Doused d) d.doused(level);
        }
        dev.clayfolk.under.boss.VentBlock.doused(level, bottle.position(), SPLASH);
    }

    private static void show(LivingEntity mob, State s) {
        byte now = s.crazed > 0 ? IS_CRAZED : s.hot > 0 ? IS_HOT : 0;
        Byte seen = mob.getAttached(SEEN);
        if ((seen == null ? 0 : seen) == now) return;
        if (now == 0) mob.removeAttached(SEEN);
        else mob.setAttached(SEEN, now);
    }

    /** Whether something hot is within a block of it, or under its feet. */
    private static boolean byHeat(ServerLevel level, LivingEntity mob) {
        AABB box = mob.getBoundingBox();
        BlockPos from = BlockPos.containing(box.minX - 1, box.minY - 0.5, box.minZ - 1), to = BlockPos.containing(box.maxX + 1, box.maxY, box.maxZ + 1);
        if (!level.hasChunksAt(from, to)) return false;
        for (BlockPos at : BlockPos.betweenClosed(from, to)) if (Heat.is(level.getBlockState(at))) return true;
        return false;
    }
}

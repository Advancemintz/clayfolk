package dev.clayfolk.folk;

import dev.clayfolk.mini.MiniContent;
import java.util.Locale;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/** What beats in a golem's chest and what that does, and what water does to clay without it. */
public enum Heart {
    /** In the core's order. A blaze rod sets those it hits alight, and bakes the clay hard. */
    FIRE(Items.BLAZE_ROD, 0xFFB43C, ParticleTypes.SMALL_FLAME, true),
    /** An echo shard lets it shout at those who keep away. */
    ECHO(Items.ECHO_SHARD, 0x29DFEB, ParticleTypes.SCULK_SOUL, false),
    /** A heart of the sea keeps water out. */
    SEA(Items.HEART_OF_THE_SEA, 0x4C8DFF, ParticleTypes.NAUTILUS, true);

    private static final Identifier WET = MiniContent.id("wet");
    /** How much slower and weaker wet clay is, and how much harder it is hit. */
    private static final double SOFT = 0.35;
    private static final float WASHED = 1.5f;
    private static final int BURN = 4;
    /** Ticks between shouts, how long it draws breath, how far it carries and how much it hurts. */
    private static final int SHOUT = 160, BREATH = 34;
    private static final double NEAR = 4, FAR = 14;
    private static final float LOUD = 6;

    public final Item item;
    /** Of the glow in its chest. */
    public final int color;
    private final SimpleParticleType spark;
    /** Water does its clay no harm. */
    public final boolean dry;

    Heart(Item item, int color, SimpleParticleType spark, boolean dry) {
        this.item = item;
        this.color = color;
        this.spark = spark;
        this.dry = dry;
    }

    /** Null if it is not one. */
    public static Heart of(ItemStack stack) {
        for (Heart h : values()) if (stack.is(h.item)) return h;
        return null;
    }

    /** By the core's name for it, or null. */
    public static Heart of(String id) {
        return id.isEmpty() ? null : valueOf(id.toUpperCase(Locale.ROOT));
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Clay that was never fired goes soft in rain and water. An avatar has been worked on for too long for that. */
    static boolean soft(GolemMob m) {
        return m.kind() != GolemMob.Kind.AVATAR && (m.heart() == null || !m.heart().dry) && m.isInWaterOrRain();
    }

    /** What a blow does to it. */
    static float felt(GolemMob m, float damage) {
        return soft(m) ? damage * WASHED : damage;
    }

    /** Twice a second. */
    static void beat(GolemMob m, ServerLevel level) {
        boolean soft = soft(m);
        weigh(m, Attributes.MOVEMENT_SPEED, soft);
        weigh(m, Attributes.ATTACK_DAMAGE, soft);
        if (soft) level.sendParticles(ParticleTypes.FALLING_WATER, m.getX(), m.getY(0.6), m.getZ(), 6, m.getBbWidth() / 2, m.getBbHeight() / 4, m.getBbWidth() / 2, 0);
        if (m.heart() != null && m.tickCount % 20 == 0) {
            Vec3 chest = m.position().add(0, m.getBbHeight() * 0.65, 0).add(Vec3.directionFromRotation(0, m.yBodyRot).scale(m.getBbWidth() * 0.5));
            level.sendParticles(m.heart().spark, chest.x, chest.y, chest.z, 1, 0.12, 0.12, 0.12, 0.01);
        }
    }

    private static void weigh(GolemMob m, Holder<Attribute> what, boolean soft) {
        var a = m.getAttribute(what);
        if (a.hasModifier(WET) == soft) return;
        if (soft) a.addTransientModifier(new AttributeModifier(WET, -SOFT, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        else a.removeModifier(WET);
    }

    /** After a blow of its own. */
    static void struck(GolemMob m, LivingEntity foe) {
        if (m.heart() == FIRE && !m.isInWater()) foe.igniteForSeconds(BURN);
    }

    /** Every tick of a fight. It can be heard drawing breath, and whoever gets behind something by then is safe. */
    static void shout(GolemMob m, ServerLevel level, LivingEntity foe) {
        if (m.heart() != ECHO) return;
        double far = m.distanceTo(foe);
        if (m.breath == 0) {
            if (m.tickCount < m.nextShout || far < NEAR || far > FAR || !m.hasLineOfSight(foe)) return;
            m.breath = BREATH;
            level.playSound(null, m.blockPosition(), SoundEvents.WARDEN_SONIC_CHARGE, SoundSource.HOSTILE, 2, 1.2f);
            return;
        }
        if (--m.breath > 0) return;
        m.nextShout = m.tickCount + SHOUT;
        if (far > FAR + 2 || !m.hasLineOfSight(foe)) return;
        Vec3 from = m.position().add(0, m.getBbHeight() * 0.65, 0), way = foe.getEyePosition().subtract(from);
        for (int i = 1; i < way.length(); i++) {
            Vec3 at = from.add(way.normalize().scale(i));
            level.sendParticles(ParticleTypes.SONIC_BOOM, at.x, at.y, at.z, 1, 0, 0, 0, 0);
        }
        level.playSound(null, m.blockPosition(), SoundEvents.WARDEN_SONIC_BOOM, SoundSource.HOSTILE, 2, 1.2f);
        if (foe.hurtServer(level, level.damageSources().sonicBoom(m), LOUD)) foe.push(way.normalize().scale(0.8).add(0, 0.2, 0));
    }
}

package dev.clayfolk.folk;

import dev.clayfolk.city.Ground;
import dev.clayfolk.mini.MiniContent;
import java.util.List;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Makes a player as small as the clay people for a while. The effect only keeps the time. What changes the player are
 * modifiers of our own, which are never saved, so nobody stays small by accident and other mods' changes are left alone.
 */
public final class Shrinking {
    /** As tall as a soldier. */
    public static final double SIZE = 0.27;
    public static final int TIME = 6000;
    /** Anyone below this is no giant to the clay people, whatever made them small. */
    private static final double SMALL = 0.6;
    /** How far to look for a place to be big in. */
    private static final int ROOM = 6;

    private record Change(Holder<Attribute> what, double factor) {}

    /** The jump stays as it is, or a single block would be a wall. */
    private static final List<Change> CHANGES = List.of(new Change(Attributes.SCALE, SIZE), new Change(Attributes.STEP_HEIGHT, 0.5), new Change(Attributes.MOVEMENT_SPEED, 0.65),
            new Change(Attributes.BLOCK_INTERACTION_RANGE, 0.4), new Change(Attributes.ENTITY_INTERACTION_RANGE, 0.5), new Change(Attributes.ATTACK_DAMAGE, 0.5), new Change(Attributes.FALL_DAMAGE_MULTIPLIER, 0.3));
    private static final Identifier ID = MiniContent.id("shrunk");

    private static final class Shrunk extends MobEffect {
        Shrunk() {
            super(MobEffectCategory.NEUTRAL, 0x9AA1B0);
        }
    }

    public static final Holder<MobEffect> EFFECT = Registry.registerForHolder(BuiltInRegistries.MOB_EFFECT, ID, new Shrunk());

    private Shrinking() {}

    public static void register() {
        // Nobody arrives anywhere small, and nobody is saved inside a hut.
        ServerPlayerEvents.JOIN.register(Shrinking::restore);
        ServerPlayerEvents.LEAVE.register(Shrinking::restore);
        ServerPlayerEvents.AFTER_RESPAWN.register((old, p, alive) -> restore(p));
        ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((p, from, to) -> p.removeEffect(EFFECT));
    }

    /** Whether the clay people would call this one their size. */
    public static boolean small(Entity e) {
        return e instanceof net.minecraft.world.entity.player.Player p && p.getScale() < SMALL;
    }

    /** How many ticks of being small are left, or 0. */
    public static int left(ServerPlayer p) {
        var e = p.getEffect(EFFECT);
        return e == null ? 0 : Math.max(0, e.getDuration());
    }

    /** Their own size at once, where everybody is that size. */
    public static void big(ServerPlayer p) {
        p.removeEffect(EFFECT);
        let(p);
    }

    /** Small at once and for this long, as the potion would. */
    public static void small(ServerPlayer p, int ticks) {
        p.addEffect(new net.minecraft.world.effect.MobEffectInstance(EFFECT, ticks, 0, false, false, true));
        if (!shrunk(p)) shrink(p);
    }

    /** Moves them to the nearest place where they fit, if they do not fit where they are. */
    public static void settle(ServerPlayer p) {
        Vec3 at = p.level() instanceof ServerLevel level ? room(p, level) : null;
        if (at != null) move(p, at);
    }

    private static boolean shrunk(ServerPlayer p) {
        AttributeInstance a = p.getAttribute(Attributes.SCALE);
        return a != null && a.hasModifier(ID);
    }

    public static void tick(MinecraftServer server) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            boolean want = p.hasEffect(EFFECT), is = shrunk(p);
            if (want == is || !p.isAlive()) continue;
            if (want) shrink(p);
            else if (p.isSpectator() || !(p.level() instanceof ServerLevel level)) let(p);
            else if (level.getGameTime() % 10 == 0) grow(p, level);
        }
    }

    private static void shrink(ServerPlayer p) {
        for (Change c : CHANGES) {
            AttributeInstance a = p.getAttribute(c.what);
            if (a != null) a.addOrUpdateTransientModifier(new AttributeModifier(ID, c.factor - 1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
        p.refreshDimensions();
        puff(p, 1.6f);
    }

    /** Waits, small as they are, until there is room. */
    private static void grow(ServerPlayer p, ServerLevel level) {
        Vec3 at = room(p, level);
        if (at == null) {
            if (level.getGameTime() % 100 == 0) p.sendOverlayMessage(Component.translatable("message.clayfolk.small.tight"));
            return;
        }
        move(p, at);
        let(p);
        puff(p, 0.7f);
    }

    /** At once, wherever they are. */
    private static void restore(ServerPlayer p) {
        boolean had = p.removeEffect(EFFECT), was = shrunk(p);
        if (!had && !was || p.isSpectator() || !p.isAlive() || !(p.level() instanceof ServerLevel level)) {
            let(p);
            return;
        }
        Vec3 at = room(p, level);
        if (at == null) {
            BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, p.blockPosition());
            at = Vec3.atBottomCenterOf(top);
        }
        move(p, at);
        let(p);
    }

    private static void move(ServerPlayer p, Vec3 at) {
        if (!at.equals(p.position())) p.teleportTo(at.x, at.y, at.z);
    }

    private static void let(ServerPlayer p) {
        for (Change c : CHANGES) {
            AttributeInstance a = p.getAttribute(c.what);
            if (a != null) a.removeModifier(ID);
        }
        p.refreshDimensions();
    }

    /** The nearest place where they fit at their real size: right here if they can, or null. */
    static Vec3 room(ServerPlayer p, ServerLevel level) {
        float big = (float) (shrunk(p) ? p.getScale() / SIZE : p.getScale());
        var size = p.getDefaultDimensions(Pose.STANDING).scale(big);
        if (level.noCollision(p, size.makeBoundingBox(p.position()).deflate(1e-4))) return p.position();
        Vec3 best = null;
        double least = Double.MAX_VALUE;
        BlockPos c = p.blockPosition();
        for (BlockPos b : BlockPos.betweenClosed(c.offset(-ROOM, -2, -ROOM), c.offset(ROOM, 4, ROOM))) {
            if (!Ground.loaded(level, b.getX(), b.getZ())) continue;
            // Floors of theirs lie a piece or two above a whole block.
            for (int q = 0; q < 4; q++) {
                Vec3 at = new Vec3(b.getX() + 0.5, b.getY() + q * 0.25, b.getZ() + 0.5);
                double far = at.distanceToSqr(p.position());
                if (far >= least) continue;
                AABB box = size.makeBoundingBox(at).deflate(1e-4);
                if (!level.getWorldBorder().isWithinBounds(box) || !level.noCollision(p, box) || level.noCollision(p, box.move(0, -0.25, 0)) || level.containsAnyLiquid(box)) continue;
                best = at;
                least = far;
            }
        }
        return best;
    }

    private static void puff(ServerPlayer p, float pitch) {
        p.level().sendParticles(ParticleTypes.POOF, p.getX(), p.getY(0.5), p.getZ(), 12, 0.2, 0.3, 0.2, 0.02);
        p.level().playSound(null, p.blockPosition(), SoundEvents.SLIME_SQUISH, SoundSource.PLAYERS, 0.8f, pitch);
    }
}

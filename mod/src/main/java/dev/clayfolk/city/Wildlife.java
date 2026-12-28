package dev.clayfolk.city;

import dev.clayfolk.folk.SoldierMob;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.feline.Cat;
import net.minecraft.world.entity.animal.feline.Ocelot;
import net.minecraft.world.entity.animal.fox.Fox;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** What hunts the clay people, and the wild ones who have no city. */
final class Wildlife {
    private static final double SMELL = 18;
    private static final int FULL_FOR = 3600, SPAWN_EVERY = 400, MOST_STRAYS = 6;

    private final Cities cities;
    /** Hunters that have eaten, and when they will be hungry again. */
    private final Map<UUID, Long> full = new HashMap<>();
    private final Map<UUID, Long> chased = new HashMap<>();

    Wildlife(Cities cities) {
        this.cities = cities;
    }

    void clear() {
        full.clear();
        chased.clear();
    }

    static boolean hunts(LivingEntity e) {
        return !Critter.kept(e) && (e instanceof Fox || e instanceof Ocelot || e instanceof Cat c && !c.isTame());
    }

    void tick(ServerLevel level) {
        long now = level.getGameTime();
        if (now % 10 == 1) {
            for (Site s : cities.sites()) if (!s.ruin && cities.loaded(s.center, 16)) hunt(level, s, now);
        }
        if (now % SPAWN_EVERY == 17 && level.getGameRules().get(GameRules.SPAWN_MOBS)) {
            for (ServerPlayer p : level.players()) if (!p.isSpectator() && level.getRandom().nextInt(5) == 0) strays(level, p);
        }
        if (now % 6000 == 0) {
            full.values().removeIf(t -> t < now);
            chased.values().removeIf(t -> t < now);
        }
    }

    private void hunt(ServerLevel level, Site s, long now) {
        AABB area = new AABB(s.center).inflate(26, 12, 26);
        for (Mob hunter : level.getEntitiesOfClass(Mob.class, area, m -> hunts(m) && m.isAlive())) {
            if (full.getOrDefault(hunter.getUUID(), 0L) > now || hunter.isSleeping()) continue;
            Soldier prey = null;
            Vec3 at = null;
            double best = SMELL;
            for (var e : cities.visible(s).entrySet()) {
                double d = e.getValue().distanceTo(hunter.position());
                if (d < best) {
                    best = d;
                    prey = e.getKey();
                    at = e.getValue();
                }
            }
            if (prey == null) continue;
            if (chased.getOrDefault(hunter.getUUID(), 0L) < now) {
                chased.put(hunter.getUUID(), now + 1200);
                cities.near(s, 48, net.minecraft.network.chat.Component.translatable("message.clayfolk.hunter", hunter.getType().getDescription(), s.name()));
                CoreView.City c = cities.view().cities().get(s.city);
                if (c != null && c.people() >= 8) cities.defend(level, s.center, hunter, 2 + c.stage());
            }
            if (best > 1.4) {
                hunter.getNavigation().moveTo(at.x, at.y, at.z, 1.25);
            } else if (cities.slay(s.city, prey, at)) {
                full.put(hunter.getUUID(), now + FULL_FOR);
                level.playSound(null, hunter.blockPosition(), SoundEvents.FOX_BITE, SoundSource.NEUTRAL, 1, 1);
                hunter.getNavigation().stop();
            }
        }
    }

    /** The core lost someone to a hunter. If a player is around, there should be one to see. */
    void ate(ServerLevel level, Site s) {
        if (!cities.loaded(s.center, 32) || level.players().stream().noneMatch(p -> s.distanceTo(p.getX(), p.getZ()) < 80)) return;
        level.playSound(null, s.center, SoundEvents.FOX_SCREECH, SoundSource.NEUTRAL, 1.2f, 1);
        if (!level.getGameRules().get(GameRules.SPAWN_MOBS)) return;
        if (!level.getEntitiesOfClass(Mob.class, new AABB(s.center).inflate(40, 16, 40), Wildlife::hunts).isEmpty()) return;
        BlockPos at = spot(level, s.center, 14, 8);
        if (at == null) return;
        Fox fox = EntityTypes.FOX.spawn(level, at, EntitySpawnReason.EVENT);
        if (fox != null) full.put(fox.getUUID(), level.getGameTime() + FULL_FOR);
    }

    /** Naked clay soldiers turn up in the wild, one to three at a time. */
    private void strays(ServerLevel level, ServerPlayer p) {
        AABB around = p.getBoundingBox().inflate(64, 32, 64);
        if (level.getEntitiesOfClass(SoldierMob.class, around, m -> m.role == SoldierMob.Role.STRAY).size() >= MOST_STRAYS) return;
        BlockPos at = spot(level, p.blockPosition(), 26, 20);
        if (at != null) pack(level, at, 1 + level.getRandom().nextInt(3));
    }

    static void pack(ServerLevel level, BlockPos at, int n) {
        RandomSource random = level.getRandom();
        for (int i = 0; i < n; i++) {
            Vec3 spot = Vec3.atBottomCenterOf(at), near = spot.add(random.nextDouble() * 1.5 - 0.7, 0, random.nextDouble() * 1.5 - 0.7);
            // Not inside the tree next to it.
            BlockPos there = BlockPos.containing(near);
            boolean open = Ground.loaded(level, there.getX(), there.getZ()) && Ground.clear(level, there.getX(), there.getY(), there.getZ(), 1);
            SoldierMob.send(level, open ? near : spot, SoldierMob.Role.STRAY, -1, -1, false);
        }
    }

    /** Dry, open ground some way off. */
    private static BlockPos spot(ServerLevel level, BlockPos from, int least, int more) {
        RandomSource random = level.getRandom();
        for (int i = 0; i < 12; i++) {
            double a = random.nextDouble() * Math.PI * 2, d = least + random.nextInt(more + 1);
            int x = from.getX() + (int) (Math.cos(a) * d), z = from.getZ() + (int) (Math.sin(a) * d);
            if (!Ground.loaded(level, x, z)) continue;
            int y = Ground.top(level, x, z);
            if (y != Ground.NONE && Ground.clear(level, x, y, z, 2)) return new BlockPos(x, y, z);
        }
        return null;
    }
}

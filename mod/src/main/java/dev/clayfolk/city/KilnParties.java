package dev.clayfolk.city;

import com.mojang.math.Transformation;
import dev.clayfolk.legion.Legionary;
import dev.clayfolk.under.UnderContent;
import dev.clayfolk.under.beast.Beasts;
import dev.clayfolk.under.beast.KilnOx;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FurnaceBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * The Legion's kiln parties where a player can see them. The core says where each party is and how many of it are
 * left. Here they are small baked soldiers, and behind them a kiln ox with the kiln on its back.
 *
 * <p>Whoever of them a player breaks is gone from the party for good. Without its kiln a party has nothing to bake
 * anybody in, so when the ox is broken the rest go back down. They fight whoever comes near, and they place and
 * break no block.
 *
 * <p>Nothing of this is saved here. Each of them carries a tag with the number of its party, by which they are found
 * again, and those of a party that is no more are taken away.
 */
final class KilnParties {
    /** What each of them is tagged with, before the number of its party. */
    static final String TAG = "clayfolk_party_";

    /** What it needs to know of the core, and tells it. */
    interface Core {
        /** Where in the world a place of the core's is. The height does not count. */
        Vec3 place(long x, long z);

        /** What a city is called, or null if there is none with this number. */
        String name(int city);

        /** So many of a party fell to somebody here. */
        void strike(int party, int n);
    }

    /** Soldiers of one party shown at a time. More come as these fall. */
    static final int MOST = 16;
    /** A player this near has them shown, and this far around a player is looked for them. */
    static final int NEAR = 96, FAR = 144;
    private static final double OX = 0.3;

    private final Core core;
    private final String tag;
    /** What the core last said. */
    private List<CoreView.Party> last = List.of();
    /** Broken since the core last answered, by party: it does not know of them yet. */
    private final Map<Integer, Integer> fell = new HashMap<>();
    /** Parties whose coming a player has been told of. */
    private final Set<Integer> told = new HashSet<>();

    KilnParties(Core core) {
        this(core, TAG);
    }

    /** With a tag of its own, for a test that must not get in the way of the game's. */
    KilnParties(Core core, String tag) {
        this.core = core;
        this.tag = tag;
    }

    /** The core has answered, and knows of all that fell. */
    void heard() {
        fell.clear();
    }

    /** The number of the party this is of, or -1. */
    int party(Entity e) {
        for (String t : e.entityTags()) if (t.startsWith(tag)) return Integer.parseInt(t.substring(tag.length()));
        return -1;
    }

    /** Looks after every party near a player. */
    void think(ServerLevel level, List<CoreView.Party> parties) {
        last = parties;
        Map<Integer, List<Mob>> shown = new HashMap<>();
        Set<Mob> seen = new HashSet<>();
        for (ServerPlayer p : level.players()) {
            for (Mob m : level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(FAR, 96, FAR), m -> m.isAlive() && party(m) >= 0)) {
                if (seen.add(m)) shown.computeIfAbsent(party(m), k -> new ArrayList<>()).add(m);
            }
        }
        // Monsters do not last in a peaceful game. The core goes on without anybody seeing it.
        boolean show = level.getDifficulty() != Difficulty.PEACEFUL;
        Set<Integer> live = new HashSet<>();
        for (CoreView.Party party : parties) {
            int left = party.soldiers() - fell.getOrDefault(party.id(), 0);
            if (!show || left <= 0) continue;
            live.add(party.id());
            look(level, party, left, shown.getOrDefault(party.id(), List.of()));
        }
        told.retainAll(live);
        // Those of a party that has arrived, was broken, or went where nobody is.
        shown.forEach((id, mobs) -> {
            if (!live.contains(id)) mobs.forEach(m -> leave(level, m));
        });
    }

    private void look(ServerLevel level, CoreView.Party party, int left, List<Mob> mobs) {
        Vec3 spot = core.place(party.x(), party.z());
        int x = (int) Math.floor(spot.x), z = (int) Math.floor(spot.z);
        if (!Ground.loaded(level, x, z)) return;
        // Over water they are not shown, and those who are wait on the shore until the party is across.
        int y = Ground.top(level, x, z);
        if (y == Ground.NONE) return;
        BlockPos to = new BlockPos(x, y, z);
        ServerPlayer near = (ServerPlayer) level.getNearestPlayer(spot.x, y, spot.z, NEAR, e -> !e.isSpectator());
        List<Legionary> soldiers = new ArrayList<>();
        KilnOx ox = null;
        for (Mob m : mobs) {
            if (m instanceof Legionary l) soldiers.add(l);
            else if (m instanceof KilnOx o && ox == null) ox = o;
            else leave(level, m);
        }
        // More than there are in the party: some fell that nobody here broke.
        int want = Math.min(left, MOST);
        while (soldiers.size() > want) leave(level, soldiers.removeLast());
        if (near != null) {
            // The first of them come up where the party is. Later ones come from behind the ox.
            Vec3 from = ox != null ? ox.position() : new Vec3(spot.x, y, spot.z);
            for (int i = soldiers.size(); i < want; i++) {
                Vec3 at = room(level, from, 0.6, 2.2);
                Legionary l = at == null ? null : Legionary.small(level, at, level.getRandom().nextFloat() * 360);
                if (l == null) continue;
                l.addTag(tag + party.id());
                soldiers.add(l);
            }
            Vec3 at = ox == null ? room(level, new Vec3(spot.x, y, spot.z), 0, 2.5) : null;
            if (at != null) ox = ox(level, at, tag + party.id());
            String name = told.add(party.id()) ? core.name(party.to()) : null;
            if (name != null) near.sendOverlayMessage(Component.translatable("message.clayfolk.kiln_party.near", name));
        }
        for (Legionary l : soldiers) {
            l.lead(to);
            catchUp(level, l, new Vec3(spot.x, y, spot.z));
        }
        if (ox != null) {
            ox.walkTo(to);
            catchUp(level, ox, new Vec3(spot.x, y, spot.z));
            if (ox.getPassengers().isEmpty()) load(level, ox);
            for (Entity e : ox.getPassengers()) e.setYRot(ox.yBodyRot);
        }
    }

    /** The core's party walks whether anybody sees it or not. One left far behind where nobody looks is put with it. */
    private static void catchUp(ServerLevel level, Mob m, Vec3 spot) {
        if (m.distanceToSqr(spot.x, m.getY(), spot.z) <= 48 * 48 || level.getNearestPlayer(m, 24) != null) return;
        Vec3 at = room(level, spot, 0, 2.5);
        if (at != null) m.snapTo(at.x, at.y, at.z);
    }

    /** A spot on the ground from {@code near} to {@code far} blocks off, with no trunk or wall standing on it. Null if there is none. */
    private static Vec3 room(ServerLevel level, Vec3 from, double near, double far) {
        for (int i = 0; i < 12; i++) {
            double a = level.getRandom().nextDouble() * Math.PI * 2, r = i == 0 ? near : near + level.getRandom().nextDouble() * (far - near);
            double sx = from.x + Math.cos(a) * r, sz = from.z + Math.sin(a) * r;
            int x = (int) Math.floor(sx), z = (int) Math.floor(sz);
            if (!Ground.loaded(level, x, z)) continue;
            int y = Ground.top(level, x, z);
            if (y != Ground.NONE && Math.abs(y - from.y) <= 3 && Ground.clear(level, x, y, z, 1)) return new Vec3(sx, y, sz);
        }
        return null;
    }

    private static KilnOx ox(ServerLevel level, Vec3 at, String tag) {
        KilnOx ox = Beasts.KILN_OX.create(level, EntitySpawnReason.EVENT);
        if (ox == null) return null;
        ox.snapTo(at.x, at.y, at.z, level.getRandom().nextFloat() * 360, 0);
        ox.getAttribute(Attributes.SCALE).setBaseValue(OX);
        ox.getAttribute(Attributes.MAX_HEALTH).setBaseValue(30);
        ox.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(3);
        ox.getAttribute(Attributes.ATTACK_KNOCKBACK).setBaseValue(0.3);
        ox.setHealth(ox.getMaxHealth());
        ox.addTag(tag);
        ox.setPersistenceRequired();
        return level.addFreshEntity(ox) ? ox : null;
    }

    /** The kiln on the ox's back: umber bricks, a fire in them, and a neck. */
    private static void load(ServerLevel level, KilnOx ox) {
        BlockState bricks = UnderContent.UMBER_BRICKS.defaultBlockState();
        part(level, ox, Blocks.FURNACE.defaultBlockState().setValue(FurnaceBlock.LIT, true), 0, 0.26f);
        part(level, ox, bricks, 0.26f, 0.15f);
    }

    private static void part(ServerLevel level, KilnOx ox, BlockState state, float up, float size) {
        Display.BlockDisplay d = new Display.BlockDisplay(EntityTypes.BLOCK_DISPLAY, level) {
            @Override
            public boolean shouldBeSaved() {
                return false;
            }
        };
        d.setBlockState(state);
        d.setTransformation(new Transformation(new Vector3f(-size / 2, up - 0.1f, -size / 2), null, new Vector3f(size), null));
        d.snapTo(ox.getX(), ox.getY(), ox.getZ(), ox.yBodyRot, 0);
        if (level.addFreshEntity(d)) d.startRiding(ox, true, false);
    }

    /** Goes, without anything left behind. */
    private static void leave(ServerLevel level, Mob m) {
        level.sendParticles(ParticleTypes.POOF, m.getX(), m.getY() + 0.2, m.getZ(), 4, 0.1, 0.1, 0.1, 0.01);
        m.getPassengers().forEach(Entity::discard);
        m.discard();
    }

    /** Something died. True if it was one of a kiln party, which the core is told of. */
    boolean fell(ServerLevel level, LivingEntity e) {
        int id = party(e);
        if (id < 0) return false;
        e.getPassengers().forEach(Entity::discard);
        CoreView.Party party = last.stream().filter(p -> p.id() == id).findFirst().orElse(null);
        if (party == null) return true;
        dev.clayfolk.Clayfolk.LOG.debug("One of kiln party {} fell at {}: {}", id, e.blockPosition().toShortString(), e.getLastDamageSource() == null ? "nobody knows how" : e.getLastDamageSource().type().msgId());
        if (e instanceof KilnOx) {
            // With no kiln there is nobody to bake. All of them go.
            core.strike(id, party.soldiers());
            fell.put(id, party.soldiers());
            level.playSound(null, e.blockPosition(), SoundEvents.DECORATED_POT_SHATTER.value(), SoundSource.HOSTILE, 1, 0.7f);
            for (ServerPlayer p : level.players()) {
                if (p.distanceToSqr(e) < 64 * 64) p.sendOverlayMessage(Component.translatable("message.clayfolk.kiln_party.broken"));
            }
        } else {
            core.strike(id, 1);
            fell.merge(id, 1, Integer::sum);
        }
        return true;
    }

    /** Every one of a party that is in the world, for tests. */
    List<Mob> of(ServerLevel level, int id) {
        List<Mob> out = new ArrayList<>();
        for (Entity e : level.getAllEntities()) if (e instanceof Mob m && m.isAlive() && party(m) == id) out.add(m);
        return out;
    }
}

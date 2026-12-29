package dev.clayfolk.great;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.city.CoreView;
import dev.clayfolk.city.Faction;
import dev.clayfolk.under.Clays;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The opening of the First Pool, once the King is broken. It is not a fight. The floor of the Great Kiln is baked
 * hard over the pool, so it is broken up from the top down, and then slip is carried in until it stands full.
 * That takes many hands: two come whatever anyone thinks of the players, and one more for every town below and
 * city above that trusts one of them. The more come, the sooner it is done. They work while a player is there to
 * see it, and a player may break the cracked floor as well as they can. First clay lies at the bottom, and is left
 * there for whoever has a loop of kaolin. When the pool is full, clay people rise from it again.
 */
public final class Pool {
    /** Hands that come whoever trusts the players, and the most that come. */
    static final int FIRST_HANDS = 2, MOST_HANDS = 16;
    /** How much one town has to think of a player to send somebody: what makes a friend above. */
    static final int TRUST = 40;
    /** Work it takes to break or to fill one block. Each hand does one in a second. */
    static final int BLOCK = 6;
    /** Ticks between one who rises from the open pool and the next, and how many of them may be about at once. */
    static final int RISES_EVERY = 600, RISEN_AT_ONCE = 4;
    /** How far from the middle the hands stand: on the floor, clear of the pool's rim and its lamps. */
    private static final double STAND = Great.POOL + 2.5;

    /** Every place of the pool, in the order in which it is broken up: from the top down, each layer from the middle out. */
    static final List<BlockPos> CELLS = cells();

    private Pool() {}

    private static List<BlockPos> cells() {
        List<BlockPos> all = new ArrayList<>();
        for (int dy = 0; dy >= -Great.POOL_DEEP; dy--) {
            for (int lx = -Great.POOL - 1; lx <= Great.POOL + 1; lx++) {
                for (int lz = -Great.POOL - 1; lz <= Great.POOL + 1; lz++) if (Great.pool(lx, dy, lz)) all.add(new BlockPos(lx, dy, lz));
            }
        }
        all.sort(Comparator.<BlockPos>comparingInt(c -> -c.getY()).thenComparingInt(c -> c.getX() * c.getX() + c.getZ() * c.getZ()).thenComparingInt(c -> c.getX()).thenComparingInt(c -> c.getZ()));
        return List.copyOf(all);
    }

    /** How many come to work on the pool of this world. */
    public static int hands(ServerLevel below) {
        return Math.min(MOST_HANDS, FIRST_HANDS + Great.save(below).friends.size());
    }

    /**
     * Keeps count of who trusts the players. How far a town trusts somebody is only known while a player is near it,
     * so this is asked again and again, wherever the players are, and what was found is kept.
     */
    static void count(MinecraftServer server) {
        ServerLevel below = server.getLevel(dev.clayfolk.under.UnderContent.UNDERCLAY);
        if (below == null || server.getPlayerList().getPlayers().isEmpty()) return;
        GreatSave save = Great.save(below);
        CoreView towns = Clayfolk.towns() == null ? null : Clayfolk.towns().view();
        if (towns != null) towns.cities().forEach((id, c) -> count(server, save, "b" + id, c.alive() ? c.relations() : null));
        if (Clayfolk.cities() != null) Clayfolk.cities().relations().forEach((id, r) -> count(server, save, "a" + id, r));
    }

    private static void count(MinecraftServer server, GreatSave save, String key, java.util.Map<String, CoreView.Relation> relations) {
        boolean trusts = false;
        if (relations != null) {
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                CoreView.Relation r = relations.get(p.getStringUUID());
                trusts |= r != null && r.trust() >= TRUST;
            }
        }
        if (trusts ? save.friends.add(key) : save.friends.remove(key)) save.setDirty();
    }

    /** Where the hands stand to work, for this many of them: in a ring round the pool. */
    static Vec3 stand(Great g, int n, int of) {
        double a = Math.PI * 2 * (n + 0.5) / Math.max(1, of);
        return new Vec3(g.at.getX() + 0.5 + Math.sin(a) * STAND, g.at.getY() + 1, g.at.getZ() + 0.5 + Math.cos(a) * STAND);
    }

    static List<Hand> hands(ServerLevel level, Great g) {
        return level.getEntitiesOfClass(Hand.class, new AABB(g.at).inflate(Great.REACH + 16, 24, Great.REACH + 16), h -> h.isAlive() && h.works());
    }

    /** Called while a player is by the Great Kiln and it stands in loaded land. */
    static void tick(ServerLevel level, GreatSave save, Great g, long now) {
        if (save.king != GreatSave.BROKEN) return;
        if (!save.dark) Ending.darken(level, save, g);
        if (now % 20 != 9) return;
        if (save.pool) {
            rise(level, save, g, now);
            return;
        }
        int want = hands(level);
        List<Hand> there = hands(level, g);
        // They come in by the door, one after another.
        if (there.size() < want) {
            Vec3 door = Vec3.atBottomCenterOf(g.at.offset(0, 1, Great.HALL - 1));
            Vec3 to = stand(g, there.size(), want);
            Hand.make(level, there.isEmpty() && save.work == 0 && done(level, g) == 0 ? to : door, faction(level, there.size()), BlockPos.containing(to), g.at);
        }
        work(level, save, g, want);
    }

    /** The colour of the n-th who comes: of one of the towns below, if any are known. */
    private static int faction(ServerLevel level, int n) {
        CoreView towns = Clayfolk.towns() == null ? null : Clayfolk.towns().view();
        List<CoreView.Brief> alive = towns == null ? List.of() : towns.all().stream().filter(CoreView.Brief::alive).toList();
        return alive.isEmpty() ? level.getRandom().nextInt(Faction.values().length) : alive.get(n % alive.size()).faction();
    }

    /** How many places of the pool are as they are to be at the end of the work: open, and under the floor full of slip. */
    static int done(ServerLevel level, Great g) {
        int n = 0;
        for (BlockPos c : CELLS) {
            BlockState s = level.getBlockState(g.at.offset(c));
            if (c.getY() == 0 ? s.isAir() : s.is(Blocks.WATER) || s.is(Clays.FIRST.raw)) n++;
        }
        return n;
    }

    /** Does this much work, and says so when the pool is open. For the tick, and for tests. */
    static void work(ServerLevel level, GreatSave save, Great g, int much) {
        save.work += much;
        save.setDirty();
        while (save.work >= BLOCK) {
            BlockPos did = step(level, g);
            if (did == null) {
                opened(level, save, g);
                return;
            }
            save.work -= BLOCK;
        }
    }

    /**
     * Breaks the next block of baked floor, or, when none is left, pours slip into the lowest place that is still
     * empty. Null when there is nothing left to do. What a player put into the pool is left alone and taken for done.
     */
    private static BlockPos step(ServerLevel level, Great g) {
        for (BlockPos c : CELLS) {
            BlockPos at = g.at.offset(c);
            BlockState s = level.getBlockState(at);
            if (!s.is(GreatContent.CRACKED) && !s.is(GreatContent.FLOOR)) continue;
            level.destroyBlock(at, false);
            return at;
        }
        for (int i = CELLS.size() - 1; i >= 0; i--) {
            BlockPos c = CELLS.get(i);
            if (c.getY() == 0) break;
            BlockPos at = g.at.offset(c);
            if (!level.getBlockState(at).isAir()) continue;
            level.setBlock(at, Blocks.WATER.defaultBlockState(), Block.UPDATE_CLIENTS);
            if (level.getRandom().nextInt(4) == 0) level.playSound(null, at, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 0.7f, 0.9f + level.getRandom().nextFloat() * 0.3f);
            return at;
        }
        return null;
    }

    private static void opened(ServerLevel level, GreatSave save, Great g) {
        save.pool = true;
        save.work = 0;
        save.rose = level.getGameTime();
        save.setDirty();
        for (ServerPlayer p : level.getServer().getPlayerList().getPlayers()) p.sendSystemMessage(Component.translatable("message.clayfolk.pool_open"));
        level.playSound(null, g.at, SoundEvents.PLAYER_SPLASH_HIGH_SPEED, SoundSource.BLOCKS, 2, 0.6f);
        level.sendParticles(ParticleTypes.SPLASH, g.at.getX() + 0.5, g.at.getY() + 0.2, g.at.getZ() + 0.5, 120, Great.POOL * 0.5, 0.1, Great.POOL * 0.5, 0.1);
        // Those who did it go home, out by the door.
        for (Hand h : hands(level, g)) h.leave(g.at.offset(0, 1, Great.REACH + 30));
    }

    /** How near the pool a player has to come for the one of first clay to rise who rises for them. */
    static final int COMES_FOR = 12;
    /** What the one of first clay writes down as they rise: what really happened. */
    static final int STORY = 8;

    /**
     * Somebody of first clay rises from the open pool for a player who comes to it, once for each player, and goes
     * with them. They push a note into the player's hand that says what really happened below.
     */
    static dev.clayfolk.folk.SoldierMob first(ServerLevel level, GreatSave save, Great g, ServerPlayer p) {
        if (!save.pool || save.risen.contains(p.getUUID())) return null;
        Vec3 from = Vec3.atBottomCenterOf(g.at), to = p.position().subtract(from).multiply(1, 0, 1);
        Vec3 at = from.add((to.lengthSqr() < 0.01 ? new Vec3(0, 0, 1) : to.normalize()).scale(Great.POOL + 1.5)).add(0, 1, 0);
        dev.clayfolk.folk.Rider who = new dev.clayfolk.folk.Rider(dev.clayfolk.folk.Rider.nameFor(p.getUUID().hashCode() + 11), -1, -1, 0, false, null, dev.clayfolk.folk.Rider.FIRST, false).whole();
        dev.clayfolk.folk.SoldierMob m = dev.clayfolk.folk.SoldierMob.companion(level, at, who, p.getUUID());
        save.risen.add(p.getUUID());
        save.setDirty();
        level.sendParticles(ParticleTypes.SPLASH, at.x, at.y, at.z, 40, 0.3, 0.3, 0.3, 0.1);
        level.sendParticles(ParticleTypes.END_ROD, at.x, at.y + 0.6, at.z, 12, 0.2, 0.4, 0.2, 0.01);
        level.playSound(null, BlockPos.containing(at), SoundEvents.PLAYER_SPLASH, SoundSource.NEUTRAL, 1, 0.7f);
        List<dev.clayfolk.folk.Note.Line> story = new ArrayList<>();
        for (int n = 1; n <= STORY; n++) story.add(new dev.clayfolk.folk.Note.Line("story." + n, List.of()));
        net.minecraft.world.item.ItemStack note = dev.clayfolk.folk.NoteItem.stack(new dev.clayfolk.folk.Note(who.name(), -1, -1, story));
        if (!p.getInventory().add(note)) Block.popResource(level, p.blockPosition(), note);
        p.sendSystemMessage(Component.translatable("message.clayfolk.first_rises", who.name()));
        return m;
    }

    /** Somebody rises from the open pool, steps out of it, and walks out by the door into the land. */
    private static void rise(ServerLevel level, GreatSave save, Great g, long now) {
        for (ServerPlayer p : level.players()) {
            if (!p.isSpectator() && p.isAlive() && p.blockPosition().closerThan(g.at, COMES_FOR)) first(level, save, g, p);
        }
        if (now - save.rose < RISES_EVERY) return;
        save.rose = now;
        save.setDirty();
        if (level.getEntitiesOfClass(Hand.class, new AABB(g.at).inflate(Great.REACH + 16, 24, Great.REACH + 16), h -> h.isAlive() && !h.works()).size() >= RISEN_AT_ONCE) return;
        risen(level, g);
    }

    static Hand risen(ServerLevel level, Great g) {
        double a = level.getRandom().nextDouble() * Math.PI * 2;
        Vec3 at = new Vec3(g.at.getX() + 0.5 + Math.sin(a) * (Great.POOL + 1.2), g.at.getY() + 1, g.at.getZ() + 0.5 + Math.cos(a) * (Great.POOL + 1.2));
        Hand h = Hand.make(level, at, level.getRandom().nextInt(Faction.values().length), null, g.at);
        if (h == null) return null;
        level.sendParticles(ParticleTypes.SPLASH, at.x, at.y, at.z, 30, 0.3, 0.2, 0.3, 0.1);
        level.playSound(null, BlockPos.containing(at), SoundEvents.PLAYER_SPLASH, SoundSource.NEUTRAL, 0.8f, 1.3f);
        h.leave(g.at.offset(0, 1, Great.REACH + 30));
        return h;
    }
}

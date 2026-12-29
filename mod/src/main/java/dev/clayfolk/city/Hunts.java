package dev.clayfolk.city;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.clayfolk.folk.GolemMob;
import dev.clayfolk.mini.MiniContent;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.gamerule.v1.GameRuleBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.gamerules.GameRule;
import net.minecraft.world.level.gamerules.GameRuleCategory;
import net.minecraft.world.phys.Vec3;

/**
 * The avatar of a city that hates a player comes for them at night, wherever they are within its reach. A horn
 * sounds some minutes before. It breaks what is in its way, as fast as a player would, and that may be a wall or
 * a door that someone built. Nobody else among the clay people ever does that.
 *
 * <p>It never comes for someone who is offline, in creative mode or in a peaceful world, nor where the rule on it says no. It leaves containers, beds
 * and anything a player cannot break alone. It gives up when it is badly hurt, when the player gets away or cannot
 * be reached, and at the end of the night. Then it rests for days.
 */
public final class Hunts {
    /** Whether it may break blocks. The game's own rule on mobs that grief can forbid it as well. */
    public static final GameRule<Boolean> BREAKS = GameRuleBuilder.forBoolean(true).category(GameRuleCategory.MOBS).buildAndRegister(MiniContent.id("avatar_breaks_blocks"));
    /** How far from its city it goes, and how far someone has to get away from it. */
    static final int REACH = 512, AWAY = 72;
    /** Ticks from the horn until it comes, days until the next time, and how long it tries without getting nearer. */
    static final int WARNING = 3600, REST_DAYS = 4, PATIENCE = 1200;
    private static final long DAY = 24_000, DUSK = 12_500, LAST_CALL = 17_000, DAWN = 23_000;
    private static final int HATED = -40, LEAVING = 160;

    /** A city that has a score to settle, and when it may come for them next. Kept with the world. */
    static final class Grudge {
        static final Codec<Grudge> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.fieldOf("city").forGetter(g -> g.city),
                Codec.STRING.fieldOf("player").forGetter(g -> g.player),
                Codec.LONG.fieldOf("ready").forGetter(g -> g.ready)).apply(i, Grudge::new));
        final int city;
        final String player;
        long ready;

        Grudge(int city, String player, long ready) {
            this.city = city;
            this.player = player;
            this.ready = ready;
        }
    }

    /** One that is on. {@code m} is null until it comes. */
    final class Hunt {
        final Grudge why;
        final UUID prey;
        final int golem;
        int warn;
        GolemMob m;
        Chase chase;
        private int leaving = -1;

        private Hunt(Grudge why, UUID prey, int golem, int warn) {
            this.why = why;
            this.prey = prey;
            this.golem = golem;
            this.warn = warn;
        }

        int city() {
            return why.city;
        }

        /** False once it is over. */
        private boolean tick(ServerLevel level) {
            ServerPlayer p = level.getServer().getPlayerList().getPlayer(prey);
            boolean fair = fair(level, p);
            if (m == null) {
                // Whoever leaves the game or makes up with them before then is spared for now.
                if (!fair || !hates(why.city, p) || late(level)) return false;
                if (warn == WARNING || warn == 1200) sound(level, p, warn == WARNING);
                if (--warn > 0) return true;
                return come(level, p);
            }
            if (m.isRemoved() || !m.isAlive()) return false;
            if (leaving >= 0) return leave(level);
            if (!fair || late(level) || m.getHealth() * 4 < m.getMaxHealth() || m.distanceTo(p) > AWAY || chase.slow > PATIENCE) {
                if (p != null && !p.hasDisconnected()) p.sendOverlayMessage(Component.translatable("message.clayfolk.hunt.over", name()));
                stop(level);
                leaving = 0;
                return true;
            }
            m.home = p.position();
            if (m.tickCount % 100 == 1 || !m.isFighting()) m.fight(List.of(p), 200);
            if (m.tickCount % 100 == 2) cities.engage(m, 400);
            chase.tick(level, p);
            return true;
        }

        /** Walks off, and is gone once nobody is close. */
        private boolean leave(ServerLevel level) {
            if (leaving++ == 0) {
                Vec3 off = m.position().subtract(level.getNearestPlayer(m, 128) instanceof ServerPlayer q ? q.position() : m.position()).multiply(1, 0, 1);
                Vec3 to = m.position().add((off.lengthSqr() < 0.01 ? new Vec3(1, 0, 0) : off.normalize()).scale(32));
                int y = Ground.top(level, Mth.floor(to.x), Mth.floor(to.z));
                m.home = m.post = new Vec3(to.x, y == Ground.NONE ? m.getY() : y, to.z);
            }
            if (leaving < LEAVING) return true;
            m.discard();
            return false;
        }

        private boolean come(ServerLevel level, ServerPlayer p) {
            CoreView.City c = cities.view().cities().get(why.city);
            CoreView.Golem g = c == null ? null : c.golems().stream().filter(x -> x.id() == golem).findFirst().orElse(null);
            Site s = cities.site(why.city);
            if (g == null || s == null) return false; // it is off to war, or dead
            Vec3 at = arrival(level, s, p);
            if (at == null) {
                warn = 100; // nowhere to stand, so a little later
                return true;
            }
            cities.director().away(why.city, golem);
            m = GolemMob.send(level, at, GolemMob.Kind.AVATAR, s.faction, why.city, g.health(), g.most());
            if (m == null) {
                warn = 100;
                return true;
            }
            m.golem = g.id();
            m.remains = g.remains() / 64;
            m.setLike(c.gems().like());
            chase = new Chase(m, AvatarWork.tools(3));
            cities.engage(m, 400);
            m.fight(List.of(p), 200);
            cities.horn(p.position(), 0.6f);
            p.sendOverlayMessage(Component.translatable("message.clayfolk.hunted", s.name()));
            return true;
        }

        /** Out of sight if it can be, on the side of its city. */
        private Vec3 arrival(ServerLevel level, Site s, ServerPlayer p) {
            double way = Math.atan2(s.center.getZ() - p.getZ(), s.center.getX() - p.getX());
            Vec3 seen = null;
            for (int i = 0; i < 24; i++) {
                double a = way + (i % 2 == 0 ? i : -i) * 0.12, far = 30 + i % 5 * 3;
                int x = Mth.floor(p.getX() + Math.cos(a) * far), z = Mth.floor(p.getZ() + Math.sin(a) * far);
                if (!Ground.loaded(level, x, z)) continue;
                int y = Ground.top(level, x, z);
                if (y == Ground.NONE || !Ground.clear(level, x, y, z, 2)) continue;
                Vec3 at = new Vec3(x + 0.5, y, z + 0.5);
                if (!Placed.near(level, BlockPos.containing(at), 2)) {
                    if (!p.getEyePosition().equals(at) && hidden(level, p, at)) return at;
                    if (seen == null) seen = at;
                }
            }
            return seen;
        }

        private boolean hidden(ServerLevel level, ServerPlayer p, Vec3 at) {
            return level.clip(new net.minecraft.world.level.ClipContext(p.getEyePosition(), at.add(0, 1.6, 0), net.minecraft.world.level.ClipContext.Block.COLLIDER,
                    net.minecraft.world.level.ClipContext.Fluid.NONE, p)).getType() != net.minecraft.world.phys.HitResult.Type.MISS;
        }

        private void stop(ServerLevel level) {
            m.standDown();
            chase.rest(level);
        }

        private String name() {
            Site s = cities.site(why.city);
            return s == null ? "?" : s.name();
        }

        private void sound(ServerLevel level, ServerPlayer p, boolean first) {
            level.playSound(null, p.blockPosition(), SoundEvents.GOAT_HORN_SOUND_VARIANTS.get(2).value(), SoundSource.HOSTILE, 1.5f, first ? 0.5f : 0.6f);
            p.sendSystemMessage(Component.translatable(first ? "message.clayfolk.hunt.horn" : "message.clayfolk.hunt.near", name()));
        }

        private void end(ServerLevel level) {
            if (m != null && !m.isRemoved()) {
                chase.rest(level);
                if (m.isAlive()) m.discard();
            }
            cities.director().back(why.city, golem);
        }
    }

    private final Cities cities;
    private final List<Grudge> grudges;
    private final List<Hunt> all = new ArrayList<>();

    Hunts(Cities cities, List<Grudge> grudges) {
        this.cities = cities;
        this.grudges = grudges;
    }

    void clear() {
        ServerLevel level = cities.level();
        if (level != null) all.forEach(h -> h.end(level));
        all.clear();
    }

    /** Cities that should be asked about even when no player is near. */
    boolean watched(int city) {
        return grudges.stream().anyMatch(g -> g.city == city);
    }

    List<Hunt> all() {
        return all;
    }

    void tick(ServerLevel level, long now) {
        all.removeIf(h -> {
            if (h.tick(level)) return false;
            h.end(level);
            return true;
        });
        if (now % 100 == 37) look(level);
    }

    private void look(ServerLevel level) {
        for (CoreView.City c : cities.view().cities().values()) {
            for (ServerPlayer p : level.players()) {
                if (!hates(c.id(), p) || grudge(c.id(), p.getStringUUID()) != null) continue;
                grudges.add(new Grudge(c.id(), p.getStringUUID(), 0));
                cities.changed();
            }
        }
        long clock = cities.clock(), time = time(level);
        if (grudges.removeIf(g -> {
            CoreView.City c = cities.view().cities().get(g.city);
            boolean gone = cities.view().all().size() <= g.city || !cities.view().all().get(g.city).alive();
            CoreView.Relation r = c == null ? null : c.relations().get(g.player);
            return gone || c != null && (r == null || !hates(r)) && clock >= g.ready;
        })) cities.changed();
        if (time < DUSK || time > LAST_CALL) return;
        for (Grudge g : grudges) {
            ServerPlayer p = level.getServer().getPlayerList().getPlayer(UUID.fromString(g.player));
            // One at a time is enough for anybody.
            if (clock < g.ready || !fair(level, p) || all.stream().anyMatch(h -> h.prey.equals(p.getUUID()) || h.city() == g.city)) continue;
            begin(g, p, WARNING);
        }
    }

    /** Sounds the horn if this city has an avatar that is fit to go. */
    private boolean begin(Grudge g, ServerPlayer p, int warn) {
        CoreView.City c = cities.view().cities().get(g.city);
        Site s = cities.site(g.city);
        if (c == null || s == null || !hates(g.city, p) || s.distanceTo(p.getX(), p.getZ()) > REACH) return false;
        CoreView.Golem a = c.golems().stream().filter(x -> GolemMob.Kind.of(x.kind()) == GolemMob.Kind.AVATAR && x.health() * 2 >= x.most()).findFirst().orElse(null);
        if (a == null) return false;
        g.ready = cities.clock() + REST_DAYS * DAY;
        cities.changed();
        all.add(new Hunt(g, p.getUUID(), a.id(), warn));
        return true;
    }

    /** For trying things out: that city comes for them now, after so many ticks. */
    boolean send(int city, ServerPlayer p, int warn) {
        Grudge g = grudge(city, p.getStringUUID());
        if (g == null) grudges.add(g = new Grudge(city, p.getStringUUID(), 0));
        return begin(g, p, warn);
    }

    private Grudge grudge(int city, String player) {
        return grudges.stream().filter(g -> g.city == city && g.player.equals(player)).findFirst().orElse(null);
    }

    private boolean hates(int city, ServerPlayer p) {
        CoreView.City c = cities.view().cities().get(city);
        CoreView.Relation r = c == null || p == null ? null : c.relations().get(p.getStringUUID());
        return r != null && hates(r);
    }

    private static boolean hates(CoreView.Relation r) {
        return r.trust() <= HATED;
    }

    /** By the sun, which is not the clock the cities go by. */
    private static long time(ServerLevel level) {
        return Math.floorMod(level.getDefaultClockTime(), DAY);
    }

    private static boolean late(ServerLevel level) {
        long time = time(level);
        return time >= DAWN || time < DUSK - 500;
    }

    /** Whether it may go for them at all. */
    static boolean fair(ServerLevel level, ServerPlayer p) {
        return WorldRules.hunted(level) && p != null && !p.hasDisconnected() && p.level() == level && p.isAlive() && p.gameMode.isSurvival() && level.getDifficulty() != Difficulty.PEACEFUL;
    }
}

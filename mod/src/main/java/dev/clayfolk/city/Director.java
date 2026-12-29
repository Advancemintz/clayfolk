package dev.clayfolk.city;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.clayfolk.folk.FolkContent;
import dev.clayfolk.folk.Found;
import dev.clayfolk.folk.GolemMob;
import dev.clayfolk.folk.Shoulders;
import dev.clayfolk.folk.SoldierMob;
import dev.clayfolk.folk.SoldierMob.Role;
import dev.clayfolk.folk.TradeMatEntity;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Turns what a city has decided about a player into something that happens. */
final class Director {
    /** How long they stay out of sight after a scare. */
    static final int HIDE = 80;
    private static final double AWARE = 40, SCARED = 13;
    private static final int REST = 900, STUDY_TIME = 900, WAIT = 1500, FIGHT = 1200, WARN = 600;
    /** How near a player must be to see the clay giants, and the trust below which they are sent just to scare. */
    private static final int GOLEM_NEAR = 48, HATED = -40;
    /** An avatar and a colossus are seen from further off, and an avatar hunts enemies this near its city. */
    private static final int AVATAR_NEAR = 96, HUNT = 96;
    /** Trust from which on they do someone real favours. */
    static final int FRIEND = 40;

    private record Swap(Item give, int giveCount, Item want, int wantCount) {}

    /** What each style of faction has to spare and what it is short of. */
    private static final Swap[][] SWAPS = {
            {new Swap(Items.BRICK, 6, Items.CLAY_BALL, 4), new Swap(Items.IRON_NUGGET, 6, Items.COAL, 1), new Swap(Items.EMERALD, 1, Items.CLAY_BALL, 12)},
            {new Swap(Items.TERRACOTTA, 2, Items.CLAY_BALL, 4), new Swap(Items.EMERALD, 1, Items.SUGAR, 2), new Swap(Items.GOLD_NUGGET, 5, Items.POPPY, 1), new Swap(Items.AMETHYST_SHARD, 2, Items.CLAY_BALL, 6)},
            {new Swap(Items.FLINT, 4, Items.CLAY_BALL, 4), new Swap(Items.BONE, 3, Items.WHEAT_SEEDS, 4), new Swap(Items.SLIME_BALL, 1, Items.STICK, 4)},
            {new Swap(Items.EMERALD, 1, Items.CLAY_BALL, 8), new Swap(Items.LAPIS_LAZULI, 3, Items.DANDELION, 1), new Swap(Items.PAPER, 4, Items.FEATHER, 1)}};

    private static final class Mission {
        final Site site;
        final UUID player;
        final String kind;
        final long started;
        final List<SoldierMob> sent = new ArrayList<>();
        final List<GolemMob> golems = new ArrayList<>();
        int crew;
        /** Nearest the player came to the hearth, for those who hope to be left alone. */
        double closest = Double.MAX_VALUE;
        BlockPos mat;
        ItemEntity gift;
        long giftAt;
        boolean waved, happy, died;

        Mission(Site site, UUID player, String kind, long now) {
            this.site = site;
            this.player = player;
            this.kind = kind;
            started = now;
        }
    }

    private static final class Contact {
        Mission mission;
        long next;
        long seenAt = Long.MIN_VALUE / 2;
    }

    private final Cities cities;
    private final Map<String, Contact> contacts = new HashMap<>();
    /** Mobs doing something that is not about a player: patrols, guards against foxes, battles. */
    private final Map<Integer, List<SoldierMob>> guards = new HashMap<>();
    private final Map<SoldierMob, Long> shows = new HashMap<>();

    /** The clay giants on show, by city and then by their number there. */
    private final Map<Integer, Map<Integer, GolemMob>> golems = new HashMap<>();
    /** Killed here, but still in the core's last report. */
    private final Set<Long> gone = new HashSet<>();
    /** When each city was last raided. */
    private final Map<Integer, Long> raided = new HashMap<>();
    private final Map<GolemMob, Long> golemShows = new HashMap<>();
    private final List<Siege> sieges = new ArrayList<>();
    /** Armies waiting outside, by the city they came for, and the news of their coming. */
    private final Map<Integer, Host> hosts = new HashMap<>();
    private final Map<Integer, JsonObject> brought = new HashMap<>();
    private final Arms arms = new Arms();
    private final Stables stables;
    /** What the raiders ride who are about to fight in a city. */
    private final Map<Integer, List<Critter>> riding = new HashMap<>();
    /** Giants that are out hunting. */
    private final Set<Long> away = new HashSet<>();
    /** When each city's avatar may next go for each player. */
    private final Map<String, Long> hunts = new HashMap<>();
    /** When each city's avatar next has something for its friend. */
    private final Map<Integer, Long> presents = new HashMap<>();

    Director(Cities cities) {
        this.cities = cities;
        stables = new Stables(cities, this);
    }

    void clear() {
        contacts.clear();
        guards.clear();
        shows.clear();
        golems.clear();
        gone.clear();
        raided.clear();
        golemShows.clear();
        sieges.forEach(Siege::end);
        sieges.clear();
        hosts.values().forEach(Host::end);
        hosts.clear();
        brought.clear();
        arms.clear();
        stables.clear();
        riding.clear();
        presents.clear();
        hunts.clear();
        away.clear();
    }

    // ---- Deciding, once a second ----

    void think() {
        ServerLevel level = cities.level();
        long now = level.getGameTime();
        for (Site s : cities.sites()) {
            CoreView.City c = cities.view().cities().get(s.city);
            if (s.ruin || c == null || !cities.loaded(s.center, Builder.RADIUS)) continue;
            for (ServerPlayer p : level.players()) {
                double d = s.distanceTo(p.getX(), p.getZ());
                if (p.isSpectator() || d > AWARE + 24) continue;
                meet(s, c, p, d, now);
            }
            stables.show(level, s, c);
            patrol(s, c, level);
            arms.show(level, s, c.campaign());
            if (c.demand() != null && !hosts.containsKey(s.city) && !s.siege) await(s, c.demand(), level);
        }
        hosts.forEach((id, h) -> {
            CoreView.City c = cities.view().cities().get(id);
            if (c == null || c.demand() == null) h.leave(false);
        });
        stables.tidy();
        tend(level, now);
        duty(level, now);
        shows.entrySet().removeIf(e -> {
            if (now < e.getValue() && e.getKey().isFighting()) return false;
            if (now < e.getValue() - 500 && e.getKey().isAlive()) return false;
            if (e.getKey().isAlive()) e.getKey().discard();
            return true;
        });
    }

    private void meet(Site s, CoreView.City c, ServerPlayer p, double d, long now) {
        Contact k = contacts.computeIfAbsent(s.city + "/" + p.getUUID(), x -> new Contact());
        CoreView.Relation r = c.relations().get(p.getStringUUID());
        if (d < AWARE && now - k.seenAt > 400) {
            boolean first = r == null && k.seenAt < 0;
            k.seenAt = now;
            cities.deed(p, s.city, "seen", 1);
            if (first) {
                horn(s, 1.8f);
                cities.near(s, 64, Component.translatable("message.clayfolk.horn"));
                k.next = now + 440;
            }
        }
        if (r == null) return;
        // Someone crouching is only half a giant.
        if ((r.is("avoid") || r.trust() <= -10 && !r.is("kill") && !r.is("drive_off")) && d < SCARED && !p.isShiftKeyDown() && !dev.clayfolk.folk.Shrinking.small(p)) {
            if (s.hiddenUntil < cities.clock()) {
                s.hiddenFrom = cities.clock();
                p.sendOverlayMessage(Component.translatable("message.clayfolk.hide"));
            }
            s.hiddenUntil = cities.clock() + HIDE;
        }
        if (!r.theory().equals("unknown") && c.stage() >= 1) Builder.mural(cities.level(), s, r.theory());
        if (r.trust() >= 25 && c.people() > 4 && d < 24 && !s.volunteers.contains(p.getStringUUID())) volunteer(s, p);
        if (k.mission != null || now < k.next || cities.clock() < r.alarmUntil() || d > AWARE) return;
        boolean day = Math.floorMod(cities.clock(), 24_000L) < 12_000;
        if (day || r.is("kill")) begin(s, p, r.approach());
    }

    // ---- Clay giants ----

    /** Shows the giants of cities with a player near, and puts the rest away. */
    private void tend(ServerLevel level, long now) {
        Map<Integer, CoreView.City> seen = cities.view().cities();
        for (Site s : cities.sites()) {
            CoreView.City c = seen.get(s.city);
            if (s.ruin || c == null || c.march() != null || c.golems().isEmpty() || !cities.loaded(s.center, 16)) continue;
            if (level.players().stream().noneMatch(p -> !p.isSpectator() && s.distanceTo(p.getX(), p.getZ()) < AVATAR_NEAR)) continue;
            boolean near = level.players().stream().anyMatch(p -> !p.isSpectator() && s.distanceTo(p.getX(), p.getZ()) < GOLEM_NEAR);
            Map<Integer, GolemMob> out = golems.computeIfAbsent(s.city, k -> new HashMap<>());
            for (CoreView.Golem g : c.golems()) {
                GolemMob m = out.get(g.id());
                if (m == null && !near && g.kind() < GolemMob.Kind.AVATAR.ordinal()) continue;
                // Someone built on the spot where it stood: find it another.
                if (m != null && !m.isRemoved() && !m.isFighting() && !m.busy && m.colossus() == null && !level.noCollision(m, m.getBoundingBox().deflate(0.1))) {
                    m.discard();
                    out.remove(g.id());
                    m = null;
                }
                if (m == null && !gone.contains(golemKey(s.city, g.id())) && !away.contains(golemKey(s.city, g.id()))) {
                    m = raise(level, s, g);
                    if (m != null) out.put(g.id(), m);
                } else if (m != null && !m.isRemoved() && !m.justHurt()) {
                    m.setHealth(g.health()); // mended, or hurt in a raid
                    m.setHeart(g.heart());
                }
            }
        }
        golems.entrySet().removeIf(e -> {
            Site s = cities.site(e.getKey());
            CoreView.City c = seen.get(e.getKey());
            e.getValue().values().removeIf(m -> {
                if (m.isRemoved() || !m.isAlive()) return true;
                double range = m.kind() == GolemMob.Kind.AVATAR || m.colossus() != null ? GolemMob.ROAM + 32 : GOLEM_NEAR + 32;
                boolean watched = s != null && c != null && c.march() == null
                        && level.players().stream().anyMatch(p -> s.distanceTo(p.getX(), p.getZ()) < range);
                if (watched && c.golems().stream().anyMatch(g -> g.id() == m.golem)) return false;
                // Off to war, unless war has just come here.
                if (watched && now - raided.getOrDefault(e.getKey(), -1000L) < 60) m.perish();
                else m.discard();
                return true;
            });
            return e.getValue().isEmpty();
        });
        gone.removeIf(k -> {
            CoreView.City c = seen.get((int) (k >> 32));
            return c == null || c.golems().stream().noneMatch(g -> g.id() == (int) (long) k);
        });
        golemShows.entrySet().removeIf(e -> {
            if (now < e.getValue() && (e.getKey().isFighting() || sieges.stream().anyMatch(x -> x.waiting(e.getKey())) || hosts.values().stream().anyMatch(x -> x.waiting(e.getKey())))) return false;
            if (e.getKey().isAlive()) e.getKey().discard();
            return true;
        });
    }

    private static long golemKey(int city, int golem) {
        return (long) city << 32 | golem;
    }

    /** Stands one up on open ground near the fire. */
    private GolemMob raise(ServerLevel level, Site s, CoreView.Golem g) {
        GolemMob.Kind kind = GolemMob.Kind.of(g.kind());
        if (kind == GolemMob.Kind.COLOSSUS) {
            CoreView.City c = cities.view().cities().get(s.city);
            if (c != null && c.pit() == null && Cradle.of(s) != null) return null; // it is about to get up
            GolemMob m = Cradle.rise(level, s, g);
            if (m != null) return named(m, s, g);
        }
        if (kind == GolemMob.Kind.AVATAR && s.statue != null) {
            // It steps off the stand it was shaped on.
            GolemMob m = GolemMob.send(level, Vec3.atBottomCenterOf(s.statue), kind, s.faction, s.city, g.health(), g.most());
            s.statue = null;
            if (m != null) return named(m, s, g);
        }
        for (int i = 0; i < 16; i++) {
            double a = s.city * 2.1 + g.id() * 1.9 + i * 0.8, r = kind == GolemMob.Kind.COLOSSUS ? 9 + i : 4 + kind.ordinal() + i * 0.6;
            Vec3 at = Vec3.atBottomCenterOf(s.center).add(Math.cos(a) * r, 0, Math.sin(a) * r);
            int x = (int) Math.floor(at.x), z = (int) Math.floor(at.z), y = Ground.top(level, x, z);
            if (y == Ground.NONE || Math.abs(y - s.center.getY()) > 5) continue;
            GolemMob m = GolemMob.send(level, new Vec3(at.x, y, at.z), kind, s.faction, s.city, g.health(), g.most());
            if (m != null) return named(m, s, g);
        }
        return null;
    }

    private GolemMob named(GolemMob m, Site s, CoreView.Golem g) {
        m.golem = g.id();
        m.setHeart(g.heart());
        m.remains = g.remains() / 64;
        CoreView.City c = cities.view().cities().get(s.city);
        if (m.kind() == GolemMob.Kind.AVATAR && c != null) {
            m.setLike(c.gems().like());
            m.home = Vec3.atBottomCenterOf(s.center);
        }
        return m;
    }

    /** What an avatar does with itself depends on whom its city likes. */
    private void duty(ServerLevel level, long now) {
        golems.forEach((city, all) -> {
            Site s = cities.site(city);
            CoreView.City c = cities.view().cities().get(city);
            if (s == null || c == null) return;
            for (GolemMob m : all.values()) {
                if (m.kind() == GolemMob.Kind.AVATAR && m.isAlive() && !m.isRemoved()) {
                    cities.labour().seen(level, city);
                    if (!m.isFighting()) duty(level, s, c, m, now);
                }
            }
        });
    }

    private void duty(ServerLevel level, Site s, CoreView.City c, GolemMob m, long now) {
        ServerPlayer friend = null;
        int most = FRIEND - 1;
        for (ServerPlayer p : level.players()) {
            CoreView.Relation r = c.relations().get(p.getStringUUID());
            double home = s.distanceTo(p.getX(), p.getZ());
            if (r == null || !p.isAlive() || p.isSpectator() || home > GolemMob.ROAM) continue;
            if (r.trust() > most && m.distanceTo(p) < 64) {
                friend = p;
                most = r.trust();
            } else if ((r.is("kill") || r.trust() <= HATED) && home < HUNT && !p.isCreative() && m.getHealth() * 3 > m.getMaxHealth()) {
                // Whatever else the city tries with this player does not hold it back.
                String who = s.city + "/" + p.getUUID();
                if (now < hunts.getOrDefault(who, 0L)) continue;
                if (cities.labour().called(m)) return;
                hunts.put(who, now + FIGHT + REST);
                m.friend = null;
                m.fight(List.of(p), FIGHT);
                cities.engage(m, FIGHT);
                p.sendOverlayMessage(Component.translatable("message.clayfolk.hunted", s.name()));
                Found.mark(p, "hunted");
                horn(s, 0.8f);
                return;
            }
        }
        if (friend != null && cities.labour().called(m)) return;
        m.friend = friend == null ? null : friend.getUUID();
        List<LivingEntity> foes = threats(level, m, friend, friend == null ? m.home : friend.position(), friend == null ? 24 : 16);
        if (!foes.isEmpty()) {
            m.fight(foes, 300);
            cities.engage(m, 300);
        } else if (friend != null) {
            m.post = friend.position();
            if (now % 100 < 20) cities.engage(m, 200); // it stays with them rather than go raiding
            present(level, s, m, friend, most, now);
        } else if (!cities.labour().go(level, s, c, m) && now % 300 < 20) {
            // Its rounds.
            double a = level.getRandom().nextDouble() * Math.PI * 2, r = 5 + level.getRandom().nextDouble() * (Builder.RADIUS - 5);
            double x = m.home.x + Math.cos(a) * r, z = m.home.z + Math.sin(a) * r;
            int y = Ground.top(level, (int) Math.floor(x), (int) Math.floor(z));
            if (y != Ground.NONE && Math.abs(y - m.home.y) < 6) m.post = new Vec3(x, y, z);
        }
    }

    /** Monsters it can see near a friend or its city, nearest first. It has the sense to leave creepers alone. */
    private static List<LivingEntity> threats(ServerLevel level, GolemMob m, ServerPlayer friend, Vec3 around, double range) {
        List<LivingEntity> out = new ArrayList<>(level.getEntitiesOfClass(Mob.class, new AABB(around, around).inflate(range, 8, range), e -> e.isAlive() && e instanceof Enemy && !Critter.kept(e)
                && !(e instanceof Creeper) && (!(e instanceof NeutralMob) || friend != null && e.getTarget() == friend) && m.hasLineOfSight(e)));
        out.sort(Comparator.comparingDouble(m::distanceToSqr));
        return out.size() > 6 ? out.subList(0, 6) : out;
    }

    /** Once a day or so it hands a good friend something from the stores. */
    private void present(ServerLevel level, Site s, GolemMob m, ServerPlayer friend, int trust, long now) {
        long due = presents.computeIfAbsent(s.city, k -> now + 1200);
        if (now < due || trust < 60 || m.distanceTo(friend) > 5) return;
        presents.put(s.city, now + 24_000);
        Swap[] all = SWAPS[s.folk().style().ordinal()];
        Swap swap = all[level.getRandom().nextInt(all.length)];
        ItemEntity gift = new ItemEntity(level, m.getX(), m.getY(1), m.getZ(), new ItemStack(swap.give(), swap.giveCount()));
        gift.setDeltaMovement(friend.position().subtract(m.position()).multiply(0.1, 0, 0.1).add(0, 0.2, 0));
        gift.setTarget(friend.getUUID());
        level.addFreshEntity(gift);
        friend.sendOverlayMessage(Component.translatable("message.clayfolk.present", s.name()));
    }

    /** This one is somewhere else for now, so it does not show up at home. */
    void away(int city, int golem) {
        away.add(golemKey(city, golem));
        Map<Integer, GolemMob> here = golems.get(city);
        GolemMob m = here == null ? null : here.remove(golem);
        if (m != null) m.discard();
    }

    void back(int city, int golem) {
        away.remove(golemKey(city, golem));
    }

    void fell(GolemMob m) {
        gone.add(golemKey(m.city, m.golem));
    }

    /** The giants of a city that are here and able to fight. */
    List<GolemMob> golemsOf(Site s) {
        return golems.getOrDefault(s.city, Map.of()).values().stream().filter(m -> !m.isRemoved() && m.isAlive()).toList();
    }

    void horn(Site s, float pitch) {
        cities.level().playSound(null, s.center, SoundEvents.GOAT_HORN_SOUND_VARIANTS.get(2).value(), SoundSource.NEUTRAL, 1.2f, pitch);
    }

    private void volunteer(Site s, ServerPlayer p) {
        s.volunteers.add(p.getStringUUID());
        SoldierMob m = send(s, Role.SCOUT, 0);
        if (m == null) return;
        m.counted = false; // theirs to give
        m.volunteer(p.getUUID());
        p.sendOverlayMessage(Component.translatable("message.clayfolk.volunteer", m.getDisplayName()));
    }

    SoldierMob send(Site s, Role role, int i) {
        double a = i * 0.9 + s.city;
        Vec3 at = new Vec3(s.center.getX() + 0.5 + Math.cos(a) * 1.8, s.center.getY(), s.center.getZ() + 0.5 + Math.sin(a) * 1.8);
        SoldierMob m = SoldierMob.send(cities.level(), at, role, s.faction, s.city, true);
        if (m != null) cities.borrow(s.city, 1);
        return m;
    }

    /** Starts one attempt at dealing with a player. */
    boolean begin(Site s, ServerPlayer p, String kind) {
        CoreView.City c = cities.view().cities().get(s.city);
        if (c == null) return false;
        long now = cities.level().getGameTime();
        Contact k = contacts.computeIfAbsent(s.city + "/" + p.getUUID(), x -> new Contact());
        if (k.mission != null) end(k, null);
        Mission m = new Mission(s, p.getUUID(), kind, now);
        int spare = c.people() - 2;
        switch (kind) {
            case "avoid" -> {}
            case "study" -> crew(m, Role.SCOUT, Math.min(1, spare));
            case "trade", "appease" -> crew(m, Role.ENVOY, Math.min(1, spare));
            case "drive_off" -> crew(m, Role.ARCHER, Math.min(2 + c.stage(), spare));
            case "kill" -> {
                int n = Math.min(3 + c.stage() * 3, spare);
                crew(m, Role.WARRIOR, (n + 1) / 2);
                crew(m, Role.ARCHER, n / 2);
            }
            default -> {
                return false;
            }
        }
        // Giants are for serious enemies.
        CoreView.Relation r = c.relations().get(p.getStringUUID());
        if (kind.equals("kill") || kind.equals("drive_off") && r != null && r.trust() <= HATED) {
            for (GolemMob g : golemsOf(s)) {
                g.fight(List.of(p), FIGHT);
                cities.engage(g, FIGHT);
                m.golems.add(g);
                Shoulders.board(g, m.sent);
            }
        }
        m.crew = m.sent.size();
        if (m.crew == 0 && m.golems.isEmpty() && !kind.equals("avoid")) {
            k.next = now + REST;
            return false;
        }
        for (SoldierMob x : m.sent) {
            if (kind.equals("study")) x.setBubble(new ItemStack(Items.ENDER_EYE));
            if (kind.equals("appease")) x.setBubble(new ItemStack(Items.POPPY));
            x.warning = kind.equals("drive_off");
            if (x.role == Role.ARCHER || x.role == Role.WARRIOR) x.fight(p);
        }
        if (kind.equals("trade") || kind.equals("appease")) {
            Vec3 way = Vec3.atBottomCenterOf(s.center).subtract(p.position()).multiply(1, 0, 1);
            Vec3 spot = p.position().add(way.normalize().scale(Math.min(2.2, way.length() / 2)));
            m.sent.getFirst().post = new Vec3(spot.x, Ground.feet(cities.level(), spot.x, spot.z, p.getY()), spot.z);
        }
        if (kind.equals("kill")) horn(s, 1.5f);
        k.mission = m;
        return true;
    }

    private void crew(Mission m, Role role, int n) {
        for (int i = 0; i < n; i++) {
            SoldierMob x = send(m.site, role, m.sent.size());
            if (x != null) m.sent.add(x);
        }
    }

    // ---- Carrying it out ----

    void tick() {
        ServerLevel level = cities.level();
        sieges.removeIf(x -> !x.tick(level));
        hosts.values().removeIf(x -> !x.tick(level));
        if (level.getGameTime() % 10 != 0) return;
        for (Contact k : contacts.values()) {
            if (k.mission == null) continue;
            Mission m = k.mission;
            ServerPlayer p = level.getPlayerByUUID(m.player) instanceof ServerPlayer x && !x.isSpectator() ? x : null;
            if (m.site.ruin || p == null && !m.died) {
                end(k, null);
                continue;
            }
            m.sent.removeIf(x -> x.isRemoved() || !x.isAlive());
            m.golems.removeIf(x -> x.isRemoved() || !x.isAlive());
            String result = step(m, p, level.getGameTime() - m.started, level);
            if (result != null) end(k, result);
        }
    }

    /** Null while still going, or how it turned out. */
    private String step(Mission m, ServerPlayer p, long time, ServerLevel level) {
        if (m.died) return "success";
        double d = m.site.distanceTo(p.getX(), p.getZ());
        m.closest = Math.min(m.closest, d);
        SoldierMob lead = m.sent.isEmpty() ? null : m.sent.getFirst();
        // Running out of sight counts as driving someone off, even if the fighters are no longer loaded.
        if (m.kind.equals("kill") && d > AWARE + 24) return "success";
        if (lead == null && m.golems.isEmpty() && !m.kind.equals("avoid")) return m.happy ? "success" : "failure";
        switch (m.kind) {
            case "avoid" -> {
                return time < REST ? null : m.closest > 10 ? "success" : "failure";
            }
            case "study" -> {
                if (m.waved || m.happy) return "success";
                if (time > STUDY_TIME || d > AWARE + 20) {
                    note(lead.position(), "watched", m.site);
                    return "nothing";
                }
                // Creep along beside, and back off from a stare.
                Vec3 off = lead.position().subtract(p.position()).multiply(1, 0, 1);
                boolean watched = off.normalize().dot(p.getLookAngle()) > 0.9 && off.length() < 9;
                if (off.length() > 9 || off.length() < 4 || watched && time % 40 == 0) {
                    double a = Math.atan2(off.z, off.x) + (watched ? 0.8 : 0.2), r = watched ? 8 : 6.5;
                    lead.post = p.position().add(Math.cos(a) * r, 0, Math.sin(a) * r);
                }
                return null;
            }
            case "trade" -> {
                if (m.happy) return "success";
                if (m.mat == null) {
                    if (lead.distanceToSqr(lead.post) < 1) lay(m, lead, level);
                    return time > 600 && m.mat == null ? "nothing" : null;
                }
                return time > WAIT || d > AWARE + 20 ? "nothing" : null;
            }
            case "appease" -> {
                if (m.gift == null) {
                    if (lead.distanceToSqr(lead.post) < 1) {
                        m.gift = new ItemEntity(level, lead.getX(), lead.getY() + 0.3, lead.getZ(), new ItemStack(Items.POPPY));
                        m.gift.setDefaultPickUpDelay();
                        level.addFreshEntity(m.gift);
                        m.giftAt = time;
                        note(lead.position(), "sorry", m.site);
                        lead.goHome();
                    }
                    return time > 600 ? "nothing" : null;
                }
                return m.gift.isRemoved() ? "success" : time > m.giftAt + 500 ? "nothing" : null;
            }
            case "drive_off" -> {
                if (d > AWARE - 4 && time > 60) return "success";
                return time > WARN ? "failure" : null;
            }
            case "kill" -> {
                return time > FIGHT || m.golems.isEmpty() && m.sent.size() * 3 < m.crew ? "failure" : null;
            }
            default -> {
                return "nothing";
            }
        }
    }

    private void end(Contact k, String result) {
        Mission m = k.mission;
        k.mission = null;
        ServerLevel level = cities.level();
        k.next = level.getGameTime() + REST + level.getRandom().nextInt(REST);
        if (result != null) cities.deed(m.player, m.site.city, result);
        for (SoldierMob x : m.sent) x.goHome();
        for (GolemMob x : m.golems) x.standDown();
        if (m.mat != null && level.getBlockState(m.mat).is(FolkContent.TRADE_MAT)) level.removeBlock(m.mat, false);
    }

    private void lay(Mission m, SoldierMob envoy, ServerLevel level) {
        RandomSource random = level.getRandom();
        Swap[] all = SWAPS[m.site.folk().style().ordinal()];
        Swap swap = all[random.nextInt(all.length)];
        BlockPos at = envoy.blockPosition();
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-1, -1, -1), at.offset(1, 1, 1))) {
            BlockState there = level.getBlockState(p);
            if (!there.isAir() && !there.canBeReplaced() || !there.getFluidState().isEmpty()) continue;
            if (!level.getBlockState(p.below()).isFaceSturdy(level, p.below(), net.minecraft.core.Direction.UP)) continue;
            m.mat = p.immutable();
            level.setBlock(m.mat, FolkContent.TRADE_MAT.defaultBlockState(), Block.UPDATE_ALL);
            if (level.getBlockEntity(m.mat) instanceof TradeMatEntity e) {
                e.lay(m.site.city, new ItemStack(swap.give, swap.giveCount), new ItemStack(swap.want, swap.wantCount));
            }
            envoy.setBubble(new ItemStack(swap.want, swap.wantCount));
            Vec3 aside = Vec3.atBottomCenterOf(m.mat).add(0.9, 0, 0.3);
            envoy.post = aside;
            level.playSound(null, m.mat, SoundEvents.PAINTING_PLACE, SoundSource.NEUTRAL, 0.6f, 1.5f);
            return;
        }
    }

    /** A scrap of paper, in the few words they have picked up. */
    private void note(Vec3 at, String kind, Site from) {
        ServerLevel level = cities.level();
        ItemStack paper = new ItemStack(Items.PAPER);
        int n = 1 + level.getRandom().nextInt(3);
        paper.set(DataComponents.CUSTOM_NAME, Component.translatable("note.clayfolk." + kind + "." + n));
        paper.set(DataComponents.LORE, new net.minecraft.world.item.component.ItemLore(List.of(Component.translatable("note.clayfolk.from", from.name()))));
        ItemEntity e = new ItemEntity(level, at.x, at.y + 0.2, at.z, paper);
        e.setDefaultPickUpDelay();
        level.addFreshEntity(e);
    }

    // ---- Things players do ----

    private Mission mission(UUID player, int city) {
        Contact k = contacts.get(city + "/" + player);
        return k == null ? null : k.mission;
    }

    void traded(ServerPlayer p, int city) {
        pleased(p, city);
    }

    /** They got something out of it, whatever it was they were trying. */
    void pleased(ServerPlayer p, int city) {
        Mission m = mission(p.getUUID(), city);
        if (m != null && !m.kind.equals("kill") && !m.kind.equals("drive_off")) m.happy = true;
    }

    void wave(ServerPlayer p) {
        for (SoldierMob x : cities.level().getEntitiesOfClass(SoldierMob.class, p.getBoundingBox().inflate(12, 4, 12))) {
            if (x.role == Role.WARRIOR || x.isGoingHome()) continue;
            x.wave(cities.level());
            Found.mark(p, "wave");
            Mission m = mission(p.getUUID(), x.city);
            if (m != null) m.waved = true;
        }
    }

    /** Someone has their hands where they should not. */
    void chase(Site s, ServerPlayer p) {
        Contact k = contacts.get(s.city + "/" + p.getUUID());
        if (k != null && k.mission != null && (k.mission.kind.equals("drive_off") || k.mission.kind.equals("kill"))) return;
        if (begin(s, p, "drive_off")) horn(s, 1.6f);
    }

    void died(ServerPlayer p) {
        for (Contact k : contacts.values()) if (k.mission != null && k.mission.player.equals(p.getUUID()) && k.mission.kind.equals("kill")) k.mission.died = true;
    }

    void turned(Site s, JsonObject n) {
        if (s == null) return;
        ServerPlayer p = null;
        try {
            p = cities.level().getPlayerByUUID(UUID.fromString(n.get("player").getAsString())) instanceof ServerPlayer x ? x : null;
        } catch (IllegalArgumentException e) {
            // Not a player this server knows.
        }
        if (p == null || s.distanceTo(p.getX(), p.getZ()) > AWARE) return;
        note(Vec3.atBottomCenterOf(s.center).add(p.position().subtract(Vec3.atBottomCenterOf(s.center)).multiply(1, 0, 1).normalize().scale(1.5)),
                n.get("to").getAsString(), s);
        p.sendOverlayMessage(Component.translatable("message.clayfolk.turned", s.name()));
    }

    // ---- Danger from others ----

    /** Sends real soldiers against a fox or a hostile stray. */
    LivingEntity defend(Site s, LivingEntity against, int n) {
        CoreView.City c = cities.view().cities().get(s.city);
        if (c == null) return null;
        List<SoldierMob> out = guards.computeIfAbsent(s.city, k -> new ArrayList<>());
        out.removeIf(x -> x.isRemoved() || !x.isAlive());
        if (out.size() >= 6 || c.people() < 4) return null;
        SoldierMob first = null;
        for (int i = 0; i < Math.min(n, c.people() - 3); i++) {
            SoldierMob x = send(s, i % 2 == 0 ? Role.WARRIOR : Role.ARCHER, i);
            if (x == null) continue;
            x.fight(against);
            out.add(x);
            if (first == null) first = x;
        }
        return first;
    }

    /** From village size, a guard rides around the edge on something from the stable, or on a chicken. */
    private void patrol(Site s, CoreView.City c, ServerLevel level) {
        boolean near = level.players().stream().anyMatch(p -> s.distanceTo(p.getX(), p.getZ()) < 44);
        if (!near || c.stage() < 2 || Math.floorMod(cities.clock(), 24_000L) > 11_000) return;
        List<SoldierMob> out = guards.computeIfAbsent(s.city, k -> new ArrayList<>());
        out.removeIf(x -> x.isRemoved() || !x.isAlive());
        if (out.stream().anyMatch(x -> x.role == Role.GUARD)) return;
        SoldierMob rider = send(s, Role.GUARD, 3);
        if (rider == null) return;
        out.add(rider);
        if (!stables.mount(s, rider)) Stables.ride(level, rider, Critter.CHICKEN);
    }

    /** An army has come and says what it wants. */
    void demand(Site s, JsonObject n) {
        brought.put(s.city, n);
        horn(s, 0.8f);
    }

    /** It got its answer without a fight. */
    void answered(int city, boolean pleased) {
        Host h = hosts.get(city);
        if (h != null) h.leave(pleased);
    }

    private void await(Site s, CoreView.Demand d, ServerLevel level) {
        if (level.players().stream().noneMatch(p -> s.distanceTo(p.getX(), p.getZ()) < 96) || !cities.loaded(s.center, 48)) return;
        CoreView.Brief b = d.from() < cities.view().all().size() ? cities.view().all().get(d.from()) : null;
        if (b == null) return;
        Host h = Host.raise(cities, this, s, d, b.faction(), cities.place(b.x(), b.z()), brought.getOrDefault(s.city, new JsonObject()));
        if (h == null) return;
        hosts.put(s.city, h);
        // Everybody else gets indoors.
        s.hiddenFrom = cities.clock();
        s.hiddenUntil = d.until();
    }

    /** The army outside a city, for tests. */
    Host host(int city) {
        return hosts.get(city);
    }

    Stables stables() {
        return stables;
    }

    /** What the raiders ride who fight in the next {@link #battle} there. */
    void riding(int city, List<Critter> kinds) {
        riding.put(city, kinds);
    }

    Arms arms() {
        return arms;
    }

    /** The core has already decided who won. This is what it looked like. */
    void battle(Site s, JsonObject n) {
        ServerLevel level = cities.level();
        boolean won = n.get("won").getAsBoolean(); // by the attackers
        raided.put(s.city, level.getGameTime());
        Host host = hosts.remove(s.city);
        brought.remove(s.city);
        List<Critter> mounts = riding.getOrDefault(s.city, List.of());
        riding.remove(s.city);
        boolean fooled = n.has("fooled") && n.get("fooled").getAsBoolean();
        String trick = n.has("way") ? n.get("way").getAsString() : "gate";
        if (level.players().stream().noneMatch(p -> s.distanceTo(p.getX(), p.getZ()) < 64) || !cities.loaded(s.center, 20)) {
            tellRaid(s, n);
            if (host != null) host.end();
            return;
        }
        int from = -1;
        Vec3 came = null;
        if (!n.get("from").isJsonNull()) {
            int id = n.get("from").getAsInt();
            if (id < cities.view().all().size()) {
                CoreView.Brief b = cities.view().all().get(id);
                from = b.faction();
                came = cities.place(b.x(), b.z());
            }
        }
        // One at a time. A second band finds the gate broken already.
        // The outermost wall comes first.
        // Nothing is left standing of a city that was torn down, so that is a fight in the open.
        boolean standing = s.city < 0 || s.city >= cities.view().all().size() || cities.view().all().get(s.city).alive();
        // An avatar that came alone goes over or through any wall, and is among them before anyone shuts a gate.
        boolean lone = n.get("attackers").getAsInt() == 0 && !n.getAsJsonArray("attacking_golems").isEmpty();
        for (Ring ring : s.siege || !standing || lone ? List.<Ring>of() : s.walls().reversed()) {
            Siege siege = Siege.lay(cities, this, s, ring, from, came, trick, won, fooled, n, host, mounts);
            if (siege != null) {
                sieges.add(siege);
                return;
            }
        }
        tellRaid(s, n);
        horn(s, 1.4f);
        int a = lone ? 0 : Math.min(6, Math.max(2, n.get("attackers").getAsInt())), d = Math.min(6, Math.max(2, n.get("defenders").getAsInt()));
        double way = level.getRandom().nextDouble() * Math.PI * 2;
        List<SoldierMob> theirs = new ArrayList<>(), ours = new ArrayList<>();
        if (host != null) {
            host.army().stream().filter(LivingEntity::isAlive).forEach(m -> theirs.add(ready(m, won ? 8 : 3, 600)));
            host.guards().stream().filter(LivingEntity::isAlive).forEach(m -> ours.add(ready(m, won ? 3 : 8, 600)));
        }
        for (int i = theirs.size(); i < a; i++) extra(theirs, s, from, Troops.role(Troops.side(n, 0), i), way, 10, i, won ? 8 : 3, -2);
        for (int i = ours.size(); i < d; i++) extra(ours, s, s.faction, Troops.role(Troops.side(n, 1), i), way, 5, i, won ? 3 : 8, s.city);
        for (int i = 0; i < Math.min(theirs.size(), mounts.size()); i++) Stables.ride(level, theirs.get(i), mounts.get(i));
        for (SoldierMob m : ours) if (!stables.mount(s, m)) break;
        if (host == null && n.has("fusers")) for (int i = 0; i < Math.min(3, n.get("fusers").getAsInt()); i++) extra(theirs, s, from, Role.FUSER, way, 9, i + 1, 3, -2);
        for (int i = 0; i < theirs.size() && !ours.isEmpty(); i++) theirs.get(i).fight(ours.get(i % ours.size()));
        for (int i = 0; i < ours.size() && !theirs.isEmpty(); i++) ours.get(i).fight(theirs.get(i % theirs.size()));

        GolemMob big = host != null && host.big() != null ? host.big() : extra(s, from, way, 11, n.getAsJsonArray("attacking_golems"), won, -2);
        // Their own giants join in if they are standing there already.
        List<GolemMob> home = new ArrayList<>(golemsOf(s));
        if (home.isEmpty()) {
            GolemMob one = extra(s, s.faction, way, 4, n.getAsJsonArray("defending_golems"), !won, s.city);
            if (one != null) home.add(one);
        }
        List<LivingEntity> targets = new ArrayList<>(theirs), prey = new ArrayList<>(home);
        if (big != null) targets.addFirst(big);
        prey.addAll(ours);
        home.forEach(m -> m.fight(targets, 600));
        if (big != null) big.fight(prey, 600);
        if (won) Shoulders.board(big, theirs);
        else home.forEach(m -> Shoulders.board(m, ours));
        if (big != null && theirs.isEmpty()) for (SoldierMob m : ours) m.fight(big);
    }

    void tellRaid(Site s, JsonObject n) {
        boolean won = n.get("won").getAsBoolean(), fooled = n.has("fooled") && n.get("fooled").getAsBoolean();
        String way = n.has("way") ? n.get("way").getAsString() : "gate";
        String how = n.has("yielded") && n.get("yielded").getAsBoolean() ? "raid_yielded" : !won ? "raid_won" : !fooled ? "raid_lost" : "raid_" + way;
        cities.near(s, 96, Component.translatable("message.clayfolk." + how, s.name()));
    }

    /** The biggest giant on one side of a battle, for show. Null if there is none. */
    private GolemMob extra(Site s, int faction, double way, double reach, JsonArray kinds, boolean wins, int city) {
        return giant(Vec3.atBottomCenterOf(s.center).add(Math.cos(way) * reach, 0, Math.sin(way) * reach), faction, kinds, wins, city);
    }

    GolemMob giant(Vec3 at, int faction, JsonArray kinds, boolean wins, int city) {
        return giant(at, faction, kinds, wins, city, 600);
    }

    /** How much longer this one may be on show, in ticks. */
    long showsFor(GolemMob m) {
        return golemShows.getOrDefault(m, 0L) - cities.level().getGameTime();
    }

    /** The biggest of these, for this many ticks at most. */
    GolemMob giant(Vec3 at, int faction, JsonArray kinds, boolean wins, int city, int ticks) {
        int kind = -1;
        for (var k : kinds) kind = Math.max(kind, k.getAsInt());
        if (kind < 0) return null;
        GolemMob m = GolemMob.send(cities.level(), at, GolemMob.Kind.of(kind), Math.max(0, faction), city, wins ? 80 : 20, 80);
        if (m != null) golemShows.put(m, cities.level().getGameTime() + ticks);
        return m;
    }

    private void extra(List<SoldierMob> side, Site s, int faction, Role role, double way, double reach, int i, int health, int city) {
        double w = way + (i - 2.5) * 0.12;
        Vec3 at = Vec3.atBottomCenterOf(s.center).add(Math.cos(w) * reach, 0, Math.sin(w) * reach);
        SoldierMob m = fighter(at, faction, role, health, city, 600);
        if (m != null) side.add(m);
    }

    /** Someone who only acts out a battle, for this many ticks at most unless it goes on. */
    SoldierMob fighter(Vec3 at, int faction, Role role, int health, int city, int ticks) {
        SoldierMob m = SoldierMob.send(cities.level(), at, role, faction, city, false);
        return m == null ? null : ready(m, health, ticks);
    }

    /** Gets someone who stood about ready to fight, or to stand there. */
    SoldierMob ready(SoldierMob m, int health, int ticks) {
        m.setBubble(ItemStack.EMPTY);
        m.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(health);
        m.setHealth(health);
        m.setDropChance(EquipmentSlot.MAINHAND, 0);
        shows.put(m, cities.level().getGameTime() + ticks);
        return m;
    }
}

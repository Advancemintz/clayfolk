package dev.clayfolk.city;

import dev.clayfolk.folk.GolemMob;
import dev.clayfolk.mini.MiniContent;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.gamerule.v1.GameRuleBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRule;
import net.minecraft.world.level.gamerules.GameRuleCategory;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

/**
 * An avatar at work: it walks out, digs or fells as fast as a player with the same tools, and carries home
 * what its city lacks. The core says what that is. What the core worked out while nobody was near is dug
 * here afterwards, a little at a time and out of sight.
 */
public final class AvatarWork {
    /** The most blocks each may really dig in a day. With 0 they still bring things home, but no land changes. */
    public static final GameRule<Integer> LIMIT = GameRuleBuilder.forInteger(2304).minValue(0).category(GameRuleCategory.MOBS).buildAndRegister(MiniContent.id("avatar_digging"));

    /** In the core's words. */
    enum Want {
        STONE(0), WOOD(1), CLAY(-1), IRON(2), GOLD(2), GEMS(2);

        /** Which of the core's lists of holes it adds to. */
        final int dig;

        Want(int dig) {
            this.dig = dig;
        }

        String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        static Want of(String id) {
            return valueOf(id.toUpperCase(Locale.ROOT));
        }

        /** Where most of it is. Stone is everywhere, so not far below the {@code surface}. */
        int depth(int surface) {
            return switch (this) {
                case IRON -> 16;
                case GOLD -> -16;
                case GEMS -> -58;
                default -> surface - 16;
            };
        }
    }

    private static final String[] DIGS = {"quarry", "trees", "mine"};

    /** Tells the core. */
    interface Report {
        void act(String kind, int city, Object... more);
    }

    /** It keeps this far from anything a player built, and from the middle of the world at least. */
    static final int KEEP = 16;
    /** Ticks of a day it works, until when it sets out, and when it goes home at the latest. */
    private static final int WORK = 10_000, LEAVES = 9000, HOME = 12_000;
    /** A player's pockets, and ticks to put one stack away. */
    static final int STACKS = 36, STOW = 8;
    /** Blocks between a player and holes made afterwards, and the farthest from home it goes. */
    private static final int UNSEEN = 24, FAR = 100;
    /** Points of a road to look ahead when walking it. */
    private static final int[] AHEAD = {14, 8, 4, 2};
    private static final int STUCK = 400, BATCH = 4;
    private static final long NANOS = 400_000;

    private enum Phase { OUT, DIG, BACK, STORE }

    /** One trip. */
    final class Job {
        final GolemMob m;
        final Want want;
        final Vec3 home;
        final int need;
        /** Null when it fells trees. */
        final Dig dig;
        final List<BlockPos> logs;
        final ItemStack[] tools;
        /** From the fire to the way in, or empty if it is right there. */
        final List<Vec3> road;
        private int passed = -1;
        final Map<Item, Integer> load = new HashMap<>();
        private Phase phase = Phase.OUT;
        private int at, progress, wait, stowed, stage = -1;
        /** Blocks broken so far. */
        int broken;
        private BlockPos cell;
        private double nearest = Double.MAX_VALUE;
        private int since;
        boolean over;

        private Job(GolemMob m, Want want, int need, int grade, Vec3 home, Dig dig, List<BlockPos> logs, List<Vec3> road) {
            this.road = road;
            this.m = m;
            this.want = want;
            this.need = need;
            this.home = home;
            this.dig = dig;
            this.logs = logs;
            tools = tools(grade);
            m.busy = true;
        }

        private BlockPos first() {
            return dig != null ? dig.way.getFirst() : logs.getFirst();
        }

        void tick(ServerLevel level, boolean late) {
            if (!m.isAlive() || m.isRemoved()) {
                end(level);
                return;
            }
            if (m.isFighting() || m.friend != null) {
                rest(level);
                m.busy = false;
                return;
            }
            m.busy = true;
            if (late && phase.ordinal() < Phase.BACK.ordinal()) back(level);
            switch (phase) {
                case OUT -> {
                    if (dig == null) {
                        if (road(true) && walk(Vec3.atBottomCenterOf(first()), 2.2)) phase = Phase.DIG;
                    } else if (at == 0) {
                        if (road(true) && walk(Vec3.atBottomCenterOf(first()), 1)) at = 1;
                    } else if (at >= dig.way.size()) {
                        phase = Phase.DIG;
                    } else if (step(dig.way.get(at))) {
                        at++;
                    }
                }
                case DIG -> dig(level);
                case BACK -> {
                    if (dig != null && at > 0) {
                        if (step(dig.way.get(at - 1))) at--;
                    } else if (road(false) && walk(home, 5)) {
                        phase = Phase.STORE;
                        m.getNavigation().stop();
                    }
                }
                case STORE -> {
                    if (++stowed % STOW == 0) {
                        m.swingForAttack(InteractionHand.MAIN_HAND);
                        level.playSound(null, m.blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.NEUTRAL, 0.3f, 0.7f);
                    }
                    if (stowed >= stacks() * STOW) end(level);
                }
            }
            if (since > STUCK) {
                // There is no way. Its city will see to it that it comes home.
                m.discard();
                end(level);
            }
        }

        /** Along the road, a few blocks at a time, as paths only reach so far. True at the end of it. */
        private boolean road(boolean out) {
            if (road.isEmpty()) return true;
            if (passed < 0) {
                passed = 0;
                for (int i = 1; i < road.size(); i++) if (road.get(i).distanceToSqr(m.position()) < road.get(passed).distanceToSqr(m.position())) passed = i;
            }
            int last = out ? road.size() - 1 : 0, by = out ? 1 : -1, left = Math.abs(last - passed);
            // Houses go up on it, so it need not touch every point.
            for (int k = Math.min(left, 40); k > 0; k--) {
                Vec3 p = road.get(passed + k * by).subtract(m.position());
                if (p.horizontalDistance() > 2.5 || Math.abs(p.y) > 3) continue;
                passed += k * by;
                left -= k;
                arrived();
                break;
            }
            if (left == 0) return true;
            since++;
            if (m.getNavigation().isDone() || m.tickCount % 60 == 0) {
                // The farthest point ahead that it can walk to. Bad luck is no reason to try the same again.
                for (int far : AHEAD) {
                    Vec3 to = road.get(passed + Math.min(left, Math.max(1, far - since / 80)) * by);
                    Path way = m.getNavigation().createPath(to.x, to.y, to.z, 1);
                    if (way == null || !way.canReach()) continue;
                    m.getNavigation().moveTo(way, 1.1);
                    return false;
                }
                Vec3 to = road.get(passed + by);
                m.getNavigation().moveTo(to.x, to.y, to.z, 1.1);
            }
            return false;
        }

        private boolean walk(Vec3 to, double near) {
            Vec3 way = to.subtract(m.position());
            double far = way.horizontalDistance();
            if (far < near && Math.abs(way.y) < 3) return arrived();
            progress(far);
            if (far < 2.5 && m.getNavigation().isDone()) {
                // Paths end a block short.
                m.getMoveControl().setWantedPosition(to.x, to.y, to.z, 1);
            } else if (m.tickCount % 10 == 0 || m.getNavigation().isDone()) {
                m.getNavigation().moveTo(to.x, to.y, to.z, 1.1);
            }
            return false;
        }

        /** Along its own digging, one spot at a time. */
        private boolean step(BlockPos p) {
            Vec3 to = Vec3.atBottomCenterOf(p), way = to.subtract(m.position());
            if (way.horizontalDistance() < 0.4 && Math.abs(way.y) < 1.2) return arrived();
            progress(way.length());
            m.getNavigation().stop();
            m.getMoveControl().setWantedPosition(to.x, to.y, to.z, 1);
            return false;
        }

        private boolean arrived() {
            nearest = Double.MAX_VALUE;
            since = 0;
            return true;
        }

        private void progress(double far) {
            since++;
            if (far < nearest - 0.3) {
                nearest = far;
                since = 0;
            }
        }

        private void dig(ServerLevel level) {
            if (wait > 0) {
                wait--;
                return;
            }
            if (cell == null) {
                if (enough() || dugToday(m.city) >= level.getGameRules().get(LIMIT)) {
                    back(level);
                    return;
                }
                List<BlockPos> left = dig == null ? logs.stream().filter(p -> level.getBlockState(p).is(BlockTags.LOGS)).toList() : left(level, dig, want);
                if (left.isEmpty()) {
                    if (dig == null || !dig.advance(level, depth(dig, want), p -> may(level, p))) {
                        back(level);
                        return;
                    }
                    at = dig.way.size() - 1;
                    phase = Phase.OUT; // a step further
                    return;
                }
                if (dig != null && !step(dig.head())) return;
                cell = left.getFirst();
                progress = 0;
                if (dig != null) Dig.dam(level, cell, left);
            }
            BlockState s = level.getBlockState(cell);
            if (s.isAir() || dig == null && !s.is(BlockTags.LOGS) || dig != null && !Dig.diggable(s)) {
                rest(level);
                return;
            }
            ItemStack tool = best(tools, s);
            if (!ItemStack.isSameItem(tool, m.getMainHandItem())) m.setItemSlot(EquipmentSlot.MAINHAND, tool.copy());
            m.getLookControl().setLookAt(Vec3.atCenterOf(cell));
            int all = ticks(level, cell, s, tool);
            if (progress % 5 == 0) m.swingForAttack(InteractionHand.MAIN_HAND);
            if (++progress < all) {
                int now = progress * 10 / all;
                if (now != stage) level.destroyBlockProgress(m.getId(), cell, stage = now);
                return;
            }
            take(level, cell, s, tool);
            BlockPos p = cell;
            rest(level);
            if (s.liquid()) level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            else level.destroyBlock(p, false, m);
            if (dig == null) replant(level, p, s);
            broken++;
            count(m.city, 1);
            wait = all <= 1 ? 0 : 6;
        }

        /** Leaves the block it was at. */
        private void rest(ServerLevel level) {
            if (cell != null) level.destroyBlockProgress(m.getId(), cell, -1);
            cell = null;
            stage = -1;
            progress = 0;
        }

        private void take(ServerLevel level, BlockPos p, BlockState s, ItemStack tool) {
            for (ItemStack i : Block.getDrops(s, level, p, null, m, tool)) {
                if (kind(i) != null && (want == Want.STONE || kind(i) != Want.STONE)) load.merge(i.getItem(), i.getCount(), Integer::sum);
            }
        }

        private boolean enough() {
            int have = 0;
            for (var e : load.entrySet()) if (kind(new ItemStack(e.getKey())) == want) have += e.getValue();
            return have >= need || stacks() >= STACKS;
        }

        int stacks() {
            return load.values().stream().mapToInt(n -> (n + 63) / 64).sum();
        }

        private void back(ServerLevel level) {
            rest(level);
            if (phase != Phase.OUT || dig == null) at = dig == null ? 0 : dig.way.size();
            phase = Phase.BACK;
            passed = -1;
            arrived();
        }

        @Override
        public String toString() {
            return want + " " + phase + ", " + broken + " broken, " + load + ", at " + m.blockPosition().toShortString() + (dig == null ? ", tree" : ", " + dig.kind + " " + dig.way.size() + " long from " + first().toShortString() + (dig.aim == null ? "" : " to " + dig.aim.toShortString()));
        }

        /** The load goes into the store, or falls where it did. */
        private void end(ServerLevel level) {
            if (over) return;
            over = true;
            rest(level);
            m.busy = false;
            m.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            if (m.isDeadOrDying()) {
                load.forEach((i, n) -> {
                    for (int k = n; k > 0; k -= 64) level.addFreshEntity(new ItemEntity(level, m.getX(), m.getY() + 0.5, m.getZ(), new ItemStack(i, Math.min(k, 64))));
                });
                load.clear();
                return;
            }
            Map<Want, Integer> all = new EnumMap<>(Want.class);
            load.forEach((i, n) -> all.merge(kind(new ItemStack(i)), n, Integer::sum));
            all.forEach((w, n) -> report.act("haul", m.city, "want", w.id(), "count", n));
            load.clear();
        }
    }

    /** Looks for somewhere to dig, a little each tick. */
    private final class Search {
        final Site site;
        final Want want;
        final List<BlockPos> spots = new ArrayList<>();
        int next;
        Dig found;
        /** In flat land, stone comes from below. */
        private Dig instead;
        private boolean flat;
        List<BlockPos> tree;
        /** How to walk there, once that is known. Then it is done. */
        List<Vec3> road;
        private Route.Search way;
        boolean over;

        Search(Site site, Want want) {
            this.site = site;
            this.want = want;
            BlockPos c = site.center;
            for (int x = -FAR; x <= FAR; x += 4) for (int z = -FAR; z <= FAR; z += 4) if (x * x + z * z <= FAR * FAR) spots.add(c.offset(x, 0, z));
            // Where it has been before comes first.
            if (want != Want.WOOD) found = usable(site.city, want);
            // Trees stand anywhere in between.
            if (want == Want.WOOD) for (int x = -FAR; x <= FAR; x++) for (int z = -FAR; z <= FAR; z++) if ((x % 4 != 0 || z % 4 != 0) && x * x + z * z <= FAR * FAR) spots.add(c.offset(x, 0, z));
            spots.sort(Comparator.comparingDouble(p -> p.distSqr(c)));
        }

        /** Until it has looked everywhere, or found something that can be walked to. */
        void look(ServerLevel level) {
            if (over) return;
            if (way != null) {
                Route r = way.look(NANOS);
                if (r == null) return;
                way = null;
                if (r.found && r.steepest() <= 1) {
                    road = List.copyOf(r.points());
                    over = true;
                } else {
                    if (found != null) found.done = true;
                    found = null;
                    tree = null;
                }
                return;
            }
            if (found == null && tree == null) find(level);
            if (found == null && tree == null) {
                over = next >= spots.size();
                return;
            }
            BlockPos to = found != null ? found.way.getFirst() : beside(level, tree.getFirst());
            way = new Route.Search(level, site.center, to.getX(), to.getZ());
        }

        /** A spot next to a trunk. */
        private BlockPos beside(ServerLevel level, BlockPos p) {
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos q = p.relative(d);
                if (Ground.loaded(level, q.getX(), q.getZ()) && Ground.clear(level, q.getX(), q.getY(), q.getZ(), 2)) return q;
            }
            return p;
        }

        private void find(ServerLevel level) {
            long until = System.nanoTime() + NANOS;
            while (next < spots.size()) {
                BlockPos p = spots.get(next++);
                if (Ground.loaded(level, p.getX(), p.getZ()) && cities.sites().stream().allMatch(s -> s.ruin || s.distanceTo(p.getX(), p.getZ()) > Builder.RADIUS + KEEP)) {
                    if (want == Want.WOOD) tree = tree(level, p);
                    else found = want == Want.STONE ? quarry(level, site.city, p) : mine(level, site.city, p);
                    if (tree != null || found != null) return;
                    if (want == Want.STONE && instead == null) instead = mine(level, site.city, p);
                }
                if (System.nanoTime() > until) return;
            }
            if (want == Want.STONE && !flat) {
                flat = true;
                Dig old = usable(site.city, Want.IRON);
                found = old != null ? old : instead;
            }
        }
    }

    private final Cities cities;
    private final Report report;
    private final List<Dig> digs;
    private final Map<Integer, Job> jobs = new HashMap<>();
    private final Map<Integer, Search> searches = new HashMap<>();
    /** Holes made since the core was told, by city and kind. */
    private final Map<Integer, int[]> made = new HashMap<>();
    /** By city: the day, ticks worked and blocks dug on it. */
    private final Map<Integer, long[]> days = new HashMap<>();
    /** Whether it may dig in a part of the land, and until when that is known. */
    private final Map<BlockPos, long[]> known = new HashMap<>();

    /** What does not count as built. Tests stand close together. */
    Predicate<BlockPos> ignored = p -> false;

    AvatarWork(Cities cities, Report report, List<Dig> digs) {
        this.cities = cities;
        this.report = report;
        this.digs = digs;
    }

    /** Having this class loaded is enough. */
    public static void register() {}

    void clear() {
        jobs.values().forEach(j -> j.m.busy = false);
        jobs.clear();
        searches.clear();
        made.clear();
        days.clear();
        known.clear();
    }

    // ---- Once a second ----

    /** It is out where someone can see it, so the core need not work out what it does. */
    void seen(ServerLevel level, int city) {
        if (allowed(level)) report.act("toil", city, "ticks", 20);
    }

    /** Finds it something to do. True if it is busy. */
    boolean go(ServerLevel level, Site s, CoreView.City c, GolemMob m) {
        Job j = jobs.get(s.city);
        if (j != null) {
            if (j.m == m) {
                day(s.city)[1] += 20;
                return true;
            }
            j.end(level);
            jobs.remove(s.city);
        }
        CoreView.Labour l = c.labour();
        if (l == null || l.want() == null || !allowed(level) || time(level) > LEAVES || day(s.city)[1] >= WORK || dugToday(s.city) >= level.getGameRules().get(LIMIT)) return false;
        if (m.getHealth() * 2 < m.getMaxHealth()) return false;
        Want want = Want.of(l.want());
        if (want == Want.CLAY) {
            report.act("nowhere", s.city, "want", want.id()); // what there is nearby is for the others
            return false;
        }
        Search q = searches.get(s.city);
        if (q == null || q.want != want) {
            searches.put(s.city, new Search(s, want));
            return false;
        }
        if (!q.over) return false;
        searches.remove(s.city);
        if (q.found == null && q.tree == null) {
            report.act("nowhere", s.city, "want", want.id());
            return false;
        }
        if (q.found != null && !digs.contains(q.found)) digs.add(q.found);
        start(m, want, l.count(), l.grade(), Vec3.atBottomCenterOf(s.center), q.found, q.tree, q.road);
        return true;
    }

    Job start(GolemMob m, Want want, int need, int grade, Vec3 home, Dig dig, List<BlockPos> tree, List<Vec3> road) {
        Job j = new Job(m, want, need, grade, home, dig, tree, road);
        jobs.put(m.city, j);
        return j;
    }

    /** What this city's avatar is doing, or null. */
    Job job(int city) {
        return jobs.get(city);
    }

    List<Dig> digs() {
        return digs;
    }

    private Dig usable(int city, Want want) {
        Dig.Kind kind = want == Want.STONE ? Dig.Kind.QUARRY : Dig.Kind.MINE;
        digs.removeIf(d -> d.done && d.kind == Dig.Kind.QUARRY && d.city == city);
        for (Dig d : digs) if (d.city == city && d.kind == kind && !d.done) return d;
        return null;
    }

    /** Today's day, ticks and blocks. */
    private long[] day(int city) {
        long today = cities.clock() / 24_000;
        long[] d = days.computeIfAbsent(city, k -> new long[] {today, 0, 0});
        if (d[0] != today) {
            d[0] = today;
            d[1] = d[2] = 0;
        }
        return d;
    }

    private int dugToday(int city) {
        return (int) day(city)[2];
    }

    private void count(int city, int blocks) {
        day(city)[2] += blocks;
    }

    private static long time(ServerLevel level) {
        return Math.floorMod(level.getDefaultClockTime(), 24_000L);
    }

    private static boolean allowed(ServerLevel level) {
        return level.getGameRules().get(GameRules.MOB_GRIEFING) && level.getGameRules().get(LIMIT) > 0;
    }

    // ---- Every tick ----

    void tick(ServerLevel level, long now) {
        jobs.values().removeIf(j -> {
            if (!j.over) j.tick(level, time(level) > HOME || !allowed(level));
            return j.over;
        });
        for (Search q : searches.values()) q.look(level);
        if (now % 5 == 0) for (Site s : cities.sites()) {
            CoreView.City c = cities.view().cities().get(s.city);
            if (!s.ruin && c != null && c.labour() != null && cities.loaded(s.center, 16)) settle(level, s, c.labour());
        }
        if (now % 20 == 0) {
            made.forEach((city, n) -> {
                for (int k = 0; k < n.length; k++) if (n[k] > 0) report.act("dug", city, "dig", DIGS[k], "blocks", n[k]);
            });
            made.clear();
            if (known.size() > 4000) known.clear();
        }
    }

    /** Makes a few of the holes that are still owed. */
    private void settle(ServerLevel level, Site s, CoreView.Labour l) {
        if (jobs.containsKey(s.city)) return;
        for (int k = 0; k < DIGS.length; k++) {
            int[] done = made.get(s.city);
            int owed = l.owed().get(k) - (done == null ? 0 : done[k]);
            if (owed <= 0) continue;
            if (!allowed(level)) {
                made(s.city, k, owed); // no land changes here
                continue;
            }
            Want want = Want.values()[k == 2 ? 3 : k];
            Dig dig = k == 1 ? null : usable(s.city, want);
            List<BlockPos> tree = null;
            if (dig == null) {
                Search q = searches.computeIfAbsent(s.city, x -> new Search(s, want));
                if (q.want != want) searches.put(s.city, new Search(s, want));
                if (q.want != want || !q.over) return;
                searches.remove(s.city);
                if (q.found == null && q.tree == null) {
                    report.act("nowhere", s.city, "want", want.id());
                    made(s.city, k, owed);
                    return;
                }
                dig = q.found;
                tree = q.tree;
                if (dig != null && !digs.contains(dig)) digs.add(dig);
            }
            made(s.city, k, dig == null ? fell(level, tree) : dig(level, dig, want, Math.min(owed, BATCH)));
            return;
        }
    }

    private void made(int city, int k, int blocks) {
        if (blocks > 0) made.computeIfAbsent(city, x -> new int[DIGS.length])[k] += blocks;
    }

    private static boolean watched(ServerLevel level, BlockPos p) {
        return level.players().stream().anyMatch(x -> !x.isSpectator() && x.blockPosition().closerThan(p, UNSEEN));
    }

    /** Digs so many blocks at once, with nobody there. Returns how many. */
    int dig(ServerLevel level, Dig dig, Want want, int most) {
        int n = 0;
        for (int tries = 0; n < most && tries < most * 2 && !dig.done && !watched(level, dig.head()); tries++) {
            List<BlockPos> left = left(level, dig, want);
            if (left.isEmpty()) {
                dig.advance(level, depth(dig, want), p -> may(level, p));
                continue;
            }
            for (BlockPos p : left.subList(0, Math.min(left.size(), most - n))) {
                Dig.dam(level, p, left);
                level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                n++;
            }
        }
        return n;
    }

    private int fell(ServerLevel level, List<BlockPos> tree) {
        if (watched(level, tree.getFirst())) return 0;
        for (BlockPos p : tree) {
            BlockState s = level.getBlockState(p);
            if (!s.is(BlockTags.LOGS)) continue;
            level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            replant(level, p, s);
        }
        return tree.size();
    }

    private List<BlockPos> left(ServerLevel level, Dig dig, Want want) {
        return dig.left(level, depth(dig, want), p -> may(level, p));
    }

    private static int depth(Dig dig, Want want) {
        return want.depth(dig.way.getFirst().getY());
    }

    // ---- Tools ----

    /** A pickaxe, an axe and a shovel, as good as the city's smith makes them. */
    static ItemStack[] tools(int grade) {
        Item[] of = grade >= 3 ? new Item[] {Items.IRON_PICKAXE, Items.IRON_AXE, Items.IRON_SHOVEL}
                : grade == 2 ? new Item[] {Items.COPPER_PICKAXE, Items.COPPER_AXE, Items.COPPER_SHOVEL}
                : new Item[] {Items.STONE_PICKAXE, Items.STONE_AXE, Items.STONE_SHOVEL};
        return new ItemStack[] {new ItemStack(of[0]), new ItemStack(of[1]), new ItemStack(of[2])};
    }

    static ItemStack best(ItemStack[] tools, BlockState s) {
        ItemStack best = tools[0];
        for (ItemStack t : tools) if (t.getDestroySpeed(s) > best.getDestroySpeed(s)) best = t;
        return best;
    }

    /** Ticks a player standing on the ground takes for this block with this tool, by the game's own rule. */
    static int ticks(ServerLevel level, BlockPos p, BlockState s, ItemStack tool) {
        float hard = s.getDestroySpeed(level, p);
        if (hard <= 0 || s.liquid()) return 1;
        boolean fits = !s.requiresCorrectToolForDrops() || tool.isCorrectToolForDrops(s);
        return Math.max(1, (int) Math.ceil(1 / (tool.getDestroySpeed(s) / hard / (fits ? 30 : 100))));
    }

    /** What the city makes of it, or null if it is left lying. */
    private static Want kind(ItemStack i) {
        if (i.is(ItemTags.LOGS)) return Want.WOOD;
        if (i.is(Items.RAW_IRON)) return Want.IRON;
        if (i.is(Items.RAW_GOLD)) return Want.GOLD;
        if (i.is(Items.DIAMOND)) return Want.GEMS;
        return i.is(Items.COBBLESTONE) || i.is(Items.COBBLED_DEEPSLATE) || i.is(Items.ANDESITE) || i.is(Items.DIORITE) || i.is(Items.GRANITE) || i.is(Items.TUFF) ? Want.STONE : null;
    }

    // ---- Finding a place ----

    /** Whether it may dig here at all. */
    private boolean may(ServerLevel level, BlockPos p) {
        long now = level.getGameTime();
        // One answer does for a few blocks around.
        BlockPos key = new BlockPos(p.getX() >> 2, p.getY() >> 2, p.getZ() >> 2);
        long[] k = known.get(key);
        if (k == null || now - k[1] > 600 || now < k[1]) known.put(key, k = new long[] {free(level, p) ? 1 : 0, now});
        return k[0] == 1;
    }

    private boolean free(ServerLevel level, BlockPos p) {
        BlockPos spawn = level.getRespawnData().pos();
        int keep = Math.max(KEEP, level.getServer() instanceof DedicatedServer d ? d.spawnProtectionRadius() : 0) + 2;
        if (Math.abs(p.getX() - spawn.getX()) <= keep && Math.abs(p.getZ() - spawn.getZ()) <= keep) return false;
        if (!level.getWorldBorder().isWithinBounds(p)) return false;
        for (Pit pit : cities.pits()) if (Math.hypot(pit.center.getX() - p.getX(), pit.center.getZ() - p.getZ()) < KEEP + 8) return false;
        // Nor where people walk, and may lay a street one day. Deep down it does no harm.
        for (Site s : cities.sites()) {
            if (s.ruin || p.getY() < s.center.getY() - 12 || s.fromCenter(p.getX(), p.getZ()) > 2 * FAR) continue;
            for (Route r : s.routes.values()) for (int dx = -5; dx <= 5; dx += 2) for (int dz = -5; dz <= 5; dz += 2) if (r.passes(p.getX() + dx, p.getZ() + dz)) return false;
        }
        Predicate<BlockPos> ours = q -> ignored.test(q) || digs.stream().anyMatch(d -> d.left(q)) && level.getBlockState(q).is(Blocks.TORCH) && !Placed.is(level, q);
        return !pieces(level, p, 6) && !Placed.near(level, p, KEEP + 2, ours);
    }

    /** Whether a city has built anything within so many blocks: a street, a bridge or a long wall. */
    private boolean pieces(ServerLevel level, BlockPos at, int r) {
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-r, -r, -r), at.offset(r, r, r))) if (level.getBlockState(p).is(MiniContent.MINI_BLOCK) && !ignored.test(p)) return true;
        return false;
    }

    /** The foot of a hill with enough rock in it, or null. */
    Dig quarry(ServerLevel level, int city, BlockPos near) {
        int y = Ground.top(level, near.getX(), near.getZ());
        if (y == Ground.NONE) return null;
        BlockPos p = near.atY(y);
        if (!Pit.natural(level.getBlockState(p.below())) || !Ground.clear(level, p.getX(), y, p.getZ(), 2)) return null;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos in = p.relative(d, 6);
            if (!Ground.loaded(level, in.getX(), in.getZ())) continue;
            int up = Ground.top(level, in.getX(), in.getZ());
            if (up == Ground.NONE || up < y + Dig.HIGH + 1) continue;
            int rock = 0, all = 0;
            boolean land = true;
            for (int deep = 1; deep <= 10 && land; deep++) {
                for (int side = -Dig.SIDE; side <= Dig.SIDE; side += 2) {
                    BlockPos q = p.relative(d, deep).relative(d.getClockWise(), side).above(deep % Dig.HIGH);
                    if (!Ground.loaded(level, q.getX(), q.getZ())) return null;
                    BlockState s = level.getBlockState(q);
                    land &= Dig.diggable(s) && !s.liquid();
                    if (s.is(BlockTags.BASE_STONE_OVERWORLD)) rock++;
                    all++;
                }
            }
            if (land && rock * 2 >= all && may(level, p) && may(level, p.relative(d, 10))) return new Dig(city, Dig.Kind.QUARRY, d, p);
        }
        return null;
    }

    /** Level ground to start a stair from, or null. If a cave nearby has ore lying open, it makes for that. */
    Dig mine(ServerLevel level, int city, BlockPos near) {
        int y = Ground.top(level, near.getX(), near.getZ());
        if (y == Ground.NONE || y < level.getSeaLevel()) return null;
        BlockPos p = near.atY(y);
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos q = p.relative(d, 3);
            if (!Ground.loaded(level, q.getX(), q.getZ())) return null;
            int there = Ground.top(level, q.getX(), q.getZ());
            if (there == Ground.NONE || Math.abs(there - y) > 1) return null;
        }
        if (!Pit.natural(level.getBlockState(p.below())) || !Ground.clear(level, p.getX(), y, p.getZ(), 2) || !may(level, p) || !may(level, p.below(24))) return null;
        return new Dig(city, Dig.Kind.MINE, Direction.EAST, p);
    }

    /** All the logs of a tree here that can be reached from the ground, the lowest first, or null. */
    List<BlockPos> tree(ServerLevel level, BlockPos near) {
        int y = Ground.top(level, near.getX(), near.getZ());
        if (y == Ground.NONE) return null;
        Trees.Tree t = Trees.look(level, near.atY(y));
        if (t == null || t.wide() > 1 || t.height() > 6) return null;
        // Some have branches, and none of those may be left hanging.
        List<BlockPos> logs = new ArrayList<>(List.of(t.pos()));
        for (int i = 0; i < logs.size(); i++) {
            BlockPos at = logs.get(i);
            for (BlockPos q : BlockPos.betweenClosed(at.offset(-1, 0, -1), at.offset(1, 1, 1))) {
                if (!level.getBlockState(q).is(BlockTags.LOGS) || logs.contains(q)) continue;
                if (q.getY() > y + 5 || Math.abs(q.getX() - near.getX()) > 2 || Math.abs(q.getZ() - near.getZ()) > 2) return null;
                logs.add(q.immutable());
            }
        }
        return may(level, t.pos()) ? logs : null;
    }

    /** A tree for a tree. */
    private static void replant(ServerLevel level, BlockPos p, BlockState log) {
        Block young = log.is(Blocks.OAK_LOG) ? Blocks.OAK_SAPLING : log.is(Blocks.BIRCH_LOG) ? Blocks.BIRCH_SAPLING : log.is(Blocks.SPRUCE_LOG) ? Blocks.SPRUCE_SAPLING
                : log.is(Blocks.JUNGLE_LOG) ? Blocks.JUNGLE_SAPLING : log.is(Blocks.ACACIA_LOG) ? Blocks.ACACIA_SAPLING : log.is(Blocks.CHERRY_LOG) ? Blocks.CHERRY_SAPLING : null;
        if (young != null && level.getBlockState(p).isAir() && young.defaultBlockState().canSurvive(level, p)) level.setBlock(p, young.defaultBlockState(), Block.UPDATE_ALL);
    }
}

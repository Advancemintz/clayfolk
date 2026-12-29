package dev.clayfolk.city;

import com.google.gson.JsonObject;
import dev.clayfolk.folk.GolemMob;
import dev.clayfolk.folk.Shoulders;
import dev.clayfolk.folk.SoldierMob;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Acts out a raid on a walled city, which the core has already decided. The
 * raiders break a gate or some of the wall, climb it, shoot at it or blow it up,
 * or are let in by a trick. If they
 * are to lose, the wall holds and the defenders come out to them.
 */
final class Siege {
    static final int RAIDERS = -2;
    private static final int LAST = 1200, BATTER = 120, ROLL = 170, PAUSE = 80, ENTER = 300;
    /** Health of those who are to win and to lose. Fighting through a gap is hard, so the difference is large. */
    private static final int STRONG = 40, WEAK = 3, EVEN = 16;
    /** How long they fight before those who lose heart give in. */
    private static final int YIELD = 160;
    /** How far the horse or the guests get before they show what they are. */
    private static final double INSIDE = 6;
    /** Whoever is this far from any part of the wall, on the inside, has got in. */
    private static final double DEEP = 3;

    private enum Stage { TRICK, BATTER, CLIMB, FIGHT }

    /** How long a catapult takes for each stone, how long the stone flies, and when a ballista answers. */
    private static final int LOAD = 45, FLY = 18, ANSWER = 50;
    /** How long one of them takes to get over the wall, and how soon the next one follows. */
    private static final int CLIMB = 34, NEXT = 9;
    private static final int FUSERS = 4;

    private final Cities cities;
    private final Director director;
    private final Site site;
    private final Ring ring;
    /** The columns they go for. */
    private final List<Integer> aim;
    private final Vec3 gate, out;
    private final int faction, us;
    private final String way;
    private final boolean won, fooled, yielded;
    private final JsonObject news;
    private final List<SoldierMob> theirs = new ArrayList<>(), ours = new ArrayList<>();
    private final List<GolemMob> home = new ArrayList<>();
    private final int them;
    private final Host host;
    /** What they ride, and those who do. */
    private final List<Critter> mounts;
    private Riders riders;
    private GolemMob big;
    private Rig horse, engine, ballista;
    private final List<SoldierMob> fusers = new ArrayList<>();
    /** How many of them get to the wall. The rest are shot on the way. */
    private int through;
    private final List<Shot> shots = new ArrayList<>();
    private final boolean wrecked;
    private Stage stage;
    private long since, began, cleared;

    private Siege(Cities cities, Director director, Site s, Ring ring, List<Integer> aim, int faction, String way, boolean won, boolean fooled, JsonObject n, Host host, List<Critter> mounts) {
        this.cities = cities;
        this.director = director;
        this.site = s;
        this.ring = ring;
        this.aim = aim;
        this.faction = faction;
        this.way = way;
        this.won = won;
        this.fooled = fooled;
        this.news = n;
        this.host = host;
        this.mounts = mounts;
        wrecked = n.has("wrecked") && n.get("wrecked").getAsBoolean();
        yielded = n.has("yielded") && n.get("yielded").getAsBoolean();
        gate = middle(ring, aim);
        out = ring.out(aim, s.center);
        them = Math.clamp(n.get("attackers").getAsInt(), 2, 6);
        us = Math.clamp(n.get("defenders").getAsInt(), 2, 6);
    }

    static Vec3 middle(Ring ring, List<Integer> columns) {
        Vec3 sum = Vec3.ZERO;
        for (int i : columns) sum = sum.add(Vec3.atBottomCenterOf(ring.columns.get(i).pos()));
        return sum.scale(1.0 / columns.size());
    }

    /** Starts one at the gate of {@code ring} nearest to where they come from. Null if there is no good gate to go for. */
    static Siege lay(Cities cities, Director director, Site s, Ring ring, int faction, Vec3 came, String way, boolean won, boolean fooled, JsonObject n) {
        return lay(cities, director, s, ring, faction, came, way, won, fooled, n, null);
    }

    /** The same by an army that has stood outside already, if {@code host} is not null. */
    static Siege lay(Cities cities, Director director, Site s, Ring ring, int faction, Vec3 came, String way, boolean won, boolean fooled, JsonObject n, Host host) {
        return lay(cities, director, s, ring, faction, came, way, won, fooled, n, host, List.of());
    }

    /** The same with some of them on {@code mounts}. */
    static Siege lay(Cities cities, Director director, Site s, Ring ring, int faction, Vec3 came, String way, boolean won, boolean fooled, JsonObject n, Host host, List<Critter> mounts) {
        ServerLevel level = cities.level();
        List<Integer> best = gate(level, s, ring, toward(level, s, came));
        if (best == null) return null;
        if (!way.equals("gate") && !way.equals("gift") && !way.equals("guests")) {
            List<Integer> soft = beside(level, s, ring, best);
            if (soft != null) best = soft;
        }
        Siege x = new Siege(cities, director, s, ring, List.copyOf(best), faction, way, won, fooled, n, host, mounts);
        x.begin(level);
        return x;
    }

    /** The way they come from, seen from the fire. */
    static Vec3 toward(ServerLevel level, Site s, Vec3 came) {
        double a = level.getRandom().nextDouble() * Math.PI * 2;
        return came == null ? new Vec3(Math.cos(a), 0, Math.sin(a)) : came.subtract(Vec3.atBottomCenterOf(s.center)).multiply(1, 0, 1).normalize();
    }

    /** The whole gate that faces most that way, with room before and behind it, or null. */
    static List<Integer> gate(ServerLevel level, Site s, Ring ring, Vec3 to) {
        List<Integer> best = null;
        double most = -2;
        for (Ring.Gate g : ring.gates()) {
            Vec3 at = middle(ring, g.columns), out = ring.out(g.columns, s.center);
            double facing = out.dot(to);
            if (facing <= most || g.columns.size() > 6) continue;
            if (!g.columns.stream().allMatch(i -> ring.up(i) && Wall.isGate(level.getBlockState(ring.columns.get(i).pos())))) continue;
            // It is seldom round, so what is a few steps out of one gate may be inside again.
            if (!sides(ring, at, out)) continue;
            if (!open(level, at, out, 2) || !open(level, at, out, 5) || !open(level, at, out, 8) || !open(level, at, out, -3) || !open(level, at, out, -INSIDE)) continue;
            most = facing;
            best = g.columns;
        }
        return best;
    }

    /** Whether those who come would stand outside the wall, and those who meet them inside. */
    static boolean sides(Ring ring, Vec3 at, Vec3 out) {
        for (double far : new double[] {2, 4.5, 8}) if (ring.inside(at.x + out.x * far, at.z + out.z * far)) return false;
        for (double far : new double[] {2, 3.5, INSIDE}) if (!ring.inside(at.x - out.x * far, at.z - out.z * far)) return false;
        return true;
    }

    /** Two plain columns a little way along from a gate. */
    private static List<Integer> beside(ServerLevel level, Site s, Ring ring, List<Integer> gate) {
        int n = ring.columns.size();
        for (int k = 5; k < 12; k++) {
            for (int i : new int[] {gate.getLast() + k, gate.getFirst() - k}) {
                List<Integer> two = List.of(Math.floorMod(i, n), Math.floorMod(i + 1, n));
                boolean plain = two.stream().allMatch(j -> {
                    Wall.Column c = ring.columns.get(j);
                    return ring.up(j) && !c.gate() && !c.tower() && dev.clayfolk.mini.MiniBlock.part(level.getBlockState(c.pos())) == dev.clayfolk.mini.MiniBlock.Part.WALL;
                });
                Vec3 at = middle(ring, two), out = ring.out(two, s.center);
                // Those who get through have to be inside.
                Vec3 in = at.add(out.scale(-1.6)), foot = at.add(out.scale(1.1));
                if (plain && ring.inside(in.x, in.z) && !ring.inside(foot.x, foot.z) && open(level, at, out, 2) && open(level, at, out, 5) && open(level, at, out, -3)) return two;
            }
        }
        return null;
    }

    /** Whether someone could stand this far outside. */
    static boolean open(ServerLevel level, Vec3 at, Vec3 out, double far) {
        Vec3 p = at.add(out.scale(far));
        int x = (int) Math.floor(p.x), z = (int) Math.floor(p.z);
        if (!Ground.loaded(level, x, z)) return false;
        int y = Ground.top(level, x, z);
        return y != Ground.NONE && Math.abs(y - at.y) <= 4 && (far < 0 || Ground.clear(level, x, y, z, 2));
    }

    /** A spot {@code far} outside the gate and {@code side} along it, on the ground. */
    private Vec3 spot(double far, double side) {
        return spot(cities.level(), gate, out, far, side);
    }

    static Vec3 spot(ServerLevel level, Vec3 gate, Vec3 out, double far, double side) {
        return onGround(level, gate.add(out.scale(far)).add(-out.z * side, 0, out.x * side), gate.y);
    }

    static Vec3 onGround(ServerLevel level, Vec3 p, double otherwise) {
        int y = Ground.top(level, (int) Math.floor(p.x), (int) Math.floor(p.z));
        return new Vec3(p.x, y == Ground.NONE ? otherwise : y, p.z);
    }

    static double row(int i) {
        return (i % 3 - 1) * 0.8;
    }

    // ---- The play ----

    private void begin(ServerLevel level) {
        site.siege = true;
        began = since = level.getGameTime();
        cities.near(site, 96, Component.translatable("message.clayfolk.siege_" + way, site.name()));
        switch (way) {
            case "gift" -> {
                stage = Stage.TRICK;
                horse = Rig.horse(level, spot(4.5, 0), out.reverse());
            }
            case "guests" -> {
                stage = Stage.TRICK;
                raiders(8);
                for (SoldierMob m : theirs) {
                    m.arm(false);
                    m.setBubble(new ItemStack(Items.POPPY));
                    if (fooled) m.guestOf = site.faction;
                }
                walk(theirs, fooled ? -INSIDE : 1.6);
            }
            default -> {
                raiders(8);
                bring(level);
                assault(level);
            }
        }
    }

    private void raiders(double far) {
        if (host != null) {
            enlist(host.army(), theirs, them + 3, yielded ? EVEN : won ? STRONG : WEAK);
            big = host.big();
            host.park();
        }
        for (int i = theirs.size(); i < them; i++) {
            SoldierMob m = director.fighter(spot(far + i / 3, row(i)), faction, Troops.role(Troops.side(news, 0), i), yielded ? EVEN : won ? STRONG : WEAK, RAIDERS, LAST);
            if (m == null) continue;
            m.holds = true;
            theirs.add(m);
        }
        if (big == null) big = director.giant(spot(Math.max(far, 0) + 2.5, 0), faction, news.getAsJsonArray("attacking_golems"), won, RAIDERS);
    }

    /** Those who stood there already fight on. Too many would only get in each other's way. */
    private void enlist(List<SoldierMob> from, List<SoldierMob> side, int most, int health) {
        for (SoldierMob m : from) {
            if (!m.isAlive()) continue;
            if (m.role == SoldierMob.Role.FUSER) {
                m.discard(); // the news says how many there are
                continue;
            }
            if (side.size() >= most) m.discard();
            else side.add(director.ready(m, health, LAST));
        }
    }

    /** Whatever they made for this wall, and those who are to blow it up. */
    private void bring(ServerLevel level) {
        boolean far = way.equals("catapult");
        if (far) engine = Rig.catapult(level, spot(8, 2.2), gate.subtract(spot(8, 2.2)).multiply(1, 0, 1).normalize());
        if (way.equals("ladder")) engine = Rig.ladder(level, spot(5, -1.6), out.reverse(), Math.hypot(0.55, high()) + 0.2);
        if (engine != null && ring.tier >= Wall.STONE) {
            // From the nearest tower, if there is one in reach.
            ring.columns.stream().filter(c -> c.tower() && site.walls().contains(ring)).map(c -> Vec3.atBottomCenterOf(c.pos()).multiply(1, 0, 1).add(0, Wall.top(ring.tier, c), 0))
                    .min(Comparator.comparingDouble(t -> t.distanceToSqr(gate))).filter(t -> t.distanceTo(gate) < 24)
                    .ifPresent(t -> ballista = Rig.ballista(level, t, engine.at.subtract(t).multiply(1, 0, 1).normalize()));
        }
        int all = news.has("fusers") ? news.get("fusers").getAsInt() : 0, show = Math.min(all, FUSERS);
        for (int i = 0; i < show; i++) {
            SoldierMob m = director.fighter(spot(9.5 + i, row(i)), faction, SoldierMob.Role.FUSER, 3, RAIDERS, LAST);
            if (m == null) continue;
            m.holds = true;
            m.post = spot(0.9, row(i) * 0.4);
            fusers.add(m);
        }
        through = all == 0 ? 0 : (news.get("through").getAsInt() * show + all - 1) / all;
    }

    /** From the foot of the wall to its top. */
    private double high() {
        return aim.stream().mapToDouble(i -> Wall.top(ring.tier, ring.columns.get(i))).max().orElse(gate.y + 1) - spot(0.9, 0).y;
    }

    private void defenders() {
        if (host != null) enlist(host.guards(), ours, us, yielded ? EVEN : won ? WEAK : STRONG);
        for (int i = ours.size(); i < us; i++) {
            SoldierMob m = director.fighter(spot(-3.5 - i / 3, row(i)), site.faction, Troops.role(Troops.side(news, 1), i), yielded ? EVEN : won ? WEAK : STRONG, site.city, LAST);
            if (m == null) continue;
            m.holds = true;
            ours.add(m);
        }
        walk(ours, -2.5);
        home.addAll(director.golemsOf(site));
        if (home.isEmpty()) {
            GolemMob one = director.giant(spot(-5.5, 0), site.faction, news.getAsJsonArray("defending_golems"), !won, site.city);
            if (one != null) home.add(one);
        }
    }

    private void walk(List<SoldierMob> who, double far) {
        for (int i = 0; i < who.size(); i++) who.get(i).post = spot(far + Math.signum(far) * (i / 3) * 0.8, row(i));
    }

    private void go(ServerLevel level, Stage to) {
        stage = to;
        since = level.getGameTime();
    }

    private void assault(ServerLevel level) {
        go(level, Stage.BATTER);
        director.horn(site, 1.4f);
        defenders();
        riders = new Riders(level, theirs, mounts, way.equals("ladder"));
        for (int i = 0; i < theirs.size(); i++) {
            SoldierMob m = theirs.get(i);
            m.setBubble(ItemStack.EMPTY);
            m.arm(true);
            if (m.role == SoldierMob.Role.ARCHER) {
                m.post = spot(5, row(i));
                continue;
            }
            if (riders.has(m)) {
                m.post = spot(4.5, i % 2 == 0 ? 2 : -2);
                continue;
            }
            // Out of the way of stones and blasts, or by the ladder.
            boolean waits = engine != null && !way.equals("ladder") || way.equals("fuse") && !fusers.isEmpty();
            if (waits) m.post = spot(4.5 + i / 3, row(i));
            else if (engine != null) m.post = spot(1.6 + i / 3 * 0.7, row(i) * 0.8);
            else batter(m, i);
        }
        if (big != null) big.post = spot(2.5, engine != null || !fusers.isEmpty() ? -3 : 0);
    }

    private void batter(SoldierMob m, int i) {
        m.post = spot(1.1, row(i) * 0.8);
        m.batter = ring.columns.get(aim.get(i % aim.size())).pos();
    }

    /** What engines and fusers do before anyone crosses swords. {@code t} counts from the start of the assault. */
    private void work(ServerLevel level, long t) {
        shots.removeIf(x -> !x.tick());
        if (ballista != null && engine != null && t == ANSWER) {
            Vec3 to = engine.at.add(0, 0.4, 0).add(wrecked ? Vec3.ZERO : out.scale(1.5));
            level.playSound(null, BlockPos.containing(ballista.at), SoundEvents.CROSSBOW_SHOOT, SoundSource.HOSTILE, 1, 0.6f);
            shots.add(new Shot(level, Blocks.SPRUCE_PLANKS, new Vector3f(0.7f, 0.07f, 0.07f), ballista.at.add(0, 0.4, 0), to, 0.4, 8, () -> {
                level.playSound(null, BlockPos.containing(to), SoundEvents.ARROW_HIT, SoundSource.HOSTILE, 1, 0.6f);
                if (wrecked) wreck();
            }));
        } else if (wrecked && ballista == null && t == ANSWER) wreck();
        if (engine != null && way.equals("ladder")) {
            // Carried up to the wall, then put against it.
            if (t < 60) engine.move(spot(5 - t / 60.0 * 4.1, -1.6 + t / 60.0 * 1.6));
            if (t == 60) engine.lean(Math.atan2(0.55, high()), 12);
            if (t == BATTER && !won && !yielded) engine.lean(-1.4, 16); // pushed off
        }
        if (engine != null && way.equals("catapult")) {
            long step = t % LOAD;
            if (step == 5) engine.lean(0, 25);
            if (step == 0 && t > 0 && t <= BATTER + 20) {
                engine.lean(1.35, 4);
                int column = aim.get((int) (t / LOAD) % aim.size());
                Wall.Column c = ring.columns.get(column);
                Vec3 to = Vec3.atBottomCenterOf(c.pos()).add(0, 0.7, 0);
                level.playSound(null, BlockPos.containing(engine.at), SoundEvents.CROSSBOW_SHOOT, SoundSource.HOSTILE, 1, 0.5f);
                shots.add(new Shot(level, Blocks.COBBLESTONE, new Vector3f(0.24f), engine.at.add(0, 1.3, 0), to, 2.2, FLY, () -> {
                    level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.COBBLESTONE.defaultBlockState()), to.x, to.y, to.z, 30, 0.2, 0.2, 0.2, 0.1);
                    level.playSound(null, BlockPos.containing(to), SoundEvents.MACE_SMASH_GROUND, SoundSource.HOSTILE, 1, 0.6f);
                }));
            }
        }
        for (SoldierMob m : List.copyOf(fusers)) {
            if (!m.isAlive()) {
                fusers.remove(m);
                continue;
            }
            double left = m.position().distanceTo(m.post);
            if (fusers.indexOf(m) >= through && left < 5) {
                m.fizzle(level);
                fusers.remove(m);
            } else if (left < 0.9 || t > BATTER + 30) {
                m.blow(level);
                fusers.remove(m);
                through--;
            }
        }
    }

    /** Shot to pieces from the wall. They go on by hand. */
    private void wreck() {
        engine.burst();
        engine = null;
        for (int i = 0; i < theirs.size(); i++) if (theirs.get(i).role != SoldierMob.Role.ARCHER && !riders.has(theirs.get(i))) batter(theirs.get(i), i);
    }

    /** Over the wall one by one, up the ladder and down the other side. */
    private void climb(ServerLevel level, long t) {
        Vec3 foot = spot(0.75, 0), top = new Vec3(gate.x, foot.y + high(), gate.z);
        boolean busy = false;
        for (int i = 0; i < theirs.size(); i++) {
            SoldierMob m = theirs.get(i);
            long at = t - (long) i * NEXT;
            if (!m.isAlive() || at >= CLIMB || riders.has(m)) continue;
            busy = true;
            if (at < 0) continue;
            Vec3 down = spot(-1.4 - i / 3 * 0.8, row(i));
            m.setNoAi(at < CLIMB - 1);
            m.fallDistance = 0;
            double f = at / (double) CLIMB;
            Vec3 p = f < 0.6 ? foot.lerp(top, f / 0.6) : top.lerp(down, (f - 0.6) / 0.4).add(0, Math.sin((f - 0.6) / 0.4 * Math.PI) * 0.4, 0);
            if (at == CLIMB - 1) {
                p = down;
                m.post = down;
            }
            float yaw = (float) Math.toDegrees(Math.atan2(out.x, -out.z));
            m.snapTo(p.x, p.y, p.z, yaw, 0);
            m.yBodyRot = m.yHeadRot = yaw;
            if (at % 8 == 0 && f < 0.6) level.playSound(null, BlockPos.containing(p), SoundEvents.PAINTING_PLACE, SoundSource.HOSTILE, 0.4f, 1.5f);
        }
        if (!busy) fight(level);
    }

    private void fight(ServerLevel level) {
        go(level, Stage.FIGHT);
        for (SoldierMob m : theirs) {
            m.batter = null;
            m.guestOf = won || yielded ? site.faction : -1; // once inside, they can open any gate
            m.setBubble(ItemStack.EMPTY);
            m.arm(true);
        }
        List<LivingEntity> prey = new ArrayList<>(home), targets = new ArrayList<>(theirs);
        prey.addAll(ours);
        if (big != null) {
            targets.addFirst(big);
            if (won) big.guestOf = site.faction;
            big.fight(prey, 600);
        }
        home.forEach(m -> m.fight(targets, 600));
        // Only on the side that wins, or nobody on foot could get at the last ones up there.
        if (won) Shoulders.board(big, theirs);
        else if (!yielded) home.forEach(m -> Shoulders.board(m, ours));
        match();
        if (riders != null) riders.cross(level, this::over, won || yielded);
        director.tellRaid(site, news);
    }

    private boolean close(Vec3 at, double by) {
        return ring.columns.stream().anyMatch(c -> Vec3.atBottomCenterOf(c.pos()).subtract(at).horizontalDistance() < by);
    }

    /** The foot of the wall outside, its top, and the ground inside, for someone this far to the side. */
    private Vec3[] over(double side) {
        Vec3 foot = spot(1.1, side), in = spot(-1.6, side);
        // Where the wall has a step, that can be right behind the next piece of it.
        for (double deep = 2.1; deep < 3.5 && close(in, 1.3); deep += 0.5) in = spot(-deep, side);
        Vec3 top = gate.add(-out.z * side, 0, out.x * side);
        return new Vec3[] {foot, new Vec3(top.x, spot(0.9, 0).y + high() + 0.1, top.z), in};
    }

    /** Everyone without an opponent takes the nearest. */
    private void match() {
        for (int k = 0; k < 2; k++) {
            List<SoldierMob> foes = k == 0 ? ours : theirs;
            for (SoldierMob m : k == 0 ? theirs : ours) {
                if (m.isFighting() || !m.isAlive()) continue;
                foes.stream().filter(LivingEntity::isAlive).min(Comparator.comparingDouble(m::distanceToSqr)).ifPresent(m::fight);
            }
        }
    }

    /** False once it is over. */
    boolean tick(ServerLevel level) {
        long now = level.getGameTime(), t = now - since;
        if (site.ruin || !site.walls().contains(ring) || now - began > LAST || t > 200 && level.players().stream().noneMatch(p -> site.distanceTo(p.getX(), p.getZ()) < 128)) {
            end();
            return false;
        }
        switch (stage) {
            case TRICK -> {
                if (horse != null) horse(level, t);
                else guests(level, t);
            }
            case BATTER -> {
                work(level, t);
                if (engine != null && way.equals("ladder") && t >= BATTER && (won || yielded)) {
                    for (SoldierMob m : theirs) m.guestOf = site.faction;
                    go(level, Stage.CLIMB);
                    return true;
                }
                boolean blown = way.equals("fuse") && fusers.isEmpty() && t > 40;
                if (!blown && t < BATTER + 40 && !(t >= BATTER && theirs.stream().anyMatch(m -> m.batter != null && m.distanceToSqr(m.post) < 2.5))) return true;
                if (won || yielded) {
                    level.playSound(null, BlockPos.containing(gate), SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.HOSTILE, 0.7f, 1.2f);
                    for (int i : aim) {
                        Wall.smash(level, ring.tier, ring.columns.get(i));
                        // The core has taken this off already.
                        ring.gaps.add(i);
                    }
                }
                fight(level);
            }
            case CLIMB -> climb(level, t);
            case FIGHT -> {
                if (riders != null) riders.tick(level);
                shots.removeIf(x -> !x.tick());
                if (now % 10 == 0) match();
                if (yielded && t > YIELD) {
                    end();
                    return false;
                }
                boolean lost = theirs.stream().noneMatch(LivingEntity::isAlive);
                if (t <= 20 || !lost && ours.stream().anyMatch(LivingEntity::isAlive)) return true;
                // If the defenders fell in front of the wall, the winners still have to go in.
                if (won && !lost && theirs.stream().noneMatch(m -> m.isAlive() && ring.inside(m.getX(), m.getZ()) && !close(m.position(), DEEP))) {
                    if (cleared == 0) cleared = now;
                    walk(theirs, -INSIDE);
                    if (now - cleared < ENTER) return true;
                }
                end();
                return false;
            }
        }
        return true;
    }

    private void guests(ServerLevel level, long t) {
        if (!fooled) {
            if (t > PAUSE + 60) {
                cities.near(site, 96, Component.translatable("message.clayfolk.siege_seen", site.name()));
                assault(level);
            }
            return;
        }
        long in = theirs.stream().filter(m -> m.isAlive() && m.distanceToSqr(m.post) < 2.5).count();
        if (in * 2 < theirs.size() && t < 400) return;
        defenders();
        fight(level);
    }

    private void horse(ServerLevel level, long t) {
        if (t < PAUSE) return;
        if (fooled && t < PAUSE + ROLL) {
            // In through the gate, which opens for it.
            double f = (t - PAUSE) / (double) ROLL;
            Vec3 at = spot(4.5 - f * (4.5 + INSIDE), 0);
            horse.move(at);
            site.cart = at;
            if (t % 20 == 0) level.playSound(null, BlockPos.containing(at), SoundEvents.PAINTING_PLACE, SoundSource.NEUTRAL, 0.6f, 0.7f);
            return;
        }
        Vec3 at = horse.at;
        horse.burst();
        horse = null;
        site.cart = null;
        double far = fooled ? -INSIDE : 4.5;
        for (int i = 0; i < them; i++) {
            SoldierMob m = director.fighter(spot(far, row(i) * 0.6), faction, Troops.role(Troops.side(news, 0), i), won ? STRONG : WEAK, RAIDERS, LAST);
            if (m == null) continue;
            m.holds = true;
            theirs.add(m);
        }
        if (!fooled) big = director.giant(spot(8, 0), faction, news.getAsJsonArray("attacking_golems"), won, RAIDERS);
        if (fooled) {
            defenders();
            fight(level);
        } else {
            cities.near(site, 96, Component.translatable("message.clayfolk.siege_seen", site.name()));
            assault(level);
        }
    }

    /** Whether this giant is only standing about because its fight has not begun. */
    boolean waiting(GolemMob m) {
        return stage != Stage.FIGHT && (m == big || home.contains(m));
    }

    void end() {
        site.siege = false;
        site.cart = null;
        for (Rig r : new Rig[] {horse, engine, ballista}) if (r != null) r.gone();
        horse = engine = ballista = null;
        shots.forEach(Shot::gone);
        shots.clear();
        fusers.forEach(SoldierMob::discard);
        if (riders != null) riders.stop();
        theirs.forEach(m -> m.setNoAi(false));
        // The show is over for whoever is left.
        for (SoldierMob m : theirs) {
            m.post = null;
            m.batter = null;
            m.holds = false;
        }
        for (SoldierMob m : ours) if (m.isAlive()) m.goHome();
    }
}

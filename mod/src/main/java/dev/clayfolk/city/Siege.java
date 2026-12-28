package dev.clayfolk.city;

import com.google.gson.JsonObject;
import com.mojang.math.Transformation;
import dev.clayfolk.folk.GolemMob;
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
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Acts out a raid on a walled city, which the core has already decided. The
 * raiders break a gate or some of the wall, or are let in by a trick. If they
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

    private enum Stage { TRICK, BATTER, FIGHT }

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
    private GolemMob big;
    private Horse horse;
    private Stage stage;
    private long since, began, cleared;

    private Siege(Cities cities, Director director, Site s, Ring ring, List<Integer> aim, int faction, String way, boolean won, boolean fooled, JsonObject n, Host host) {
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
        yielded = n.has("yielded") && n.get("yielded").getAsBoolean();
        gate = middle(ring, aim);
        out = away(s, gate);
        them = Math.clamp(n.get("attackers").getAsInt(), 2, 6);
        us = Math.clamp(n.get("defenders").getAsInt(), 2, 6);
    }

    static Vec3 middle(Ring ring, List<Integer> columns) {
        Vec3 sum = Vec3.ZERO;
        for (int i : columns) sum = sum.add(Vec3.atBottomCenterOf(ring.columns.get(i).pos()));
        return sum.scale(1.0 / columns.size());
    }

    static Vec3 away(Site s, Vec3 from) {
        return from.subtract(Vec3.atBottomCenterOf(s.center)).multiply(1, 0, 1).normalize();
    }

    /** Starts one at the gate of {@code ring} nearest to where they come from. Null if there is no good gate to go for. */
    static Siege lay(Cities cities, Director director, Site s, Ring ring, int faction, Vec3 came, String way, boolean won, boolean fooled, JsonObject n) {
        return lay(cities, director, s, ring, faction, came, way, won, fooled, n, null);
    }

    /** The same by an army that has stood outside already, if {@code host} is not null. */
    static Siege lay(Cities cities, Director director, Site s, Ring ring, int faction, Vec3 came, String way, boolean won, boolean fooled, JsonObject n, Host host) {
        ServerLevel level = cities.level();
        List<Integer> best = gate(level, s, ring, toward(level, s, came));
        if (best == null) return null;
        if (way.equals("wall")) {
            List<Integer> soft = beside(level, s, ring, best);
            if (soft != null) best = soft;
        }
        Siege x = new Siege(cities, director, s, ring, List.copyOf(best), faction, way, won, fooled, n, host);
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
            Vec3 at = middle(ring, g.columns), out = away(s, at);
            double facing = out.dot(to);
            if (facing <= most || g.columns.size() > 6) continue;
            if (!g.columns.stream().allMatch(i -> ring.up(i) && Wall.isGate(level.getBlockState(ring.columns.get(i).pos())))) continue;
            if (!open(level, at, out, 2) || !open(level, at, out, 5) || !open(level, at, out, 8) || !open(level, at, out, -3) || !open(level, at, out, -INSIDE)) continue;
            most = facing;
            best = g.columns;
        }
        return best;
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
                Vec3 at = middle(ring, two), out = away(s, at);
                if (plain && open(level, at, out, 2) && open(level, at, out, 5) && open(level, at, out, -3)) return two;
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
        Vec3 p = gate.add(out.scale(far)).add(-out.z * side, 0, out.x * side);
        int y = Ground.top(level, (int) Math.floor(p.x), (int) Math.floor(p.z));
        return new Vec3(p.x, y == Ground.NONE ? gate.y : y, p.z);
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
                horse = new Horse(level, spot(4.5, 0), out);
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
                assault(level);
            }
        }
    }

    private void raiders(double far) {
        if (host != null) {
            enlist(host.army(), theirs, them + 3, yielded ? EVEN : won ? STRONG : WEAK);
            big = host.big();
        }
        for (int i = theirs.size(); i < them; i++) {
            SoldierMob m = director.fighter(spot(far + i / 3, row(i)), faction, i, yielded ? EVEN : won ? STRONG : WEAK, RAIDERS, LAST);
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
            if (side.size() >= most) m.discard();
            else side.add(director.ready(m, health, LAST));
        }
    }

    private void defenders() {
        if (host != null) enlist(host.guards(), ours, us, yielded ? EVEN : won ? WEAK : STRONG);
        for (int i = ours.size(); i < us; i++) {
            SoldierMob m = director.fighter(spot(-3.5 - i / 3, row(i)), site.faction, i, yielded ? EVEN : won ? WEAK : STRONG, site.city, LAST);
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
        for (int i = 0; i < theirs.size(); i++) {
            SoldierMob m = theirs.get(i);
            m.setBubble(ItemStack.EMPTY);
            m.arm(true);
            if (m.role == SoldierMob.Role.ARCHER) {
                m.post = spot(5, row(i));
                continue;
            }
            m.post = spot(1.1, row(i) * 0.8);
            m.batter = ring.columns.get(aim.get(i % aim.size())).pos();
        }
        if (big != null) big.post = spot(2.5, 0);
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
        match();
        director.tellRaid(site, news);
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
                if (t < BATTER + 40 && !(t >= BATTER && theirs.stream().anyMatch(m -> m.batter != null && m.distanceToSqr(m.post) < 2.5))) return true;
                if (won || yielded) {
                    level.playSound(null, BlockPos.containing(gate), SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.HOSTILE, 0.7f, 1.2f);
                    for (int i : aim) Wall.smash(level, ring.tier, ring.columns.get(i));
                }
                fight(level);
            }
            case FIGHT -> {
                if (now % 10 == 0) match();
                if (yielded && t > YIELD) {
                    end();
                    return false;
                }
                boolean lost = theirs.stream().noneMatch(LivingEntity::isAlive);
                if (t <= 20 || !lost && ours.stream().anyMatch(LivingEntity::isAlive)) return true;
                // If the defenders fell in front of the wall, the winners still have to go in.
                if (won && !lost && theirs.stream().noneMatch(m -> m.isAlive() && site.fromCenter(m.getX(), m.getZ()) < ring.radius - 4)) {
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
        horse.burst(level);
        horse = null;
        site.cart = null;
        double far = fooled ? -INSIDE : 4.5;
        for (int i = 0; i < them; i++) {
            SoldierMob m = director.fighter(spot(far, row(i) * 0.6), faction, i, won ? STRONG : WEAK, RAIDERS, LAST);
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
        if (horse != null) horse.gone();
        horse = null;
        // The show is over for whoever is left.
        for (SoldierMob m : theirs) {
            m.post = null;
            m.batter = null;
            m.holds = false;
        }
        for (SoldierMob m : ours) if (m.isAlive()) m.goHome();
    }

    /** A wooden horse on wheels, big enough to hide in. Never saved. */
    private static final class Horse {
        private final List<Display.BlockDisplay> parts = new ArrayList<>();
        Vec3 at;

        Horse(ServerLevel level, Vec3 at, Vec3 out) {
            this.at = at;
            // Facing the gate. Along, up and across from the middle of its feet, in blocks, then the size.
            float yaw = (float) Math.atan2(out.z, -out.x);
            add(level, yaw, Blocks.OAK_PLANKS, -0.65, 0.55, -0.3, 1.3, 0.6, 0.6);
            for (int i = 0; i < 4; i++) {
                double x = i < 2 ? -0.6 : 0.42, z = i % 2 == 0 ? -0.28 : 0.1;
                add(level, yaw, Blocks.OAK_LOG, x, 0.2, z, 0.18, 0.4, 0.18);
                add(level, yaw, Blocks.DARK_OAK_PLANKS, x - 0.05, 0, i % 2 == 0 ? -0.42 : 0.32, 0.28, 0.28, 0.1);
            }
            add(level, yaw, Blocks.SPRUCE_PLANKS, -0.75, 0.14, -0.32, 1.5, 0.08, 0.64);
            add(level, yaw, Blocks.OAK_PLANKS, 0.4, 0.95, -0.15, 0.3, 0.75, 0.3);
            add(level, yaw, Blocks.OAK_PLANKS, 0.45, 1.45, -0.17, 0.65, 0.32, 0.34);
            add(level, yaw, Blocks.SPRUCE_LOG, 0.33, 1.1, -0.06, 0.1, 0.72, 0.12);
            add(level, yaw, Blocks.SPRUCE_LOG, -0.78, 0.55, -0.06, 0.13, 0.55, 0.12);
        }

        private void add(ServerLevel level, float yaw, Block of, double x, double y, double z, double dx, double dy, double dz) {
            Display.BlockDisplay d = new Display.BlockDisplay(EntityTypes.BLOCK_DISPLAY, level) {
                @Override
                public boolean shouldBeSaved() {
                    return false;
                }
            };
            Quaternionf turn = new Quaternionf().rotationY(yaw);
            d.setBlockState(of.defaultBlockState());
            d.setTransformation(new Transformation(turn.transform(new Vector3f((float) x, (float) y, (float) z)), turn, new Vector3f((float) dx, (float) dy, (float) dz), null));
            d.setPosRotInterpolationDuration(3);
            d.setPos(at);
            if (level.addFreshEntity(d)) parts.add(d);
        }

        void move(Vec3 to) {
            // Up and down steps gently.
            at = new Vec3(to.x, at.y + Math.clamp(to.y - at.y, -0.08, 0.08), to.z);
            parts.forEach(d -> d.setPos(at));
        }

        void burst(ServerLevel level) {
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.OAK_PLANKS.defaultBlockState()), at.x, at.y + 0.8, at.z, 80, 0.5, 0.4, 0.5, 0.1);
            level.playSound(null, BlockPos.containing(at), SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.HOSTILE, 0.8f, 1);
            gone();
        }

        void gone() {
            parts.forEach(d -> d.discard());
            parts.clear();
        }
    }
}

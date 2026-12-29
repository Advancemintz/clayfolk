package dev.clayfolk.folk;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.city.Ground;
import dev.clayfolk.city.Placed;
import dev.clayfolk.mini.MiniContent;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * How the greatest of clay giants gets about and fights. It is far too big for the game's own
 * paths, so it strides: over tiny houses and walls, through leaves, and around whatever players
 * built. It never breaks a block.
 */
public final class Colossus {
    /** What it is about to do, as its clients are told. */
    static final byte STOMP = 100, HURL = 101;
    /** Ticks it raises a foot or an arm. Long enough to get away from there. */
    public static final int RAISE = 18;
    /** Ticks until it hits the ground, and until it is gone. */
    public static final int FALLS = 40;
    static final int GONE = 70;
    /** What it steps up onto or down from. */
    private static final double UP = 3.1, DOWN = 4;
    private static final int TALL = 8;
    /** How far from its middle a stomp is felt, and how near and far it hurls clay. */
    private static final double SHOCK = 5, NEAR = 7, FAR = 30;
    /** How far from the fire it goes around a town. */
    private static final double ROUND = 24;
    private static final int REST = 50, LOAD = 90;
    private static final int[] TURNS = {0, 25, 50, 75, 100, 130, 160};

    private final GolemMob m;
    private Vec3 goal;
    private double pace = 1, heading, walked;
    private boolean moves;
    /** Which way round it goes, and until when it keeps to that. */
    private int side = 1, sideUntil;
    private int raised;
    private boolean hurls;
    private int nextStomp, nextHurl;
    /** Where it takes the player on its shoulder next, and when it gives up on that. */
    private Vec3 tour;
    private int turn, tourUntil;
    /** On clients: what it does, and since when. */
    byte act;
    int actAt;

    Colossus(GolemMob m) {
        this.m = m;
        m.noPhysics = true;
    }

    // ---- Walking ----

    /** Whether it can go right through this without harming anything. */
    private static boolean soft(ServerLevel level, BlockPos p, BlockState s, boolean trunks) {
        if (s.isAir() || s.is(MiniContent.MINI_BLOCK)) return true;
        if (s.getFluidState().is(FluidTags.LAVA)) return false;
        if (s.is(BlockTags.LEAVES)) return !(s.hasProperty(LeavesBlock.PERSISTENT) && s.getValue(LeavesBlock.PERSISTENT)) && !Placed.is(level, p);
        if (s.is(BlockTags.LOGS)) return trunks && !Placed.is(level, p);
        return s.getCollisionShape(level, p).isEmpty();
    }

    /** Where a foot would stand in this column, coming from a height, or NaN if it cannot go there. */
    private static double stand(ServerLevel level, int x, int z, double from, boolean trunks) {
        if (!Ground.loaded(level, x, z)) return Double.NaN;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int y = Mth.floor(from + UP); y >= from - DOWN - 1; y--) {
            BlockState s = level.getBlockState(p.set(x, y, z));
            if (soft(level, p, s, trunks)) continue;
            VoxelShape shape = s.getCollisionShape(level, p);
            double top = shape.isEmpty() ? Double.NaN : y + shape.max(net.minecraft.core.Direction.Axis.Y);
            // It does not climb about on what somebody built.
            if (Double.isNaN(top) || top > from + UP || top > from + 1.1 && Placed.is(level, p)) return Double.NaN;
            for (int up = Mth.ceil(top); up < top + TALL; up++) {
                if (!soft(level, p.set(x, up, z), level.getBlockState(p), trunks)) return Double.NaN;
            }
            return top;
        }
        return Double.NaN;
    }

    /** Whether all of it fits here. What it already stands in does not count, or it could not get out. */
    private static boolean fits(ServerLevel level, Vec3 at, double wide, AABB already, boolean trunks) {
        double r = wide / 2 - 0.1;
        for (int x = Mth.floor(at.x - r); x <= Mth.floor(at.x + r); x++) for (int z = Mth.floor(at.z - r); z <= Mth.floor(at.z + r); z++) {
            if (already != null && x + 1 > already.minX && x < already.maxX && z + 1 > already.minZ && z < already.maxZ) continue;
            if (Double.isNaN(stand(level, x, z, at.y, trunks))) return false;
        }
        return true;
    }

    /** Whether one could be put here. */
    static boolean room(ServerLevel level, Vec3 at) {
        return fits(level, at, FolkContent.COLOSSUS.getWidth(), null, false);
    }

    /** Where it goes next, or null to stay. */
    void go(Vec3 to, double pace) {
        goal = to;
        this.pace = pace;
    }

    private boolean open(ServerLevel level, double way, boolean trunks) {
        // The steps between too, or it would cut corners.
        for (double far = 1.2; far > 0.2; far -= 0.3) {
            Vec3 at = m.position().add(Math.cos(way) * far, 0, Math.sin(way) * far);
            if (!fits(level, at, m.getBbWidth(), m.getBoundingBox().deflate(0.5, 0, 0.5), trunks)) return false;
        }
        return true;
    }

    /** Straight on if it can, or else around to one side. Among trees only if there is no other way. */
    private void steer(ServerLevel level) {
        double want = Math.atan2(goal.z - m.getZ(), goal.x - m.getX());
        moves = true;
        for (boolean trunks : new boolean[] {false, true}) for (int turn : TURNS) {
            // Sideways through a forest is worse than straight through it.
            if (!trunks && turn > 75 && open(level, want, true)) break;
            for (int s : new int[] {side, -side}) {
                heading = want + Math.toRadians(turn * s);
                if (!open(level, heading, trunks)) continue;
                if (turn == 0) return;
                // Once on its way round something it keeps to that side, or it would go to and fro.
                if (s != side && m.tickCount < sideUntil && turnable(level, want, trunks)) continue;
                if (s != side || m.tickCount >= sideUntil) sideUntil = m.tickCount + 100;
                side = s;
                return;
            }
        }
        moves = false;
    }

    /** Whether there still is a way round on the side it chose. */
    private boolean turnable(ServerLevel level, double want, boolean trunks) {
        for (int turn : TURNS) if (turn > 0 && open(level, want + Math.toRadians(turn * side), trunks)) return true;
        return false;
    }

    /** Every tick on the server, in place of the game's own walking. */
    void walk(ServerLevel level) {
        m.setDeltaMovement(Vec3.ZERO);
        m.fallDistance = 0;
        double dx = 0, dz = 0;
        if (goal != null && raised == 0) {
            double far = goal.subtract(m.position()).horizontalDistance();
            if (far > 0.3) {
                if (m.tickCount % 5 == 0) steer(level);
                float yaw = (float) Math.toDegrees(heading) - 90;
                m.setYRot(Mth.approachDegrees(m.getYRot(), yaw, 6));
                if (moves && Math.abs(Mth.degreesDifference(m.getYRot(), yaw)) < 45) {
                    double step = Math.min(far, m.getAttributeValue(Attributes.MOVEMENT_SPEED) * pace);
                    dx = Math.cos(heading) * step;
                    dz = Math.sin(heading) * step;
                }
            }
        }
        double x = m.getX() + dx, z = m.getZ() + dz, y = m.getY(), floor = Double.NaN;
        for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) {
            double s = stand(level, Mth.floor(x + i * 0.8), Mth.floor(z + j * 0.8), y, true);
            if (!Double.isNaN(s) && !(floor >= s)) floor = s;
        }
        if (Double.isNaN(floor)) {
            // Nothing below, or built in on every side: it only falls if there really is nothing.
            BlockPos under = BlockPos.containing(x, y - 0.5, z);
            boolean open = Ground.loaded(level, under.getX(), under.getZ()) && soft(level, under, level.getBlockState(under), true) && y > level.getMinY();
            y -= open ? 0.5 : 0;
        } else {
            y += Math.clamp(floor - y, -0.5, 0.35);
        }
        m.setPos(x, y, z);
        m.setOnGround(true);
        walked += Math.sqrt(dx * dx + dz * dz);
        if (walked > 2.6) {
            walked = 0;
            level.playSound(null, m.blockPosition(), SoundEvents.IRON_GOLEM_STEP, SoundSource.NEUTRAL, 2, 0.4f);
            dust(level, 0.4, 14);
        }
    }

    private void dust(ServerLevel level, double wide, int n) {
        BlockState under = level.getBlockState(BlockPos.containing(m.getX(), m.getY() - 0.5, m.getZ()));
        if (under.isAir()) under = Blocks.CLAY.defaultBlockState();
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, under), m.getX(), m.getY() + 0.2, m.getZ(), n, m.getBbWidth() * wide, 0.1, m.getBbWidth() * wide, 0.1);
    }

    // ---- Fighting ----

    /** Every tick, with whom it is after, or null. */
    void think(ServerLevel level, LivingEntity foe) {
        if (foe == null) {
            raised = 0;
            if (Shoulders.player(m) != null) {
                carry();
                return;
            }
            tour = null;
            boolean there = m.post == null || m.post.subtract(m.position()).horizontalDistance() < 3;
            go(there ? null : m.post, 0.8);
            return;
        }
        if (foe.getVehicle() == m) foe.stopRiding();
        m.getLookControl().setLookAt(foe, 10, 40);
        double far = foe.position().subtract(m.position()).horizontalDistance();
        if (raised > 0) {
            if (--raised > 0) return;
            if (hurls) hurl(level, foe);
            else stomp(level);
            return;
        }
        go(far > 1.5 ? foe.position() : null, 1.25);
        if (m.tickCount >= nextStomp && far < SHOCK - 1 && Math.abs(foe.getY() - m.getY()) < TALL) raise(level, false);
        else if (m.tickCount >= nextHurl && far > NEAR && far < FAR && m.hasLineOfSight(foe)) raise(level, true);
    }

    /** Around the town and around again, until they get off. */
    private void carry() {
        if (tour == null || m.tickCount > tourUntil || tour.subtract(m.position()).horizontalDistance() < 3) {
            BlockPos fire = m.city < 0 ? null : Clayfolk.cities().center(m.city);
            Vec3 middle = fire == null ? m.home : Vec3.atBottomCenterOf(fire), now = m.position().subtract(middle);
            if (tour == null) turn = (int) Math.round(Math.toDegrees(Math.atan2(now.z, now.x)) / 45);
            double a = Math.toRadians(++turn * 45);
            tour = middle.add(Math.cos(a) * ROUND, 0, Math.sin(a) * ROUND);
            tourUntil = m.tickCount + 300;
        }
        go(tour, 0.9);
    }

    private void raise(ServerLevel level, boolean arm) {
        raised = RAISE;
        hurls = arm;
        if (arm) nextHurl = m.tickCount + LOAD;
        else nextStomp = m.tickCount + REST;
        level.broadcastEntityEvent(m, arm ? HURL : STOMP);
        level.playSound(null, m.blockPosition(), SoundEvents.RAVAGER_AMBIENT, SoundSource.HOSTILE, 2, 0.5f);
    }

    /** In the middle of a blow. */
    public boolean busy() {
        return raised > 0;
    }

    /** Whether that blow, or the last one, is a throw. */
    public boolean hurls() {
        return hurls;
    }

    /** Only those it is after, and those who fight on their side. */
    private boolean hates(LivingEntity e) {
        if (!e.isAlive() || e == m) return false;
        for (LivingEntity foe : m.foes()) {
            if (foe == e || side(foe) >= 0 && side(foe) == side(e) && !m.welcome(side(e))) return true;
        }
        return false;
    }

    private static int side(LivingEntity e) {
        return e instanceof SoldierMob s ? s.getFaction() : e instanceof GolemMob g ? g.getFaction() : -1;
    }

    /** The ground shakes for those who stand on it. Whoever jumps in time, or is indoors, feels nothing. */
    private void stomp(ServerLevel level) {
        level.playSound(null, m.blockPosition(), SoundEvents.MACE_SMASH_GROUND_HEAVY, SoundSource.HOSTILE, 2, 0.6f);
        dust(level, 0.8, 80);
        for (LivingEntity e : around(level, m.position(), SHOCK)) {
            double far = e.position().subtract(m.position()).horizontalDistance();
            // Someone up on a wall is in reach of its hands.
            boolean shaken = e.onGround() || e.getY() > m.getY() + 1.5;
            if (far < SHOCK && shaken && m.hasLineOfSight(e)) hit(level, e, 1 - 0.5 * far / SHOCK, e.position().subtract(m.position()));
        }
    }

    private List<LivingEntity> around(ServerLevel level, Vec3 at, double reach) {
        return level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(reach, TALL, reach), this::hates);
    }

    private void hit(ServerLevel level, LivingEntity e, double part, Vec3 way) {
        float damage = (float) (m.getAttributeValue(Attributes.ATTACK_DAMAGE) * part);
        // In a raid being acted out the losers are weak already, and the winners must live to win it.
        if (e instanceof SoldierMob s && s.city < -1) damage = Math.min(damage, 3);
        if (!e.hurtServer(level, level.damageSources().mobAttack(m), damage)) return;
        Heart.struck(m, e);
        double hold = 1 - e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);
        Vec3 out = way.multiply(1, 0, 1).normalize().scale(0.7 * hold).add(0, 0.45 * hold, 0);
        e.push(out.x, out.y, out.z);
    }

    /** A lump of its own clay, to where they are now. */
    private void hurl(ServerLevel level, LivingEntity foe) {
        Vec3 hand = m.position().add(0, TALL * 0.95, 0).add(Vec3.directionFromRotation(0, m.yBodyRot).scale(2));
        ClayBoulder b = new ClayBoulder(level, m);
        b.setPos(hand);
        Vec3 way = foe.position().add(0, foe.getBbHeight() / 2, 0).subtract(hand);
        double ticks = Math.max(6, way.horizontalDistance() / 1.1);
        b.setDeltaMovement(way.x / ticks, way.y / ticks + ClayBoulder.GRAVITY * ticks / 2, way.z / ticks);
        level.addFreshEntity(b);
        level.playSound(null, m.blockPosition(), SoundEvents.IRON_GOLEM_ATTACK, SoundSource.HOSTILE, 2, 0.5f);
    }

    /** Where a lump of clay came down. */
    void landed(ServerLevel level, Vec3 at) {
        for (LivingEntity e : around(level, at, ClayBoulder.WIDE)) {
            if (e.getBoundingBox().getCenter().distanceTo(at) < ClayBoulder.WIDE) hit(level, e, 0.5, e.position().subtract(at));
        }
    }

    // ---- Its end ----

    /** It takes a while to fall. */
    void crash(ServerLevel level) {
        level.playSound(null, m.blockPosition(), SoundEvents.MACE_SMASH_GROUND_HEAVY, SoundSource.HOSTILE, 3, 0.5f);
        level.playSound(null, m.blockPosition(), SoundEvents.DECORATED_POT_SHATTER.value(), SoundSource.HOSTILE, 3, 0.5f);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.CLAY.defaultBlockState()), m.getX(), m.getY() + 1, m.getZ(), 200, 3, 0.5, 3, 0.15);
    }

    /** On clients: how far it has raised a foot or an arm, 1 at most, and quickly down again. */
    public float raised(byte what, float partial) {
        float since = m.tickCount + partial - actAt;
        if (act != what || since < 0) return 0;
        return since < RAISE ? Mth.sin(since / RAISE * Mth.HALF_PI) : Math.max(0, 1 - (since - RAISE) / 4);
    }

    public float foot(float partial) {
        return raised(STOMP, partial);
    }

    public float arm(float partial) {
        return raised(HURL, partial);
    }
}

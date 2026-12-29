package dev.clayfolk.folk;

import dev.clayfolk.mini.MiniBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * How a clay person walks when there are hundreds of them. The game's own way of moving a mob works out every
 * collision, looks for a path and shoves everyone near, which is most of what a mob costs. This only looks at the
 * ground under the next step: whether there is some to stand on, how high it is and whether their head fits.
 *
 * <p>Finding the way is up to the caller. Where a step is not possible they try to the left and right of it, and
 * {@link #stuck} says for how long that has not helped.
 */
public final class Feet {
    /** Blocks up at once, down at once, and the room they need over the ground. */
    static final double STEP = 1.1, DROP = 3.2, TALL = 0.48;
    private static final double RISE = 0.34, FALL = 0.45;
    /** Which ways to try, in radians off the straight one. */
    private static final double[] TURNS = {0, 0.6, -0.6, 1.2, -1.2, 1.9, -1.9};
    /** Someone who has walked around something for this many ticks tries the other side. */
    private static final int OTHER_SIDE = 60;

    private final SoldierMob m;
    private double x, y, z, speed;
    private boolean going, exact;
    private float face = Float.NaN;
    private int stuck, sideways, side = 1;
    /** Ticks left in which they climb up and down whatever is in the way, slowly, and how high that may be. */
    private int scramble;
    private int wellAt;
    private static final int HIGHEST = 14, SCRAMBLE = 200;
    private static final double CLIMBS = 0.09;

    Feet(SoldierMob m) {
        this.m = m;
    }

    /** Off to there, so many blocks a tick. Over the ground, whatever {@code to} says about the height. */
    public void to(Vec3 to, double speed) {
        x = to.x;
        y = to.y;
        z = to.z;
        this.speed = speed;
        going = true;
        exact = false;
        face = Float.NaN;
    }

    /** The same through the air, for those on a ladder or a bridge. */
    public void climb(Vec3 to, double speed) {
        to(to, speed);
        exact = true;
    }

    /** For how many ticks somebody has been a long way from where they want to be. They are {@code far} from it now. */
    public int lost(double far) {
        if (far < FAR) wellAt = m.tickCount;
        return m.tickCount - wellAt;
    }

    private static final double FAR = 4;

    /** Which way to look once there. */
    public void face(float yaw) {
        face = yaw;
    }

    /** There is no other way: for a while they climb cliffs too. */
    public void scramble() {
        scramble = SCRAMBLE;
        stuck = 0;
    }

    public boolean scrambling() {
        return scramble > 0;
    }

    /** One step up or down a cliff. False if that is not possible either. */
    private boolean cliff(double nx, double nz) {
        for (int by = 1; by <= HIGHEST; by++) {
            double up = stand(nx, nz, m.getY() + by);
            // First up along the face of it, and only then over the edge.
            if (!Double.isNaN(up) && up > m.getY()) {
                m.setPos(m.getX(), Math.min(m.getY() + CLIMBS, up), m.getZ());
                scramble = SCRAMBLE;
                return true;
            }
            double down = stand(nx, nz, m.getY() - by);
            if (!Double.isNaN(down) && down < m.getY()) {
                m.setPos(nx, Math.max(m.getY() - CLIMBS, down), nz);
                scramble = SCRAMBLE;
                return true;
            }
        }
        return false;
    }

    public void stop() {
        going = false;
        stuck = 0;
    }

    public boolean going() {
        return going;
    }

    /** Ticks since a step last brought them nearer. */
    public int stuck() {
        return stuck;
    }

    /** One tick of walking. */
    void step() {
        if (!going) {
            settle(m.getX(), m.getZ());
            return;
        }
        double px = m.getX(), pz = m.getZ(), dx = x - px, dz = z - pz, far = Math.sqrt(dx * dx + dz * dz);
        if (exact) {
            Vec3 way = new Vec3(dx, y - m.getY(), dz);
            double all = way.length(), f = all < 1e-6 ? 0 : Math.min(1, speed / all);
            m.setPos(px + way.x * f, m.getY() + way.y * f, pz + way.z * f);
            turn(dx, dz, far);
            stuck = 0;
            return;
        }
        if (far < 0.02) {
            settle(x, z);
            if (!Float.isNaN(face)) m.setYRot(face);
            stuck = 0;
            return;
        }
        double go = Math.min(speed, far), ux = dx / far, uz = dz / far;
        if (scramble > 0) {
            scramble--;
            double nx = px + ux * go, nz = pz + uz * go;
            if (Double.isNaN(stand(nx, nz, m.getY())) && cliff(nx, nz)) {
                turn(ux, uz, go);
                m.resetFallDistance();
                stuck = 0;
                return;
            }
        }
        for (int i = 0; i < TURNS.length; i++) {
            double turn = TURNS[i] * side, c = i == 0 ? 1 : Math.cos(turn), s = i == 0 ? 0 : Math.sin(turn);
            double wx = ux * c - uz * s, wz = uz * c + ux * s, nx = px + wx * go, nz = pz + wz * go;
            // A little ahead as well, or they would walk with their nose in the wall.
            double stand = stand(nx, nz, m.getY());
            if (Double.isNaN(stand) || i > 0 && Double.isNaN(stand(nx + wx * 0.2, nz + wz * 0.2, m.getY()))) continue;
            place(nx, stand, nz);
            turn(wx, wz, go);
            if (i == 0) {
                stuck = 0;
                sideways = Math.max(0, sideways - 1);
            } else {
                stuck++;
                if (++sideways % OTHER_SIDE == 0) side = -side;
            }
            return;
        }
        stuck++;
        settle(px, pz);
    }

    /** Down to the ground, if it is not there already. */
    private void settle(double nx, double nz) {
        double stand = stand(nx, nz, m.getY());
        if (Double.isNaN(stand)) {
            if (scramble <= 0) m.loose(); // in the air, or in something
            return;
        }
        if (nx != m.getX() || nz != m.getZ() || stand != m.getY()) place(nx, stand, nz);
    }

    private void place(double nx, double stand, double nz) {
        double up = Math.clamp(stand - m.getY(), -FALL, RISE);
        m.setPos(nx, m.getY() + up, nz);
        m.setOnGround(true);
        m.resetFallDistance();
    }

    /** A little to the side, if they can stand there. */
    void nudge(double dx, double dz) {
        double stand = stand(m.getX() + dx, m.getZ() + dz, m.getY());
        if (!Double.isNaN(stand)) place(m.getX() + dx, stand, m.getZ() + dz);
    }

    private void turn(double dx, double dz, double far) {
        if (far > 1e-4) m.setYRot(net.minecraft.util.Mth.rotLerp(0.4f, m.getYRot(), (float) Math.toDegrees(Math.atan2(-dx, dz))));
        m.setYHeadRot(m.getYRot());
    }

    /**
     * The height they would stand at in that spot, coming from {@code from}. NaN if there is no ground within reach,
     * no room over it, or somebody else's wall.
     */
    double stand(double at, double az, double from) {
        return stand(m.level(), m, at, az, from);
    }

    static double stand(Level level, MiniBlock.Walker who, double x, double z, double from) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        LevelChunk chunk = level.getChunkSource().getChunkNow(bx >> 4, bz >> 4);
        if (chunk == null) return Double.NaN;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        double roof = Double.MAX_VALUE;
        for (int by = (int) Math.floor(from + STEP + TALL); by >= from - DROP - 1; by--) {
            BlockState s = chunk.getBlockState(p.set(bx, by, bz));
            if (s.isAir()) continue;
            MiniBlock.Part part = MiniBlock.part(s);
            if (part != MiniBlock.Part.NONE) {
                // Nobody gets over a stranger's wall, however low it looks. A gate opens for friends.
                if (!MiniBlock.friend(level, p, who)) return Double.NaN;
                if (part == MiniBlock.Part.GATE) {
                    if (MiniBlock.part(chunk.getBlockState(p.set(bx, by - 1, bz))) == MiniBlock.Part.GATE) continue;
                    return roof - by - SILL >= TALL ? by + SILL : Double.NaN;
                }
            }
            if (!s.getFluidState().isEmpty() && s.getCollisionShape(level, p).isEmpty()) {
                double top = by + s.getFluidState().getHeight(level, p) - WADE;
                return top <= from + STEP && roof - top >= TALL ? top : Double.NaN;
            }
            double top, bottom;
            if (s.isCollisionShapeFullBlock(level, p)) {
                if (s.is(BlockTags.LEAVES)) continue;
                top = by + 1;
                bottom = by;
            } else {
                VoxelShape shape = s.getCollisionShape(level, p);
                if (shape.isEmpty()) continue;
                // For this axis it wants z first, and then x.
                top = by + shape.max(Direction.Axis.Y, z - bz, x - bx);
                bottom = by + shape.min(Direction.Axis.Y, z - bz, x - bx);
                if (!(top >= bottom)) continue; // beside this spot, not on it
            }
            if (top <= from + STEP) return roof - top >= TALL ? top : Double.NaN;
            roof = Math.min(roof, bottom);
        }
        return Double.NaN;
    }

    /** What is left of an open gate to step over, and how deep they sink into water. */
    private static final double SILL = 0.125, WADE = 0.12;
}

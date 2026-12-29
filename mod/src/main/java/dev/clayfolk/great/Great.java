package dev.clayfolk.great;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.clayfolk.city.Ground;
import dev.clayfolk.city.Placed;
import dev.clayfolk.legion.Legionary;
import dev.clayfolk.under.Clays;
import dev.clayfolk.under.Lands;
import dev.clayfolk.under.UnderContent;
import dev.clayfolk.under.UnderGenerator;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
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
 * The Great Kiln: one in a world, in the middle of the baked lands, built over the First Pool. A round kiln of hard
 * brick with a hall inside it, under a cone that narrows to a stack with fire in its top. The King sealed its door
 * from inside. The four cones, set in the seats beside the door, open it. Nothing else does: no hand breaks its brick.
 * It is put up when a player comes near, and never takes the place of anything somebody placed.
 */
public final class Great {
    static final Codec<Great> CODEC = RecordCodecBuilder.create(i -> i.group(
            BlockPos.CODEC.fieldOf("at").forGetter(g -> g.at), Codec.INT.optionalFieldOf("columns", 0).forGetter(g -> g.columns),
            Codec.BOOL.optionalFieldOf("peopled", false).forGetter(g -> g.peopled)).apply(i, Great::new));

    /** From the middle to the inside of the wall, to its outside, and to the edge of what is built. */
    public static final int HALL = 20, OUT = 24, REACH = 28;
    /** How high the wall of the hall stands, where the cone above it has narrowed to the stack, and where the stack ends. */
    public static final int HIGH = 15, NECK = 36, TOP = 47;
    /** The door: how far it reaches to each side of the middle of the front, and how high it is. */
    public static final int DOOR_SIDE = 1, DOOR_HIGH = 5;
    /** How far from the middle the vents of the floor lie, how many there are, and how many of the Legion stand in the wall. */
    public static final int VENT_RING = 12, VENTS = 8, ALCOVES = 12;
    /** The First Pool under the floor: how far its top reaches from the middle, and how deep it is. */
    public static final int POOL = 6, POOL_DEEP = 5;
    static final int DOWN = 10, SIDE = 2 * REACH + 1, COLUMNS = SIDE * SIDE;
    /** How near a player must be for it to be put up, and for those who live in it to be there. */
    public static final int NEAR = 200, WAKE = 96;
    /** The wall is cut into this many pieces round, for what is set into it. */
    private static final int ROUND = 48;

    private static final BlockState AIR = Blocks.AIR.defaultBlockState(), BRICK = GreatContent.BRICK.defaultBlockState(), FLOOR = GreatContent.FLOOR.defaultBlockState(),
            DOOR = GreatContent.DOOR.defaultBlockState(), SEAT = GreatContent.SEAT.defaultBlockState(), EMBERS = GreatContent.EMBERS.defaultBlockState();
    /** A sign for "leave what is there". */
    private static final BlockState KEEP = Blocks.STRUCTURE_VOID.defaultBlockState();

    /** Where the vents of the floor are, and the embers set in it for light, from the middle. */
    static final int[][] VENT_AT = ring(VENT_RING, VENTS, 0.5), LAMP_AT = join(ring(16, 8, 0), ring(POOL + 1, 4, 0));
    /** Where the seats of the four cones are, from the middle: two to each side of the door. */
    static final int[][] SEAT_AT = {{-2, 2, OUT}, {2, 2, OUT}, {-2, 4, OUT}, {2, 4, OUT}};

    /** The block of the floor in the middle. */
    public final BlockPos at;
    int columns;
    boolean peopled;

    Great(BlockPos at) {
        this(at, 0, false);
    }

    private Great(BlockPos at, int columns, boolean peopled) {
        this.at = at;
        this.columns = columns;
        this.peopled = peopled;
    }

    private static int[][] ring(int far, int n, double turn) {
        int[][] out = new int[n][];
        for (int k = 0; k < n; k++) {
            double a = (k + turn) * 2 * Math.PI / n;
            out[k] = new int[] {(int) Math.round(Math.cos(a) * far), (int) Math.round(Math.sin(a) * far)};
        }
        return out;
    }

    private static int[][] join(int[][] a, int[][] b) {
        int[][] out = new int[a.length + b.length][];
        System.arraycopy(a, 0, out, 0, a.length);
        System.arraycopy(b, 0, out, a.length, b.length);
        return out;
    }

    public boolean built() {
        return columns >= COLUMNS;
    }

    /** Where the King stands: in the middle of his hall. */
    public BlockPos hall() {
        return at.above();
    }

    static GreatSave save(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(GreatSave.TYPE);
    }

    public static Great of(ServerLevel level) {
        return save(level).kiln;
    }

    /** Whether the door of the Great Kiln is open in this world. */
    public static boolean open(ServerLevel level) {
        return save(level).open;
    }

    /** How many of the four cones are in the door. */
    public static int cones(ServerLevel level) {
        return Integer.bitCount(save(level).cones);
    }

    /**
     * Where the Great Kiln of a world stands: where the map has it, on the highest ground under it, so that nothing
     * of the hall is under the ground.
     */
    public static BlockPos site(Lands lands) {
        int high = Integer.MIN_VALUE;
        for (int dx = -OUT; dx <= OUT; dx += 8) for (int dz = -OUT; dz <= OUT; dz += 8) high = Math.max(high, lands.height(lands.kilnX + dx, lands.kilnZ + dz));
        return new BlockPos(lands.kilnX, high, lands.kilnZ);
    }

    static void tick(ServerLevel level) {
        if (level.dimension() != UnderContent.UNDERCLAY) return;
        long now = level.getGameTime();
        GreatSave save = save(level);
        if (save.kiln == null) {
            if (now % 100 != 37 || !(level.getChunkSource().getGenerator() instanceof UnderGenerator g) || g.lands() == null) return;
            BlockPos site = site(g.lands());
            for (ServerPlayer p : level.players()) {
                if (!p.blockPosition().closerThan(site, NEAR)) continue;
                save.kiln = new Great(site);
                save.setDirty();
                break;
            }
            return;
        }
        Great g = save.kiln;
        boolean near = false, close = false;
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator()) continue;
            near |= p.blockPosition().closerThan(g.at, NEAR);
            close |= p.blockPosition().closerThan(g.at, WAKE);
        }
        if (!g.built()) {
            if (near && g.build(level, 60)) save.setDirty();
        } else if (close && now % 40 == 17 && Ground.loaded(level, g.at.getX(), g.at.getZ())) {
            g.people(level);
            Hall.throne(level, save, g);
            if (save.open) g.unseal(level);
        }
        if (g.built() && close && Ground.loaded(level, g.at.getX(), g.at.getZ())) Pool.tick(level, save, g, now);
    }

    /** Whether a place is inside the stack: where the floor is that shuts it, and the fire in its top. */
    static boolean flue(int lx, int dy, int lz) {
        return dy > NECK && dy <= TOP && Math.sqrt(lx * lx + lz * lz) <= OUT + 0.5 - (NECK - HIGH) * 0.9 - 3;
    }

    /** Whether the King of this world has been broken. Asked of any level of the world. */
    public static boolean ended(ServerLevel level) {
        ServerLevel below = level.dimension() == UnderContent.UNDERCLAY ? level : level.getServer().getLevel(UnderContent.UNDERCLAY);
        return below != null && save(below).king == GreatSave.BROKEN;
    }

    /** Whether the First Pool is open again. */
    public static boolean poolOpen(ServerLevel level) {
        return save(level).pool;
    }

    /** Starts the Great Kiln here, whatever the map says. For commands and tests. */
    public static Great found(ServerLevel level, BlockPos at) {
        GreatSave save = save(level);
        save.kiln = new Great(at);
        save.setDirty();
        return save.kiln;
    }

    /** Puts up all of it at once. For commands and tests: the land must be loaded. */
    public void raise(ServerLevel level) {
        while (!built()) if (!build(level, COLUMNS)) throw new IllegalStateException("the land under the Great Kiln at " + at + " is not loaded");
        save(level).setDirty();
    }

    boolean build(ServerLevel level, int most) {
        int did = 0;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        while (did < most && columns < COLUMNS) {
            int lx = columns % SIDE - REACH, lz = columns / SIDE - REACH;
            if (!Ground.loaded(level, at.getX() + lx, at.getZ() + lz)) return did > 0;
            for (int dy = -DOWN; dy <= TOP; dy++) {
                BlockState want = block(lx, dy, lz);
                if (want == KEEP) continue;
                p.setWithOffset(at, lx, dy, lz);
                if (Placed.is(level, p)) continue;
                BlockState now = level.getBlockState(p);
                if (want == null) {
                    // The foot it stands on: brick, wherever the ground does not reach.
                    if (now.isAir() || now.canBeReplaced() || !now.getFluidState().isEmpty()) level.setBlock(p, BRICK, Block.UPDATE_CLIENTS);
                } else if (now != want) {
                    level.setBlock(p, want, Block.UPDATE_CLIENTS);
                }
            }
            columns++;
            did++;
        }
        return did > 0;
    }

    /** Which of the pieces round the wall a place lies in, counted from the side away from the door's right. */
    private static int piece(int lx, int lz) {
        return (int) Math.floor((Math.atan2(lz, lx) + Math.PI) / (2 * Math.PI) * ROUND) % ROUND;
    }

    /** Whether a place under the floor is part of the First Pool: a bowl, a block narrower with each block down. */
    public static boolean pool(int lx, int dy, int lz) {
        return dy <= 0 && dy >= -POOL_DEEP && lx * lx + lz * lz <= (POOL + 0.5 + Math.min(0, dy + 1)) * (POOL + 0.5 + Math.min(0, dy + 1));
    }

    /** Whether first clay lies at a place: the whole bottom of the pool. */
    public static boolean firstClay(int lx, int dy, int lz) {
        return dy == -POOL_DEEP && pool(lx, dy, lz);
    }

    private static boolean at(int[][] where, int lx, int lz) {
        for (int[] w : where) if (w[0] == lx && w[1] == lz) return true;
        return false;
    }

    /** What stands in a vent's place in the floor. */
    static BlockState vent() {
        return Hall.vent();
    }

    /** What the Great Kiln has at a place, counted from the block of the floor in the middle. Null is its foot, and KEEP is what it leaves alone. The door is at +z. */
    static BlockState block(int lx, int dy, int lz) {
        double far = Math.sqrt(lx * lx + lz * lz);
        if (far > OUT + 0.5) {
            // A sill of brick before the door, level with the floor, and nothing in the way over it.
            if (Math.abs(lx) <= DOOR_SIDE + 1 && lz > OUT) return dy > DOOR_HIGH + 1 ? KEEP : dy > 0 ? AIR : dy == 0 ? BRICK : null;
            return KEEP;
        }
        if (dy < 0) {
            // The pool is baked hard like the floor over it, down to the first clay. Brick is round it and under it.
            if (firstClay(lx, dy, lz)) return Clays.FIRST.raw.defaultBlockState();
            if (pool(lx, dy, lz)) return FLOOR;
            return dy >= -POOL_DEEP - 1 && far <= POOL + 2.5 + dy ? BRICK : null;
        }
        if (dy == 0) {
            if (far > HALL + 0.5) return BRICK;
            if (at(VENT_AT, lx, lz)) return vent();
            return at(LAMP_AT, lx, lz) ? EMBERS : FLOOR;
        }
        if (dy <= HIGH) {
            if (far <= HALL + 0.5) return AIR;
            // The way in, through the wall, and the door that shuts it at the outside.
            if (Math.abs(lx) <= DOOR_SIDE && lz > 0 && dy <= DOOR_HIGH) return lz == OUT ? DOOR : AIR;
            for (int[] s : SEAT_AT) if (s[0] == lx && s[1] == dy && s[2] == lz) return SEAT;
            int piece = piece(lx, lz);
            // Where the Legion stands in the wall: a hollow two deep and four high in every fourth piece.
            if (piece % 4 == 2 && far <= HALL + 2.5 && dy <= 4) return AIR;
            // Embers in the wall, inside for light and outside for whoever looks for the way.
            if (far <= HALL + 1.5 && dy == 9 && piece % 4 == 0) return EMBERS;
            if (far > OUT - 0.5 && dy == 13 && piece % 2 == 0) return EMBERS;
            return BRICK;
        }
        if (dy <= NECK) {
            // The cone over the hall, hollow, three thick.
            double out = OUT + 0.5 - (dy - HIGH) * 0.9;
            if (far > out) return KEEP;
            if (far <= out - 3) return AIR;
            // Two bands of embers round the outside of it, and one inside, low, so that the cone is not all dark from below.
            if (far > out - 1 && (dy == 22 || dy == 30) && piece(lx, lz) % 2 == 1) return EMBERS;
            return far <= out - 2 && dy == 19 && piece(lx, lz) % 4 == 2 ? EMBERS : BRICK;
        }
        // The stack. A floor of brick shuts it, so that nobody comes in from above, and fire stands in its top.
        double out = OUT + 0.5 - (NECK - HIGH) * 0.9;
        if (far > out) return KEEP;
        if (far > out - 3) return dy >= TOP - 2 ? EMBERS : BRICK;
        return dy == NECK + 1 ? BRICK : dy >= TOP - 3 ? EMBERS : AIR;
    }

    // ---- The door ----

    /** Somebody sets a cone in a seat. False if that cone is in the door already. */
    static boolean seat(ServerLevel level, BlockPos pos, int cone, ServerPlayer by) {
        GreatSave save = save(level);
        int bit = 1 << (cone - 1);
        if ((save.cones & bit) != 0) {
            by.sendOverlayMessage(Component.translatable("message.clayfolk.cone_twice"));
            return false;
        }
        level.setBlock(pos, SEAT.setValue(ConeSeatBlock.CONE, cone), Block.UPDATE_ALL);
        level.playSound(null, pos, SoundEvents.DECORATED_POT_INSERT, SoundSource.BLOCKS, 1, 0.7f);
        save.cones |= bit;
        save.setDirty();
        if (save.cones != 15) {
            by.sendOverlayMessage(Component.translatable("message.clayfolk.cone_set", Integer.bitCount(save.cones)));
            return true;
        }
        save.open = true;
        if (save.kiln != null && save.kiln.built()) save.kiln.unseal(level);
        level.playSound(null, pos, SoundEvents.DECORATED_POT_SHATTER.value(), SoundSource.BLOCKS, 3, 0.5f);
        for (ServerPlayer p : level.players()) if (p.blockPosition().closerThan(pos, 96)) p.sendSystemMessage(Component.translatable("message.clayfolk.great_door"));
        return true;
    }

    /** Takes the door out of the way. It was sealed from inside, and with the cones in their seats the seal is off. */
    void unseal(ServerLevel level) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int lx = -DOOR_SIDE; lx <= DOOR_SIDE; lx++) for (int dy = 1; dy <= DOOR_HIGH; dy++) {
            p.setWithOffset(at, lx, dy, OUT);
            if (level.getBlockState(p).is(GreatContent.DOOR)) level.setBlock(p, AIR, Block.UPDATE_ALL);
        }
    }

    // ---- Those who stand in the wall ----

    /** Where the Legion stands in the wall, each with the way they look. */
    static List<double[]> alcoves() {
        List<double[]> out = new ArrayList<>();
        for (int piece = 2; piece < ROUND; piece += 4) {
            double a = (piece + 0.5) * 2 * Math.PI / ROUND - Math.PI;
            double x = Math.cos(a) * (HALL + 1.5), z = Math.sin(a) * (HALL + 1.5);
            // They look at the middle of the hall.
            out.add(new double[] {x, z, Math.toDegrees(Math.atan2(x, -z))});
        }
        return out;
    }

    public List<Legionary> legion(ServerLevel level) {
        return level.getEntitiesOfClass(Legionary.class, new AABB(at).inflate(REACH, 24, REACH), Legionary::isAlive);
    }

    /** Sees to it that the standing Legion is in the wall, once. They sleep until the King calls. */
    public void people(ServerLevel level) {
        if (peopled) return;
        for (double[] a : alcoves()) {
            Legionary l = Legionary.make(level, new Vec3(at.getX() + 0.5 + a[0], at.getY() + 1, at.getZ() + 0.5 + a[1]), (float) a[2], 0, hall(), HALL - 1, false, true);
            if (l != null) l.sleepDeep();
        }
        peopled = true;
        save(level).setDirty();
    }
}

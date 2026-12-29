package dev.clayfolk.city;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.clayfolk.mini.MiniBlock;
import dev.clayfolk.mini.MiniBlockEntity;
import dev.clayfolk.mini.MiniContent;
import dev.clayfolk.mini.Piece;
import dev.clayfolk.mini.PieceGrid;
import dev.clayfolk.mini.Shape;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.function.Function;
import java.util.function.IntUnaryOperator;
import java.util.function.LongPredicate;
import java.util.stream.IntStream;
import java.util.stream.LongStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * What a wall looks like and where it can stand. A wall is a line of columns,
 * each one block wide, joined side to side. It only ever fills air and plants,
 * and keeps a block away from anything a player built.
 */
public final class Wall {
    /** The kinds, in the core's order: a stick fence, earth and logs, stone, and a thick one with a walkway. */
    public static final int FENCE = 1, EARTH = 2, STONE = 3, GREAT = 4;
    /** Which neighbours a column is joined to. */
    private static final int NORTH = 1, EAST = 2, SOUTH = 4, WEST = 8, GATE = 32;
    static final int TOWER = 16;
    /** From here on, how much higher than usual its top is at each of its joined sides, four bits for each. */
    private static final int LIFT = 8;
    /** The most quarters a wall is built up to meet the next piece of it, and how much more to make a slope gentle. */
    private static final int MOST = 12, EASE = 2;
    /** A drop of this many blocks is a cliff, with a tower at the top and at the foot. */
    private static final int CLIFF = 4;
    private static final int N = PieceGrid.SIZE, FLAGS = Block.UPDATE_ALL;
    /** Blocks that must be open above the ground, enough for a tower. */
    private static final int ROOM = 3;

    /** One block of wall, at the first open block above the ground. */
    public record Column(BlockPos pos, int form) {
        public boolean gate() {
            return (form & GATE) != 0;
        }

        public boolean tower() {
            return (form & TOWER) != 0;
        }

        Column with(int more) {
            return new Column(pos, form | more);
        }

        Column plain() {
            return new Column(pos, form & ~TOWER);
        }

        /** The same spot as part of a gate. */
        Column opened() {
            return new Column(pos, form & (NORTH | EAST | SOUTH | WEST) | GATE);
        }
    }

    /** Saved as two lists of numbers, since a wall can have hundreds of columns. */
    private record Packed(LongStream at, IntStream forms) {}

    static final Codec<List<Column>> COLUMNS = RecordCodecBuilder.<Packed>create(i -> i.group(
            Codec.LONG_STREAM.fieldOf("at").forGetter(Packed::at),
            Codec.INT_STREAM.fieldOf("forms").forGetter(Packed::forms)).apply(i, Packed::new)).xmap(p -> {
                long[] at = p.at.toArray();
                int[] forms = p.forms.toArray();
                List<Column> out = new ArrayList<>();
                for (int i = 0; i < Math.min(at.length, forms.length); i++) out.add(new Column(BlockPos.of(at[i]), forms[i]));
                return out;
            }, l -> new Packed(l.stream().mapToLong(c -> c.pos.asLong()), l.stream().mapToInt(c -> c.form)));

    private Wall() {}

    // ---- Looks ----

    private static int height(int tier, boolean tower) {
        return switch (tier) {
            case FENCE -> 2;
            case EARTH -> 3;
            case STONE -> tower ? 8 : 5;
            default -> tower ? 10 : 6;
        };
    }

    /** How high the top is at one of its sides, in quarters above the usual. */
    private static int lift(Column c, int side) {
        int joined = c.form & (NORTH | EAST | SOUTH | WEST);
        return c.form >> (Integer.lowestOneBit(joined) == side ? LIFT : LIFT + 4) & 15;
    }

    /** The same for one cell. It goes up or down evenly from side to side. */
    static int lift(int tier, Column c, int x, int z) {
        if (c.form >> LIFT == 0) return 0;
        int a = c.form >> LIFT & 15, b = c.form >> LIFT + 4 & 15, joined = c.form & (NORTH | EAST | SOUTH | WEST);
        if (c.tower() && tier >= STONE) return Math.max(a, b);
        if (Integer.bitCount(joined) != 2) return a;
        int first = Integer.lowestOneBit(joined), da = off(first, x, z), db = off(joined - first, x, z), cells = da + db + 1;
        // Rounded up at a half whichever way it goes, so a step is where the lower side ends.
        return ((2 * cells * a + (b - a) * (2 * da + 1)) + cells) / (2 * cells);
    }

    /** Cells from a side. */
    private static int off(int side, int x, int z) {
        return switch (side) {
            case NORTH -> z;
            case WEST -> x;
            case SOUTH -> N - 1 - z;
            default -> N - 1 - x;
        };
    }

    /** The stair in this cell of the walkway, if the way goes up there. */
    private static Shape stair(Column c, int x, int z) {
        int joined = c.form & (NORTH | EAST | SOUTH | WEST);
        if (c.tower() || joined != (NORTH | SOUTH) && joined != (EAST | WEST)) return Shape.CUBE;
        int first = Integer.lowestOneBit(joined), a = lift(c, first), b = lift(c, joined - first);
        if (a == b) return Shape.CUBE;
        int low = a < b ? first : joined - first, here = lift(GREAT, c, x, z);
        int before = off(low, x, z) == 0 ? Math.min(a, b) : switch (low) {
            case NORTH -> lift(GREAT, c, x, z - 1);
            case WEST -> lift(GREAT, c, x - 1, z);
            case SOUTH -> lift(GREAT, c, x, z + 1);
            default -> lift(GREAT, c, x + 1, z);
        };
        if (here <= before) return Shape.CUBE;
        return switch (low) {
            case NORTH -> Shape.STAIR_SOUTH;
            case WEST -> Shape.STAIR_EAST;
            case SOUTH -> Shape.STAIR_NORTH;
            default -> Shape.STAIR_WEST;
        };
    }

    /** What is in one cell of a column: a letter as in a building plan, or 0. */
    static char cell(int tier, Column c, int x, int y, int z) {
        boolean tower = c.tower() && tier >= STONE;
        int up = lift(tier, c, x, z), top = height(tier, tower) - 1 + up;
        if (y > top) return 0;
        boolean odd = (x + z & 1) == 1;
        if (tower) {
            boolean edge = x == 0 || z == 0 || x == N - 1 || z == N - 1;
            if (y == top) return edge && !odd ? 'w' : 0;
            return y == 0 ? 'b' : y == top - 1 ? 'r' : 'w';
        }
        int lo = tier == GREAT ? 0 : 1, hi = tier == FENCE ? 1 : tier == GREAT ? N - 1 : 2;
        boolean inX = x >= lo && x <= hi, inZ = z >= lo && z <= hi;
        boolean in = inX && inZ || inX && (z < lo && has(c, NORTH) || z > hi && has(c, SOUTH))
                || inZ && (x < lo && has(c, WEST) || x > hi && has(c, EAST));
        if (!in) return 0;
        return switch (tier) {
            case FENCE -> odd ? y == top ? 's' : 0 : 'p';
            case EARTH -> y < top ? 'e' : 'l';
            case STONE -> y == top && odd ? 0 : y == top ? 'w' : 'b';
            default -> {
                if (y == 0 || y == top - 1) yield 'b';
                if (y < top) yield 'w';
                yield edge(c, x, z) && !odd ? 'w' : 0;
            }
        };
    }

    private static boolean edge(Column c, int x, int z) {
        return x == 0 && !has(c, WEST) || x == N - 1 && !has(c, EAST) || z == 0 && !has(c, NORTH) || z == N - 1 && !has(c, SOUTH);
    }

    private static boolean has(Column c, int side) {
        return (c.form & side) != 0;
    }

    /** One block of a column, {@code up} blocks from its foot. */
    private static Piece[] pieces(int tier, Column c, int up, Function<Character, Block> material) {
        Piece[] out = new Piece[PieceGrid.CELLS];
        for (int y = 0; y < N; y++) {
            for (int z = 0; z < N; z++) {
                for (int x = 0; x < N; x++) {
                    char k = cell(tier, c, x, y + up * N, z);
                    if (k == 0) continue;
                    Shape shape = k == 'p' ? Shape.POST : k == 's' ? Shape.SLAB : Shape.CUBE;
                    if (tier == GREAT && c.form >> LIFT != 0 && !edge(c, x, z) && y + up * N == height(tier, false) - 2 + lift(tier, c, x, z)) shape = stair(c, x, z);
                    out[PieceGrid.index(x, y, z)] = new Piece(material.apply(k), shape);
                }
            }
        }
        return out;
    }

    /** The height of the top of a column. */
    static double top(int tier, Column c) {
        return c.pos.getY() + (height(tier, c.tower()) + lift(tier, c, N / 2, N / 2)) / (double) N;
    }

    /** Quarters up to its highest piece. */
    private static int all(int tier, Column c) {
        int h = height(tier, c.tower());
        if (c.form >> LIFT == 0) return h;
        for (h += MOST + EASE; h > 1; h--) {
            for (int i = 0; i < N * N; i++) if (cell(tier, c, i % N, h - 1, i / N) != 0) return h;
        }
        return h;
    }

    private static int blocks(int tier, Column c) {
        return (all(tier, c) + N - 1) / N;
    }

    // ---- Going up and down ----

    /**
     * Makes the top follow the ground: a wall is built up on the low side of a
     * step until it meets the high side, in steps of a quarter. Where the drop
     * is too big for that, the wall starts again below, with a tower at the
     * foot, and one at the top as well if it is a cliff.
     */
    static void steps(List<Column> wall, boolean round) {
        int n = wall.size();
        boolean[] joined = new boolean[n];
        for (int i = 0; i < n; i++) {
            if (i == n - 1 && (!round || n < 3)) continue;
            Column a = wall.get(i), b = wall.get((i + 1) % n);
            int drop = Math.abs(a.pos.getY() - b.pos.getY());
            boolean beside = Math.abs(a.pos.getX() - b.pos.getX()) + Math.abs(a.pos.getZ() - b.pos.getZ()) == 1;
            if (!beside || a.gate() || b.gate()) continue;
            joined[i] = drop < CLIFF;
            if (drop >= CLIFF) foot(wall, i, true);
        }
        int[][] steep = slope(wall, joined, N);
        // A long steep slope would need a wall as high as a house: it goes down in several drops there.
        while (true) {
            int worst = -1, most = MOST;
            for (int i = 0; i < n; i++) {
                int up = Math.max(steep[0][i], steep[1][i]) - wall.get(i).pos.getY() * N;
                if (up <= most) continue;
                most = up;
                worst = i;
            }
            if (worst < 0) break;
            // The biggest step that it is built up for, on the side where it is higher.
            int way = steep[1][worst] > steep[0][worst] ? 1 : -1, at = -1, drop = 1;
            for (int k = 0, i = worst; k < n; k++, i = Math.floorMod(i + way, n)) {
                int edge = way > 0 ? i : Math.floorMod(i - 1, n), next = Math.floorMod(i + way, n);
                if (!joined[edge]) break;
                int up = wall.get(next).pos.getY() - wall.get(i).pos.getY();
                if (up > drop) {
                    drop = up;
                    at = edge;
                }
                if (steep[way > 0 ? 1 : 0][next] <= wall.get(next).pos.getY() * N) break;
            }
            if (at < 0) break;
            joined[at] = false;
            foot(wall, at, false);
            steep = slope(wall, joined, N);
        }
        int[][] gentle = slope(wall, joined, N / 2);
        for (int i = 0; i < n; i++) {
            Column c = wall.get(i);
            if (c.gate()) continue;
            int first = Integer.lowestOneBit(c.form & (NORTH | EAST | SOUTH | WEST)), y = c.pos.getY() * N;
            int a = Math.min(gentle[0][i], steep[0][i] + EASE) - y, b = Math.min(gentle[1][i], steep[1][i] + EASE) - y;
            boolean turned = first != side(c, wall.get(Math.floorMod(i - 1, n)));
            // At an end there is only one side.
            if (Integer.bitCount(c.form & (NORTH | EAST | SOUTH | WEST)) == 1) a = b = turned ? b : a;
            wall.set(i, c.with(Math.clamp(turned ? b : a, 0, 15) << LIFT | Math.clamp(turned ? a : b, 0, 15) << LIFT + 4));
        }
    }

    /** The side of a column another one is on, or 0. */
    private static int side(Column c, Column o) {
        int dx = o.pos.getX() - c.pos.getX(), dz = o.pos.getZ() - c.pos.getZ();
        return Math.abs(dx) + Math.abs(dz) != 1 ? 0 : dx > 0 ? EAST : dx < 0 ? WEST : dz > 0 ? SOUTH : NORTH;
    }

    private static void foot(List<Column> wall, int edge, boolean both) {
        int next = (edge + 1) % wall.size();
        boolean down = wall.get(edge).pos.getY() > wall.get(next).pos.getY();
        if (both || down) tower(wall, next);
        if (both || !down) tower(wall, edge);
    }

    /** The lowest tops, before and after each column, that go up or down no more than {@code most} in one. */
    private static int[][] slope(List<Column> wall, boolean[] joined, int most) {
        int n = wall.size();
        int[] a = new int[n], b = new int[n];
        for (int i = 0; i < n; i++) a[i] = b[i] = wall.get(i).pos.getY() * N;
        for (boolean more = true; more; ) {
            more = false;
            for (int k = 0; k < 2 * n; k++) {
                int i = k < n ? k : 2 * n - 1 - k, j = (i + 1) % n;
                int was = a[i] + b[i];
                a[i] = Math.max(a[i], b[i] - most);
                b[i] = Math.max(b[i], a[i] - most);
                more |= a[i] + b[i] != was;
                if (!joined[i] || a[j] == b[i]) continue;
                a[j] = b[i] = Math.max(a[j], b[i]);
                more = true;
            }
        }
        return new int[][] {a, b};
    }

    // ---- Building ----

    /** Puts up a column, or nothing for a gate: those are hung. False only if a player is standing there right now. */
    public static boolean raise(ServerLevel level, int tier, Column c, Function<Character, Block> material, int owner, boolean noisy) {
        // The ground may have changed since it was planned.
        if (c.gate() || level.getBlockState(c.pos.below()).getCollisionShape(level, c.pos.below()).isEmpty()) return true;
        AABB box = new AABB(c.pos).expandTowards(0, blocks(tier, c) - 1, 0).inflate(0.1);
        for (var p : level.players()) if (!p.isSpectator() && p.getBoundingBox().intersects(box)) return false;
        for (int up = 0; up < blocks(tier, c); up++) {
            BlockPos p = c.pos.above(up);
            BlockState s = level.getBlockState(p);
            if (!yields(s) && !Road.is(s) || !s.getFluidState().isEmpty()) return true;
            PieceGrid grid = PieceGrid.of(pieces(tier, c, up, material));
            if (grid.isEmpty()) continue;
            put(level, p, WALL, grid, owner);
            if (noisy && up == 0) {
                var sound = grid.pieces().getFirst().material().defaultBlockState().getSounds(level);
                sound.placeSound().ifPresent(x -> level.playSound(null, p, x, SoundSource.BLOCKS, 0.4f, 1.4f));
            }
        }
        return true;
    }

    private static final BlockState WALL = MiniContent.MINI_BLOCK.defaultBlockState().setValue(MiniBlock.PART, MiniBlock.Part.WALL);

    private static void put(ServerLevel level, BlockPos p, BlockState state, PieceGrid grid, int owner) {
        if (level.getBlockState(p) != state) level.setBlock(p, state, FLAGS);
        if (!(level.getBlockEntity(p) instanceof MiniBlockEntity m) || m.guard() == owner && grid.equals(m.grid())) return;
        m.setGuard(owner);
        m.setGrid(grid);
    }

    /** Walls from before they stopped anyone. */
    static void adopt(ServerLevel level, int tier, Column c, int owner) {
        for (int up = 0; up < blocks(tier, c); up++) {
            BlockPos p = c.pos.above(up);
            BlockState s = level.getBlockState(p);
            if (!s.is(MiniContent.MINI_BLOCK) || s.getValue(MiniBlock.PATH) || MiniBlock.part(s) != MiniBlock.Part.NONE || !(level.getBlockEntity(p) instanceof MiniBlockEntity m)) return;
            Piece[] ours = pieces(tier, c, up, k -> Blocks.CLAY);
            for (int i = 0; i < ours.length; i++) if (ours[i] != null && m.grid().get(i % N, i / (N * N), i / N % N) == null) return; // a player's
            put(level, p, WALL, m.grid(), owner);
        }
    }

    // ---- Gates ----

    static boolean isGate(BlockState s) {
        return MiniBlock.part(s) == MiniBlock.Part.GATE;
    }

    private static int gateHeight(int tier) {
        return height(tier, false) + (tier <= EARTH ? 1 : 0);
    }

    /** The side of a gate its door is hung on: towards a neighbour that is not a gate. 0 if there is none. */
    static int hinge(Column c, Column before, Column after) {
        for (Column o : new Column[] {before, after}) {
            if (o.gate()) continue;
            int dx = o.pos.getX() - c.pos.getX(), dz = o.pos.getZ() - c.pos.getZ();
            if (Math.abs(dx) + Math.abs(dz) == 1) return dx > 0 ? EAST : dx < 0 ? WEST : dz > 0 ? SOUTH : NORTH;
        }
        return 0;
    }

    /** Whether a part of the door is in this cell. Open doors stand flat against the side they are hung on. */
    private static boolean door(Column c, int hinge, boolean open, int x, int z) {
        if (open) return hinge == NORTH && z == 0 || hinge == SOUTH && z == N - 1 || hinge == WEST && x == 0 || hinge == EAST && x == N - 1;
        return x == 1 && z == 1 || x == 1 && (z < 1 && has(c, NORTH) || z > 1 && has(c, SOUTH)) || z == 1 && (x < 1 && has(c, WEST) || x > 1 && has(c, EAST));
    }

    /**
     * Hangs a gate, or swings one that is there. A road under it stays, and
     * otherwise it gets a sill. False only if a player is standing in the way.
     */
    static boolean hang(ServerLevel level, int tier, Column c, int hinge, boolean open, Faction folk, int owner) {
        BlockState there = level.getBlockState(c.pos);
        boolean was = isGate(there), road = Road.is(there);
        if (!was && !road && (!yields(there) || !there.getFluidState().isEmpty())) return true;
        if (level.getBlockState(c.pos.below()).getCollisionShape(level, c.pos.below()).isEmpty()) return true;
        int high = gateHeight(tier);
        AABB box = new AABB(c.pos).expandTowards(0, (high - 1) / N, 0);
        if (!open) for (var p : level.players()) if (!p.isSpectator() && p.getBoundingBox().intersects(box)) return false;
        PieceGrid old = level.getBlockEntity(c.pos) instanceof MiniBlockEntity m ? m.grid() : null;
        for (int up = 0; up * N < high; up++) {
            BlockPos p = c.pos.above(up);
            BlockState s = level.getBlockState(p);
            if (up > 0 && !yields(s) && !isGate(s)) break;
            Piece[] out = new Piece[PieceGrid.CELLS];
            for (int y = 0; y < N && y + up * N < high; y++) {
                for (int z = 0; z < N; z++) {
                    for (int x = 0; x < N; x++) {
                        Piece k = null;
                        if (up == 0 && y == 0) k = old != null ? old.get(x, 0, z) : new Piece(tier <= EARTH ? Blocks.COARSE_DIRT : folk.material('b'), Shape.SLAB);
                        else if (door(c, hinge, open, x, z)) k = new Piece(folk.material(y + up * N == high - 1 ? 'l' : 'f'), Shape.CUBE);
                        out[PieceGrid.index(x, y, z)] = k;
                    }
                }
            }
            PieceGrid grid = PieceGrid.of(out);
            BlockState state = MiniContent.MINI_BLOCK.defaultBlockState().setValue(MiniBlock.PART, MiniBlock.Part.GATE)
                    .setValue(MiniBlock.PATH, up == 0 && (road || was && there.getValue(MiniBlock.PATH)));
            if (!grid.isEmpty()) put(level, p, state, grid, owner);
            else if (isGate(s)) level.removeBlock(p, false);
        }
        return true;
    }

    /** Takes a gate away. A road that went through it stays. */
    static void unhang(ServerLevel level, int tier, Column c) {
        for (int up = (gateHeight(tier) - 1) / N; up >= 0; up--) {
            BlockPos p = c.pos.above(up);
            BlockState s = level.getBlockState(p);
            if (!isGate(s)) continue;
            if (!s.getValue(MiniBlock.PATH) || !(level.getBlockEntity(p) instanceof MiniBlockEntity m)) {
                level.removeBlock(p, false);
                continue;
            }
            Piece[] left = new Piece[PieceGrid.CELLS];
            for (int z = 0; z < N; z++) for (int x = 0; x < N; x++) left[PieceGrid.index(x, 0, z)] = m.grid().get(x, 0, z);
            put(level, p, s.setValue(MiniBlock.PART, MiniBlock.Part.NONE), PieceGrid.of(left), -1);
        }
    }

    /** Raiders knock a column down. */
    static void smash(ServerLevel level, int tier, Column c) {
        for (int up = 0; up < Math.max(blocks(tier, c), 2); up++) {
            BlockPos p = c.pos.above(up);
            if (MiniBlock.part(level.getBlockState(p)) == MiniBlock.Part.NONE || !(level.getBlockEntity(p) instanceof MiniBlockEntity m) || m.grid().isEmpty()) continue;
            var of = m.grid().pieces().getLast().material().defaultBlockState();
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, of), p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5, 30, 0.3, 0.3, 0.3, 0.05);
        }
        remove(level, tier, c);
    }

    /** Whether whole blocks are gone from a column that was up. What a player put there instead is no hole. */
    static boolean holed(ServerLevel level, int tier, Column c) {
        if (c.gate()) {
            BlockState s = level.getBlockState(c.pos);
            return s.isAir() || Road.is(s);
        }
        for (int up = 0; up < blocks(tier, c); up++) {
            BlockState s = level.getBlockState(c.pos.above(up));
            if (s.isAir()) return true;
            if (!s.is(MiniContent.MINI_BLOCK) || Road.is(s)) return false;
        }
        return false;
    }

    /** Puts back the blocks that are gone, unless a player is standing there. */
    static void mend(ServerLevel level, int tier, Column c, Function<Character, Block> material, int owner) {
        if (level.getBlockState(c.pos.below()).getCollisionShape(level, c.pos.below()).isEmpty()) return;
        AABB box = new AABB(c.pos).expandTowards(0, blocks(tier, c) - 1, 0).inflate(0.1);
        for (var p : level.players()) if (!p.isSpectator() && p.getBoundingBox().intersects(box)) return;
        for (int up = 0; up < blocks(tier, c); up++) {
            BlockPos p = c.pos.above(up);
            BlockState s = level.getBlockState(p);
            if (!s.isAir()) {
                if (s.is(MiniContent.MINI_BLOCK)) continue;
                return;
            }
            PieceGrid grid = PieceGrid.of(pieces(tier, c, up, material));
            if (grid.isEmpty()) continue;
            put(level, p, WALL, grid, owner);
        }
    }

    /** Takes a column's own pieces away, leaving anything else. */
    static void remove(ServerLevel level, int tier, Column c) {
        take(level, tier, c, y -> 100, RandomSource.create(0));
    }

    /** Weather and neglect: much of the top goes, and little of the foot. */
    static void crumble(ServerLevel level, int tier, Column c, RandomSource random) {
        int h = all(tier, c);
        take(level, tier, c, y -> 10 + 60 * y / h, random);
        // Nobody keeps anyone out any more.
        for (int up = 0; up < blocks(tier, c); up++) {
            BlockState s = level.getBlockState(c.pos.above(up));
            if (MiniBlock.part(s) == MiniBlock.Part.WALL) level.setBlock(c.pos.above(up), s.setValue(MiniBlock.PART, MiniBlock.Part.NONE), FLAGS);
        }
    }

    /** What has nothing under it any more falls too. */
    static void settle(ServerLevel level, int tier, Column c) {
        boolean[] held = new boolean[N * N];
        java.util.Arrays.fill(held, true);
        for (int up = 0; up < blocks(tier, c); up++) {
            MiniBlockEntity m = level.getBlockEntity(c.pos.above(up)) instanceof MiniBlockEntity e ? e : null;
            Piece[] ours = pieces(tier, c, up, k -> Blocks.CLAY), left = new Piece[PieceGrid.CELLS];
            for (int y = 0; y < N; y++) for (int z = 0; z < N; z++) for (int x = 0; x < N; x++) {
                int i = PieceGrid.index(x, y, z);
                Piece now = m == null ? null : m.grid().get(x, y, z);
                left[i] = ours[i] != null && !held[z * N + x] ? null : now;
                held[z * N + x] = left[i] != null;
            }
            if (m == null) continue;
            PieceGrid grid = PieceGrid.of(left);
            if (!grid.equals(m.grid())) m.setGrid(grid);
        }
    }

    /** Whether there is nothing left of a column. */
    static boolean gone(ServerLevel level, int tier, Column c) {
        for (int up = 0; up < blocks(tier, c); up++) if (level.getBlockEntity(c.pos.above(up)) instanceof MiniBlockEntity) return false;
        return true;
    }

    private static void take(ServerLevel level, int tier, Column c, IntUnaryOperator percent, RandomSource random) {
        if (c.gate()) {
            unhang(level, tier, c);
            return;
        }
        if (Road.is(level.getBlockState(c.pos))) return; // a road came through here
        for (int up = 0; up < blocks(tier, c); up++) {
            if (!(level.getBlockEntity(c.pos.above(up)) instanceof MiniBlockEntity m)) continue;
            Piece[] ours = pieces(tier, c, up, k -> Blocks.CLAY), left = new Piece[PieceGrid.CELLS];
            for (int y = 0; y < N; y++) {
                for (int z = 0; z < N; z++) {
                    for (int x = 0; x < N; x++) {
                        int i = PieceGrid.index(x, y, z);
                        boolean gone = ours[i] != null && random.nextInt(100) < percent.applyAsInt(y + up * N);
                        left[i] = gone ? null : m.grid().get(x, y, z);
                    }
                }
            }
            PieceGrid grid = PieceGrid.of(left);
            if (!grid.equals(m.grid())) m.setGrid(grid);
        }
    }

    // ---- Choosing where ----

    /** Finds places for walls, remembering what it has looked at. Good for one plan. */
    static final class Surveyor {
        private static final int[][] SIDES = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
        final Level level;
        private final Map<Long, Integer> floors = new HashMap<>();
        /** Columns already spoken for. */
        final Set<Long> taken = new HashSet<>();
        /** Pieces of our own wall it may touch. It keeps away from all others. */
        final Set<Long> joins = new HashSet<>();
        /** Where there is some of the wall already, which it goes along with. */
        LongPredicate stands = k -> false;
        /** Only for walking on: it needs little headroom, and may pass right beside the city's own buildings. */
        boolean narrow;
        /** Above 1 it heads straight for the goal, which is much quicker over a long way, and seldom any worse. */
        double pull = 1;
        /** Water and cliffs it may go along or across without a wall, or null if it has to stay on the ground. */
        Shore shore;
        private final Keep keep;

        /** Whether a spot may be used at all, and how unwelcome it is. Below 0 means never. */
        interface Keep {
            double cost(int x, int z);
        }

        Surveyor(Level level, Keep keep) {
            this.level = level;
            this.keep = keep;
        }

        /** The first open block above natural ground with room for a wall, or {@link Ground#NONE}. */
        int floor(int x, int z) {
            return floors.computeIfAbsent(key(x, z), k -> look(x, z));
        }

        private int look(int x, int z) {
            if (keep.cost(x, z) < 0 || !Ground.loaded(level, x, z)) return Ground.NONE;
            int y = Ground.top(level, x, z);
            if (y != Ground.NONE && stands.test(key(x, z))) return y;
            boolean wet = narrow && y == Ground.NONE; // walkers get bridges and lily pads
            if (wet) y = Ground.water(level, x, z);
            if (y == Ground.NONE || !wet && (!(narrow ? Ground.clear(level, x, y, z, 1) : room(x, y, z)) || !natural(level.getBlockState(new BlockPos(x, y - 1, z))))) return Ground.NONE;
            for (int[] d : SIDES) {
                if (joins.contains(key(x + d[0], z + d[1])) || stands.test(key(x + d[0], z + d[1]))) continue;
                if (!Ground.loaded(level, x + d[0], z + d[1])) return Ground.NONE;
                for (int up = 0; up < 2; up++) {
                    BlockState s = level.getBlockState(new BlockPos(x + d[0], y + up, z + d[1]));
                    boolean wild = yields(s) || natural(s) || s.is(BlockTags.LEAVES) || s.is(BlockTags.OVERWORLD_NATURAL_LOGS)
                            || Road.is(s) || narrow && (s.is(MiniContent.MINI_BLOCK) || s.is(Blocks.LILY_PAD));
                    if (!wild) return Ground.NONE;
                }
            }
            return y;
        }

        /** Enough open space for a wall, though there may be flowers and leaves in it. */
        private boolean room(int x, int y, int z) {
            for (int up = 0; up < ROOM; up++) {
                BlockState s = level.getBlockState(new BlockPos(x, y + up, z));
                if (!yields(s) && !Road.is(s) && !isGate(s) || !s.getFluidState().isEmpty()) return false;
            }
            return true;
        }

        /** The same, or the top of water or a cliff if those will do. */
        private int stand(int x, int z) {
            if (shore == null || keep.cost(x, z) < 0) return floor(x, z);
            return shore.border(x, z) || shore.wet(x, z) ? shore.top(x, z) : floor(x, z);
        }

        /** Whether this spot of a path needs no wall. */
        boolean free(int x, int z) {
            return shore != null && (shore.border(x, z) || shore.wet(x, z));
        }

        /** What one step costs before anything else. Walls are work, and a stream is only crossed, not gone along. */
        private double step(int x, int z, int up) {
            if (shore == null) return 1 + up * 2;
            // Down a cliff if it must, though there is seldom a need.
            if (shore.border(x, z)) return FREE;
            return shore.wet(x, z) ? 8 : 1 + (up > 2 ? 8 + up * 2 : up * 2);
        }

        private static final double FREE = 0.6;

        /** The nearest usable spot within {@code r}, or null. */
        BlockPos near(int x, int z, int r) {
            // From the middle outwards, as that is mostly free. Looking costs far more than sorting.
            for (int[] d : around(r)) {
                if (taken.contains(key(x + d[0], z + d[1]))) continue;
                int y = stand(x + d[0], z + d[1]);
                if (y != Ground.NONE) return new BlockPos(x + d[0], y, z + d[1]);
            }
            return null;
        }

        private static final Map<Integer, List<int[]>> AROUND = new java.util.concurrent.ConcurrentHashMap<>();

        private static List<int[]> around(int r) {
            return AROUND.computeIfAbsent(r, Surveyor::sorted);
        }

        private static List<int[]> sorted(int r) {
            List<int[]> out = new ArrayList<>();
            for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) out.add(new int[] {dx, dz});
            out.sort(Comparator.comparingInt(d -> d[0] * d[0] + d[1] * d[1]));
            return out;
        }

        /** Side by side steps from one spot to another, both included. Null if there is no way within {@code most} looks. */
        List<BlockPos> path(BlockPos from, BlockPos to, int most) {
            Trail t = new Trail(from, to, most);
            t.look(Long.MAX_VALUE);
            return t.way;
        }

        private record Node(long key, double cost, double guess) {}

        /** Looks for the same, a little at a time. */
        final class Trail {
            private final BlockPos to;
            private final long start, goal;
            private final int most;
            private final Map<Long, Double> best = new HashMap<>();
            private final Map<Long, Long> back = new HashMap<>();
            private final Map<Long, Integer> tops = new HashMap<>();
            private final PriorityQueue<Node> open = new PriorityQueue<>((a, b) -> Double.compare(a.cost + a.guess, b.cost + b.guess));
            private int looks;
            /** What was found, if anything, once it is done. */
            List<BlockPos> way;

            Trail(BlockPos from, BlockPos to, int most) {
                this.to = to;
                this.most = most;
                start = key(from.getX(), from.getZ());
                goal = key(to.getX(), to.getZ());
                floors.put(start, from.getY());
                floors.put(goal, to.getY()); // something of ours may stand at either end
                tops.put(start, from.getY());
                best.put(start, 0.0);
                open.add(new Node(start, 0, 0));
            }

            /** Goes on for about {@code nanos}. True once it is done. */
            boolean look(long nanos) {
                long began = System.nanoTime();
                int since = 0;
                for (; !open.isEmpty() && looks < most; looks++) {
                    // Always a few, or a slow machine would never get there.
                    if (++since % 16 == 0 && System.nanoTime() - began > nanos) return false;
                    Node n = open.poll();
                    if (n.cost > best.get(n.key)) continue;
                    if (n.key == goal) {
                        way = new ArrayList<>();
                        for (Long k = goal; k != null; k = back.get(k)) way.add(new BlockPos((int) (k >> 32), tops.get(k), (int) (long) k));
                        Collections.reverse(way);
                        return true;
                    }
                    step(n);
                }
                return true;
            }

            private void step(Node n) {
                int x = (int) (n.key >> 32), z = (int) n.key, y = tops.get(n.key);
                for (int[] d : SIDES) {
                    int nx = x + d[0], nz = z + d[1];
                    long k = key(nx, nz);
                    if (taken.contains(k) && k != goal) continue;
                    int h = k == goal ? to.getY() : stand(nx, nz);
                    if (h == Ground.NONE) continue;
                    if (shore == null && Math.abs(h - y) > 2) continue;
                    double cost = n.cost + Surveyor.this.step(nx, nz, Math.abs(h - y)) + keep.cost(nx, nz);
                    if (cost < best.getOrDefault(k, Double.MAX_VALUE)) {
                        best.put(k, cost);
                        back.put(k, n.key);
                        tops.put(k, h);
                        open.add(new Node(k, cost, pull * (shore == null ? 1 : FREE) * (Math.abs(to.getX() - nx) + Math.abs(to.getZ() - nz))));
                    }
                }
            }
        }
    }

    /** What makes way for a wall: air and whatever grows wild, but no trunk, and no leaves a player put there. */
    static boolean yields(BlockState s) {
        return s.isAir() || s.canBeReplaced() || s.is(BlockTags.FLOWERS) || s.is(BlockTags.SMALL_FLOWERS) || s.is(BlockTags.LEAVES) && s.hasProperty(LeavesBlock.PERSISTENT) && !s.getValue(LeavesBlock.PERSISTENT);
    }

    /** Ground the world made. Roads, floors, roofs and fields are not. */
    static boolean natural(BlockState s) {
        return s.is(BlockTags.SUBSTRATE_OVERWORLD) || s.is(BlockTags.SAND) || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.BADLANDS_TERRACOTTA)
                || s.is(BlockTags.ICE) || s.is(BlockTags.SNOW) || s.is(Blocks.GRAVEL) || s.is(Blocks.SANDSTONE) || s.is(Blocks.RED_SANDSTONE);
    }

    static long key(int x, int z) {
        return (long) x << 32 | z & 0xFFFFFFFFL;
    }

    /** Cuts out detours that come back right beside where they left. */
    static List<BlockPos> straighten(List<BlockPos> path) {
        List<BlockPos> out = new ArrayList<>();
        for (int i = 0; i < path.size(); i++) {
            BlockPos p = path.get(i);
            out.add(p);
            // Never far enough to cut off a side of a whole ring.
            for (int j = Math.min(i + 24, path.size() - 1); j > i + 1; j--) {
                BlockPos q = path.get(j);
                boolean beside = Math.abs(q.getX() - p.getX()) + Math.abs(q.getZ() - p.getZ()) == 1 && Math.abs(q.getY() - p.getY()) <= 2;
                if (!beside) continue;
                i = j - 1;
                break;
            }
        }
        return out;
    }

    /** Joins neighbours up. {@code round} also joins the last to the first. */
    static List<Column> join(List<BlockPos> path, boolean round) {
        List<Column> out = new ArrayList<>();
        for (int i = 0; i < path.size(); i++) {
            BlockPos p = path.get(i);
            int form = 0;
            for (int j : new int[] {i - 1, i + 1}) {
                if (round) j = Math.floorMod(j, path.size());
                if (j < 0 || j >= path.size()) continue;
                int dx = path.get(j).getX() - p.getX(), dz = path.get(j).getZ() - p.getZ();
                if (Math.abs(dx) + Math.abs(dz) == 1) form |= dx > 0 ? EAST : dx < 0 ? WEST : dz > 0 ? SOUTH : NORTH;
            }
            out.add(new Column(p, form));
        }
        return out;
    }

    /** Opens a gate two blocks wide at column {@code i}, with a tower on each side. */
    static void gate(List<Column> wall, int i) {
        int n = wall.size();
        if (n < 8) return;
        for (int k = -1; k <= 2; k++) {
            int at = Math.floorMod(i + k, n);
            wall.set(at, wall.get(at).with(k == 0 || k == 1 ? GATE : TOWER));
        }
    }

    static void tower(List<Column> wall, int i) {
        wall.set(i, wall.get(i).with(TOWER));
    }
}

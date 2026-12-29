package dev.clayfolk.city;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.LongStream;
import net.minecraft.core.BlockPos;

/** What has been put up of a wall between two cities. It is built in legs, each when a player is near. */
final class LongWall {
    static final Codec<LongWall> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.LONG.listOf().fieldOf("line").forGetter(w -> w.line),
            Codec.INT.listOf().fieldOf("done").forGetter(w -> List.copyOf(w.done)),
            Codec.unboundedMap(Codec.STRING.xmap(Integer::valueOf, String::valueOf), BlockPos.CODEC).fieldOf("posts").forGetter(w -> w.posts),
            Codec.INT.optionalFieldOf("faction", -1).forGetter(w -> w.faction),
            Stretch.CODEC.listOf().optionalFieldOf("stretches").forGetter(w -> Optional.of(w.stretches)),
            Codec.BOOL.optionalFieldOf("old", true).forGetter(w -> w.old),
            Codec.BOOL.optionalFieldOf("left", false).forGetter(w -> w.left)).apply(i, LongWall::new));

    /** Both cities and both ends, in the core's terms. If any of it changes, it is another wall. */
    final List<Long> line;
    final Set<Integer> done;
    /** Where legs meet, by the number of the leg that starts there. */
    final Map<Integer, BlockPos> posts;
    /** Whose it is, or -1 while nobody knows. */
    int faction = -1;
    /** The legs that are really there, and not just water or a cliff. */
    final List<Stretch> stretches;
    /** From before there were gates, so it has gaps, and stops nobody. Each leg is looked at once more. */
    final boolean old;
    /** Nobody looks after it any more, so its gates are gone, and it slowly crumbles. False for all that are kept up. */
    boolean left;
    /** What {@link LongMend} remembers: pieces too few to tell of yet, and when it last told of any. */
    double loose;
    long told = Long.MIN_VALUE / 2;

    LongWall(List<Long> line, List<Integer> done, Map<Integer, BlockPos> posts) {
        this(line, done, posts, -1, Optional.of(List.of()), false, false);
    }

    private LongWall(List<Long> line, List<Integer> done, Map<Integer, BlockPos> posts, int faction, Optional<List<Stretch>> stretches, boolean old, boolean left) {
        this.line = List.copyOf(line);
        this.done = new HashSet<>(stretches.isEmpty() ? List.of() : done);
        this.posts = new HashMap<>(posts);
        this.faction = faction;
        this.stretches = new ArrayList<>(stretches.orElse(List.of()));
        this.old = old;
        this.left = left;
    }

    static List<Long> line(CoreView.LongWall w) {
        return List.of((long) w.city(), (long) w.to(), w.x0(), w.z0(), w.x1(), w.z1());
    }

    /** The city that looks after it. */
    int owner() {
        return (int) (long) line.getFirst();
    }

    /** The friend it leads to. */
    int other() {
        return (int) (long) line.get(1);
    }

    /** One leg from end to end. Its gates are kept with the side each is hung on. */
    static final class Stretch {
        static final Codec<Stretch> CODEC = RecordCodecBuilder.create(i -> i.group(
                BlockPos.CODEC.fieldOf("from").forGetter(s -> s.from),
                BlockPos.CODEC.fieldOf("to").forGetter(s -> s.to),
                Wall.COLUMNS.fieldOf("gates").forGetter(s -> s.columns),
                Codec.INT_STREAM.fieldOf("hinges").forGetter(s -> s.hinges.stream().mapToInt(x -> x)),
                Codec.LONG_STREAM.optionalFieldOf("shore", LongStream.empty()).forGetter(s -> s.shore.stream().mapToLong(x -> x)),
                Wall.COLUMNS.optionalFieldOf("wall", List.of()).forGetter(s -> s.wall),
                Codec.INT.listOf().optionalFieldOf("gaps", List.of()).forGetter(s -> List.copyOf(s.gaps)))
                .apply(i, (a, b, c, h, w, l, g) -> {
                    Stretch s = new Stretch(a, b, c, h.boxed().toList(), w.boxed().collect(Collectors.toSet()), l);
                    s.gaps.addAll(g);
                    return s;
                }));

        final BlockPos from, to;
        final List<Wall.Column> columns;
        final List<Integer> hinges;
        final List<Ring.Gate> gates = new ArrayList<>();
        /** The water and cliffs it leaves to keep people out, by {@link Wall#key}. */
        final Set<Long> shore;
        /** The rest of it, between the gates, for as long as anything is left. Empty for walls from older saves. */
        final List<Wall.Column> wall;
        /** Holes the core knows of: columns of the wall by their place in it, and then those of gates. */
        final TreeSet<Integer> gaps = new TreeSet<>();
        /** Which columns were looked at and mended last. */
        int looked, mended = -1;

        Stretch(BlockPos from, BlockPos to, List<Wall.Column> columns, List<Integer> hinges, Set<Long> shore, List<Wall.Column> wall) {
            this.wall = new ArrayList<>(wall);
            this.shore = Set.copyOf(shore);
            this.from = from;
            this.to = to;
            this.columns = List.copyOf(columns);
            this.hinges = List.copyOf(hinges);
            for (int i = 0; i < Math.min(columns.size(), hinges.size()); i++) {
                boolean on = i > 0 && beside(columns.get(i - 1).pos(), columns.get(i).pos());
                if (!on) gates.add(new Ring.Gate());
                gates.getLast().columns.add(i);
            }
        }

        /** Picks the gates out of a whole leg along this path. */
        static Stretch of(List<BlockPos> path, List<Wall.Column> wall, Set<Long> shore) {
            int[] gates = IntStream.range(0, wall.size()).filter(i -> wall.get(i).gate()).toArray();
            return new Stretch(path.getFirst(), path.getLast(), IntStream.of(gates).mapToObj(wall::get).toList(),
                    IntStream.of(gates).mapToObj(i -> Wall.hinge(wall.get(i), wall.get(Math.max(0, i - 1)), wall.get(Math.min(wall.size() - 1, i + 1)))).toList(), shore, wall.stream().filter(c -> !c.gate()).toList());
        }

        int size() {
            return wall.size() + columns.size();
        }

        /** A column of the wall, or of a gate, by its place among {@link #gaps}. */
        Wall.Column column(int i) {
            return i < wall.size() ? wall.get(i) : columns.get(i - wall.size());
        }

        private static boolean beside(BlockPos a, BlockPos b) {
            return Math.abs(a.getX() - b.getX()) + Math.abs(a.getZ() - b.getZ()) == 1;
        }
    }
}

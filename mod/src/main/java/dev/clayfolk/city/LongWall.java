package dev.clayfolk.city;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;

/** What has been put up of a wall between two cities. It is built in legs, each when a player is near. */
final class LongWall {
    static final Codec<LongWall> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.LONG.listOf().fieldOf("line").forGetter(w -> w.line),
            Codec.INT.listOf().fieldOf("done").forGetter(w -> List.copyOf(w.done)),
            Codec.unboundedMap(Codec.STRING.xmap(Integer::valueOf, String::valueOf), BlockPos.CODEC).fieldOf("posts").forGetter(w -> w.posts)).apply(i, LongWall::new));

    /** Both cities and both ends, in the core's terms. If any of it changes, it is another wall. */
    final List<Long> line;
    final Set<Integer> done;
    /** Where legs meet, by the number of the leg that starts there. */
    final Map<Integer, BlockPos> posts;

    LongWall(List<Long> line, List<Integer> done, Map<Integer, BlockPos> posts) {
        this.line = List.copyOf(line);
        this.done = new HashSet<>(done);
        this.posts = new HashMap<>(posts);
    }
}

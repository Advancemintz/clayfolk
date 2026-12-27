package dev.clayfolk.city;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;

/** What has been laid of the road between two settlements. It is laid in legs, each when a player is near. */
final class Highway {
    private static final Codec<Integer> NUMBER = Codec.STRING.xmap(Integer::valueOf, String::valueOf);
    static final Codec<Highway> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.LONG.listOf().fieldOf("line").forGetter(h -> h.line),
            Codec.unboundedMap(NUMBER, Road.CODEC).fieldOf("legs").forGetter(h -> h.legs),
            Codec.unboundedMap(NUMBER, BlockPos.CODEC).fieldOf("posts").forGetter(h -> h.posts)).apply(i, Highway::new));

    /** Both settlements and where they are, in the core's terms. */
    final List<Long> line;
    final Map<Integer, Road> legs;
    /** Where legs meet, by the number of the leg that starts there. */
    final Map<Integer, BlockPos> posts;

    Highway(List<Long> line, Map<Integer, Road> legs, Map<Integer, BlockPos> posts) {
        this.line = List.copyOf(line);
        this.legs = new HashMap<>(legs);
        this.posts = new HashMap<>(posts);
    }
}

package dev.clayfolk.under;

import static dev.clayfolk.mini.MiniContent.id;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.NoiseBiomeResolver;

/** Tells the game which land is where, from {@link Lands}. Under every land lie the grottos. */
public final class UnderBiomes extends BiomeSource {
    public static final ResourceKey<Biome> GROTTOS = key("glaze_grottos");
    /** How far under the ground the grottos start. */
    static final int ROOF = 12;

    public static final MapCodec<UnderBiomes> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            RegistryOps.retrieveElement(key(Lands.Land.SLIPMARSH.id())), RegistryOps.retrieveElement(key(Lands.Land.COIL_DOWNS.id())),
            RegistryOps.retrieveElement(key(Lands.Land.LEATHERHARD_STEPPE.id())), RegistryOps.retrieveElement(key(Lands.Land.BONEDRY_FLATS.id())),
            RegistryOps.retrieveElement(key(Lands.Land.SHARDWASTES.id())), RegistryOps.retrieveElement(key(Lands.Land.KILNLANDS.id())),
            RegistryOps.retrieveElement(key(Lands.Land.KAOLIN_HEIGHTS.id())), RegistryOps.retrieveElement(key(Lands.Land.GREAT_KILN.id())),
            RegistryOps.retrieveElement(GROTTOS)).apply(i, i.stable((a, b, c, d, e, f, g, h, under) -> new UnderBiomes(List.of(a, b, c, d, e, f, g, h), under))));

    private final Map<Lands.Land, Holder<Biome>> above = new EnumMap<>(Lands.Land.class);
    private final Holder<Biome> under;
    /** Set by the generator once the seed is known. */
    volatile Lands lands = new Lands(0);

    private UnderBiomes(List<Holder<Biome>> above, Holder<Biome> under) {
        for (Lands.Land l : Lands.Land.values()) this.above.put(l, above.get(l.ordinal()));
        this.under = under;
    }

    public static ResourceKey<Biome> key(String name) {
        return ResourceKey.create(Registries.BIOME, id(name));
    }

    @Override
    protected MapCodec<UnderBiomes> codec() {
        return CODEC;
    }

    @Override
    protected Stream<Holder<Biome>> collectPossibleBiomes() {
        return Stream.concat(above.values().stream(), Stream.of(under));
    }

    @Override
    public NoiseBiomeResolver createResolver(Climate.Sampler sampler) {
        return (qx, qy, qz) -> {
            Lands l = lands;
            int x = (qx << 2) + 2, z = (qz << 2) + 2;
            return (qy << 2) + 3 < l.height(x, z) - ROOF ? under : above.get(l.land(x, z));
        };
    }
}

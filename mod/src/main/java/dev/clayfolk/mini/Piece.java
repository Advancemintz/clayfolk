package dev.clayfolk.mini;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.state.BlockState;

/** One quarter-size building piece: a material and a shape. */
public record Piece(Block material, Shape shape) {
    /** If a material's mod is removed, its pieces turn to clay instead of vanishing. */
    private static final Codec<Block> MATERIAL = BuiltInRegistries.BLOCK.byNameCodec().orElse(Blocks.CLAY);

    public static final Codec<Piece> CODEC = RecordCodecBuilder.create(i -> i.group(
            MATERIAL.fieldOf("material").forGetter(Piece::material),
            Shape.CODEC.optionalFieldOf("shape", Shape.CUBE).forGetter(Piece::shape)).apply(i, Piece::new));
    public static final StreamCodec<RegistryFriendlyByteBuf, Piece> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.registry(Registries.BLOCK), Piece::material, Shape.STREAM_CODEC, Piece::shape, Piece::new);

    /** Ordinary full blocks only: nothing with contents, moving parts or no item. */
    public static boolean canBeMadeFrom(Block block) {
        BlockState state = block.defaultBlockState();
        return !(block instanceof EntityBlock) && block.asItem() != Items.AIR
                && state.getDestroySpeed(EmptyBlockGetter.INSTANCE, BlockPos.ZERO) >= 0
                && state.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
    }

    /** True if nothing can be seen through a full cube of this. */
    public boolean solid() {
        return shape == Shape.CUBE && material.defaultBlockState().isSolidRender();
    }

    /** As it is carried about, so that pieces stack whichever way they faced. */
    public Piece loose() {
        return withShape(shape.loose());
    }

    public Piece withShape(Shape s) {
        return new Piece(material, s);
    }
}

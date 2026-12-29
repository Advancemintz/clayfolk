package dev.clayfolk.under;

import static dev.clayfolk.mini.MiniContent.id;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** What is hot enough to bake clay that lies against it. */
public final class Heat {
    /** Hot whenever it is there: fire and the like. */
    public static final TagKey<Block> ALWAYS = TagKey.create(Registries.BLOCK, id("bakes_clay"));
    /** Hot while it burns: a kiln, a campfire. */
    public static final TagKey<Block> LIT = TagKey.create(Registries.BLOCK, id("bakes_clay_when_lit"));

    private Heat() {}

    public static boolean is(BlockState state) {
        if (state.is(ALWAYS) || state.getFluidState().is(FluidTags.LAVA)) return true;
        return state.is(LIT) && state.hasProperty(BlockStateProperties.LIT) && state.getValue(BlockStateProperties.LIT);
    }

    /** Whether something hot touches this block on one of its six sides. */
    public static boolean beside(BlockGetter level, BlockPos pos) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (Direction d : Direction.values()) {
            if (is(level.getBlockState(at.setWithOffset(pos, d)))) return true;
        }
        return false;
    }
}

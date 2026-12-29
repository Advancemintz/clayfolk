package dev.clayfolk.towns;

import dev.clayfolk.city.Placed;
import dev.clayfolk.under.UnderContent;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.material.Fluids;

/**
 * Puts the blocks of a building into the land below. It only ever takes the place of air, plants, slip and the ground
 * that the land was made with, and never of anything somebody put there.
 */
public final class Raise {
    /** What the wet lands are made of. */
    private static final Set<Block> NATURAL = Set.of(UnderContent.MARL, UnderContent.UMBER, UnderContent.CLAY_TURF, UnderContent.COILED_CLAY, UnderContent.TAPROOT,
            UnderContent.STREAKED_CLAY, UnderContent.REED, Blocks.MUD, Blocks.CLAY);
    /** How far down a floor is propped up where the ground falls away. */
    private static final int PROP = 10;

    private Raise() {}

    /** Whether a town may put something here. */
    public static boolean free(ServerLevel level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        if (!s.isAir() && !s.canBeReplaced() && !NATURAL.contains(s.getBlock())) return false;
        return !Placed.is(level, pos);
    }

    /** Whether this is ground as the land was made, and nobody's. */
    public static boolean natural(ServerLevel level, BlockPos pos) {
        return NATURAL.contains(level.getBlockState(pos).getBlock()) && !Placed.is(level, pos);
    }

    /** Sets one block of a building. False if something of somebody's is in the way, which then stays. */
    public static boolean put(ServerLevel level, BlockPos pos, Plan.Cell c, Palette palette) {
        switch (c.kind()) {
            case Plan.KEEP -> {
                return true;
            }
            case Plan.AIR, Plan.POST -> {
                BlockState now = level.getBlockState(pos);
                if (now.isAir()) return true;
                // Slip is left where it is: a room is never dug below it.
                if (!now.getFluidState().isEmpty() || !free(level, pos)) return false;
                return set(level, pos, Blocks.AIR.defaultBlockState());
            }
            case Plan.DOOR -> {
                if (!free(level, pos) || !free(level, pos.above())) return false;
                // A door hangs at the side of its block that it does not face, and this one is to hang at the outside.
                BlockState door = Palette.block("mangrove_door").defaultBlockState().setValue(DoorBlock.FACING, Palette.WAYS[c.facing() & 3].getOpposite());
                set(level, pos, door.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
                return set(level, pos.above(), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
            }
            case Plan.BED -> {
                Direction head = Palette.WAYS[c.facing() & 3];
                if (!free(level, pos) || !free(level, pos.relative(head))) return false;
                BlockState bed = Blocks.BED.pick(palette.faction().dye).defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, head);
                set(level, pos, bed.setValue(BlockStateProperties.BED_PART, BedPart.FOOT));
                return set(level, pos.relative(head), bed.setValue(BlockStateProperties.BED_PART, BedPart.HEAD));
            }
            default -> {
                BlockState s = palette.plain(c);
                if (s == null) throw new IllegalArgumentException("a building of the Soft has the letter " + c.kind());
                if (level.getBlockState(pos) == s) return true;
                if (!free(level, pos)) return false;
                set(level, pos, s);
                if (c.y() == 0) prop(level, pos, palette);
                return true;
            }
        }
    }

    /** Fills in under a floor, down to the ground. */
    private static void prop(ServerLevel level, BlockPos floor, Palette palette) {
        BlockPos.MutableBlockPos p = floor.mutable();
        for (int i = 0; i < PROP; i++) {
            BlockState s = level.getBlockState(p.move(Direction.DOWN));
            boolean open = s.isAir() || s.canBeReplaced() || s.getFluidState().is(Fluids.WATER);
            if (!open || Placed.is(level, p)) return;
            set(level, p, UnderContent.MARL.defaultBlockState());
        }
    }

    private static boolean set(ServerLevel level, BlockPos pos, BlockState s) {
        // Without telling the blocks around: a ladder whose wall is not up yet would fall off.
        return level.setBlock(pos, s, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }
}

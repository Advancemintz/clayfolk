package dev.clayfolk.city;

import dev.clayfolk.mini.MiniContent;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.StructureTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

/** Whether somebody has built near a place, told by blocks that do not come about on their own. */
final class Built {
    private static final List<TagKey<Block>> MADE = List.of(BlockTags.BEDS, BlockTags.DOORS, BlockTags.TRAPDOORS, BlockTags.PLANKS, BlockTags.STAIRS,
            BlockTags.SLABS, BlockTags.FENCES, BlockTags.FENCE_GATES, BlockTags.WALLS, BlockTags.WOOL, BlockTags.WOOL_CARPETS, BlockTags.RAILS,
            BlockTags.STONE_BRICKS, BlockTags.CAMPFIRES, BlockTags.LANTERNS);
    private static final List<Block> THINGS = List.of(Blocks.TORCH, Blocks.WALL_TORCH, Blocks.COBBLESTONE, Blocks.GLASS, Blocks.GLASS_PANE, Blocks.BRICKS,
            Blocks.CRAFTING_TABLE, Blocks.FARMLAND, Blocks.DIRT_PATH, Blocks.HAY_BLOCK, Blocks.BOOKSHELF, Blocks.LADDER, Blocks.SMOOTH_STONE, Blocks.REDSTONE_WIRE);

    private Built() {}

    static boolean made(BlockState s) {
        if (s.isAir()) return false;
        if (s.hasBlockEntity() || s.is(MiniContent.MINI_BLOCK)) return true;
        for (TagKey<Block> t : MADE) if (s.is(t)) return true;
        return THINGS.contains(s.getBlock());
    }

    /**
     * Whether there is any within {@code r} blocks each way, apart from those that are {@code ours}. Land that
     * is not loaded cannot be seen, so it counts as built on.
     */
    static boolean near(ServerLevel level, BlockPos at, int r, Predicate<BlockPos> ours) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int low = Math.max(at.getY() - r, level.getMinY()), high = Math.min(at.getY() + r, level.getMaxY());
        for (int cx = at.getX() - r >> 4; cx <= at.getX() + r >> 4; cx++) {
            for (int cz = at.getZ() - r >> 4; cz <= at.getZ() + r >> 4; cz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) return true;
                for (int sy = low >> 4; sy <= high >> 4; sy++) {
                    LevelChunkSection part = chunk.getSection(level.getSectionIndexFromSectionY(sy));
                    // Most of the world has none of it, and that is quick to see.
                    if (part.hasOnlyAir() || !part.maybeHas(Built::made)) continue;
                    int bx = SectionPos.sectionToBlockCoord(cx), by = SectionPos.sectionToBlockCoord(sy), bz = SectionPos.sectionToBlockCoord(cz);
                    for (int x = Math.max(bx, at.getX() - r); x <= Math.min(bx + 15, at.getX() + r); x++) {
                        for (int y = Math.max(by, low); y <= Math.min(by + 15, high); y++) {
                            for (int z = Math.max(bz, at.getZ() - r); z <= Math.min(bz + 15, at.getZ() + r); z++) {
                                if (made(part.getBlockState(x & 15, y & 15, z & 15)) && !ours.test(p.set(x, y, z)) && !old(level, p)) return true;
                            }
                        }
                    }
                }
            }
        }
        return false;
    }

    /** Mineshafts were there before anyone. */
    private static boolean old(ServerLevel level, BlockPos p) {
        var shaft = level.structureManager().getStructureWithPieceAt(p, StructureTags.MINESHAFT);
        return shaft != null;
    }
}

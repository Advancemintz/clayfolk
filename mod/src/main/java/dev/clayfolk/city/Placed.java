package dev.clayfolk.city;

import com.mojang.serialization.Codec;
import dev.clayfolk.mini.MiniContent;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.List;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Which blocks players have put down, saved with each chunk, so that those who dig stay away from
 * what somebody built. Older builds are known only by things that do not grow in the wild.
 */
public final class Placed {
    private static final AttachmentType<IntOpenHashSet> SPOTS = AttachmentRegistry.createPersistent(MiniContent.id("placed"),
            Codec.INT.listOf().xmap(IntOpenHashSet::new, List::copyOf));

    private Placed() {}

    public static void register() {
        PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, entity) -> {
            if (level instanceof ServerLevel s) remove(s, pos);
        });
    }

    public static void add(ServerLevel level, BlockPos pos) {
        LevelChunk c = level.getChunkAt(pos);
        IntOpenHashSet spots = c.getAttached(SPOTS);
        if (spots != null && spots.contains(pack(pos))) return;
        // Always a new one, as an attachment must not change behind the chunk's back.
        spots = spots == null ? new IntOpenHashSet() : new IntOpenHashSet(spots);
        spots.add(pack(pos));
        c.setAttached(SPOTS, spots);
    }

    private static void remove(ServerLevel level, BlockPos pos) {
        LevelChunk c = level.getChunkAt(pos);
        IntOpenHashSet spots = c.getAttached(SPOTS);
        if (spots == null || !spots.contains(pack(pos))) return;
        spots = new IntOpenHashSet(spots);
        spots.remove(pack(pos));
        c.setAttached(SPOTS, spots);
    }

    /** The same, but also just after it was broken. */
    static boolean was(ServerLevel level, BlockPos pos) {
        IntOpenHashSet spots = level.getChunkAt(pos).getAttached(SPOTS);
        return spots != null && spots.contains(pack(pos));
    }

    /** Whether a player put this very block here. */
    public static boolean is(ServerLevel level, BlockPos pos) {
        IntOpenHashSet spots = level.getChunkAt(pos).getAttached(SPOTS);
        return spots != null && spots.contains(pack(pos)) && !level.getBlockState(pos).isAir();
    }

    /** Whether anything within {@code reach} blocks, in each direction, was built by somebody. */
    public static boolean near(ServerLevel level, BlockPos pos, int reach) {
        return near(level, pos, reach, p -> false);
    }

    /**
     * The same, but for what {@code ours} says is known to be somebody else's, like torches in a mine
     * of the city's own. True too if some of the land is not loaded, as nobody knows what is there.
     */
    public static boolean near(ServerLevel level, BlockPos pos, int reach, Predicate<BlockPos> ours) {
        BlockPos low = pos.offset(-reach, -reach, -reach), high = pos.offset(reach, reach, reach);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int cx = low.getX() >> 4; cx <= high.getX() >> 4; cx++) {
            for (int cz = low.getZ() >> 4; cz <= high.getZ() >> 4; cz++) {
                LevelChunk c = level.getChunkSource().getChunkNow(cx, cz);
                if (c == null) return true;
                IntOpenHashSet spots = c.getAttached(SPOTS);
                if (spots != null) {
                    for (int s : spots) {
                        p.set((cx << 4) + (s & 15), (s >> 8) - LOW, (cz << 4) + (s >> 4 & 15));
                        // It may have been blown up since.
                        if (inside(p, low, high) && !c.getBlockState(p).isAir() && !ours.test(p)) return true;
                    }
                }
                for (int sy = Math.max(low.getY() >> 4, level.getMinSectionY()); sy <= Math.min(high.getY() >> 4, level.getMaxSectionY()); sy++) {
                    LevelChunkSection section = c.getSection(level.getSectionIndexFromSectionY(sy));
                    if (section.hasOnlyAir() || !section.maybeHas(Placed::made)) continue;
                    BlockPos from = SectionPos.of(cx, sy, cz).origin();
                    for (int i = 0; i < 4096; i++) {
                        p.set(from.getX() + (i & 15), from.getY() + (i >> 8), from.getZ() + (i >> 4 & 15));
                        if (inside(p, low, high) && made(section.getBlockState(i & 15, i >> 8, i >> 4 & 15)) && !ours.test(p) && !old(level, p)) return true;
                    }
                }
            }
        }
        return false;
    }

    /** Every column of a chunk with something somebody built, at most a little below the surface. None if it is not loaded. */
    static LongSet columns(ServerLevel level, int cx, int cz) {
        LongSet out = new LongOpenHashSet();
        LevelChunk c = level.getChunkSource().getChunkNow(cx, cz);
        if (c == null) return out;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        IntOpenHashSet spots = c.getAttached(SPOTS);
        if (spots != null) {
            for (int s : spots) {
                p.set((cx << 4) + (s & 15), (s >> 8) - LOW, (cz << 4) + (s >> 4 & 15));
                if (shallow(c, p) && !c.getBlockState(p).isAir()) out.add(Wall.key(p.getX(), p.getZ()));
            }
        }
        for (int i = 0; i < c.getSectionsCount(); i++) {
            LevelChunkSection section = c.getSection(i);
            if (section.hasOnlyAir() || !section.maybeHas(Placed::made)) continue;
            BlockPos from = SectionPos.of(cx, level.getSectionYFromSectionIndex(i), cz).origin();
            for (int k = 0; k < 4096; k++) {
                p.set(from.getX() + (k & 15), from.getY() + (k >> 8), from.getZ() + (k >> 4 & 15));
                if (made(section.getBlockState(k & 15, k >> 8, k >> 4 & 15)) && shallow(c, p)) out.add(Wall.key(p.getX(), p.getZ()));
            }
        }
        return out;
    }

    private static boolean shallow(LevelChunk c, BlockPos p) {
        return p.getY() >= c.getHeight(Heightmap.Types.WORLD_SURFACE, p.getX() & 15, p.getZ() & 15) - 8;
    }

    /** Things that somebody must have made. */
    private static boolean made(BlockState s) {
        return s.is(BlockTags.BEDS) || s.is(BlockTags.DOORS) || s.is(BlockTags.TRAPDOORS) || s.is(BlockTags.PLANKS) || s.is(BlockTags.FENCES)
                || s.is(BlockTags.BANNERS) || s.is(BlockTags.ALL_SIGNS) || s.is(BlockTags.WOOL_CARPETS)
                || s.is(Blocks.TORCH) || s.is(Blocks.WALL_TORCH) || s.is(Blocks.LANTERN) || s.is(Blocks.CHEST) || s.is(Blocks.BARREL) || s.is(Blocks.CRAFTING_TABLE)
                || s.is(Blocks.FURNACE) || s.is(Blocks.GLASS) || s.is(Blocks.GLASS_PANE) || s.is(Blocks.FARMLAND) || s.is(Blocks.LADDER);
    }

    /** Nobody minds what is taken from an abandoned mine. */
    private static boolean old(ServerLevel level, BlockPos p) {
        return level.structureManager().getStructureWithPieceAt(p, StructureTags.MINESHAFT) != null;
    }

    private static boolean inside(BlockPos p, BlockPos low, BlockPos high) {
        return p.getX() >= low.getX() && p.getX() <= high.getX() && p.getY() >= low.getY() && p.getY() <= high.getY() && p.getZ() >= low.getZ() && p.getZ() <= high.getZ();
    }

    /** Where in its chunk a block is. Worlds are at most 4096 high. */
    private static final int LOW = 2048;

    private static int pack(BlockPos p) {
        return p.getX() & 15 | (p.getZ() & 15) << 4 | p.getY() + LOW << 8;
    }
}

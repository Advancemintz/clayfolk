package dev.clayfolk.city;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** A clay deposit as real clay blocks in the ground, taken away as it is dug. */
final class Pit {
    static final Codec<Pit> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("deposit").forGetter(p -> p.deposit),
            BlockPos.CODEC.fieldOf("center").forGetter(p -> p.center),
            BlockPos.CODEC.listOf().fieldOf("clay").forGetter(p -> p.clay)).apply(i, Pit::new));

    final int deposit;
    final BlockPos center;
    /** Clay still in the ground, next to be dug first. */
    final List<BlockPos> clay;

    private Pit(int deposit, BlockPos center, List<BlockPos> clay) {
        this.deposit = deposit;
        this.center = center;
        this.clay = new ArrayList<>(clay);
    }

    static int blocks(long pieces) {
        return (int) ((pieces + 63) / 64);
    }

    /** How far from the middle a new pit may need to read. */
    static int reach(long pieces) {
        return (int) Math.ceil(Math.sqrt(blocks(pieces) / 2.0 / Math.PI)) + 2;
    }

    /** Swaps natural ground for clay in a rough bowl, a little each tick. */
    static final class Opening {
        private record Spot(BlockPos at, double order) {}

        final BlockPos near;
        final int reach;
        private final ServerLevel level;
        private final int deposit, want;
        private final List<Spot> spots = new ArrayList<>();
        private BlockPos center;
        private List<BlockPos> used;
        private int column, placed;

        Opening(ServerLevel level, int deposit, BlockPos near, long pieces) {
            this.level = level;
            this.deposit = deposit;
            this.near = near;
            want = blocks(pieces);
            reach = reach(pieces);
        }

        /** The finished pit, or null if there is more to do after {@code nanos}. The area must be loaded. */
        Pit look(long nanos) {
            long until = System.nanoTime() + nanos;
            int x = near.getX(), z = near.getZ(), side = reach * 2 + 1;
            if (center == null) {
                int y = Ground.top(level, x, z);
                center = new BlockPos(x, y == Ground.NONE ? level.getSeaLevel() : y, z);
            }
            for (; column < side * side; column++) {
                if (System.nanoTime() - until > 0) return null;
                survey(column / side - reach, column % side - reach);
            }
            if (used == null) {
                spots.sort(Comparator.comparingDouble(Spot::order).thenComparingLong(s -> s.at.asLong()));
                used = new ArrayList<>(spots.stream().limit(want).map(Spot::at).toList());
                return null;
            }
            for (; placed < used.size(); placed++) {
                if (System.nanoTime() - until > 0) return null;
                BlockPos p = used.get(placed), above = p.above();
                // Someone may have dug or built here since it was looked at.
                if (!natural(level.getBlockState(p))) continue;
                BlockState over = level.getBlockState(above);
                if (over.canBeReplaced() && !over.isAir()) level.removeBlock(above, false);
                level.setBlock(p, Blocks.CLAY.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
            // Dug from the top down, working outward.
            used.sort(Comparator.comparingInt((BlockPos p) -> -p.getY()).thenComparingDouble(p -> p.distSqr(center)));
            return new Pit(deposit, center, used);
        }

        private void survey(int dx, int dz) {
            int x = near.getX() + dx, z = near.getZ() + dz;
            if (built(level, x, z)) return;
            int top = Ground.top(level, x, z);
            if (top == Ground.NONE || Math.abs(top - center.getY()) > 5) return;
            for (int down = 1; down <= 3; down++) {
                BlockPos p = new BlockPos(x, top - down, z);
                // A bowl: near the middle first, deeper blocks a little later.
                if (natural(level.getBlockState(p))) spots.add(new Spot(p, Math.sqrt(dx * dx + dz * dz) + 1.2 * (down - 1)));
            }
        }
    }

    /** True if somebody has built at this spot or right beside it, which clay must never replace. */
    private static boolean built(ServerLevel level, int x, int z) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                int top = Ground.loaded(level, x + dx, z + dz) ? Ground.top(level, x + dx, z + dz) : Ground.NONE;
                if (top == Ground.NONE) continue;
                for (int y = top - 4; y <= top + 3; y++) {
                    BlockState s = level.getBlockState(p.set(x + dx, y, z + dz));
                    // Air under the surface is a roof, or a cave too near it.
                    if (y < top && s.isAir()) return true;
                    if (!s.isAir() && !s.canBeReplaced() && s.getFluidState().isEmpty() && s.isSolidRender() && !natural(s)
                            && !s.is(BlockTags.LOGS) && !s.is(BlockTags.LEAVES) && !s.is(net.minecraft.world.level.block.Blocks.BEDROCK)) return true;
                    if (s.hasBlockEntity() || s.is(BlockTags.DOORS) || s.is(BlockTags.FENCES) || s.is(BlockTags.SLABS) || s.is(BlockTags.STAIRS)) return true;
                }
            }
        }
        return false;
    }

    private static boolean natural(BlockState s) {
        return s.is(BlockTags.DIRT) || s.is(BlockTags.SAND) || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(Blocks.GRASS_BLOCK)
                || s.is(Blocks.GRAVEL) || s.is(Blocks.SANDSTONE) || s.is(Blocks.CLAY) || s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.PODZOL);
    }

    /** Digs until the pit matches what the core says is left. */
    void dig(ServerLevel level, long pieces) {
        int left = blocks(pieces);
        for (int i = 0; i < 4 && clay.size() > left; i++) {
            BlockPos p = clay.removeFirst();
            if (level.getBlockState(p).is(Blocks.CLAY)) level.destroyBlock(p, false);
        }
    }
}

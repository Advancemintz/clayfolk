package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.test.Play;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * How much ore mines like an avatar's really come across, for {@code stairs_blocks} and {@code ore_per_1000} in the
 * core's settings. CLAYFOLK_SEEDS picks the worlds, and CLAYFOLK_MINES how many mines for each ore in each.
 */
public final class OreClientTest implements FabricClientGameTest {
    private static final AvatarWork.Want[] WANTS = {AvatarWork.Want.IRON, AvatarWork.Want.GOLD, AvatarWork.Want.GEMS};
    /** Blocks dug at the bottom, which is a few days of work. */
    private static final int DUG = 1500;

    /** Blocks dug on the way down, and what those after them gave. */
    private record Mine(int stairs, int blocks, int ore, int early) {}

    @Override
    public void runTest(ClientGameTestContext game) {
        if (!Play.wanted(getClass())) return;
        String seeds = System.getenv("CLAYFOLK_SEEDS"), mines = System.getenv("CLAYFOLK_MINES");
        int each = mines == null || mines.isBlank() ? 4 : Integer.parseInt(mines);
        List<List<Mine>> all = List.of(new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        for (String seed : (seeds == null || seeds.isBlank() ? "hills,clay" : seeds).split(",")) {
            try (TestSingleplayerContext w = game.worldBuilder().setUseConsistentSettings(false).adjustSettings(s -> s.setSeed(seed)).create()) {
                for (int i = 0; i < each * WANTS.length; i++) {
                    // Far from each other, so that each is in land of its own.
                    BlockPos near = new BlockPos((i % 6 - 3) * 700 + 350, 0, (i / 6 - 1) * 700 + 350);
                    int k = i % WANTS.length;
                    Mine m = w.getServer().computeOnServer(s -> dig(s.overworld(), near, WANTS[k]));
                    if (m != null) all.get(k).add(m);
                    game.waitTicks(1);
                }
            }
        }
        for (int k = 0; k < WANTS.length; k++) {
            List<Mine> of = all.get(k);
            int blocks = of.stream().mapToInt(Mine::blocks).sum(), ore = of.stream().mapToInt(Mine::ore).sum();
            Clayfolk.LOG.info("Ore: {} in {} mines: {} blocks on the way down with {} ore, then {} in {} blocks, {} per 1000. Each: {}", WANTS[k], of.size(),
                    of.stream().mapToInt(Mine::stairs).sum() / Math.max(1, of.size()), of.stream().mapToInt(Mine::early).sum(), ore, blocks, ore * 1000.0 / Math.max(1, blocks), of);
            if (of.isEmpty() || ore == 0) throw new AssertionError("no " + WANTS[k] + " in " + of.size() + " mines");
        }
        Clayfolk.LOG.info("Ore client test passed");
    }

    /** Digs a whole mine at once. Null if there is no place to begin one, as in the sea. */
    private static Mine dig(ServerLevel level, BlockPos near, AvatarWork.Want want) {
        for (int x = -5; x <= 5; x++) for (int z = -5; z <= 5; z++) level.getChunk((near.getX() >> 4) + x, (near.getZ() >> 4) + z);
        AvatarWork work = new AvatarWork(Clayfolk.cities(), (kind, city, more) -> {}, new ArrayList<>());
        Dig dig = null;
        for (int i = 0; i < 81 && dig == null; i++) dig = work.mine(level, -1, near.offset((i % 9 - 4) * 4, 0, (i / 9 - 4) * 4));
        if (dig == null) return null;
        int depth = want.depth(dig.way.getFirst().getY()), stairs = 0, blocks = 0, ore = 0, early = 0;
        boolean down = false;
        // As far as the land is loaded.
        Dig.Rules in = p -> Math.abs(p.getX() - near.getX()) < 64 && Math.abs(p.getZ() - near.getZ()) < 64;
        for (int i = 0; i < 20_000 && !dig.done && blocks < DUG; i++) {
            List<BlockPos> left = dig.left(level, depth, in);
            if (left.isEmpty()) {
                dig.advance(level, depth, in);
                down |= dig.head().getY() <= depth;
                continue;
            }
            for (BlockPos p : left) {
                BlockState s = level.getBlockState(p);
                boolean hit = switch (want) {
                    case IRON -> s.is(BlockTags.IRON_ORES);
                    case GOLD -> s.is(BlockTags.GOLD_ORES);
                    default -> s.is(Blocks.DIAMOND_ORE) || s.is(Blocks.DEEPSLATE_DIAMOND_ORE);
                };
                if (down) {
                    blocks++;
                    if (hit) ore++;
                } else {
                    stairs++;
                    if (hit) early++;
                }
                Dig.dam(level, p, left);
                level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
        return new Mine(stairs, blocks, ore, early);
    }
}

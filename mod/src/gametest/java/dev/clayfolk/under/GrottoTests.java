package dev.clayfolk.under;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.under.Grottos.Pool;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** The pools of raw glaze in the caves, what a bottle takes from them, and what is made of it. */
public final class GrottoTests {
    /** Pools are rare, the same every time, never by the lair and never where slip stands. */
    @GameTest
    public void poolsAreRareAndTheSameEveryTime(GameTestHelper test) {
        int wide = 30, all = 0, squares = 0;
        for (long seed : new long[] {test.getLevel().getSeed(), 7, -4455667788L}) {
            Lands lands = new Lands(seed), again = new Lands(seed);
            BlockPos lair = Lair.at(lands);
            int here = 0;
            int[] colours = new int[3];
            // Round the middle of the map, and round the lair, where the dry lands are.
            int[][] round = lair == null ? new int[][] {{0, 0}} : new int[][] {{0, 0}, {Math.floorDiv(lair.getX(), Grottos.SQUARE), Math.floorDiv(lair.getZ(), Grottos.SQUARE)}};
            for (int[] mid : round) {
                for (int i = mid[0] - wide; i <= mid[0] + wide; i++) {
                    for (int j = mid[1] - wide; j <= mid[1] + wide; j++) {
                        squares++;
                        Pool p = Grottos.pool(lands, i, j);
                        test.assertTrue(java.util.Objects.equals(p, Grottos.pool(again, i, j)), "a pool is not the same twice");
                        if (p == null) continue;
                        here++;
                        colours[p.colour().ordinal()]++;
                        BlockPos at = p.at();
                        test.assertTrue(Math.floorDiv(at.getX(), Grottos.SQUARE) == i && Math.floorDiv(at.getZ(), Grottos.SQUARE) == j, "a pool lies outside its square");
                        test.assertTrue(at.getY() >= 16, "a pool lies at " + at.getY() + ", where the caves hold slip");
                        for (int dx = -8; dx <= 8; dx += 4) {
                            for (int dz = -8; dz <= 8; dz += 4) {
                                int ground = lands.height(at.getX() + dx, at.getZ() + dz);
                                test.assertTrue(at.getY() + 4 + 6 <= UnderGenerator.roof(ground), "the pool at " + at + " is too near the ground at " + ground);
                            }
                        }
                        test.assertTrue(lands.land(at.getX(), at.getZ()) != Lands.Land.GREAT_KILN, "a pool lies under the Great Kiln");
                        test.assertTrue(lair == null || Math.hypot(lair.getX() - at.getX(), lair.getZ() - at.getZ()) > Lair.RIM + 10, "a pool lies under the lair");
                        test.assertTrue(p.wide() >= 3 && p.wide() <= 5.4, "a pool is " + p.wide() + " wide");
                    }
                }
            }
            all += here;
            test.assertTrue(colours[0] > 0 && colours[1] > 0 && colours[2] > 0, "not every colour is there: " + java.util.Arrays.toString(colours));
            Clayfolk.LOG.info("seed {}: {} pools, by colour {}", seed, here, java.util.Arrays.toString(colours));
        }
        double each = Math.sqrt(squares / (double) all) * Grottos.SQUARE;
        Clayfolk.LOG.info("{} pools in {} squares: one square in {}, one pool to {} blocks each way, a hall under one spot in {}", all, squares, squares / (double) all, each, squares * Grottos.TRIED / 100.0 / all);
        test.assertTrue(each > 250 && each < 600, "there is a pool to every " + each + " blocks each way");
        test.succeed();
    }

    /** In the land as the game makes it: a bowl of glaze in the floor of a hall, with air over it, lit a little. */
    @GameTest(maxTicks = 1200)
    public void aPoolLiesInTheFloorOfAHallAndGivesLight(GameTestHelper test) {
        ServerLevel below = Below.open(test.getLevel().getServer());
        Lands lands = ((UnderGenerator) below.getChunkSource().getGenerator()).lands();
        Pool pool = Grottos.nearest(below, new BlockPos(3000, 0, 3000), 12);
        test.assertTrue(pool != null && pool.equals(Grottos.nearest(lands, 3000, 3000, 12)), "there is no pool within twelve squares");
        test.assertTrue(Grottos.nearest(test.getLevel(), BlockPos.ZERO, 3) == null, "there is a pool in the world above");
        BlockPos mid = pool.at();
        int cx = mid.getX() >> 4, cz = mid.getZ() >> 4;
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) below.setChunkForced(cx + x, cz + z, true);
        boolean[] done = {false};
        test.onEachTick(() -> {
            if (done[0]) return;
            for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) if (!below.isPositionEntityTicking(new BlockPos((cx + x << 4) + 8, 0, (cz + z << 4) + 8))) return;
            // Light is worked out a little after the land is.
            if (below.getBrightness(LightLayer.BLOCK, mid.above()) == 0) return;
            done[0] = true;
            int glaze = 0, deep = 0, rim = 0;
            BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
            for (int dx = -8; dx <= 8; dx++) {
                for (int dz = -8; dz <= 8; dz++) {
                    BlockState on = below.getBlockState(at.set(mid.getX() + dx, mid.getY(), mid.getZ() + dz));
                    if (on.is(Glazing.RAW_GLAZE)) {
                        glaze++;
                        test.assertTrue(on.getValue(RawGlazeBlock.COLOUR) == pool.colour(), "a pool is of two colours");
                        test.assertTrue(Math.hypot(dx, dz) <= pool.wide() + 0.8, "glaze lies " + Math.hypot(dx, dz) + " from the middle of a pool " + pool.wide() + " wide");
                        for (int up = 1; up <= 4; up++) test.assertTrue(below.getBlockState(at.set(mid.getX() + dx, mid.getY() + up, mid.getZ() + dz)).isAir(), "something is over the glaze");
                        BlockState under = below.getBlockState(at.set(mid.getX() + dx, mid.getY() - 1, mid.getZ() + dz));
                        test.assertTrue(under.is(Glazing.RAW_GLAZE) || under.is(Blocks.CALCITE), "under the glaze is " + under);
                        if (under.is(Glazing.RAW_GLAZE)) deep++;
                        test.assertTrue(below.getBlockState(at.set(mid.getX() + dx, mid.getY() - 2, mid.getZ() + dz)).is(Blocks.CALCITE), "the bowl has no bottom");
                        // Nothing runs out of it: every side is glaze or the bowl.
                        for (Direction d : Direction.Plane.HORIZONTAL) {
                            BlockState side = below.getBlockState(at.set(mid.getX() + dx, mid.getY(), mid.getZ() + dz).move(d));
                            test.assertTrue(side.is(Glazing.RAW_GLAZE) || side.is(Blocks.CALCITE), "beside the glaze is " + side);
                        }
                    } else if (on.is(Blocks.CALCITE)) rim++;
                    test.assertTrue(below.getFluidState(at.set(mid.getX() + dx, mid.getY(), mid.getZ() + dz)).isEmpty() && below.getFluidState(at.above()).isEmpty(), "slip stands at a pool");
                }
            }
            double area = Math.PI * pool.wide() * pool.wide();
            test.assertTrue(glaze > area * 0.6 && glaze < area * 1.5 && deep > 0 && rim >= 12, "a pool " + pool.wide() + " wide has " + glaze + " blocks of glaze on top, " + deep + " under them and a rim of " + rim);
            int light = below.getBrightness(LightLayer.BLOCK, mid.above());
            test.assertTrue(light >= 5 && light <= 8, "over the glaze the light is " + light);
            test.assertTrue(below.getBrightness(LightLayer.SKY, mid.above()) == 0, "a pool lies under the open sky");
            // The hall goes up over the middle.
            test.assertTrue(below.getBlockState(mid.above(5)).isAir() && below.getBlockState(mid.above(6)).isAir(), "the hall over the pool is low");
            Clayfolk.LOG.info("the pool at {} is {} wide, {}: {} and {} blocks of glaze, light {}", mid, pool.wide(), pool.colour(), glaze, deep, light);
            for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) below.setChunkForced(cx + x, cz + z, false);
            test.succeed();
        });
    }

    @GameTest
    public void aGlassBottleTakesRawGlazeAndThePoolIsOneBlockLess(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = test.absolutePos(new BlockPos(1, 2, 1));
        level.setBlockAndUpdate(at.below(), Blocks.CALCITE.defaultBlockState());
        level.setBlockAndUpdate(at, Glazing.RAW_GLAZE.defaultBlockState().setValue(RawGlazeBlock.COLOUR, RawGlazeBlock.Colour.BLUE));
        test.assertTrue(level.getBlockState(at).getLightEmission() == 7 && level.getBlockState(at).getCollisionShape(level, at).isEmpty(), "raw glaze is not what it should be");
        var p = test.makeMockPlayer(GameType.SURVIVAL);
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false);
        // Anything else does nothing.
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BUCKET));
        level.getBlockState(at).useItemOn(p.getMainHandItem(), level, p, InteractionHand.MAIN_HAND, hit);
        test.assertTrue(level.getBlockState(at).is(Glazing.RAW_GLAZE) && p.getMainHandItem().is(Items.BUCKET), "a bucket took glaze");
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.GLASS_BOTTLE, 3));
        level.getBlockState(at).useItemOn(p.getMainHandItem(), level, p, InteractionHand.MAIN_HAND, hit);
        test.assertTrue(level.getBlockState(at).isAir(), "the glaze is still there");
        test.assertTrue(p.getMainHandItem().is(Items.GLASS_BOTTLE) && p.getMainHandItem().getCount() == 2 && p.getInventory().countItem(Glazing.RAW_GLAZE_BOTTLE) == 1, "three bottles became " + p.getInventory().countItem(Glazing.RAW_GLAZE_BOTTLE) + " of glaze");
        level.removeBlock(at.below(), false);
        test.succeed();
    }

    @GameTest
    public void aBottleOfRawGlazeAndOneMoreThingMakeAJar(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        var raw = Glazing.RAW_GLAZE_BOTTLE;
        ItemStack out = ClayTests.crafted(level, 3, raw, raw, raw, raw, Items.HEART_OF_THE_SEA, null);
        test.assertTrue(out.is(Glaze.CELADON.jar()) && out.getCount() == 4, "four bottles and a heart of the sea make " + out);
        test.assertTrue(ClayTests.crafted(level, 2, raw, Items.BLAZE_ROD).is(Glaze.TENMOKU.jar()), "a blaze rod makes no tenmoku");
        test.assertTrue(ClayTests.crafted(level, 2, raw, Items.ECHO_SHARD).is(Glaze.COBALT.jar()), "an echo shard makes no cobalt");
        test.assertTrue(ClayTests.crafted(level, 2, raw, Glazing.MOTH_ASH).is(Glaze.ASH.jar()), "ash makes no ash glaze");
        test.assertTrue(ClayTests.crafted(level, 3, raw, UnderContent.SHARDS_ITEM, Items.GUNPOWDER).is(Glaze.CRACKLE.jar()), "shards and gunpowder make no crackle");
        test.assertTrue(ClayTests.crafted(level, 3, raw, Glazing.BEETLE_SHELL, Items.GOLD_INGOT).is(Glaze.LUSTRE.jar()), "a shell and gold make no lustre");
        // Without the glaze nothing is made, and the bottle comes back empty.
        test.assertTrue(ClayTests.crafted(level, 2, Items.GLASS_BOTTLE, Items.BLAZE_ROD).isEmpty() && ClayTests.crafted(level, 2, Items.POTION, Items.BLAZE_ROD).isEmpty(), "a jar was made without glaze");
        test.assertTrue(ClayTests.crafted(level, 2, raw, Items.GOLD_INGOT).isEmpty() && ClayTests.crafted(level, 2, raw, Items.GUNPOWDER).isEmpty(), "half of what a glaze needs was enough");
        var left = new ItemStack(raw).getItem().getCraftingRemainder();
        test.assertTrue(left != null && left.create().is(Items.GLASS_BOTTLE), "the bottle does not come back");
        test.succeed();
    }
}

package dev.clayfolk.great;

import dev.clayfolk.city.Placed;
import dev.clayfolk.legion.Legionary;
import dev.clayfolk.test.Steps;
import dev.clayfolk.under.Below;
import dev.clayfolk.under.Clays;
import dev.clayfolk.under.Cones;
import dev.clayfolk.under.Lands;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** The Great Kiln: where it stands, what it is built of, its door and the four cones, and who stands in its wall. */
public class GreatTests {
    static void load(ServerLevel level, BlockPos middle, int reach, boolean on) {
        for (int cx = middle.getX() - reach >> 4; cx <= middle.getX() + reach >> 4; cx++) {
            for (int cz = middle.getZ() - reach >> 4; cz <= middle.getZ() + reach >> 4; cz++) {
                level.setChunkForced(cx, cz, on);
                if (on) level.getChunk(cx, cz);
            }
        }
    }

    private static BlockState at(ServerLevel level, BlockPos middle, int x, int y, int z) {
        return level.getBlockState(middle.offset(x, y, z));
    }

    /**
     * There is one Great Kiln in a world, where the map has it. It is a round hall under a cone and a stack, of brick
     * that no hand breaks, with no way in but the door, and the door is shut. Under its floor is the First Pool,
     * baked hard, with first clay at the bottom. Twelve of the Legion stand in its wall and sleep.
     */
    @GameTest(maxTicks = 400)
    public void theGreatKilnStandsShut(GameTestHelper test) {
        ServerLevel below = Below.open(test.getLevel().getServer());
        Lands lands = new Lands(below.getSeed());
        BlockPos at = Great.site(lands);
        test.assertTrue(at.equals(Great.site(new Lands(below.getSeed()))) && at.getX() == lands.kilnX && at.getZ() == lands.kilnZ, "the Great Kiln moved");
        for (int[] d : new int[][] {{0, 0}, {Great.REACH, 0}, {-Great.REACH, 0}, {0, Great.REACH}, {0, -Great.REACH}}) {
            test.assertTrue(lands.land(at.getX() + d[0], at.getZ() + d[1]) == Lands.Land.GREAT_KILN && lands.height(at.getX() + d[0], at.getZ() + d[1]) <= at.getY(), "it does not stand on its own land, or stands in the ground");
        }
        load(below, at, 48, true);
        Great g = Great.found(below, at);
        BlockPos mine = at.offset(Great.OUT - 1, 3, 0), other = at.offset(2, 1, 0);
        for (BlockPos q : List.of(mine, other)) {
            below.setBlock(q, Blocks.GOLD_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
            Placed.add(below, q);
        }
        g.raise(below);
        test.assertTrue(g.built() && below.getBlockState(mine).is(Blocks.GOLD_BLOCK) && below.getBlockState(other).is(Blocks.GOLD_BLOCK), "the Great Kiln took the place of somebody's block");

        // The hall: a floor, air to the wall and up into the cone, and a wall of brick four thick.
        test.assertTrue(at(below, at, 3, 0, 3).is(GreatContent.FLOOR) && at(below, at, 0, 1, 0).isAir() && at(below, at, -Great.HALL, Great.HIGH, 0).isAir() && at(below, at, 0, Great.NECK, 0).isAir(), "the hall is not hollow");
        for (int far = Great.HALL + 1; far <= Great.OUT; far++) test.assertTrue(at(below, at, -far, 6, 0).is(GreatContent.BRICK) && at(below, at, 0, 6, -far).is(GreatContent.BRICK), "the wall has a gap " + far + " out");
        test.assertTrue(!at(below, at, -Great.OUT - 1, 6, 0).is(GreatContent.BRICK), "the wall is thicker than it should be");
        // Nothing of it can be broken by hand, and nothing of what shuts it in is anything else.
        int open = 0;
        for (BlockPos q : BlockPos.betweenClosed(at.offset(-Great.OUT, 0, -Great.OUT), at.offset(Great.OUT, Great.TOP, Great.OUT))) {
            BlockPos d = q.subtract(at);
            BlockState want = Great.block(d.getX(), d.getY(), d.getZ()), now = below.getBlockState(q);
            if (want == null || want.is(Blocks.STRUCTURE_VOID) || want.isAir() || Placed.is(below, q)) continue;
            if (now != want || now.getDestroySpeed(below, q) >= 0) open++;
        }
        test.assertTrue(open == 0, open + " blocks of the Great Kiln can be broken, or are not there");
        // From every side and from above, whoever goes straight for the middle meets brick before they are in.
        for (int[] d : new int[][] {{1, 0, 0}, {-1, 0, 0}, {0, 0, -1}, {1, 0, 1}, {-1, 0, -1}, {0, -1, 0}}) {
            for (int high : new int[] {1, 3, 8, 14}) {
                boolean shut = false;
                for (int k = 60; k > 0 && !shut; k--) {
                    BlockPos q = d[1] != 0 ? at.offset(high, k, high) : at.offset(d[0] * k, high, d[2] * k);
                    shut = below.getBlockState(q).getDestroySpeed(below, q) < 0;
                    if (!shut && q.closerThan(at.above(high), 12)) break;
                }
                test.assertTrue(shut, "there is a way in from " + d[0] + ", " + d[1] + ", " + d[2] + " at " + high);
            }
        }
        // The door, shut, in the front, with a way through the wall behind it and a seat for each cone beside it.
        for (int lx = -Great.DOOR_SIDE; lx <= Great.DOOR_SIDE; lx++) for (int dy = 1; dy <= Great.DOOR_HIGH; dy++) {
            test.assertTrue(at(below, at, lx, dy, Great.OUT).is(GreatContent.DOOR) && at(below, at, lx, dy, Great.OUT - 1).isAir() && at(below, at, lx, dy, Great.HALL + 1).isAir(), "no door at " + lx + ", " + dy);
        }
        test.assertTrue(at(below, at, 0, Great.DOOR_HIGH + 1, Great.OUT).is(GreatContent.BRICK) && at(below, at, Great.DOOR_SIDE + 1, 1, Great.OUT - 1).is(GreatContent.BRICK), "the door is wider or higher than it should be");
        for (int[] s : Great.SEAT_AT) test.assertTrue(at(below, at, s[0], s[1], s[2]).is(GreatContent.SEAT) && at(below, at, s[0], s[1], s[2]).getValue(ConeSeatBlock.CONE) == 0 && at(below, at, s[0], s[1], s[2] + 1).isAir(), "no empty seat at " + s[0] + ", " + s[1]);
        test.assertTrue(at(below, at, 0, 0, Great.OUT + 1).is(GreatContent.BRICK) && at(below, at, 0, 1, Great.OUT + 1).isAir() && at(below, at, -2, 0, Great.REACH).is(GreatContent.BRICK) && at(below, at, 2, Great.DOOR_HIGH, Great.REACH).isAir(), "no sill before the door");
        // Light: embers in the floor and in the wall, and fire in the top of the stack.
        int lit = 0;
        for (BlockPos q : BlockPos.betweenClosed(at.offset(-Great.OUT, 0, -Great.OUT), at.offset(Great.OUT, Great.TOP, Great.OUT))) if (below.getBlockState(q).is(GreatContent.EMBERS) && below.getBlockState(q).getValue(GreatContent.Embers.LIT)) lit++;
        test.assertTrue(lit > 100 && at(below, at, 0, Great.TOP, 0).is(GreatContent.EMBERS) && at(below, at, 0, Great.NECK + 1, 0).is(GreatContent.BRICK) && at(below, at, Great.POOL + 1, 0, 0).is(GreatContent.EMBERS), lit + " embers burn");
        // The First Pool: baked hard under the floor, narrower with each block down, first clay at the bottom, brick under that.
        int pool = 0, first = 0;
        for (BlockPos q : BlockPos.betweenClosed(at.offset(-8, -Great.POOL_DEEP - 1, -8), at.offset(8, 0, 8))) {
            BlockPos d = q.subtract(at);
            if (!Great.pool(d.getX(), d.getY(), d.getZ())) continue;
            pool++;
            if (below.getBlockState(q).is(Clays.FIRST.raw)) {
                first++;
                test.assertTrue(d.getY() == -Great.POOL_DEEP && below.getBlockState(q.below()).is(GreatContent.BRICK), "first clay lies where it should not, at " + d);
            } else test.assertTrue(below.getBlockState(q).is(GreatContent.FLOOR), "the pool is not baked hard at " + d);
        }
        test.assertTrue(first == 21 && pool > 400 && at(below, at, Great.POOL + 1, -1, 0).is(GreatContent.BRICK) && at(below, at, 0, -Great.POOL_DEEP - 1, 0).is(GreatContent.BRICK), first + " blocks of first clay in a pool of " + pool);
        // Vents: eight, in a ring, none before the door.
        test.assertTrue(Great.VENT_AT.length == Great.VENTS && java.util.Arrays.stream(Great.VENT_AT).allMatch(v -> Math.abs(Math.hypot(v[0], v[1]) - Great.VENT_RING) < 1 && v[0] != 0 && at(below, at, v[0], 0, v[1]) == Great.vent()), "the vents are not in their ring");

        g.people(below);
        g.people(below);
        test.runAfterDelay(5, () -> theLegionStandsInTheWall(test, below, g));
    }

    private static void theLegionStandsInTheWall(GameTestHelper test, ServerLevel below, Great g) {
        BlockPos at = g.at;
        List<Legionary> legion = g.legion(below);
        // By now the light has got about: it is dim in the middle of the hall, and not dark.
        test.assertTrue(below.getMaxLocalRawBrightness(at.above()) >= 6 && below.getMaxLocalRawBrightness(at.offset(0, 1, Great.HALL - 3)) >= 6, "the hall is dark: " + below.getMaxLocalRawBrightness(at.above()) + " in the middle, " + below.getMaxLocalRawBrightness(at.offset(0, 1, Great.HALL - 3)) + " inside the door");
        test.assertTrue(legion.size() == Great.ALCOVES && legion.stream().allMatch(l -> l.standing() && l.deep()), legion.size() + " stand in the wall");
        for (Legionary l : legion) {
            BlockPos feet = l.blockPosition();
            double far = Math.hypot(l.getX() - at.getX() - 0.5, l.getZ() - at.getZ() - 0.5);
            test.assertTrue(far > Great.HALL + 0.5 && below.getBlockState(feet).isAir() && below.getBlockState(feet.above()).isAir() && below.getBlockState(feet.below()).is(GreatContent.BRICK), "one stands in the brick, or in the hall, at " + feet.subtract(at));
        }
        // Somebody walks right up to one. Nobody wakes. The King's call wakes that one and no other. A blow wakes one too.
        ServerPlayer p = Steps.survivor(test);
        Legionary one = legion.get(0), two = legion.get(1);
        p.teleportTo(below, one.getX(), one.getY(), one.getZ(), Set.of(), 0, 0, false);
        test.runAfterDelay(25, () -> {
            test.assertTrue(g.legion(below).stream().allMatch(Legionary::standing), "somebody coming near woke the Legion in the wall");
            one.rouse();
            test.assertTrue(!one.standing() && !one.deep() && g.legion(below).stream().filter(Legionary::standing).count() == Great.ALCOVES - 1, "the call woke more than one, or none");
            two.hurtServer(below, below.damageSources().playerAttack(p), 1);
            test.assertTrue(!two.standing() && g.legion(below).stream().filter(Legionary::standing).count() == Great.ALCOVES - 2, "a blow did not wake the one it struck, or woke more");
            theConesOpenTheDoor(test, below, g, p);
        });
    }

    private static void theConesOpenTheDoor(GameTestHelper test, ServerLevel below, Great g, ServerPlayer p) {
        BlockPos at = g.at;
        GreatSave save = Great.save(below);
        test.assertTrue(!Great.open(below) && Great.cones(below) == 0, "the door is not shut to begin with");
        // Something that is no cone does nothing. Three cones do not open it. The same cone goes in once.
        test.assertTrue(ConeSeatBlock.cone(new ItemStack(Clays.FIRST.ball)) == 0 && ConeSeatBlock.cone(new ItemStack(Cones.WET)) == 1 && ConeSeatBlock.cone(new ItemStack(Cones.WHITE)) == 4, "a cone is not known for what it is");
        for (int k = 0; k < 3; k++) {
            int[] s = Great.SEAT_AT[k];
            test.assertTrue(Great.seat(below, at.offset(s[0], s[1], s[2]), k + 1, p) && at(below, at, s[0], s[1], s[2]).getValue(ConeSeatBlock.CONE) == k + 1, "cone " + (k + 1) + " does not go in");
        }
        int[] last = Great.SEAT_AT[3];
        test.assertTrue(!Great.seat(below, at.offset(last[0], last[1], last[2]), 2, p) && at(below, at, last[0], last[1], last[2]).getValue(ConeSeatBlock.CONE) == 0, "the same cone went in twice");
        test.assertTrue(Great.cones(below) == 3 && !Great.open(below) && at(below, at, 0, 2, Great.OUT).is(GreatContent.DOOR), "three cones opened the door");
        test.assertTrue(Great.seat(below, at.offset(last[0], last[1], last[2]), 4, p) && Great.open(below) && Great.cones(below) == 4, "the fourth cone did not open it");
        for (int lx = -Great.DOOR_SIDE; lx <= Great.DOOR_SIDE; lx++) for (int dy = 1; dy <= Great.DOOR_HIGH; dy++) test.assertTrue(at(below, at, lx, dy, Great.OUT).isAir(), "the door still stands at " + lx + ", " + dy);
        test.assertTrue(at(below, at, 0, Great.DOOR_HIGH + 1, Great.OUT).is(GreatContent.BRICK), "more than the door went");

        // Kept with the world.
        GreatSave back = GreatSave.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, GreatSave.CODEC.encodeStart(com.mojang.serialization.JsonOps.INSTANCE, save).getOrThrow()).getOrThrow();
        test.assertTrue(back.open && back.cones == 15 && back.kiln != null && back.kiln.at.equals(at) && back.kiln.built() && back.kiln.peopled && back.king == GreatSave.STANDS && !back.pool, "the Great Kiln is not kept with the world");

        // Put back as it was, for the tests that come after.
        for (Legionary l : g.legion(below)) l.discard();
        save.kiln = null;
        save.cones = 0;
        save.open = false;
        Steps.leave(p);
        load(below, at, 48, false);
        test.succeed();
    }
}

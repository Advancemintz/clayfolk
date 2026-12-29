package dev.clayfolk.towns;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.city.CoreView;
import dev.clayfolk.city.Placed;
import dev.clayfolk.under.Below;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

public class TownTests {
    /** High over the land below, where nothing else is. */
    private static final BlockPos SKY = new BlockPos(-40000, 250, 40000);

    private static void load(ServerLevel level, BlockPos middle, int reach, boolean on) {
        for (int cx = middle.getX() - reach >> 4; cx <= middle.getX() + reach >> 4; cx++) {
            for (int cz = middle.getZ() - reach >> 4; cz <= middle.getZ() + reach >> 4; cz++) {
                level.setChunkForced(cx, cz, on);
                if (on) level.getChunk(cx, cz);
            }
        }
    }

    /**
     * Every building of the Soft, turned each way: all of it is put up, a home has a door with two halves and a whole bed,
     * you can walk from the doorstep to the bed, and with the door shut the inside is closed off from the outside.
     */
    @GameTest
    public void everyBuildingOfTheSoftStands(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        load(level, SKY, 48, true);
        Palette palette = Palette.of(3, 0);
        String[] names = {"shelter", "jar", "jar2", "pot", "pot2", "bottle", "urn", "coil", "wheel", "teapot", "stall", "hearth"};
        for (String name : names) {
            Plan plan = Jars.get(name);
            test.assertTrue(plan == Jars.get(name), name + " is drawn anew each time");
            for (int turns = 0; turns < 4; turns++) {
                BlockPos corner = SKY.offset(-12, 0, -12);
                int w = plan.across(turns), d = plan.along(turns);
                // A floor of marl to stand on, and air over it.
                for (BlockPos p : BlockPos.betweenClosed(corner.offset(-4, -1, -4), corner.offset(w + 4, plan.height() + 2, d + 4))) {
                    level.setBlock(p, (p.getY() < corner.getY() ? dev.clayfolk.under.UnderContent.MARL : Blocks.AIR).defaultBlockState(), Block.UPDATE_CLIENTS);
                }
                Town.Lot lot = new Town.Lot(name, corner.below(), turns, 0, 0, false);
                String what = name + " turned " + turns + " times";
                int air = 0;
                for (Plan.Cell c : plan.cells()) {
                    BlockPos at = lot.at(c);
                    test.assertTrue(at.getX() >= corner.getX() && at.getX() < corner.getX() + w && at.getZ() >= corner.getZ() && at.getZ() < corner.getZ() + d, what + " has a block outside its own ground");
                    test.assertTrue(Raise.put(level, at, c.turned(turns, plan.width(), plan.depth()), palette), what + " could not put its " + c.kind() + " at " + at);
                    if (c.kind() == Plan.AIR) air++;
                }
                test.assertTrue(plan.cells().size() - air > 20, what + " is hardly anything");
                for (Plan.Cell c : plan.cells()) {
                    BlockState s = level.getBlockState(lot.at(c));
                    if (c.kind() == Plan.AIR) test.assertTrue(s.isAir() || s.getBlock() instanceof BedBlock || s.getBlock() instanceof DoorBlock, what + " has " + s + " where there should be room");
                    else if (c.kind() != Plan.KEEP) test.assertTrue(!s.isAir(), what + " lost its " + c.kind());
                }
                BlockPos step = lot.doorstep();
                test.assertTrue(level.getBlockState(step).isAir() && level.getBlockState(step.above()).isAir() && !level.getBlockState(step.below()).isAir(), what + " has no doorstep to stand on at " + step);
                if (plan.door() != null) {
                    BlockPos door = lot.at(plan.door());
                    test.assertTrue(level.getBlockState(door).getBlock() instanceof DoorBlock && level.getBlockState(door.above()).getBlock() instanceof DoorBlock, what + " has no door");
                    test.assertTrue(door.distManhattan(step) == 1, what + " has its doorstep away from its door");
                }
                if (plan.bed() != null) {
                    BlockPos bed = lot.at(plan.bed()), side = lot.bedside();
                    test.assertTrue(level.getBlockState(bed).getBlock() instanceof BedBlock, what + " has no bed");
                    int halves = 0;
                    for (Direction way : Direction.Plane.HORIZONTAL) if (level.getBlockState(bed.relative(way)).getBlock() instanceof BedBlock) halves++;
                    test.assertTrue(halves >= 1, what + " has half a bed");
                    // From the doorstep to the bed on foot, and with the door shut there is no other way in.
                    Set<BlockPos> walked = walk(level, step, corner, w, d, plan.height(), true);
                    test.assertTrue(walked.contains(side), what + ": no way from the door to the bed");
                    Set<BlockPos> shut = walk(level, side, corner, w, d, plan.height(), false);
                    test.assertTrue(!shut.contains(step), what + " is open to the outside somewhere besides its door");
                }
            }
        }
        for (BlockPos p : BlockPos.betweenClosed(SKY.offset(-20, -2, -20), SKY.offset(20, 20, 20))) level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        load(level, SKY, 48, false);
        test.succeed();
    }

    /** Everywhere a person could get to from here without leaving the building's ground, through doors or not. */
    private static Set<BlockPos> walk(ServerLevel level, BlockPos from, BlockPos corner, int w, int d, int height, boolean doors) {
        Set<BlockPos> seen = new HashSet<>();
        ArrayDeque<BlockPos> next = new ArrayDeque<>(List.of(from));
        seen.add(from);
        while (!next.isEmpty()) {
            BlockPos at = next.poll();
            for (Direction way : Direction.values()) {
                BlockPos to = at.relative(way);
                if (to.getX() < corner.getX() - 2 || to.getX() > corner.getX() + w + 1 || to.getZ() < corner.getZ() - 2 || to.getZ() > corner.getZ() + d + 1) continue;
                if (to.getY() < corner.getY() || to.getY() > corner.getY() + height + 1) continue;
                BlockState s = level.getBlockState(to);
                // A rug is no wall.
                var shape = s.getCollisionShape(level, to);
                boolean open = s.isAir() || shape.isEmpty() || shape.max(Direction.Axis.Y) < 0.2 || doors && s.getBlock() instanceof DoorBlock;
                if (open && seen.add(to)) next.add(to);
            }
        }
        return seen;
    }

    /**
     * A town of the simulation below is put into the land: a fire, a paved square, shelters, and then what the simulation
     * says it has built, with people in it. What somebody built there is left alone. It is all still there after saving.
     */
    @GameTest(maxTicks = 1600)
    public void aTownGrowsAsTheSimulationSays(GameTestHelper test) {
        ServerLevel below = Below.open(test.getLevel().getServer());
        Towns towns = Clayfolk.towns();
        towns.start(below.getServer());
        test.assertTrue(towns.running(), "the towns below did not start");
        List<CoreView.Brief> alive = towns.view().all().stream().filter(CoreView.Brief::alive).toList();
        test.assertTrue(alive.size() >= 3, "only " + alive.size() + " towns below");
        CoreView.Brief b = alive.getFirst();
        BlockPos at = new BlockPos(towns.worldX(b.x()), 0, towns.worldZ(b.z()));
        dev.clayfolk.under.Lands lands = new dev.clayfolk.under.Lands(below.getSeed());
        dev.clayfolk.under.Lands.Land land = lands.land(at.getX(), at.getZ());
        test.assertTrue(land == dev.clayfolk.under.Lands.Land.SLIPMARSH || land == dev.clayfolk.under.Lands.Land.COIL_DOWNS, "a town in the " + land);
        load(below, at, 128, true);
        towns.eyes.add(Vec3.atCenterOf(at));
        towns.skip(40);
        int[] stage = {0};
        BlockPos[] mine = {null};
        test.onEachTick(() -> {
            Town t = towns.town(b.id());
            if (t == null) return;
            if (stage[0] == 0) {
                // Where the fifth building would go.
                BlockPos spot = t.spot(4);
                mine[0] = spot.atY(Town.stand(below, spot.getX(), spot.getZ()));
                below.setBlock(mine[0], Blocks.GOLD_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
                Placed.add(below, mine[0]);
                stage[0] = 1;
            }
            CoreView.City c = towns.view().cities().get(b.id());
            if (c == null || towns.behind() > 0) return;
            long homes = t.lots.stream().filter(l -> l.finished() && l.home()).count();
            if (stage[0] == 1 && c.shown() > 300 && homes >= 2 && t.built() >= Math.min(c.shown(), 1500) - 400 && towns.people(b.id()).size() >= 4) {
                test.assertTrue(below.getBlockState(t.hearth.above()).getBlock() instanceof CampfireBlock, "no fire in the middle, but " + below.getBlockState(t.hearth.above()));
                test.assertTrue(below.getBlockState(t.hearth.offset(4, 0, 0)) == t.palette(c.faction()).street(), "the square is not paved");
                test.assertTrue(t.lots.stream().filter(l -> l.plan.equals("shelter")).count() == 2, "not two shelters");
                test.assertTrue(below.getBlockState(mine[0]).is(Blocks.GOLD_BLOCK), "somebody's block is gone");
                for (Town.Lot l : t.lots) {
                    int w = l.plan().across(l.turns), d = l.plan().along(l.turns);
                    boolean on = mine[0].getX() >= l.corner.getX() - 1 && mine[0].getX() <= l.corner.getX() + w && mine[0].getZ() >= l.corner.getZ() - 1 && mine[0].getZ() <= l.corner.getZ() + d;
                    test.assertTrue(!on, "a building stands on somebody's block, or right against it");
                    if (l.finished() && l.home()) test.assertTrue(below.getBlockState(l.at(l.plan().bed())).getBlock() instanceof BedBlock, "a home without a bed at " + l.corner);
                }
                test.assertTrue(t.built() <= c.shown() + 1200, "the town built " + t.built() + " for the " + c.shown() + " it is owed");
                for (Dweller d : towns.people(b.id())) test.assertTrue(d.isAlive() && d.getFaction() == c.faction() && d.blockPosition().closerThan(t.hearth, 160), "one of its people is lost at " + d.blockPosition());
                // Saved, stopped and started again, the town is the same and goes on.
                long built = t.built();
                int lots = t.lots.size();
                towns.store();
                towns.start(below.getServer());
                Town again = towns.town(b.id());
                test.assertTrue(again != null && again.hearth.equals(t.hearth) && again.lots.size() == lots && again.built() == built, "the town was not kept");
                load(below, at, 128, false);
                test.succeed();
            }
        });
    }
}

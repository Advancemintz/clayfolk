package dev.clayfolk.city;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.phys.Vec3;

/** Who keeps the stalls and the gates, and how high people stand there. */
public final class RosterTests {
    /** Those who are free have something to keep, for as long as they are, and nobody has two things. */
    @GameTest
    public void thoseWhoAreFreeKeepThings(GameTestHelper test) {
        Vec3 here = new Vec3(0.5, 64, 0.5), far = new Vec3(100.5, 64, 0.5);
        List<Scene.Home> homes = List.of(new Scene.Home(BlockPos.containing(here), Scene.Home.HERE, List.of()));
        List<Vec3> places = List.of(here, here, here, far);
        Roster r = new Roster();
        List<Soldier> people = new ArrayList<>();
        for (int i = 0; i < 10; i++) people.add(new Soldier(i, 1, i < 6 ? Soldier.DIG : Soldier.REST, 0, 0, 900, 2100));
        List<Roster.Duty> one = r.of(people, homes, places, 1000);
        test.assertTrue(one.stream().map(Roster.Duty::index).toList().equals(List.of(6, 7, 8, -1)), "kept by " + one);
        test.assertTrue(Roster.duty(one, people.get(6)) == -1, "in the middle of a rest");
        test.assertTrue(Roster.duty(one, new Soldier(6, 1, Soldier.REST, 0, 0, 2100, 3300)) == 0 && Roster.duty(one, people.get(0)) == -1 && Roster.duty(null, people.get(3)) == 3, "not the one on the list");
        people.set(7, new Soldier(7, 1, Soldier.DIG, 0, 0, 1100, 2100));
        List<Roster.Duty> two = r.of(people, homes, places, 1300);
        test.assertTrue(two.get(0).equals(one.get(0)) && two.get(2).equals(one.get(2)) && two.get(1).index() == 9 && two.get(1).since() > 1300, "then by " + two);
        List<Roster.Duty> gone = r.of(people, homes, java.util.Arrays.asList(here, null, here, far), 1600);
        test.assertTrue(gone.get(0).equals(two.get(0)) && gone.get(1).index() == -1 && gone.get(2).equals(two.get(2)), "without one of them " + gone);
        FriendlyByteBuf b = new FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        Roster.write(b, two);
        Roster.write(b, null);
        test.assertTrue(Roster.read(b).equals(two) && Roster.read(b) == null, "changed on the way");
        test.succeed();
    }

    /** On stairs that rise one way only, feet are as high as the step under them. */
    @GameTest
    public void feetAreOnTheRightStep(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = test.absolutePos(new BlockPos(1, 2, 1));
        for (Direction up : Direction.Plane.HORIZONTAL) {
            level.setBlockAndUpdate(at, Blocks.STONE_BRICK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, up));
            for (Direction d : Direction.Plane.HORIZONTAL) {
                if (d.getAxis() != up.getAxis()) continue;
                double is = Ground.feet(level, at.getX() + 0.5 + d.getStepX() * 0.3, at.getZ() + 0.5 + d.getStepZ() * 0.3, at.getY() + 0.5) - at.getY();
                test.assertTrue(Math.abs(is - (d == up ? 1 : 0.5)) < 1e-6, "stairs up to the " + up + ": feet are at " + is + " on the " + d + " side");
            }
        }
        test.succeed();
    }
}

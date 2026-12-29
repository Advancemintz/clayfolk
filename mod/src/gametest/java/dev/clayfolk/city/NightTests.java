package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;

/** What a walled city does at night: guards walk along the wall, and strangers are kept out. */
public final class NightTests {
    private long clock;

    @GameTest(maxTicks = 600)
    public void guardsWalkTheWall(GameTestHelper test) {
        var level = test.getLevel();
        BlockPos at = WallTests.country(test, 8200, 9900, 48);
        Site s = WallTests.site(at);
        test.assertTrue(Walls.beat(s).isEmpty(), "a round without a wall");
        Walls walls = new Walls(Clayfolk.cities());
        WallTests.build(test, () -> walls.work(level, s, WallTests.city(3, 100), clock++), () -> s.ring() != null && s.ring().finished());
        List<Vec3> beat = Walls.beat(s);
        test.assertTrue(beat.size() > 8 && beat.size() <= Walls.BEAT, beat.size() + " stops");
        for (Vec3 v : beat) test.assertTrue(s.ring().inside(v.x, v.z), "outside at " + v);
        test.assertTrue(s.ring().inside(at.getX(), at.getZ()) && !s.ring().inside(at.getX() + s.ring().radius + 9, at.getZ()), "inside out");
        List<Vec3> towers = SignalFires.towers(s);
        test.assertTrue(towers.size() > 1, towers.size() + " towers");
        for (Vec3 v : towers) test.assertTrue(!level.getBlockState(BlockPos.containing(v.x, v.y - 0.1, v.z)).isAir(), "nothing under the fire at " + v);

        Scene made = new Scene(1, 0, 2, at, 0, 0, false, Vec3.ZERO, Vec3.ZERO, List.of(new Scene.Home(at, Scene.Home.HERE, List.of(), beat)), Map.of(), null, 0, 0, Around.NOTHING);
        FriendlyByteBuf buf = new FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        made.write(buf);
        Scene scene = Scene.read(buf);
        int walked = 0, stayed = 0;
        for (int i = 0; i < 100; i++) {
            Soldier it = new Soldier(i, 1, Soldier.REST, 0, 0, i % 3 == 0 ? 40_000 : 26_000, 90_000);
            Scene.Pose last = null;
            boolean patrol = false, fire = false;
            double most = 0;
            for (long now = Math.max(37_000, it.since()); now < 47_990; now++) {
                Scene.Pose p = scene.pose(it, now);
                if (p.act() != Scene.Act.PATROL) {
                    fire |= p.act() == Scene.Act.IDLE && p.carry() == Scene.Carry.TORCH;
                } else {
                    patrol = true;
                    most = Math.max(most, s.fromCenter(p.x(), p.z()));
                    if (last != null) test.assertTrue(Math.hypot(p.x() - last.x(), p.z() - last.z()) < 0.3, i + " leapt at " + now + " from " + last + " to " + p);
                }
                last = p;
            }
            if (patrol) {
                walked++;
                test.assertTrue(most > s.ring().radius * 0.7, i + " only got " + most + " blocks from the fire");
                test.assertTrue(last.act() == Scene.Act.IDLE, i + " is not back at dawn: " + last);
            } else if (fire) stayed++;
            Scene.Pose noon = scene.pose(it, 54_000);
            test.assertTrue(noon.act() != Scene.Act.PATROL, "on patrol at noon");
        }
        test.assertTrue(walked > 3 && walked < 25 && stayed > 3, walked + " on patrol and " + stayed + " by the fire");
        test.succeed();
    }

    @GameTest
    public void strangersStayOutAtNight(GameTestHelper test) {
        CoreView.Relation stranger = new CoreView.Relation("watch", "", 0, 0, 0), friend = new CoreView.Relation("watch", "", Gates.KNOWN, 0, 0), foe = new CoreView.Relation("kill", "", 90, 0, 0);
        for (CoreView.Relation r : new CoreView.Relation[] {null, stranger}) {
            test.assertTrue(Gates.welcome(r, false, false), "a stranger is kept out by day");
            test.assertTrue(!Gates.welcome(r, true, false), "a stranger gets in at night");
            test.assertTrue(Gates.welcome(r, true, true), "a stranger is locked in");
        }
        test.assertTrue(Gates.welcome(friend, true, false) && Gates.welcome(friend, false, false), "a friend is kept out");
        test.assertTrue(!Gates.welcome(foe, false, false) && !Gates.welcome(foe, true, false), "a foe is let in");
        test.assertTrue(Gates.welcome(foe, false, true) && Gates.welcome(foe, true, true), "a foe is locked in");
        test.assertTrue(Language.getInstance().has("message.clayfolk.gate.night"), "no words for it");
        test.succeed();
    }
}

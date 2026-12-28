package dev.clayfolk.city;

import com.google.gson.JsonParser;
import dev.clayfolk.mini.MiniBlockEntity;
import dev.clayfolk.mini.Shape;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;

/** Building plans, and the shapes in them. */
public final class PlanTests {
    /** Old worlds have buildings half up and half mended, by piece number. */
    @GameTest
    public void oldPlansStayAsTheyWere(GameTestHelper test) {
        Map<String, Integer> old = Map.of("hut", HUT, "tower", TOWER, "workshop", WORKSHOP);
        old.forEach((plan, hash) -> {
            int h = 0;
            for (Blueprint.Part p : Blueprint.get(plan).parts()) h = h * 31 + (p.x() + p.y() * 32 + p.z() * 1024) * 128 + p.kind();
            test.assertTrue(h == hash, plan + " has changed: " + h);
        });
        test.succeed();
    }

    private static final int HUT = 1957958848, TOWER = 367522624, WORKSHOP = -971348736;

    @GameTest
    public void signsStandForShapes(GameTestHelper test) {
        var key = JsonParser.parseString("{\"1\": \"b^\", \"2\": \"r=\"}").getAsJsonObject();
        test.assertTrue(Blueprint.Part.read(0, 0, 0, '1', key).equals(new Blueprint.Part(0, 0, 0, 'b', Shape.STAIR_NORTH)), "1 should be base stairs");
        test.assertTrue(Blueprint.Part.read(0, 0, 0, '2', key).equals(new Blueprint.Part(0, 0, 0, 'r', Shape.SLAB)), "2 should be a roof slab");
        test.assertTrue(Blueprint.Part.read(0, 0, 0, '|', key).equals(new Blueprint.Part(0, 0, 0, 'g', Shape.PANE_EAST)), "| should be glass");
        test.assertTrue(Blueprint.Part.read(0, 0, 0, 'w', null).equals(new Blueprint.Part(0, 0, 0, 'w', Shape.CUBE)), "w should be a wall");
        test.succeed();
    }

    /** Each redrawn plan goes up whole and the right way round, however it is turned. */
    @GameTest(maxTicks = 100)
    public void newPlansGoUp(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, 12000, 12000, 40);
        Site site = new Site(1, 0, at, 0, 0, List.of(), 0, false, "", Map.of(), List.of(), List.of(), List.of());
        int n = 0;
        for (String kind : new String[] {"hut", "tower", "workshop"}) {
            String plan = Blueprint.newest(kind);
            test.assertTrue(!plan.equals(kind) && Blueprint.kind(plan).equals(kind) && Blueprint.kind(kind).equals(kind), "no newer " + kind);
            for (int turns = 0; turns < 4; turns++, n++) {
                Site.Building b = new Site.Building(plan, at.offset(n % 4 * 5 - 10, 0, n / 4 * 5 - 8), turns, 0);
                Builder.raise(level, site, b, 10000, false, Long.MAX_VALUE);
                test.assertTrue(b.finished(), plan + " stopped at " + b.done);
                for (Blueprint.Part p : b.blueprint().parts()) {
                    Blueprint.Part q = b.blueprint().turned(p, turns);
                    var c = Builder.cell(b, q);
                    var got = level.getBlockEntity(c.block()) instanceof MiniBlockEntity m ? m.grid().get(c.x(), c.y(), c.z()) : null;
                    test.assertTrue(got != null && got.shape() == p.shape().turned(turns), plan + " has " + got + " for " + q);
                }
                // The steps are outside the door, and lead up to it.
                Blueprint.Part step = b.blueprint().parts().stream().filter(p -> p.y() == 0 && p.shape() == Shape.STAIR_NORTH).findFirst().orElseThrow();
                var c = Builder.cell(b, b.blueprint().turned(step, turns));
                double d = Math.hypot(c.block().getX() + c.x() / 4.0 + 0.125 - b.doorX(), c.block().getZ() + c.z() / 4.0 + 0.125 - b.doorZ());
                test.assertTrue(d < 0.7, "the steps are " + d + " from the door");
            }
        }
        test.succeed();
    }
}

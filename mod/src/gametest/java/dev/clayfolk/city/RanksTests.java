package dev.clayfolk.city;

import com.google.gson.JsonParser;
import dev.clayfolk.Clayfolk;
import dev.clayfolk.folk.Found;
import dev.clayfolk.test.Steps;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** Who stands with an army, and who by the city. */
public final class RanksTests {
    @GameTest
    public void nearTheArmyIsWithTheArmy(GameTestHelper test) {
        Site s = WallTests.site(new BlockPos(0, 64, 0));
        Vec3 front = new Vec3(30, 64, 0.5);
        test.assertTrue(Ranks.with(s, front, 25, new Vec3(33, 64, 3)), "not among them");
        test.assertTrue(!Ranks.with(s, front, 25, new Vec3(24, 64, 0.5)), "inside, by the city");
        test.assertTrue(!Ranks.with(s, front, 25, new Vec3(45, 64, 0.5)), "only looking on");
        test.assertTrue(!Ranks.with(s, front, 25, new Vec3(33, 90, 0.5)), "high above");
        test.assertTrue(!Ranks.with(s, front, 25, new Vec3(-30, 64, 0.5)), "on the other side");
        test.succeed();
    }

    /** News of players this server does not know, or that make no sense. */
    @GameTest
    public void nobodyIsTold(GameTestHelper test) {
        for (String who : new String[] {"ann", "00000000-0000-0000-0000-000000000001"}) {
            Ranks.told(Clayfolk.cities(), JsonParser.parseString("{\"kind\":\"in_ranks\",\"city\":0,\"from\":0,\"player\":\"" + who + "\"}").getAsJsonObject());
        }
        if (Clayfolk.status() == null) { // no cities to name
            test.succeed();
            return;
        }
        ServerPlayer p = Steps.survivor(test);
        Ranks.told(Clayfolk.cities(), JsonParser.parseString("{\"kind\":\"in_ranks\",\"city\":0,\"from\":0,\"player\":\"" + p.getStringUUID() + "\"}").getAsJsonObject());
        test.assertTrue(Found.has(p, "ranks"), "nobody took note of who joined");
        Steps.leave(p);
        test.succeed();
    }
}

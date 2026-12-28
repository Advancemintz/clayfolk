package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.test.Steps;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.LongStream;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** People who pass pots of water along to a fire. */
public final class BrigadeTests {
    private static Soldier idle(int i) {
        return new Soldier(i, 1, Soldier.REST, BucketLine.CALLED, 0, 0, 20_000);
    }

    @GameTest
    public void potsGoAlongTheLine(GameTestHelper test) {
        Scene.Pose home = new Scene.Pose(50, 64, 50, Scene.Act.IDLE, Scene.Carry.NONE);
        for (int pots = 1; pots <= 3; pots++) {
            BucketLine line = new BucketLine(new Vec3(0, 0, 0), new Vec3(6, 0, 0), 1000, 0, pots, LongStream.range(0, 6).map(i -> i << 32 | 1).boxed().toList());
            test.assertTrue(line.pose(idle(3), home, 1000).equals(home) && line.pose(idle(9), home, 1500).equals(home), "too soon, or not one of them");
            test.assertTrue(line.pose(new Soldier(3, 1, Soldier.DIG, 0, 8, 0, 20_000), home, 1500).equals(home), "a digger came back for it");
            for (int n = 0; n < 12; n++) {
                long at = line.arrives(n);
                test.assertTrue(line.pose(idle(5), home, at).carry() == Scene.Carry.FULL_POT, "pot " + n + " of " + pots + " is not there yet");
                test.assertTrue(line.pose(idle(5), home, at + BucketLine.PASS).carry() != Scene.Carry.FULL_POT, "it is still there");
            }
            for (long now = 1100; now < 2000; now += 7) {
                long t = now;
                long seen = IntStream.range(0, 6).filter(i -> line.pose(idle(i), home, t).carry() != Scene.Carry.NONE).count();
                test.assertTrue(seen <= pots && (t < line.arrives(pots) || seen > 0), seen + " of " + pots + " pots at " + t);
            }
            Scene.Pose third = line.pose(idle(3), home, 1500);
            test.assertTrue(Math.abs(third.x() - 3.6) < 0.01 && third.z() == 0, "out of line: " + third);
            test.assertTrue(line.pose(new Soldier(3, 1, Soldier.REST, -1, 0, 0, 20_000), home, 1500).equals(home), "nobody called this one");
            List<Long> others = LongStream.of(0, 1, 2, 4, 5, 8).map(i -> i << 32 | 1).boxed().toList();
            test.assertTrue(line.filled(others).people().get(3) == (8L << 32 | 1) && line.filled(line.people()) == line, "nobody fills the gap");
            BucketLine over = line.over(1500);
            test.assertTrue(over.pose(idle(3), home, 1500 + BucketLine.GATHER).equals(home) && over.done(1501 + BucketLine.GATHER), "they never go home");
            FriendlyByteBuf b = new FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
            over.write(b);
            test.assertTrue(BucketLine.read(b).equals(over) && b.readableBytes() == 0, "changed on the way");
        }
        test.assertTrue(Language.getInstance().has("message.clayfolk.fire.out"), "no words for it");
        test.succeed();
    }

    /** On the ground, on a trunk, beside it, and in the leaves. */
    @GameTest
    public void theyLookUp(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, 8800, 10_400, 16);
        Brigade b = new Brigade(Clayfolk.cities()) {
            @Override
            ServerLevel level() {
                return level;
            }
        };
        for (int y = 0; y < 4; y++) level.setBlockAndUpdate(at.above(y), Blocks.OAK_LOG.defaultBlockState());
        for (int y = 4; y < 7; y++) level.setBlockAndUpdate(at.offset(2, y, 0), Blocks.OAK_LEAVES.defaultBlockState());
        test.assertTrue(b.fire(at.getX(), at.getZ(), at.getY()) == null, "a fire that is not there");
        for (BlockPos f : List.of(at.above(4), at.east().above(3), at.offset(2, 7, 0), at.offset(5, 0, 5))) {
            level.setBlock(f, Blocks.FIRE.defaultBlockState(), net.minecraft.world.level.block.Block.UPDATE_CLIENTS | net.minecraft.world.level.block.Block.UPDATE_KNOWN_SHAPE);
            test.assertTrue(f.equals(b.fire(f.getX(), f.getZ(), at.getY())), "they do not see " + f.subtract(at));
            level.removeBlock(f, false);
        }
        test.succeed();
    }

    /** A log burns until they put it out. A fireplace beside it is left alone. */
    @GameTest(maxTicks = 2400, skyAccess = true)
    public void aFireIsPutOut(GameTestHelper test) {
        Cities cities = Clayfolk.cities();
        if (Clayfolk.status() == null) {
            test.succeed();
            return;
        }
        ServerPlayer p = Steps.survivor(test);
        Steps.visit(test, p);
        ServerLevel level = test.getLevel();
        BlockPos[] log = new BlockPos[1];
        int[] city = {-1};
        boolean[] done = {false};
        test.onEachTick(() -> {
            p.setHealth(p.getMaxHealth());
            BlockPos camp = cities.nearestCamp(p.getX(), p.getZ(), 1000);
            Site s = camp == null ? null : cities.site(cities.cityAt(camp));
            CoreView.City c = s == null ? null : cities.view().cities().get(s.city);
            if (c == null || done[0]) return;
            if (log[0] == null) {
                for (int i = 0; i < 16 && log[0] == null; i++) {
                    int x = s.center.getX() + (int) (Math.cos(i * 0.39) * 10), z = s.center.getZ() + (int) (Math.sin(i * 0.39) * 10), y = Ground.top(level, x, z);
                    if (y != Ground.NONE && Math.abs(y - s.center.getY()) < 4 && level.getBlockState(new BlockPos(x, y, z)).canBeReplaced() && level.canSeeSky(new BlockPos(x, y, z))) log[0] = new BlockPos(x, y, z);
                }
                test.assertTrue(log[0] != null, "nowhere to light a fire");
                city[0] = s.city;
                cities.join(s.city, 12);
                cities.offer(p, camp, new ItemStack(Tool.POT.item, 4));
                level.setBlockAndUpdate(log[0], Blocks.OAK_LOG.defaultBlockState());
                level.setBlockAndUpdate(log[0].north(5).below(), Blocks.WATER.defaultBlockState());
                level.setBlockAndUpdate(log[0].east(3), Blocks.NETHERRACK.defaultBlockState());
                level.setBlockAndUpdate(log[0].east(3).above(), Blocks.FIRE.defaultBlockState());
            }
            // They hide first from players they fear, and other tests have some near this camp too.
            s.hiddenUntil = 0;
            // Pots break now and then.
            if (c.tools().whole().get(Tool.POT.ordinal()) == 0 && level.getGameTime() % 40 == 0) cities.offer(p, camp, new ItemStack(Tool.POT.item, 4));
            BlockPos fire = log[0].above();
            BucketLine line = cities.brigade().line(s.city);
            // It could go out by itself, but not before they are there.
            if (cities.brigade().saved(s.city) == 0) {
                if (!level.getBlockState(log[0]).is(Blocks.OAK_LOG)) level.setBlockAndUpdate(log[0], Blocks.OAK_LOG.defaultBlockState()); // burnt, and there may be a street by now
                if (!level.getBlockState(fire).is(Blocks.FIRE)) level.setBlockAndUpdate(fire, Blocks.FIRE.defaultBlockState());
                return;
            }
            test.assertTrue(line != null && line.people().size() >= 3 && line.pots() >= 1, "put out by " + line);
            test.assertTrue(Math.hypot(line.to().x - fire.getX() - 0.5, line.to().z - fire.getZ() - 0.5) < 3, "far from it: " + line);
            // The fire of their camp is somewhere else. If only a few are free, they do not reach all the way.
            // It may have spread before they came, so the line need not start at the log.
            Vec3 water = new Vec3(log[0].getX() + 0.5, 0, log[0].getZ() - 4.5);
            double off = line.from().subtract(line.to()).normalize().dot(water.subtract(line.to()).normalize());
            test.assertTrue(off > 0.99, "the water is at " + water + ": " + line);
            if (line.until() == 0) return;
            test.assertTrue(level.getBlockState(log[0].east(3).above()).is(Blocks.FIRE), "they put out a fireplace");
            for (BlockPos b : List.of(log[0].east(3).above(), log[0].east(3), fire, log[0])) level.removeBlock(b, false);
            level.setBlockAndUpdate(log[0].north(5).below(), Blocks.GRASS_BLOCK.defaultBlockState());
            done[0] = true;
        });
        test.succeedWhen(() -> {
            test.assertTrue(done[0], "still burning at " + log[0] + ": " + cities.brigade().describe(city[0]));
            Steps.leave(p);
        });
    }
}

package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.folk.ClayBoulder;
import dev.clayfolk.folk.Colossus;
import dev.clayfolk.folk.GolemMob;
import dev.clayfolk.folk.GolemMob.Kind;
import dev.clayfolk.folk.Heart;
import dev.clayfolk.folk.SoldierMob;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The greatest of clay giants in the world. These hold with the core missing too. */
public final class ColossusTests {
    private static final int RIVAL = 2;
    private long clock;

    private static Vec3 mid(BlockPos at) {
        return Vec3.atBottomCenterOf(at);
    }

    /** A stone floor with nothing on it, and its first open block in the middle. */
    private static BlockPos plain(GameTestHelper test, int x, int reach) {
        BlockPos at = WallTests.country(test, x, 9600, reach + 8);
        at = at.atY(Math.max(at.getY(), 70));
        WallTests.fill(test.getLevel(), at.offset(-reach, 0, -reach), 2 * reach + 1, 14, 2 * reach + 1, Blocks.AIR);
        WallTests.fill(test.getLevel(), at.offset(-reach, -1, -reach), 2 * reach + 1, 1, 2 * reach + 1, Blocks.STONE);
        return at;
    }

    private static GolemMob colossus(GameTestHelper test, Vec3 at, int city) {
        GolemMob m = GolemMob.send(test.getLevel(), at, Kind.COLOSSUS, RIVAL, city, 400, 400);
        test.assertTrue(m != null, "no room for it at " + at);
        return m;
    }

    /** Does the first once anyone there moves at all, which takes a while on a slow machine, and the others so many ticks after that. */
    private static void after(GameTestHelper test, BlockPos at, Runnable first, int soon, Runnable then, int late, Runnable last) {
        long[] began = {-1};
        WallTests.ready(test, at, 12, () -> {
            first.run();
            began[0] = test.getTick();
        });
        test.onEachTick(() -> {
            if (began[0] < 0) return;
            if (test.getTick() == began[0] + soon) then.run();
            if (test.getTick() == began[0] + late) last.run();
        });
    }

    private static Mob husk(ServerLevel level, Vec3 at) {
        Mob e = EntityTypes.HUSK.create(level, net.minecraft.world.entity.EntitySpawnReason.MOB_SUMMONED);
        e.snapTo(at);
        e.setNoAi(true);
        e.setPersistenceRequired();
        level.addFreshEntity(e);
        return e;
    }

    private static Map<BlockPos, BlockState> blocks(ServerLevel level, BlockPos at, int reach) {
        Map<BlockPos, BlockState> out = new HashMap<>();
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-reach, -3, -reach), at.offset(reach, 12, reach))) out.put(p.immutable(), level.getBlockState(p));
        return out;
    }

    private static void unharmed(GameTestHelper test, Map<BlockPos, BlockState> before) {
        before.forEach((p, s) -> {
            // Grass may spread, and gates may swing.
            BlockState now = test.getLevel().getBlockState(p);
            test.assertTrue(now.getBlock() == s.getBlock() || s.is(net.minecraft.tags.BlockTags.DIRT) || s.is(Blocks.GRASS_BLOCK), s + " at " + p + " became " + now);
        });
    }

    /** A wall as others cannot get over, and it does not even scratch it. */
    @GameTest(maxTicks = 900)
    public void itStepsOverACityWall(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, 17_000, 9600, 48);
        Site s = WallTests.site(at);
        Walls walls = new Walls(Clayfolk.cities());
        WallTests.build(test, () -> walls.work(level, s, WallTests.city(Wall.STONE, 100), clock++), () -> s.ring() != null && s.ring().finished());
        Map<BlockPos, BlockState> before = blocks(level, at, 30);
        GolemMob m = null;
        for (int i = 0; i < 16 && m == null; i++) {
            double a = i * Math.PI / 8;
            m = GolemMob.send(level, mid(at).add(new Vec3(Math.cos(a), 0, Math.sin(a)).scale(s.ring().radius + 7)), Kind.COLOSSUS, RIVAL, -2, 400, 400);
        }
        test.assertTrue(m != null, "no room for it");
        GolemMob it = m;
        test.assertTrue(!s.ring().inside(it.getX(), it.getZ()), "already inside");
        it.post = it.home = mid(at);
        test.succeedWhen(() -> {
            test.assertTrue(it.position().subtract(mid(at)).horizontalDistance() < 4, "it is " + it.position().subtract(mid(at)) + " away");
            unharmed(test, before);
            it.discard();
        });
    }

    /** Over what is tiny, and around what is not. */
    @GameTest(maxTicks = 1200)
    public void itGoesAroundAHouse(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = plain(test, 17_400, 24);
        // Four high, right in its way, with a flat roof. And a low garden wall it may step over.
        AABB house = AABB.encapsulatingFullBlocks(at.offset(-4, 0, -5), at.offset(3, 3, 5));
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-4, 0, -5), at.offset(3, 3, 5))) {
            boolean shell = p.getX() == at.getX() - 4 || p.getX() == at.getX() + 3 || Math.abs(p.getZ() - at.getZ()) == 5 || p.getY() == at.getY() + 3;
            if (!shell) continue;
            level.setBlockAndUpdate(p, Blocks.OAK_PLANKS.defaultBlockState());
            Placed.add(level, p);
        }
        for (int z = -24; z <= 24; z++) {
            level.setBlockAndUpdate(at.offset(-9, 0, z), Blocks.COBBLESTONE.defaultBlockState());
            Placed.add(level, at.offset(-9, 0, z));
        }
        Map<BlockPos, BlockState> before = blocks(level, at, 24);
        GolemMob m = colossus(test, mid(at).add(-16, 0, 0), -2);
        m.post = m.home = mid(at).add(16, 0, 0);
        double[] high = {0};
        test.onEachTick(() -> {
            if (m.isRemoved()) return;
            test.assertTrue(!m.getBoundingBox().deflate(0.15).intersects(house), "it walked into the house at " + m.position().subtract(mid(at)));
            high[0] = Math.max(high[0], m.getY() - at.getY());
        });
        test.succeedWhen(() -> {
            test.assertTrue(m.position().distanceTo(m.post) < 4, "it is at " + m.position().subtract(mid(at)));
            test.assertTrue(high[0] > 0.5 && high[0] < 2, "it climbed to " + high[0]);
            unharmed(test, before);
            m.discard();
        });
    }

    /** Its foes, and not whoever else is near. */
    @GameTest(maxTicks = 3000)
    public void itStomps(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = plain(test, 17_800, 12);
        GolemMob m = colossus(test, mid(at), 5);
        m.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        Mob foe = husk(level, mid(at).add(3, 0, 0)), other = husk(level, mid(at).add(-3, 0, 0)), indoors = husk(level, mid(at).add(0, 0, 4));
        level.setBlockAndUpdate(BlockPos.containing(indoors.position()).above(2), Blocks.STONE.defaultBlockState());
        for (int y = 0; y < 3; y++) level.setBlockAndUpdate(BlockPos.containing(indoors.position()).offset(0, y, -1), Blocks.STONE.defaultBlockState());
        SoldierMob rival = SoldierMob.send(level, mid(at).add(0, 0, -3), SoldierMob.Role.WARRIOR, 1, -3, false), friend = SoldierMob.send(level, mid(at).add(2, 0, -2), SoldierMob.Role.WARRIOR, RIVAL, 5, false);
        SoldierMob second = SoldierMob.send(level, mid(at).add(1, 0, -3), SoldierMob.Role.WARRIOR, 1, -3, false);
        for (Mob x : List.of(rival, friend, second)) x.setNoAi(true);
        rival.setHealth(40);
        float full = foe.getHealth();
        for (Mob x : List.of(foe, other, indoors, rival, friend, second)) x.setOnGround(true);
        float friends = friend.getHealth(), seconds = second.getHealth();
        after(test, at, () -> m.fight(List.of(foe, indoors, rival), 200), 8, () -> test.assertTrue(foe.getHealth() == full, "without a warning"), Colossus.RAISE + 14, () -> {
            test.assertTrue(foe.getHealth() < full - 8, "its foe has " + foe.getHealth());
            test.assertTrue(second.getHealth() < seconds, "it spared one of the other side");
            test.assertTrue(other.getHealth() == full && friend.getHealth() == friends, "it hurt somebody else");
            test.assertTrue(indoors.getHealth() == full, "it hurt somebody behind a wall");
            for (Entity x : List.of(m, foe, other, indoors, rival, friend, second)) x.discard();
            test.succeed();
        });
    }

    @GameTest(maxTicks = 300)
    public void itHurlsClay(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = plain(test, 18_100, 24);
        GolemMob m = colossus(test, mid(at).add(-10, 0, 0), -1);
        m.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        Mob foe = husk(level, mid(at).add(10, 0, 0));
        // Glass behind them, which a careless throw would break.
        for (int z = -3; z <= 3; z++) for (int y = 0; y < 4; y++) level.setBlockAndUpdate(at.offset(13, y, z), Blocks.GLASS.defaultBlockState());
        Map<BlockPos, BlockState> before = blocks(level, at, 24);
        boolean[] seen = {false};
        float full = foe.getHealth();
        m.fight(List.of(foe), 300);
        test.onEachTick(() -> seen[0] |= !level.getEntitiesOfClass(ClayBoulder.class, new AABB(at).inflate(30)).isEmpty());
        test.succeedWhen(() -> {
            test.assertTrue(seen[0] && foe.getHealth() < full - 5, "it has " + foe.getHealth() + " of " + full);
            unharmed(test, before);
            m.discard();
            foe.discard();
        });
    }

    /** Slowly, and half its clay and its heart are left. */
    @GameTest(maxTicks = 3000)
    public void itFalls(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = plain(test, 18_400, 12);
        GolemMob m = colossus(test, mid(at), -1);
        m.remains = 75;
        m.setHeart(Heart.SEA);
        after(test, at, () -> {
            m.hurtServer(level, level.damageSources().generic(), 1000);
            test.assertTrue(m.isDeadOrDying(), "it has " + m.getHealth());
        }, Colossus.FALLS, () -> test.assertTrue(!m.isRemoved(), "gone before it hit the ground"), 90, () -> {
            test.assertTrue(m.isRemoved(), "still there");
            List<ItemEntity> left = level.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(8));
            int clay = left.stream().filter(i -> i.getItem().is(Items.CLAY)).mapToInt(i -> i.getItem().getCount()).sum();
            test.assertTrue(clay == 75 && left.stream().anyMatch(i -> i.getItem().is(Items.HEART_OF_THE_SEA)), "left " + left);
            left.forEach(Entity::discard);
            test.succeed();
        });
    }

    /** Someone digs the ground away under it. */
    @GameTest(maxTicks = 200)
    public void itDoesNotHangInTheAir(GameTestHelper test) {
        BlockPos at = plain(test, 18_700, 12);
        GolemMob m = colossus(test, mid(at), -1);
        WallTests.fill(test.getLevel(), at.offset(-3, -8, -3), 7, 8, 7, Blocks.AIR);
        WallTests.fill(test.getLevel(), at.offset(-3, -9, -3), 7, 1, 7, Blocks.STONE);
        test.succeedWhen(() -> {
            test.assertTrue(Math.abs(m.getY() - at.getY() + 8) < 0.1, "it is at " + (m.getY() - at.getY()));
            m.discard();
        });
    }
}

package dev.clayfolk.test;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.city.CoreView;
import dev.clayfolk.city.Site;
import dev.clayfolk.folk.GolemMob;
import dev.clayfolk.folk.GolemMob.Kind;
import dev.clayfolk.folk.SoldierMob;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Clay giants in the world. All but the last hold with the core missing too. */
public final class GolemTests {
    private static void floor(GameTestHelper test) {
        for (int x = 0; x < 8; x++) for (int z = 0; z < 8; z++) test.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
    }

    private static Vec3 at(GameTestHelper test, int x, int z) {
        return Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(x, 1, z)));
    }

    private static GolemMob golem(GameTestHelper test, int x, int z, Kind kind, int city) {
        GolemMob m = GolemMob.send(test.getLevel(), at(test, x, z), kind, 0, city, 40, 40);
        test.assertTrue(m != null, "no room for a " + kind);
        return m;
    }

    private static <T extends net.minecraft.world.entity.Entity> List<T> around(GameTestHelper test, Class<T> type) {
        return test.getLevel().getEntitiesOfClass(type, new AABB(test.absolutePos(new BlockPos(4, 2, 4))).inflate(7), e -> true);
    }

    /** An avatar lets a friend's slip pass, and nobody else's. */
    @GameTest(maxTicks = 60, padding = 8)
    public void anAvatarKnowsItsFriend(GameTestHelper test) {
        floor(test);
        GolemMob m = golem(test, 4, 4, Kind.AVATAR, -1);
        Mob friend = test.spawn(EntityTypes.HUSK, new BlockPos(2, 1, 4)), other = test.spawn(EntityTypes.HUSK, new BlockPos(6, 1, 4));
        for (Mob x : List.of(friend, other)) x.setNoAi(true);
        m.friend = friend.getUUID();
        test.assertTrue(m.kind() == Kind.AVATAR && m.getBbHeight() == 1.8f, "it is not the size of a player");
        m.hurtServer(test.getLevel(), test.getLevel().damageSources().mobAttack(friend), 1);
        test.assertTrue(!m.isFighting(), "it turned on a friend");
        test.runAfterDelay(25, () -> {
            m.hurtServer(test.getLevel(), test.getLevel().damageSources().mobAttack(other), 1);
            test.assertTrue(m.isFighting(), "it did not hit back");
            test.succeed();
        });
    }

    @GameTest(maxTicks = 100, padding = 8)
    public void aGiantSimplyDies(GameTestHelper test) {
        floor(test);
        GolemMob m = golem(test, 4, 4, Kind.GOLEM, -1);
        m.remains = 20;
        test.assertTrue(m.cracks() == 0, "cracked from the start");
        m.hurtServer(test.getLevel(), test.getLevel().damageSources().generic(), 30);
        test.assertTrue(m.isAlive() && m.cracks() == 2, "should be badly cracked at " + m.getHealth());
        test.runAfterDelay(15, () -> m.hurtServer(test.getLevel(), test.getLevel().damageSources().generic(), 30));
        test.runAfterDelay(50, () -> {
            test.assertTrue(m.isRemoved(), "still there");
            // It does not break up into smaller ones. Only clay is left.
            // Those who were there before it died, 35 ticks ago, are only passing by from another test.
            List<LivingEntity> out = around(test, LivingEntity.class).stream().filter(e -> e.tickCount <= 40).toList();
            test.assertTrue(out.isEmpty(), "something came out of it: " + out);
            int clay = around(test, ItemEntity.class).stream().filter(i -> i.getItem().is(Items.CLAY)).mapToInt(i -> i.getItem().getCount()).sum();
            test.assertTrue(clay == 20, "left " + clay + " blocks of clay");
            test.succeed();
        });
    }

    @GameTest(maxTicks = 900, padding = 8)
    public void giantsFightOtherFactions(GameTestHelper test) {
        floor(test);
        GolemMob a = golem(test, 1, 1, Kind.BRUTE, -5), b = golem(test, 6, 6, Kind.BRUTE, -6);
        a.fight(List.of(b), 900);
        b.fight(List.of(a), 900);
        test.succeedWhen(() -> test.assertTrue(a.isAlive() != b.isAlive(), "both have " + a.getHealth() + " and " + b.getHealth()));
    }

    @GameTest(maxTicks = 200, padding = 8)
    public void aGiantHitsBack(GameTestHelper test) {
        floor(test);
        GolemMob m = golem(test, 2, 2, Kind.GOLEM, -1);
        Mob enemy = test.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(6, 1, 6));
        test.assertTrue(!m.isFighting(), "looking for trouble");
        m.hurtServer(test.getLevel(), test.getLevel().damageSources().mobAttack(enemy), 1);
        test.assertTrue(m.isFighting(), "did not mind");
        test.succeedWhen(() -> test.assertTrue(enemy.getHealth() <= 10, "enemy has " + enemy.getHealth()));
    }

    @GameTest(padding = 8)
    public void itsOwnSideCannotHurtIt(GameTestHelper test) {
        floor(test);
        GolemMob m = golem(test, 4, 4, Kind.BRUTE, 100_000);
        var level = test.getLevel();
        SoldierMob friend = SoldierMob.send(level, at(test, 1, 1), SoldierMob.Role.WARRIOR, 0, 100_000, false);
        SoldierMob rival = SoldierMob.send(level, at(test, 6, 1), SoldierMob.Role.WARRIOR, 1, 100_001, false);
        test.assertTrue(!m.hurtServer(level, level.damageSources().mobAttack(friend), 5) && m.getHealth() == 40, "hurt by a friend");
        test.assertTrue(!friend.hurtServer(level, level.damageSources().mobAttack(m), 5), "hurt a friend");
        test.assertTrue(m.hurtServer(level, level.damageSources().mobAttack(rival), 5) && m.getHealth() == 35, "not hurt by a rival");
        m.discard();
        friend.discard();
        rival.discard();
        test.succeed();
    }

    /** The simulation keeps them. Saving the mob as well would make two. */
    @GameTest
    public void giantsAreNotSavedTwice(GameTestHelper test) {
        for (Kind k : Kind.values()) {
            GolemMob m = k.type().create(test.getLevel(), net.minecraft.world.entity.EntitySpawnReason.EVENT);
            // This is what the game asks for each mob in a chunk that it writes down.
            var out = net.minecraft.world.level.storage.TagValueOutput.createWithoutContext(net.minecraft.util.ProblemReporter.DISCARDING);
            test.assertTrue(!m.save(out) && out.buildResult().isEmpty(), k + " would be saved with the chunk");
        }
        test.succeed();
    }

    /** From the core to the world and back: raised, sent at a player, hurt, killed and never seen again. */
    @GameTest(maxTicks = 1200, skyAccess = true)
    public void aCityRaisesAGiant(GameTestHelper test) {
        var cities = Clayfolk.cities();
        if (Clayfolk.status() == null) {
            test.succeed();
            return;
        }
        ServerPlayer p = Steps.survivor(test);
        Steps.visit(test, p);
        int[] stage = {0};
        GolemMob[] it = {null};
        BlockPos[] built = {null};
        java.util.Set<Integer> before = new java.util.HashSet<>(); // the test world is kept between runs
        test.onEachTick(() -> {
            Site s = cities.places().stream().findFirst().orElse(null);
            if (s == null) return;
            CoreView.City c = cities.seen().cities().get(s.city);
            if (c == null) return;
            var here = test.getLevel().getEntitiesOfClass(GolemMob.class, new AABB(s.center).inflate(24), m -> m.isAlive() && !before.contains(m.golem));
            p.setHealth(p.getMaxHealth()); // the war party is not the point
            switch (stage[0]) {
                case 0 -> {
                    c.golems().forEach(g -> before.add(g.id()));
                    test.assertTrue(cities.mould(s.center.getX(), s.center.getZ(), Kind.BRUTE), "no city to raise it");
                    stage[0]++;
                }
                case 1 -> {
                    if (here.isEmpty()) return;
                    it[0] = here.getFirst();
                    test.assertTrue(here.size() == 1 && it[0].city == s.city && it[0].getHealth() == 40, "raised " + here);
                    if (built[0] == null) {
                        // Something gets built right where it stands, and it has to move.
                        built[0] = it[0].blockPosition();
                        test.getLevel().setBlockAndUpdate(built[0], Blocks.STONE.defaultBlockState());
                        return;
                    }
                    if (it[0].getBoundingBox().intersects(new AABB(built[0]).deflate(0.1))) return;
                    test.getLevel().setBlockAndUpdate(built[0], Blocks.AIR.defaultBlockState());
                    // A war party goes out, and the giant goes with it.
                    test.assertTrue(!it[0].isFighting() && cities.attempt(p, "kill"), "no war party");
                    stage[0]++;
                }
                case 2 -> {
                    if (!it[0].isFighting() || it[0].distanceTo(p) > 2.5) return;
                    p.setGameMode(GameType.CREATIVE);
                    it[0].hurtServer(test.getLevel(), test.getLevel().damageSources().generic(), 10);
                    stage[0]++;
                }
                case 3 -> {
                    // The core hears of the wound.
                    if (c.golems().stream().noneMatch(g -> g.id() == it[0].golem && g.health() == 30)) return;
                    it[0].hurtServer(test.getLevel(), test.getLevel().damageSources().generic(), 100);
                    stage[0]++;
                }
                case 4 -> {
                    if (c.golems().stream().anyMatch(g -> g.id() == it[0].golem)) return;
                    test.runAfterDelay(60, () -> {
                        var again = test.getLevel().getEntitiesOfClass(GolemMob.class, new AABB(s.center).inflate(24), m -> !before.contains(m.golem));
                        test.assertTrue(again.isEmpty(), "it came back: " + again);
                        Steps.leave(p);
                        test.succeed();
                    });
                    stage[0]++;
                }
                default -> {}
            }
        });
    }
}

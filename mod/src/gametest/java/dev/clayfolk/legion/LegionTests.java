package dev.clayfolk.legion;

import dev.clayfolk.city.Placed;
import dev.clayfolk.test.Steps;
import dev.clayfolk.under.Below;
import dev.clayfolk.under.Clays;
import dev.clayfolk.under.Lands;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/** The Legion's forts: where they stand, what they are built of, who is in them, and how one is broken. */
public class LegionTests {
    private static void load(ServerLevel level, BlockPos middle, int reach, boolean on) {
        for (int cx = middle.getX() - reach >> 4; cx <= middle.getX() + reach >> 4; cx++) {
            for (int cz = middle.getZ() - reach >> 4; cz <= middle.getZ() + reach >> 4; cz++) {
                level.setChunkForced(cx, cz, on);
                if (on) level.getChunk(cx, cz);
            }
        }
    }

    /** The fort nearest the middle of the Kilnlands that is not the Bottle Kiln's. */
    private static BlockPos plainFort(Lands lands) {
        BlockPos kiln = Forts.kilnFort(lands), best = null;
        int x = (int) (lands.kilnX * 0.87), z = (int) (lands.kilnZ * 0.87);
        for (int cx = Math.floorDiv(x, Forts.CELL) - 6; cx <= Math.floorDiv(x, Forts.CELL) + 6; cx++) {
            for (int cz = Math.floorDiv(z, Forts.CELL) - 6; cz <= Math.floorDiv(z, Forts.CELL) + 6; cz++) {
                BlockPos s = Forts.site(lands, cx, cz);
                if (s != null && !s.equals(kiln) && (best == null || s.distToCenterSqr(x, s.getY(), z) < best.distToCenterSqr(x, best.getY(), z))) best = s;
            }
        }
        return best;
    }

    /**
     * The Bottle Kiln walks in one fort of a world, the nearest to the Great Kiln, and nowhere else. When it falls
     * there it is out for good: the pen opens, and it does not come back with the fort's people.
     */
    @GameTest(maxTicks = 300)
    public void theBottleKilnWalksInOneFort(GameTestHelper test) {
        ServerLevel below = Below.open(test.getLevel().getServer());
        Lands lands = new Lands(below.getSeed());
        for (long seed = 1; seed <= 30; seed++) test.assertTrue(Forts.kilnFort(new Lands(seed)) != null, "the world of seed " + seed + " has no fort for the Bottle Kiln");
        BlockPos at = Forts.kilnFort(lands);
        test.assertTrue(at.equals(Forts.kilnFort(new Lands(below.getSeed()))) && lands.land(at.getX(), at.getZ()) == Lands.Land.KILNLANDS, "the Bottle Kiln's fort is not one place in the Kilnlands");
        test.assertTrue(at.equals(Forts.nearest(lands, lands.kilnX, lands.kilnZ, 3)) && Math.hypot(at.getX() - lands.kilnX, at.getZ() - lands.kilnZ) < 1300, "it is not the fort nearest the Great Kiln");
        test.assertTrue(!Forts.kilnOut(below), "the Bottle Kiln is out before anyone came");
        // What it spits: one of the Legion who belongs to no fort, and who is not kept when nobody is about.
        test.assertTrue(Forts.spat(below) instanceof Legionary l && l.fort() == 0 && !l.captain() && !l.standing() && !l.isPersistenceRequired() && below.getEntity(l.getUUID()) == null, "what the Bottle Kiln spits is not a loose legionary");
        load(below, at, 64, true);
        Fort f = Forts.found(below, at, Forts.turns(lands, at));
        Forts.raise(below, f);
        Forts.man(below, f);
        AABB round = new AABB(at).inflate(64);
        ServerPlayer p = Steps.survivor(test);
        int[] stage = {0};
        test.onEachTick(() -> {
            p.setHealth(p.getMaxHealth());
            List<dev.clayfolk.under.boss.BottleKiln> kilns = below.getEntitiesOfClass(dev.clayfolk.under.boss.BottleKiln.class, round);
            if (stage[0] == 0) {
                if (kilns.isEmpty() || Forts.held(below, f).size() < Forts.HELD) return;
                // Manned again, there is still one.
                Forts.man(below, f);
                stage[0] = 1;
            } else if (stage[0] == 1) {
                test.assertTrue(kilns.size() == 1, kilns.size() + " Bottle Kilns walk in the fort");
                dev.clayfolk.under.boss.BottleKiln k = kilns.getFirst();
                test.assertTrue(k.lit() && k.getHomePosition().closerThan(at, 3) && k.blockPosition().closerThan(at, Fort.REACH), "it is not alight in its fort: " + k.blockPosition());
                test.assertTrue(Forts.garrison(below, f).size() == 1 + Forts.GUARDS + Forts.RANKS, "its fort has a garrison of " + Forts.garrison(below, f).size());
                // Its fire is put out, and it is struck down by the player.
                k.doused(below);
                test.assertTrue(!k.lit(), "water did not put its fire out");
                k.hurtServer(below, below.damageSources().playerAttack(p), 5000);
                test.assertTrue(!k.isAlive() && Forts.kilnOut(below), "it fell, and it is not out");
                stage[0] = 2;
            } else if (stage[0] == 2) {
                test.assertTrue(Forts.held(below, f).isEmpty() && f.freed() == Forts.HELD, "the Bottle Kiln is out and " + Forts.held(below, f).size() + " are still held");
                // It does not come back with the fort's people.
                Forts.man(below, f);
                stage[0] = 3;
            } else if (stage[0] == 3) {
                test.assertTrue(kilns.stream().noneMatch(net.minecraft.world.entity.LivingEntity::isAlive), "a new Bottle Kiln walks where the old one fell");
                for (Legionary l : Forts.garrison(below, f)) l.discard();
                for (Captive c : below.getEntitiesOfClass(Captive.class, round)) c.discard();
                Steps.leave(p);
                load(below, at, 64, false);
                test.succeed();
            }
        });
    }

    /** The same seed has the same forts, all of them in the Kilnlands, apart from each other, with the gate away from the Great Kiln. None is in the wet lands. */
    @GameTest
    public void fortsFollowTheSeed(GameTestHelper test) {
        Lands lands = new Lands(test.getLevel().getSeed()), again = new Lands(test.getLevel().getSeed());
        int cx = Math.floorDiv((int) (lands.kilnX * 0.87), Forts.CELL), cz = Math.floorDiv((int) (lands.kilnZ * 0.87), Forts.CELL);
        List<BlockPos> sites = new ArrayList<>();
        for (int i = cx - 5; i <= cx + 5; i++) {
            for (int j = cz - 5; j <= cz + 5; j++) {
                BlockPos s = Forts.site(lands, i, j);
                test.assertTrue(java.util.Objects.equals(s, Forts.site(again, i, j)), "the fort of a square moved");
                if (s == null) continue;
                sites.add(s);
                for (int dx = -Fort.REACH; dx <= Fort.REACH; dx += Fort.REACH) for (int dz = -Fort.REACH; dz <= Fort.REACH; dz += Fort.REACH) {
                    test.assertTrue(lands.land(s.getX() + dx, s.getZ() + dz) == Lands.Land.KILNLANDS, "a fort at " + s + " stands partly in the " + lands.land(s.getX() + dx, s.getZ() + dz));
                }
                // Whoever stands in the gate has the Great Kiln behind them.
                BlockPos gate = new Fort(s, Forts.turns(lands, s)).world(0, 0, Fort.REACH);
                test.assertTrue(gate.distToCenterSqr(lands.kilnX, gate.getY(), lands.kilnZ) > s.distToCenterSqr(lands.kilnX, s.getY(), lands.kilnZ), "the gate of the fort at " + s + " looks at the Great Kiln");
            }
        }
        test.assertTrue(sites.size() >= 3 && sites.size() <= 40, sites.size() + " forts in 121 squares of the Kilnlands");
        for (BlockPos a : sites) for (BlockPos b : sites) test.assertTrue(a == b || !a.closerThan(b, 4 * Fort.REACH), "two forts stand at " + a + " and " + b);
        for (int i = -2; i <= 2; i++) for (int j = -2; j <= 2; j++) test.assertTrue(Forts.site(lands, i, j) == null, "a fort in the wet lands");
        test.assertTrue(Forts.nearest(lands, (int) (lands.kilnX * 0.87), (int) (lands.kilnZ * 0.87), 6) != null, "no fort near the middle of the Kilnlands");
        test.succeed();
    }

    /** Towers follow the seed too. Each stands in the Slipmarsh, low, and there is one within reach of the middle of the map. */
    @GameTest
    public void towersFollowTheSeed(GameTestHelper test) {
        Lands lands = new Lands(test.getLevel().getSeed()), again = new Lands(test.getLevel().getSeed());
        int found = 0;
        for (int i = -8; i <= 8; i++) {
            for (int j = -8; j <= 8; j++) {
                BlockPos s = Towers.site(lands, i, j);
                test.assertTrue(java.util.Objects.equals(s, Towers.site(again, i, j)), "the tower of a square moved");
                if (s == null) continue;
                found++;
                test.assertTrue(lands.land(s.getX(), s.getZ()) == Lands.Land.SLIPMARSH && s.getY() >= Lands.SLIP - 1 && s.getY() <= Lands.SLIP + 3, "a tower at " + s + " in the " + lands.land(s.getX(), s.getZ()));
            }
        }
        test.assertTrue(found >= 4 && found <= 120, found + " towers in 289 squares round the middle");
        int cx = Math.floorDiv(lands.kilnX, Towers.CELL), cz = Math.floorDiv(lands.kilnZ, Towers.CELL);
        for (int i = cx - 2; i <= cx + 2; i++) for (int j = cz - 2; j <= cz + 2; j++) test.assertTrue(Towers.site(lands, i, j) == null, "a drying tower in the dry lands");
        test.succeed();
    }

    /**
     * A tower is put up round what somebody placed. Its fire burns, the slip round it is dust, and it has its guards.
     * When the fire is put out the tower is out for good, and whoever did it is told.
     */
    @GameTest(maxTicks = 400)
    public void aTowerDriesTheSlipUntilItsFireIsPutOut(GameTestHelper test) {
        ServerLevel below = Below.open(test.getLevel().getServer());
        Lands lands = new Lands(below.getSeed());
        BlockPos at = Towers.nearest(lands, 0, 0, 8);
        test.assertTrue(at != null, "no tower within 8 squares of the middle");
        load(below, at, 48, true);
        // How much slip there was.
        int wet = 0;
        for (int dx = -5; dx <= 5; dx++) for (int dz = -5; dz <= 5; dz++) if (!below.getFluidState(at.offset(dx, Lands.SLIP - 1 - at.getY(), dz)).isEmpty()) wet++;
        Tower t = Towers.found(below, at);
        BlockPos mine = at.offset(2, 4, 1), other = at.offset(6, 1, 0);
        for (BlockPos p : List.of(mine, other)) {
            below.setBlock(p, Blocks.GOLD_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
            Placed.add(below, p);
        }
        Towers.raise(below, t);
        test.assertTrue(t.built() && !t.out() && t.burns(below), "the tower is not built, or its fire does not burn: " + below.getBlockState(t.fire()));
        test.assertTrue(below.getBlockState(mine).is(Blocks.GOLD_BLOCK) && below.getBlockState(other).is(Blocks.GOLD_BLOCK), "a tower took the place of somebody's block");
        test.assertTrue(below.getBlockState(at).is(Blocks.HAY_BLOCK) && below.getBlockState(at.offset(2, 3, 1)).is(Clays.UMBER.bricks) && below.getBlockState(at.offset(-2, 5, 1)).is(Blocks.DYED_TERRACOTTA.red()), "no wall with a red band");
        test.assertTrue(below.getBlockState(at.offset(2, 1, 0)).isAir() && below.getBlockState(at.offset(0, 2, -2)).isAir() && below.getBlockState(at.offset(2, 3, 0)).is(Clays.UMBER.bricks), "no arch to the fire");
        for (int dy = 2; dy <= Tower.HIGH + 3; dy++) test.assertTrue(below.getBlockState(at.above(dy)).isAir(), "the chimney is blocked " + dy + " up");
        test.assertTrue(below.getBlockState(at.offset(3, Tower.HIGH - 1, 1)).is(Clays.UMBER.bricks), "no crown");
        int left = 0, dust = 0;
        for (int dx = -5; dx <= 5; dx++) for (int dz = -5; dz <= 5; dz++) {
            for (int dy = -Tower.DOWN; dy <= 0; dy++) if (!below.getFluidState(at.offset(dx, dy, dz)).isEmpty()) left++;
            if (below.getBlockState(at.offset(dx, 0, dz)).is(dev.clayfolk.under.UnderContent.BONEDRY)) dust++;
        }
        test.assertTrue(left == 0, left + " blocks of slip are left by the tower");
        test.assertTrue(wet == 0 || dust >= wet / 2, wet + " columns were wet and " + dust + " are dust");

        Towers.man(below, t);
        ServerPlayer p = Steps.survivor(test);
        p.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
        p.teleportTo(below, at.getX() + 0.5, at.getY() + 1, at.getZ() + 4.5, Set.of(), 0, 0, false);
        int[] stage = {0};
        test.onEachTick(() -> {
            List<Legionary> guards = Towers.guards(below, t);
            if (stage[0] == 0) {
                if (guards.size() < Towers.GUARDS) return;
                test.assertTrue(guards.size() == Towers.GUARDS && guards.stream().noneMatch(l -> l.standing() || l.captain()), "the tower has " + guards.size() + " guards");
                stage[0] = 1;
                test.runAfterDelay(45, () -> {
                    // Seen for two seconds, it still burns and nobody was added.
                    test.assertTrue(!t.out() && Towers.guards(below, t).size() == Towers.GUARDS, "a tower that burns is out, or has " + Towers.guards(below, t).size() + " guards");
                    below.setBlock(t.fire(), below.getBlockState(t.fire()).setValue(net.minecraft.world.level.block.CampfireBlock.LIT, false), Block.UPDATE_ALL);
                    stage[0] = 2;
                });
                return;
            }
            if (stage[0] == 2) {
                if (!t.out()) return;
                test.assertTrue(!Towers.march(below, t, below.getGameTime()), "a march set out with no town near");
                // Someone came close to this tower before any other. The Unshaped rose by it, once.
                List<Unshaped> risen = below.getEntitiesOfClass(Unshaped.class, new net.minecraft.world.phys.AABB(at).inflate(Unshaped.ROAMS + 20));
                test.assertTrue(risen.size() == 1 && !Towers.unshapedBeaten(below), risen.size() + " of the Unshaped by the first tower");
                test.assertTrue(risen.getFirst().getHomePosition().equals(at) && risen.getFirst().isPersistenceRequired() && !risen.getFirst().stiff(), "the Unshaped is not of this tower");
                risen.getFirst().discard();
                for (Legionary l : guards) l.discard();
                load(below, at, 48, false);
                Steps.leave(p);
                test.succeed();
            }
        });
    }

    /**
     * The Unshaped cannot be cut while it is wet. It swallows whoever it reaches and lets them go. By a fire it
     * stiffens, and then it is struck, sheds lumps at each quarter, and leaves the wet cone and the warden.
     */
    @GameTest(maxTicks = 700)
    public void theUnshapedIsCutOnlyWhenItIsStiff(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        // A floor with a rim, far from everything and from every other fire.
        BlockPos mid = new BlockPos(30000, 200, -30000);
        load(level, mid, 32, true);
        for (int dx = -10; dx <= 10; dx++) for (int dz = -10; dz <= 10; dz++) {
            boolean rim = Math.abs(dx) == 10 || Math.abs(dz) == 10;
            for (int dy = 0; dy <= (rim ? 4 : 0); dy++) level.setBlock(mid.offset(dx, dy, dz), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        Unshaped u = Unshaped.rise(level, net.minecraft.world.phys.Vec3.atBottomCenterOf(mid.above()), mid);
        test.assertTrue(u != null && !u.stiff() && u.getMaxHealth() == 160, "the Unshaped did not rise");
        ServerPlayer p = Steps.survivor(test);
        p.teleportTo(level, mid.getX() + 6.5, mid.getY() + 1, mid.getZ() + 0.5, Set.of(), 0, 0, false);
        test.assertTrue(!u.hurtServer(level, level.damageSources().playerAttack(p), 40) && u.getHealth() == u.getMaxHealth(), "wet, it was cut");
        // Whoever only looks on is left alone.
        p.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
        int[] stage = {-1};
        long[] lit = {level.getGameTime()};
        test.onEachTick(() -> {
            if (stage[0] == -1) {
                // Someone who has just come into the world cannot be hurt for three seconds.
                if (level.getGameTime() - lit[0] < 70) return;
                // It takes them in, and lets them go a few seconds later, worse off.
                test.assertTrue(!u.isVehicle() && u.getTarget() == null, "it went for someone who cannot be hurt");
                p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
                test.assertTrue(u.doHurtTarget(level, p) && p.getVehicle() == u, "it did not swallow whoever it reached");
                stage[0] = 0;
                return;
            }
            if (stage[0] == 0) {
                if (p.getVehicle() == u) return;
                test.assertTrue(p.getHealth() < p.getMaxHealth() && p.isAlive(), "swallowed, they came out unharmed");
                test.assertTrue(!u.doHurtTarget(level, p) || p.getVehicle() != u, "it swallowed again at once");
                p.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
                u.setTarget(null);
                // A fire three blocks from it.
                level.setBlock(u.blockPosition().offset(3, 0, 0).atY(mid.getY() + 1), Blocks.CAMPFIRE.defaultBlockState(), Block.UPDATE_ALL);
                lit[0] = level.getGameTime();
                stage[0] = 1;
                return;
            }
            if (stage[0] == 1) {
                if (!u.stiff()) {
                    test.assertTrue(level.getGameTime() - lit[0] < 400, "by a fire for twenty seconds, it is not stiff, at " + u.blockPosition());
                    return;
                }
                test.assertTrue(level.getGameTime() - lit[0] >= Unshaped.STIFFENS - 10, "it was stiff " + (level.getGameTime() - lit[0]) + " ticks after the fire was lit");
                test.assertTrue(!u.isVehicle(), "stiff, it still holds someone");
                // Now it is struck. Past a quarter it sheds two lumps and is smaller.
                test.assertTrue(u.hurtServer(level, level.damageSources().playerAttack(p), 45) && u.shed() == 1, "struck for 45 while stiff, it shed " + u.shed());
                stage[0] = 2;
                test.runAfterDelay(25, () -> {
                    test.assertTrue(u.hurtServer(level, level.damageSources().playerAttack(p), 85) && u.shed() == Unshaped.SHEDS && u.isAlive(), "struck for 130 in all, it shed " + u.shed());
                    int lumps = level.getEntitiesOfClass(dev.clayfolk.under.beast.WildLump.class, new net.minecraft.world.phys.AABB(mid).inflate(16)).size();
                    test.assertTrue(lumps == Unshaped.SHEDS * Unshaped.LUMPS && u.getScale() < 0.7f, lumps + " lumps, and it is " + u.getScale() + " of its size");
                    stage[0] = 3;
                });
                return;
            }
            if (stage[0] == 3) {
                stage[0] = 4;
                test.runAfterDelay(25, () -> {
                    u.hurtServer(level, level.damageSources().playerAttack(p), 500);
                    test.assertTrue(!u.isAlive() && Towers.unshapedBeaten(level), "it took a blow of 500, or is not counted as beaten");
                    stage[0] = 5;
                });
                return;
            }
            if (stage[0] == 5) {
                List<net.minecraft.world.entity.item.ItemEntity> left = level.getEntitiesOfClass(ItemEntity.class, new net.minecraft.world.phys.AABB(mid).inflate(16));
                if (left.size() < 2) return;
                boolean cone = left.stream().anyMatch(i -> i.getItem().is(dev.clayfolk.under.Cones.WET));
                dev.clayfolk.folk.Rider warden = left.stream().map(i -> i.getItem().get(dev.clayfolk.folk.FolkContent.RIDER)).filter(java.util.Objects::nonNull).findFirst().orElse(null);
                test.assertTrue(cone && warden != null && warden.champion() && warden.name().equals("Warden") && warden.health() == warden.most(), "it left " + left.stream().map(i -> i.getItem().toString()).toList());
                for (var e : level.getEntitiesOfClass(net.minecraft.world.entity.Entity.class, new net.minecraft.world.phys.AABB(mid).inflate(16), e -> !(e instanceof ServerPlayer))) e.discard();
                load(level, mid, 32, false);
                Steps.leave(p);
                test.succeed();
            }
        });
    }

    /**
     * The monastery of the Mended stands in the Shardwastes, on the side of the middle of the map. It is put up round
     * what somebody placed, has its wall, its great urn with the bell and its people. They talk, and give grog for gold.
     */
    @GameTest(maxTicks = 300)
    public void theMendedKeepAMonastery(GameTestHelper test) {
        ServerLevel below = Below.open(test.getLevel().getServer());
        Lands lands = new Lands(below.getSeed());
        BlockPos at = Monastery.site(lands);
        test.assertTrue(at != null && at.equals(Monastery.site(new Lands(below.getSeed()))), "the Shardwastes have no monastery, or it moved");
        double kiln = Math.hypot(at.getX() - lands.kilnX, at.getZ() - lands.kilnZ), middle = Math.hypot(at.getX(), at.getZ());
        test.assertTrue(lands.land(at.getX(), at.getZ()) == Lands.Land.SHARDWASTES && kiln > 1400 && kiln < 2000 && middle < Lands.KILN_FAR - 800, "the monastery is " + (int) kiln + " from the Kiln and " + (int) middle + " from the middle");
        load(below, at, 48, true);
        Monastery m = Monastery.found(below, at);
        BlockPos mine = at.offset(-Monastery.REACH, 2, 0), other = at.offset(5, 1, 0);
        for (BlockPos q : List.of(mine, other)) {
            below.setBlock(q, Blocks.GOLD_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
            Placed.add(below, q);
        }
        m.raise(below);
        java.util.function.Predicate<BlockPos> shards = q -> below.getBlockState(q).is(LegionContent.MENDED_SHARDS) || below.getBlockState(q).is(Clays.GROG.bricks);
        test.assertTrue(m.built() && below.getBlockState(mine).is(Blocks.GOLD_BLOCK) && below.getBlockState(other).is(Blocks.GOLD_BLOCK), "the monastery took the place of somebody's block");
        test.assertTrue(below.getBlockState(at.offset(2, 0, 2)).is(Clays.GROG.tiles) && below.getBlockState(at.offset(0, 0, 9)).is(LegionContent.MENDED_SHARDS), "no floor of tiles with seams of gold");
        test.assertTrue(shards.test(at.offset(0, 2, -Monastery.REACH)) && shards.test(at.offset(Monastery.REACH, Monastery.WALL, 0)) && below.getBlockState(at.offset(Monastery.REACH, Monastery.WALL + 1, 0)).isAir(), "no wall round it");
        for (int dy = 1; dy <= 3; dy++) test.assertTrue(below.getBlockState(at.offset(1, dy, Monastery.REACH)).isAir(), "the gate is shut " + dy + " up");
        test.assertTrue(shards.test(at.offset(4, 3, 0)) && below.getBlockState(at.above()).is(Blocks.BELL) && below.getBlockState(at.offset(1, 2, 0)).isAir() && below.getBlockState(at.offset(0, 1, 3)).isAir() && below.getBlockState(at.above(Monastery.URN + 1)).isAir(),
                "no great urn with a bell in it and a way in");
        test.assertTrue(shards.test(at.offset(8, 1, -5)) && below.getBlockState(at.offset(6, 1, -5)).isAir() && below.getBlockState(at.offset(3, 3, 8)).is(Blocks.LANTERN), "no small urn, or no lamp");
        int gold = 0;
        for (BlockPos q : BlockPos.betweenClosed(at.offset(-Monastery.REACH, 0, -Monastery.REACH), at.offset(Monastery.REACH, Monastery.URN, Monastery.REACH))) if (below.getBlockState(q).is(LegionContent.MENDED_SHARDS)) gold++;
        test.assertTrue(gold > 150, "only " + gold + " blocks of mended shards in it");

        m.people(below);
        m.people(below);
        List<Mended> people = m.people(below, true);
        test.assertTrue(people.size() == Monastery.PEOPLE, people.size() + " of the Mended live there");
        Mended one = people.getFirst();
        ServerPlayer p = Steps.survivor(test);
        p.teleportTo(below, one.getX() + 1, one.getY(), one.getZ(), Set.of(), 0, 0, false);
        // Nobody can hurt them. They say their things in turn, and one of them is where Old Crazing lies, once somebody knows.
        test.assertTrue(!one.hurtServer(below, below.damageSources().playerAttack(p), 50) && one.getHealth() == one.getMaxHealth(), "one of the Mended was hurt");
        for (int i = 0; i < Mended.SAYINGS; i++) one.interact(p, InteractionHand.MAIN_HAND, one.position());
        BlockPos lair = dev.clayfolk.under.Lair.at(lands);
        test.assertTrue(lair != null && Math.hypot(lair.getX() - at.getX(), lair.getZ() - at.getZ()) > Monastery.APART, "the monastery stands by the lair of Old Crazing, at " + lair);
        String says = Monastery.whereCrazingLies(below, at).getString();
        int far = (int) Math.round(Math.hypot(lair.getX() - at.getX(), lair.getZ() - at.getZ()) / 10) * 10;
        test.assertTrue(says.contains(String.valueOf(far)), "they say: " + says + ", and it is " + far + " blocks");
        // Gold for grog.
        p.setItemInHand(InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.GOLD_INGOT, 2));
        one.interact(p, InteractionHand.MAIN_HAND, one.position());
        test.assertTrue(p.getMainHandItem().getCount() == 1, "they took " + (2 - p.getMainHandItem().getCount()) + " gold");
        test.runAfterDelay(5, () -> {
            int grog = below.getEntitiesOfClass(ItemEntity.class, new net.minecraft.world.phys.AABB(one.blockPosition()).inflate(4), i -> i.getItem().is(Clays.GROG.ball)).stream().mapToInt(i -> i.getItem().getCount()).sum()
                    + p.getInventory().countItem(Clays.GROG.ball);
            test.assertTrue(grog == Mended.FOR_GOLD, "for one gold they gave " + grog + " grog");
            for (Mended x : people) x.discard();
            load(below, at, 48, false);
            Steps.leave(p);
            test.succeed();
        });
    }

    /**
     * A fort is put up where the map says, round what somebody placed. It has its captain, its guards, its ranks who
     * stand until someone comes close, and its captives. Whoever turns to a captive frees them, opening the gate frees
     * the rest, and the fort is broken when its captain falls.
     */
    @GameTest(maxTicks = 600)
    public void aFortIsBuiltMannedAndBroken(GameTestHelper test) {
        ServerLevel below = Below.open(test.getLevel().getServer());
        Lands lands = new Lands(below.getSeed());
        BlockPos at = plainFort(lands);
        load(below, at, 64, true);
        Fort f = Forts.found(below, at, Forts.turns(lands, at));
        // Somebody's block, where the wall is to go, and another in the yard.
        BlockPos mine = f.world(Fort.REACH, 3, 5), other = f.world(3, 1, -9);
        for (BlockPos p : List.of(mine, other)) {
            below.setBlock(p, Blocks.GOLD_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
            Placed.add(below, p);
        }
        Forts.raise(below, f);
        test.assertTrue(f.built(), "the fort is not built");
        test.assertTrue(below.getBlockState(mine).is(Blocks.GOLD_BLOCK) && below.getBlockState(other).is(Blocks.GOLD_BLOCK), "a fort took the place of somebody's block");
        test.assertTrue(below.getBlockState(f.world(Fort.REACH, 3, 7)).is(Clays.UMBER.bricks) && below.getBlockState(f.world(-Fort.REACH, Fort.WALL, 0)).is(Clays.UMBER.bricks), "no wall of umber brick");
        test.assertTrue(below.getBlockState(f.world(0, 1, Fort.REACH)).isAir() && below.getBlockState(f.world(1, 4, Fort.REACH)).isAir() && below.getBlockState(f.world(0, 5, Fort.REACH)).is(Clays.UMBER.bricks), "no gate in the wall");
        test.assertTrue(below.getBlockState(f.world(0, 0, 0)).is(Blocks.MAGMA_BLOCK) && below.getBlockState(f.world(4, 3, 0)).is(Clays.UMBER.baked) && below.getBlockState(f.world(0, 1, 4)).isAir(), "no kiln with a mouth in the middle");
        test.assertTrue(below.getBlockState(f.world(0, 11, 0)).is(Blocks.CAMPFIRE) && below.getBlockState(f.world(2, Fort.KILN, 0)).is(Clays.UMBER.baked), "the kiln has no fire, or no top");
        BlockState gate = below.getBlockState(f.penGate()), bars = below.getBlockState(f.world(Fort.PEN_X1, 2, 0));
        test.assertTrue(gate.getBlock() instanceof FenceGateBlock && !gate.getValue(FenceGateBlock.OPEN), "the pen has no shut gate: " + gate);
        test.assertTrue(bars.is(Blocks.IRON_BARS) && (bars.getValue(IronBarsBlock.NORTH) || bars.getValue(IronBarsBlock.EAST)) && (bars.getValue(IronBarsBlock.SOUTH) || bars.getValue(IronBarsBlock.WEST)), "the bars of the pen do not join: " + bars);
        test.assertTrue(below.getBlockState(f.world(-8, 3, 8)).is(Blocks.LANTERN), "no lamp in the yard");
        // Before the gate the way is level and clear, whatever the land does there.
        for (int lz = Fort.REACH + 1; lz <= Fort.REACH + Fort.WAY; lz++) {
            test.assertTrue(below.getBlockState(f.world(0, 0, lz)).is(Clays.UMBER.tiles) && below.getBlockState(f.world(-2, 1, lz)).isAir() && below.getBlockState(f.world(2, 3, lz)).isAir(), "the way before the gate is blocked " + (lz - Fort.REACH) + " out");
        }
        // The yard is level and open to the sky.
        for (int lx = -10; lx <= 10; lx += 5) test.assertTrue(below.getBlockState(f.world(lx, 0, 10)).is(Clays.UMBER.tiles) && below.getBlockState(f.world(lx, 1, 10)).isAir() && below.getBlockState(f.world(lx, 12, 10)).isAir(), "the yard is not clear at " + lx);

        Forts.man(below, f);
        ServerPlayer p = Steps.survivor(test);
        int[] stage = {0};
        Captive[] first = {null};
        test.onEachTick(() -> {
            p.setHealth(p.getMaxHealth());
            List<Legionary> all = Forts.garrison(below, f);
            List<Captive> held = Forts.held(below, f);
            if (stage[0] == 0) {
                if (all.size() < 1 + Forts.GUARDS + Forts.RANKS || held.size() < Forts.HELD) return;
                test.assertTrue(all.size() == 1 + Forts.GUARDS + Forts.RANKS && all.stream().filter(Legionary::captain).count() == 1 && all.stream().filter(Legionary::standing).count() == Forts.RANKS,
                        "the garrison is " + all.size() + ", with " + all.stream().filter(Legionary::standing).count() + " standing");
                Legionary captain = all.stream().filter(Legionary::captain).findFirst().orElseThrow();
                test.assertTrue(captain.getMaxHealth() == 60 && captain.isPersistenceRequired(), "the captain is not what a captain is");
                // The rule of the baked holds for the Legion. Fire does no harm and makes them hot, and water on a hot one cracks it: a blow does three times the harm.
                Legionary guard = all.stream().filter(l -> !l.captain() && !l.standing()).findFirst().orElseThrow();
                test.assertTrue(!guard.hurtServer(below, below.damageSources().onFire(), 6) && guard.getHealth() == guard.getMaxHealth() && dev.clayfolk.under.Crazing.hot(guard), "fire hurt one of the Legion, or left them cold");
                test.assertTrue(dev.clayfolk.under.Crazing.douse(guard) && dev.clayfolk.under.Crazing.crazed(guard), "water on a hot one did not craze them");
                float was = guard.getHealth();
                guard.hurtServer(below, below.damageSources().generic(), 2);
                test.assertTrue(Math.abs(was - guard.getHealth() - 2 * dev.clayfolk.under.Crazing.HARM) < 0.01f, "a blow of 2 to a crazed one took " + (was - guard.getHealth()));
                guard.setHealth(guard.getMaxHealth());
                for (Captive c : held) test.assertTrue(below.getBlockState(c.blockPosition().above(3)).is(Blocks.IRON_BARS), "a captive at " + c.blockPosition() + " is not in the pen");
                // Manned again, nobody is added.
                Forts.man(below, f);
                stage[0] = 1;
                return;
            }
            if (stage[0] == 1) {
                test.assertTrue(all.size() == 1 + Forts.GUARDS + Forts.RANKS && held.size() == Forts.HELD, "manned twice, the fort has " + all.size() + " and holds " + held.size());
                List<Legionary> ranks = all.stream().filter(Legionary::standing).toList();
                test.assertTrue(ranks.stream().allMatch(l -> l.getDeltaMovement().horizontalDistance() < 0.01 && l.getTarget() == null), "those in the ranks do not stand still");
                // The player comes to the pen and turns to one of them. Everyone knows at once.
                first[0] = held.getFirst();
                BlockPos by = f.world(Fort.PEN_X0 - 2, 1, Fort.PEN_GATE_Z);
                p.teleportTo(below, by.getX() + 0.5, by.getY(), by.getZ() + 0.5, Set.of(), 0, 0, false);
                first[0].interact(p, InteractionHand.MAIN_HAND, first[0].position());
                test.assertTrue(f.freed() == 1 && (first[0].free() || first[0].isRemoved()), "turned to, a captive is not free");
                test.assertTrue(Forts.garrison(below, f).stream().noneMatch(Legionary::standing), "the ranks slept through it");
                // The gate of the pen is opened.
                below.setBlock(f.penGate(), below.getBlockState(f.penGate()).setValue(FenceGateBlock.OPEN, true), Block.UPDATE_ALL);
                stage[0] = 2;
                return;
            }
            if (stage[0] == 2) {
                if (f.freed() < Forts.HELD) return;
                test.assertTrue(held.isEmpty(), "the gate is open and " + held.size() + " are still held");
                Legionary captain = all.stream().filter(Legionary::captain).findFirst().orElseThrow();
                test.assertTrue(!f.broken(), "the fort is broken while its captain stands");
                BlockPos fell = captain.blockPosition();
                captain.hurtServer(below, below.damageSources().playerAttack(p), 500);
                test.assertTrue(f.broken() && !captain.isAlive(), "the captain fell and the fort stands");
                stage[0] = 3;
                // What a captain carried lies where he fell.
                test.runAfterDelay(5, () -> {
                    boolean loop = !below.getEntitiesOfClass(ItemEntity.class, new AABB(fell).inflate(4), i -> i.getItem().is(Clays.GROG.loop)).isEmpty();
                    test.assertTrue(loop, "the captain left no loop of grog");
                    // A broken fort is not manned again while someone is about.
                    int left = Forts.garrison(below, f).size();
                    test.assertTrue(left == Forts.GUARDS + Forts.RANKS, "with the captain gone " + left + " are left");
                    for (Legionary l : Forts.garrison(below, f)) l.discard();
                    for (Captive c : below.getEntitiesOfClass(Captive.class, new AABB(f.at).inflate(64))) c.discard();
                    load(below, at, 64, false);
                    Steps.leave(p);
                    test.succeed();
                });
            }
        });
    }
}

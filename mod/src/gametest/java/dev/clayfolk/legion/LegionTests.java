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
                for (Legionary l : guards) l.discard();
                load(below, at, 48, false);
                Steps.leave(p);
                test.succeed();
            }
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
        BlockPos at = Forts.nearest(lands, (int) (lands.kilnX * 0.87), (int) (lands.kilnZ * 0.87), 6);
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
                test.assertTrue(captain.getMaxHealth() == 60 && captain.fireImmune() && captain.isPersistenceRequired(), "the captain is not what a captain is");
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

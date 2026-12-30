package dev.clayfolk.great;

import dev.clayfolk.city.Placed;
import dev.clayfolk.folk.Rider;
import dev.clayfolk.legion.Legionary;
import dev.clayfolk.test.Steps;
import dev.clayfolk.under.Below;
import dev.clayfolk.under.Clays;
import dev.clayfolk.under.Cones;
import dev.clayfolk.under.Lands;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** The Great Kiln: where it stands, what it is built of, its door and the four cones, and who stands in its wall. */
public class GreatTests {
    static void load(ServerLevel level, BlockPos middle, int reach, boolean on) {
        for (int cx = middle.getX() - reach >> 4; cx <= middle.getX() + reach >> 4; cx++) {
            for (int cz = middle.getZ() - reach >> 4; cz <= middle.getZ() + reach >> 4; cz++) {
                level.setChunkForced(cx, cz, on);
                if (on) level.getChunk(cx, cz);
            }
        }
    }

    private static BlockState at(ServerLevel level, BlockPos middle, int x, int y, int z) {
        return level.getBlockState(middle.offset(x, y, z));
    }

    /**
     * There is one Great Kiln in a world, where the map has it. It is a round hall under a cone and a stack, of brick
     * that no hand breaks, with no way in but the door, and the door is shut. Under its floor is the First Pool,
     * baked hard, with first clay at the bottom. Twelve of the Legion stand in its wall and sleep.
     */
    @GameTest(maxTicks = 400)
    public void theGreatKilnStandsShut(GameTestHelper test) {
        ServerLevel below = Below.open(test.getLevel().getServer());
        Lands lands = new Lands(below.getSeed());
        BlockPos at = Great.site(lands);
        test.assertTrue(at.equals(Great.site(new Lands(below.getSeed()))) && at.getX() == lands.kilnX && at.getZ() == lands.kilnZ, "the Great Kiln moved");
        for (int[] d : new int[][] {{0, 0}, {Great.REACH, 0}, {-Great.REACH, 0}, {0, Great.REACH}, {0, -Great.REACH}}) {
            test.assertTrue(lands.land(at.getX() + d[0], at.getZ() + d[1]) == Lands.Land.GREAT_KILN && lands.height(at.getX() + d[0], at.getZ() + d[1]) <= at.getY(), "it does not stand on its own land, or stands in the ground");
        }
        load(below, at, 48, true);
        Great g = Great.found(below, at);
        BlockPos mine = at.offset(Great.OUT - 1, 3, 0), other = at.offset(2, 1, 0);
        for (BlockPos q : List.of(mine, other)) {
            below.setBlock(q, Blocks.GOLD_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
            Placed.add(below, q);
        }
        g.raise(below);
        test.assertTrue(g.built() && below.getBlockState(mine).is(Blocks.GOLD_BLOCK) && below.getBlockState(other).is(Blocks.GOLD_BLOCK), "the Great Kiln took the place of somebody's block");

        // The hall: a floor, air to the wall and up into the cone, and a wall of brick four thick.
        test.assertTrue(at(below, at, 3, 0, 3).is(GreatContent.FLOOR) && at(below, at, 0, 1, 0).isAir() && at(below, at, -Great.HALL, Great.HIGH, 0).isAir() && at(below, at, 0, Great.NECK, 0).isAir(), "the hall is not hollow");
        for (int far = Great.HALL + 1; far <= Great.OUT; far++) test.assertTrue(at(below, at, -far, 6, 0).is(GreatContent.BRICK) && at(below, at, 0, 6, -far).is(GreatContent.BRICK), "the wall has a gap " + far + " out");
        test.assertTrue(!at(below, at, -Great.OUT - 1, 6, 0).is(GreatContent.BRICK), "the wall is thicker than it should be");
        // Nothing of it can be broken by hand, and nothing of what shuts it in is anything else.
        int open = 0;
        for (BlockPos q : BlockPos.betweenClosed(at.offset(-Great.OUT, 0, -Great.OUT), at.offset(Great.OUT, Great.TOP, Great.OUT))) {
            BlockPos d = q.subtract(at);
            BlockState want = Great.block(d.getX(), d.getY(), d.getZ()), now = below.getBlockState(q);
            if (want == null || want.is(Blocks.STRUCTURE_VOID) || want.isAir() || Placed.is(below, q)) continue;
            if (now != want || now.getDestroySpeed(below, q) >= 0) open++;
        }
        test.assertTrue(open == 0, open + " blocks of the Great Kiln can be broken, or are not there");
        // From every side and from above, whoever goes straight for the middle meets brick before they are in.
        for (int[] d : new int[][] {{1, 0, 0}, {-1, 0, 0}, {0, 0, -1}, {1, 0, 1}, {-1, 0, -1}, {0, -1, 0}}) {
            for (int high : new int[] {1, 3, 8, 14}) {
                boolean shut = false;
                for (int k = 60; k > 0 && !shut; k--) {
                    BlockPos q = d[1] != 0 ? at.offset(high, k, high) : at.offset(d[0] * k, high, d[2] * k);
                    shut = below.getBlockState(q).getDestroySpeed(below, q) < 0;
                    if (!shut && q.closerThan(at.above(high), 12)) break;
                }
                test.assertTrue(shut, "there is a way in from " + d[0] + ", " + d[1] + ", " + d[2] + " at " + high);
            }
        }
        // The door, shut, in the front, with a way through the wall behind it and a seat for each cone beside it.
        for (int lx = -Great.DOOR_SIDE; lx <= Great.DOOR_SIDE; lx++) for (int dy = 1; dy <= Great.DOOR_HIGH; dy++) {
            test.assertTrue(at(below, at, lx, dy, Great.OUT).is(GreatContent.DOOR) && at(below, at, lx, dy, Great.OUT - 1).isAir() && at(below, at, lx, dy, Great.HALL + 1).isAir(), "no door at " + lx + ", " + dy);
        }
        test.assertTrue(at(below, at, 0, Great.DOOR_HIGH + 1, Great.OUT).is(GreatContent.BRICK) && at(below, at, Great.DOOR_SIDE + 1, 1, Great.OUT - 1).is(GreatContent.BRICK), "the door is wider or higher than it should be");
        for (int[] s : Great.SEAT_AT) test.assertTrue(at(below, at, s[0], s[1], s[2]).is(GreatContent.SEAT) && at(below, at, s[0], s[1], s[2]).getValue(ConeSeatBlock.CONE) == 0 && at(below, at, s[0], s[1], s[2] + 1).isAir(), "no empty seat at " + s[0] + ", " + s[1]);
        test.assertTrue(at(below, at, 0, 0, Great.OUT + 1).is(GreatContent.BRICK) && at(below, at, 0, 1, Great.OUT + 1).isAir() && at(below, at, -2, 0, Great.REACH).is(GreatContent.BRICK) && at(below, at, 2, Great.DOOR_HIGH, Great.REACH).isAir(), "no sill before the door");
        // Light: embers in the floor and in the wall, and fire in the top of the stack.
        int lit = 0;
        for (BlockPos q : BlockPos.betweenClosed(at.offset(-Great.OUT, 0, -Great.OUT), at.offset(Great.OUT, Great.TOP, Great.OUT))) if (below.getBlockState(q).is(GreatContent.EMBERS) && below.getBlockState(q).getValue(GreatContent.Embers.LIT)) lit++;
        test.assertTrue(lit > 100 && at(below, at, 0, Great.TOP, 0).is(GreatContent.EMBERS) && at(below, at, 0, Great.NECK + 1, 0).is(GreatContent.BRICK) && at(below, at, Great.POOL + 1, 0, 0).is(GreatContent.EMBERS), lit + " embers burn");
        // The First Pool: baked hard under the floor, narrower with each block down, first clay at the bottom, brick under that.
        int pool = 0, first = 0;
        for (BlockPos q : BlockPos.betweenClosed(at.offset(-8, -Great.POOL_DEEP - 1, -8), at.offset(8, 0, 8))) {
            BlockPos d = q.subtract(at);
            if (!Great.pool(d.getX(), d.getY(), d.getZ())) continue;
            pool++;
            if (below.getBlockState(q).is(Clays.FIRST.raw)) {
                first++;
                test.assertTrue(d.getY() == -Great.POOL_DEEP && below.getBlockState(q.below()).is(GreatContent.BRICK), "first clay lies where it should not, at " + d);
            } else test.assertTrue(below.getBlockState(q).is(GreatContent.FLOOR), "the pool is not baked hard at " + d);
        }
        test.assertTrue(first == 21 && pool > 400 && at(below, at, Great.POOL + 1, -1, 0).is(GreatContent.BRICK) && at(below, at, 0, -Great.POOL_DEEP - 1, 0).is(GreatContent.BRICK), first + " blocks of first clay in a pool of " + pool);
        // Vents: eight, in a ring, none before the door.
        test.assertTrue(Great.VENT_AT.length == Great.VENTS && java.util.Arrays.stream(Great.VENT_AT).allMatch(v -> Math.abs(Math.hypot(v[0], v[1]) - Great.VENT_RING) < 1 && v[0] != 0 && at(below, at, v[0], 0, v[1]) == Great.vent()), "the vents are not in their ring");

        g.people(below);
        g.people(below);
        // The King is put in the middle of his hall once, with all of the hall but the hollows in its wall as his home.
        GreatSave save = Great.save(below);
        dev.clayfolk.under.boss.KilnKing king = Hall.throne(below, save, g);
        test.assertTrue(king != null && save.throned && Hall.throne(below, save, g) == null && king.blockPosition().equals(at.above()) && king.getHomePosition().equals(at.above()) && king.getHomeRadius() == Great.HALL - 1 && king.isPersistenceRequired(), "the King is not in his hall");
        king.setNoAi(true);
        test.assertTrue(java.util.Arrays.stream(Great.VENT_AT).allMatch(v -> at(below, at, v[0], 0, v[1]).is(dev.clayfolk.under.boss.Bosses.VENT) && !dev.clayfolk.under.boss.VentBlock.lit(at(below, at, v[0], 0, v[1])) && Math.hypot(v[0], v[1]) < king.getHomeRadius()), "the vents of the hall are not vents, are lit before he lit them, or lie outside his home");
        test.assertTrue(dev.clayfolk.under.boss.KilnKing.calls() != null && dev.clayfolk.under.boss.KilnKing.broken() != null, "nobody told the King whom to call or what follows when he breaks");
        test.runAfterDelay(5, () -> theLegionStandsInTheWall(test, below, g));
    }

    private static void theLegionStandsInTheWall(GameTestHelper test, ServerLevel below, Great g) {
        BlockPos at = g.at;
        List<Legionary> legion = g.legion(below);
        // By now the light has got about: it is dim in the middle of the hall, and not dark.
        test.assertTrue(below.getMaxLocalRawBrightness(at.above()) >= 6 && below.getMaxLocalRawBrightness(at.offset(0, 1, Great.HALL - 3)) >= 6, "the hall is dark: " + below.getMaxLocalRawBrightness(at.above()) + " in the middle, " + below.getMaxLocalRawBrightness(at.offset(0, 1, Great.HALL - 3)) + " inside the door");
        test.assertTrue(legion.size() == Great.ALCOVES && legion.stream().allMatch(l -> l.standing() && l.deep()), legion.size() + " stand in the wall");
        for (Legionary l : legion) {
            BlockPos feet = l.blockPosition();
            double far = Math.hypot(l.getX() - at.getX() - 0.5, l.getZ() - at.getZ() - 0.5);
            test.assertTrue(far > Great.HALL + 0.5 && below.getBlockState(feet).isAir() && below.getBlockState(feet.above()).isAir() && below.getBlockState(feet.below()).is(GreatContent.BRICK), "one stands in the brick, or in the hall, at " + feet.subtract(at));
        }
        // Somebody walks right up to one. Nobody wakes. The King's call wakes that one and no other. A blow wakes one too.
        ServerPlayer p = Steps.survivor(test);
        Legionary one = legion.get(0), two = legion.get(1);
        p.teleportTo(below, one.getX(), one.getY(), one.getZ(), Set.of(), 0, 0, false);
        test.runAfterDelay(25, () -> {
            test.assertTrue(g.legion(below).stream().allMatch(Legionary::standing), "somebody coming near woke the Legion in the wall");
            // The King calls to a place in the hall: the one who sleeps nearest to it wakes.
            BlockPos to = BlockPos.containing(one.position().add(net.minecraft.world.phys.Vec3.atBottomCenterOf(at.above()).subtract(one.position()).normalize().scale(3)));
            test.assertTrue(dev.clayfolk.under.boss.KilnKing.calls().apply(below, to) == one, "the King's call woke somebody else than the nearest");
            test.assertTrue(!one.standing() && !one.deep() && g.legion(below).stream().filter(Legionary::standing).count() == Great.ALCOVES - 1, "the call woke more than one, or none");
            two.hurtServer(below, below.damageSources().playerAttack(p), 1);
            test.assertTrue(!two.standing() && g.legion(below).stream().filter(Legionary::standing).count() == Great.ALCOVES - 2, "a blow did not wake the one it struck, or woke more");
            // When all in the wall are awake, his call brings one more of the Legion, at the place he called to.
            for (Legionary l : g.legion(below)) l.rouse();
            int before = g.legion(below).size();
            net.minecraft.world.entity.Mob more = dev.clayfolk.under.boss.KilnKing.calls().apply(below, at.offset(5, 1, 5));
            test.assertTrue(more instanceof Legionary extra && !extra.standing() && more.blockPosition().equals(at.offset(5, 1, 5)) && g.legion(below).size() == before + 1, "with nobody left asleep his call brings nobody");
            theConesOpenTheDoor(test, below, g, p);
        });
    }

    private static void theConesOpenTheDoor(GameTestHelper test, ServerLevel below, Great g, ServerPlayer p) {
        BlockPos at = g.at;
        GreatSave save = Great.save(below);
        test.assertTrue(!Great.open(below) && Great.cones(below) == 0, "the door is not shut to begin with");
        // Something that is no cone does nothing. Three cones do not open it. The same cone goes in once.
        test.assertTrue(ConeSeatBlock.cone(new ItemStack(Clays.FIRST.ball)) == 0 && ConeSeatBlock.cone(new ItemStack(Cones.WET)) == 1 && ConeSeatBlock.cone(new ItemStack(Cones.WHITE)) == 4, "a cone is not known for what it is");
        for (int k = 0; k < 3; k++) {
            int[] s = Great.SEAT_AT[k];
            test.assertTrue(Great.seat(below, at.offset(s[0], s[1], s[2]), k + 1, p) && at(below, at, s[0], s[1], s[2]).getValue(ConeSeatBlock.CONE) == k + 1, "cone " + (k + 1) + " does not go in");
        }
        int[] last = Great.SEAT_AT[3];
        test.assertTrue(!Great.seat(below, at.offset(last[0], last[1], last[2]), 2, p) && at(below, at, last[0], last[1], last[2]).getValue(ConeSeatBlock.CONE) == 0, "the same cone went in twice");
        test.assertTrue(Great.cones(below) == 3 && !Great.open(below) && at(below, at, 0, 2, Great.OUT).is(GreatContent.DOOR), "three cones opened the door");
        test.assertTrue(Great.seat(below, at.offset(last[0], last[1], last[2]), 4, p) && Great.open(below) && Great.cones(below) == 4, "the fourth cone did not open it");
        for (int lx = -Great.DOOR_SIDE; lx <= Great.DOOR_SIDE; lx++) for (int dy = 1; dy <= Great.DOOR_HIGH; dy++) test.assertTrue(at(below, at, lx, dy, Great.OUT).isAir(), "the door still stands at " + lx + ", " + dy);
        test.assertTrue(at(below, at, 0, Great.DOOR_HIGH + 1, Great.OUT).is(GreatContent.BRICK), "more than the door went");

        // Kept with the world.
        GreatSave back = GreatSave.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, GreatSave.CODEC.encodeStart(com.mojang.serialization.JsonOps.INSTANCE, save).getOrThrow()).getOrThrow();
        test.assertTrue(back.open && back.cones == 15 && back.kiln != null && back.kiln.at.equals(at) && back.kiln.built() && back.kiln.peopled && back.king == GreatSave.STANDS && !back.pool, "the Great Kiln is not kept with the world");

        // Put back as it was, for the tests that come after.
        for (Legionary l : g.legion(below)) l.discard();
        if (Hall.king(below, g) != null) Hall.king(below, g).discard();
        save.throned = false;
        save.kiln = null;
        save.cones = 0;
        save.open = false;
        Steps.leave(p);
        load(below, at, 48, false);
        test.succeed();
    }

    /**
     * The King is broken. Run apart from every other test, because while it runs the fire is out in the whole world.
     * The Legion stands and cannot be woken, the fire of a drying tower goes out by itself, and the Great Kiln goes
     * dark. The floor over the First Pool is cracked. Hands come and break it up from the top down, then fill it
     * with slip, and leave the first clay at the bottom and whatever a player put there. Then the pool is open and
     * somebody rises from it.
     */
    @GameTest(environment = "clayfolk-test:after_the_king", maxTicks = 600)
    public void afterTheKing(GameTestHelper test) {
        ServerLevel below = Below.open(test.getLevel().getServer());
        Lands lands = new Lands(below.getSeed());
        BlockPos at = Great.site(lands);
        load(below, at, 48, true);
        GreatSave save = Great.save(below);
        Great g = Great.found(below, at);
        g.raise(below);
        g.people(below);
        dev.clayfolk.under.boss.KilnKing king = Hall.throne(below, save, g);
        test.assertTrue(king != null, "no King to break");
        king.setNoAi(true);
        ServerPlayer p = Steps.survivor(test);
        p.teleportTo(below, at.getX() + 0.5, at.getY() + 1, at.getZ() + Great.HALL - 3.5, Set.of(), 180, 0, false);
        // One of the Legion who is awake and has seen the player, and a tower whose fire burns, close enough to be watched.
        Legionary awake = Legionary.make(below, net.minecraft.world.phys.Vec3.atBottomCenterOf(at.offset(6, 1, Great.HALL - 6)), 0, 0, at.offset(6, 1, Great.HALL - 6), false, false);
        BlockPos towerAt = new BlockPos(at.getX() + 70, lands.height(at.getX() + 70, at.getZ()) + 1, at.getZ());
        load(below, towerAt, 24, true);
        dev.clayfolk.legion.Tower tower = dev.clayfolk.legion.Towers.found(below, towerAt);
        dev.clayfolk.legion.Towers.raise(below, tower);
        test.assertTrue(!Great.ended(below) && dev.clayfolk.court.Acts.count(below.getServer()) < 5 && tower.burns(below) && !tower.out(), "the King is broken before anyone broke him");
        test.assertTrue(Pool.CELLS.size() == 498 && Pool.CELLS.get(0).equals(BlockPos.ZERO) && Pool.CELLS.get(Pool.CELLS.size() - 1).getY() == -Great.POOL_DEEP, "the pool has " + Pool.CELLS.size() + " places");
        Runnable back = () -> {
            for (Legionary l : g.legion(below)) l.discard();
            awake.discard();
            king.discard();
            save.throned = false;
            for (Hand h : below.getEntitiesOfClass(Hand.class, new net.minecraft.world.phys.AABB(at).inflate(80))) h.discard();
            save.kiln = null;
            save.king = GreatSave.STANDS;
            save.by = null;
            save.ended = 0;
            save.dark = save.pool = false;
            save.work = 0;
            save.friends.clear();
            save.risen.clear();
            Steps.leave(p);
            load(below, at, 48, false);
            load(below, towerAt, 24, false);
        };
        test.runAfterDelay(30, () -> {
            try {
                test.assertTrue(!awake.standing(), "one of the Legion who is awake stands still before the King is broken");
                test.assertTrue(!dev.clayfolk.under.beast.Baked.fireOut(below), "the fire of the baked animals is out while the King stands");
                // What the King himself calls when he breaks.
                dev.clayfolk.under.boss.KilnKing.broken().accept(king, p);
                test.assertTrue(Great.ended(below) && !Ending.broke(below, p) && Hall.throne(below, save, g) == null, "the King's breaking was not heard, or he can be broken twice, or another comes");
                // The fire of the baked animals goes out with his, in every level.
                test.assertTrue(dev.clayfolk.under.beast.Baked.fireOut(below) && dev.clayfolk.under.beast.Baked.fireOut(test.getLevel()), "the baked animals burn on after the King");
                test.assertTrue(Great.ended(below) && Great.ended(test.getLevel()) && dev.clayfolk.court.Acts.count(below.getServer()) == 5 && save.by.equals(p.getUUID()), "nobody knows that the King is broken");
            } catch (Throwable t) {
                back.run();
                throw t;
            }
        });
        test.runAfterDelay(90, () -> {
            try {
                // The Legion: the one who was awake stands, and neither a call nor a blow wakes anyone.
                List<Legionary> legion = g.legion(below);
                Legionary deep = legion.stream().filter(Legionary::deep).findFirst().orElseThrow();
                deep.rouse();
                awake.wake();
                awake.hurtServer(below, below.damageSources().playerAttack(p), 1);
                test.assertTrue(awake.isAlive() && awake.standing() && awake.getTarget() == null && deep.standing() && legion.stream().allMatch(Legionary::standing), "the fire is not out in the Legion");
                test.assertTrue(tower.out() && !tower.burns(below), "the fire of a drying tower still burns");
                // The Great Kiln: dark, whole, and cracked over the pool.
                int lit = 0, embers = 0;
                for (BlockPos q : BlockPos.betweenClosed(at.offset(-Great.OUT, 0, -Great.OUT), at.offset(Great.OUT, Great.TOP, Great.OUT))) {
                    if (!below.getBlockState(q).is(GreatContent.EMBERS)) continue;
                    embers++;
                    if (below.getBlockState(q).getValue(GreatContent.Embers.LIT)) lit++;
                }
                test.assertTrue(save.dark && lit == 0 && embers > 100, lit + " of " + embers + " embers still burn");
                test.assertTrue(!king.isAlive() || king.isDeadOrDying(), "the King is broken and still stands in his hall");
                // What shut the stack is gone, and no more of it: the sky looks in on the middle of the floor.
                test.assertTrue(at(below, at, 0, Great.NECK + 1, 0).isAir() && at(below, at, 0, Great.TOP, 0).isAir() && below.canSeeSky(at.above()) && !below.canSeeSky(at.offset(Great.POOL + 2, 1, 0)) && at(below, at, 4, Great.TOP, 0).is(GreatContent.EMBERS), "the stack is not open to the sky, or more than the stack is");
                test.assertTrue(at(below, at, Great.HALL + 2, 3, 0).is(GreatContent.BRICK) && at(below, at, Great.POOL + 2, 0, 0).is(GreatContent.FLOOR) && at(below, at, Great.POOL + 1, -1, 0).is(GreatContent.BRICK), "more than the pool cracked");
                // Two came, and one more for every town that other tests left trusting a player. They have begun on the middle of the floor.
                Pool.count(below.getServer());
                int known = save.friends.size();
                test.assertTrue(Pool.hands(below) == Math.min(Pool.MOST_HANDS, Pool.FIRST_HANDS + known) && Pool.hands(below, g).size() >= Pool.FIRST_HANDS && Pool.hands(below, g).size() <= Pool.hands(below), Pool.hands(below, g).size() + " hands came for " + Pool.hands(below) + " with " + save.friends);
                test.assertTrue(at(below, at, 0, 0, 0).isAir() && at(below, at, Great.POOL, 0, 0).is(GreatContent.CRACKED) && at(below, at, 0, -1, 0).is(GreatContent.CRACKED), "the hands have not begun, or not at the top and in the middle");
                // Asking round changes nothing while nobody is known to trust the player, and forgets no town that is out of sight.
                Pool.count(below.getServer());
                test.assertTrue(save.friends.size() == known, "asking round twice gave another answer: " + save.friends);
                save.friends.addAll(List.of("b900001", "b900002", "a900007"));
                Pool.count(below.getServer());
                test.assertTrue(Pool.hands(below) == Math.min(Pool.MOST_HANDS, 5 + known), "towns that trust a player send nobody, or are forgotten when out of sight");
                for (int k = 0; k < 40; k++) save.friends.add("a" + (100 + k));
                test.assertTrue(Pool.hands(below) == Pool.MOST_HANDS, "more hands than there is room for");
                // What a player put into the pool, and where a player dug, is left as it is.
                below.setBlock(at.offset(1, -2, 0), Blocks.GOLD_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
                below.setBlock(at.offset(0, -Great.POOL_DEEP, 0), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                // The whole lid, and no more.
                int lid = (int) Pool.CELLS.stream().filter(c -> c.getY() == 0).count();
                int open = (int) Pool.CELLS.stream().filter(c -> c.getY() == 0 && below.getBlockState(at.offset(c)).isAir()).count();
                Pool.work(below, save, g, (lid - open) * Pool.BLOCK - save.work);
                test.assertTrue(Pool.CELLS.stream().allMatch(c -> c.getY() == 0 ? below.getBlockState(at.offset(c)).isAir() : c.getY() == -Great.POOL_DEEP || !below.getBlockState(at.offset(c)).isAir()) && !save.pool, "the floor is not broken up from the top down");
                // All of the breaking, and no more: it is dry, and the first clay lies open.
                Pool.work(below, save, g, (int) Pool.CELLS.stream().filter(c -> below.getBlockState(at.offset(c)).is(GreatContent.CRACKED)).count() * Pool.BLOCK);
                test.assertTrue(!save.pool && at(below, at, 0, -1, 0).isAir() && at(below, at, 3, -4, 0).isAir() && at(below, at, 1, -Great.POOL_DEEP, 0).is(Clays.FIRST.raw) && Pool.CELLS.stream().noneMatch(c -> below.getBlockState(at.offset(c)).is(Blocks.WATER)), "slip was carried in before the floor was broken up");
                // One block of slip goes to the bottom.
                Pool.work(below, save, g, Pool.BLOCK);
                test.assertTrue(at(below, at, 0, -Great.POOL_DEEP, 0).is(Blocks.WATER) && at(below, at, 0, -1, 0).isAir(), "slip does not fill the pool from the bottom");
                Pool.work(below, save, g, 400 * Pool.BLOCK);
                int water = 0, first = 0;
                for (BlockPos c : Pool.CELLS) {
                    BlockState now = below.getBlockState(at.offset(c));
                    if (now.is(Blocks.WATER)) water++;
                    if (now.is(Clays.FIRST.raw)) first++;
                    test.assertTrue(c.getY() == 0 ? now.isAir() : now.is(Blocks.WATER) || now.is(Clays.FIRST.raw) || now.is(Blocks.GOLD_BLOCK), "the pool is not full at " + c + ": " + now);
                }
                test.assertTrue(save.pool && Great.poolOpen(below) && first == 20 && water == Pool.CELLS.size() - lid - 20 - 1 && at(below, at, 1, -2, 0).is(Blocks.GOLD_BLOCK), "the pool is not open: " + water + " of slip over " + first + " of first clay");
                test.assertTrue(Pool.done(below, g) == Pool.CELLS.size() - 1 && at(below, at, Great.POOL + 1, -1, 0).is(GreatContent.BRICK) && at(below, at, 0, -Great.POOL_DEEP - 1, 0).is(GreatContent.BRICK), "the pool leaks");
                // Those who did it go, and somebody new rises.
                test.assertTrue(Pool.hands(below, g).isEmpty(), "the hands stay when the work is done");
                Hand risen = Pool.risen(below, g);
                test.assertTrue(risen != null && !risen.works() && !risen.shouldBeSaved() && !risen.hurtServer(below, below.damageSources().playerAttack(p), 5), "nobody rises from the open pool");
                // Somebody of first clay rises for the player who is there, once, and gives them a note of eight lines.
                test.assertTrue(save.risen.isEmpty() && Pool.STORY == 8, "somebody rose before anyone came");
                dev.clayfolk.folk.SoldierMob eld = Pool.first(below, save, g, p);
                test.assertTrue(eld != null && eld.clay() == dev.clayfolk.folk.Rider.FIRST && eld.rider().health() == 20 && eld.getMainHandItem().is(net.minecraft.world.item.Items.IRON_SWORD) && eld.position().distanceTo(net.minecraft.world.phys.Vec3.atBottomCenterOf(at.above())) < Great.POOL + 3, "nobody of first clay rose for the player");
                test.assertTrue(Pool.first(below, save, g, p) == null && save.risen.equals(List.of(p.getUUID())), "somebody of first clay rose twice for the same player");
                ItemStack note = p.getInventory().getItem(0);
                test.assertTrue(note.is(dev.clayfolk.folk.FolkContent.NOTE) && note.get(dev.clayfolk.folk.FolkContent.NOTE_DATA).lines().size() == 8 && note.get(dev.clayfolk.folk.FolkContent.NOTE_DATA).writer().equals(eld.rider().name()), "they wrote nothing down: " + note);
                eld.discard();
                GreatSave kept = GreatSave.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, GreatSave.CODEC.encodeStart(com.mojang.serialization.JsonOps.INSTANCE, save).getOrThrow()).getOrThrow();
                test.assertTrue(kept.king == GreatSave.BROKEN && kept.pool && kept.dark && kept.by.equals(p.getUUID()) && kept.friends.equals(save.friends) && kept.ended == save.ended, "what became of the King is not kept with the world");
            } finally {
                back.run();
            }
            test.succeed();
        });
    }

    /**
     * Someone of first clay: has more to them than anyone, is never baked, and takes up sword, bow, shield and pike
     * in turn when asked. What they hold is kept when they are picked up and put down, and an old save has a sword.
     */
    @GameTest
    public void someoneOfFirstClayTakesUpWhatIsAskedFor(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        Rider who = new Rider("Eld", -1, -1, 0, false, null, Rider.FIRST, false).whole();
        test.assertTrue(who.health() == 20 && who.most() == 20 && who.arms() == Rider.SWORD && !who.fires() && !who.takesGlaze(), "first clay is not what it should be: " + who);
        test.assertTrue(who.withArms(Rider.PIKE).withHealth(7).arms() == Rider.PIKE && who.withArms(Rider.BOW).whole().arms() == Rider.BOW && who.withArms(4).arms() == Rider.SWORD, "what they took up is lost");
        Rider kept = Rider.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, Rider.CODEC.encodeStart(com.mojang.serialization.JsonOps.INSTANCE, who.withArms(Rider.SHIELD)).getOrThrow()).getOrThrow();
        net.minecraft.network.FriendlyByteBuf wire = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        Rider.STREAM_CODEC.encode(wire, who.withArms(Rider.PIKE));
        test.assertTrue(kept.equals(who.withArms(Rider.SHIELD)) && Rider.STREAM_CODEC.decode(wire).equals(who.withArms(Rider.PIKE)), "someone of first clay changed in store or on the way");
        com.google.gson.JsonObject old = new com.google.gson.JsonObject();
        old.addProperty("name", "Pip");
        old.addProperty("faction", 2);
        old.addProperty("city", -1);
        old.addProperty("health", 9);
        test.assertTrue(Rider.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, old).getOrThrow().equals(new Rider("Pip", 2, -1, 9)), "someone from an older world is not who they were");

        net.minecraft.world.phys.Vec3 at = net.minecraft.world.phys.Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(2, 1, 2)));
        dev.clayfolk.folk.SoldierMob m = dev.clayfolk.folk.SoldierMob.companion(level, at, who.withArms(Rider.BOW), null);
        java.util.function.DoubleSupplier blow = () -> m.getAttributeBaseValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE);
        test.assertTrue(m.clay() == Rider.FIRST && !m.baked() && m.getMaxHealth() == 20 && m.arms() == Rider.BOW && m.getMainHandItem().is(net.minecraft.world.item.Items.BOW) && m.rider().equals(who.withArms(Rider.BOW)), "put down with a bow, they are " + m.rider());
        test.assertTrue(m.rearm(null) && m.arms() == Rider.SHIELD && m.getOffhandItem().is(net.minecraft.world.item.Items.SHIELD) && blow.getAsDouble() == 3, "no shield");
        test.assertTrue(m.rearm(null) && m.arms() == Rider.PIKE && m.getMainHandItem().is(net.minecraft.world.item.Items.IRON_SPEAR) && m.getOffhandItem().isEmpty() && blow.getAsDouble() == 4, "no pike");
        test.assertTrue(m.rearm(null) && m.arms() == Rider.SWORD && m.getMainHandItem().is(net.minecraft.world.item.Items.IRON_SWORD) && blow.getAsDouble() == 5 && m.rider().arms() == Rider.SWORD, "no sword");
        test.assertTrue(m.rearm(null) && m.arms() == Rider.BOW && m.rider().arms() == Rider.BOW && m.clay() == Rider.FIRST && m.getMaxHealth() == 20, "round again, they are not where they began");
        // Nobody else does that.
        dev.clayfolk.folk.SoldierMob plain = dev.clayfolk.folk.SoldierMob.companion(level, at, new Rider("Pip", -1, -1, 10), null);
        test.assertTrue(!plain.rearm(null) && plain.arms() == Rider.SWORD && plain.rider().equals(new Rider("Pip", -1, -1, 10)), "someone of plain clay took up something else");
        m.discard();
        plain.discard();
        test.succeed();
    }
}

package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.mini.MiniContent;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** The great buildings of great cities. */
public final class WonderTests {
    private static final long MOST = 10_240;

    private static CoreView.City city(Marvel kind, long clay, boolean finished) {
        return city(List.of(new CoreView.Wonder(kind, clay, MOST, finished)));
    }

    private static CoreView.City city(List<CoreView.Wonder> wonders) {
        CoreView.City c = WallTests.city(0, 0);
        return new CoreView.City(c.id(), c.faction(), c.x(), c.z(), 4, 3, true, c.people(), c.stock(), c.buildings(), c.damage(), c.shown(), c.hungry(), c.known(), true, null, false,
                List.of(), List.of(), List.of(), c.wall(), c.status(), Map.of(), CoreView.Gems.NONE, wonders, null);
    }

    private static int standing(ServerLevel level, Site.Building b) {
        int up = 0;
        for (int i = 0; i < b.done; i++) if (!Repair.missing(level, Repair.cell(b, i))) up++;
        return up;
    }

    @GameTest
    public void everyPlanStandsOnTheGround(GameTestHelper test) {
        List<String> bad = new java.util.ArrayList<>();
        for (Marvel m : Marvel.values()) {
            Blueprint plan = Blueprint.get(m.plan());
            Map<Long, Boolean> had = new HashMap<>();
            for (Blueprint.Part p : plan.parts()) {
                test.assertTrue(p.x() >= 0 && p.x() < plan.width() && p.z() >= 0 && p.z() < plan.depth(), m + " sticks out");
                test.assertTrue(had.put(BlockPos.asLong(p.x(), p.y(), p.z()), true) == null, m + " has two pieces in one place");
                Clayfolk.LOG.trace("{}", Faction.of(0).material(p.kind()));
            }
            // Every piece hangs together with the ground.
            java.util.ArrayDeque<BlockPos> todo = new java.util.ArrayDeque<>();
            for (Blueprint.Part p : plan.parts()) if (p.y() == 0 && had.remove(BlockPos.asLong(p.x(), 0, p.z())) != null) todo.add(new BlockPos(p.x(), 0, p.z()));
            while (!todo.isEmpty()) {
                BlockPos at = todo.poll();
                for (var d : net.minecraft.core.Direction.values()) if (had.remove(at.relative(d).asLong()) != null) todo.add(at.relative(d));
            }
            List<BlockPos> loose = had.keySet().stream().map(BlockPos::of).limit(5).toList();
            if (!loose.isEmpty()) bad.add(m + " has " + had.size() + " loose pieces, like " + loose);
            Clayfolk.LOG.info("{}: {} pieces, {} by {} by {} blocks", m.id(), plan.parts().size(), plan.width() / 4, plan.depth() / 4, (plan.height() + 3) / 4);
        }
        test.assertTrue(bad.isEmpty(), bad.toString());
        test.succeed();
    }

    @GameTest(maxTicks = 200)
    public void itGrowsWithItsClayAndTellsOfDamage(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, 13000, 7000, 48);
        Site s = WallTests.site(at);
        BlockPos hut = at.offset(6, 0, 6);
        WallTests.fill(level, hut, 4, 4, 4, Blocks.OAK_PLANKS);
        var before = WallTests.snapshot(level, at, 24);
        Wonders wonders = new Wonders(Clayfolk.cities());
        long[] clock = {1};
        int told = run(level, wonders, s, city(Marvel.LIBRARY, MOST / 2, false), clock, 4000);
        Site.Building b = Wonders.of(s, Marvel.LIBRARY);
        test.assertTrue(b != null, "no room for it");
        int all = b.blueprint().parts().size();
        test.assertTrue(told == 0, "it was damaged while being built: " + told);
        test.assertTrue(Math.abs(standing(level, b) - all / 2) < all / 50, standing(level, b) + " of " + all + " at half its clay");
        run(level, wonders, s, city(Marvel.LIBRARY, MOST, true), clock, 4000);
        test.assertTrue(b.finished() && standing(level, b) == all, "only " + standing(level, b) + " of " + all);
        // A player takes a block of it.
        BlockPos hit = null;
        for (int i = all / 2; i < all && hit == null; i++) hit = Repair.cell(b, i).block();
        int missing = standing(level, b);
        level.removeBlock(hit, false);
        missing -= standing(level, b);
        told = run(level, wonders, s, city(Marvel.LIBRARY, MOST, true), clock, 61);
        test.assertTrue(told > 0 && Math.abs(told - missing * MOST / all) <= MOST / all + 1, missing + " pieces are not worth " + told);
        // The core has heard, and has not mended it yet.
        run(level, wonders, s, city(Marvel.LIBRARY, MOST - told, true), clock, 400);
        test.assertTrue(standing(level, b) < all, "mended for nothing");
        run(level, wonders, s, city(Marvel.LIBRARY, MOST, true), clock, 2000);
        test.assertTrue(standing(level, b) == all, "not mended");
        // Raiders have been there.
        told = run(level, wonders, s, city(Marvel.LIBRARY, MOST * 3 / 4, true), clock, 3000);
        test.assertTrue(told == 0, "what raiders did was counted twice: " + told);
        test.assertTrue(Math.abs(standing(level, b) - all * 3 / 4) < all / 50, standing(level, b) + " of " + all + " after a raid");
        var after = WallTests.snapshot(level, at, 24);
        before.forEach((p, state) -> {
            if (state.is(Blocks.OAK_PLANKS)) test.assertTrue(state.equals(after.get(p)), "it took a player's house apart at " + p);
        });
        done(test, level, b, at);
    }

    /** Returns the clay that was reported missing. */
    private static int run(ServerLevel level, Wonders wonders, Site s, CoreView.City c, long[] clock, int ticks) {
        int told = 0;
        for (int i = 0; i < ticks; i++) {
            for (CoreView.Wonder w : c.wonders()) told += wonders.work(level, s, w, clock[0]);
            clock[0]++;
        }
        return told;
    }

    @GameTest(maxTicks = 200)
    public void aLighthouseShinesWhileItStands(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, 13400, 7000, 48);
        Site s = WallTests.site(at);
        Wonders wonders = new Wonders(Clayfolk.cities());
        long[] clock = {1};
        run(level, wonders, s, city(Marvel.LIGHTHOUSE, MOST, false), clock, 8000);
        Site.Building b = Wonders.of(s, Marvel.LIGHTHOUSE);
        test.assertTrue(b != null && b.finished(), "it is not finished");
        test.assertTrue(lights(level, b) == 0, "it shines too soon");
        wonders.show(level, s, city(Marvel.LIGHTHOUSE, MOST, true), 102);
        test.assertTrue(lights(level, b) == 1, lights(level, b) + " lights");
        Builder.decay(level, s);
        test.assertTrue(lights(level, b) == 0, "someone still keeps the light");
        done(test, level, b, at);
    }

    private static int lights(ServerLevel level, Site.Building b) {
        int n = 0;
        for (BlockPos p : BlockPos.betweenClosed(b.corner, b.corner.offset(8, b.blueprint().height() / 4 + 3, 8))) if (level.getBlockState(p).is(Blocks.LIGHT)) n++;
        return n;
    }

    @GameTest(maxTicks = 700)
    public void peopleFightForShowInAColosseum(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, 13800, 7000, 48);
        Site s = WallTests.site(at);
        Wonders wonders = new Wonders(Clayfolk.cities());
        run(level, wonders, s, city(Marvel.COLOSSEUM, MOST, true), new long[] {1}, 12_000);
        Site.Building b = Wonders.of(s, Marvel.COLOSSEUM);
        test.assertTrue(b != null && b.finished(), "it is not finished");
        // Whoever is put into country that was loaded this very tick may not be found there yet.
        test.runAfterDelay(20, () -> {
            var all = new net.minecraft.world.phys.AABB(at).inflate(40);
            wonders.show(level, s, city(Marvel.COLOSSEUM, MOST, true).wonders().getFirst(), 2002, 2000);
            test.assertTrue(level.getEntitiesOfClass(dev.clayfolk.folk.SoldierMob.class, all).isEmpty(), "they fight with nobody to see it");
            var p = test.makeMockServerPlayerInLevel();
            p.teleportTo(b.corner.getX() + 4, b.corner.getY() + 9, b.corner.getZ() + 4);
            wonders.show(level, s, city(Marvel.COLOSSEUM, MOST, true).wonders().getFirst(), 2002, 2000);
            var both = level.getEntitiesOfClass(dev.clayfolk.folk.SoldierMob.class, all);
            test.assertTrue(both.size() == 2 && both.stream().allMatch(dev.clayfolk.folk.SoldierMob::isFighting), both.size() + " in the arena");
            test.succeedWhen(() -> {
                test.assertTrue(both.stream().filter(m -> m.isAlive()).count() == 1, "the bout is not over");
                both.forEach(net.minecraft.world.entity.Entity::discard);
                dev.clayfolk.test.Steps.leave(p);
                done(test, level, b, at);
            });
        });
    }

    @GameTest(maxTicks = 200)
    public void aGreatCityHasRoomForAllFour(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, 14600, 7000, 80);
        Site s = WallTests.site(at);
        Wonders wonders = new Wonders(Clayfolk.cities());
        List<CoreView.Wonder> all = new java.util.ArrayList<>();
        long[] clock = {1};
        for (Marvel m : Marvel.values()) {
            all.add(new CoreView.Wonder(m, MOST, MOST, true));
            run(level, wonders, s, city(all), clock, 12_000);
        }
        for (Marvel m : Marvel.values()) test.assertTrue(Wonders.of(s, m) != null && Wonders.of(s, m).finished(), "no " + m + " among " + s.buildings.size());
        // What happens to one is no trouble for the others.
        Site.Building library = Wonders.of(s, Marvel.LIBRARY);
        level.removeBlock(Repair.cell(library, library.done / 2).block(), false);
        Map<Marvel, Integer> told = new HashMap<>();
        for (int i = 0; i < 61; i++, clock[0]++) for (CoreView.Wonder w : all) told.merge(w.kind(), wonders.work(level, s, w, clock[0]), Integer::sum);
        test.assertTrue(told.get(Marvel.LIBRARY) > 0 && told.values().stream().filter(n -> n > 0).count() == 1, "told of " + told);
        // The first line says how many, and those after it which.
        test.assertTrue(Cities.wonders(city(all), 0).size() == 5, "" + Cities.wonders(city(all), 0));
        test.assertTrue(Cities.wonders(city(List.of()), 0).isEmpty(), "something to say about nothing");
        for (Marvel m : Marvel.values()) clear(level, Wonders.of(s, m));
        release(level, at, 80);
        test.succeed();
    }

    @GameTest
    public void aLibraryFillsAnEmptyBook(GameTestHelper test) {
        Cities cities = Clayfolk.cities();
        if (!(cities.sites() instanceof java.util.ArrayList)) {
            test.succeed(); // the cities are paused
            return;
        }
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, 14200, 7000, 48);
        Site s = WallTests.site(at);
        run(level, new Wonders(cities), s, city(Marvel.LIBRARY, MOST, true), new long[] {1}, 12_000);
        Site.Building b = Wonders.of(s, Marvel.LIBRARY);
        test.assertTrue(b != null && b.finished(), "it is not finished");
        var p = test.makeMockServerPlayerInLevel();
        p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        ItemStack books = new ItemStack(net.minecraft.world.item.Items.BOOK, 2);
        cities.sites().add(s);
        try {
            test.assertTrue(!cities.copy(p, at.offset(40, 0, 40), books), "a book from anywhere");
            test.assertTrue(cities.copy(p, b.corner.above(), books) && books.getCount() == 1, "no copy");
            test.assertTrue(p.getInventory().contains(x -> x.is(net.minecraft.world.item.Items.WRITTEN_BOOK)), "the player did not get it");
        } finally {
            cities.sites().remove(s);
        }
        dev.clayfolk.test.Steps.leave(p);
        done(test, level, b, at);
    }

    @GameTest
    public void aChronicleTellsTheLatestFirst(GameTestHelper test) {
        List<Chronicle.Entry> all = new java.util.ArrayList<>();
        for (int i = 0; i < 400; i++) Chronicle.add(all, new Chronicle.Entry(i, "raid.held", List.of("Here", "There")));
        test.assertTrue(all.size() == 300 && all.getFirst().day() == 100, all.size() + " kept");
        ItemStack book = Chronicle.copy("Here", all);
        var pages = book.get(DataComponents.WRITTEN_BOOK_CONTENT).pages();
        test.assertTrue(pages.size() == 40, pages.size() + " pages");
        test.assertTrue(pages.get(1).raw().toString().contains("399"), "the latest is not first");
        // It has to survive being saved and sent.
        var ops = test.getLevel().registryAccess().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE);
        var saved = ItemStack.CODEC.encodeStart(ops, book).getOrThrow();
        test.assertTrue(ItemStack.matches(book, ItemStack.CODEC.parse(ops, saved).getOrThrow()), "it changed when saved");
        test.succeed();
    }

    private static void done(GameTestHelper test, ServerLevel level, Site.Building b, BlockPos at) {
        clear(level, b);
        release(level, at, 48);
        test.succeed();
    }

    private static void clear(ServerLevel level, Site.Building b) {
        for (BlockPos p : BlockPos.betweenClosed(b.corner.offset(-1, -3, -1), b.corner.offset(10, 16, 10))) {
            if (level.getBlockState(p).is(MiniContent.MINI_BLOCK)) level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
    }

    private static void release(ServerLevel level, BlockPos at, int far) {
        for (int cx = at.getX() - far >> 4; cx <= at.getX() + far >> 4; cx++) for (int cz = at.getZ() - far >> 4; cz <= at.getZ() + far >> 4; cz++) level.setChunkForced(cx, cz, false);
    }

    /** At dawn and when work is over, but not all the time where somebody has stopped the clock. */
    @GameTest
    public void theBellTollsTwiceADay(GameTestHelper test) {
        Wonders w = new Wonders(Clayfolk.cities());
        int n = 0;
        for (long t = 24_500; t < 72_500; t += 10) if (w.tolls(1, t)) n++;
        test.assertTrue(n == 4, n + " times in two days");
        n = 0;
        for (int i = 0; i < 500; i++) if (w.tolls(1, 84_000)) n++;
        test.assertTrue(n == 1, n + " times while time stood still");
        test.assertTrue(!w.tolls(1, 101_000) && !w.tolls(2, 96_000), "too late, or somebody who has only just come near");
        test.succeed();
    }
}

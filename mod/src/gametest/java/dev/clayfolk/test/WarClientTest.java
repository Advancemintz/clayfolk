package dev.clayfolk.test;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.city.CoreView;
import dev.clayfolk.city.Site;
import dev.clayfolk.folk.SoldierMob;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/** Fights end and are tidied up, leaving mid-fight loses nobody, and players' own builds are left alone. */
public final class WarClientTest extends Play {
    private final Map<BlockPos, BlockState> built = new HashMap<>();
    private BlockPos home;

    @Override
    public void runTest(ClientGameTestContext context) {
        if (!wanted(getClass())) return;
        game = context;
        var save = game.worldBuilder().create();
        try (TestSingleplayerContext w = save) {
            world = w;
            game.getInput().resizeWindow(1600, 900);
            run("gamerule spawn_mobs false");
            run("gamemode creative @a");
            run("gamerule advance_time true");
            run("time set 1000");
            awaitCamps(game, world.getServer()); // clay is not known before then either
            overClay();
            run("execute as @p run clayfolk goto");
            waitFor(300, () -> cities(c -> !c.places().isEmpty()), "a camp appeared");
            home = center();
            game.waitTicks(40);
            aroundCamp();
            run("clayfolk skip 9");
            game.waitTicks(300);
            untouched("after nine days");
            run("time set 2000");
            raid();
            leaveMidFight();
            patrols();
            untouched("after the wars");
        }
        try (TestSingleplayerContext w = save.getWorldSave().open()) {
            world = w;
            waitFor(300, () -> cities(c -> !c.seen().cities().isEmpty()), "the city was remembered");
            run("time set 2000");
            game.waitTicks(300);
            oneGuard("after reopening the world");
        }
        Clayfolk.LOG.info("War client test passed");
    }

    // ---- Players' builds ----

    /** A stone-roofed hut on top of clay nobody has dug yet. */
    private void overClay() {
        BlockPos clay = server(p -> Clayfolk.cities().nearestClay(p.getX(), p.getZ()));
        check(clay != null, "no clay is known near the start");
        tp(clay.getX(), 30, clay.getZ(), 0, 90);
        // Built before the camp's pit has opened, or beside it if it already has.
        int y = server(p -> dev.clayfolk.city.Ground.top(p.level(), clay.getX(), clay.getZ()));
        boolean opened = server(p -> p.level().getBlockState(new BlockPos(clay.getX(), y - 1, clay.getZ())).is(Blocks.CLAY));
        Clayfolk.LOG.info("Audit builds: pit open before the hut: {}", opened);
        if (!opened) hut(new BlockPos(clay.getX() - 2, y, clay.getZ() - 2), Blocks.STONE, Blocks.STONE);
    }

    private void aroundCamp() {
        int[][] at = {{8, 0}, {-12, 3}, {2, 11}, {-3, -13}};
        for (int[] d : at) {
            int x = home.getX() + d[0], z = home.getZ() + d[1];
            hut(new BlockPos(x, server(p -> dev.clayfolk.city.Ground.top(p.level(), x, z)), z), Blocks.OAK_PLANKS, Blocks.OAK_SLAB);
        }
    }

    private void hut(BlockPos corner, Block wall, Block roof) {
        world.getServer().runOnServer(s -> {
            var level = s.overworld();
            for (int x = 0; x < 4; x++) for (int z = 0; z < 4; z++) for (int y = -1; y < 4; y++) {
                boolean side = x == 0 || z == 0 || x == 3 || z == 3;
                Block b = y == -1 ? wall : y == 3 ? roof : side && !(x == 1 && z == 0 && y < 2) ? wall : Blocks.AIR;
                put(level, corner.offset(x, y, z), b);
            }
            put(level, corner.offset(2, 0, 2), Blocks.CHEST);
            put(level, corner.offset(1, 0, 2), Blocks.TORCH);
            put(level, corner.offset(5, 0, 1), Blocks.OAK_FENCE);
        });
    }

    private void put(net.minecraft.server.level.ServerLevel level, BlockPos at, Block b) {
        level.setBlockAndUpdate(at, b.defaultBlockState());
        if (b != Blocks.AIR) built.put(at.immutable(), level.getBlockState(at));
    }

    private void untouched(String when) {
        run("tp @a " + home.getX() + " " + (home.getY() + 12) + " " + home.getZ());
        game.waitTicks(40);
        List<String> gone = server(p -> built.entrySet().stream().filter(e -> p.level().getBlockState(e.getKey()).getBlock() != e.getValue().getBlock())
                .map(e -> e.getKey().toShortString() + " " + e.getValue().getBlock() + " is now " + p.level().getBlockState(e.getKey()).getBlock()).limit(5).toList());
        Clayfolk.LOG.info("Audit builds {}: {} blocks watched, changed: {}", when, built.size(), gone);
        check(gone.isEmpty(), "players' blocks changed " + when + ": " + gone);
    }

    // ---- Fights ----

    private void raid() {
        shot(6, 4, 6, 135, 30, "before-raid");
        int before = litter("before the raid");
        run("execute as @p run clayfolk raid");
        for (int i = 0; i < 8 && raiders() == 0; i++) {
            run("clayfolk skip 1");
            game.waitTicks(30);
        }
        check(raiders() > 0, "no raiders came");
        game.waitTicks(30);
        picture("faction-fight");
        waitFor(1200, () -> raiders() == 0, "the fight ended");
        game.waitTicks(40);
        int after = litter("after the raid");
        check(after <= before + 2, "the fight left " + (after - before) + " things behind");
    }

    private int raiders() {
        return server(p -> soldiers(p.level(), m -> m.city == -2));
    }

    private int soldiers(net.minecraft.world.level.Level level, java.util.function.Predicate<SoldierMob> which) {
        return level.getEntitiesOfClass(SoldierMob.class, new AABB(home).inflate(70, 40, 70), which).size();
    }

    /** Arrows, dropped things, fighters and chickens around the camp. Clay from the fallen is meant to be there, and so are weapons for a war of their own. */
    private int litter(String when) {
        boolean arming = city().campaign() != null;
        return server(p -> {
            int n = 0;
            Map<String, Integer> kinds = new HashMap<>();
            for (Entity e : p.level().getEntitiesOfClass(Entity.class, new AABB(home).inflate(70, 40, 70), e -> e != p && !(e instanceof Mob m && Clayfolk.cities().stabled(m)))) {
                if (e instanceof ItemEntity i && i.getItem().is(net.minecraft.world.item.Items.CLAY_BALL)) continue;
                if (e instanceof net.minecraft.world.entity.Display.ItemDisplay && arming) continue;
                kinds.merge(e.getType().toShortString(), 1, Integer::sum);
                n++;
            }
            Clayfolk.LOG.info("Audit litter {}: {}", when, kinds);
            return n;
        });
    }

    private void leaveMidFight() {
        run("gamemode creative @a");
        tp(home.getX() + 0.5, home.getY(), home.getZ() + 14.5, 180, 10);
        waitFor(1300, () -> server(p -> soldiers(p.level(), m -> m.role == SoldierMob.Role.WARRIOR || m.role == SoldierMob.Role.ARCHER)) == 0, "it was quiet");
        countBirths();
        int before = everyone(), bornBefore = born;
        attempt("kill");
        game.waitTicks(60);
        int out = server(p -> soldiers(p.level(), m -> m.role == SoldierMob.Role.WARRIOR || m.role == SoldierMob.Role.ARCHER));
        check(out >= 3, "only " + out + " came to fight");
        int during = everyone();
        tp(home.getX() + 900, 40, home.getZ() + 900, 0, 0);
        game.waitTicks(200);
        int away = server(p -> soldiers(p.level(), m -> true));
        check(away == 0, away + " soldiers were still loaded");
        tp(home.getX() + 0.5, home.getY() + 10, home.getZ() + 14.5, 180, 30);
        run("gamemode spectator @a");
        game.waitTicks(60);
        waitFor(1500, () -> server(p -> soldiers(p.level(), m -> m.role == SoldierMob.Role.WARRIOR || m.role == SoldierMob.Role.ARCHER)) == 0, "the fighters went home");
        game.waitTicks(40);
        int after = everyone(), children = born - bornBefore;
        Clayfolk.LOG.info("Audit unload: {} people before, {} with {} out fighting, {} after leaving and coming back, {} of them born meanwhile", before, during, out, after, children);
        check(Math.abs(after - children - before) <= 2, before + " people became " + after + ", and only " + children + " were born");
    }

    private volatile int born;
    private CoreView counted;

    /** Counts those the city makes from now on. A growing one makes several in the time a fight takes. */
    private void countBirths() {
        int id = city().id();
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(server -> {
            CoreView now = Clayfolk.cities().seen();
            if (now == counted) return;
            counted = now;
            for (var n : now.news()) if (n.get("kind").getAsString().equals("born") && n.get("city").getAsInt() == id) born++;
        });
    }

    /** In the simulation and in the world together. */
    private int everyone() {
        game.waitTicks(15);
        return city().people() + server(p -> soldiers(p.level(), m -> m.counted));
    }

    private void patrols() {
        // Only villages send riders out, and a lost raid can cost a village its standing.
        for (int day = 0; day < 40 && city().stage() < 2; day++) {
            run("clayfolk skip 1");
            game.waitTicks(20);
        }
        check(city().stage() >= 2, "the city never became a village again: " + city().people() + " people");
        run("time set 2000"); // back to morning, for them too
        run("tp @a " + (home.getX() + 0.5) + " " + (home.getY() + 12) + " " + (home.getZ() + 14.5) + " 180 30");
        waitFor(600, () -> guards() == 1 && mounts() == 1, "a guard rode out");
        for (int i = 0; i < 4; i++) {
            tp(home.getX() + 900, 40, home.getZ() + 900, 0, 0);
            game.waitTicks(100);
            tp(home.getX() + 0.5, home.getY() + 12, home.getZ() + 14.5, 180, 30);
            game.waitTicks(200);
            Clayfolk.LOG.info("Audit visit {}: {} guards, {} mounts, their clock {}, day time {}, {}", i, guards(), mounts(), cities(c -> Math.floorMod(c.clock(), 24_000L)),
                    server(p -> p.level().getDefaultClockTime() % 24_000), cities(c -> c.places().stream().map(s -> s.name() + " " + StartClientTest.seen(s)).toList()).toString().replaceAll("soldiers=.*?]", ""));
        }
        oneGuard("after four visits");
        // A guard who falls takes the mount along.
        world.getServer().runOnServer(s -> s.overworld().getEntitiesOfClass(SoldierMob.class, new AABB(home).inflate(70), m -> m.role == SoldierMob.Role.GUARD)
                .forEach(m -> m.hurtServer(s.overworld(), s.overworld().damageSources().generic(), 100)));
        game.waitTicks(100);
        oneGuard("after a guard fell");
    }

    private void oneGuard(String when) {
        check(guards() + mounts() > 0 || when.contains("fell") || city().stage() < 2, "nobody was on patrol " + when);
        waitFor(1500, () -> guards() <= 1 && mounts() <= 1, "one guard at most " + when + ": " + guards() + " guards and " + mounts() + " mounts");
        Clayfolk.LOG.info("Audit patrol {}: {} guards, {} mounts", when, guards(), mounts());
    }

    private int guards() {
        return server(p -> soldiers(p.level(), m -> m.role == SoldierMob.Role.GUARD));
    }

    /** What guards ride on. Those at rest in a stable are meant to be there. */
    private int mounts() {
        return server(p -> p.level().getEntitiesOfClass(Mob.class, new AABB(home).inflate(70, 40, 70), m -> dev.clayfolk.city.Critter.mount(m) && (m.getFirstPassenger() instanceof SoldierMob r && r.role == SoldierMob.Role.GUARD || !Clayfolk.cities().stabled(m))).size());
    }
}

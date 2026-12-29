package dev.clayfolk.great;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.test.Play;
import dev.clayfolk.under.UnderContent;
import java.util.Locale;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * Goes to the Great Kiln in a real game, waits for it to be put up, sets the four cones in its door, and takes
 * pictures outside and in the hall. Then the King is broken by command: the hall goes dark, hands open the First
 * Pool, and somebody of first clay rises from it.
 */
public final class GreatClientTest implements FabricClientGameTest {
    private ClientGameTestContext game;
    private TestSingleplayerContext world;
    private TestServerContext server;

    @Override
    public void runTest(ClientGameTestContext game) {
        if (!Play.wanted(getClass())) return;
        this.game = game;
        var builder = game.worldBuilder().setUseConsistentSettings(false).adjustSettings(w -> {
            w.setSeed(System.getenv().getOrDefault("CLAYFOLK_SEEDS", "clay").split(",")[0]);
            w.setGameMode(net.minecraft.client.gui.screens.worldselection.WorldCreationUiState.SelectedGameMode.CREATIVE);
            w.setAllowCommands(true);
        });
        try (TestSingleplayerContext world = builder.create()) {
            this.world = world;
            game.getInput().resizeWindow(1600, 900);
            game.runOnClient(mc -> mc.options.fovEffectScale().set(0.0));
            server = world.getServer();
            server.runCommand("gamerule send_command_feedback false");
            server.runCommand("time set 6000");
            server.runCommand("weather clear");
            server.runCommand("execute as @p run clayfolk below great");
            game.waitTicks(40);
            until(900, s -> Great.of(below(s)) != null && Great.of(below(s)).built(), "for the Great Kiln to be put up");
            Great g = server.computeOnServer(s -> Great.of(below(s)));
            Vec3 mid = Vec3.atBottomCenterOf(g.at.above());
            Clayfolk.LOG.info("Great Kiln client test: the Great Kiln at {}", g.at);
            eyes(mid.add(0, 1.7, Great.OUT + 9), mid.add(0, 2.5, Great.OUT));
            until(400, s -> g.legion(below(s)).size() >= Great.ALCOVES, "for the Legion in its wall");
            shot("great-kiln-door");
            eyes(mid.add(1.5, 2.2, Great.OUT + 3.2), mid.add(-2, 2.6, Great.OUT));
            shot("great-kiln-seats");
            server.runCommand("gamemode spectator @a");
            eyes(mid.add(30, 14, Great.OUT + 44), mid.add(0, 16, 0));
            shot("great-kiln");
            eyes(mid.add(-60, 50, -70), mid.add(0, 14, 0));
            shot("great-kiln-from-above");
            server.runCommand("time set 18000");
            game.waitTicks(20);
            eyes(mid.add(30, 16, Great.OUT + 50), mid.add(0, 20, 0));
            shot("great-kiln-by-night");
            server.runCommand("time set 6000");
            // The four cones, one after another, by the hand of whoever is there.
            server.runCommand("gamemode creative @a");
            eyes(mid.add(0, 1.7, Great.OUT + 5), mid.add(0, 3, Great.OUT));
            for (int k = 0; k < 4; k++) {
                int cone = k + 1;
                int[] s = Great.SEAT_AT[k];
                boolean went = server.computeOnServer(srv -> {
                    ServerPlayer p = srv.getPlayerList().getPlayers().getFirst();
                    return Great.seat(below(srv), g.at.offset(s[0], s[1], s[2]), cone, p);
                });
                if (!went) throw new AssertionError("cone " + cone + " did not go into its seat");
                game.waitTicks(10);
                if (k == 2) shot("great-kiln-three-cones");
            }
            if (!server.computeOnServer(s -> Great.open(below(s)))) throw new AssertionError("four cones did not open the door");
            game.waitTicks(10);
            shot("great-kiln-open");
            eyes(mid.add(0, 1.7, Great.HALL - 1.5), mid.add(0, 3, 0));
            shot("hall-from-the-door");
            server.runCommand("gamemode spectator @a");
            eyes(mid.add(-14, 9, 12), mid.add(6, 0, -4));
            shot("hall");
            eyes(mid.add(0, 1.2, 6), mid.add(3, 30, 3));
            shot("hall-cone-from-below");
            // The King stands in the middle of it, and has lit his vents.
            if (!server.computeOnServer(s -> Hall.king(below(s), g) != null)) throw new AssertionError("no King in his hall");
            eyes(mid.add(7, 2.2, 11), mid.add(0, 3.2, 0));
            shot("kiln-king-in-his-hall");
            Clayfolk.LOG.info("Great Kiln client test: the King is in part {} and {} of his vents burn", server.computeOnServer(s -> Hall.king(below(s), g).part()), server.computeOnServer(s -> Hall.king(below(s), g).burning()));
            // With his vents out he is crazed, and calls two out of the wall.
            server.runOnServer(s -> {
                for (net.minecraft.core.BlockPos v : Hall.king(below(s), g).vents()) dev.clayfolk.under.boss.VentBlock.putOut(below(s), v);
            });
            until(100, s -> Hall.king(below(s), g).part() == dev.clayfolk.under.boss.KilnKing.CRAZED, "for the King to craze with his vents out");
            server.runOnServer(s -> Hall.king(below(s), g).call(below(s)));
            int woke = server.computeOnServer(s -> (int) g.legion(below(s)).stream().filter(l -> !l.standing()).count());
            if (woke != 2) throw new AssertionError("the King called and " + woke + " woke");
            // They step out of the wall into his hall, and from then on he counts them as his.
            until(300, s -> Hall.king(below(s), g).called(below(s)) == 2, "for the two he called to step out of the wall");
            Clayfolk.LOG.info("Great Kiln client test: the King is crazed, {} of the wall woke and stepped into his hall", woke);
            eyes(mid.add(-8, 3.2, 12), mid.add(0, 3.0, 0));
            shot("kiln-king-crazed-and-two-called");
            // One of those who stand in the wall, from close by.
            java.util.List<Double> who = server.computeOnServer(s -> g.legion(below(s)).stream().filter(x -> x.standing()).findFirst().map(x -> java.util.List.of(x.getX(), x.getY(), x.getZ())).orElseThrow());
            Vec3 w = new Vec3(who.get(0), who.get(1), who.get(2));
            Vec3 in = mid.subtract(w).multiply(1, 0, 1).normalize();
            eyes(w.add(in.scale(4.5)).add(0, 1.9, 0), w.add(0, 1.2, 0));
            shot("legion-in-the-wall");
            eyes(mid.add(5, 5, 5), mid.add(0, -0.5, 0));
            shot("hall-floor");
            // The King is broken. The hall goes dark, the floor over the pool cracks, and hands come to open it.
            server.runCommand("gamemode creative @a");
            eyes(mid.add(0, 1.7, Great.HALL - 2.5), mid.add(0, 0, 0));
            server.runCommand("execute as @p run clayfolk below ending");
            until(200, s -> Great.save(below(s)).dark && Pool.hands(below(s), g).size() >= Pool.FIRST_HANDS, "for the hall to go dark and the first hands to come");
            until(200, s -> Hall.king(below(s), g) == null, "for the King to be gone from his hall");
            server.runOnServer(s -> {
                for (int k = 0; k < 9; k++) Great.save(below(s)).friends.add("b" + k);
            });
            until(400, s -> Pool.hands(below(s), g).size() >= 11, "for the hands of nine towns");
            game.waitTicks(200);
            Clayfolk.LOG.info("Great Kiln client test: {} hands, {} of {} places of the pool done", server.computeOnServer(s -> Pool.hands(below(s), g).size()), server.computeOnServer(s -> Pool.done(below(s), g)), Pool.CELLS.size());
            shot("hall-dark-hands-at-work");
            server.runCommand("gamemode spectator @a");
            eyes(mid.add(-9, 6, 9), mid.add(1, 0, -1));
            shot("pool-lid-breaking");
            // On with the work, quicker than anyone could watch: the floor is gone and the bowl is dry.
            server.runOnServer(s -> {
                ServerLevel level = below(s);
                int left = (int) Pool.CELLS.stream().filter(c -> level.getBlockState(g.at.offset(c)).is(GreatContent.CRACKED)).count();
                Pool.work(level, Great.save(level), g, left * Pool.BLOCK);
            });
            game.waitTicks(20);
            shot("pool-dry-first-clay");
            eyes(mid.add(0, 4, 0.5), mid.add(0, -5, 0));
            shot("first-clay-from-above");
            server.runOnServer(s -> Pool.work(below(s), Great.save(below(s)), g, 150 * Pool.BLOCK));
            game.waitTicks(20);
            eyes(mid.add(-9, 6, 9), mid.add(1, 0, -1));
            shot("pool-half-full");
            server.runOnServer(s -> Pool.work(below(s), Great.save(below(s)), g, 400 * Pool.BLOCK));
            if (!server.computeOnServer(s -> Great.poolOpen(below(s)))) throw new AssertionError("the pool is not open after all the work");
            game.waitTicks(30);
            shot("pool-open-hands-leave");
            // Somebody of first clay rises for the player who comes to the pool.
            server.runCommand("gamemode creative @a");
            eyes(mid.add(0, 1.7, Great.POOL + 5), mid.add(0, 0.5, 0));
            until(200, s -> Great.save(below(s)).risen.size() == 1, "for somebody of first clay to rise");
            game.waitTicks(6);
            shot("first-clay-rises");
            // They walk up to the player and hop into their hand, as any companion does who is not told to wait.
            until(200, s -> s.getPlayerList().getPlayers().getFirst().getInventory().contains(st -> st.is(dev.clayfolk.folk.FolkContent.COMPANION) && dev.clayfolk.folk.CompanionItem.rider(st).clay() == dev.clayfolk.folk.Rider.FIRST), "for the one of first clay to come to hand");
            String holds = server.computeOnServer(s -> {
                var inv = s.getPlayerList().getPlayers().getFirst().getInventory();
                StringBuilder all = new StringBuilder();
                for (int k = 0; k < inv.getContainerSize(); k++) if (!inv.getItem(k).isEmpty()) all.append(inv.getItem(k).getHoverName().getString()).append(", ");
                return all.toString();
            });
            Clayfolk.LOG.info("Great Kiln client test: the player holds {}", holds);
            // One who stands still, by daylight down the stack, with each thing they take up.
            server.runCommand("gamemode spectator @a");
            Vec3 stands = mid.add(1.5, 0, Great.POOL + 1.5);
            server.runOnServer(s -> {
                var m = dev.clayfolk.folk.SoldierMob.companion(below(s), stands, new dev.clayfolk.folk.Rider("Eld", -1, -1, 20, false, null, dev.clayfolk.folk.Rider.FIRST, false), null);
                m.setNoAi(true);
                m.setYRot(20);
                m.yBodyRot = m.yHeadRot = 20;
            });
            for (String arms : new String[] {"sword", "bow", "shield", "pike"}) {
                double tall = server.computeOnServer(s -> (double) below(s).getEntitiesOfClass(dev.clayfolk.folk.SoldierMob.class, new net.minecraft.world.phys.AABB(g.at).inflate(30), m -> m.clay() == dev.clayfolk.folk.Rider.FIRST).getFirst().getBbHeight());
                eyes(stands.add(tall * 0.9, tall * 0.9, tall * 1.9), stands.add(0, tall * 0.55, 0));
                game.waitTicks(10);
                shot("first-clay-" + arms);
                server.runOnServer(s -> below(s).getEntitiesOfClass(dev.clayfolk.folk.SoldierMob.class, new net.minecraft.world.phys.AABB(g.at).inflate(30), m -> m.clay() == dev.clayfolk.folk.Rider.FIRST).forEach(m -> m.rearm(null)));
            }
        }
        Clayfolk.LOG.info("GreatClientTest passed");
    }

    private static ServerLevel below(MinecraftServer s) {
        return s.getLevel(UnderContent.UNDERCLAY);
    }

    /** Puts the eyes at one place and looks at another. The game aims from the feet, so both are lowered by as much as the eyes are higher. */
    private void eyes(Vec3 from, Vec3 at) {
        server.runCommand(String.format(Locale.ROOT, "execute as @a at @s run tp @s %.2f %.2f %.2f facing %.2f %.2f %.2f", from.x, from.y - 1.62, from.z, at.x, at.y - 1.62, at.z));
        game.waitTicks(20);
        world.getConnection().waitForChunksRender();
    }

    private void shot(String name) {
        game.getInput().pressKey(o -> o.keyToggleGui);
        game.waitTicks(2);
        game.takeScreenshot(name);
        game.getInput().pressKey(o -> o.keyToggleGui);
        game.waitTicks(1);
    }

    private void until(int tries, java.util.function.Predicate<MinecraftServer> done, String what) {
        for (int i = 0; i < tries; i++) {
            if (server.computeOnServer(done::test)) return;
            game.waitTicks(5);
        }
        game.takeScreenshot("failed");
        throw new AssertionError("waited in vain " + what);
    }
}

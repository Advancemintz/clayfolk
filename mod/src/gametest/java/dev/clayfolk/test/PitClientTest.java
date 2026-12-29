package dev.clayfolk.test;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.city.CoreView;
import dev.clayfolk.city.Scene;
import dev.clayfolk.city.Site;
import dev.clayfolk.city.Soldier;
import dev.clayfolk.city.Streets;
import dev.clayfolk.client.ClientFolk;
import dev.clayfolk.folk.GolemMob;
import dev.clayfolk.folk.GolemMob.Kind;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** A colossus grows in its pit with people around it, is spoiled by a player, and gets up. */
public final class PitClientTest extends Play {
    @Override
    public void runTest(ClientGameTestContext context) {
        if (!wanted(getClass())) return;
        game = context;
        try (TestSingleplayerContext w = game.worldBuilder().create()) {
            world = w;
            game.getInput().resizeWindow(1600, 900);
            run("gamerule spawn_mobs false");
            run("gamerule send_command_feedback false");
            run("time set 1000");
            run("gamemode creative @a");
            awaitCamps(game, world.getServer());
            run("execute as @p run clayfolk goto");
            waitFor(600, () -> cities(x -> !x.places().isEmpty()), "a camp appeared");
            Site site = cities(x -> x.places().getFirst());
            tp(site.center.getX() + 0.5, site.center.getY() + 10, site.center.getZ() + 20, 180, 30);
            run("execute at @p run clayfolk grow 0");
            waitFor(400, () -> view(site) != null && view(site).stage() == 4, "it became a city");
            run("execute at @p run clayfolk giant pit 60");
            waitFor(200, () -> view(site).pit() != null, "they have a pit");
            waitFor(4000, () -> pit(site) != null && pit(site).done > 1200, "it lies in its pit");
            Site.Building b = pit(site);
            Vec3 mid = Vec3.atLowerCornerOf(b.corner).add(dev.clayfolk.city.Blueprint.get(b.plan).blocksX(b.turns) / 2.0, 0, dev.clayfolk.city.Blueprint.get(b.plan).blocksZ(b.turns) / 2.0);
            run("time set 3500");
            game.waitTicks(200);
            waitFor(3000, () -> hands(site)[0] >= 10, "people are at work on it");
            run("time set 3500");
            int[] at = hands(site);
            Clayfolk.LOG.info("At the pit: {} people of {} free ones and {} in all, with {} places", at[0], at[1], at[2], at[3]);
            check(at[0] >= 6, "only " + at[0] + " are at the pit");
            Vec3 out = mid.subtract(Vec3.atBottomCenterOf(site.center)).multiply(1, 0, 1).normalize();
            tp(mid.x + out.x * 8, mid.y + 6, mid.z + out.z * 8, 0, 0);
            aim(mid);
            game.waitTicks(3);
            picture("pit-half");
            // Everything of one block, and the core hears of it.
            long had = view(site).pit().clay();
            BlockPos hit = BlockPos.containing(mid.x, b.corner.getY(), mid.z);
            world.getServer().runOnServer(s -> s.overworld().destroyBlock(hit, false));
            waitFor(200, () -> view(site).pit().clay() < had, "the core heard that it was spoiled");
            run("execute at @p run clayfolk giant pit 99");
            waitFor(3000, () -> pit(site).done - pit(site).gaps.size() > pit(site).done * 97 / 100 && pit(site).done > 2000, "it is nearly done");
            tp(mid.x + out.x * 8, mid.y + 6, mid.z + out.z * 8, 0, 0);
            aim(mid);
            game.waitTicks(3);
            picture("pit-whole");
            run("execute at @p run clayfolk giant pit 100");
            waitFor(600, () -> server(p -> !p.level().getEntitiesOfClass(GolemMob.class, new AABB(BlockPos.containing(mid)).inflate(6), m -> m.kind() == Kind.COLOSSUS).isEmpty()), "it got up where it lay");
            check(cities(c -> pit(site)) == null, "it still lies there");
            game.waitTicks(10);
            tp(mid.x + out.x * 13, mid.y + 5, mid.z + out.z * 13, 0, 0);
            aim(mid.add(0, 3, 0));
            game.waitTicks(3);
            picture("pit-up");
        }
        Clayfolk.LOG.info("Pit client test passed");
    }

    private CoreView.City view(Site site) {
        return cities(x -> x.seen().cities().get(site.city));
    }

    private Site.Building pit(Site site) {
        return cities(x -> site.buildings.stream().filter(b -> b.plan.equals("pit/colossus")).findFirst().orElse(null));
    }

    /** How many work at the pit, have nothing else to do, and live here, and how many places there are. */
    private int[] hands(Site site) {
        return game.computeOnClient(mc -> {
            int[] n = new int[4];
            for (var e : ClientFolk.known().entrySet()) {
                if (e.getKey().scene().city() != site.city) continue;
                List<Streets.Nook> pit = e.getKey().scene().works().pit();
                n[3] = pit.size();
                for (Soldier s : e.getKey().soldiers()) {
                    n[2]++;
                    if (s.job() == Soldier.REST) n[1]++;
                    Scene.Pose p = e.getKey().scene().pose(s, mc.level.getGameTime() + e.getValue());
                    if (pit.stream().anyMatch(k -> Math.hypot(k.at().x - p.x(), k.at().z - p.z()) < 1.3)) n[0]++;
                }
            }
            return n;
        });
    }
}

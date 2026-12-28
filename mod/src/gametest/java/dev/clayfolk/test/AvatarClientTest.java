package dev.clayfolk.test;

import com.mojang.blaze3d.platform.NativeImage;
import dev.clayfolk.Clayfolk;
import dev.clayfolk.city.CoreView;
import dev.clayfolk.city.Site;
import dev.clayfolk.client.ClaySkins;
import dev.clayfolk.folk.GolemMob;
import java.net.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.renderer.texture.SkinTextureDownloader;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;

/** A great city shapes an avatar like its friend. It guards that friend, and later hunts them. */
public final class AvatarClientTest extends Play {
    private Site site;

    @Override
    public void runTest(ClientGameTestContext context) {
        if (!wanted(getClass())) return;
        game = context;
        skins();
        try (TestSingleplayerContext w = game.worldBuilder().create()) {
            world = w;
            game.getInput().resizeWindow(1280, 720);
            run("gamerule send_command_feedback false");
            run("gamemode spectator @a");
            run("time set 2000");
            awaitCamps(game, world.getServer());
            BlockPos at = cities(x -> x.largest(1)).getFirst();
            tp(at.getX(), 10, at.getZ(), 0, 90);
            waitFor(900, () -> cities(x -> x.places().stream().anyMatch(s -> near(s, at))), "a camp appeared");
            site = cities(x -> x.places().stream().filter(s -> near(s, at)).findFirst().orElseThrow());
            BlockPos c = site.center;
            tp(c.getX(), c.getY() + 20, c.getZ() + 1, 180, 85);
            run("execute at @p run clayfolk grow 3");
            gifts();
            shape();
            walk();
            guard();
            hunt();
        }
        Clayfolk.LOG.info("Avatar client test passed");
    }

    /** A skin from the internet is kept, so that it can be copied. */
    private void skins() {
        Identifier id = Identifier.fromNamespaceAndPath("clayfolk", "skins/test");
        var done = game.computeOnClient(mc -> {
            try (NativeImage image = new NativeImage(64, 64, true)) {
                Path file = Files.createTempFile("skin", ".png");
                image.fillRect(0, 0, 64, 64, 0xFF336699);
                image.writeToFile(file);
                return new SkinTextureDownloader(Proxy.NO_PROXY, mc.getTextureManager(), mc).downloadAndRegisterSkin(id, file, "http://localhost/none", true);
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        });
        for (int i = 0; i < 40 && !done.isDone(); i++) game.waitTicks(5);
        done.join();
        check(ClaySkins.has(id), "downloaded skins are not kept");
    }

    private CoreView.City view() {
        return cities(x -> x.seen().cities().get(site.city));
    }

    private void gifts() {
        waitFor(400, () -> view() != null && view().great(), "it became a great city");
        int before = view().gems().have();
        ItemStack stack = new ItemStack(Items.DIAMOND, 3);
        check(server(p -> Clayfolk.cities().offer(p, site.center, stack)) && stack.getCount() == 2, "they did not take a diamond");
        waitFor(100, () -> view().gems().have() == before + 1, "the diamond was put away");
        world.getServer().runOnServer(s -> {
            for (int i = 0; i < 8; i++) Clayfolk.cities().deed(s.getPlayerList().getPlayers().getFirst(), site.city, "guard", 1);
        });
        waitFor(200, () -> trust() >= 60, "they came to like the player");
    }

    private int trust() {
        CoreView.Relation r = view().relations().get(server(ServerPlayer::getStringUUID));
        return r == null ? 0 : r.trust();
    }

    /** Lets more days go by if need be: a lost raid sets the statue back by three, and the avatar may be away on a raid. */
    private void later(java.util.function.BooleanSupplier ready, String what) {
        for (int day = 0; day < 15; day++) {
            for (int i = 0; i < 600; i += 10) {
                if (ready.getAsBoolean()) return;
                game.waitTicks(10);
            }
            Clayfolk.LOG.info("Audit wait: {}, {} days late. Statue {} pieces, {}, giants at home {}, march {}", what, day, statue() == null ? "no" : statue().done, view().gems(), view().golems(), view().march());
            run("clayfolk skip 1");
        }
        throw new AssertionError("never happened: " + what);
    }

    private Site.Building statue() {
        return cities(x -> site.buildings.stream().filter(b -> b.plan.equals("avatar")).findFirst().orElse(null));
    }

    private void shape() {
        waitFor(6000, () -> cities(x -> site.buildings.stream().filter(b -> b.kind().equals("hut")).count()) > 5, "some homes went up");
        run("execute at @p run clayfolk giant shape");
        waitFor(1000, () -> statue() != null, "the statue was begun");
        check(view().gems().like().equals(server(ServerPlayer::getStringUUID)), "it is not like the player");
        run("clayfolk skip 6");
        later(() -> statue().done > 32, "half the statue went up");
        BlockPos b = statue().corner;
        shot(b, "avatar-1-half");
        run("clayfolk skip 4");
        later(() -> statue().done > 54, "most of the statue went up");
        shot(b, "avatar-2-statue");
        world.getServer().runOnServer(s -> Clayfolk.cities().showCard(s.getPlayerList().getPlayers().getFirst(), site.center));
        game.waitTicks(10);
        game.takeScreenshot("avatar-3-screen");
        game.setScreen(() -> null);
        check(avatar() == null, "it walks before it is done");
    }

    /** From in front of the statue. */
    private void shot(BlockPos b, String name) {
        run("time set 3000");
        int turns = statue() == null ? 0 : statue().turns & 3;
        double dx = turns == 1 ? -2.6 : turns == 3 ? 2.6 : 0, dz = turns == 0 ? 2.6 : turns == 2 ? -2.6 : 0;
        tp(b.getX() + 0.8 + dx, b.getY() + 0.8, b.getZ() + 0.5 + dz, turns == 1 ? -90 : turns == 3 ? 90 : turns == 0 ? 180 : 0, 18);
        game.waitTicks(30);
        world.getConnection().waitForChunksRender();
        picture(name);
    }

    private GolemMob avatar() {
        return world.getServer().computeOnServer(s -> s.overworld().getEntitiesOfClass(GolemMob.class, new AABB(site.center).inflate(140),
                m -> m.isAlive() && m.kind() == GolemMob.Kind.AVATAR).stream().findFirst().orElse(null));
    }

    private void walk() {
        run("gamemode survival @a");
        run("effect give @a resistance 600 4 true");
        run("clayfolk skip 3");
        later(() -> avatar() != null, "it stood up");
        GolemMob m = avatar();
        waitFor(200, () -> statue() == null, "the statue was gone");
        check(m.getLike().equals(server(ServerPlayer::getStringUUID)) && m.getMaxHealth() == 160, "it is not the one they made");
        world.getServer().runOnServer(s -> {
            for (var a : List.of(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH)) check(m.getAttribute(a) != null, "it has no health");
        });
        waitFor(600, () -> server(p -> p.getUUID().equals(m.friend) && m.distanceTo(p) < 6), "it came over to its friend");
        face(m, "avatar-4-walks");
    }

    private void face(GolemMob m, String name) {
        for (int i = 0; i < 40; i++) {
            Entity mine = game.computeOnClient(mc -> mc.level.getEntity(m.getId()));
            check(mine != null, m + " is not on screen");
            if (mine != null) aim(mine.position().add(0, 1.1, 0));
            game.waitTicks(1);
        }
        picture(name);
    }

    private void guard() {
        // Out beyond the houses. A husk does not mind the sun.
        tp(site.center.getX() + 60, site.center.getY(), site.center.getZ() + 0.5, 90, 0);
        GolemMob m = avatar();
        check(m != null, "it did not follow");
        waitFor(900, () -> server(p -> m.distanceTo(p) < 7), "it followed its friend out of the city");
        Zombie z = server(p -> {
            Zombie x = net.minecraft.world.entity.EntityTypes.HUSK.spawn(p.level(), p.blockPosition().offset(8, 0, 0), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            x.setTarget(p);
            return x;
        });
        waitFor(600, () -> server(p -> !z.isAlive() && z.getLastHurtByMob() == m), "it dealt with the monster");
    }

    private void hunt() {
        GolemMob m = avatar();
        world.getServer().runOnServer(s -> {
            for (int i = 0; i < 12; i++) Clayfolk.cities().deed(s.getPlayerList().getPlayers().getFirst(), site.city, "kill", 2);
        });
        waitFor(200, () -> trust() <= -40, "they came to hate the player");
        run("effect clear @a");
        for (String x : List.of("head:helmet", "chest:chestplate", "legs:leggings", "feet:boots")) {
            run("item replace entity @a armor." + x.split(":")[0] + " with diamond_" + x.split(":")[1]);
        }
        run("effect give @a instant_health 1 4 true");
        for (int i = 0; i < 520 && !server(p -> m.isFighting() && m.distanceTo(p) < 3); i++) {
            if (i % 80 == 0) {
                Clayfolk.LOG.info("Audit hunt: {} fighting {}, {} away, player {} health at {}, {}", m, m.isFighting(), server(p -> m.distanceTo(p)),
                        server(p -> p.getHealth()), server(p -> p.blockPosition()), view().relations());
            }
            game.waitTicks(5);
        }
        check(server(p -> m.isFighting() && m.distanceTo(p) < 3), "it never came for the player");
        int from = server(p -> p.tickCount);
        float health = server(p -> p.getHealth());
        face(m, "avatar-5-hunts");
        game.waitTicks(60);
        Clayfolk.LOG.info("Audit fight: in diamond armour, standing still, a player went from {} to {} health in {} ticks. It is {} away, {}", health,
                server(p -> p.getHealth()), server(p -> p.tickCount) - from, server(p -> m.distanceTo(p)), m);
        run("gamemode creative @a");
        waitFor(100, () -> !m.isFighting(), "it gave up on someone it cannot hurt");
        world.getServer().runOnServer(s -> m.hurtServer(s.overworld(), s.overworld().damageSources().generic(), 100));
        tp(m.getX() + 2.5, m.getY(), m.getZ(), 90, 0);
        face(m, "avatar-6-cracked");
        world.getServer().runOnServer(s -> m.hurtServer(s.overworld(), s.overworld().damageSources().generic(), 1000));
        waitFor(200, () -> view().golems().stream().noneMatch(g -> g.kind() == GolemMob.Kind.AVATAR.ordinal()), "the city knows it fell");
        game.waitTicks(100);
        check(avatar() == null, "it came back");
    }

    private static boolean near(Site s, BlockPos at) {
        return !s.ruin && Math.hypot(s.center.getX() - at.getX(), s.center.getZ() - at.getZ()) < 45;
    }
}

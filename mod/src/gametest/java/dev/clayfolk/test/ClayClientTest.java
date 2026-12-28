package dev.clayfolk.test;

import com.mojang.blaze3d.platform.NativeImage;
import dev.clayfolk.Clayfolk;
import dev.clayfolk.city.Faction;
import dev.clayfolk.client.ClaySkins;
import dev.clayfolk.folk.CompanionItem;
import dev.clayfolk.folk.GolemMob;
import dev.clayfolk.folk.Rider;
import dev.clayfolk.folk.SoldierMob;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

/** All sixteen colours of clay people side by side, giants, those in your hand, and a resource pack with other clay. */
public final class ClayClientTest extends Play {
    private static final int Z = 700, FLOOR = -60;
    private static final double EYES = 1.62;

    @Override
    public void runTest(ClientGameTestContext context) {
        if (!wanted(getClass())) return;
        game = context;
        skins();
        try (TestSingleplayerContext w = game.worldBuilder().create()) {
            world = w;
            game.getInput().resizeWindow(1600, 900);
            run("gamerule spawn_mobs false");
            run("gamerule send_command_feedback false");
            run("gamemode spectator @a");
            run("time set 3000");
            tp(0, FLOOR + 1, Z + 4, 180, 8);
            game.waitTicks(20);
            int n = Faction.values().length;
            for (int i = 0; i <= n; i++) {
                int faction = i == n ? -1 : i;
                Vec3 at = i < 8 ? new Vec3((i - 3.5) * 0.42, FLOOR, Z) : new Vec3((i - 12) * 0.42, FLOOR, Z - 0.9);
                stand(server(p -> SoldierMob.send(p.level(), at, SoldierMob.Role.STRAY, faction, -1, false)));
            }
            look(0, 0.75, 2.1, 180, 16, "clay-colours");
            look(-1.1, 0.45, 0.75, 180, 12, "clay-close");
            look(0, 0.75, -3, 0, 14, "clay-backs");
            GolemMob.Kind[] kinds = GolemMob.Kind.values();
            for (int i = 0; i < 6; i++) {
                int k = i;
                // The second of each is half dead, and so cracked.
                stand(server(p -> GolemMob.send(p.level(), new Vec3((k - 2.5) * 2.2, FLOOR, Z + 20), kinds[k / 2], new int[] {0, 5, 3, 11, 1, 13}[k], -1, k % 2 == 0 ? 40 : 12, 40)));
            }
            look(0, 1.7, 26.5, 180, 4, "clay-giants");
            run("gamemode creative @a");
            world.getServer().runOnServer(s -> {
                var inventory = s.getPlayerList().getPlayers().getFirst().getInventory();
                for (int i = 0; i <= n; i++) inventory.setItem(i < 9 ? i : i + 9, CompanionItem.stack(new Rider("Pip" + i, i == n ? -1 : i, -1, Rider.MAX_HEALTH)));
            });
            tp(20, FLOOR, Z, 180, 20);
            game.waitTicks(10);
            game.takeScreenshot("clay-hand");
            run("gamemode survival @a");
            game.waitTicks(3);
            game.setScreen(() -> new net.minecraft.client.gui.screens.inventory.InventoryScreen(net.minecraft.client.Minecraft.getInstance().player));
            game.waitTicks(10);
            game.takeScreenshot("clay-slots");
            game.setScreen(() -> null);
            run("gamemode spectator @a");
            pack();
        }
        Clayfolk.LOG.info("Clay client test passed");
    }

    /** Every colour is told apart, everybody is all clay, and no two hands made the same one. */
    private void skins() {
        List<int[]> all = new ArrayList<>();
        for (int f = -1; f < Faction.values().length; f++) {
            int faction = f;
            int[] skin = game.computeOnClient(mc -> ClaySkins.body(faction, 0, false));
            check(all.stream().noneMatch(x -> Arrays.equals(x, skin)), "two factions look the same: " + f);
            // Player skins leave the corners free. Nothing else may be bare, and nothing half clear.
            check(Arrays.stream(skin).allMatch(p -> p == 0 || p >>> 24 == 255) && Arrays.stream(skin).filter(p -> p != 0).count() == 8 * 8 * 6 + 2 * (8 * 12 + 8 * 4 + 4 * 12) + 4 * 2 * (4 * 12 + 4 * 4 + 4 * 12), "holes in the clay");
            all.add(skin);
        }
        int[] other = game.computeOnClient(mc -> ClaySkins.body(-1, 1, false));
        check(!Arrays.equals(all.getFirst(), other), "all look the same");
    }

    /** With another clay texture they are made of that. */
    private void pack() {
        int[] before = game.computeOnClient(mc -> ClaySkins.body(3, 0, false));
        String name = "file/striped-clay";
        game.runOnClient(mc -> {
            try (NativeImage image = new NativeImage(32, 32, false)) {
                Path dir = mc.getResourcePackDirectory().resolve("striped-clay"), at = dir.resolve("assets/minecraft/textures/block");
                Files.createDirectories(at);
                var format = net.minecraft.SharedConstants.getCurrentVersion().packVersion(net.minecraft.server.packs.PackType.CLIENT_RESOURCES);
                Files.writeString(dir.resolve("pack.mcmeta"), "{\"pack\":{\"description\":\"Striped\",\"min_format\":" + format.major() + ",\"max_format\":" + format.major() + "}}");
                for (int y = 0; y < 32; y++) image.fillRect(0, y, 32, 1, y / 4 % 2 == 0 ? 0xFFC0C0C0 : 0xFF707070);
                image.writeToFile(at.resolve("clay.png"));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            mc.getResourcePackRepository().reload();
            check(mc.getResourcePackRepository().addPack(name), "the pack was not found");
        });
        reload();
        int[] after = game.computeOnClient(mc -> ClaySkins.body(3, 0, false));
        check(!Arrays.equals(before, after), "they keep the old clay");
        look(0, 0.75, 2.1, 180, 16, "clay-other-pack");
        game.runOnClient(mc -> mc.getResourcePackRepository().removePack(name));
        reload();
        int[] again = game.computeOnClient(mc -> ClaySkins.body(3, 0, false));
        check(Arrays.equals(before, again), "they do not turn back");
    }

    private void reload() {
        var done = game.computeOnClient(net.minecraft.client.Minecraft::reloadResourcePacks);
        for (int i = 0; i < 400 && !done.isDone(); i++) game.waitTicks(5);
        done.join();
        game.waitFor(mc -> mc.gui.overlay() == null, 400);
    }

    private void look(double x, double y, double z, float yaw, float pitch, String name) {
        tp(x, FLOOR + y - EYES, Z + z, yaw, pitch);
        game.waitTicks(15);
        world.getConnection().waitForChunksRender();
        picture(name);
    }

    private void stand(Mob m) {
        world.getServer().runOnServer(s -> {
            m.setNoAi(true);
            m.setPersistenceRequired();
            m.setYRot(0);
            m.setYBodyRot(0);
            m.setYHeadRot(0);
        });
    }
}

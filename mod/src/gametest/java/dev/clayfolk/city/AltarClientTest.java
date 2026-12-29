package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.folk.AltarEntity;
import dev.clayfolk.folk.CompanionItem;
import dev.clayfolk.folk.EarBlock;
import dev.clayfolk.folk.FolkContent;
import dev.clayfolk.folk.Rider;
import dev.clayfolk.folk.SoldierMob;
import dev.clayfolk.test.Play;
import java.util.Locale;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** A great city with an altar, a stranger and then a friend at it, and pictures of what is made there. */
public final class AltarClientTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext game) {
        if (!Play.wanted(getClass())) return;
        try (TestSingleplayerContext world = game.worldBuilder().create()) {
            game.getInput().resizeWindow(1600, 900);
            var server = world.getServer();
            server.runCommand("gamerule send_command_feedback false");
            server.runCommand("time set 2000");
            server.runCommand("gamemode spectator @a");
            Play.awaitCamps(game, server);
            server.runCommand("execute as @p run clayfolk goto");
            until(game, 200, () -> server.computeOnServer(s -> !Clayfolk.cities().places().isEmpty()), "a camp");
            Site site = server.computeOnServer(s -> Clayfolk.cities().places().getFirst());
            BlockPos c = site.center;
            String here = "execute positioned " + c.getX() + " " + c.getY() + " " + c.getZ() + " run clayfolk ";
            server.runCommand(here + "grow 3");
            server.runCommand("tp @a " + c.getX() + " " + (c.getY() + 12) + " " + c.getZ() + " 0 80");
            until(game, 300, () -> city(world, site) != null && city(world, site).great(), "a great city");
            server.runCommand(here + "wonder library");
            until(game, 800, () -> server.computeOnServer(s -> Clayfolk.cities().altarOf(site, Marvel.LIBRARY) != null), "an altar");
            BlockPos altar = server.computeOnServer(s -> Clayfolk.cities().altarOf(site, Marvel.LIBRARY));
            Site.Building library = server.computeOnServer(s -> Wonders.of(site, Marvel.LIBRARY));

            // A stranger with the right things in their hands.
            server.runCommand("gamemode survival @a");
            server.runCommand("effect give @a minecraft:resistance 100 4 true");
            stand(server, altar, library);
            game.waitTicks(20);
            server.runCommand("give @p clay 8");
            int kept = use(world, altar, Items.CLAY);
            if (kept != 8) throw new AssertionError("they took clay from a stranger");
            until(game, 60, () -> server.computeOnServer(s -> !s.overworld().getEntitiesOfClass(SoldierMob.class, new net.minecraft.world.phys.AABB(altar).inflate(60), SoldierMob::isFighting).isEmpty()), "someone chased them off");
            game.takeScreenshot("altar-stranger");

            // A friend.
            server.runOnServer(s -> {
                var p = s.getPlayerList().getPlayers().getFirst();
                for (int i = 0; i < 12; i++) Clayfolk.cities().deed(p, site.city, "gift", 40);
            });
            until(game, 100, () -> server.computeOnServer(s -> {
                var r = Clayfolk.cities().seen().cities().get(site.city).relations().get(s.getPlayerList().getPlayers().getFirst().getStringUUID());
                return r != null && r.trust() >= Altars.TRUST;
            }), "they trust the player");
            if (use(world, altar, Items.CLAY) != 4) throw new AssertionError("they did not take the clay");
            server.runCommand("give @p book 4");
            use(world, altar, Items.BOOK);
            AltarEntity[] found = new AltarEntity[1];
            server.runOnServer(s -> found[0] = (AltarEntity) s.overworld().getBlockEntity(altar));
            if (!found[0].making()) throw new AssertionError("nothing is being made");
            server.runCommand("gamemode spectator @a");
            look(game, world, altar, library, 2.6, "altar-tablet");
            server.runCommand("gamemode creative @a");
            stand(server, altar, library);
            // Seen from outside, over the altar.
            game.computeOnClient(mc -> {
                mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
                return null;
            });
            game.getInput().pressKey(o -> o.keyToggleGui);
            game.waitTicks(20);
            world.getConnection().waitForChunksRender();
            game.takeScreenshot("altar-player");
            game.computeOnClient(mc -> {
                mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
                return null;
            });
            game.getInput().pressKey(o -> o.keyToggleGui);
            server.runOnServer(s -> found[0].hurry());
            server.runOnServer(s -> {
                var p = s.getPlayerList().getPlayers().getFirst();
                Clayfolk.cities().altar(p, found[0], ItemStack.EMPTY);
                if (!p.getInventory().contains(i -> i.is(FolkContent.MEMORY_TABLET))) throw new AssertionError("no tablet");
            });

            // The city makes its own there, with its avatar beside it.
            server.runCommand("gamemode spectator @a");
            server.runCommand("clear @a");
            server.runCommand("execute as @p at @s run clayfolk giant shape");
            until(game, 200, () -> statue(world, site) != null, "a statue");
            Site.Building statue = statue(world, site);
            double off = Math.hypot(statue.corner.getX() - altar.getX(), statue.corner.getZ() - altar.getZ());
            if (off > 14) throw new AssertionError("the avatar stands " + off + " blocks from the altar");
            server.runCommand("clayfolk skip 6");
            server.runOnServer(s -> Clayfolk.cities().offer(s.getPlayerList().getPlayers().getFirst(), c, new ItemStack(Items.BOOK, 8)));
            server.runOnServer(s -> Clayfolk.cities().offer(s.getPlayerList().getPlayers().getFirst(), c, new ItemStack(Items.CLAY, 64)));
            for (int day = 0; city(world, site).tools().altar().making() != Marvel.LIBRARY; day++) {
                if (day > 20) throw new AssertionError("they never made one: " + city(world, site).tools().altar());
                server.runCommand("clayfolk skip 1");
                game.waitTicks(20);
            }
            until(game, 200, () -> statue(world, site) == null || statue(world, site).done > 32, "half a statue");
            server.runCommand("time set 3000");
            look(game, world, altar, library, 5.5, "altar-city");

            // They have some from elsewhere.
            server.runCommand(here + "craft bell");
            server.runCommand(here + "craft colosseum");
            until(game, 100, () -> city(world, site).tools().altar().have().contains(Marvel.BELL), "they have an ear");
            server.runOnServer(s -> Clayfolk.cities().showCard(s.getPlayerList().getPlayers().getFirst(), c));
            game.waitTicks(10);
            int[] on = game.computeOnClient(mc -> new int[] {(mc.getWindow().getGuiScaledWidth() / 2 + 95) * mc.getWindow().getGuiScale(), (mc.getWindow().getGuiScaledHeight() / 2 + 91) * mc.getWindow().getGuiScale()});
            game.getInput().setCursorPos(on[0], on[1]);
            game.waitTicks(5);
            game.takeScreenshot("altar-screen");
            game.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE);

            // All that is made there, side by side, high up where nobody is in the way.
            BlockPos up = new BlockPos(c.getX(), c.getY() + 60, c.getZ());
            server.runOnServer(s -> {
                var level = s.overworld();
                for (int x = -5; x <= 5; x++) for (int z = -5; z <= 2; z++) level.setBlock(up.offset(x, 0, z), Blocks.SMOOTH_STONE.defaultBlockState(), Block.UPDATE_ALL);
                for (int x = -5; x <= 5; x++) for (int y = 1; y < 4; y++) level.setBlock(up.offset(x, y, 2), Blocks.STONE_BRICKS.defaultBlockState(), Block.UPDATE_ALL);
                level.setBlock(up.offset(2, 2, 1), FolkContent.EAR.defaultBlockState().setValue(EarBlock.FACING, Direction.NORTH), Block.UPDATE_ALL);
                level.setBlock(up.offset(1, 1, 0), FolkContent.LUMP.defaultBlockState(), Block.UPDATE_ALL);
                level.setBlock(up.offset(1, 1, 1), Blocks.CHEST.defaultBlockState(), Block.UPDATE_ALL);
                level.setBlock(up.offset(-2, 1, 0), FolkContent.ALTAR.defaultBlockState(), Block.UPDATE_ALL);
                if (level.getBlockEntity(up.offset(-2, 1, 0)) instanceof AltarEntity a) {
                    a.set(-9, Marvel.COLOSSEUM);
                    a.show(true);
                }
                var nobody = java.util.UUID.randomUUID();
                for (boolean champion : new boolean[] {false, true}) {
                    SoldierMob m = SoldierMob.companion(level, Vec3.atBottomCenterOf(up.offset(champion ? -1 : 0, 1, -1)), new Rider(champion ? "Champion" : "Pip", 1, -1, 10, champion), nobody);
                    m.setNoAi(true);
                    m.setYRot(180);
                    m.setYBodyRot(180);
                    m.setYHeadRot(180);
                }
            });
            server.runCommand("clear @a");
            server.runCommand("give @p clayfolk:listening_ear");
            server.runCommand("give @p clayfolk:waking_lump");
            server.runCommand("give @p clayfolk:champion_clay");
            server.runCommand("give @p clayfolk:memory_tablet");
            server.runCommand(String.format(Locale.ROOT, "tp @a %.1f %.1f %.1f 0 24", up.getX() + 0.5, up.getY() + 1.3, up.getZ() - 2.6));
            game.waitTicks(40);
            world.getConnection().waitForChunksRender();
            game.takeScreenshot("altar-things");
        }
        Clayfolk.LOG.info("Altar client test passed");
    }

    /** Next to it, on the side away from the wonder. */
    private static void stand(net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext server, BlockPos altar, Site.Building b) {
        Vec3 out = away(altar, b).scale(1.6).add(Vec3.atBottomCenterOf(altar));
        double y = server.computeOnServer(s -> (double) Ground.top(s.overworld(), (int) Math.floor(out.x), (int) Math.floor(out.z)));
        Vec3 d = Vec3.atCenterOf(altar).subtract(out);
        server.runCommand(String.format(Locale.ROOT, "tp @a %.2f %.2f %.2f %.1f 40", out.x, y, out.z, Math.toDegrees(Math.atan2(d.z, d.x)) - 90));
    }

    private static Vec3 away(BlockPos altar, Site.Building b) {
        Vec3 mid = Vec3.atLowerCornerOf(b.corner).add(b.blueprint().blocksX(b.turns) / 2.0, 0, b.blueprint().blocksZ(b.turns) / 2.0);
        return Vec3.atBottomCenterOf(altar).subtract(mid).multiply(1, 0, 1).normalize();
    }

    /** Uses what they have of that on it through the block itself, as the game would. Returns how many are left. */
    private static int use(TestSingleplayerContext world, BlockPos altar, net.minecraft.world.item.Item what) {
        return world.getServer().computeOnServer(s -> {
            var p = s.getPlayerList().getPlayers().getFirst();
            int at = p.getInventory().findSlotMatchingItem(new ItemStack(what));
            ItemStack stack = p.getInventory().getItem(at);
            p.getInventory().setItem(at, ItemStack.EMPTY);
            p.setItemInHand(InteractionHand.MAIN_HAND, stack);
            p.gameMode.useItemOn(p, p.level(), stack, InteractionHand.MAIN_HAND, new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(altar), Direction.UP, altar, false));
            return p.getMainHandItem().getCount();
        });
    }

    private static Site.Building statue(TestSingleplayerContext world, Site site) {
        return world.getServer().computeOnServer(s -> site.buildings.stream().filter(b -> b.plan.equals(Builder.STATUE)).findFirst().orElse(null));
    }

    private static CoreView.City city(TestSingleplayerContext world, Site site) {
        return world.getServer().computeOnServer(s -> Clayfolk.cities().seen().cities().get(site.city));
    }

    private static void until(ClientGameTestContext game, int tries, java.util.function.BooleanSupplier ok, String what) {
        for (int i = 0; !ok.getAsBoolean(); i++) {
            if (i > tries) throw new AssertionError("never happened: " + what);
            game.waitTicks(5);
        }
    }

    private static void look(ClientGameTestContext game, TestSingleplayerContext world, BlockPos altar, Site.Building b, double from, String name) {
        Vec3 mid = Vec3.atCenterOf(altar).add(0, from > 5 ? 2 : 0.2, 0), dir = away(altar, b).yRot(0.5f), eye = mid.add(dir.scale(from)).add(0, from * 0.45, 0), d = mid.subtract(eye);
        world.getServer().runCommand(String.format(Locale.ROOT, "tp @a %.2f %.2f %.2f %.1f %.1f", eye.x, eye.y - 1.62, eye.z,
                Math.toDegrees(Math.atan2(d.z, d.x)) - 90, -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z)))));
        game.waitTicks(30);
        world.getConnection().waitForChunksRender();
        game.getInput().pressKey(o -> o.keyToggleGui);
        game.waitTicks(2);
        game.takeScreenshot(name);
        game.getInput().pressKey(o -> o.keyToggleGui);
        game.waitTicks(1);
    }
}

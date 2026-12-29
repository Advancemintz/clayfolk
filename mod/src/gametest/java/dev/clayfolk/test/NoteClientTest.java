package dev.clayfolk.test;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.city.CoreView;
import dev.clayfolk.city.Faction;
import dev.clayfolk.client.NoteScreen;
import dev.clayfolk.folk.CompanionItem;
import dev.clayfolk.folk.FolkContent;
import dev.clayfolk.folk.Note;
import dev.clayfolk.folk.NoteItem;
import dev.clayfolk.folk.Rider;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Makes friends with a camp until somebody there learns to write, and reads what a companion thinks of it. */
public final class NoteClientTest extends Play {
    @Override
    public void runTest(ClientGameTestContext context) {
        if (!wanted(getClass())) return;
        game = context;
        try (TestSingleplayerContext w = game.worldBuilder().create()) {
            world = w;
            game.getInput().resizeWindow(1600, 900);
            world.getConnection().waitForChunksRender();
            run("time set 1000");
            run("gamerule spawn_mobs false");
            awaitCamps(game, world.getServer());
            run("execute as @p run clayfolk goto");
            waitFor(300, () -> cities(c -> !c.places().isEmpty()), "a camp appeared");
            run("clayfolk skip 5");
            BlockPos fire = center();
            tp(fire.getX() - 4, fire.getY(), fire.getZ() + 1.5, -110, 25);
            int city = cities(c -> c.cityAt(fire));
            for (int i = 0; i < 6; i++) {
                server(p -> Clayfolk.cities().offer(p, fire, new ItemStack(Items.CLAY)));
                game.waitTicks(10);
            }
            server(p -> {
                p.setShiftKeyDown(true);
                Clayfolk.cities().offer(p, fire, new ItemStack(Items.CLAY, 64));
                p.setShiftKeyDown(false);
                return true;
            });
            waitFor(200, () -> trust(city) >= 60, "they were glad of the clay");
            game.waitTicks(60);
            check(!server(NoteClientTest::has), "a note from someone they have just met");
            run("clayfolk skip 8");
            game.waitTicks(100);
            check(!server(NoteClientTest::has), "a note from someone who has learned nothing");
            // It may have been in reach only now, or already.
            run("clayfolk skip 3");
            waitFor(500, () -> server(NoteClientTest::has), "somebody wrote");
            read("note-camp", city);
            Play.found(game, world.getServer(), "note");

            // Someone from the nearest rival looks at the same camp.
            run("clear @a");
            server(p -> {
                CoreView.Brief b = Clayfolk.cities().seen().all().stream().filter(x -> x.alive() && x.faction() != Clayfolk.cities().seen().all().get(city).faction()).findFirst().orElseThrow();
                p.getInventory().add(CompanionItem.stack(new Rider("Oldie", b.faction(), b.id(), Rider.MAX_HEALTH)));
                return true;
            });
            game.waitTicks(60);
            check(!server(NoteClientTest::has), "a companion who has learned nothing wrote");
            run("clayfolk skip 3");
            // The camp may well have written again too.
            waitFor(300, () -> server(p -> !notes(p).stream().filter(n -> n.writer().equals("Oldie")).toList().isEmpty()), "the companion wrote");
            server(p -> {
                for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
                    ItemStack s = p.getInventory().getItem(i);
                    if (s.is(FolkContent.NOTE) && !NoteItem.note(s).writer().equals("Oldie")) p.getInventory().setItem(i, ItemStack.EMPTY);
                }
                return true;
            });
            read("note-companion", -1);
            // A long one, from people whose colour is pale.
            game.runOnClient(mc -> NoteItem.reader.accept(new Note("Knead", Faction.WHITE.ordinal(), 7, List.of(new Note.Line("hello", List.of()), new Note.Line("we.army", List.of("Mudgehollow")),
                    new Note.Line("foe.fierce", List.of("Mudgehollow")), new Note.Line("you.guardian", List.of())))));
            game.waitTicks(3);
            game.takeScreenshot("note-long");
            game.setScreen(() -> null);
        }
        Clayfolk.LOG.info("Note client test passed");
    }

    private void read(String picture, int city) {
        server(p -> {
            for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
                ItemStack s = p.getInventory().getItem(i);
                if (!s.is(FolkContent.NOTE)) continue;
                ItemStack was = p.getInventory().getItem(0);
                p.getInventory().setItem(0, s);
                if (i != 0) p.getInventory().setItem(i, was);
                break;
            }
            return true;
        });
        game.waitTicks(5);
        game.takeScreenshot(picture + "-hand");
        press(1);
        waitFor(40, () -> game.computeOnClient(mc -> mc.gui.screen() instanceof NoteScreen s && !s.note.lines().isEmpty() && (city < 0 || s.note.city() == city)), "the note was shown");
        List<String> text = game.computeOnClient(mc -> ((NoteScreen) mc.gui.screen()).note.lines().stream().map(l -> l.text().getString()).toList());
        Clayfolk.LOG.info("Note: {}", text);
        game.waitTicks(3);
        game.takeScreenshot(picture);
        game.setScreen(() -> null);
        game.waitTicks(5);
    }

    private int trust(int city) {
        return server(p -> {
            CoreView.City c = Clayfolk.cities().seen().cities().get(city);
            CoreView.Relation r = c == null ? null : c.relations().get(p.getStringUUID());
            return r == null ? 0 : r.trust();
        });
    }

    private static boolean has(ServerPlayer p) {
        return !notes(p).isEmpty();
    }

    private static List<Note> notes(ServerPlayer p) {
        return java.util.stream.IntStream.range(0, p.getInventory().getContainerSize()).mapToObj(p.getInventory()::getItem).filter(s -> s.is(FolkContent.NOTE)).map(NoteItem::note).toList();
    }
}

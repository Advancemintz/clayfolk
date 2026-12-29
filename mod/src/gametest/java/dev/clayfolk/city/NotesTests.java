package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.folk.FolkContent;
import dev.clayfolk.folk.Found;
import dev.clayfolk.folk.SoldierMob;
import dev.clayfolk.test.Steps;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.phys.Vec3;

/** The field notebook: it says what its reader has seen, and no more. */
public final class NotesTests {
    private static String read(ServerPlayer p) {
        return String.join("\n--\n", pages(Notes.write(p)));
    }

    private static List<String> pages(WrittenBookContent book) {
        return book.pages().stream().map(x -> x.raw().getString()).toList();
    }

    private static String text(String name) {
        return Component.translatable("notebook.clayfolk." + name).getString();
    }

    @GameTest
    public void everythingHasWords(GameTestHelper test) {
        java.util.List<String> all = new java.util.ArrayList<>(List.of("title", "about", "nothing", "met", "stage.gone", "mood.unknown", "mood.friend", "mood.avoid", "mood.study", "mood.trade", "mood.drive_off", "mood.kill", "mood.appease", "chapter.wonder"));
        for (int i = 0; i <= 5; i++) all.add("stage." + i);
        for (Notes.Chapter c : Notes.CHAPTERS) {
            all.add("chapter." + c.name());
            all.addAll(c.about());
        }
        for (Notes.Question q : Notes.QUESTIONS) all.add("why." + q.until());
        for (Critter k : Critter.values()) all.add("animal." + k.id());
        for (Marvel m : Marvel.values()) all.add("wonder." + m.id());
        for (SoldierMob.Role r : SoldierMob.Role.values()) if (r != SoldierMob.Role.STRAY && r != SoldierMob.Role.COMPANION && r != SoldierMob.Role.FOLK) all.add("role." + r.name().toLowerCase(java.util.Locale.ROOT));
        for (String s : all) test.assertTrue(Language.getInstance().has("notebook.clayfolk." + s), "no words for " + s);
        // What an advancement is for can be read about too.
        List<String> known = Notes.CHAPTERS.stream().flatMap(c -> c.about().stream()).toList();
        for (String s : FoundTests.NAMES) test.assertTrue(known.contains(s), "nowhere in the notebook: " + s);
        test.succeed();
    }

    @GameTest
    public void itTellsOnlyWhatWasSeen(GameTestHelper test) {
        ServerPlayer p = Steps.survivor(test);
        test.assertTrue(pages(Notes.write(p)).size() == 1 && read(p).contains(text("nothing")), "a new one says " + read(p));
        Found.mark(p, "smoke");
        test.assertTrue(read(p).contains(text("smoke")) && read(p).contains(text("why.person")) && !read(p).contains(text("nothing")), read(p));
        Found.mark(p, "person");
        test.assertTrue(!read(p).contains(text("why.person")) && read(p).contains(text("why.wave")) && !read(p).contains(text("golem")) && !read(p).contains(text("why.avatar")), read(p));
        // Never more than three questions, and whichever wonder it was answers that one.
        Found.mark(p, "city");
        for (String s : List.of("wave", "gift", "trade", "tree", "golem", "gate", "rider", "colour", "avatar", "letter")) Found.mark(p, s);
        test.assertTrue(read(p).contains(text("why.wonder")), read(p));
        Found.mark(p, "wonder.library");
        test.assertTrue(!read(p).contains(text("why.wonder")) && read(p).contains(text("why.history")), read(p));
        Steps.leave(p);
        test.succeed();
    }

    /** Everything at once still fits the pages. */
    @GameTest
    public void aFullOneIsNotTooLong(GameTestHelper test) {
        ServerPlayer p = Steps.survivor(test);
        Notes.CHAPTERS.forEach(c -> c.about().forEach(s -> Found.mark(p, s)));
        List<String> pages = pages(Notes.write(p));
        for (Notes.Chapter c : Notes.CHAPTERS) for (String s : c.about()) test.assertTrue(pages.stream().filter(x -> x.contains(text(s))).count() == 1, "not there once: " + s);
        for (String s : pages) test.assertTrue(s.length() < 260, "too long: " + s);
        test.assertTrue(pages.size() < 60, pages.size() + " pages");
        Steps.leave(p);
        test.succeed();
    }

    @GameTest
    public void whatTheyThinkOfYou(GameTestHelper test) {
        test.assertTrue(Notes.mood(null).equals("unknown"), "strangers");
        test.assertTrue(Notes.mood(new CoreView.Relation("study", "unknown", 5, 0, 0)).equals("study"), "watched");
        test.assertTrue(Notes.mood(new CoreView.Relation("trade", "feeder", 60, 0, 0)).equals("friend"), "a friend");
        test.succeed();
    }

    @GameTest
    public void itIsMadeAndOpened(GameTestHelper test) {
        ServerPlayer p = Steps.survivor(test);
        var level = test.getLevel();
        var in = CraftingInput.of(2, 1, List.of(new ItemStack(Items.CLAY_BALL), new ItemStack(Items.BOOK)));
        var recipe = level.getServer().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, in, level);
        test.assertTrue(recipe.isPresent() && recipe.get().value().assemble(in).is(FolkContent.NOTEBOOK), "no recipe");
        ItemStack book = new ItemStack(FolkContent.NOTEBOOK);
        String name = book.getHoverName().getString();
        p.setItemInHand(InteractionHand.MAIN_HAND, book);
        Found.mark(p, "smoke");
        book.use(level, p, InteractionHand.MAIN_HAND);
        WrittenBookContent in1 = book.get(DataComponents.WRITTEN_BOOK_CONTENT);
        test.assertTrue(in1 != null && pages(in1).stream().anyMatch(x -> x.contains(text("smoke"))), "nothing in it");
        test.assertTrue(book.getHoverName().getString().equals(name), "it is called " + book.getHoverName().getString());
        // In other hands it is someone else's.
        ServerPlayer o = Steps.survivor(test);
        o.setItemInHand(InteractionHand.MAIN_HAND, book);
        book.use(level, o, InteractionHand.MAIN_HAND);
        test.assertTrue(pages(book.get(DataComponents.WRITTEN_BOOK_CONTENT)).size() == 1, "they read what they never saw");
        Steps.leave(p);
        Steps.leave(o);
        test.succeed();
    }

    /** A real city gets its page, which changes with it. */
    @GameTest(maxTicks = 1600, skyAccess = true)
    public void aCityIsWrittenDown(GameTestHelper test) {
        Cities cities = Clayfolk.cities();
        if (Clayfolk.status() == null) {
            test.succeed();
            return;
        }
        ServerPlayer p = Steps.survivor(test);
        Steps.visit(test, p);
        test.onEachTick(() -> {
            p.setHealth(p.getMaxHealth());
            BlockPos camp = cities.nearestCamp(p.getX(), p.getZ(), 200);
            if (camp != null) p.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(camp));
        });
        test.succeedWhen(() -> {
            BlockPos camp = cities.nearestCamp(p.getX(), p.getZ(), 200);
            test.assertTrue(camp != null && !Notes.places(p).isEmpty(), "nothing written yet");
            Site s = cities.site(cities.cityAt(camp));
            Notes.Place x = Notes.places(p).stream().filter(n -> n.city() == s.city).findFirst().orElse(null);
            test.assertTrue(x != null && x.name().equals(s.name()) && x.x() == camp.getX() && x.z() == camp.getZ(), "it says " + x);
            test.assertTrue(read(p).contains(s.name()) && read(p).contains(text("stage." + x.stage())), read(p));
            int before = Notes.places(p).size();
            Notes.saw(p, s, null, 99);
            Notes.Place gone = Notes.places(p).stream().filter(n -> n.city() == s.city).findFirst().orElseThrow();
            test.assertTrue(Notes.places(p).size() == before && gone.stage() < 0 && gone.day() == x.day() && read(p).contains(text("stage.gone")), "no ruin: " + gone);
            Steps.leave(p);
        });
    }
}

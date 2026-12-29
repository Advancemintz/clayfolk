package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.folk.FolkContent;
import dev.clayfolk.folk.Found;
import dev.clayfolk.folk.GolemMob;
import dev.clayfolk.mini.MiniContent;
import dev.clayfolk.test.Steps;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** What players find out, and the advancements for it. */
public final class FoundTests {
    /** Every name that {@code Found.mark} is given somewhere. */
    static final Set<String> NAMES = Set.of("smoke", "person", "wave", "gift", "trade", "gate", "friend", "letter", "nosy", "note", "pouch", "stand", "colour", "tree", "rider", "brute", "golem", "avatar", "like", "hunted",
            "army", "city", "wonder.bell", "wonder.lighthouse", "wonder.colosseum", "wonder.library", "history", "small", "guest", "stomp", "feast", "quiet", "empire", "wall.great", "side", "ranks", "heart", "made.bell", "made.lighthouse", "made.colosseum", "made.library");

    private static List<AdvancementHolder> all(GameTestHelper test) {
        return test.getLevel().getServer().getAdvancements().getAllAdvancements().stream().filter(a -> a.id().getNamespace().equals("clayfolk") && a.id().getPath().startsWith("clayfolk/")).toList();
    }

    private static boolean done(GameTestHelper test, ServerPlayer p, String name) {
        AdvancementHolder a = test.getLevel().getServer().getAdvancements().get(MiniContent.id("clayfolk/" + name));
        test.assertTrue(a != null, "no advancement " + name);
        return p.getAdvancements().getOrStartProgress(a).isDone();
    }

    /** All of them load, have words, and hang together. Everything that can be found is asked for by one. */
    @GameTest
    public void everyOneIsThere(GameTestHelper test) {
        var all = all(test);
        test.assertTrue(all.size() == 38, all.size() + " advancements");
        Set<String> asked = new TreeSet<>();
        for (AdvancementHolder a : all) {
            for (String part : List.of("title", "description")) {
                String key = "advancements.clayfolk." + a.id().getPath().substring(9) + "." + part;
                test.assertTrue(Language.getInstance().has(key), "no words for " + key);
            }
            test.assertTrue(a.value().parent().isPresent() != a.id().getPath().equals("clayfolk/root"), "nothing leads to " + a.id());
            a.value().criteria().values().forEach(c -> {
                if (c.triggerInstance() instanceof Found.Instance i) asked.add(i.what());
            });
        }
        test.assertTrue(asked.equals(new TreeSet<>(NAMES)), "asked for " + asked);
        test.succeed();
    }

    @GameTest
    public void whatIsFoundIsKept(GameTestHelper test) {
        ServerPlayer p = Steps.survivor(test);
        test.assertTrue(!Found.has(p, "gate") && !done(test, p, "gate"), "found before it was");
        Found.mark(p, "gate");
        test.assertTrue(Found.has(p, "gate") && done(test, p, "gate") && !done(test, p, "letter"), "not found");
        // One of four is enough to know what a wonder is, but not for having seen all.
        for (Marvel m : Marvel.values()) {
            test.assertTrue(!done(test, p, "wonders"), "all of them before the " + m);
            Found.mark(p, "wonder." + m.id());
            test.assertTrue(done(test, p, "wonder"), "a " + m + " is no wonder");
        }
        test.assertTrue(done(test, p, "wonders"), "not all of them");
        // As if the advancement were new to this version.
        AdvancementHolder gate = test.getLevel().getServer().getAdvancements().get(MiniContent.id("clayfolk/gate"));
        p.getAdvancements().revoke(gate, "gate");
        test.assertTrue(!done(test, p, "gate"), "still there");
        Found.joined(p);
        test.assertTrue(done(test, p, "gate"), "forgotten");
        Steps.leave(p);
        test.succeed();
    }

    @GameTest
    public void theyHaveToLook(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        ServerPlayer p = Steps.survivor(test);
        Vec3 at = Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(1, 2, 1))), there = Vec3.atCenterOf(test.absolutePos(new BlockPos(1, 3, 6)));
        p.teleportTo(at.x, at.y, at.z);
        p.lookAt(EntityAnchorArgument.Anchor.EYES, there);
        test.assertTrue(Sights.sees(p, there, 14, true), "it is right there");
        test.assertTrue(!Sights.sees(p, there, 3, true), "it is too far");
        for (int y = 1; y < 6; y++) for (int x = 0; x < 3; x++) test.setBlock(new BlockPos(x, y, 4), Blocks.STONE);
        test.assertTrue(!Sights.sees(p, there, 14, true) && Sights.sees(p, there, 14, false), "through a wall");
        p.lookAt(EntityAnchorArgument.Anchor.EYES, p.getEyePosition().add(0, 0, -5));
        test.assertTrue(!Sights.sees(p, there, 14, false), "behind them");
        Steps.leave(p);
        test.succeed();
    }

    /** Someone who walks up to a camp sees the smoke and the people, and is noticed for what they do. */
    @GameTest(maxTicks = 1600, skyAccess = true)
    public void aCampIsFound(GameTestHelper test) {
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
            Site s = camp == null ? null : cities.site(cities.cityAt(camp));
            if (s == null) return;
            // From one of them to the next, as they walk about.
            Vec3 who = cities.visible(s).values().stream().min(java.util.Comparator.comparingDouble(v -> v.distanceTo(p.position()))).orElse(null);
            p.lookAt(EntityAnchorArgument.Anchor.EYES, who == null || !Found.has(p, "smoke") ? Vec3.atCenterOf(camp).add(0, 4, 0) : who.add(0, 0.4, 0));
            if (Found.has(p, "person") && !Found.has(p, "gift")) cities.offer(p, camp, new ItemStack(net.minecraft.world.item.Items.CLAY, 1));
        });
        test.succeedWhen(() -> {
            for (String what : List.of("root", "person", "gift")) test.assertTrue(done(test, p, what), "not yet: " + what);
            test.assertTrue(!done(test, p, "friend") && !done(test, p, "trade"), "too much");
            Steps.leave(p);
        });
    }

    @GameTest
    public void anAvatarIsBeaten(GameTestHelper test) {
        ServerPlayer p = Steps.survivor(test);
        GolemMob m = FolkContent.AVATAR.create(test.getLevel(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        Vec3 at = Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(3, 2, 3)));
        m.setPos(at.x, at.y, at.z);
        test.getLevel().addFreshEntity(m);
        m.hurtServer(test.getLevel(), test.getLevel().damageSources().playerAttack(p), 10_000);
        test.assertTrue(!m.isAlive() && done(test, p, "victor"), "nobody noticed");
        p.getInventory().add(new ItemStack(FolkContent.COMPANION));
        p.inventoryMenu.broadcastChanges();
        test.succeedWhen(() -> {
            test.assertTrue(done(test, p, "pocket"), "nobody in the pocket");
            test.assertTrue(!done(test, p, "altar"), "that is not from an altar");
            Steps.leave(p);
        });
    }
}

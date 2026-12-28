package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.folk.FolkContent;
import dev.clayfolk.folk.Letter;
import dev.clayfolk.folk.LetterItem;
import dev.clayfolk.net.Packets;
import dev.clayfolk.test.Steps;
import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Letters, as the game sees them. What comes of them is tested in the core. */
public final class LetterTests {
    private static final Letter CLAY = new Letter(4, Letter.Kind.CLAY, new Letter.Place(1, 2, -50, 60), new Letter.Place(7, 2, 900, -30), new Letter.Place(-1, 0, 800, 70), 0, false);

    @GameTest
    public void aSealBreaksOnlyOnPurpose(GameTestHelper test) {
        FriendlyByteBuf b = new FriendlyByteBuf(Unpooled.buffer());
        Letter.STREAM_CODEC.encode(b, CLAY);
        test.assertTrue(Letter.STREAM_CODEC.decode(b).equals(CLAY), "changed on the way");
        var json = Letter.CODEC.encodeStart(com.mojang.serialization.JsonOps.INSTANCE, CLAY).getOrThrow();
        test.assertTrue(Letter.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, json).getOrThrow().equals(CLAY), "changed in store");
        for (String s : List.of("runner", "letter.given", "letter.way", "letter.sealed", "letter.wrong", "letter.back", "letter.read", "letter.yours", "letter.nosy", "letter.old", "letter.lost")) {
            test.assertTrue(Language.getInstance().has("message.clayfolk." + s), "no words for " + s);
        }
        ServerPlayer p = Steps.survivor(test);
        p.setItemInHand(InteractionHand.MAIN_HAND, LetterItem.stack(CLAY));
        p.getMainHandItem().use(test.getLevel(), p, InteractionHand.MAIN_HAND);
        test.assertTrue(LetterItem.letter(p.getMainHandItem()).equals(CLAY), "opened by accident");
        p.setShiftKeyDown(true);
        p.getMainHandItem().use(test.getLevel(), p, InteractionHand.MAIN_HAND);
        Letter now = LetterItem.letter(p.getMainHandItem());
        test.assertTrue(now.opened() && now.id() == 4 && now.about().equals(CLAY.about()), "not opened: " + now);
        Steps.leave(p);
        test.succeed();
    }

    @GameTest
    public void aRunnerPutsTheLetterAwayOnceItIsRead(GameTestHelper test) {
        for (int answer : new int[] {-1, 1}) {
            Trip t = new Trip(Trip.What.RUNNER, 3, 1, 6, 5000, 1000, 200, answer, false, new Vec3(10, 0, 20), new Vec3(110, 0, 20), 4, Map.of(), Cargo.NONE, List.of(7L));
            Trip read = Trip.read(Trip.write(List.of(t))).getFirst();
            test.assertTrue(read.pose(0, 5500).carry() == (answer < 0 ? Scene.Carry.LETTER : Scene.Carry.NONE), "wrong hands: " + read);
        }
        test.succeed();
    }

    /** They bring a letter over, and take it back once. A runner who is stopped drops theirs. */
    @GameTest(maxTicks = 2400, skyAccess = true)
    public void lettersReachTheirHands(GameTestHelper test) {
        Cities cities = Clayfolk.cities();
        if (Clayfolk.status() == null) {
            test.succeed();
            return;
        }
        ServerPlayer p = Steps.survivor(test);
        Steps.visit(test, p);
        // What has been done so far: 0 nothing, 1 asked, 2 given back, 3 a runner is out, 4 stopped them
        int[] step = {0};
        Letter[] had = {null};
        BlockPos[] fire = {null};
        test.onEachTick(() -> {
            p.setHealth(p.getMaxHealth());
            BlockPos camp = cities.nearestCamp(p.getX(), p.getZ(), 1000);
            if (step[0] == 0 && camp != null) {
                fire[0] = camp;
                cities.join(cities.cityAt(camp), 8); // too small to spare anyone
                if (cities.letter(p)) step[0] = 1;
            }
            // Nothing makes a pretend player pick things up.
            for (ItemEntity e : p.level().getEntitiesOfClass(ItemEntity.class, p.getBoundingBox().inflate(6), e -> e.getItem().is(FolkContent.LETTER))) {
                if (step[0] != 1) continue;
                had[0] = LetterItem.letter(e.getItem());
                e.discard();
                ItemStack letter = LetterItem.stack(had[0]), copy = letter.copy();
                test.assertTrue(cities.offer(p, fire[0], letter) && letter.isEmpty(), "they would not take their own letter");
                test.assertTrue(cities.offer(p, fire[0], copy) && copy.isEmpty(), "a copy was left");
                Letter other = new Letter(1, Letter.Kind.PEACE, new Letter.Place(90, 0, 0, 0), new Letter.Place(91, 1, 0, 0), Letter.Place.NONE, 0, false);
                ItemStack wrong = LetterItem.stack(other);
                test.assertTrue(cities.offer(p, fire[0], wrong) && !wrong.isEmpty(), "they took somebody else's letter");
                step[0] = cities.runner(p) ? 3 : 1;
            }
            if (step[0] != 3) return;
            for (var e : cities.envoys().entrySet()) {
                Trip t = e.getValue();
                if (t.what() != Trip.What.RUNNER || t.city() != had[0].from().city() || t.answer() >= 0) continue;
                p.teleportTo(e.getKey().x + 1, e.getKey().y, e.getKey().z);
                long who = t.party().getFirst();
                cities.touch(p, new Packets.Touch(t.city(), (int) (who >> 32), (int) who, true));
                var found = p.level().getEntitiesOfClass(ItemEntity.class, new AABB(e.getKey(), e.getKey()).inflate(6), i -> i.getItem().is(FolkContent.LETTER));
                if (found.isEmpty()) continue;
                Letter l = LetterItem.letter(found.getFirst().getItem());
                test.assertTrue(found.size() == 1 && l.from().equals(had[0].from()) && l.to().city() == t.about() && !l.opened(), "a strange letter " + l);
                step[0] = 4;
            }
        });
        test.succeedWhen(() -> {
            test.assertTrue(step[0] == 4, "only got to step " + step[0] + ": " + cities.describe());
            test.assertTrue(cities.trips().stream().noneMatch(t -> t.what() == Trip.What.RUNNER && t.city() == had[0].from().city()), "still running");
            test.assertTrue(had[0].from().city() == cities.cityAt(fire[0]) && had[0].to().city() != had[0].from().city() && had[0].id() > 0, "a strange letter " + had[0]);
            Steps.leave(p);
        });
    }
}

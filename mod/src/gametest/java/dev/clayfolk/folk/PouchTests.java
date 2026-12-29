package dev.clayfolk.folk;

import com.mojang.serialization.JsonOps;
import dev.clayfolk.test.Steps;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.Vec3;

/** A pouch and the five in it. */
public final class PouchTests {
    private static final Rider[] FIVE = {new Rider("Pip", -1, -1, 10), new Rider("Dab", 0, 3, 10, true), new Rider("Tuck", 1, 4, 7), new Rider("Nib", 2, 5, 10), new Rider("Loam", -1, -1, 10)};

    private static ItemStack pouch(Rider... in) {
        ItemStack stack = new ItemStack(FolkContent.POUCH);
        for (Rider r : in) PouchItem.add(stack, r);
        return stack;
    }

    private static List<String> names(ItemStack pouch) {
        return PouchItem.riders(pouch).stream().map(Rider::name).sorted().toList();
    }

    private static List<SoldierMob> out(ServerPlayer p) {
        return p.level().getEntitiesOfClass(SoldierMob.class, p.getBoundingBox().inflate(24), m -> p.getUUID().equals(m.owner) && !m.isRemoved());
    }

    /** Someone to carry it, on a floor of their own. */
    private static ServerPlayer carrier(GameTestHelper test, ItemStack pouch) {
        for (int x = 0; x < 8; x++) for (int z = 0; z < 8; z++) test.setBlock(x, 1, z, Blocks.STONE);
        ServerPlayer p = Steps.survivor(test);
        Vec3 at = test.absoluteVec(new Vec3(4, 2, 4));
        p.teleportTo(at.x, at.y, at.z);
        p.setItemInHand(InteractionHand.MAIN_HAND, pouch);
        return p;
    }

    @GameTest
    public void itHoldsFive(GameTestHelper test) {
        ItemStack stack = pouch(FIVE);
        test.assertTrue(PouchItem.riders(stack).equals(List.of(FIVE)), "not the five of them");
        test.assertTrue(!PouchItem.add(stack, FIVE[0]) && PouchItem.riders(stack).size() == 5, "a sixth");
        var codec = FolkContent.POUCH_DATA.codec();
        test.assertTrue(codec.parse(JsonOps.INSTANCE, codec.encodeStart(JsonOps.INSTANCE, List.of(FIVE)).getOrThrow()).getOrThrow().equals(List.of(FIVE)), "changed in store");
        FriendlyByteBuf b = new FriendlyByteBuf(Unpooled.buffer());
        Rider.LIST_CODEC.encode(b, List.of(FIVE));
        test.assertTrue(Rider.LIST_CODEC.decode(b).equals(List.of(FIVE)), "changed on the way");
        test.assertTrue(CompanionItem.rider(PouchItem.last(stack)).equals(FIVE[4]) && PouchItem.riders(stack).size() == 4, "the last one in is not the first out");
        ItemStack empty = new ItemStack(FolkContent.POUCH);
        test.assertTrue(PouchItem.riders(empty).isEmpty() && PouchItem.last(empty).isEmpty(), "someone in a new one");
        for (String s : List.of("item.clayfolk.pouch", "tooltip.clayfolk.pouch", "tooltip.clayfolk.pouch.hurt", "message.clayfolk.pouch.empty", "message.clayfolk.pouch.hurt")) test.assertTrue(Language.getInstance().has(s), "no words for " + s);
        test.succeed();
    }

    /** With a companion, with clay, and crouching. */
    @GameTest
    public void whatTheOtherHandDoes(GameTestHelper test) {
        ServerPlayer p = carrier(test, pouch(FIVE[0], new Rider("Coil", 1, 4, 0)));
        ServerLevel level = test.getLevel();
        p.setItemInHand(InteractionHand.OFF_HAND, CompanionItem.stack(FIVE[1]));
        p.getMainHandItem().use(level, p, InteractionHand.MAIN_HAND);
        test.assertTrue(p.getOffhandItem().isEmpty() && names(p.getMainHandItem()).equals(List.of("Coil", "Dab", "Pip")), "in it are " + names(p.getMainHandItem()));
        p.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.CLAY_BALL, 2));
        p.getMainHandItem().use(level, p, InteractionHand.MAIN_HAND);
        test.assertTrue(p.getOffhandItem().getCount() == 1 && PouchItem.riders(p.getMainHandItem()).stream().allMatch(r -> r.health() >= 5), "the clay did not help");
        p.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        p.setShiftKeyDown(true);
        p.getMainHandItem().use(level, p, InteractionHand.MAIN_HAND);
        test.assertTrue(names(p.getMainHandItem()).equals(List.of("Coil", "Pip")) && p.getInventory().contains(s -> s.is(FolkContent.COMPANION) && CompanionItem.rider(s).equals(FIVE[1])), "nobody got out");
        Steps.leave(p);
        test.succeed();
    }

    /** All who are awake fly, land, and climb back in. */
    @GameTest(maxTicks = 600)
    public void thrownAndBack(GameTestHelper test) {
        Rider asleep = new Rider("Coil", 1, 4, 0);
        ServerPlayer p = carrier(test, pouch(FIVE[0], FIVE[1], asleep, FIVE[3], FIVE[4]));
        p.setXRot(60);
        ItemStack stack = p.getMainHandItem();
        ((PouchItem) FolkContent.POUCH).releaseUsing(stack, test.getLevel(), p, stack.getUseDuration(p) - 5);
        test.assertTrue(PouchItem.riders(stack).equals(List.of(asleep)), "left behind: " + names(stack));
        int[] most = {0};
        test.onEachTick(() -> p.setOnGround(true)); // nobody sends this player's movements
        test.onEachTick(() -> most[0] = Math.max(most[0], out(p).size()));
        test.succeedWhen(() -> {
            test.assertTrue(most[0] >= 2, "only " + most[0] + " landed");
            test.assertTrue(names(p.getMainHandItem()).equals(List.of("Coil", "Dab", "Loam", "Nib", "Pip")), "back are " + names(p.getMainHandItem()) + ", out are " + out(p));
            test.assertTrue(PouchItem.riders(p.getMainHandItem()).stream().filter(Rider::champion).map(Rider::name).toList().equals(List.of("Dab")), "the champion is not one any more");
            test.assertTrue(!p.getInventory().contains(s -> s.is(FolkContent.COMPANION)) && out(p).isEmpty(), "some of them twice");
            Steps.leave(p);
        });
    }

    /** They come out for a monster, all but the badly hurt, and go for it. */
    @GameTest(maxTicks = 900)
    public void theyDefendTheirGiant(GameTestHelper test) {
        Rider weak = new Rider("Coil", 1, 4, 2);
        ServerPlayer p = carrier(test, pouch(FIVE[0], FIVE[1], weak, FIVE[3]));
        Zombie z = EntityTypes.ZOMBIE.create(test.getLevel(), net.minecraft.world.entity.EntitySpawnReason.MOB_SUMMONED);
        z.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET)); // for the sun
        Vec3 at = test.absoluteVec(new Vec3(6, 2, 4));
        z.snapTo(at.x, at.y, at.z);
        test.getLevel().addFreshEntity(z);
        test.runAfterDelay(80, () -> { // nobody can be hurt right after joining
            p.setHealth(p.getMaxHealth());
            test.assertTrue(p.hurtServer(test.getLevel(), test.getLevel().damageSources().mobAttack(z), 1) || !out(p).isEmpty(), "the player was not hurt");
        });
        boolean[] seen = {false};
        test.onEachTick(() -> {
            p.setHealth(p.getMaxHealth());
            p.setOnGround(true);
            List<SoldierMob> all = out(p);
            if (all.isEmpty()) return;
            seen[0] = true;
            test.assertTrue(all.stream().noneMatch(m -> m.rider().name().equals("Coil")), "one that can hardly stand came out");
        });
        test.succeedWhen(() -> {
            test.assertTrue(seen[0], "nobody came out");
            test.assertTrue(!z.isAlive(), "it still lives");
            test.assertTrue(out(p).isEmpty(), "still out are " + out(p));
            Steps.leave(p);
        });
    }

    /** Nobody jumps out against their own colour, their own giant or another companion. */
    @GameTest
    public void neverAgainstTheirOwn(GameTestHelper test) {
        ServerPlayer p = carrier(test, pouch(FIVE[1]));
        SoldierMob own = SoldierMob.send(test.getLevel(), p.position().add(2, 0, 0), SoldierMob.Role.GUARD, 0, 3, false);
        SoldierMob mate = SoldierMob.companion(test.getLevel(), p.position().add(-2, 0, 0), FIVE[2], p.getUUID());
        PouchItem.defend(p, own);
        PouchItem.defend(p, mate);
        PouchItem.defend(p, p);
        test.assertTrue(PouchItem.riders(p.getMainHandItem()).size() == 1, "it fights its friends");
        SoldierMob other = SoldierMob.send(test.getLevel(), p.position().add(2, 0, 2), SoldierMob.Role.GUARD, 1, 4, false);
        PouchItem.defend(p, other);
        test.assertTrue(PouchItem.riders(p.getMainHandItem()).isEmpty(), "it does not fight others");
        out(p).forEach(SoldierMob::discard);
        own.discard();
        other.discard();
        Steps.leave(p);
        test.succeed();
    }

    /** Outside when the world is closed, it still knows what it is and where it belongs. One from before that was saved is told by its size. */
    @GameTest
    public void aChampionStaysOne(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        SoldierMob m = SoldierMob.companion(level, test.absoluteVec(new Vec3(2, 2, 2)), FIVE[1], java.util.UUID.randomUUID());
        m.pouched = true;
        TagValueOutput tag = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
        m.saveWithoutId(tag);
        var saved = tag.buildResult();
        for (boolean old : new boolean[] {false, true}) {
            if (old) {
                saved.remove("champion");
                saved.remove("pouched");
            }
            SoldierMob again = FolkContent.SOLDIER.create(level, net.minecraft.world.entity.EntitySpawnReason.LOAD);
            again.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), saved));
            test.assertTrue(again.rider().equals(FIVE[1]) && again.pouched == !old, (old ? "an old one is " : "it is ") + again.rider() + " " + again.pouched);
        }
        m.discard();
        SoldierMob plain = SoldierMob.companion(level, test.absoluteVec(new Vec3(2, 2, 2)), FIVE[0], java.util.UUID.randomUUID());
        TagValueOutput other = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
        plain.saveWithoutId(other);
        var tagged = other.buildResult();
        tagged.remove("champion");
        SoldierMob again = FolkContent.SOLDIER.create(level, net.minecraft.world.entity.EntitySpawnReason.LOAD);
        again.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), tagged));
        test.assertTrue(!again.rider().champion(), "anyone is a champion now");
        plain.discard();
        test.succeed();
    }

    @GameTest
    public void aLostPouchLosesNobody(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        Vec3 at = test.absoluteVec(new Vec3(3, 2, 3));
        ItemEntity e = new ItemEntity(level, at.x, at.y, at.z, pouch(FIVE));
        level.addFreshEntity(e);
        e.getItem().onDestroyed(e);
        List<String> left = new ArrayList<>();
        for (ItemEntity i : level.getEntitiesOfClass(ItemEntity.class, e.getBoundingBox().inflate(3), i -> i.getItem().is(FolkContent.COMPANION))) {
            left.add(CompanionItem.rider(i.getItem()).name());
            i.discard();
        }
        e.discard();
        test.assertTrue(left.stream().sorted().toList().equals(List.of("Dab", "Loam", "Nib", "Pip", "Tuck")), "left are " + left);
        test.succeed();
    }
}

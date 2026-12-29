package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.folk.AltarEntity;
import dev.clayfolk.folk.CompanionItem;
import dev.clayfolk.folk.EarBlock;
import dev.clayfolk.folk.FolkContent;
import dev.clayfolk.folk.Found;
import dev.clayfolk.folk.LumpBlock;
import dev.clayfolk.folk.Rider;
import dev.clayfolk.folk.SoldierMob;
import dev.clayfolk.folk.TabletItem;
import dev.clayfolk.mini.MiniContent;
import dev.clayfolk.test.Steps;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Altars, and what is made at them. */
public final class AltarTests {
    private static final long MOST = 10_240;

    private static CoreView.City city(Marvel kind, long clay, Map<String, CoreView.Relation> known) {
        CoreView.City c = WallTests.city(0, 0);
        return new CoreView.City(c.id(), c.faction(), c.x(), c.z(), 4, 3, true, c.people(), c.stock(), c.buildings(), c.damage(), c.shown(), c.hungry(), c.known(), true, null, false,
                List.of(), List.of(), List.of(), c.wall(), c.status(), known, CoreView.Gems.NONE, List.of(new CoreView.Wonder(kind, clay, MOST, true)), null);
    }

    private static Map<String, CoreView.Relation> trusts(ServerPlayer p, int trust) {
        return Map.of(p.getStringUUID(), new CoreView.Relation("trade", "feeder", trust, 0, 0));
    }

    private static ServerPlayer player(GameTestHelper test) {
        ServerPlayer p = Steps.survivor(test);
        Vec3 at = Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(1, 2, 1)));
        p.teleportTo(at.x, at.y, at.z);
        return p;
    }

    private static AltarEntity altar(GameTestHelper test, Marvel kind) {
        BlockPos at = new BlockPos(3, 2, 3);
        test.setBlock(at.below(), Blocks.STONE);
        test.setBlock(at, FolkContent.ALTAR);
        AltarEntity a = (AltarEntity) test.getLevel().getBlockEntity(test.absolutePos(at));
        a.set(-7, kind);
        return a;
    }

    /** One beside each wonder, on open ground, found again after a restart, and gone with its city. */
    @GameTest(maxTicks = 200)
    public void eachWonderGetsOneAltar(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        int i = 0;
        List<BlockPos> dropped = new ArrayList<>(), forced = new ArrayList<>();
        for (Marvel m : Marvel.values()) {
            BlockPos at = WallTests.country(test, 15400 + 400 * i++, 7000, 48);
            Site s = WallTests.site(at);
            CoreView.City c = city(m, MOST, Map.of());
            Wonders wonders = new Wonders(Clayfolk.cities());
            Altars altars = new Altars(Clayfolk.cities());
            for (int t = 1; t < 12_000; t++) wonders.work(level, s, c.wonders().getFirst(), t);
            Site.Building b = Wonders.of(s, m);
            test.assertTrue(b != null && b.finished(), "no " + m);
            altars.work(level, s, c, 0);
            BlockPos altar = altars.of(s, m);
            test.assertTrue(altar != null && level.getBlockState(altar).is(FolkContent.ALTAR), "no altar for a " + m);
            test.assertTrue(level.getBlockState(altar.below()).isFaceSturdy(level, altar.below(), Direction.UP) && !level.getBlockState(altar.below()).is(MiniContent.MINI_BLOCK), "it stands on nothing");
            test.assertTrue(!b.covers(altar) && altar.closerToCenterThan(new Vec3(b.doorX(), b.corner.getY(), b.doorZ()), 8), "it is not by the door of a " + m);
            // After the world has been loaded again.
            Altars again = new Altars(Clayfolk.cities());
            again.work(level, s, c, 0);
            test.assertTrue(altar.equals(again.of(s, m)), "a second one");
            ((AltarEntity) level.getBlockEntity(altar)).put(UUID.randomUUID(), new ItemStack(Items.CLAY, 3), 0);
            Builder.decay(level, s);
            test.assertTrue(level.getBlockState(altar).isAir(), "it is still there");
            dropped.add(altar);
            forced.add(at);
            for (BlockPos p : BlockPos.betweenClosed(b.corner.offset(-1, -3, -1), b.corner.offset(10, 16, 10))) if (level.getBlockState(p).is(MiniContent.MINI_BLOCK)) level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
        // A chunk's entities may only be there some ticks after its blocks.
        test.succeedWhen(() -> {
            var left = dropped.stream().map(p -> level.getEntitiesOfClass(ItemEntity.class, new AABB(p).inflate(3), e -> e.getItem().is(Items.CLAY))).toList();
            test.assertTrue(left.stream().allMatch(l -> l.size() == 1 && l.getFirst().getItem().getCount() == 3), "what a player put there is gone: " + left);
            left.forEach(l -> l.getFirst().discard());
            for (BlockPos at : forced) for (int cx = at.getX() - 48 >> 4; cx <= at.getX() + 48 >> 4; cx++) for (int cz = at.getZ() - 48 >> 4; cz <= at.getZ() + 48 >> 4; cz++) level.setChunkForced(cx, cz, false);
        });
    }

    @GameTest
    public void aFriendMayHaveSomethingMade(GameTestHelper test) {
        Altars altars = new Altars(Clayfolk.cities());
        ServerPlayer p = player(test);
        AltarEntity a = altar(test, Marvel.BELL);
        Site s = WallTests.site(a.getBlockPos());
        CoreView.City c = city(Marvel.BELL, MOST, trusts(p, Altars.TRUST));
        ItemStack clay = new ItemStack(Items.CLAY, 6), copper = new ItemStack(Items.COPPER_INGOT, 6), stone = new ItemStack(Items.STONE);
        altars.use(p, a, stone, s, c);
        test.assertTrue(stone.getCount() == 1 && a.owner() == null, "it took a stone");
        altars.use(p, a, clay, s, c);
        test.assertTrue(clay.getCount() == 2 && !a.making() && a.shown().is(Items.CLAY), clay + " left");
        // Crouching with an empty hand takes it back, and nobody else can.
        ServerPlayer other = player(test);
        other.setShiftKeyDown(true);
        altars.use(other, a, ItemStack.EMPTY, s, city(Marvel.BELL, MOST, trusts(other, 100)));
        test.assertTrue(a.clay() == 4 && other.getInventory().isEmpty(), "someone else took it");
        p.setShiftKeyDown(true);
        altars.use(p, a, ItemStack.EMPTY, s, c);
        test.assertTrue(a.clay() == 0 && p.getInventory().countItem(Items.CLAY) == 4, "they did not get it back");
        p.setShiftKeyDown(false);
        altars.use(p, a, new ItemStack(Items.CLAY, 4), s, c);
        altars.use(p, a, copper, s, c);
        test.assertTrue(copper.getCount() == 2 && a.making() && a.shown().is(FolkContent.LISTENING_EAR), "it is not being made");
        altars.use(p, a, ItemStack.EMPTY, s, c);
        test.assertTrue(a.making() && !p.getInventory().contains(i -> i.is(FolkContent.LISTENING_EAR)), "it was done at once");
        a.hurry();
        // Theirs is theirs, even if the city thinks worse of them now.
        altars.use(p, a, ItemStack.EMPTY, s, city(Marvel.BELL, MOST, Map.of()));
        test.assertTrue(p.getInventory().contains(i -> i.is(FolkContent.LISTENING_EAR)) && a.owner() == null && a.shown().isEmpty(), "they did not get it");
        test.assertTrue(Found.has(p, "made.bell") && !Found.has(other, "made.bell"), "nobody took note of it");
        Steps.leave(p);
        Steps.leave(other);
        test.succeed();
    }

    @GameTest
    public void aStrangerMayNot(GameTestHelper test) {
        Altars altars = new Altars(Clayfolk.cities());
        ServerPlayer p = player(test);
        AltarEntity a = altar(test, Marvel.LIBRARY);
        Site s = WallTests.site(a.getBlockPos());
        ItemStack clay = new ItemStack(Items.CLAY, 6);
        altars.use(p, a, clay, s, city(Marvel.LIBRARY, MOST, Map.of()));
        altars.use(p, a, clay, s, city(Marvel.LIBRARY, MOST, trusts(p, Altars.TRUST - 1)));
        // Nor can anyone at a broken wonder, or where nobody lives.
        altars.use(p, a, clay, s, city(Marvel.LIBRARY, MOST / 3, trusts(p, 100)));
        altars.use(p, a, clay, s, null);
        test.assertTrue(clay.getCount() == 6 && a.owner() == null, "it was taken");
        Steps.leave(p);
        test.succeed();
    }

    @GameTest(maxTicks = 300)
    public void anEarHearsAMonster(GameTestHelper test) {
        BlockPos ear = new BlockPos(2, 3, 2);
        test.setBlock(ear.south(), Blocks.STONE);
        test.setBlock(ear, FolkContent.EAR.defaultBlockState().setValue(EarBlock.FACING, Direction.NORTH));
        // Other tests nearby have monsters of their own, so only the change that this one makes counts for much.
        var zombie = test.spawnWithNoFreeWill(EntityTypes.HUSK, new BlockPos(5, 2, 5));
        test.succeedWhen(() -> {
            test.assertTrue(test.getBlockState(ear).getValue(EarBlock.HEARS), "it heard nothing");
            test.assertTrue(test.getLevel().getSignal(test.absolutePos(ear), Direction.UP) == 15, "no signal");
            zombie.discard();
        });
    }

    @GameTest
    public void aLumpFillsAChestAndIsClayInTheEnd(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = new BlockPos(2, 2, 2), here = test.absolutePos(at);
        test.setBlock(at.east(), Blocks.CHEST);
        test.setBlock(at, FolkContent.LUMP);
        int trips = 0;
        while (level.getBlockState(here).is(FolkContent.LUMP) && trips < 2000) {
            level.getBlockState(here).tick(level, here, level.getRandom());
            trips++;
        }
        test.assertTrue(level.getBlockState(here).is(Blocks.CLAY), "it never slept");
        var chest = (ChestBlockEntity) level.getBlockEntity(test.absolutePos(at.east()));
        test.assertTrue(chest.countItem(Items.CLAY_BALL) == trips, chest.countItem(Items.CLAY_BALL) + " in the chest after " + trips + " trips");
        test.assertTrue(trips > 90 && trips < 600, trips + " trips");
        // Nobody can have a fresh one by picking it up.
        level.setBlock(here, FolkContent.LUMP.defaultBlockState().setValue(LumpBlock.TIRED, 9), Block.UPDATE_ALL);
        ItemStack dropped = Block.getDrops(level.getBlockState(here), level, here, null, null, ItemStack.EMPTY).getFirst();
        test.assertTrue(dropped.get(net.minecraft.core.component.DataComponents.BLOCK_STATE).get(LumpBlock.TIRED) == 9, "it is awake again");
        test.succeed();
    }

    @GameTest
    public void aChampionStaysOne(GameTestHelper test) {
        ServerPlayer p = player(test);
        p.setItemInHand(InteractionHand.OFF_HAND, CompanionItem.stack(new Rider("Dab", 1, -1, 4)));
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(FolkContent.CHAMPION_CLAY, 2));
        for (int i = 0; i < 2; i++) p.getMainHandItem().use(test.getLevel(), p, InteractionHand.MAIN_HAND);
        Rider r = CompanionItem.rider(p.getOffhandItem());
        test.assertTrue(r.equals(new Rider("Dab", 1, -1, Rider.MAX_HEALTH, true)) && p.getMainHandItem().getCount() == 1, r + " with " + p.getMainHandItem());
        SoldierMob m = SoldierMob.companion(test.getLevel(), p.position(), r, p.getUUID());
        test.assertTrue(m.rider().equals(r), "changed when put down: " + m.rider());
        var plain = SoldierMob.companion(test.getLevel(), p.position(), new Rider("Pip", 1, -1, 10), p.getUUID());
        var hit = net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE;
        test.assertTrue(m.getAttributeValue(hit) >= 3 * plain.getAttributeValue(hit), "no stronger than " + plain.getAttributeValue(hit));
        for (SoldierMob x : List.of(m, plain)) x.hurtServer(test.getLevel(), test.getLevel().damageSources().generic(), 6);
        test.assertTrue(m.getHealth() > plain.getHealth() + 2, "no tougher: " + m.getHealth() + " and " + plain.getHealth());
        // Those from before there were champions are none.
        var old = com.google.gson.JsonParser.parseString("{\"name\":\"Nib\",\"faction\":0,\"city\":2,\"health\":3}");
        test.assertTrue(Rider.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, old).getOrThrow().equals(new Rider("Nib", 0, 2, 3)), "an old one was lost");
        m.discard();
        plain.discard();
        Steps.leave(p);
        test.succeed();
    }

    @GameTest
    public void aTabletRemembers(GameTestHelper test) {
        ServerPlayer p = player(test);
        p.setExperienceLevels(20);
        p.getInventory().add(new ItemStack(FolkContent.MEMORY_TABLET));
        TabletItem.fallen(p);
        ItemStack tablet = p.getInventory().getItem(0);
        test.assertTrue(p.experienceLevel == 0 && TabletItem.learned(tablet) == 550, p.experienceLevel + " left and " + TabletItem.learned(tablet) + " written");
        // One is enough, and a full one is left alone.
        p.setExperienceLevels(3);
        TabletItem.fallen(p);
        test.assertTrue(p.experienceLevel == 3 && TabletItem.learned(tablet) == 550, "written over");
        p.setExperienceLevels(0);
        p.setItemInHand(InteractionHand.MAIN_HAND, tablet);
        tablet.use(test.getLevel(), p, InteractionHand.MAIN_HAND);
        test.assertTrue(p.experienceLevel == 20 && p.getMainHandItem().isEmpty(), "level " + p.experienceLevel);
        Steps.leave(p);
        test.succeed();
    }

    /** As it goes in a real game, with everything else that happens then. */
    @GameTest
    public void whoeverFallsWithATabletLosesNothing(GameTestHelper test) {
        ServerPlayer p = player(test);
        p.setExperienceLevels(20);
        p.getInventory().add(new ItemStack(FolkContent.MEMORY_TABLET));
        BlockPos at = p.blockPosition();
        p.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket()); // until then nothing can hurt them
        p.hurtServer(test.getLevel(), test.getLevel().damageSources().genericKill(), Float.MAX_VALUE);
        test.assertTrue(!p.isAlive(), "still alive");
        test.succeedWhen(() -> {
            var near = test.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(12), i -> i.getItem().is(FolkContent.MEMORY_TABLET));
            test.assertTrue(near.size() == 1 && TabletItem.learned(near.getFirst().getItem()) == 550, near.size() + " tablets");
            Steps.leave(p);
        });
    }
}

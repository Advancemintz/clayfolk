package dev.clayfolk.under;

import dev.clayfolk.city.WorldRules;
import dev.clayfolk.folk.FolkContent;
import dev.clayfolk.folk.Shrinking;
import dev.clayfolk.test.Steps;
import dev.clayfolk.under.Lands.Land;
import java.util.EnumSet;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.crafting.BrewingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** The way down, the land that is there, and the way back. */
public final class UnderTests {
    /** A crack in a wall with a floor before it, its hole to the north. */
    private static BlockPos crack(GameTestHelper test) {
        for (int x = 0; x < 7; x++) for (int z = 0; z < 7; z++) test.setBlock(x, 1, z, Blocks.STONE);
        for (int x = 2; x <= 4; x++) for (int y = 2; y <= 3; y++) test.setBlock(x, y, 4, Blocks.STONE);
        test.setBlock(3, 2, 4, UnderContent.CRACK.defaultBlockState().setValue(CrackBlock.FACING, Direction.NORTH));
        return test.absolutePos(new BlockPos(3, 2, 4));
    }

    /** Walks south, into the hole if there is room, for a few steps. */
    private static void push(ServerPlayer p) {
        for (int i = 0; i < 12 && p.level().dimension() == net.minecraft.world.level.Level.OVERWORLD; i++) {
            Vec3 from = p.position();
            p.move(MoverType.SELF, new Vec3(0, 0, 0.11));
            p.applyEffectsFromBlocks(from, p.position());
        }
    }

    private static void before(ServerPlayer p, BlockPos crack) {
        p.teleportTo(crack.getX() + 0.5, crack.getY(), crack.getZ() - 0.6);
        p.setPortalCooldown(0);
    }

    @GameTest(maxTicks = 400)
    public void onlyTheSmallGoThroughAndComeBackSmall(GameTestHelper test) {
        ServerLevel below = Below.open(test.getLevel().getServer());
        BlockPos crack = crack(test);
        ServerPlayer p = Steps.survivor(test);
        int doors = Doors.of(below.getServer()).all().size();

        // As big as they are, they do not fit.
        before(p, crack);
        push(p);
        test.assertTrue(p.level() == test.getLevel() && Travel.came(p) == null, "a player of the usual size went through");
        test.assertTrue(p.getZ() < crack.getZ() - 0.25, "a player of the usual size got into the hole, to " + p.position());

        // Small, but the rule says no.
        Shrinking.small(p, 3000);
        test.getLevel().getGameRules().set(WorldRules.UNDERCLAY, false, test.getLevel().getServer());
        before(p, crack);
        push(p);
        test.getLevel().getGameRules().set(WorldRules.UNDERCLAY, true, test.getLevel().getServer());
        test.assertTrue(p.level() == test.getLevel(), "went through a door that was shut");

        // Small, and through.
        before(p, crack);
        push(p);
        test.assertTrue(p.level() == below, "a small player did not get through, they are at " + p.position());
        test.assertTrue(!p.hasEffect(Shrinking.EFFECT) && !Shrinking.small(p), "still small below");
        Travel.Came came = Travel.came(p);
        test.assertTrue(came != null && came.crack().equals(crack) && came.left() > 2900 && came.left() <= 3000, "did not keep the time that was left: " + came);
        test.assertTrue(Math.abs(p.getX() - crack.getX()) < 4 && Math.abs(p.getZ() - crack.getZ()) < 4, "came out somewhere else on the map");
        Doors.Door door = Doors.of(below.getServer()).above(crack);
        test.assertTrue(door != null && Doors.of(below.getServer()).all().size() == doors + 1, "the door was not kept");
        test.assertTrue(below.getBlockState(door.below()).is(UnderContent.CRACK_LIGHT) && below.getBlockState(door.below().above(2)).is(UnderContent.CRACK_LIGHT), "no light at the foot of the root");
        test.assertTrue(below.getBlockState(door.below().north().above(40)).is(UnderContent.TAPROOT) && below.getBlockState(door.below().north().atY(below.getMaxY())).is(UnderContent.TAPROOT), "no root above the door");
        test.assertTrue(below.noCollision(p) && !below.noCollision(p, p.getBoundingBox().move(0, -0.3, 0)), "does not stand on anything there");

        // The time waits for them below.
        test.runAfterDelay(60, () -> {
            test.assertTrue(p.level() == below && Travel.came(p).left() == came.left(), "the time went on below");
            // Back up through the light.
            p.setPortalCooldown(0);
            Vec3 from = p.position(), in = Vec3.atBottomCenterOf(door.below());
            p.teleportTo(in.x, in.y, in.z);
            p.applyEffectsFromBlocks(from, in);
            test.assertTrue(p.level() == test.getLevel(), "did not come back up");
            test.assertTrue(Shrinking.small(p) && Shrinking.left(p) == came.left(), "did not come back small with the time that was left, but with " + Shrinking.left(p));
            test.assertTrue(Travel.came(p) == null, "still thinks it is below");
            test.assertTrue(p.position().distanceTo(Vec3.atBottomCenterOf(crack)) < 1.2 && p.getZ() < crack.getZ(), "did not come out of the crack but at " + p.position());

            // The same door leads to the same root.
            before(p, crack);
            push(p);
            test.assertTrue(p.level() == below && Doors.of(below.getServer()).all().size() == doors + 1, "a second root for one door");

            // Whoever dies below wakes at the door, above, and big.
            p.setHealth(0);
            p.die(p.damageSources().generic());
            ServerPlayer woken = below.getServer().getPlayerList().respawn(p, false, Entity.RemovalReason.KILLED);
            // What the game does itself when the one who died asks to wake.
            woken.connection.player = woken;
            test.runAfterDelay(3, () -> {
                test.assertTrue(woken.level() == test.getLevel() && woken.position().distanceTo(Vec3.atBottomCenterOf(crack)) < 3, "woke somewhere else: " + woken.level().dimension() + " " + woken.position());
                test.assertTrue(!Shrinking.small(woken) && Travel.came(woken) == null, "woke small");
                test.assertTrue(test.getLevel().noCollision(woken), "woke inside something");
                Steps.leave(woken);
                test.succeed();
            });
        });
    }

    @GameTest(maxTicks = 400)
    public void theLandBelowIsWetWhereTheWorldStartsAndBakedAtItsHeart(GameTestHelper test) {
        ServerLevel below = Below.open(test.getLevel().getServer());
        test.assertTrue(below.getChunkSource().getGenerator() instanceof UnderGenerator, "not our land");
        Lands lands = ((UnderGenerator) below.getChunkSource().getGenerator()).lands();
        test.assertTrue(lands.seed == below.getSeed(), "the land does not know the seed");

        // What is where.
        Set<Land> wet = EnumSet.of(Land.SLIPMARSH, Land.COIL_DOWNS), seen = EnumSet.noneOf(Land.class);
        for (int x = -2000; x <= 2000; x += 100) {
            for (int z = -2000; z <= 2000; z += 100) test.assertTrue(x * x + z * z > 2000 * 2000 || wet.contains(lands.land(x, z)), "dry land near where the world starts, at " + x + " " + z);
        }
        test.assertTrue(lands.land(lands.kilnX, lands.kilnZ) == Land.GREAT_KILN, "no Great Kiln where it should be");
        for (int far = 0; far <= 7000; far += 50) {
            for (int turn = 0; turn < 16; turn++) {
                double a = turn * Math.PI / 8;
                seen.add(lands.land(lands.kilnX + (int) (Math.cos(a) * far), lands.kilnZ + (int) (Math.sin(a) * far)));
            }
        }
        test.assertTrue(seen.equals(EnumSet.allOf(Land.class)), "some land is nowhere: " + seen);
        // Drier towards the Kiln: walking in from the start, no land comes twice.
        int last = -1;
        Set<Land> passed = EnumSet.noneOf(Land.class);
        for (int step = 0; step <= 400; step++) {
            Land l = lands.land(lands.kilnX * step / 400, lands.kilnZ * step / 400);
            if (wet.contains(l) || l == Land.KAOLIN_HEIGHTS) continue;
            if (l.ordinal() != last) test.assertTrue(passed.add(l), l + " comes twice on the way in");
            last = l.ordinal();
        }

        // What it is made of.
        int umber = 0, slip = 0, caves = 0, grotto = 0, named = 0;
        for (int cx = -3; cx <= 3; cx++) {
            for (int cz = -3; cz <= 3; cz++) {
                var chunk = below.getChunk(cx, cz);
                for (BlockPos at : BlockPos.betweenClosed(cx << 4, 1, cz << 4, (cx << 4) + 15, 140, (cz << 4) + 15)) {
                    BlockState s = chunk.getBlockState(at);
                    test.assertTrue(!s.is(Blocks.CLAY) && !s.is(Blocks.STONE) && !s.is(Blocks.DIRT), "the game's own ground below, at " + at);
                    if (s.is(UnderContent.UMBER)) umber++;
                    if (s.is(Blocks.WATER)) slip++;
                    int top = lands.height(at.getX(), at.getZ());
                    if (s.isAir() && at.getY() < top - 8) caves++;
                    test.assertTrue(at.getY() <= top || at.getY() < Lands.SLIP || !s.is(Blocks.WATER), "slip above the ground at " + at);
                }
                BlockPos mid = new BlockPos((cx << 4) + 8, 0, (cz << 4) + 8);
                int top = lands.height(mid.getX(), mid.getZ());
                if (below.getBiome(mid.atY(8)).is(UnderBiomes.GROTTOS)) grotto++;
                if (below.getBiome(mid.atY(top + 2)).is(UnderBiomes.key(lands.land(mid.getX(), mid.getZ()).id()))) named++;
            }
        }
        test.assertTrue(umber > 200, "hardly any umber near where the world starts: " + umber);
        test.assertTrue(caves > 500, "no caves: " + caves);
        test.assertTrue(grotto == 49, "the grottos are not under everything");
        // The game blurs the edges between lands a little, so not every spot agrees.
        test.assertTrue(named >= 40, "the lands are called something else than they are: " + named + " of 49 agree");
        dev.clayfolk.Clayfolk.LOG.info("Under test: {} umber, {} slip, {} cave in 49 chunks", umber, slip, caves);
        test.succeed();
    }

    @GameTest
    public void umberBrewsThePotion(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        ItemStack awkward = PotionContents.createItemStack(Items.POTION, Potions.AWKWARD), water = PotionContents.createItemStack(Items.POTION, Potions.WATER);
        var found = level.recipeAccess().getRecipeFor(RecipeType.BREWING, new BrewingInput(awkward, new ItemStack(UnderContent.UMBER_BALL)), level);
        test.assertTrue(found.isPresent() && found.get().value().assemble(new BrewingInput(awkward, new ItemStack(UnderContent.UMBER_BALL))).is(FolkContent.SHRINKING_POTION), "an awkward potion and umber make no shrinking potion");
        test.assertTrue(level.recipeAccess().getRecipeFor(RecipeType.BREWING, new BrewingInput(water, new ItemStack(UnderContent.UMBER_BALL)), level).isEmpty(), "water and umber make something");
        test.assertTrue(level.recipeAccess().getRecipeFor(RecipeType.BREWING, new BrewingInput(awkward, new ItemStack(Items.CLAY_BALL)), level).isEmpty(), "plain clay makes something");
        test.succeed();
    }
}

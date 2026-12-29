package dev.clayfolk.city;

import dev.clayfolk.legion.Legionary;
import dev.clayfolk.under.beast.KilnOx;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Kiln parties of the Legion in the land above, where a player can see them, and the kiln a town builds. */
public final class KilnPartyTests {
    /** Far from everything. */
    private static final BlockPos HERE = new BlockPos(-30_000, 200, 30_400), KILN = new BlockPos(-30_000, 200, 30_800);
    private static final int HALF = 40;

    private static void floor(ServerLevel level, BlockPos middle, boolean keep) {
        for (int cx = middle.getX() - HALF - 8 >> 4; cx <= middle.getX() + HALF + 8 >> 4; cx++) {
            for (int cz = middle.getZ() - HALF - 8 >> 4; cz <= middle.getZ() + HALF + 8 >> 4; cz++) {
                level.setChunkForced(cx, cz, keep);
                if (keep) level.getChunk(cx, cz);
            }
        }
        if (!keep) return;
        BlockState stone = Blocks.STONE.defaultBlockState();
        for (BlockPos p : BlockPos.betweenClosed(middle.offset(-HALF, 0, -HALF), middle.offset(HALF, 0, HALF))) level.setBlock(p, stone, Block.UPDATE_CLIENTS);
    }

    /** What a party is told by the core, which here is the test. */
    private static final class Fake implements KilnParties.Core {
        final List<int[]> struck = new ArrayList<>();

        @Override
        public Vec3 place(long x, long z) {
            return new Vec3(x + 0.5, 0, z + 0.5);
        }

        @Override
        public String name(int city) {
            return "Somewhere";
        }

        @Override
        public void strike(int party, int n) {
            struck.add(new int[] {party, n});
        }
    }

    /**
     * A party near a player is small soldiers and an ox with the kiln on its back. They walk where the core says the
     * party is. Whoever of them is broken is told to the core, and more come while there are more. With the ox
     * broken the core is told that all are gone, and when the core has no such party any more, none of them is left.
     * They change no block.
     */
    @GameTest(maxTicks = 900)
    public void aKilnPartyIsSmallSoldiersAndAnOx(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        floor(level, HERE, true);
        ServerPlayer p = test.makeMockServerPlayerInLevel();
        p.setGameMode(GameType.CREATIVE);
        p.snapTo(HERE.getX() + 0.5, HERE.getY() + 1, HERE.getZ() - 30.5);
        Fake core = new Fake();
        KilnParties parties = new KilnParties(core, "clayfolk_test_party_");
        // Nobody is shown of a party where no player is, and none in a peaceful game.
        CoreView.Party far = new CoreView.Party(8, HERE.getX() + 400, HERE.getZ(), 12, 0);
        parties.think(level, List.of(far));
        test.assertTrue(parties.of(level, 8).isEmpty(), "a party is shown 400 blocks from anybody");
        CoreView.Party party = new CoreView.Party(7, HERE.getX() - 20, HERE.getZ(), 20, 0);
        parties.think(level, List.of(party));
        test.runAfterDelay(5, () -> {
            List<Mob> all = parties.of(level, 7);
            List<Legionary> soldiers = all.stream().filter(Legionary.class::isInstance).map(Legionary.class::cast).toList();
            List<KilnOx> oxen = all.stream().filter(KilnOx.class::isInstance).map(KilnOx.class::cast).toList();
            test.assertTrue(soldiers.size() == KilnParties.MOST && oxen.size() == 1, soldiers.size() + " soldiers and " + oxen.size() + " oxen of a party of 20");
            test.assertTrue(soldiers.stream().allMatch(l -> l.getAttributeValue(Attributes.SCALE) == Legionary.SMALL && l.getMaxHealth() == 8 && l.getBbHeight() < 0.6), "they are not small");
            KilnOx ox = oxen.getFirst();
            test.assertTrue(ox.getBbHeight() < 0.6 && ox.getPassengers().size() == 2 && ox.getPassengers().stream().allMatch(Display.BlockDisplay.class::isInstance), "the ox carries " + ox.getPassengers());
            test.assertTrue(all.stream().allMatch(m -> Math.hypot(m.getX() - HERE.getX() + 20, m.getZ() - HERE.getZ()) < 4), "they did not come up where the party is");
            // The same again changes nothing.
            parties.think(level, List.of(party));
            test.assertTrue(parties.of(level, 7).size() == KilnParties.MOST + 1, "there are " + parties.of(level, 7).size() + " of them now");
            // The core's party walks, and so do they.
            CoreView.Party on = new CoreView.Party(7, HERE.getX() + 10, HERE.getZ(), 20, 0);
            parties.think(level, List.of(on));
            test.runAfterDelay(400, () -> {
                parties.think(level, List.of(on));
                double least = soldiers.stream().mapToDouble(Mob::getX).min().orElse(0) - HERE.getX(), oxAt = ox.getX() - HERE.getX();
                test.assertTrue(least > -6 && oxAt > -12, "after 20 seconds the last soldier is at " + least + " and the ox at " + oxAt + ", of 10");
                // One is broken. The core hears of it, and one more comes, as there were 20.
                soldiers.getFirst().kill(level);
                test.assertTrue(parties.fell(level, soldiers.getFirst()) && core.struck.size() == 1 && core.struck.getFirst()[0] == 7 && core.struck.getFirst()[1] == 1, "the core was not told of one that fell");
                parties.think(level, List.of(on));
                // The core has answered: 19 are left.
                parties.heard();
                CoreView.Party fewer = new CoreView.Party(7, HERE.getX() + 10, HERE.getZ(), 19, 0);
                parties.think(level, List.of(fewer));
                test.runAfterDelay(5, () -> {
                    long now = parties.of(level, 7).stream().filter(Legionary.class::isInstance).count();
                    test.assertTrue(now == KilnParties.MOST, now + " soldiers after one of 20 fell");
                    // With three left, three are shown.
                    parties.think(level, List.of(new CoreView.Party(7, HERE.getX() + 10, HERE.getZ(), 3, 0)));
                    long few = parties.of(level, 7).stream().filter(Legionary.class::isInstance).count();
                    test.assertTrue(few == 3, few + " soldiers of a party of three");
                    // The ox is broken: all three are gone from the core's party, and here as soon as it says so.
                    ox.kill(level);
                    test.assertTrue(parties.fell(level, ox) && core.struck.getLast()[1] == 3, "the core was not told that the party is broken");
                    parties.think(level, List.of());
                    test.assertTrue(parties.of(level, 7).isEmpty(), "some of a party that is no more are left");
                    for (BlockPos at : BlockPos.betweenClosed(HERE.offset(-HALF, 0, -HALF), HERE.offset(HALF, 3, HALF))) {
                        boolean stone = at.getY() == HERE.getY();
                        test.assertTrue(stone ? level.getBlockState(at).is(Blocks.STONE) : level.getBlockState(at).isAir(), "a kiln party changed the block at " + at);
                    }
                    p.discard();
                    floor(level, HERE, false);
                    test.succeed();
                });
            });
        });
    }

    /** A town that has a kiln shows it by its fire: bricks of umber and a fire in them. One that has none shows nothing. */
    @GameTest(maxTicks = 100)
    public void aTownWithAKilnShowsIt(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        floor(level, KILN, true);
        Site s = new Site(-9, 1, KILN.above(), 0, 0, List.of(), 0, false, "", java.util.Map.of(), List.of(), List.of(), List.of());
        Kilns kilns = new Kilns();
        kilns.show(level, s, false, 0);
        test.assertTrue(kilns.at(-9) == null, "a town without a kiln shows one");
        kilns.show(level, s, true, 0);
        Vec3 at = kilns.at(-9);
        test.assertTrue(at != null && at.distanceTo(Vec3.atBottomCenterOf(KILN.above())) < 10, "no kiln by the fire: " + at);
        test.runAfterDelay(5, () -> {
            List<Display.BlockDisplay> parts = level.getEntitiesOfClass(Display.BlockDisplay.class, new net.minecraft.world.phys.AABB(at, at).inflate(1.5));
            test.assertTrue(parts.size() == 7 && parts.stream().filter(d -> d.getBlockState().is(Blocks.FURNACE)).count() == 1
                    && parts.stream().filter(d -> d.getBlockState().is(dev.clayfolk.under.UnderContent.UMBER_BRICKS)).count() == 6, "the kiln is " + parts.stream().map(d -> d.getBlockState().getBlock()).toList());
            // Shown again, it is the same one. Without a kiln any more, it goes.
            kilns.show(level, s, true, 20);
            test.assertTrue(at.equals(kilns.at(-9)) && level.getEntitiesOfClass(Display.BlockDisplay.class, new net.minecraft.world.phys.AABB(at, at).inflate(1.5)).size() == 7, "it was built again");
            kilns.show(level, s, false, 40);
            test.assertTrue(kilns.at(-9) == null && parts.stream().allMatch(Display::isRemoved), "the kiln stayed");
            floor(level, KILN, false);
            test.succeed();
        });
    }

    /** What the core says of a kiln party and of a kiln is read, and what an older core says is read as none. */
    @GameTest
    public void theCoresPartiesAreRead(GameTestHelper test) {
        String old = "{\"now\":5,\"all\":[],\"cities\":[],\"deposits\":[],\"long_walls\":[],\"truces\":[],\"envoys\":[],\"outposts\":[],\"news\":[],\"fires\":[],\"borders\":[]}";
        CoreView none = CoreView.parse(old);
        test.assertTrue(none.parties().isEmpty(), "an old core has parties");
        CoreView some = CoreView.parse(old.replace("\"borders\":[]", "\"borders\":[],\"parties\":[[3,-120,45,12,2],[4,0,0,18,0]]"));
        test.assertTrue(some.parties().equals(List.of(new CoreView.Party(3, -120, 45, 12, 2), new CoreView.Party(4, 0, 0, 18, 0))), "read as " + some.parties());
        test.assertTrue(Cargo.Good.of("umber") == Cargo.Good.UMBER && Cargo.Good.UMBER.ordinal() == 8, "umber is not the ninth of what caravans carry");
        test.succeed();
    }
}

package dev.clayfolk.court;

import dev.clayfolk.city.Placed;
import dev.clayfolk.test.Steps;
import dev.clayfolk.under.Below;
import dev.clayfolk.under.Clays;
import dev.clayfolk.under.Lands;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** The Kaolin Court: where it stands, what it is built of, and who lives there. */
public class CourtTests {
    private static void load(ServerLevel level, BlockPos middle, int reach, boolean on) {
        for (int cx = middle.getX() - reach >> 4; cx <= middle.getX() + reach >> 4; cx++) {
            for (int cz = middle.getZ() - reach >> 4; cz <= middle.getZ() + reach >> 4; cz++) {
                level.setChunkForced(cx, cz, on);
                if (on) level.getChunk(cx, cz);
            }
        }
    }

    /**
     * There is one Court in a world, on the Kaolin Heights behind the Great Kiln, always in the same place. It is put up
     * round what somebody placed, has its hall of mirrors, its spires, its rail and its tongue over the drop, and eight
     * of the Court who talk. Whoever of them is broken does not come again, and it is not forgotten who did it.
     */
    @GameTest(maxTicks = 300)
    public void theCourtStandsOnTheHeights(GameTestHelper test) {
        ServerLevel below = Below.open(test.getLevel().getServer());
        Lands lands = new Lands(below.getSeed());
        BlockPos at = Court.site(lands);
        test.assertTrue(at != null && at.equals(Court.site(new Lands(below.getSeed()))), "the Heights have no Court, or it moved");
        double kiln = Math.hypot(at.getX() - lands.kilnX, at.getZ() - lands.kilnZ), middle = Math.hypot(at.getX(), at.getZ());
        test.assertTrue(lands.land(at.getX(), at.getZ()) == Lands.Land.KAOLIN_HEIGHTS && kiln >= 890 && kiln <= 1810 && middle > Lands.KILN_FAR + 600, "the Court is " + (int) kiln + " from the Kiln and " + (int) middle + " from the middle");
        // Other worlds have one too.
        int have = 0;
        for (long seed = 1; seed <= 12; seed++) if (Court.site(new Lands(seed)) != null) have++;
        test.assertTrue(have >= 11, "only " + have + " worlds of 12 have room for the Court");

        load(below, at, 48, true);
        Court c = Court.found(below, at);
        BlockPos mine = at.offset(Court.HALL_SIDE, 3, 1), other = at.offset(2, 1, 0);
        for (BlockPos q : List.of(mine, other)) {
            below.setBlock(q, Blocks.GOLD_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
            Placed.add(below, q);
        }
        c.raise(below);
        test.assertTrue(c.built() && below.getBlockState(mine).is(Blocks.GOLD_BLOCK) && below.getBlockState(other).is(Blocks.GOLD_BLOCK), "the Court took the place of somebody's block");
        // Nothing of the floor hangs in the air, and nothing of the ground stands in the hall.
        for (int[] d : new int[][] {{0, 0}, {Court.RIM - 1, 0}, {-Court.RIM + 1, 0}, {0, Court.RIM - 1}, {0, -Court.RIM + 1}, {9, 9}}) {
            BlockPos q = at.offset(d[0], 0, d[1]);
            test.assertTrue(!below.getBlockState(q).isAir() && !below.getBlockState(q.below()).isAir() && !below.getBlockState(q.below(3)).isAir(), "the floor hangs in the air at " + d[0] + ", " + d[1]);
        }
        test.assertTrue(below.getBlockState(at.offset(3, 0, 3)).is(Clays.KAOLIN.tiles) && below.getBlockState(at.offset(3, 0, 4)).is(Clays.KAOLIN.baked), "the floor of the hall is no chequer");
        // The hall: mirrors between pillars, a door in front, a roof of glass between beams, lamps.
        test.assertTrue(below.getBlockState(at.offset(Court.HALL_SIDE, 3, -3)).is(CourtContent.MIRROR) && below.getBlockState(at.offset(-Court.HALL_SIDE, 5, 0)).is(CourtContent.MIRROR)
                && below.getBlockState(at.offset(Court.HALL_SIDE, 3, -4)).is(Clays.KAOLIN.bricks) && below.getBlockState(at.offset(2, 4, Court.HALL_BACK)).is(CourtContent.MIRROR), "the hall has no mirrors between pillars");
        for (int dy = 1; dy <= 4; dy++) test.assertTrue(below.getBlockState(at.offset(-1, dy, Court.HALL_FRONT)).isAir() && below.getBlockState(at.offset(1, dy, Court.HALL_FRONT)).isAir(), "the door is shut " + dy + " up");
        test.assertTrue(below.getBlockState(at.offset(0, 5, Court.HALL_FRONT)).is(Clays.KAOLIN.bricks) && below.getBlockState(at.offset(0, Court.HALL_HIGH + 1, 0)).is(Blocks.STAINED_GLASS.white())
                && below.getBlockState(at.offset(3, Court.HALL_HIGH + 1, 0)).is(Clays.KAOLIN.tiles) && below.getBlockState(at.offset(2, Court.HALL_HIGH + 1, -1)).is(Clays.KAOLIN.tiles) && below.getBlockState(at.offset(3, Court.HALL_HIGH, 3)).is(Blocks.LANTERN) && below.getBlockState(at.offset(0, 4, 0)).isAir(),
                "no roof on the hall, or no lamps in it");
        int mirrors = 0;
        for (BlockPos q : BlockPos.betweenClosed(at.offset(-Court.HALL_SIDE, 1, Court.HALL_BACK), at.offset(Court.HALL_SIDE, Court.HALL_HIGH, Court.HALL_FRONT))) if (below.getBlockState(q).is(CourtContent.MIRROR)) mirrors++;
        test.assertTrue(mirrors > 150, "only " + mirrors + " mirrors in the hall");
        // Spires, thin and tall, with a light on top. The two at the back are the taller.
        test.assertTrue(below.getBlockState(at.offset(10, Court.SPIRE_BACK, -6)).is(Blocks.END_ROD) && below.getBlockState(at.offset(-10, Court.SPIRE_FRONT, 5)).is(Blocks.END_ROD)
                && below.getBlockState(at.offset(10, 12, -6)).is(Clays.KAOLIN.baked) && below.getBlockState(at.offset(11, 12, -5)).isAir() && below.getBlockState(at.offset(10, Court.SPIRE_BACK + 1, -6)).isAir(), "no spire, or it is not thin");
        // The rail, open at the gate, and steps down from it. The tongue at the back, with nothing over it.
        test.assertTrue(below.getBlockState(at.offset(Court.RIM, 1, 0)).is(Clays.KAOLIN.brickWall) && below.getBlockState(at.offset(0, 1, Court.RIM)).isAir() && below.getBlockState(at.offset(1, 1, Court.RIM)).isAir()
                && below.getBlockState(at.offset(2, 1, Court.RIM)).is(Clays.KAOLIN.brickWall), "no rail round the rim with a gate in it");
        test.assertTrue(below.getBlockState(at.offset(0, -1, Court.RIM + 1)).is(Clays.KAOLIN.tiles) && below.getBlockState(at.offset(0, 0, Court.RIM + 1)).isAir() && below.getBlockState(at.offset(0, -3, Court.RIM + 3)).is(Clays.KAOLIN.tiles), "no steps down from the gate");
        test.assertTrue(below.getBlockState(at.offset(0, 0, -Court.REACH)).is(Clays.KAOLIN.tiles) && below.getBlockState(at.offset(0, 1, -Court.RIM)).isAir() && below.getBlockState(at.offset(0, 1, -Court.REACH)).isAir(), "no tongue at the back");

        // Eight of them, once. A moment later, when the land that was just loaded lets itself be asked who is on it.
        c.people(below);
        c.people(below);
        test.runAfterDelay(5, () -> theCourtIsEight(test, below, c));
    }

    private static void theCourtIsEight(GameTestHelper test, ServerLevel below, Court c) {
        BlockPos at = c.at;
        List<Courtier> people = c.people(below, true);
        test.assertTrue(people.size() == Court.PEOPLE, people.size() + " of the Court live there: " + people.stream().map(k -> k.blockPosition().subtract(at).toShortString()).toList());
        Courtier one = people.getFirst();
        ServerPlayer p = Steps.survivor(test);
        p.teleportTo(below, one.getX() + 1, one.getY(), one.getZ(), Set.of(), 0, 0, false);
        test.assertTrue(one.says(below).getString().length() > 10 && !one.says(below).equals(one.says(below)), "a courtier says the same thing over and over");
        test.assertTrue(one.interact(p, InteractionHand.MAIN_HAND, one.position()).consumesAction() && !Court.harmed(below), "a courtier does not talk");
        // Thin: a few blows break one. It is not forgotten, and nobody takes their place.
        String before = one.says(below).getString();
        one.hurtServer(below, below.damageSources().playerAttack(p), 50);
        test.assertTrue(!one.isAlive() && Court.harmed(below), "a courtier broken by a player harmed nobody");
        Courtier left = people.get(1);
        test.assertTrue(left.says(below).getString().equals(left.says(below).getString()) && !left.says(below).getString().equals(before), "the Court talks as if nothing was done");
        c.people(below);
        test.assertTrue(c.people(below, true).size() == Court.PEOPLE - 1, "somebody took the place of the one who was broken");

        // Kept with the world.
        CourtSave save = Court.save(below);
        CourtSave back = CourtSave.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, CourtSave.CODEC.encodeStart(com.mojang.serialization.JsonOps.INSTANCE, save).getOrThrow()).getOrThrow();
        test.assertTrue(back.harmed && back.court != null && back.court.at.equals(at) && back.court.built() && back.court.peopled && back.empress == CourtSave.WAITS && back.sworn == null, "the Court is not kept with the world");

        // Put back as it was, for the tests that come after.
        for (Courtier k : c.people(below, true)) k.discard();
        save.harmed = false;
        save.court = null;
        Steps.leave(p);
        load(below, at, 48, false);
        test.succeed();
    }
}

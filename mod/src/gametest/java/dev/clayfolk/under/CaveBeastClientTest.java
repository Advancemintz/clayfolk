package dev.clayfolk.under;

import dev.clayfolk.under.Grottos.Pool;
import dev.clayfolk.under.beast.Beast;
import dev.clayfolk.under.beast.Beasts;
import dev.clayfolk.under.beast.GlazeBeetle;
import dev.clayfolk.under.beast.KilnMoth;
import dev.clayfolk.under.beast.LurkingJar;
import dev.clayfolk.under.beast.SherdCrab;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;

/**
 * Stands the four animals of the caves in a row to be looked at, by day. Then at a pool below: beetles that come to feed, moths round a
 * torch, a crab that grinds shards, and a jar asleep beside a real pot and awake. Last it waits in a cave for the caves to bring some forth.
 */
public final class CaveBeastClientTest extends UnderPlay {
    private <T extends Mob> T put(ServerLevel level, EntityType<T> type, double x, double y, double z, boolean still) {
        T m = type.create(level, EntitySpawnReason.COMMAND);
        m.snapTo(x, y, z, 0, 0);
        m.yHeadRot = m.yBodyRot = 0;
        m.setNoAi(still);
        m.setPersistenceRequired();
        level.addFreshEntity(m);
        return m;
    }

    /** Puts one on the place to build on. One that stands still looks to the south, at the camera. */
    private <T extends Mob> T put(EntityType<T> type, double x, double z, boolean still) {
        return ask(s -> put(s.overworld(), type, at.getX() + x, at.getY(), at.getZ() + z, still));
    }

    /** Puts the feet at one place below and looks at another. */
    private void tp(double x, double y, double z, double tx, double ty, double tz) {
        run(String.format(Locale.ROOT, "execute in clayfolk:underclay run tp @a %.2f %.2f %.2f facing %.2f %.2f %.2f", x, y, z, tx, ty - 1.62, tz));
        game.waitTicks(30);
        world.getConnection().waitForChunksRender();
    }

    @Override
    void play() {
        fill(-6, 0, -16, 22, 12, 10, "air");
        fill(-6, -1, -16, 22, -1, 10, "minecraft:smooth_stone");

        // The row: six beetles, a moth that sits and one that flies, a crab and one that grinds, a jar, a real pot, and a jar awake.
        for (int i = 0; i < 6; i++) {
            GlazeBeetle b = put(Beasts.BEETLE, i * 1.1, -1.5, true);
            Glaze glaze = Glaze.values()[i];
            server.runOnServer(s -> b.shell(glaze));
        }
        put(Beasts.MOTH, 7.3, -1.5, true);
        KilnMoth flying = put(Beasts.MOTH, 8.5, -1.5, true);
        server.runOnServer(s -> flying.snapTo(flying.getX(), flying.getY() + 1.2, flying.getZ(), 0, 0));
        put(Beasts.CRAB, 10, -1.5, true);
        SherdCrab grinds = put(Beasts.CRAB, 11.3, -1.5, true);
        put(Beasts.JAR, 13.2, -1.5, true);
        set(14, 0, -2, "minecraft:decorated_pot");
        LurkingJar awake = put(Beasts.JAR, 16.8, -1.5, true);
        server.runOnServer(s -> {
            awake.wake(null);
            grinds.grind(100000);
        });
        check(ask(s -> grinds.grinding() && awake.awake()), "the crab does not grind, or the jar is not awake");
        run("gamemode spectator @a");
        game.waitTicks(20);
        look(8, 2.6, 7, 8, 0.4, -1.5);
        shot("cave-row");
        look(2.8, 1.1, 0.8, 2.8, 0.2, -1.5);
        shot("cave-beetles");
        look(2.8, 2.4, -1.2, 2.8, 0, -1.5);
        shot("cave-beetles-from-above");
        look(8, 1.5, 0.6, 7.9, 0.7, -1.5);
        shot("cave-moths");
        look(7.9, 2.9, -1.1, 7.9, 0, -1.5);
        shot("cave-moths-from-above");
        look(10.7, 1.0, 0.5, 10.7, 0.25, -1.5);
        shot("cave-crabs");
        look(9.2, 0.9, -3.2, 10.6, 0.3, -1.5);
        shot("cave-crabs-from-behind");
        look(15, 1.8, 2.2, 15, 0.6, -1.5);
        shot("cave-jars");
        for (int i = 0; i < 2; i++) {
            look(18.4, 1.5, 0.3, 16.8, 0.7, -1.5);
            shot("cave-jar-awake-" + i);
            game.waitTicks(3);
        }

        // Below, at a pool.
        Pool pool = ask(s -> Grottos.nearest(s.getLevel(UnderContent.UNDERCLAY), BlockPos.ZERO, 12));
        check(pool != null, "this world has no pool within twelve squares of its middle");
        BlockPos mid = pool.at();
        double x = mid.getX() + 0.5, y = mid.getY() + 1, z = mid.getZ() + 0.5, out = pool.wide() + 1.5;
        tp(x + out + 4, y + 3, z + out + 4, x, y - 0.5, z);
        game.waitTicks(40);
        run("effect give @a minecraft:night_vision 900 0 true");
        // Where the floor of the hall is, at four places round the pool.
        List<BlockPos> floor = ask(s -> {
            ServerLevel below = s.getLevel(UnderContent.UNDERCLAY);
            List<BlockPos> found = new java.util.ArrayList<>();
            for (int turn = 0; turn < 16; turn++) {
                double a = turn * Math.PI / 8;
                BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(Math.floor(x + Math.cos(a) * out), mid.getY() + 4, Math.floor(z + Math.sin(a) * out));
                while (p.getY() > mid.getY() - 3 && below.getBlockState(p).isAir()) p.move(0, -1, 0);
                if (below.getBlockState(p.above()).isAir() && below.getBlockState(p.above(2)).isAir() && !below.getBlockState(p).is(Glazing.RAW_GLAZE) && p.getY() >= mid.getY() - 1) found.add(p.above().immutable());
            }
            return found;
        });
        check(floor.size() >= 6, "there is no floor round the pool to stand animals on: " + floor);
        List<GlazeBeetle> beetles = ask(s -> {
            ServerLevel below = s.getLevel(UnderContent.UNDERCLAY);
            List<GlazeBeetle> all = new java.util.ArrayList<>();
            for (int i = 0; i < 4; i++) {
                BlockPos f = floor.get(i * floor.size() / 4);
                GlazeBeetle b = put(below, Beasts.BEETLE, f.getX() + 0.5, f.getY(), f.getZ() + 0.5, false);
                b.shell(Glaze.values()[(i * 2 + 1) % 6]);
                all.add(b);
            }
            return all;
        });
        until(900, s -> beetles.stream().filter(GlazeBeetle::feeds).count() >= 2, "for two beetles to feed at the pool");
        GlazeBeetle one = beetles.stream().filter(b -> ask(s -> b.feeds())).findFirst().orElseThrow();
        double[] b = ask(s -> new double[] {one.getX(), one.getY(), one.getZ()});
        tp(b[0] + (b[0] - x) * 0.9 + 1.2, b[1] + 1.4, b[2] + (b[2] - z) * 0.9 + 1.2, b[0], b[1] + 0.2, b[2]);
        shot("cave-beetle-feeds");
        tp(x, y + 3.4, z + 0.2, x, y - 1, z);
        shot("cave-pool-from-above");

        // A torch on the floor of the hall, and moths that find it.
        BlockPos torch = floor.get(1);
        run("execute in clayfolk:underclay run setblock %d %d %d minecraft:torch", torch.getX(), torch.getY(), torch.getZ());
        List<KilnMoth> moths = ask(s -> {
            ServerLevel below = s.getLevel(UnderContent.UNDERCLAY);
            List<KilnMoth> all = new java.util.ArrayList<>();
            for (int i = 0; i < 3; i++) all.add(put(below, Beasts.MOTH, x, y + 1 + i * 0.6, z, false));
            return all;
        });
        until(900, s -> moths.stream().allMatch(m -> torch.equals(m.flame) && m.blockPosition().closerThan(torch, 4.5)), "for three moths to come to a torch");
        game.waitTicks(40);
        // From over the pool, looking out at the torch.
        tp(x + (torch.getX() + 0.5 - x) * 0.25, y + 2.2, z + (torch.getZ() + 0.5 - z) * 0.25, torch.getX() + 0.5, torch.getY() + 1.4, torch.getZ() + 0.5);
        shot("cave-moths-at-a-torch");
        check(ask(s -> s.getLevel(UnderContent.UNDERCLAY).getBlockState(torch).is(net.minecraft.world.level.block.Blocks.TORCH)), "the torch is gone");

        // A crab and shards.
        BlockPos claw = floor.get(floor.size() / 2);
        SherdCrab crab = ask(s -> {
            ServerLevel below = s.getLevel(UnderContent.UNDERCLAY);
            ItemEntity shards = new ItemEntity(below, claw.getX() + 0.5, claw.getY() + 0.2, claw.getZ() + 0.5, new ItemStack(UnderContent.SHARDS_ITEM, 3));
            shards.setNoPickUpDelay();
            shards.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
            below.addFreshEntity(shards);
            BlockPos f = floor.get(floor.size() / 2 + 1);
            return put(below, Beasts.CRAB, f.getX() + 0.5, f.getY(), f.getZ() + 0.5, false);
        });
        until(600, s -> crab.grinding(), "for the crab to take the shards");
        double[] c = ask(s -> new double[] {crab.getX(), crab.getY(), crab.getZ()});
        tp(c[0] + (c[0] - x) * 0.3 + 1.6, c[1] + 1.2, c[2] + (c[2] - z) * 0.3 + 1.6, c[0], c[1] + 0.2, c[2]);
        shot("cave-crab-grinds");
        until(1200, s -> !s.getLevel(UnderContent.UNDERCLAY).getEntitiesOfClass(ItemEntity.class, crab.getBoundingBox().inflate(6), i -> i.getItem().is(Clays.GROG.ball)).isEmpty(), "for the crab to leave grog");

        // A jar in the hall, as somebody would come on it.
        // Two places on the floor at one height and a step or two apart: one for the jar, one for whoever walks up to it.
        BlockPos[] pair = new BlockPos[2];
        for (int i = 0; i < floor.size() && pair[0] == null; i++) {
            BlockPos here = floor.get(i), next = floor.get((i + 1) % floor.size());
            if (here.getY() == next.getY() && !here.equals(next) && here.closerThan(next, 2.3) && !here.equals(torch) && !next.equals(torch)) {
                pair[0] = here;
                pair[1] = next;
            }
        }
        check(pair[0] != null, "no two places side by side on the floor round the pool: " + floor);
        BlockPos stands = pair[0], comes = pair[1];
        LurkingJar jar = ask(s -> {
            LurkingJar j = put(s.getLevel(UnderContent.UNDERCLAY), Beasts.JAR, stands.getX() + 0.5, stands.getY(), stands.getZ() + 0.5, false);
            j.finalizeSpawn(s.getLevel(UnderContent.UNDERCLAY), s.getLevel(UnderContent.UNDERCLAY).getCurrentDifficultyAt(stands), EntitySpawnReason.NATURAL, null);
            return j;
        });
        run("effect clear @a");
        tp(x + (stands.getX() + 0.5 - x) * 0.2, y + 1.6, z + (stands.getZ() + 0.5 - z) * 0.2, stands.getX() + 0.5, stands.getY() + 0.6, stands.getZ() + 0.5);
        shot("cave-jar-in-the-dark");
        run("effect give @a minecraft:night_vision 900 0 true");
        game.waitTicks(10);
        shot("cave-jar-asleep");
        check(ask(s -> !jar.awake()), "the jar woke for somebody who is not there");
        // Somebody walks up to it.
        run("gamemode survival @a");
        tp(comes.getX() + 0.5, comes.getY(), comes.getZ() + 0.5, stands.getX() + 0.5, stands.getY() + 0.6, stands.getZ() + 0.5);
        until(200, s -> jar.awake(), "for the jar to wake");
        game.waitTicks(6);
        game.takeScreenshot("cave-jar-bites");
        until(400, s -> me(s).getHealth() < me(s).getMaxHealth(), "for the jar to bite");
        run("gamemode spectator @a");
        server.runOnServer(s -> {
            for (Mob m : s.getLevel(UnderContent.UNDERCLAY).getEntitiesOfClass(Mob.class, new net.minecraft.world.phys.AABB(mid).inflate(40), m -> m instanceof Beast)) m.discard();
        });

        // The caves bring forth their own. Somebody stands in the hall for a few minutes.
        run("gamemode creative @a");
        tp(x, y + 2.5, z, x + 4, y + 2, z);
        game.runOnClient(mc -> mc.player.getAbilities().flying = true);
        check(ask(s -> Beasts.grotto(me(s).level(), me(s).getBoundingBox().inflate(Beasts.FAR)) == 0), "there are animals in the caves though mobs are not to spawn");
        run("gamerule spawn_mobs true");
        until(3600, s -> Beasts.grotto(me(s).level(), me(s).getBoundingBox().inflate(Beasts.FAR)) > 0, "for the caves to bring forth an animal");
        game.waitTicks(600);
        run("gamerule spawn_mobs false");
        List<Mob> born = ask(s -> me(s).level().getEntitiesOfClass(Mob.class, me(s).getBoundingBox().inflate(Beasts.FAR), m -> m instanceof Beast bb && bb.grotto()));
        check(!born.isEmpty() && born.size() <= Beasts.GROTTO_MOST - 1 + Beasts.GROTTO_LARGEST, born.size() + " animals of the caves were born");
        dev.clayfolk.Clayfolk.LOG.info("Cave beast client test: {} born in the caves: {}", born.size(), born.stream().map(m -> m.getType().toShortString() + " at " + m.blockPosition()).toList());
        run("gamemode spectator @a");
        Mob first = born.get(0);
        double[] p = ask(s -> new double[] {first.getX(), first.getY(), first.getZ()});
        tp(p[0] + 2.5, p[1] + 1.8, p[2] + 2.5, p[0], p[1] + 0.3, p[2]);
        shot("cave-born");
        run("effect clear @a");
    }
}

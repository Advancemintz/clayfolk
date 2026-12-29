package dev.clayfolk.under;

import dev.clayfolk.test.Steps;
import dev.clayfolk.under.beast.Beast;
import dev.clayfolk.under.beast.Beasts;
import dev.clayfolk.under.beast.GlazeBeetle;
import dev.clayfolk.under.beast.KilnMoth;
import dev.clayfolk.under.beast.LurkingJar;
import dev.clayfolk.under.beast.SherdCrab;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The four animals of the caves: what each does, and that the caves do not fill with them. */
public final class CaveBeastTests {
    /** A floor with walls of glass round it and a roof over it, so that nothing walks or flies out of the test. */
    private static void pen(GameTestHelper test, BlockState floor) {
        for (int x = 0; x < 8; x++) {
            for (int z = 0; z < 8; z++) {
                test.setBlock(x, 1, z, floor);
                test.setBlock(x, 6, z, Blocks.GLASS);
                if (x == 0 || x == 7 || z == 0 || z == 7) for (int y = 2; y < 6; y++) test.setBlock(x, y, z, Blocks.GLASS);
            }
        }
    }

    private static int lying(GameTestHelper test, Item what) {
        return test.getLevel().getEntitiesOfClass(ItemEntity.class, AABB.encapsulatingFullBlocks(test.absolutePos(new BlockPos(0, 1, 0)), test.absolutePos(new BlockPos(8, 6, 8))), e -> e.isAlive() && e.getItem().is(what))
                .stream().mapToInt(e -> e.getItem().getCount()).sum();
    }

    private static ServerPlayer player(GameTestHelper test, double x, double z) {
        ServerPlayer p = Steps.survivor(test);
        p.snapTo(test.absoluteVec(new Vec3(x, 2, z)));
        return p;
    }

    /** What a mob is after the world has been saved and opened again. */
    @SuppressWarnings("unchecked")
    private static <T extends Mob> T again(ServerLevel level, T mob) {
        TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
        mob.saveWithoutId(out);
        CompoundTag saved = out.buildResult();
        T fresh = (T) mob.getType().create(level, EntitySpawnReason.LOAD);
        fresh.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), saved));
        return fresh;
    }

    @GameTest(maxTicks = 600)
    public void aBeetleGoesToGlazeFeedsAndLeavesItsShell(GameTestHelper test) {
        pen(test, Blocks.STONE.defaultBlockState());
        ServerLevel level = test.getLevel();
        test.setBlock(5, 1, 5, Glazing.RAW_GLAZE);
        GlazeBeetle beetle = test.spawn(Beasts.BEETLE, new BlockPos(2, 2, 2));
        beetle.shell(Glaze.COBALT);
        test.assertTrue(again(level, beetle).shell() == Glaze.COBALT && !beetle.feeds(), "a beetle does not keep the colour of its shell");
        // Over many of them every glaze turns up.
        Set<Glaze> shells = new HashSet<>();
        for (int i = 0; i < 200; i++) shells.add(Beasts.BEETLE.create(level, EntitySpawnReason.NATURAL).shell());
        test.assertTrue(shells.size() == Glaze.values().length, "beetles come only in " + shells);
        BlockPos glaze = test.absolutePos(new BlockPos(5, 1, 5));
        test.succeedWhen(() -> {
            test.assertTrue(beetle.feeds() && beetle.distanceToSqr(glaze.getX() + 0.5, beetle.getY(), glaze.getZ() + 0.5) <= 2.7, "the beetle is not at the glaze: " + beetle.position() + ", feeds " + beetle.feeds());
            test.assertTrue(level.getBlockState(glaze).is(Glazing.RAW_GLAZE), "the beetle ate the glaze up");
            beetle.kill(level);
            test.assertTrue(lying(test, Glazing.BEETLE_SHELL) == 1, "a beetle left " + lying(test, Glazing.BEETLE_SHELL) + " shells");
        });
    }

    @GameTest(maxTicks = 600)
    public void aMothGoesToAFlameCirclesItAndLeavesAsh(GameTestHelper test) {
        pen(test, Blocks.STONE.defaultBlockState());
        ServerLevel level = test.getLevel();
        test.setBlock(5, 2, 5, Blocks.TORCH);
        BlockPos torch = test.absolutePos(new BlockPos(5, 2, 5));
        test.assertTrue(KilnMoth.flame(Blocks.TORCH.defaultBlockState()) && KilnMoth.flame(Blocks.LANTERN.defaultBlockState()) && KilnMoth.flame(Blocks.CAMPFIRE.defaultBlockState()) && KilnMoth.flame(Blocks.FIRE.defaultBlockState())
                && KilnMoth.flame(Blocks.LAVA.defaultBlockState()), "a moth does not know a flame");
        test.assertTrue(!KilnMoth.flame(Blocks.STONE.defaultBlockState()) && !KilnMoth.flame(Glazing.RAW_GLAZE.defaultBlockState()) && !KilnMoth.flame(Blocks.REDSTONE_TORCH.defaultBlockState()), "a moth takes something dim for a flame");
        KilnMoth moth = test.spawn(Beasts.MOTH, new BlockPos(2, 2, 2));
        test.assertTrue(moth.fireImmune() && moth instanceof Beast b && b.grotto(), "fire harms a moth");
        int[] near = {0};
        test.onEachTick(() -> {
            if (moth.flame != null && moth.flame.equals(torch) && moth.position().distanceTo(Vec3.atCenterOf(torch)) < 3.6) near[0]++;
        });
        test.succeedWhen(() -> {
            test.assertTrue(near[0] >= 100, "the moth was by the torch for " + near[0] + " ticks, and is at " + moth.position() + " with flame " + moth.flame);
            // It does not put the torch out, and it does not land on the fire and stay there.
            test.assertTrue(level.getBlockState(torch).is(Blocks.TORCH) && moth.isAlive() && moth.getHealth() == moth.getMaxHealth(), "the torch is gone, or the moth is hurt");
            moth.kill(level);
            int ash = lying(test, Glazing.MOTH_ASH);
            test.assertTrue(ash >= 1 && ash <= 2, "a moth left " + ash + " ash");
        });
    }

    @GameTest(maxTicks = 900)
    public void aCrabKeepsAwayPinchesOnceAndGrindsShards(GameTestHelper test) {
        pen(test, Blocks.STONE.defaultBlockState());
        ServerLevel level = test.getLevel();
        SherdCrab crab = test.spawn(Beasts.CRAB, new BlockPos(2, 2, 2));
        // It leaves a ball by itself only on shards, and takes none out of the ground.
        crab.ballIn = 1;
        crab.aiStep();
        test.assertTrue(lying(test, Clays.GROG.ball) == 0 && crab.ballIn == 100, "a crab leaves grog on stone");
        BlockPos under = crab.getBlockPosBelowThatAffectsMyMovement();
        level.setBlock(under, UnderContent.SHARDS.defaultBlockState(), 3);
        crab.ballIn = 1;
        crab.aiStep();
        test.assertTrue(lying(test, Clays.GROG.ball) == 1 && crab.ballIn >= SherdCrab.LEAST && level.getBlockState(under).is(UnderContent.SHARDS), "a crab on shards left " + lying(test, Clays.GROG.ball) + " balls");
        level.getEntitiesOfClass(ItemEntity.class, new AABB(under).inflate(8)).forEach(ItemEntity::discard);
        level.setBlock(under, Blocks.STONE.defaultBlockState(), 3);
        test.assertTrue(again(level, crab).ballIn == crab.ballIn, "a crab does not keep when its next ball is due");

        // Two blocks of shards on the ground: it fetches one, grinds it, and then the other.
        ItemEntity shards = new ItemEntity(level, test.absoluteVec(new Vec3(5.5, 2, 5.5)).x, test.absoluteVec(new Vec3(5.5, 2, 5.5)).y, test.absoluteVec(new Vec3(5.5, 2, 5.5)).z, new ItemStack(UnderContent.SHARDS_ITEM, 2));
        shards.setNoPickUpDelay();
        shards.setDeltaMovement(Vec3.ZERO);
        level.addFreshEntity(shards);
        int[] step = {0};
        long[] since = {0};
        ServerPlayer[] p = {null};
        float[] whole = {0};
        test.onEachTick(() -> {
            if (p[0] != null) p[0].doTick();
        });
        test.succeedWhen(() -> {
            if (step[0] == 0) {
                test.assertTrue(crab.grinding(), "the crab has not taken the shards: it is at " + test.relativeVec(crab.position()) + ", they at " + test.relativeVec(shards.position()) + (shards.isAlive() ? "" : ", gone"));
                test.assertTrue(shards.isAlive() && shards.getItem().getCount() == 1 && lying(test, Clays.GROG.ball) == 0, "it took more than one block, or has grog before it ground any");
                test.assertTrue(again(level, crab).grinding(), "a crab does not keep what it grinds");
                step[0] = 1;
            }
            if (step[0] == 1) {
                test.assertTrue(lying(test, Clays.GROG.ball) == 2 * SherdCrab.GROG && !crab.grinding() && !shards.isAlive(), "two blocks of shards are not " + 2 * SherdCrab.GROG + " balls of grog yet: " + lying(test, Clays.GROG.ball));
                // Somebody comes into its corner. It goes to the far side.
                p[0] = player(test, crab.getX() - test.absoluteVec(Vec3.ZERO).x, crab.getZ() - test.absoluteVec(Vec3.ZERO).z);
                whole[0] = p[0].getHealth();
                step[0] = 2;
            }
            if (step[0] == 2) {
                test.assertTrue(crab.distanceTo(p[0]) > 3.5 && p[0].getHealth() == whole[0] && crab.getTarget() == null, "the crab stays by somebody: " + crab.distanceTo(p[0]));
                // Hit, it comes back and pinches.
                crab.hurtServer(level, level.damageSources().playerAttack(p[0]), 1);
                test.assertTrue(crab.getTarget() == p[0] || crab.getLastHurtByMob() == p[0], "a crab that is hit does not mind");
                since[0] = level.getGameTime();
                step[0] = 3;
            }
            if (step[0] == 3) {
                test.assertTrue(p[0].getHealth() < whole[0], "the crab has not pinched");
                // Once is enough for it.
                test.assertTrue(crab.getTarget() == null, "the crab goes on at them");
                Steps.leave(p[0]);
                p[0] = null;
                step[0] = 4;
            }
        });
    }

    @GameTest(maxTicks = 900)
    public void aJarIsAJarUntilSomebodyComesNear(GameTestHelper test) {
        pen(test, Blocks.STONE.defaultBlockState());
        ServerLevel level = test.getLevel();
        LurkingJar jar = test.spawn(Beasts.JAR, new BlockPos(2, 2, 2));
        Vec3 stood = jar.position();
        ServerPlayer p = player(test, 6.5, 6.5);
        float whole = p.getHealth();
        int[] step = {0};
        long[] since = {level.getGameTime()};
        test.onEachTick(p::doTick);
        test.succeedWhen(() -> {
            // Each step waits until what it asks for is so. A step that is done goes straight on to the next, which then waits in its turn.
            java.util.function.LongSupplier waited = () -> level.getGameTime() - since[0];
            if (step[0] == 0) {
                // Somebody across the room: it does not stir.
                test.assertTrue(waited.getAsLong() >= 40, "waiting");
                test.assertTrue(!jar.awake() && jar.position().distanceTo(stood) < 0.05 && jar.getTarget() == null && !jar.isPushable(), "a jar stirs with nobody near");
                // Somebody who sneaks can walk right up to it.
                p.setShiftKeyDown(true);
                p.snapTo(stood.x + 1.5, stood.y, stood.z + 1.5);
                since[0] = level.getGameTime();
                step[0] = 1;
            }
            if (step[0] == 1) {
                test.assertTrue(waited.getAsLong() >= 40, "waiting");
                test.assertTrue(!jar.awake() && p.getHealth() == whole, "a jar wakes for somebody who sneaks");
                // They stand up.
                p.setShiftKeyDown(false);
                since[0] = level.getGameTime();
                step[0] = 2;
            }
            if (step[0] == 2) {
                test.assertTrue(jar.awake() && jar.getTarget() == p, "the jar does not wake");
                test.assertTrue(p.getHealth() < whole, "the jar has not bitten");
                test.assertTrue(again(level, jar).awake(), "a jar does not keep that it is awake");
                // They get away. It sets itself down and is a jar again, square to the world.
                p.snapTo(stood.x + 40, stood.y, stood.z);
                since[0] = level.getGameTime();
                step[0] = 3;
            }
            if (step[0] == 3) {
                test.assertTrue(!jar.awake() && jar.getTarget() == null && Math.abs(jar.getYRot() % 90) < 0.01f, "the jar has not settled: awake " + jar.awake() + ", turned " + jar.getYRot());
                // A blow wakes it, whoever sneaks.
                p.setShiftKeyDown(true);
                p.snapTo(jar.getX() + 1.5, jar.getY(), jar.getZ());
                jar.hurtServer(level, level.damageSources().playerAttack(p), 1);
                test.assertTrue(jar.awake() && jar.getTarget() == p, "a blow does not wake a jar");
                // In a creative player it takes no interest.
                p.setGameMode(GameType.CREATIVE);
                since[0] = level.getGameTime();
                step[0] = 4;
            }
            if (step[0] == 4) {
                test.assertTrue(!jar.awake(), "the jar is still after somebody it cannot hurt");
                jar.kill(level);
                int shards = lying(test, UnderContent.SHARDS_ITEM);
                test.assertTrue(shards >= 1 && shards <= 3, "a jar left " + shards + " shards");
                Steps.leave(p);
            }
        });
    }

    /**
     * The count the plan asks for. Somebody stands over caves for eight hours, with a try every ten seconds: there are never more
     * animals of the caves about than {@link Beasts#GROTTO_MOST} less one and one lot, all of them are under the ground, and the
     * animals of the land are counted apart from them. Then the same in the Shardwastes, where crabs walk in the open too.
     */
    @GameTest(maxTicks = 2400)
    public void theCavesDoNotFillWithBeasts(GameTestHelper test) {
        ServerLevel below = Below.open(test.getLevel().getServer());
        Lands lands = ((UnderGenerator) below.getChunkSource().getGenerator()).lands();
        // Wet land far from where anything else is tried, and Shardwastes far from the lair.
        BlockPos wet = null, waste = null;
        search:
        for (int x = -40000; x > -60000; x -= 160) {
            for (int z = -40000; z > -44000; z -= 160) {
                boolean good = true;
                for (int dx = -80; dx <= 80 && good; dx += 16) for (int dz = -80; dz <= 80 && good; dz += 16) good = lands.land(x + dx, z + dz) == Lands.Land.COIL_DOWNS || lands.land(x + dx, z + dz) == Lands.Land.SLIPMARSH;
                if (good) {
                    wet = new BlockPos(x, 0, z);
                    break search;
                }
            }
        }
        BlockPos lair = Lair.at(lands);
        search:
        for (int far = 600; far < 4000; far += 40) {
            for (double turn = 0; turn < Math.PI * 2; turn += 0.1) {
                int x = lands.kilnX + (int) (Math.cos(turn) * far), z = lands.kilnZ + (int) (Math.sin(turn) * far);
                boolean good = lair == null || Math.hypot(lair.getX() - x, lair.getZ() - z) > 400;
                for (int dx = -80; dx <= 80 && good; dx += 16) for (int dz = -80; dz <= 80 && good; dz += 16) good = lands.land(x + dx, z + dz) == Lands.Land.SHARDWASTES;
                if (good) {
                    waste = new BlockPos(x, 0, z);
                    break search;
                }
            }
        }
        test.assertTrue(wet != null && waste != null, "no land to try this in: wet " + wet + ", Shardwastes " + waste);
        BlockPos[] mids = {wet, waste};
        int wide = 5;
        for (BlockPos mid : mids) for (int x = -wide; x <= wide; x++) for (int z = -wide; z <= wide; z++) below.setChunkForced((mid.getX() >> 4) + x, (mid.getZ() >> 4) + z, true);
        boolean[] done = {false};
        test.onEachTick(() -> {
            if (done[0]) return;
            for (BlockPos mid : mids) for (int x = -wide; x <= wide; x++) for (int z = -wide; z <= wide; z++) if (!below.isPositionEntityTicking(new BlockPos(((mid.getX() >> 4) + x << 4) + 8, 0, ((mid.getZ() >> 4) + z << 4) + 8))) return;
            done[0] = true;
            RandomSource random = RandomSource.create(5);
            for (BlockPos mid : mids) {
                boolean open = mid == mids[1];
                AABB all = new AABB(mid).inflate(Beasts.FAR, 512, Beasts.FAR);
                int born = 0, most = 0, lots = 0, close = 0, up = 0;
                for (int i = 0; i < 2880; i++) {
                    int before = Beasts.grotto(below, all);
                    int n = Beasts.under(below, mid.getX() + 0.5, mid.getZ() + 0.5, random);
                    test.assertTrue(n <= Beasts.GROTTO_LARGEST, n + " were born at once");
                    test.assertTrue(n == 0 || before < Beasts.GROTTO_MOST, "some were born with " + before + " about");
                    born += n;
                    if (n > 0) lots++;
                    most = Math.max(most, before + n);
                }
                List<Mob> beasts = below.getEntitiesOfClass(Mob.class, all, m -> m instanceof Beast);
                for (int x = -80; x <= 32; x += 8) {
                    for (int z = -80; z <= 32; z += 8) {
                        AABB part = new AABB(mid.getX() + x, -64, mid.getZ() + z, mid.getX() + x + 48, 512, mid.getZ() + z + 48);
                        close = Math.max(close, (int) beasts.stream().filter(m -> part.contains(m.position())).count());
                    }
                }
                Set<EntityType<?>> kinds = new HashSet<>();
                for (Mob m : beasts) {
                    BlockPos at = m.blockPosition();
                    kinds.add(m.getType());
                    int ground = lands.height(at.getX(), at.getZ());
                    test.assertTrue(m instanceof Beast b && b.grotto() && !b.kept() && Beasts.GROTTO.contains(m.getType()), m + " is no animal of the caves");
                    double far = Math.hypot(m.getX() - mid.getX() - 0.5, m.getZ() - mid.getZ() - 0.5);
                    test.assertTrue(far > Beasts.NEAREST - 6 && far < Beasts.FARTHEST + 6, m + " was born " + far + " blocks away");
                    test.assertTrue(below.getFluidState(at).isEmpty() && below.getBlockState(at.below()).isFaceSturdy(below, at.below(), Direction.UP), m + " was born in the slip or on nothing");
                    if (at.getY() > ground - Beasts.DEEP) {
                        up++;
                        test.assertTrue(open && m.getType() == Beasts.CRAB && at.getY() == ground + 1, m + " was born in the open, with the ground at " + ground);
                    }
                }
                String said = (open ? "in the Shardwastes " : "in wet land ") + born + " born in " + lots + " lots, " + beasts.size() + " there, at most " + most + " at once, at most " + close + " in three by three chunks, " + up
                        + " in the open, of " + kinds.size() + " kinds";
                dev.clayfolk.Clayfolk.LOG.info("Cave beast tests: after eight hours of tries {}", said);
                test.assertTrue(beasts.size() == born && born >= Beasts.GROTTO_MOST && most <= Beasts.GROTTO_MOST - 1 + Beasts.GROTTO_LARGEST && close <= Beasts.GROTTO_ROOM - 1 + Beasts.GROTTO_LARGEST, "after eight hours of tries " + said);
                test.assertTrue(open == up > 0, "crabs in the open: " + up);
                // They are not counted with the animals of the land, and do not keep those from being born.
                test.assertTrue(Beasts.wild(below, all) == 0 && Beasts.grotto(below, all) == born, "the animals of the caves are counted as those of the land");
                beasts.get(0).setPersistenceRequired();
                test.assertTrue(Beasts.grotto(below, all) == born - 1, "a kept one is counted as wild");
                beasts.forEach(Mob::discard);
                // Which kind comes first is chance. Over a few more rounds all four turn up.
                for (int round = 0; round < 8 && kinds.size() < 4; round++) {
                    for (int i = 0; i < 300; i++) Beasts.under(below, mid.getX() + 0.5, mid.getZ() + 0.5, random);
                    for (Mob m : below.getEntitiesOfClass(Mob.class, all, m -> m instanceof Beast)) {
                        kinds.add(m.getType());
                        m.discard();
                    }
                }
                test.assertTrue(kinds.size() == 4, "only " + kinds + " were born");
            }

            // A bed in a cave: no jar is born within its quiet. The others are.
            BlockPos mid = mids[0];
            AABB all = new AABB(mid).inflate(Beasts.FAR, 512, Beasts.FAR);
            BlockPos bed = null;
            for (int i = 0; i < 400 && bed == null; i++) {
                Beasts.under(below, mid.getX() + 0.5, mid.getZ() + 0.5, random);
                for (Mob m : below.getEntitiesOfClass(Mob.class, all, m -> m instanceof Beast)) {
                    bed = m.blockPosition();
                    m.discard();
                }
            }
            test.assertTrue(bed != null, "no cave to put a bed in");
            below.setBlock(bed, Blocks.BED.red().defaultBlockState().setValue(net.minecraft.world.level.block.BedBlock.PART, net.minecraft.world.level.block.state.properties.BedPart.HEAD), 3);
            int jars = 0, others = 0;
            for (int round = 0; round < 10; round++) {
                for (int i = 0; i < 300; i++) Beasts.under(below, bed.getX() + 0.5, bed.getZ() + 0.5, random);
                for (Mob m : below.getEntitiesOfClass(Mob.class, new AABB(bed).inflate(Beasts.FAR, 512, Beasts.FAR), m -> m instanceof Beast)) {
                    if (m.blockPosition().closerThan(bed, Beasts.QUIET - 5)) {
                        if (m.getType() == Beasts.JAR) jars++;
                        else others++;
                    }
                    m.discard();
                }
            }
            below.setBlock(bed, Blocks.AIR.defaultBlockState(), 3);
            test.assertTrue(jars == 0 && others > 0, jars + " jars and " + others + " others were born near a bed");
            for (BlockPos m : mids) for (int x = -wide; x <= wide; x++) for (int z = -wide; z <= wide; z++) below.setChunkForced((m.getX() >> 4) + x, (m.getZ() >> 4) + z, false);
            test.assertTrue(Beasts.CAVES.stream().allMatch(h -> h.most() <= Beasts.GROTTO_LARGEST && h.least() >= 1 && Beasts.GROTTO.contains(h.type())) && Beasts.CAVES.size() == 4, "the caves have the wrong animals");
            test.succeed();
        });
    }
}

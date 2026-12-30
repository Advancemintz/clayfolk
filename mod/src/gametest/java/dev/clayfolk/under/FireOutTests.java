package dev.clayfolk.under;

import dev.clayfolk.test.Steps;
import dev.clayfolk.under.beast.Baked;
import dev.clayfolk.under.beast.Beasts;
import dev.clayfolk.under.beast.Crackhound;
import dev.clayfolk.under.beast.Gargoyle;
import dev.clayfolk.under.beast.KilnOx;
import dev.clayfolk.under.beast.Sherdling;
import dev.clayfolk.under.beast.Steamer;
import dev.clayfolk.under.boss.Bosses;
import dev.clayfolk.under.boss.BottleKiln;
import dev.clayfolk.under.boss.OldCrazing;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Where the King's fire is out, all that he baked stands as statues. Each test here puts the fire out in the whole
 * test world for a while, so each runs in a batch of its own and puts things back as they were.
 */
public final class FireOutTests {
    /** A floor with walls of glass round it. */
    private static void pen(GameTestHelper test, int high) {
        for (int x = 0; x < 8; x++) {
            for (int z = 0; z < 8; z++) {
                test.setBlock(x, 1, z, Blocks.STONE);
                if (x == 0 || x == 7 || z == 0 || z == 7) for (int y = 2; y < 2 + high; y++) test.setBlock(x, y, z, Blocks.GLASS);
            }
        }
    }

    private static AABB box(GameTestHelper test) {
        return AABB.encapsulatingFullBlocks(test.absolutePos(new BlockPos(-2, 0, -2)), test.absolutePos(new BlockPos(10, 14, 10)));
    }

    private static int lying(GameTestHelper test, Item what) {
        return test.getLevel().getEntitiesOfClass(ItemEntity.class, box(test), e -> e.isAlive() && e.getItem().is(what)).stream().mapToInt(e -> e.getItem().getCount()).sum();
    }

    /**
     * Puts the fire out everywhere while {@code on} says so, and gives back what puts things as they were. If the test
     * is given up half way, the fire burns again by itself when its time is over.
     */
    private static Runnable hold(GameTestHelper test, boolean[] on, int ticks) {
        Predicate<ServerLevel> before = Baked.out();
        ServerLevel here = test.getLevel();
        long until = here.getGameTime() + ticks;
        Baked.out(level -> on[0] && here.getGameTime() < until);
        return () -> Baked.out(before);
    }

    /** Runs this every tick until it fails once. What failed first is what the test says, not what the next tick made of it. */
    private static void each(GameTestHelper test, Runnable step) {
        RuntimeException[] failed = {null};
        test.onEachTick(() -> {
            if (failed[0] != null) throw failed[0];
            try {
                step.run();
            } catch (RuntimeException e) {
                failed[0] = e;
                throw e;
            }
        });
    }

    private static boolean stands(LivingEntity mob, Vec3 at) {
        return mob.position().distanceToSqr(at) < 1e-4;
    }

    /** That nothing moves it: not a push, not a blow that throws, and that nothing makes it hot. */
    private static void firm(GameTestHelper test, LivingEntity mob, ServerPlayer p, String who) {
        firm(test, mob, p, who, true);
    }

    /** {@code fireproof} is false for shards that walk: fire harmed those before, and still does. */
    private static void firm(GameTestHelper test, LivingEntity mob, ServerPlayer p, String who, boolean fireproof) {
        ServerLevel level = test.getLevel();
        DamageSource blow = level.damageSources().playerAttack(p);
        mob.push(0.6, 0, 0.6);
        mob.knockback(1, 1, 0, blow, 1);
        Vec3 v = mob.getDeltaMovement();
        test.assertTrue(v.x == 0 && v.z == 0 && !mob.isPushable() && !mob.isPushedByFluid(), who + " can be pushed: it moves " + v);
        float had = mob.getHealth();
        Crazing.heat(mob);
        test.assertTrue(!fireproof || !mob.hurtServer(level, level.damageSources().inFire(), 5) && mob.getHealth() == had, "fire harms " + who);
        test.assertTrue(!Crazing.hot(mob) && !Crazing.douse(mob) && !Crazing.crazed(mob), who + " is hot");
    }

    @GameTest(environment = "clayfolk-test:fire_out_beasts", maxTicks = 1200)
    public void whereTheFireIsOutTheBakedAnimalsStandAsStatuesAndNoneAreBorn(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        pen(test, 6);
        boolean[] on = {false};
        Runnable back = hold(test, on, 1200);
        ServerPlayer p = Steps.survivor(test);
        p.snapTo(test.absoluteVec(new Vec3(6.5, 2, 6.5)));
        Crackhound hound = test.spawn(Beasts.CRACKHOUND, new Vec3(1.5, 2, 1.5));
        Steamer steamer = test.spawn(Beasts.STEAMER, new Vec3(1.5, 2, 5.5));
        KilnOx ox = test.spawn(Beasts.KILN_OX, new Vec3(5.5, 2, 1.5));
        List<Mob> all = new ArrayList<>(List.of(hound, steamer, ox));
        test.assertTrue(Beasts.fired(Beasts.CRACKHOUND) && Beasts.fired(Beasts.GARGOYLE) && Beasts.fired(Beasts.SHERDLING) && !Beasts.fired(Beasts.HOUND) && !Beasts.fired(Beasts.CRAB), "the wrong animals are the King's");

        // The dry land the births are tried in: Kilnlands all round.
        ServerLevel below = Below.open(level.getServer());
        Lands lands = ((UnderGenerator) below.getChunkSource().getGenerator()).lands();
        BlockPos found = null;
        double turnBack = Math.atan2(-lands.kilnZ, -lands.kilnX);
        search:
        for (int far = 500; far < 1200; far += 60) {
            for (double turn = -0.6; turn <= 0.6; turn += 0.15) {
                int x = lands.kilnX + (int) (Math.cos(turnBack + turn) * far), z = lands.kilnZ + (int) (Math.sin(turnBack + turn) * far);
                boolean good = true;
                for (int dx = -48; dx <= 48 && good; dx += 16) for (int dz = -48; dz <= 48 && good; dz += 16) good = lands.land(x + dx, z + dz) == Lands.Land.KILNLANDS;
                if (good) {
                    found = new BlockPos(x, 0, z);
                    break search;
                }
            }
        }
        test.assertTrue(found != null, "no Kilnlands to try this in");
        BlockPos dry = found;
        int cx = dry.getX() >> 4, cz = dry.getZ() >> 4;
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) below.setChunkForced(cx + x, cz + z, true);
        AABB land = new AABB(dry).inflate(40, 512, 40);

        int[] step = {0}, wait = {0};
        Vec3[] at = new Vec3[4];
        Gargoyle[] bird = new Gargoyle[1];
        each(test, () -> {
            switch (step[0]) {
                case 0 -> {
                    // While the fire burns they are as they always were: the hound has seen the player.
                    if (hound.getTarget() != p) return;
                    test.assertTrue(!Baked.cold(hound) && !Baked.cold(ox) && hound.isPushable() && !Baked.fireOut(level), "they are statues before the fire is out");
                    // One hangs in the air when the fire goes out.
                    Gargoyle g = test.spawn(Beasts.GARGOYLE, new Vec3(4, 6, 4));
                    g.setNoGravity(true);
                    bird[0] = g;
                    all.add(g);
                    on[0] = true;
                    wait[0] = 0;
                    step[0] = 1;
                }
                case 1 -> {
                    for (Mob m : all) if (!Baked.cold(m)) return;
                    // What they were doing carries them a step further. Then they stand.
                    if (++wait[0] < 20) return;
                    test.assertTrue(Baked.fireOut(level) && Baked.fireOut(below), "the fire is not out in every level");
                    test.assertTrue(hound.getTarget() == null && steamer.getTarget() == null && bird[0].getTarget() == null && !bird[0].isNoGravity(), "a statue is after somebody, or hangs in the air");
                    // The player stands in the hound's mouth.
                    p.snapTo(hound.position());
                    p.setHealth(p.getMaxHealth());
                    for (int i = 0; i < 3; i++) at[i] = all.get(i).position();
                    wait[0] = 0;
                    step[0] = 2;
                }
                case 2 -> {
                    if (++wait[0] < 80) return;
                    // By now a player who has just come can be hurt. Nobody was.
                    test.assertTrue(p.getHealth() == p.getMaxHealth() && p.getRemainingFireTicks() <= 0, "a statue harmed the player: " + p.getHealth());
                    test.assertTrue(p.hurtServer(level, level.damageSources().generic(), 1), "the player could not have been harmed");
                    for (int i = 0; i < 3; i++) test.assertTrue(stands(all.get(i), at[i]) && all.get(i).getTarget() == null, all.get(i).getType().toShortString() + " moved from " + at[i] + " to " + all.get(i).position());
                    // The one in the air came down, whole, and stands where it landed.
                    Gargoyle g = bird[0];
                    test.assertTrue(g.isAlive() && g.onGround() && g.getHealth() == g.getMaxHealth() && Math.abs(g.getY() - test.absoluteVec(new Vec3(0, 2, 0)).y) < 0.01, "the gargoyle is at " + test.relativeVec(g.position()) + " with " + g.getHealth());
                    at[3] = g.position();
                    for (Mob m : all) firm(test, m, p, m.getType().toShortString());
                    // A blow harms it, and it does not turn on whoever struck.
                    float had = hound.getHealth();
                    test.assertTrue(hound.hurtServer(level, level.damageSources().playerAttack(p), 6) && hound.getHealth() < had, "a blow did not harm a statue");
                    // No more of them are born in the dry lands.
                    step[0] = 3;
                }
                case 3 -> {
                    for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) if (!below.isPositionEntityTicking(new BlockPos((cx + x << 4) + 8, 0, (cz + z << 4) + 8))) return;
                    var random = net.minecraft.util.RandomSource.create(5);
                    int born = 0;
                    for (int i = 0; i < 300; i++) born += Beasts.tryAt(below, dry.offset(random.nextInt(17) - 8, 0, random.nextInt(17) - 8), random, 0);
                    test.assertTrue(born == 0 && below.getEntitiesOfClass(Mob.class, land, m -> m instanceof dev.clayfolk.under.beast.Beast).isEmpty(), born + " were born in the Kilnlands with the fire out");
                    wait[0] = 0;
                    step[0] = 4;
                }
                case 4 -> {
                    if (++wait[0] < 5) return;
                    step[0] = 5;
                    for (int i = 0; i < 4; i++) test.assertTrue(stands(all.get(i), at[i]) && all.get(i).getTarget() == null, all.get(i).getType().toShortString() + " moved after a blow, from " + at[i] + " to " + all.get(i).position());
                    // It can be broken for what it leaves.
                    ox.hurtServer(level, level.damageSources().playerAttack(p), 1000);
                    int shards = lying(test, UnderContent.SHARDS.asItem());
                    test.assertTrue(!ox.isAlive() && shards >= 2, "a kiln ox that was broken left " + shards + " shards");
                    all.remove(ox);
                    // The fire burns again: that is never so in a game, but it shows that nothing else held them.
                    on[0] = false;
                    var random = net.minecraft.util.RandomSource.create(6);
                    int born = 0;
                    for (int i = 0; i < 300 && born == 0; i++) born += Beasts.tryAt(below, dry.offset(random.nextInt(17) - 8, 0, random.nextInt(17) - 8), random, 0);
                    List<Mob> there = below.getEntitiesOfClass(Mob.class, land, m -> m instanceof dev.clayfolk.under.beast.Beast);
                    test.assertTrue(born > 0 && there.size() == born && there.stream().allMatch(m -> Beasts.fired(m.getType())), born + " were born in the Kilnlands with the fire burning, and " + there.size() + " are there");
                    there.forEach(Mob::discard);
                }
                default -> {
                    if (Baked.cold(hound) || hound.getTarget() != p) return;
                    for (Mob m : all) m.discard();
                    level.getEntitiesOfClass(ItemEntity.class, box(test)).forEach(ItemEntity::discard);
                    for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) below.setChunkForced(cx + x, cz + z, false);
                    Steps.leave(p);
                    back.run();
                    test.succeed();
                }
            }
        });
    }

    @GameTest(environment = "clayfolk-test:fire_out_kiln", maxTicks = 600)
    public void whereTheFireIsOutASherdlingStaysDownAndTheBottleKilnIsOutForGood(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        pen(test, 6);
        boolean[] on = {false};
        Runnable back = hold(test, on, 600);
        Function<ServerLevel, Mob> spat = BottleKiln.spits();
        int[] asked = {0};
        BottleKiln.spits(l -> {
            asked[0]++;
            return EntityTypes.PIG.create(l, EntitySpawnReason.EVENT);
        });
        ServerPlayer p = Steps.survivor(test);
        p.snapTo(test.absoluteVec(new Vec3(6.5, 2, 6.5)));
        p.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 2000, 4));
        DamageSource blow = level.damageSources().playerAttack(p);
        BottleKiln kiln = test.spawn(Bosses.BOTTLE_KILN, new Vec3(4, 2, 4));
        Sherdling stands = test.spawn(Beasts.SHERDLING, new Vec3(1.5, 2, 1.5)), lies = test.spawn(Beasts.SHERDLING, new Vec3(1.5, 2, 6.5));
        int[] step = {0}, wait = {0};
        Vec3[] at = new Vec3[3];
        each(test, () -> {
            switch (step[0]) {
                case 0 -> {
                    if (++wait[0] < 5) return;
                    test.assertTrue(kiln.lit() && !Baked.cold(kiln) && !Baked.cold(stands), "the kiln is out before the fire is");
                    // One is struck down while the fire burns. It would get up in a moment.
                    lies.hurtServer(level, blow, 1000);
                    test.assertTrue(lies.isAlive() && lies.heap(), "a sherdling that was struck down is not a heap");
                    lies.risesIn = 30;
                    on[0] = true;
                    step[0] = 1;
                }
                case 1 -> {
                    if (!Baked.cold(kiln) || !Baked.cold(stands) || !Baked.cold(lies)) return;
                    step[0] = 2;
                    wait[0] = 0;
                }
                case 2 -> {
                    // A tick later the kiln knows that its fire is out. What they were doing carries them a step further, and then they stand.
                    if (++wait[0] < 20) return;
                    test.assertTrue(!kiln.lit() && kiln.getTarget() == null && stands.getTarget() == null, "the kiln burns, or a statue is after somebody");
                    // It would light itself and spit now, and the player stands against it.
                    kiln.outFor = 1;
                    kiln.spitsIn = 1;
                    p.clearFire();
                    p.snapTo(kiln.getX() + 1.3, kiln.getY(), kiln.getZ());
                    at[0] = kiln.position();
                    at[1] = stands.position();
                    at[2] = lies.position();
                    wait[0] = 0;
                    step[0] = 3;
                }
                case 3 -> {
                    if (++wait[0] < 60) return;
                    step[0] = 4;
                    test.assertTrue(!kiln.lit() && asked[0] == 0 && kiln.spat(level) == 0, "the kiln lit itself or spat: asked " + asked[0] + " times");
                    test.assertTrue(p.getRemainingFireTicks() <= 0, "the kiln set the player alight");
                    test.assertTrue(stands(kiln, at[0]) && stands(stands, at[1]) && stands(lies, at[2]), "one of them moved");
                    test.assertTrue(lies.isAlive() && lies.heap(), "a heap got up with the fire out");
                    firm(test, kiln, p, "the kiln");
                    firm(test, stands, p, "a sherdling", false);
                    // Blows harm the kiln now, as they harm anything.
                    float had = kiln.getHealth();
                    test.assertTrue(kiln.hurtServer(level, blow, 20) && kiln.getHealth() < had, "a blow did not harm a kiln whose fire is out for good");
                    // One that is struck down now does not lie there to get up: it is broken, and leaves what it leaves.
                    stands.hurtServer(level, blow, 1000);
                    int left = lying(test, UnderContent.SHARDS.asItem()) + lying(test, Clays.GROG.ball);
                    test.assertTrue(!stands.isAlive() && !stands.heap() && left >= 1, "a cold sherdling that was struck down is a heap, or left " + left);
                    // A heap breaks at a blow, and is not moved by it.
                    test.assertTrue(lies.hurtServer(level, blow, 1) && !lies.isAlive(), "a blow did not break a cold heap");
                    int more = lying(test, UnderContent.SHARDS.asItem()) + lying(test, Clays.GROG.ball);
                    test.assertTrue(more > left, "a cold heap that was broken left nothing");
                    kiln.hurtServer(level, blow, 1000);
                    int cones = lying(test, Cones.EMBER);
                    test.assertTrue(!kiln.isAlive() && cones == 1, "the kiln left " + cones + " ember cones");
                }
                default -> {
                    level.getEntitiesOfClass(ItemEntity.class, box(test)).forEach(ItemEntity::discard);
                    level.getEntitiesOfClass(net.minecraft.world.entity.ExperienceOrb.class, box(test)).forEach(net.minecraft.world.entity.Entity::discard);
                    BottleKiln.spits(spat);
                    Steps.leave(p);
                    back.run();
                    test.succeed();
                }
            }
        });
    }

    @GameTest(environment = "clayfolk-test:fire_out_crazing", maxTicks = 600)
    public void whereTheFireIsOutOldCrazingStandsAndEachLengthBreaksForGood(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        pen(test, 4);
        boolean[] on = {false};
        Runnable back = hold(test, on, 600);
        ServerPlayer p = Steps.survivor(test);
        p.snapTo(test.absoluteVec(new Vec3(6.5, 2, 6.5)));
        DamageSource blow = level.damageSources().playerAttack(p);
        OldCrazing boss = test.spawn(Bosses.OLD_CRAZING, new Vec3(4, 2, 4));
        int[] step = {0}, wait = {0};
        List<OldCrazing.Part> body = new ArrayList<>();
        List<Vec3> at = new ArrayList<>();
        each(test, () -> {
            switch (step[0]) {
                case 0 -> {
                    if (boss.body().size() < OldCrazing.PARTS) return;
                    body.addAll(boss.body());
                    // One length is struck down while the fire burns. It would get up in a moment.
                    OldCrazing.Part down = body.get(6);
                    down.hurtServer(level, blow, 1000);
                    test.assertTrue(down.isAlive() && down.heap(), "a length that was struck down is not a heap");
                    down.risesIn = 30;
                    on[0] = true;
                    step[0] = 1;
                }
                case 1 -> {
                    if (!Baked.cold(boss)) return;
                    for (OldCrazing.Part part : body) if (!Baked.cold(part)) return;
                    step[0] = 2;
                    wait[0] = 0;
                }
                case 2 -> {
                    // They come to rest, and the player has been here long enough to be hurt.
                    if (++wait[0] < 70) return;
                    test.assertTrue(boss.getTarget() == null, "a statue is after somebody");
                    at.add(boss.position());
                    for (OldCrazing.Part part : body) at.add(part.position());
                    // The player stands in a length that would cut.
                    p.snapTo(body.get(0).position());
                    p.setHealth(p.getMaxHealth());
                    wait[0] = 0;
                    step[0] = 3;
                }
                case 3 -> {
                    if (++wait[0] < 45) return;
                    test.assertTrue(p.getHealth() == p.getMaxHealth(), "a cold length cut the player: " + p.getHealth());
                    test.assertTrue(p.hurtServer(level, level.damageSources().generic(), 1), "the player could not have been harmed");
                    test.assertTrue(stands(boss, at.get(0)), "the head moved");
                    for (int i = 0; i < body.size(); i++) test.assertTrue(stands(body.get(i), at.get(i + 1)), "a length moved from " + at.get(i + 1) + " to " + body.get(i).position());
                    test.assertTrue(body.get(6).isAlive() && body.get(6).heap() && boss.left() == OldCrazing.PARTS, "a heap got up with the fire out, or a length is gone");
                    firm(test, boss, p, "the head");
                    firm(test, body.get(1), p, "a length", false);
                    // The head is not harmed while a length is left, as before.
                    test.assertTrue(!boss.hurtServer(level, blow, 10) && boss.getHealth() == boss.getMaxHealth(), "the head was harmed while it has a body");
                    // A length that is struck down now is gone for good, and so is a heap at the first blow.
                    body.get(0).hurtServer(level, blow, 1000);
                    test.assertTrue(!body.get(0).isAlive() && boss.left() == OldCrazing.PARTS - 1, "a cold length that was struck down is still there: " + boss.left() + " left");
                    test.assertTrue(body.get(6).hurtServer(level, blow, 1) && !body.get(6).isAlive() && boss.left() == OldCrazing.PARTS - 2, "a blow did not break a cold heap: " + boss.left() + " left");
                    wait[0] = 0;
                    step[0] = 4;
                }
                case 4 -> {
                    // No length grows back.
                    if (++wait[0] < 25) return;
                    step[0] = 5;
                    test.assertTrue(boss.body().size() == OldCrazing.PARTS - 2 && boss.left() == OldCrazing.PARTS - 2, "it has " + boss.body().size() + " lengths again");
                    for (int i = 1; i < 6; i++) body.get(i).hurtServer(level, blow, 1000);
                    test.assertTrue(boss.left() == 0 && boss.body().isEmpty(), boss.left() + " lengths are left");
                    float had = boss.getHealth();
                    test.assertTrue(boss.hurtServer(level, blow, 10) && boss.getHealth() < had && stands(boss, at.get(0)), "the head cannot be harmed though it has no body, or the blow moved it");
                    // Broken, it does not lie there to get up. It leaves its cone.
                    boss.hurtServer(level, blow, 1000);
                    int cones = lying(test, Cones.SHARD);
                    test.assertTrue(!boss.isAlive() && !boss.heap() && cones == 1, "the head left " + cones + " shard cones");
                }
                default -> {
                    level.getEntitiesOfClass(ItemEntity.class, box(test)).forEach(ItemEntity::discard);
                    level.getEntitiesOfClass(net.minecraft.world.entity.ExperienceOrb.class, box(test)).forEach(net.minecraft.world.entity.Entity::discard);
                    Steps.leave(p);
                    back.run();
                    test.succeed();
                }
            }
        });
    }
}

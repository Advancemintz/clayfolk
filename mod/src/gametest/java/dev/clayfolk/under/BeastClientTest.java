package dev.clayfolk.under;

import dev.clayfolk.under.beast.Beast;
import dev.clayfolk.under.beast.Beasts;
import dev.clayfolk.under.beast.ClayPigeon;
import dev.clayfolk.under.beast.MarshHound;
import dev.clayfolk.under.beast.Potbelly;
import dev.clayfolk.under.beast.Urnback;
import dev.clayfolk.under.beast.WildLump;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

/**
 * Stands the six soft animals in a row to be looked at, then lets them do what they do: gives a bucket to a potbelly, rides an urnback,
 * walks up to pigeons, sets hounds on a potbelly and a lump by a fire. Last it goes below and waits for the land to bring some forth.
 */
public final class BeastClientTest extends UnderPlay {
    /** Puts one on the place to build on. One that stands still looks to the south, at the camera. */
    private <T extends Mob> T put(EntityType<T> type, double x, double z, boolean still) {
        return ask(s -> {
            T m = type.create(s.overworld(), EntitySpawnReason.COMMAND);
            m.snapTo(at.getX() + x, at.getY(), at.getZ() + z, 0, 0);
            m.yHeadRot = m.yBodyRot = 0;
            m.setNoAi(still);
            m.setPersistenceRequired();
            s.overworld().addFreshEntity(m);
            return m;
        });
    }

    @Override
    void play() {
        fill(-6, 0, -16, 28, 12, 10, "air");
        fill(-6, -1, -16, 28, -1, 10, "minecraft:smooth_stone");

        // The row.
        put(Beasts.SLIPWORM, 0.5, -1.5, true);
        put(Beasts.POTBELLY, 2.5, -1.5, true);
        Potbelly young = put(Beasts.POTBELLY, 4, -1.5, true);
        put(Beasts.URNBACK, 6.5, -1.5, true);
        Urnback loaded = put(Beasts.URNBACK, 9.5, -1.5, true);
        // The pigeon keeps its wits, or it would not know that it stands, and would hold its wings out. It only cannot move.
        ClayPigeon sitting = put(Beasts.PIGEON, 11.7, -1.5, false);
        server.runOnServer(s -> {
            sitting.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED).setBaseValue(0);
            sitting.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.FLYING_SPEED).setBaseValue(0);
        });
        put(Beasts.HOUND, 13.3, -1.5, true);
        put(Beasts.LUMP, 15.3, -1.5, true);
        server.runOnServer(s -> {
            young.setBaby(true);
            loaded.setTamed(true);
            loaded.setChest(true);
            loaded.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
        });
        run("gamemode spectator @a");
        game.waitTicks(20);
        look(7.5, 2.6, 6.5, 7.5, 0.4, -1.5);
        shot("beasts-row");
        look(2.2, 1.3, 1.2, 1.6, 0.3, -1.5);
        shot("beasts-worm-potbelly");
        look(9.3, 1.9, 2.6, 8, 0.7, -1.5);
        shot("beasts-urnbacks");
        look(5.2, 1.6, -4.6, 8, 0.7, -1.5);
        shot("beasts-urnbacks-behind");
        look(14.8, 1.3, 1.0, 13.5, 0.5, -1.5);
        shot("beasts-pigeon-hound-lump");
        look(11.2, 0.9, -3.4, 13.3, 0.5, -1.5);
        shot("beasts-hound-side");

        // A bucket held to a potbelly.
        run("gamemode survival @a");
        run("clear @a");
        Potbelly pot = put(Beasts.POTBELLY, 2.5, 4.5, true);
        server.runOnServer(s -> me(s).getInventory().setItem(0, new ItemStack(Items.BUCKET)));
        game.runOnClient(mc -> mc.player.getInventory().setSelectedSlot(0));
        stand(2.5, 0, 6.3, 2.5, 0.5, 4.5);
        game.getInput().pressKey(o -> o.keyUse);
        until(40, s -> me(s).getInventory().getItem(0).is(Items.WATER_BUCKET) && !pot.full(), "for the potbelly to give its water");
        game.waitTicks(5);
        game.takeScreenshot("beasts-bucket");

        // Up on a tame urnback, and a few steps on it.
        run("clear @a");
        Urnback mount = put(Beasts.URNBACK, 20.5, 6.5, true);
        server.runOnServer(s -> {
            mount.setTamed(true);
            mount.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
            mount.setNoAi(false);
            mount.snapTo(mount.getX(), mount.getY(), mount.getZ(), 180, 0);
        });
        stand(20.5, 0, 8.6, 20.5, 0.8, 6.5);
        game.getInput().pressKey(o -> o.keyUse);
        until(40, s -> me(s).getVehicle() == mount, "to sit on the urnback");
        game.getInput().pressKey(o -> o.keyTogglePerspective);
        game.waitTicks(10);
        shot("beasts-ride");
        double before = ask(s -> mount.getZ());
        game.getInput().holdKeyFor(o -> o.keyUp, 60);
        game.waitTicks(5);
        double went = Math.abs(ask(s -> mount.getZ()) - before);
        // A little slower than a walk: it carries, it does not run.
        check(went > 1.5 && went < 13, "in three seconds the urnback went " + went + " blocks");
        shot("beasts-ride-on");
        game.getInput().pressKey(o -> o.keyTogglePerspective);
        game.getInput().pressKey(o -> o.keyTogglePerspective);
        game.getInput().holdKeyFor(o -> o.keyShift, 5);
        until(40, s -> me(s).getVehicle() == null, "to get off");
        server.runOnServer(s -> mount.discard());

        // Pigeons take off when someone walks up to them.
        List<ClayPigeon> flock = new ArrayList<>();
        for (int i = 0; i < 5; i++) flock.add(put(Beasts.PIGEON, 3 + i * 0.9, -10 + (i % 2) * 0.8, false));
        game.waitTicks(10);
        stand(5, 0, -6.2, 5, 0.3, -10);
        until(100, s -> flock.stream().filter(b -> !b.onGround()).count() >= 2, "for pigeons to fly up");
        game.waitTicks(4);
        shot("beasts-flight");
        check(ask(s -> flock.stream().allMatch(Mob::isAlive)), "a pigeon died of flying");
        server.runOnServer(s -> flock.forEach(Mob::discard));

        // A lump finds the fire, sits up by it, and swallows what is thrown down.
        run("gamemode spectator @a");
        set(22, 0, -4, "minecraft:campfire");
        WildLump lump = put(Beasts.LUMP, 17.5, -3.5, false);
        look(19.5, 2.2, 0.5, 20.5, 0.3, -3.8);
        game.waitTicks(10);
        shot("beasts-lump-creeps");
        until(600, s -> lump.warm(), "for the lump to reach the fire");
        game.waitTicks(20);
        shot("beasts-lump-warm");
        server.runOnServer(s -> {
            ItemEntity thing = new ItemEntity(s.overworld(), lump.getX() - 1.5, lump.getY() + 0.5, lump.getZ() + 1, new ItemStack(Items.DIAMOND, 2));
            thing.setNoPickUpDelay();
            s.overworld().addFreshEntity(thing);
        });
        until(300, s -> !lump.empty(), "for the lump to swallow a diamond");
        check(ask(s -> lump.belly.get(0).is(Items.DIAMOND) && lump.kept()), "the lump did not keep what it swallowed");

        // Two hounds and a potbelly, in a pen.
        fill(16, 0, 1, 26, 0, 9, "minecraft:oak_fence");
        fill(17, 0, 2, 25, 0, 8, "air");
        MarshHound one = put(Beasts.HOUND, 18.5, 3.5, false), two = put(Beasts.HOUND, 18.5, 5.5, false);
        Potbelly prey = put(Beasts.POTBELLY, 24.5, 7.5, false);
        look(21, 6.5, 12.5, 21, 0, 5);
        until(200, s -> one.getTarget() == prey || two.getTarget() == prey, "for a hound to see the potbelly");
        game.waitTicks(12);
        shot("beasts-hunt");
        until(900, s -> !prey.isAlive(), "for the hounds to bring the potbelly down");
        check(ask(s -> one.sated > 0 && two.sated > 0), "the pack is not sated");
        game.waitTicks(30);
        shot("beasts-hunt-over");

        below();
    }

    /** The real land: a wet place, and what comes to live there by itself in a minute. */
    private void below() {
        BlockPos spot = ask(s -> {
            ServerLevel under = s.getLevel(UnderContent.UNDERCLAY);
            Lands lands = ((UnderGenerator) under.getChunkSource().getGenerator()).lands();
            for (int r = 0; r < 4000; r += 48) {
                for (int i = 0; i < 16; i++) {
                    int x = (int) (Math.cos(i * Math.PI / 8) * r), z = (int) (Math.sin(i * Math.PI / 8) * r);
                    boolean good = true;
                    for (int dx = -48; dx <= 48 && good; dx += 16) {
                        for (int dz = -48; dz <= 48 && good; dz += 16) {
                            Lands.Land land = lands.land(x + dx, z + dz);
                            good = (land == Lands.Land.SLIPMARSH || land == Lands.Land.COIL_DOWNS) && lands.height(x + dx, z + dz) > Lands.SLIP;
                        }
                    }
                    if (good) return new BlockPos(x, lands.height(x, z) + 1, z);
                }
            }
            return null;
        });
        check(spot != null, "no wet land above the slip");
        run("gamemode creative @a");
        run("execute in clayfolk:underclay run tp @a %d %d %d 0 20", spot.getX(), spot.getY() + 6, spot.getZ());
        game.runOnClient(mc -> mc.player.getAbilities().flying = true);
        game.waitTicks(60);
        world.getConnection().waitForChunksRender();
        check(ask(s -> Beasts.wild(me(s).level(), me(s).getBoundingBox().inflate(Beasts.FAR)) == 0), "there are beasts though mobs are not to spawn");
        run("gamerule spawn_mobs true");
        // A try every ten seconds: in a minute and a half something has been born, and never too much.
        until(1800, s -> Beasts.wild(me(s).level(), me(s).getBoundingBox().inflate(Beasts.FAR)) > 0, "for the land to bring forth a beast");
        game.waitTicks(400);
        run("gamerule spawn_mobs false");
        // Those of the caves under the land are not among them: they have their own count, and their own play test.
        List<Mob> born = ask(s -> me(s).level().getEntitiesOfClass(Mob.class, me(s).getBoundingBox().inflate(Beasts.FAR), m -> m instanceof Beast b && !b.grotto()));
        check(!born.isEmpty() && born.size() <= Beasts.ROOM - 1 + Beasts.LARGEST, born.size() + " beasts were born in two minutes");
        dev.clayfolk.Clayfolk.LOG.info("Beast client test: {} born below: {}", born.size(), born.stream().map(m -> m.getType().toShortString()).toList());
        for (Mob m : born) {
            double far = ask(s -> Math.sqrt(m.distanceToSqr(me(s))));
            check(far >= Beasts.NEAREST - 8 && far < Beasts.FAR, "a beast was born " + far + " blocks from the player");
        }
        // A look at the first of them, from a little way off and above.
        run("gamemode spectator @a");
        Mob first = born.get(0);
        for (int turn = 0; turn < 2; turn++) {
            double[] p = ask(s -> new double[] {first.getX(), first.getY(), first.getZ()});
            run(String.format(Locale.ROOT, "execute in clayfolk:underclay run tp @a %.2f %.2f %.2f facing %.2f %.2f %.2f", p[0] + (turn == 0 ? 5 : -9), p[1] + (turn == 0 ? 2.5 : 6), p[2] + (turn == 0 ? 5 : 8), p[0], p[1] - 1.2, p[2]));
            game.waitTicks(40);
            world.getConnection().waitForChunksRender();
            shot("beasts-wild-" + (turn + 1));
        }
        // Far from everyone, the wild ones are gone.
        run(String.format(Locale.ROOT, "execute in clayfolk:underclay run tp @a %d %d %d", spot.getX() + 400, spot.getY() + 30, spot.getZ()));
        game.waitTicks(100);
        check(ask(s -> born.stream().noneMatch(m -> m.isAlive() && !m.isRemoved())), "wild beasts stay when everyone has gone");
    }
}

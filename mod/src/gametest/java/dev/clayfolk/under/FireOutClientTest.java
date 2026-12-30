package dev.clayfolk.under;

import dev.clayfolk.under.beast.Baked;
import dev.clayfolk.under.beast.Beasts;
import dev.clayfolk.under.boss.Bosses;
import dev.clayfolk.under.boss.BottleKiln;
import dev.clayfolk.under.boss.OldCrazing;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Where the King's fire goes out. A yard with one of each that he baked: a crackhound, a steamer, a kiln ox, a
 * sherdling, a gargoyle in the air, the Bottle Kiln and Old Crazing. They are looked at while the fire burns. Then it
 * goes out: each is looked at as a statue, the player walks among them unharmed, and breaks one for what it leaves.
 */
public final class FireOutClientTest extends UnderPlay {
    private final List<Mob> all = new ArrayList<>();

    private <T extends Mob> T put(EntityType<T> type, double x, double y, double z) {
        return ask(s -> {
            T m = type.create(s.overworld(), EntitySpawnReason.COMMAND);
            m.snapTo(at.getX() + x, at.getY() + y, at.getZ() + z, 180, 0);
            m.yHeadRot = m.yBodyRot = 180;
            s.overworld().addFreshEntity(m);
            all.add(m);
            return m;
        });
    }

    /** Looks at one of them from the front, from a little above. */
    private void close(Mob mob, double far, String name) {
        Vec3 p = ask(s -> mob.position());
        double x = p.x - at.getX(), y = p.y - at.getY(), z = p.z - at.getZ();
        float turn = ask(s -> mob.yBodyRot) * (float) (Math.PI / 180);
        look(x - Math.sin(turn) * far + 0.8, y + mob.getBbHeight() * 0.7 + 0.6, z + Math.cos(turn) * far, x, y + mob.getBbHeight() * 0.5, z);
        game.waitTicks(3);
        shot(name);
    }

    @Override
    void play() {
        // A yard of pale stone with a low wall, so that both the orange of the baked and the grey of a statue show.
        fill(-16, 0, -10, 16, 12, 10, "air");
        fill(-16, -1, -10, 16, -1, 10, "minecraft:smooth_sandstone");
        for (int[] w : new int[][] {{-17, -11, 17, -11}, {-17, 11, 17, 11}, {-17, -11, -17, 11}, {17, -11, 17, 11}}) fill(w[0], -1, w[1], w[2], 2, w[3], "minecraft:cut_sandstone");
        run("gamemode spectator @a");
        run("time set 6000");
        run("weather clear");
        boolean[] on = {false};
        Predicate<ServerLevel> before = Baked.out();
        var spits = BottleKiln.spits();
        BottleKiln.spits(null);
        Baked.out(level -> on[0]);

        Mob hound = put(Beasts.CRACKHOUND, -11.5, 0, 3.5), steamer = put(Beasts.STEAMER, -7.5, 0, 3.5), ox = put(Beasts.KILN_OX, -3.5, 0, 3.5), sherdling = put(Beasts.SHERDLING, 0.5, 0, 3.5);
        Mob bird = put(Beasts.GARGOYLE, 4.5, 6, 3.5);
        BottleKiln kiln = put(Bosses.BOTTLE_KILN, 10.5, 0, 2.5);
        OldCrazing worm = put(Bosses.OLD_CRAZING, -2.5, 0, -5.5);
        server.runOnServer(s -> bird.setNoGravity(true));
        // Two of them from close by, before they have walked off.
        game.waitTicks(10);
        close(kiln, 6, "fire-burns-kiln");
        close(ox, 4, "fire-burns-ox");
        until(60, s -> worm.body().size() == OldCrazing.PARTS, "for Old Crazing to have its body");
        game.waitTicks(20);
        check(ask(s -> all.stream().noneMatch(Baked::cold) && kiln.lit()), "one of them is a statue while the fire burns");
        check(ask(s -> worm.shown()) > 0.99f, "Old Crazing's bar is not full");
        look(0.5, 9, 17, 0.5, 1, 0);
        shot("fire-burns");

        // The fire goes out.
        server.runOnServer(s -> on[0] = true);
        until(60, s -> all.stream().allMatch(Baked::cold) && worm.body().stream().allMatch(Baked::cold) && !kiln.lit(), "for the fire to go out of all of them");
        until(80, s -> bird.onGround(), "for the gargoyle to come down");
        game.waitTicks(25);
        check(ask(s -> bird.isAlive() && bird.getHealth() == bird.getMaxHealth()), "the gargoyle broke when it came down");
        List<Vec3> stood = ask(s -> all.stream().map(Mob::position).toList());
        List<Vec3> lengths = ask(s -> worm.body().stream().map(Mob::position).toList());
        look(0.5, 9, 17, 0.5, 1, 0);
        shot("fire-out");
        close(hound, 2.5, "statue-crackhound");
        close(steamer, 3, "statue-steamer");
        close(ox, 4, "statue-kiln-ox");
        close(sherdling, 2.5, "statue-sherdling");
        close(bird, 3, "statue-gargoyle");
        close(kiln, 6, "statue-bottle-kiln");
        close(worm, 5, "statue-old-crazing");
        run("time set 18000");
        game.waitTicks(20);
        look(0.5, 9, 17, 0.5, 1, 0);
        shot("fire-out-night");
        close(kiln, 6, "statue-bottle-kiln-night");
        run("time set 6000");

        // The player walks among them, in survival, and comes to no harm. None of them has stirred.
        run("gamemode survival @a");
        run("clear @a");
        Vec3 h = ask(s -> hound.position());
        stand(h.x - at.getX() + 1.2, 0, h.z - at.getZ(), h.x - at.getX(), 0.6, h.z - at.getZ());
        game.waitTicks(80);
        shot("statue-beside-the-player");
        check(ask(s -> me(s).getHealth() == me(s).getMaxHealth() && me(s).getRemainingFireTicks() <= 0), "a statue harmed the player");
        Vec3 k = ask(s -> kiln.position());
        stand(k.x - at.getX() - 1.8, 0, k.z - at.getZ(), k.x - at.getX(), 1.5, k.z - at.getZ());
        game.waitTicks(60);
        check(ask(s -> me(s).getHealth() == me(s).getMaxHealth() && me(s).getRemainingFireTicks() <= 0 && !kiln.lit()), "the Bottle Kiln burnt the player, or lit itself");
        check(ask(s -> {
            for (int i = 0; i < all.size(); i++) if (all.get(i).position().distanceToSqr(stood.get(i)) > 1e-4 || all.get(i).getTarget() != null) return false;
            List<OldCrazing.Part> body = worm.body();
            for (int i = 0; i < body.size(); i++) if (body.get(i).position().distanceToSqr(lengths.get(i)) > 1e-4) return false;
            return body.size() == OldCrazing.PARTS;
        }), "one of them stirred");

        // The player breaks the ox with a blow, and it leaves its shards.
        Vec3 o = ask(s -> ox.position());
        server.runOnServer(s -> {
            ox.setHealth(2);
            me(s).getInventory().setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_SWORD));
        });
        stand(o.x - at.getX(), 0, o.z - at.getZ() + 2.2, o.x - at.getX(), 1.0, o.z - at.getZ());
        game.waitTicks(15);
        game.getInput().pressKey(o2 -> o2.keyAttack);
        until(40, s -> !ox.isAlive(), "for the blow to break the ox");
        game.waitTicks(50);
        shot("statue-broken");
        AABB yard = new AABB(at).inflate(18, 6, 12);
        check(ask(s -> s.overworld().getEntitiesOfClass(ItemEntity.class, yard, e -> e.getItem().is(UnderContent.SHARDS.asItem())).stream().mapToInt(e -> e.getItem().getCount()).sum()) >= 2, "the ox left no shards");
        check(ask(s -> Beasts.wild(s.overworld(), yard)) == 0, "statues are counted among the wild animals");

        server.runOnServer(s -> {
            for (Mob m : all) m.discard();
            Baked.out(before);
            BottleKiln.spits(spits);
        });
    }
}

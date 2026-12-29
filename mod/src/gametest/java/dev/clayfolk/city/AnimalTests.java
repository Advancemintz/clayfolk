package dev.clayfolk.city;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.folk.SoldierMob;
import dev.clayfolk.test.Steps;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.fox.Fox;
import net.minecraft.world.entity.animal.rabbit.Rabbit;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The animals clay people ride. All but the last hold with the core missing too. */
public final class AnimalTests {
    private static CoreView.City city(CoreView.Taming taming, Critter... kinds) {
        List<CoreView.Beast> beasts = new ArrayList<>();
        for (Critter k : kinds) beasts.add(new CoreView.Beast(beasts.size(), k));
        return new CoreView.City(-7, 1, 0, 0, 3, 0, false, 60, 0, 0, 0, 0, 0, 0, true, null, false, List.of(), List.of(), List.of(),
                new CoreView.Wall(0, 0, 0, 0, 0, 0), new CoreView.Status(80, 100, 100, 100, 50, 100, "grow"), Map.of(), CoreView.Gems.NONE, List.of(), null, null, null, CoreView.Kit.NONE,
                new CoreView.Stable(beasts, 6, taming), null, null);
    }

    private static ServerPlayer watcher(GameTestHelper test, BlockPos at) {
        ServerPlayer p = test.makeMockServerPlayerInLevel();
        p.teleportTo(at.getX(), at.getY() + 20, at.getZ());
        return p;
    }

    /** One of each by the fire, all of them harmless, none of them saved, and all gone when nobody looks. */
    @GameTest(maxTicks = 100)
    public void aStableIsShown(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, 9_000, 11_000, 32);
        Site s = WallTests.site(at);
        Stables st = new Stables(Clayfolk.cities(), new Director(Clayfolk.cities()));
        CoreView.City c = city(null, Critter.values());
        st.show(level, s, c);
        test.assertTrue(st.out(s.city).isEmpty(), "shown to nobody");
        ServerPlayer p = watcher(test, at);
        st.show(level, s, c);
        List<Mob> out = List.copyOf(st.out(s.city).values());
        test.assertTrue(out.size() == Critter.values().length, "only " + out);
        for (Mob m : out) {
            test.assertTrue(Critter.kept(m) && m.isAlive() && !m.isBaby(), "not fit to ride: " + m);
            test.assertTrue(s.fromCenter(m.getX(), m.getZ()) < 14, "far from home: " + m);
            test.assertTrue(!Wildlife.hunts(m), "hunts its own people: " + m);
            test.assertTrue(!m.shouldBeSaved(), "saved twice: " + m);
        }
        st.show(level, s, c);
        test.assertTrue(st.out(s.city).values().containsAll(out), "others took their place");
        // One is led off.
        st.show(level, s, city(null, Critter.CHICKEN, Critter.RABBIT));
        test.assertTrue(st.out(s.city).size() == 2 && out.stream().filter(Mob::isRemoved).count() == Critter.values().length - 2, "still there: " + st.out(s.city));
        test.runAfterDelay(60, () -> {
            test.assertTrue(st.out(s.city).values().stream().allMatch(m -> m.isAlive() && s.fromCenter(m.getX(), m.getZ()) < 20), "ran away: " + st.out(s.city));
            st.tidy();
            test.assertTrue(st.out(s.city).isEmpty() && out.stream().allMatch(Mob::isRemoved), "left behind");
            Steps.leave(p);
            test.succeed();
        });
    }

    /** Whoever tries to tame one gets thrown, and in the end it is theirs. */
    @GameTest(maxTicks = 2400)
    public void oneIsBrokenIn(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, 9_200, 11_000, 32);
        Site s = WallTests.site(at);
        Stables st = new Stables(Clayfolk.cities(), new Director(Clayfolk.cities()));
        ServerPlayer p = watcher(test, at);
        // Far enough along that it lets them near.
        long now = Clayfolk.cities().view().now();
        CoreView.City c = city(new CoreView.Taming(Critter.FOX, now - 5000, now + 4000, 0));
        boolean[] rode = {false}, over = {false};
        test.onEachTick(() -> {
            if (over[0] || level.getGameTime() % 20 != 0) return;
            st.show(level, s, c);
            Mob wild = st.wild(s.city);
            SoldierMob who = st.tamer(s.city);
            if (wild == null || who == null) return;
            test.assertTrue(who.getMainHandItem().is(Critter.FOX.bait), "no bait");
            if (who.getVehicle() == wild) rode[0] = true;
            else if (rode[0]) {
                over[0] = true;
                test.assertTrue(wild.isAlive(), "it went away with its rider");
                st.show(level, s, city(null, Critter.FOX));
                test.assertTrue(st.out(s.city).get(0) == wild && wild.isAlive() && who.isRemoved(), "it is not theirs: " + st.out(s.city));
                st.clear();
                test.assertTrue(wild.isRemoved(), "left behind");
                Steps.leave(p);
                test.succeed();
            }
        });
    }

    /** The one with the bait cannot get all the way there, and still gets on. */
    @GameTest(maxTicks = 1200)
    public void aStepInTheWayIsNoTrouble(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, 9_600, 11_000, 32);
        Site s = WallTests.site(at);
        Stables st = new Stables(Clayfolk.cities(), new Director(Clayfolk.cities()));
        ServerPlayer p = watcher(test, at);
        long now = Clayfolk.cities().view().now();
        CoreView.City c = city(new CoreView.Taming(Critter.RABBIT, now - 5000, now + 4000, 0));
        Vec3 spot = Vec3.atBottomCenterOf(at).add(6, 0, 0);
        boolean[] over = {false};
        test.onEachTick(() -> {
            if (over[0]) return;
            Mob wild = st.wild(s.city);
            SoldierMob who = st.tamer(s.city);
            if (who != null && who.isPassenger()) {
                over[0] = true;
                st.clear();
                Steps.leave(p);
                test.succeed();
                return;
            }
            if (wild != null && who != null) {
                wild.snapTo(spot);
                who.snapTo(spot.add(2.5, 0, 0));
            }
            if (level.getGameTime() % 20 == 0) st.show(level, s, c);
        });
    }

    /** A wide animal does not keep its rider from hitting anyone. */
    @GameTest(maxTicks = 300)
    public void ridersReachPastTheirMounts(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, 9_800, 11_000, 16);
        Vec3 mid = Vec3.atBottomCenterOf(at);
        SoldierMob rider = SoldierMob.send(level, mid, SoldierMob.Role.WARRIOR, 0, -1, false), foe = SoldierMob.send(level, mid.add(1.05, 0, 0), SoldierMob.Role.WARRIOR, 1, -2, false);
        Stables.ride(level, rider, Critter.SPIDER);
        foe.setNoAi(true);
        float health = foe.getHealth();
        rider.fight(foe);
        test.onEachTick(() -> {
            // As far as the spider lets them come.
            if (rider.getVehicle() != null) rider.getVehicle().snapTo(mid);
            if (foe.isAlive() && foe.getHealth() >= health) return;
            rider.discard();
            foe.discard();
            test.succeed();
        });
    }

    /** A guard's mount goes away with the guard, whatever it is, and a wild one nobody made for this stays. */
    @GameTest(maxTicks = 100)
    public void aBorrowedMountLeavesWithItsRider(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        BlockPos at = WallTests.country(test, 9_400, 11_000, 16);
        for (Critter k : Critter.values()) {
            SoldierMob rider = SoldierMob.send(level, Vec3.atBottomCenterOf(at), SoldierMob.Role.GUARD, 0, -1, false);
            Stables.ride(level, rider, k);
            test.assertTrue(rider.getVehicle() instanceof Mob, "cannot ride a " + k);
            Mob m = (Mob) rider.getVehicle();
            test.assertTrue(m.getControllingPassenger() == rider && m.shouldBeSaved(), "not in charge of the " + k);
            rider.discard();
            test.assertTrue(m.isRemoved(), "the " + k + " stayed");
        }
        SoldierMob rider = SoldierMob.send(level, Vec3.atBottomCenterOf(at), SoldierMob.Role.GUARD, 0, -1, false);
        Mob wild = EntityTypes.RABBIT.create(level, net.minecraft.world.entity.EntitySpawnReason.EVENT);
        wild.snapTo(rider.position());
        level.addFreshEntity(wild);
        rider.startRiding(wild);
        rider.discard();
        test.assertTrue(wild.isAlive() && !wild.isRemoved(), "it took a wild one along");
        wild.discard();
        test.succeed();
    }

    @GameTest
    public void thereAreWordsForAll(GameTestHelper test) {
        for (String s : List.of("taming", "tamed", "tamed.gift", "bolted", "bolted.hurt", "bolted.hungry", "rustled", "stable.full", "stable.theirs", "stable.loose")) {
            test.assertTrue(Language.getInstance().has("message.clayfolk." + s), "no words for " + s);
        }
        test.assertTrue(Stables.line(city(null).stable()) == null, "an empty stable is nothing to talk about");
        String line = Stables.line(city(null, Critter.CAT, Critter.FROG, Critter.CAT).stable()).getString();
        test.assertTrue(line.equals("In the stable: Cat (2), Frog"), line);
        line = Stables.line(city(null, Critter.values()).stable()).getString();
        test.assertTrue(line.equals("Animals in the stable: " + Critter.values().length), line);
        test.succeed();
    }

    /** Given, cut loose and killed, in a real city that hears of all of it. */
    @GameTest(maxTicks = 1600, skyAccess = true)
    public void playersGiveAndTakeAnimals(GameTestHelper test) {
        Cities cities = Clayfolk.cities();
        if (Clayfolk.status() == null) {
            test.succeed();
            return;
        }
        ServerLevel level = test.getLevel();
        ServerPlayer p = Steps.survivor(test);
        Steps.visit(test, p);
        int[] stage = {0};
        Set<Integer> before = new HashSet<>();
        Integer[] mine = {null};
        test.onEachTick(() -> {
            p.setHealth(p.getMaxHealth());
            Site s = cities.places().stream().filter(x -> !x.ruin && x.distanceTo(p.getX(), p.getZ()) < 40).findFirst().orElse(null);
            CoreView.City c = s == null ? null : cities.seen().cities().get(s.city);
            if (c == null) return;
            Map<Integer, Mob> out = cities.director().stables().out(s.city);
            switch (stage[0]) {
                case 0 -> {
                    cities.grow(s.center.getX(), s.center.getZ(), 6);
                    stage[0]++;
                }
                case 1 -> {
                    if (c.stable().stalls() < c.stable().beasts().size() + 2) return;
                    c.stable().beasts().forEach(b -> before.add(b.id()));
                    Rabbit r = EntityTypes.RABBIT.create(level, net.minecraft.world.entity.EntitySpawnReason.EVENT);
                    r.snapTo(p.position());
                    level.addFreshEntity(r);
                    test.assertTrue(!cities.director().stables().give(p, s), "took a wild one");
                    r.setLeashedTo(p, true);
                    r.snapTo(Vec3.atBottomCenterOf(s.center).add(2, 0, 0));
                    test.assertTrue(cities.offer(p, s.center, ItemStack.EMPTY) && r.isRemoved(), "not taken");
                    stage[0]++;
                }
                case 2 -> {
                    var got = c.stable().beasts().stream().filter(b -> !before.contains(b.id()) && b.kind() == Critter.RABBIT).findFirst();
                    if (got.isEmpty() || !out.containsKey(got.get().id())) return;
                    mine[0] = got.get().id();
                    Mob m = out.get(mine[0]);
                    p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.LEAD));
                    p.interactOn(m, InteractionHand.MAIN_HAND, Vec3.ZERO);
                    net.fabricmc.fabric.api.event.player.UseEntityCallback.EVENT.invoker().interact(p, level, InteractionHand.MAIN_HAND, m, null);
                    test.assertTrue(cities.stabled(m) && cities.handle(p, m, p.getMainHandItem()), "anybody can take it");
                    p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SHEARS));
                    test.assertTrue(cities.handle(p, m, p.getMainHandItem()) && m.isRemoved(), "not cut loose");
                    var free = level.getEntitiesOfClass(Rabbit.class, new AABB(m.blockPosition()).inflate(4), r -> !Critter.kept(r));
                    test.assertTrue(free.size() == 1, "nothing ran free");
                    free.forEach(Mob::discard);
                    stage[0]++;
                }
                case 3 -> {
                    if (c.stable().beasts().stream().anyMatch(b -> b.id() == mine[0])) return;
                    test.assertTrue(!out.containsKey(mine[0]), "still shown");
                    c.stable().beasts().forEach(b -> before.add(b.id()));
                    cities.animal(s.center.getX(), s.center.getZ(), Critter.FOX, false);
                    stage[0]++;
                }
                case 4 -> {
                    var got = c.stable().beasts().stream().filter(b -> !before.contains(b.id()) && b.kind() == Critter.FOX).findFirst();
                    if (got.isEmpty() || !out.containsKey(got.get().id())) return;
                    mine[0] = got.get().id();
                    test.assertTrue(out.get(mine[0]) instanceof Fox, "that is no fox");
                    out.get(mine[0]).hurtServer(level, level.damageSources().playerAttack(p), 100);
                    stage[0]++;
                }
                case 5 -> {
                    if (c.stable().beasts().stream().anyMatch(b -> b.id() == mine[0])) return;
                    stage[0]++;
                    Steps.leave(p);
                    test.succeed();
                }
                default -> {}
            }
        });
    }
}

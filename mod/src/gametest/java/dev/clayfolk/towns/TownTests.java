package dev.clayfolk.towns;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.city.Cities;
import dev.clayfolk.city.CoreView;
import dev.clayfolk.folk.CompanionItem;
import dev.clayfolk.folk.FolkContent;
import dev.clayfolk.folk.Rider;
import dev.clayfolk.folk.TradeMatEntity;
import dev.clayfolk.test.Steps;
import java.util.Map;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import dev.clayfolk.city.Placed;
import dev.clayfolk.under.Below;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

public class TownTests {
    /** High over the land below, where nothing else is. */
    private static final BlockPos SKY = new BlockPos(-40000, 250, 40000);

    private static void load(ServerLevel level, BlockPos middle, int reach, boolean on) {
        for (int cx = middle.getX() - reach >> 4; cx <= middle.getX() + reach >> 4; cx++) {
            for (int cz = middle.getZ() - reach >> 4; cz <= middle.getZ() + reach >> 4; cz++) {
                level.setChunkForced(cx, cz, on);
                if (on) level.getChunk(cx, cz);
            }
        }
    }

    /**
     * Every building of the Soft, turned each way: all of it is put up, a home has a door with two halves and a whole bed,
     * you can walk from the doorstep to the bed, and with the door shut the inside is closed off from the outside.
     */
    @GameTest
    public void everyBuildingOfTheSoftStands(GameTestHelper test) {
        ServerLevel level = test.getLevel();
        load(level, SKY, 48, true);
        Palette palette = Palette.of(3, 0);
        String[] names = {"shelter", "jar", "jar2", "pot", "pot2", "bottle", "urn", "coil", "wheel", "teapot", "stall", "hearth"};
        for (String name : names) {
            Plan plan = Jars.get(name);
            test.assertTrue(plan == Jars.get(name), name + " is drawn anew each time");
            for (int turns = 0; turns < 4; turns++) {
                BlockPos corner = SKY.offset(-12, 0, -12);
                int w = plan.across(turns), d = plan.along(turns);
                // A floor of marl to stand on, and air over it.
                for (BlockPos p : BlockPos.betweenClosed(corner.offset(-4, -1, -4), corner.offset(w + 4, plan.height() + 2, d + 4))) {
                    level.setBlock(p, (p.getY() < corner.getY() ? dev.clayfolk.under.UnderContent.MARL : Blocks.AIR).defaultBlockState(), Block.UPDATE_CLIENTS);
                }
                Town.Lot lot = new Town.Lot(name, corner.below(), turns, 0, 0, false);
                String what = name + " turned " + turns + " times";
                int air = 0;
                for (Plan.Cell c : plan.cells()) {
                    BlockPos at = lot.at(c);
                    test.assertTrue(at.getX() >= corner.getX() && at.getX() < corner.getX() + w && at.getZ() >= corner.getZ() && at.getZ() < corner.getZ() + d, what + " has a block outside its own ground");
                    test.assertTrue(Raise.put(level, at, c.turned(turns, plan.width(), plan.depth()), palette), what + " could not put its " + c.kind() + " at " + at);
                    if (c.kind() == Plan.AIR || c.kind() == Plan.POST) air++;
                }
                test.assertTrue(plan.cells().size() - air > 20, what + " is hardly anything");
                for (Plan.Cell c : plan.cells()) {
                    BlockState s = level.getBlockState(lot.at(c));
                    if (c.kind() == Plan.AIR || c.kind() == Plan.POST) test.assertTrue(s.isAir() || s.getBlock() instanceof BedBlock || s.getBlock() instanceof DoorBlock, what + " has " + s + " where there should be room");
                    else if (c.kind() != Plan.KEEP) test.assertTrue(!s.isAir(), what + " lost its " + c.kind());
                }
                BlockPos step = lot.doorstep();
                test.assertTrue(level.getBlockState(step).isAir() && level.getBlockState(step.above()).isAir() && !level.getBlockState(step.below()).isAir(), what + " has no doorstep to stand on at " + step);
                if (plan.door() != null) {
                    BlockPos door = lot.at(plan.door());
                    test.assertTrue(level.getBlockState(door).getBlock() instanceof DoorBlock && level.getBlockState(door.above()).getBlock() instanceof DoorBlock, what + " has no door");
                    test.assertTrue(door.distManhattan(step) == 1, what + " has its doorstep away from its door");
                }
                if (plan.bed() != null) {
                    BlockPos bed = lot.at(plan.bed()), side = lot.bedside();
                    test.assertTrue(level.getBlockState(bed).getBlock() instanceof BedBlock, what + " has no bed");
                    int halves = 0;
                    for (Direction way : Direction.Plane.HORIZONTAL) if (level.getBlockState(bed.relative(way)).getBlock() instanceof BedBlock) halves++;
                    test.assertTrue(halves >= 1, what + " has half a bed");
                    // From the doorstep to the bed on foot, and with the door shut there is no other way in.
                    Set<BlockPos> walked = walk(level, step, corner, w, d, plan.height(), true);
                    test.assertTrue(walked.contains(side), what + ": no way from the door to the bed");
                    Set<BlockPos> shut = walk(level, side, corner, w, d, plan.height(), false);
                    test.assertTrue(!shut.contains(step), what + " is open to the outside somewhere besides its door");
                }
            }
        }
        for (BlockPos p : BlockPos.betweenClosed(SKY.offset(-20, -2, -20), SKY.offset(20, 20, 20))) level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        load(level, SKY, 48, false);
        test.succeed();
    }

    /** Everywhere a person could get to from here without leaving the building's ground, through doors or not. */
    private static Set<BlockPos> walk(ServerLevel level, BlockPos from, BlockPos corner, int w, int d, int height, boolean doors) {
        Set<BlockPos> seen = new HashSet<>();
        ArrayDeque<BlockPos> next = new ArrayDeque<>(List.of(from));
        seen.add(from);
        while (!next.isEmpty()) {
            BlockPos at = next.poll();
            for (Direction way : Direction.values()) {
                BlockPos to = at.relative(way);
                if (to.getX() < corner.getX() - 2 || to.getX() > corner.getX() + w + 1 || to.getZ() < corner.getZ() - 2 || to.getZ() > corner.getZ() + d + 1) continue;
                if (to.getY() < corner.getY() || to.getY() > corner.getY() + height + 1) continue;
                BlockState s = level.getBlockState(to);
                // A rug is no wall.
                var shape = s.getCollisionShape(level, to);
                boolean open = s.isAir() || shape.isEmpty() || shape.max(Direction.Axis.Y) < 0.2 || doors && s.getBlock() instanceof DoorBlock;
                if (open && seen.add(to)) next.add(to);
            }
        }
        return seen;
    }

    /**
     * A town of the simulation below is put into the land: a fire, a paved square, shelters, and then what the simulation
     * says it has built, with people in it. What somebody built there is left alone. It is all still there after saving.
     */
    private static List<dev.clayfolk.legion.Legionary> marchers(ServerLevel below, Town t) {
        return below.getEntitiesOfClass(dev.clayfolk.legion.Legionary.class, new AABB(t.hearth).inflate(t.reach() + 80), l -> l.isAlive() && l.city() == t.city);
    }

    @GameTest(maxTicks = 5500)
    public void aTownGrowsAsTheSimulationSays(GameTestHelper test) {
        ServerLevel below = Below.open(test.getLevel().getServer());
        Towns towns = Clayfolk.towns();
        towns.start(below.getServer());
        test.assertTrue(towns.running(), "the towns below did not start");
        test.assertTrue(towns.view().all().stream().filter(CoreView.Brief::alive).count() >= 3, "fewer than 3 towns below");
        towns.skip(40);
        dev.clayfolk.under.Lands lands = new dev.clayfolk.under.Lands(below.getSeed());
        int[] stage = {-1};
        CoreView.Brief[] town = {null};
        BlockPos[] mine = {null}, at = {null};
        ServerPlayer p = Steps.survivor(test);
        ItemStack[] bought = {null};
        // A city above that is not there: only its number and its colour matter to the town below.
        int city = 9000;
        Cities.Breach[] breach = {null};
        int[] before = {0};
        dev.clayfolk.legion.Tower[] tower = {null};
        dev.clayfolk.legion.Captive[] led = {null};
        test.onEachTick(() -> {
            p.setHealth(p.getMaxHealth());
            if (stage[0] == -1) {
                if (towns.behind() > 0 || towns.day() < 40) return;
                // The biggest town there is by now.
                CoreView.Brief b = towns.view().all().stream().filter(CoreView.Brief::alive).max(java.util.Comparator.comparingInt(CoreView.Brief::people)).orElseThrow();
                town[0] = b;
                at[0] = new BlockPos(towns.worldX(b.x()), 0, towns.worldZ(b.z()));
                dev.clayfolk.under.Lands.Land land = lands.land(at[0].getX(), at[0].getZ());
                test.assertTrue(land == dev.clayfolk.under.Lands.Land.SLIPMARSH || land == dev.clayfolk.under.Lands.Land.COIL_DOWNS, "a town in the " + land);
                load(below, at[0], 128, true);
                towns.eyes.add(Vec3.atCenterOf(at[0]));
                stage[0] = 0;
                return;
            }
            CoreView.Brief b = town[0];
            Town t = towns.town(b.id());
            if (t == null) return;
            if (stage[0] == 0) {
                // Where the fifth building would go.
                BlockPos spot = t.spot(4);
                mine[0] = spot.atY(Town.stand(below, spot.getX(), spot.getZ()));
                below.setBlock(mine[0], Blocks.GOLD_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
                Placed.add(below, mine[0]);
                stage[0] = 1;
            }
            CoreView.City c = towns.view().cities().get(b.id());
            if (c == null || towns.behind() > 0) return;
            Town.Lot stall = lot(t, "stall"), wheel = lot(t, "wheel"), inn = lot(t, "teapot");
            List<Dweller> people = towns.people(b.id());
            if (stage[0] == 1) {
                long homes = t.lots.stream().filter(l -> l.finished() && l.home()).count();
                if (homes < 2 || stall == null || wheel == null || inn == null || people.size() < 6) return;
                Dweller seller = keeper(people, stall), potter = keeper(people, wheel), host = keeper(people, inn);
                if (seller == null || potter == null || host == null || !seller.blockPosition().closerThan(stall.post(), 2.5)) return;
                if (!(below.getBlockEntity(stall.mat()) instanceof TradeMatEntity e) || e.offer().isEmpty()) return;

                test.assertTrue(below.getBlockState(t.hearth.above()).getBlock() instanceof CampfireBlock, "no fire in the middle, but " + below.getBlockState(t.hearth.above()));
                test.assertTrue(below.getBlockState(t.hearth.offset(4, 0, 0)) == t.palette(c.faction()).street(), "the square is not paved");
                test.assertTrue(t.lots.stream().filter(l -> l.plan.equals("shelter")).count() == 2, "not two shelters");
                test.assertTrue(below.getBlockState(mine[0]).is(Blocks.GOLD_BLOCK), "somebody's block is gone");
                for (Town.Lot l : t.lots) {
                    int w = l.plan().across(l.turns), d = l.plan().along(l.turns);
                    boolean on = mine[0].getX() >= l.corner.getX() - 1 && mine[0].getX() <= l.corner.getX() + w && mine[0].getZ() >= l.corner.getZ() - 1 && mine[0].getZ() <= l.corner.getZ() + d;
                    test.assertTrue(!on, "a building stands on somebody's block, or right against it");
                    if (l.finished() && l.plan().bed() != null) test.assertTrue(below.getBlockState(l.at(l.plan().bed())).getBlock() instanceof BedBlock, "no bed at " + l.corner);
                }
                test.assertTrue(t.built() <= c.shown() + 1200, "the town built " + t.built() + " for the " + c.shown() + " it is owed");
                for (Dweller d : people) test.assertTrue(d.isAlive() && d.getFaction() == c.faction() && d.blockPosition().closerThan(t.hearth, 160), "one of its people is lost at " + d.blockPosition());

                // The stall: what is on the mat is one of this faction's wares, and whoever pays gets it.
                boolean known = Wares.of(dev.clayfolk.city.Faction.of(c.faction()).style().ordinal()).stream().anyMatch(w -> ItemStack.matches(w.give(), e.offer()) && ItemStack.matches(w.want(), e.want()));
                test.assertTrue(known && e.lasting() && e.city() == b.id(), "the mat of the stall has " + e.offer() + " for " + e.want());
                BlockPos mat = stall.mat();
                p.teleportTo(below, mat.getX() + 0.5, mat.getY(), mat.getZ() + 2.5, Set.of(), 0, 0, false);
                bought[0] = e.offer().copy();
                p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIRT));
                BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(mat), Direction.UP, mat, false);
                below.getBlockState(mat).useItemOn(p.getMainHandItem(), below, p, InteractionHand.MAIN_HAND, hit);
                test.assertTrue(!e.done() && p.getMainHandItem().is(Items.DIRT), "the stall took dirt for its goods: " + e.done() + " " + p.getMainHandItem() + " for " + e.offer() + " wanting " + e.want());
                p.setItemInHand(InteractionHand.MAIN_HAND, e.want().copy());
                below.getBlockState(mat).useItemOn(p.getMainHandItem(), below, p, InteractionHand.MAIN_HAND, hit);
                test.assertTrue(e.done() && p.getMainHandItem().isEmpty(), "the stall did not take what it asked for");

                // The potter: a clay person of the town's colour for clay, and a hurt one made whole.
                p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.CLAY_BALL, Towns.SHAPE - 1));
                potter.interact(p, InteractionHand.MAIN_HAND, potter.position());
                test.assertTrue(p.getMainHandItem().getCount() == Towns.SHAPE - 1 && potter.getBubble().is(Items.CLAY_BALL) && potter.getBubble().getCount() == Towns.SHAPE, "the potter does not say what a clay person costs");
                p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.CLAY_BALL, Towns.SHAPE + 2));
                potter.interact(p, InteractionHand.MAIN_HAND, potter.position());
                test.assertTrue(p.getMainHandItem().is(Items.CLAY_BALL) && p.getMainHandItem().getCount() == 2, "the potter took " + (Towns.SHAPE + 2 - p.getMainHandItem().getCount()) + " balls of clay");
                ItemStack made = ItemStack.EMPTY;
                for (int i = 0; i < p.getInventory().getContainerSize(); i++) if (p.getInventory().getItem(i).is(FolkContent.COMPANION)) made = p.getInventory().getItem(i);
                Rider r = CompanionItem.rider(made);
                test.assertTrue(!made.isEmpty() && r.faction() == c.faction() && r.city() == -1 && r.health() == Rider.MAX_HEALTH, "the potter made " + made + " " + r);
                p.setItemInHand(InteractionHand.MAIN_HAND, CompanionItem.stack(r.withHealth(3)));
                potter.interact(p, InteractionHand.MAIN_HAND, potter.position());
                test.assertTrue(CompanionItem.rider(p.getMainHandItem()).health() == Rider.MAX_HEALTH, "the potter did not mend a hurt clay person");

                // Shaped again in umber for four balls of it in the other hand, and whole for it. Nobody baked can be helped.
                p.setItemInHand(InteractionHand.MAIN_HAND, CompanionItem.stack(r.withHealth(6)));
                p.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(dev.clayfolk.under.Clays.UMBER.ball, Towns.RESHAPE + 1));
                potter.interact(p, InteractionHand.MAIN_HAND, potter.position());
                Rider again = CompanionItem.rider(p.getMainHandItem());
                test.assertTrue(again.clay() == Rider.UMBER && again.health() == 15 && again.name().equals(r.name()) && p.getOffhandItem().getCount() == 1, "the potter made " + again + " of someone and four balls of umber");
                p.setItemInHand(InteractionHand.MAIN_HAND, CompanionItem.stack(again.fired().withHealth(2)));
                potter.interact(p, InteractionHand.MAIN_HAND, potter.position());
                test.assertTrue(CompanionItem.rider(p.getMainHandItem()).health() == 2 && potter.getBubble().is(Items.BRICK) && p.getOffhandItem().getCount() == 1, "the potter did something for someone baked");
                p.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
                p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(dev.clayfolk.under.Clays.GROG.ball, Towns.SHAPE));
                potter.interact(p, InteractionHand.MAIN_HAND, potter.position());
                test.assertTrue(!p.getMainHandItem().is(dev.clayfolk.under.Clays.GROG.ball) && potter.getBubble().is(FolkContent.COMPANION) && CompanionItem.rider(potter.getBubble()).clay() == Rider.GROG, "the potter made " + potter.getBubble() + " of grog");

                // The inn: beds first, and then whatever there is to tell.
                p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                host.interact(p, InteractionHand.MAIN_HAND, host.position());
                test.assertTrue(host.getBubble().is(Items.BED.pick(dev.clayfolk.city.Faction.of(c.faction()).dye)), "the keeper of the inn shows " + host.getBubble());
                host.interact(p, InteractionHand.MAIN_HAND, host.position());
                test.assertTrue(!host.getBubble().isEmpty(), "the keeper of the inn has nothing more to say");
                // Someone who keeps nothing says whose they are.
                Dweller other = people.stream().filter(d -> d.lot() == null).findFirst().orElseThrow();
                other.interact(p, InteractionHand.MAIN_HAND, other.position());
                test.assertTrue(other.getBubble().getItem() instanceof net.minecraft.world.item.BannerItem, "one of the town shows " + other.getBubble());
                stage[0] = 2;
                return;
            }
            if (stage[0] == 2) {
                // The goods came over the mat, and the town thinks better of whoever traded twice.
                boolean tossed = !below.getEntitiesOfClass(ItemEntity.class, new AABB(stall.mat()).inflate(4), i -> ItemStack.isSameItem(i.getItem(), bought[0])).isEmpty()
                        || p.getInventory().contains(bought[0]);
                CoreView.Relation r = c.relations().get(p.getStringUUID());
                if (!tossed || r == null || r.trust() <= 0) return;
                before[0] = r.trust();
                // A city above broke through 300 blocks from here. It gets a town of its own colour by the foot of its door.
                breach[0] = new Cities.Breach(city, (c.faction() + 1) % 4, t.hearth.offset(300, 0, 0));
                towns.adopt(breach[0], null);
                test.assertTrue(towns.sister(city) == -1, "a sister town before the simulation made one");
                stage[0] = 3;
                return;
            }
            if (stage[0] == 3) {
                towns.adopt(breach[0], null);
                int id = towns.sister(city);
                if (id < 0) return;
                CoreView.Brief sister = towns.view().all().stream().filter(x -> x.id() == id).findFirst().orElseThrow();
                double far = Math.hypot(towns.worldX(sister.x()) - breach[0].crack().getX(), towns.worldZ(sister.z()) - breach[0].crack().getZ());
                test.assertTrue(sister.alive() && sister.faction() == breach[0].faction() && far > 16 && far < 80, "a sister town of faction " + sister.faction() + ", " + (int) far + " blocks from its door");
                towns.eyes.add(new Vec3(towns.worldX(sister.x()), 0, towns.worldZ(sister.z())));
                // It takes its city's word for people.
                towns.adopt(breach[0], Map.of(p.getStringUUID(), 55));
                stage[0] = 4;
                return;
            }
            if (stage[0] == 4) {
                CoreView.City sister = towns.view().cities().get(towns.sister(city));
                CoreView.Relation r = sister == null ? null : sister.relations().get(p.getStringUUID());
                if (r == null) return;
                test.assertTrue(r.trust() == 55, "the sister town trusts them " + r.trust() + " and its city 55");
                // What is done at the city above counts below, and only there.
                towns.echo(city, p.getStringUUID(), "gift", 1);
                stage[0] = 5;
                return;
            }
            if (stage[0] == 5) {
                CoreView.City sister = towns.view().cities().get(towns.sister(city));
                if (sister == null || sister.relations().get(p.getStringUUID()).trust() <= 55) return;
                test.assertTrue(c.relations().get(p.getStringUUID()).trust() <= before[0], "a gift to another town's city counted here");
                // The town has a storehouse, so it keeps potbellies, and they are its own.
                List<dev.clayfolk.under.beast.Potbelly> herd = towns.herd(b.id());
                if (herd.isEmpty()) return;
                dev.clayfolk.under.beast.Potbelly one = herd.getFirst();
                test.assertTrue(herd.size() <= Towns.HERD && one.isPersistenceRequired() && one.getHomePosition().equals(t.hearth) && one.blockPosition().closerThan(t.hearth, Towns.PASTURE + 56), "the herd of the town: " + herd.size() + ", one at " + one.blockPosition());
                before[0] = c.relations().get(p.getStringUUID()).trust();
                one.hurtServer(below, below.damageSources().playerAttack(p), 100);
                test.assertTrue(!one.isAlive(), "a potbelly took a blow of 100");
                stage[0] = 6;
                return;
            }
            if (stage[0] == 6) {
                if (c.relations().get(p.getStringUUID()).trust() >= before[0]) return;
                test.assertTrue(towns.herd(b.id()).size() < Towns.HERD, "the herd was full again at once");
                // Saved, stopped and started again, the town is the same and goes on.
                long built = t.built();
                int lots = t.lots.size(), id = towns.sister(city);
                towns.store();
                towns.start(below.getServer());
                Town again = towns.town(b.id());
                test.assertTrue(again != null && again.hearth.equals(t.hearth) && again.lots.size() == lots && again.built() == built, "the town was not kept");
                test.assertTrue(towns.sister(city) == id, "the sister town was forgotten");
                stage[0] = 60;
                return;
            }
            if (stage[0] == 60) {
                // Started again, the town knows its people again after a moment.
                if (people.size() < 4) return;
                // A drying tower of the Legion 200 blocks off sends a march, because someone is in town to see it.
                tower[0] = dev.clayfolk.legion.Towers.found(below, t.hearth.offset(-200, 0, 30));
                p.teleportTo(below, t.hearth.getX() + 2.5, t.hearth.getY() + 1, t.hearth.getZ() + 0.5, Set.of(), 0, 0, false);
                test.assertTrue(dev.clayfolk.legion.Towers.march(below, tower[0], below.getGameTime()), "no march set out for a town of " + people.size() + " with someone in it, " + (towns.level() == below));
                List<dev.clayfolk.legion.Legionary> party = marchers(below, t);
                test.assertTrue(party.size() == dev.clayfolk.legion.Towers.PARTY, party.size() + " set out");
                for (dev.clayfolk.legion.Legionary l : party) {
                    test.assertTrue(l.city() == b.id() && !l.blockPosition().closerThan(t.hearth, t.reach()) && l.getX() < t.hearth.getX(), "one of the march starts at " + l.blockPosition() + ", and the fire is at " + t.hearth);
                }
                // They are after the people of the town. Whoever only watches is left alone.
                p.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
                before[0] = c.relations().get(p.getStringUUID()).trust();
                stage[0] = 7;
                return;
            }
            if (stage[0] == 7) {
                dev.clayfolk.legion.Legionary taker = marchers(below, t).stream().filter(dev.clayfolk.legion.Legionary::leading).findFirst().orElse(null);
                if (taker == null) return;
                List<dev.clayfolk.legion.Captive> taken = below.getEntitiesOfClass(dev.clayfolk.legion.Captive.class, new AABB(taker.blockPosition()).inflate(24), dev.clayfolk.legion.Captive::led);
                test.assertTrue(!taken.isEmpty() && taken.getFirst().getFaction() == c.faction(), "one of the Legion leads nobody of this town");
                led[0] = taken.stream().min(java.util.Comparator.comparingDouble(x -> x.distanceToSqr(taker))).orElseThrow();
                // Asking does not free them. Striking down whoever leads them does.
                led[0].interact(p, InteractionHand.MAIN_HAND, led[0].position());
                test.assertTrue(led[0].led() && !led[0].free(), "one who was led off was let go for the asking");
                long alone = marchers(below, t).stream().filter(dev.clayfolk.legion.Legionary::leading).count();
                taker.hurtServer(below, below.damageSources().playerAttack(p), 500);
                test.assertTrue(!taker.isAlive(), "one of the Legion took a blow of 500");
                long still = below.getEntitiesOfClass(dev.clayfolk.legion.Captive.class, new AABB(t.hearth).inflate(t.reach() + 80), dev.clayfolk.legion.Captive::free).size();
                test.assertTrue(still >= 1 && alone >= 1, "whoever was led is not free");
                stage[0] = 8;
                return;
            }
            if (stage[0] == 8) {
                // The town heard who stood guard and who brought one of its own back.
                if (c.relations().get(p.getStringUUID()).trust() <= before[0]) return;
                // Whoever else leads somebody walks out of the town with them, and both are gone.
                for (dev.clayfolk.legion.Legionary l : marchers(below, t)) if (!l.leading()) l.discard();
                stage[0] = 9;
                return;
            }
            if (stage[0] == 9) {
                if (!marchers(below, t).isEmpty()) return;
                test.assertTrue(below.getEntitiesOfClass(dev.clayfolk.legion.Captive.class, new AABB(t.hearth).inflate(t.reach() + 80), dev.clayfolk.legion.Captive::led).isEmpty(), "someone who was led off is left behind");
                for (dev.clayfolk.legion.Legionary l : marchers(below, t)) l.discard();
                for (dev.clayfolk.legion.Captive x : below.getEntitiesOfClass(dev.clayfolk.legion.Captive.class, new AABB(t.hearth).inflate(t.reach() + 80))) x.discard();
                load(below, at[0], 128, false);
                Steps.leave(p);
                test.succeed();
            }
        });
    }

    private static Town.Lot lot(Town t, String plan) {
        return t.lots.stream().filter(l -> l.plan.equals(plan) && l.finished()).findFirst().orElse(null);
    }

    private static Dweller keeper(List<Dweller> people, Town.Lot lot) {
        return people.stream().filter(d -> d.lot() == lot).findFirst().orElse(null);
    }
}

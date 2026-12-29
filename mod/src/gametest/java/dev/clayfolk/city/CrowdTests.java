package dev.clayfolk.city;

import com.mojang.serialization.JsonOps;
import dev.clayfolk.Clayfolk;
import dev.clayfolk.folk.GolemMob;
import dev.clayfolk.folk.SoldierMob;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** People who come to look at something new, and those around an avatar with a load. */
public final class CrowdTests {
    private static final long DAWN = StreetTests.DAWN, DAY = Scene.DAY;
    private static final int CITY = 100_400;

    /** Around a big building beyond the houses of the usual town, on flat land. */
    private static Sight sight(long day) {
        Vec3 at = Vec3.atBottomCenterOf(StreetTests.FIRE).add(0, 0, 33);
        List<Vec3> spots = new ArrayList<>();
        for (int i = 0; i < 16; i++) spots.add(at.add(Math.cos(i * Math.PI / 8) * 7, 0, Math.sin(i * Math.PI / 8) * 7));
        return new Sight(at, day, spots);
    }

    /** The usual town, and a library out there. */
    private static Site town() {
        Site s = StreetTests.town(16);
        Site.Building b = new Site.Building(Marvel.LIBRARY.plan(), StreetTests.FIRE.offset(-3, 0, 30), 2, Blueprint.get(Marvel.LIBRARY.plan()).parts().size());
        s.buildings.add(b);
        Lane l = new Streets(List.of(), List.of(), Streets.of(s).houses).lane(Vec3.atBottomCenterOf(StreetTests.FIRE), b.door().at());
        List<BlockPos> way = new ArrayList<>();
        for (double d = l.length(); d > 2; d -= 0.5) {
            BlockPos p = BlockPos.containing(l.spot(d, 0, false));
            if (way.isEmpty() || !way.getLast().equals(p)) way.add(p);
        }
        s.streets.add(new Road(b.corner, way, 2));
        return s;
    }

    private static Scene scene(Site s, Streets map, Sight... sights) {
        // Nobody lives in the library.
        return StreetTests.scene(StreetTests.town(16), map, 0, 0).with(new Works(s.buildings.get(1).door().at(), null, List.of(), Map.of(), List.of(), List.of(sights), null, null, 0, 0));
    }

    @GameTest
    public void aSightSurvivesTheWireAndTheDisk(GameTestHelper test) {
        Site s = StreetTests.town(16);
        s.sights.add(sight(DAWN));
        FriendlyByteBuf b = new FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        Sight.write(b, s.sights);
        test.assertTrue(Sight.read(b).equals(s.sights), "changed on the wire");
        var ops = RegistryOps.create(JsonOps.INSTANCE, test.getLevel().registryAccess());
        var json = Site.CODEC.encodeStart(ops, s).getOrThrow();
        test.assertTrue(Site.CODEC.parse(ops, json).getOrThrow().sights.equals(s.sights), "changed on the disk");
        json.getAsJsonObject().remove("sights");
        test.assertTrue(Site.CODEC.parse(ops, json).getOrThrow().sights.isEmpty(), "an older world");
        test.succeed();
    }

    /** On the day before, on the day and after it, whatever else they do. */
    @GameTest(maxTicks = 100)
    public void nobodyLeapsOnTheWayToASight(GameTestHelper test) {
        Site s = town();
        Streets map = Streets.of(s);
        for (long day : new long[] {DAWN - DAY, DAWN, DAWN + DAY}) StreetTests.everyDay(test, map, () -> scene(s, Streets.of(s), sight(day)), () -> scene(s, Streets.read(map.write()), sight(day)), 0.85); // there is no street all around it
        test.succeed();
    }

    /** They stand around it with their faces to it, and nobody kneels, sits or mourns there. */
    @GameTest
    public void manyComeToLook(GameTestHelper test) {
        Site s = town();
        Streets map = Streets.of(s);
        Sight it = sight(DAWN);
        Scene plain = scene(s, map), c = scene(s, map, it);
        Map<Scene.Act, Integer> there = new EnumMap<>(Scene.Act.class);
        int most = 0, usual = 0;
        for (long now = DAWN + 600; now < DAWN + 8400; now += 50) {
            int n = 0;
            for (int i = 0; i < 100; i++) {
                Soldier who = new Soldier(i, 1, Soldier.REST, -1, 0, DAWN - 9000, DAWN + 40_000);
                Scene.Pose p = c.pose(who, now), was = plain.pose(who, now);
                if (Math.hypot(was.x() - it.at().x, was.z() - it.at().z) < 9 && was.act() != Scene.Act.HIDDEN) usual++;
                double off = Math.hypot(p.x() - it.at().x, p.z() - it.at().z);
                if (off > 9 || p.act() == Scene.Act.HIDDEN || p.act() == Scene.Act.WALK || p.act() == Scene.Act.IDLE || p.act() == Scene.Act.SWEEP) continue; // some live next to it
                n++;
                there.merge(p.act(), 1, Integer::sum);
                if (p.act() == Scene.Act.TALK) continue;
                float to = Lane.yaw(it.at().x - p.x(), it.at().z - p.z());
                test.assertTrue(Math.abs(net.minecraft.util.Mth.wrapDegrees(to - p.face())) < 1, i + " looks elsewhere: " + p);
            }
            most = Math.max(most, n);
        }
        Clayfolk.LOG.info("Up to {} of 100 at a new wonder at once, doing {}, and {} on a usual day", most, there, usual);
        test.assertTrue(most >= 15 && usual == 0, most + " came, and " + usual + " on a usual day");
        test.assertTrue(there.keySet().equals(Set.of(Scene.Act.GAZE, Scene.Act.POINT, Scene.Act.TALK)), "they do this: " + there);
        test.succeed();
    }

    /** Spots are found around what was built, on open ground, and there is one sight a day. */
    @GameTest
    public void thereIsRoomAroundIt(GameTestHelper test) {
        var level = test.getLevel();
        BlockPos at = WallTests.country(test, 14600, 7000, 32);
        Site s = WallTests.site(at);
        BlockPos corner = at.offset(8, 0, 8);
        Vec3 front = Vec3.atBottomCenterOf(corner.offset(2, 0, -1));
        WallTests.fill(level, corner, 5, 4, 5, Blocks.BRICKS);
        WallTests.fill(level, corner.offset(-3, 0, 0), 2, 4, 5, Blocks.BRICKS); // no room on this side
        test.assertTrue(Sight.plan(level, s, corner, 5, 5, front, DAWN + 100), "no room at all");
        Sight it = s.sights.getFirst();
        test.assertTrue(it.day() == DAWN + DAY && it.spots().size() >= 8 && it.spots().size() <= 24, it.toString());
        Set<Integer> sides = new HashSet<>();
        for (Vec3 v : it.spots()) {
            BlockPos p = BlockPos.containing(v);
            test.assertTrue(level.getBlockState(p).getCollisionShape(level, p).isEmpty() && level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP), "nobody can stand at " + v);
            if (v.z < corner.getZ()) sides.add(1);
            if (v.z > corner.getZ() + 5) sides.add(2);
        }
        test.assertTrue(sides.equals(Set.of(1)), "not in front of it: " + it.spots());
        test.assertTrue(!Sight.plan(level, s, corner, 5, 5, front, DAWN + 200) && s.sights.size() == 1, "two on one day");
        test.assertTrue(Sight.plan(level, s, corner, 5, 5, front, DAWN + DAY * 4) && s.sights.size() == 1, "the old one is still there");
        test.succeed();
    }

    /** It comes home from a real trip: children run beside it, and what it brought goes to the store on their heads. */
    @GameTest(maxTicks = 2400, padding = 24, skyAccess = true)
    public void aLoadIsMetAndTakenAway(GameTestHelper test) {
        var level = test.getLevel();
        for (BlockPos p : BlockPos.betweenClosed(0, 0, 0, 7, 0, 7)) test.setBlock(p, Blocks.STONE);
        for (BlockPos p : BlockPos.betweenClosed(0, 1, 6, 7, 4, 7)) test.setBlock(p, Blocks.STONE);
        BlockPos fire = test.absolutePos(new BlockPos(1, 1, 2));
        Site s = new Site(CITY, 0, fire, fire.getX(), fire.getZ(), List.of(), 0, false, "", Map.of(), List.of(), List.of(), List.of());
        Vec3 store = Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(6, 1, 1)));
        AvatarWork w = new AvatarWork(Clayfolk.cities(), (kind, city, more) -> {}, new ArrayList<>());
        w.ignored = p -> true;
        GolemMob m = GolemMob.send(level, Vec3.atBottomCenterOf(test.absolutePos(new BlockPos(3, 1, 3))), GolemMob.Kind.AVATAR, 0, CITY, 160, 160);
        // Six stacks would take long to dig, so most of it is given.
        AvatarWork.Job job = w.start(m, AvatarWork.Want.STONE, 6, 3, Vec3.atBottomCenterOf(fire), new Dig(CITY, Dig.Kind.QUARRY, Direction.SOUTH, test.absolutePos(new BlockPos(3, 1, 5))), null, List.of());
        Escort escort = new Escort();
        List<SoldierMob> sent = new ArrayList<>();
        int[] seen = new int[3];
        boolean[] gave = {false};
        // It is forgotten as soon as the last of them is done.
        Escort.Party[] party = {null};
        test.onEachTick(() -> {
            if (!job.over) job.tick(level, false);
            if (job.homeward() && !gave[0] && !job.over) {
                gave[0] = true;
                job.load.merge(net.minecraft.world.item.Items.COBBLESTONE, 64 * 5, Integer::sum);
            }
            if (test.getTick() % 10 != 0) return;
            escort.think(s, job, store, true, 20, i -> {
                SoldierMob x = SoldierMob.send(level, Vec3.atBottomCenterOf(fire).add(i * 0.3 - 1, 0, 1), SoldierMob.Role.SCOUT, 0, CITY, false);
                sent.add(x);
                return x;
            }, test.getTick());
            Escort.Party p = escort.of(CITY);
            if (p == null) return;
            party[0] = p;
            seen[0] = Math.max(seen[0], p.children.size());
            for (SoldierMob k : p.children) if (k.position().distanceTo(m.position()) < 3) seen[1]++;
            for (SoldierMob k : p.haulers) if (!k.getItemBySlot(EquipmentSlot.HEAD).isEmpty()) seen[2]++;
        });
        test.succeedWhen(() -> {
            test.assertTrue(job.over && escort.of(CITY) == null && gave[0], "not over: " + job + ", " + java.util.Arrays.toString(seen));
            test.assertTrue(seen[0] == Escort.CHILDREN && seen[1] > 5, "children: " + java.util.Arrays.toString(seen));
            test.assertTrue(seen[2] > 5 && party[0].carried == Escort.HAULERS, party[0].carried + " loads were put away, " + java.util.Arrays.toString(seen));
            test.assertTrue(sent.size() == Escort.CHILDREN + Escort.HAULERS && sent.stream().allMatch(x -> x.isRemoved() || x.getItemBySlot(EquipmentSlot.HEAD).isEmpty()), sent.size() + " were sent, and someone kept a load");
            Clayfolk.LOG.info("Around an avatar with a load: {}", java.util.Arrays.toString(seen));
            sent.forEach(net.minecraft.world.entity.Entity::discard);
            m.discard();
        });
    }
}

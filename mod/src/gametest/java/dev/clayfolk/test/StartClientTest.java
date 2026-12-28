package dev.clayfolk.test;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.city.CoreView;
import dev.clayfolk.city.Site;
import dev.clayfolk.client.ClientFolk;
import dev.clayfolk.folk.FolkContent;
import dev.clayfolk.folk.SoldierMob;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.phys.Vec3;

/** A new player's first minutes in ordinary terrain, and how well the clay people get about in it. */
public final class StartClientTest extends Play {
    private static final String[] SEEDS = System.getenv().getOrDefault("CLAYFOLK_SEEDS", "clay").split(",");

    @Override
    public void runTest(ClientGameTestContext context) {
        if (!wanted(getClass())) return;
        game = context;
        for (String seed : SEEDS) {
            try (TestSingleplayerContext w = game.worldBuilder().setUseConsistentSettings(false).adjustSettings(s -> {
                s.setSeed(seed);
                s.setAllowCommands(true);
            }).create()) {
                world = w;
                game.getInput().resizeWindow(1600, 900);
                firstCamp(seed);
                makeOne(seed);
                getAbout(seed);
            }
        }
        Clayfolk.LOG.info("Start client test passed");
    }

    /** Nobody types a command here. The walk is done for the player. */
    private void firstCamp(String seed) {
        waitFor(200, () -> server(p -> Clayfolk.cities().nearestCity(p.getX(), p.getZ()) != null), "a first camp exists");
        double[] walk = server(p -> {
            BlockPos at = Clayfolk.cities().nearestCity(p.getX(), p.getZ());
            return new double[] {at.getX(), at.getZ(), Math.hypot(at.getX() - p.getX(), at.getZ() - p.getZ())};
        });
        check(walk[2] < 200, "the first camp is " + walk[2] + " blocks away");
        run("time set 1000");
        run("gamemode spectator @a");
        // Stand well back, where only the smoke would show.
        double[] from = server(p -> {
            double f = Math.max(0, 1 - 55 / walk[2]);
            return new double[] {p.getX() + (walk[0] - p.getX()) * f, p.getZ() + (walk[1] - p.getZ()) * f};
        });
        tp(from[0], 110, from[1], 0, 20);
        waitFor(400, () -> cities(c -> !c.places().isEmpty()), "the camp settled");
        BlockPos c = center();
        aim(Vec3.atBottomCenterOf(c).add(0, 12, 0));
        game.waitTicks(120);
        picture("smoke-" + seed);
        Clayfolk.LOG.info("Audit {}: first camp {} blocks from the start, about {} seconds on foot", seed, Math.round(walk[2]), Math.round(walk[2] / 4.3));
    }

    /** Clay in, soldiers out, and four of them start something. */
    private void makeOne(String seed) {
        ItemStack made = server(p -> {
            CraftingInput in = CraftingInput.of(1, 2, List.of(new ItemStack(Items.CLAY_BALL), new ItemStack(Items.CLAY)));
            return p.level().recipeAccess().getRecipeFor(RecipeType.CRAFTING, in, p.level()).map(r -> r.value().assemble(in)).orElse(ItemStack.EMPTY);
        });
        check(made.is(FolkContent.COMPANION), "clay did not become a soldier but " + made);
        world.getServer().runOnServer(s -> s.getPlayerList().getPlayers().getFirst().getInventory().add(new ItemStack(Items.CLAY_BALL)));
        game.waitTicks(5);
        check(server(p -> p.getRecipeBook().contains(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.RECIPE, dev.clayfolk.mini.MiniContent.id("clay_soldier")))),
                "picking up clay did not teach the recipe");
        // Dry ground some way from the first camp.
        BlockPos camp = center();
        BlockPos spot = null;
        for (int turn = 0; turn < 12 && spot == null; turn++) {
            int x = camp.getX() + (int) (Math.cos(turn * 0.52) * 130), z = camp.getZ() + (int) (Math.sin(turn * 0.52) * 130);
            tp(x, 120, z, 0, 90);
            game.waitTicks(40);
            spot = server(p -> {
                for (int d = 0; d < 20; d++) {
                    int gx = x + d, y = dev.clayfolk.city.Ground.top(p.level(), gx, z);
                    BlockPos b = new BlockPos(gx, y, z);
                    if (y != dev.clayfolk.city.Ground.NONE && p.level().getBlockState(b).isAir() && p.level().getBlockState(b.above()).isAir()
                            && p.level().getBlockState(b.north()).canBeReplaced() && p.level().getBlockState(b.north().below()).isSolidRender()) return b;
                }
                return null;
            });
        }
        check(spot != null, "nowhere dry to stand");
        int before = cities(c -> c.places().size());
        long cities = cities(c -> c.status().cities());
        run("gamemode survival @a");
        run("effect give @p resistance 600 4 true");
        tp(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, 180, 60);
        game.getInput().holdKey(o -> o.keyShift);
        String stand = "tp @a " + (spot.getX() + 0.5) + " " + spot.getY() + " " + (spot.getZ() + 0.5) + " 180 60";
        for (int i = 0; i < 4; i++) {
            world.getServer().runOnServer(s -> s.getPlayerList().getPlayers().getFirst().getInventory().setItem(0, made.copy()));
            run(stand);
            game.waitTicks(4);
            press(1);
            game.waitTicks(4);
            Clayfolk.LOG.info("Set down {}, hand has {}", i + 1, server(p -> p.getInventory().getItem(0).getCount()));
        }
        int down = server(p -> p.level().getEntitiesOfClass(SoldierMob.class, p.getBoundingBox().inflate(24), m -> m.role == SoldierMob.Role.STRAY).size());
        game.takeScreenshot("made-" + seed);
        check(down >= 4, "only " + down + " were set down");
        game.getInput().releaseKey(o -> o.keyShift);
        waitFor(900, () -> cities(c -> c.places().size()) > before, "four soldiers started a camp (" + cities + " before)");
        int left = server(p -> p.level().getEntitiesOfClass(SoldierMob.class, p.getBoundingBox().inflate(24), m -> m.role == SoldierMob.Role.STRAY && m.isPersistenceRequired()).size());
        check(left == 0, left + " soldiers were left over");
        Clayfolk.LOG.info("Audit {}: a player's four soldiers became {}", seed, cities(c -> c.places().getLast().name()));
        shot(cities(c -> c.places().getLast()), 5, "own-camp-" + seed);
    }

    /** Follows everyone on show for a while, and looks at every path. */
    private void getAbout(String seed) {
        run("time set 1000");
        run("clayfolk skip 3");
        Site home = cities(c -> c.places().getFirst());
        shot(home, 11, "about-" + seed);
        game.waitTicks(300);
        String paths = cities(c -> c.paths());
        int[] n = new int[5];
        for (int i = 0; i < 60; i++) {
            int[] seen = game.computeOnClient(mc -> {
                int all = 0, solid = 0, lava = 0, mini = 0, high = 0;
                for (SoldierMob m : ClientFolk.all()) {
                    BlockPos at = BlockPos.containing(m.getX(), m.getY() + 0.2, m.getZ());
                    var s = mc.level.getBlockState(at);
                    all++;
                    if (s.is(dev.clayfolk.mini.MiniContent.MINI_BLOCK)) mini++;
                    else if (s.isSolidRender()) {
                        if (solid++ == 0) Clayfolk.LOG.info("Audit inside {}: {} at {}, ground at {}, {} blocks from the fire at {}", s.getBlock(), m.role, m.position(),
                                dev.clayfolk.city.Ground.top(mc.level, at.getX(), at.getZ()), Math.hypot(m.getX() - home.center.getX(), m.getZ() - home.center.getZ()), home.center);
                    }
                    if (mc.level.getFluidState(at).is(net.minecraft.tags.FluidTags.LAVA)) lava++;
                    if (mc.level.getBlockState(at.below()).isAir() && mc.level.getBlockState(at.below(2)).isAir() && s.isAir()) {
                        if (high++ == 0) Clayfolk.LOG.info("In mid-air: {} at {}, ground at {}, {} blocks from the fire at {}", m.role, m.position(),
                                dev.clayfolk.city.Ground.top(mc.level, at.getX(), at.getZ()), Math.hypot(m.getX() - home.center.getX(), m.getZ() - home.center.getZ()), home.center);
                    }
                }
                return new int[] {all, solid, lava, mini, high};
            });
            for (int k = 0; k < 5; k++) n[k] += seen[k];
            game.waitTicks(5);
        }
        Clayfolk.LOG.info("Audit {}: {} sightings, {} inside blocks, {} in lava, {} inside mini builds, {} in mid-air; {}", seed, n[0], n[1], n[2], n[3], n[4], paths);
        check(n[0] > 100, "hardly anybody was out: " + n[0]);
        check(n[2] == 0, "soldiers walked through lava");
        check(n[1] * 50 < n[0], n[1] + " of " + n[0] + " sightings were inside blocks");
        check(n[4] * 50 < n[0], n[4] + " of " + n[0] + " sightings were in mid-air");
    }

    private void shot(Site s, int away, String name) {
        BlockPos c = s.center;
        run("gamemode spectator @a");
        tp(c.getX() + 0.5 + away * 0.7, c.getY() + away * 0.6, c.getZ() + 0.5 + away * 0.7, 135, 33);
        game.waitTicks(20);
        world.getConnection().waitForChunksRender();
        picture(name);
    }

    static CoreView.City seen(Site s) {
        return Clayfolk.cities().seen().cities().get(s.city);
    }
}

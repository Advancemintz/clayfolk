package dev.clayfolk.under;

import dev.clayfolk.folk.CompanionItem;
import dev.clayfolk.folk.Rider;
import dev.clayfolk.folk.SoldierMob;
import java.util.List;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.world.phys.Vec3;

/** Shows clay people of clay, umber and grog, soft and baked, plain and stained, standing in a row and lying in the pack. */
public final class PeopleClientTest extends UnderPlay {
    private static Rider one(int clay, boolean baked, int faction) {
        Rider r = new Rider(Rider.nameFor(clay * 7 + faction + 3), faction, -1, 10).withClay(clay);
        return baked ? r.fired() : r;
    }

    @Override
    void play() {
        fill(-4, 0, -6, 8, 6, 6, "air");
        fill(-3, -1, -5, 7, -1, 5, "minecraft:smooth_stone");
        // Three clays across, plain and then stained blue. The row in front is soft, and the one far behind it is baked.
        server.runOnServer(s -> {
            for (int clay = 0; clay < 3; clay++) for (int baked = 0; baked < 2; baked++) for (int f = 0; f < 2; f++) {
                Vec3 to = new Vec3(at.getX() + 0.5 + clay * 0.8 + f * 0.4, at.getY(), at.getZ() - 0.5 - baked * 3);
                SoldierMob m = SoldierMob.companion(s.overworld(), to, one(clay, baked == 1, f == 0 ? -1 : 11), null);
                m.setNoAi(true);
                m.setYRot(0);
                m.setYBodyRot(0);
                m.setYHeadRot(0);
            }
        });
        game.waitTicks(20);
        // From their own height, which is under the floor for anyone with a body.
        run("gamemode spectator @a");
        look(1.5, 0.45, 1.0, 1.5, 0.25, -0.5);
        shot("people-soft");
        look(1.5, 0.45, -2.0, 1.5, 0.25, -3.5);
        shot("people-baked");
        int[] count = ask(s -> {
            List<SoldierMob> all = s.overworld().getEntitiesOfClass(SoldierMob.class, me(s).getBoundingBox().inflate(8));
            return new int[] {all.size(), (int) all.stream().filter(SoldierMob::baked).count(), (int) all.stream().filter(m -> m.clay() == Rider.GROG).count()};
        });
        check(count[0] == 12 && count[1] == 6 && count[2] == 4, "not twelve of them, six baked and four of grog: " + java.util.Arrays.toString(count));

        run("gamemode survival @a");
        stand(1.5, 0, 2.5, 1.5, 1, -0.5);
        run("clear @a");
        server.runOnServer(s -> {
            for (int clay = 0; clay < 3; clay++) for (int baked = 0; baked < 2; baked++) for (int f = 0; f < 2; f++) {
                me(s).getInventory().setItem(9 + baked * 9 + clay * 2 + f, CompanionItem.stack(one(clay, baked == 1, f == 0 ? -1 : 11).withHealth(clay == 0 ? 10 : 9)));
            }
        });
        game.waitTicks(5);
        game.setScreen(() -> new InventoryScreen(net.minecraft.client.Minecraft.getInstance().player));
        game.waitTicks(10);
        shot("people-pack");
        game.setScreen(() -> null);
        game.waitTicks(5);
    }
}

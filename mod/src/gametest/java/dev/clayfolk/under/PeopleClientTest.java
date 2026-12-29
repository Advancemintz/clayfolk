package dev.clayfolk.under;

import dev.clayfolk.folk.CompanionItem;
import dev.clayfolk.folk.Rider;
import dev.clayfolk.folk.SoldierMob;
import java.util.List;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.world.phys.Vec3;

/** Shows clay people of the five clays, soft and baked, plain and stained, and baked ones with each glaze, standing in rows and lying in the pack. */
public final class PeopleClientTest extends UnderPlay {
    private static Rider one(int clay, boolean baked, int faction) {
        Rider r = new Rider(Rider.nameFor(clay * 7 + faction + 3), faction, -1, 10).withClay(clay);
        return baked ? r.fired() : r;
    }

    @Override
    void play() {
        fill(-4, 0, -10, 9, 6, 6, "air");
        fill(-3, -1, -9, 8, -1, 5, "minecraft:smooth_stone");
        // Five clays across, plain and then stained blue. The row in front is soft, and the one far behind it is baked.
        // Behind those, someone baked with each of the six glazes, and last one who is only dipped.
        server.runOnServer(s -> {
            for (int g = 0; g <= Glaze.values().length; g++) {
                Rider r = one(0, true, -1);
                r = g < Glaze.values().length ? r.dipped(Glaze.values()[g]).fired() : r.dipped(Glaze.COBALT);
                SoldierMob m = SoldierMob.companion(s.overworld(), new Vec3(at.getX() + 0.5 + g * 0.6, at.getY(), at.getZ() - 6.5), r, null);
                m.setNoAi(true);
                m.setYRot(0);
                m.setYBodyRot(0);
                m.setYHeadRot(0);
            }
            for (int clay = 0; clay < 5; clay++) for (int baked = 0; baked < 2; baked++) for (int f = 0; f < 2; f++) {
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
        look(2.5, 0.45, 1.5, 2.5, 0.25, -0.5);
        shot("people-soft");
        look(2.5, 0.45, -1.5, 2.5, 0.25, -3.5);
        shot("people-baked");
        look(2.3, 0.45, -4.6, 2.3, 0.25, -6.5);
        shot("people-glazed");
        look(1.1, 0.4, -5.6, 1.1, 0.25, -6.5);
        shot("people-glazed-close");
        int[] count = ask(s -> {
            List<SoldierMob> all = s.overworld().getEntitiesOfClass(SoldierMob.class, me(s).getBoundingBox().inflate(8));
            return new int[] {all.size(), (int) all.stream().filter(SoldierMob::baked).count(), (int) all.stream().filter(m -> m.clay() == Rider.GROG).count()};
        });
        check(count[0] == 27 && count[1] == 17 && count[2] == 4, "not twenty-seven of them, seventeen baked and four of grog: " + java.util.Arrays.toString(count));

        run("gamemode survival @a");
        stand(1.5, 0, 2.5, 1.5, 1, -0.5);
        run("clear @a");
        server.runOnServer(s -> {
            // A row holds nine: the stained one of kaolin is left out.
            for (int clay = 0; clay < 5; clay++) for (int baked = 0; baked < 2; baked++) for (int f = 0; f < 2 && clay * 2 + f < 9; f++) {
                Rider r = one(clay, baked == 1, f == 0 ? -1 : 11);
                me(s).getInventory().setItem(9 + baked * 9 + clay * 2 + f, CompanionItem.stack(r.withHealth(clay == 0 ? 10 : r.most() - 3)));
            }
            for (int g = 0; g <= Glaze.values().length; g++) {
                Rider r = one(0, true, -1);
                me(s).getInventory().setItem(27 + g, CompanionItem.stack(g < Glaze.values().length ? r.dipped(Glaze.values()[g]).fired() : r.dipped(Glaze.COBALT)));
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

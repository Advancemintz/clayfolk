package dev.clayfolk.court;

import dev.clayfolk.Clayfolk;
import dev.clayfolk.under.Cones;
import dev.clayfolk.under.boss.Bosses;
import dev.clayfolk.under.boss.Empress;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;

/**
 * How it stands between the Court and its Empress. She is put in her hall once, and stays near it. If nobody of her
 * Court was killed by a player, she does not die at the end: she kneels, gives up the white cone, and from then on
 * is no danger. If somebody was, she fights to the end and leaves the cone as the others leave theirs.
 */
final class Throne {
    /** How far from the middle of her hall she goes, which is all of the hall, so that nobody strikes her from where she does not fight. And how much the towns of the Soft think of whoever ends it. */
    static final int ROAMS = 11, ENDED = 6;

    private Throne() {}

    /** Says once what follows when she yields. */
    static void register() {
        Empress.yields(Throne::yielded);
    }

    /** Sees to it that the Empress is in her hall while she waits there, and that she knows what was done to her Court. */
    static void see(ServerLevel level, CourtSave save, Court court) {
        BlockPos hall = court.hall();
        if (!save.throned && save.empress == CourtSave.WAITS) {
            Empress e = Bosses.EMPRESS.create(level, EntitySpawnReason.EVENT);
            if (e == null) return;
            // She looks down her hall at whoever comes in by the gate.
            e.snapTo(hall.getX() + 0.5, hall.getY(), hall.getZ() + 0.5, 0, 0);
            e.setYHeadRot(0);
            e.setYBodyRot(0);
            e.setHomeTo(hall, ROAMS);
            e.setPersistenceRequired();
            e.courtHarmed = save.harmed;
            if (!level.addFreshEntity(e)) return;
            save.throned = true;
            save.setDirty();
            return;
        }
        for (Empress e : here(level, court)) e.courtHarmed = save.harmed;
    }

    /** She, if she is in the world near her hall. */
    static List<Empress> here(ServerLevel level, Court court) {
        return level.getEntitiesOfClass(Empress.class, new AABB(court.hall()).inflate(Court.REACH + 24, 40, Court.REACH + 24), Empress::isAlive);
    }

    /** One of the Court was killed: she hears of it at once, wherever in her hall she is. */
    static void harmed(ServerLevel level, Court court) {
        for (Empress e : here(level, court)) e.courtHarmed = true;
    }

    /** She kneels to the one who struck her last, and gives up the cone. */
    private static void yielded(Empress e, ServerPlayer by) {
        if (!(e.level() instanceof ServerLevel level)) return;
        CourtSave save = Court.save(level);
        if (save.empress != CourtSave.WAITS) return;
        save.empress = CourtSave.YIELDED;
        save.sworn = by == null ? null : by.getUUID();
        save.setDirty();
        ItemStack cone = new ItemStack(Cones.WHITE);
        if (by == null || !by.getInventory().add(cone)) e.spawnAtLocation(level, cone);
        if (by == null) return;
        Clayfolk.towns().thank(by, -1, ENDED);
        by.sendOverlayMessage(Component.translatable("message.clayfolk.empress_yielded"));
    }

    /** Something died. True if it was the Empress, who is then gone for good. */
    static boolean fell(LivingEntity entity, ServerPlayer by) {
        if (!(entity instanceof Empress) || !(entity.level() instanceof ServerLevel level)) return false;
        CourtSave save = Court.save(level);
        if (save.empress != CourtSave.WAITS) return true;
        save.empress = CourtSave.FELL;
        save.setDirty();
        if (by == null) return true;
        Clayfolk.towns().thank(by, -1, ENDED);
        by.sendOverlayMessage(Component.translatable("message.clayfolk.empress_fell"));
        return true;
    }
}

package dev.clayfolk.court;

import dev.clayfolk.legion.Forts;
import dev.clayfolk.legion.Towers;
import dev.clayfolk.under.UnderContent;
import dev.clayfolk.under.boss.Bosses;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

/**
 * How far the story has come: how many of the four who hold a cone have been beaten. Each one that falls makes the
 * lands below harder for the Legion to take, so it turns to the land above. That is why kiln parties start after
 * the first and grow with each.
 */
public final class Acts {
    private Acts() {}

    /** From 0 to 4: the Unshaped, Old Crazing, the Bottle Kiln, and the Empress, who counts whether she fell or yielded. */
    public static int count(MinecraftServer server) {
        ServerLevel below = server.getLevel(UnderContent.UNDERCLAY);
        if (below == null) return 0;
        int n = 0;
        if (Towers.unshapedBeaten(below)) n++;
        if (Bosses.crazingSlain(below)) n++;
        if (Forts.kilnOut(below)) n++;
        if (Court.save(below).empress != CourtSave.WAITS) n++;
        return n;
    }
}

package dev.clayfolk.court;

import net.minecraft.server.level.ServerLevel;

/** How it stands between the Court and its Empress. She is Lane B's: until she is here, nobody stands in the hall. */
final class Throne {
    private Throne() {}

    /** Sees to it that the Empress is in her hall while she waits there, and that she knows what was done to her Court. */
    static void see(ServerLevel level, CourtSave save, Court court) {}
}

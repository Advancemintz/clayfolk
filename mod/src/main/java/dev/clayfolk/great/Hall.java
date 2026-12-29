package dev.clayfolk.great;

import net.minecraft.world.level.block.state.BlockState;

/** The King's hall inside the Great Kiln: its vents, and the King in the middle of it. */
final class Hall {
    private Hall() {}

    /** What lies in the floor where a vent is. */
    static BlockState vent() {
        return GreatContent.FLOOR.defaultBlockState();
    }
}

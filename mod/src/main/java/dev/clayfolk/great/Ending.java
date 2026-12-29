package dev.clayfolk.great;

import dev.clayfolk.Clayfolk;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * What happens when the King is broken. His fire goes out, and with it the fire in every one of the Legion: they
 * stand where they are, for good. Forts fill up no more and their pens are opened, the fires of the drying towers
 * go out, and nobody marches on a town again. The Great Kiln goes dark, and the floor over the First Pool cracks.
 * What shut the stack falls in with the fire that stood on it, so the sky looks down the stack onto the pool.
 * Above, no more kiln parties come up: that is the core's business, which hears of it as a fifth act.
 */
public final class Ending {
    /** How much every town below thinks of it. */
    static final int THANKS = 60;

    private Ending() {}

    /** The King of this world is broken, by this player or by nobody in particular. Nothing happens the second time. */
    public static boolean broke(ServerLevel below, ServerPlayer by) {
        GreatSave save = Great.save(below);
        if (save.king == GreatSave.BROKEN) return false;
        save.king = GreatSave.BROKEN;
        save.by = by == null ? null : by.getUUID();
        save.ended = below.getGameTime();
        save.setDirty();
        if (by != null && Clayfolk.towns() != null) Clayfolk.towns().thank(by, -1, THANKS);
        for (ServerPlayer p : below.getServer().getPlayerList().getPlayers()) {
            p.sendSystemMessage(Component.translatable(p.level() == below ? "message.clayfolk.king_broken" : "message.clayfolk.king_broken_above"));
        }
        if (save.kiln != null) below.playSound(null, save.kiln.at, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 4, 0.5f);
        return true;
    }

    /**
     * Puts the embers of the Great Kiln out, opens its stack to the sky, and cracks what is baked over the First
     * Pool, once, when the land it stands on is loaded. Blocks that somebody put there are left as they are.
     */
    static void darken(ServerLevel level, GreatSave save, Great g) {
        if (save.dark || !g.built()) return;
        // If it was said by command that he is broken, he still stands there. Then he breaks now.
        dev.clayfolk.under.boss.KilnKing king = Hall.king(level, g);
        if (king != null) king.kill(level);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        BlockState out = GreatContent.EMBERS.defaultBlockState().setValue(GreatContent.Embers.LIT, false), cracked = GreatContent.CRACKED.defaultBlockState();
        for (int lx = -Great.OUT; lx <= Great.OUT; lx++) {
            for (int lz = -Great.OUT; lz <= Great.OUT; lz++) {
                for (int dy = -Great.POOL_DEEP; dy <= Great.TOP; dy++) {
                    p.setWithOffset(g.at, lx, dy, lz);
                    BlockState now = level.getBlockState(p);
                    if (Great.flue(lx, dy, lz)) {
                        if ((now.is(GreatContent.EMBERS) || now.is(GreatContent.BRICK)) && !dev.clayfolk.city.Placed.is(level, p)) level.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                    } else if (now.is(GreatContent.EMBERS) && now.getValue(GreatContent.Embers.LIT)) level.setBlock(p, out, Block.UPDATE_CLIENTS);
                    else if (dy <= 0 && now.is(GreatContent.FLOOR) && Great.pool(lx, dy, lz)) level.setBlock(p, cracked, Block.UPDATE_CLIENTS);
                }
            }
        }
        level.playSound(null, g.at, SoundEvents.DECORATED_POT_SHATTER, SoundSource.BLOCKS, 3, 0.5f);
        save.dark = true;
        save.setDirty();
    }
}

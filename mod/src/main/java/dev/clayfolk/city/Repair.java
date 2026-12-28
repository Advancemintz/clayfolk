package dev.clayfolk.city;

import dev.clayfolk.mini.Cell;
import dev.clayfolk.mini.MiniBlockEntity;
import dev.clayfolk.mini.MiniContent;
import dev.clayfolk.mini.PieceGrid;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Finds pieces missing from finished work and puts them back. The core pays for
 * them in clay, so a gap is filled only once its builders have brought some.
 * Raiders who win knock pieces out here, as the core has already decided.
 */
final class Repair {
    /** Ticks between looking over one building, putting a piece back, and raiders' blows. */
    private static final int LOOK = 20, MEND = 4, BLOW = 5;
    /** Pieces that fall with one blow, and the percentage of a building that raiders leave alone. */
    private static final int FALL = 10, SPARED = 40;

    private Repair() {}

    /** Drawings and tents cost no clay. */
    private static boolean free(Site.Building b) {
        return b.art() || b.plan.equals("tent");
    }

    /**
     * One turn of all this. Returns clay pieces newly found missing, for the
     * core to hear of. {@code damage} is the clay it still has to put back.
     */
    static int work(ServerLevel level, Site site, long damage, long now) {
        return work(level, site, damage, Builder.PIECES_PER_CLAY, now);
    }

    /** {@code per} is the visible pieces for each piece of clay. */
    static int work(ServerLevel level, Site site, long damage, double per, long now) {
        if (site.razed > 0) {
            if (now % BLOW == 0) blow(level, site);
            return 0;
        }
        int lost = 0;
        if (now % LOOK == 0 && !site.buildings.isEmpty()) {
            lost = look(level, site, site.buildings.get(site.looked++ % site.buildings.size()), per);
        }
        if (now % MEND == 0) mend(level, site, Math.round(damage * per));
        return lost;
    }

    /** A block was just broken here. */
    static int broken(ServerLevel level, Site site, BlockPos pos) {
        return broken(level, site, pos, Builder.PIECES_PER_CLAY);
    }

    static int broken(ServerLevel level, Site site, BlockPos pos, double per) {
        int lost = 0;
        for (Site.Building b : site.buildings) {
            BlockPos c = b.corner;
            if (pos.getX() >= c.getX() && pos.getX() < c.getX() + b.blueprint().blocksX(b.turns)
                    && pos.getZ() >= c.getZ() && pos.getZ() < c.getZ() + b.blueprint().blocksZ(b.turns)) lost += look(level, site, b, per);
        }
        return lost;
    }

    static Cell cell(Site.Building b, int part) {
        return Builder.cell(b, b.blueprint().turned(b.blueprint().parts().get(part), b.turns));
    }

    /** Whether a piece is gone and there is room for it. Whatever a player put there instead stays. */
    static boolean missing(ServerLevel level, Cell c) {
        BlockState s = level.getBlockState(c.block());
        if (s.is(MiniContent.MINI_BLOCK) && !Road.is(s)) {
            return level.getBlockEntity(c.block()) instanceof MiniBlockEntity m && m.grid().get(c.x(), c.y(), c.z()) == null;
        }
        return Builder.free(level, c.block());
    }

    /** Notes what is missing from one building, and returns how many pieces that nobody knew of. */
    static int gone(ServerLevel level, Site.Building b) {
        int found = 0;
        for (int i = 0; i < b.done; i++) {
            boolean gone = missing(level, cell(b, i));
            if (!gone) b.gaps.remove(i); // someone put it back
            else if (b.gaps.add(i)) found++;
        }
        return found;
    }

    /** Checks one building, and returns the clay that new gaps are worth. */
    private static int look(ServerLevel level, Site site, Site.Building b, double per) {
        if (b.wonder() || !Builder.loaded(level, b)) return 0;
        int found = gone(level, b);
        if (found == 0 || free(b)) return 0;
        site.loose += found;
        int clay = (int) (site.loose / per);
        site.loose -= (int) (clay * per);
        return clay;
    }

    /** Fills gaps, lowest first, until only {@code owed} pieces are missing. */
    private static void mend(ServerLevel level, Site site, long owed) {
        long gaps = 0;
        for (Site.Building b : site.buildings) if (!free(b)) gaps += b.gaps.size();
        long ready = gaps - owed;
        for (Site.Building b : site.buildings) {
            if (b.gaps.isEmpty() || b.wonder() || ready <= 0 && !free(b) || !Builder.loaded(level, b)) continue;
            // Faster if it was paid for long ago, while nobody was here to see.
            int n = ready > 400 ? 16 : ready > 60 ? 4 : 1;
            if (b.gaps.size() == b.done) Builder.footing(level, site, b);
            Map<BlockPos, PieceGrid> changed = new LinkedHashMap<>();
            for (Iterator<Integer> it = b.gaps.iterator(); n > 0 && it.hasNext(); n--) {
                int part = it.next();
                Cell c = cell(b, part);
                if (missing(level, c) && !Builder.set(level, site, b, part, changed, n == 1)) break; // someone is standing there
                it.remove();
            }
            Builder.apply(level, changed);
            return; // one building at a time
        }
    }

    /** Raiders wreck a few homes rather than scratching all of them. */
    private static void blow(ServerLevel level, Site site) {
        RandomSource random = level.getRandom();
        Site.Building b = null;
        for (Site.Building x : site.buildings) {
            boolean stands = !free(x) && x.finished() && Builder.loaded(level, x) && (x.done - x.gaps.size()) * 100 > x.done * SPARED;
            // Finish one already begun before the next.
            if (stands && (b == null || x.gaps.size() > b.gaps.size() || x.gaps.isEmpty() && b.gaps.isEmpty() && random.nextInt(3) == 0)) b = x;
        }
        if (b == null) {
            site.razed = 0;
            return;
        }
        List<Integer> up = new ArrayList<>();
        for (int i = 0; i < b.done; i++) if (!b.gaps.contains(i)) up.add(i);
        for (int k = 0; k < FALL && site.razed > 0 && !up.isEmpty(); k++) {
            // Mostly from the top.
            float r = random.nextFloat();
            int part = up.remove(up.size() - 1 - (int) (up.size() * r * r));
            strike(level, b, part, k == 0);
            site.razed--;
        }
    }

    /** Knocks out one piece, with dust and noise if {@code seen}. */
    static void strike(ServerLevel level, Site.Building b, int part, boolean seen) {
        Cell c = cell(b, part);
        if (seen) {
            BlockState look = level.getBlockEntity(c.block()) instanceof MiniBlockEntity m && m.grid().get(c.x(), c.y(), c.z()) != null
                    ? m.grid().get(c.x(), c.y(), c.z()).material().defaultBlockState() : Blocks.CLAY.defaultBlockState();
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, look), c.block().getX() + 0.5, c.block().getY() + 0.5, c.block().getZ() + 0.5,
                    20, 0.4, 0.3, 0.4, 0.05);
            level.sendParticles(ParticleTypes.LARGE_SMOKE, c.block().getX() + 0.5, c.block().getY() + 0.8, c.block().getZ() + 0.5, 3, 0.3, 0.2, 0.3, 0.01);
            look.getSounds(level).breakSound().ifPresent(x -> level.playSound(null, c.block(), x, SoundSource.BLOCKS, 0.5f, 1.4f));
        }
        Builder.remove(level, c);
        b.gaps.add(part);
    }
}

package dev.clayfolk.city;

import dev.clayfolk.folk.AltarEntity;
import dev.clayfolk.folk.FolkContent;
import dev.clayfolk.folk.Found;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;

/** An altar beside each finished wonder, and what a player may do there. */
final class Altars {
    /** Trust it takes to use one. */
    static final int TRUST = 25;
    /** Blocks from a wonder's outline where its altar may stand. Next to it is left free for people to pass. */
    private static final int NEAR = 2, FAR = 5;
    private static final int AGAIN = 600, MINUTE = 1200;

    private final Cities cities;
    /** Where each is, once found. */
    private final Map<Long, BlockPos> known = new HashMap<>();
    /** When to look for room again. */
    private final Map<Long, Long> after = new HashMap<>();

    Altars(Cities cities) {
        this.cities = cities;
    }

    void forget() {
        known.clear();
        after.clear();
    }

    private static long key(int city, Marvel kind) {
        return (long) city << 4 | kind.ordinal();
    }

    /** Whether that wonder does its work, and so its altar too. */
    private static boolean works(CoreView.City c, Marvel kind) {
        return c != null && c.alive() && c.wonders().stream().anyMatch(w -> w.kind() == kind && w.finished() && w.clay() * 2 >= w.most());
    }

    /** Every now and then, for a city that is loaded. */
    void work(ServerLevel level, Site s, CoreView.City c, long now) {
        for (CoreView.Wonder w : c.wonders()) {
            Site.Building b = Wonders.of(s, w.kind());
            if (b == null || !w.finished() || !Builder.loaded(level, b)) continue;
            long key = key(s.city, w.kind());
            BlockPos at = known.get(key);
            AltarEntity altar = at == null ? null : at(level, at, s.city, w.kind());
            if (altar == null) {
                known.remove(key);
                if (now < after.getOrDefault(key, 0L)) continue;
                after.put(key, now + AGAIN);
                altar = find(level, s, w.kind(), b);
                if (altar == null && b.finished()) {
                    altar = put(level, s, w.kind(), b);
                    // Now it is really done, which can be long after the news of it.
                    if (altar != null) Sight.plan(level, s, b.corner, b.blueprint().blocksX(b.turns), b.blueprint().blocksZ(b.turns), b.door().at(), cities.clock());
                }
                if (altar == null) continue;
                known.put(key, altar.getBlockPos());
            }
            CoreView.Altar a = c.tools().altar();
            altar.show(a.making() == w.kind() && works(c, w.kind()));
        }
    }

    /** Where the altar of a finished wonder is, or null. */
    BlockPos of(Site s, Marvel kind) {
        return known.get(key(s.city, kind));
    }

    /** Any altar of this city, for its avatar to stand by. */
    BlockPos any(Site s) {
        for (Marvel m : Marvel.values()) if (of(s, m) != null) return of(s, m);
        return null;
    }

    private static AltarEntity at(ServerLevel level, BlockPos pos, int city, Marvel kind) {
        return Ground.loaded(level, pos.getX(), pos.getZ()) && level.getBlockEntity(pos) instanceof AltarEntity a && a.city() == city && a.kind() == kind ? a : null;
    }

    /** One put up before the world was last loaded. */
    private static AltarEntity find(ServerLevel level, Site s, Marvel kind, Site.Building b) {
        BlockPos low = b.corner.offset(-FAR, -4, -FAR), high = b.corner.offset(b.blueprint().blocksX(b.turns) + FAR, 4, b.blueprint().blocksZ(b.turns) + FAR);
        for (BlockPos p : BlockPos.betweenClosed(low, high)) {
            if (!Ground.loaded(level, p.getX(), p.getZ()) || !level.getBlockState(p).is(FolkContent.ALTAR)) continue;
            AltarEntity a = at(level, p.immutable(), s.city, kind);
            if (a != null) return a;
        }
        return null;
    }

    /** The open spot nearest to the door, but not right in front of it. */
    private static AltarEntity put(ServerLevel level, Site s, Marvel kind, Site.Building b) {
        Builder.Lot lot = new Builder.Lot(level, s, b.corner, true);
        int w = b.blueprint().blocksX(b.turns), d = b.blueprint().blocksZ(b.turns);
        BlockPos best = null;
        double least = Double.MAX_VALUE;
        for (int x = b.corner.getX() - FAR; x < b.corner.getX() + w + FAR; x++) {
            for (int z = b.corner.getZ() - FAR; z < b.corner.getZ() + d + FAR; z++) {
                boolean clear = x <= b.corner.getX() - NEAR || x > b.corner.getX() + w || z <= b.corner.getZ() - NEAR || z > b.corner.getZ() + d;
                double dx = Math.abs(x + 0.5 - b.doorX()), dz = Math.abs(z + 0.5 - b.doorZ()), far = Math.hypot(dx, dz);
                if (!clear || far >= least || Math.min(dx, dz) < 1.5) continue;
                int y = lot.fits(x, z, 1, 1, 2);
                if (y == Ground.NONE) continue;
                least = far;
                best = new BlockPos(x, y, z);
            }
        }
        if (best == null) return null;
        level.setBlock(best, FolkContent.ALTAR.defaultBlockState(), Block.UPDATE_ALL);
        if (!(level.getBlockEntity(best) instanceof AltarEntity a)) return null;
        a.set(s.city, kind);
        level.sendParticles(ParticleTypes.END_ROD, best.getX() + 0.5, best.getY() + 1, best.getZ() + 0.5, 12, 0.3, 0.2, 0.3, 0.02);
        return a;
    }

    /** Nobody is there to look after them. What a player had there is left on the ground. */
    static void leave(ServerLevel level, Site s) {
        for (Marvel m : Marvel.values()) {
            Site.Building b = Wonders.of(s, m);
            AltarEntity a = b == null ? null : find(level, s, m, b);
            if (a == null) continue;
            for (ItemStack stack : a.empty()) Block.popResource(level, a.getBlockPos(), stack);
            level.removeBlock(a.getBlockPos(), false);
        }
    }

    // ---- Players ----

    /** With something in the hand they put it in, and with an empty one they ask or take. */
    void use(ServerPlayer p, AltarEntity a, ItemStack stack) {
        Site s = cities.site(a.city());
        use(p, a, stack, s, s == null || s.ruin ? null : cities.view().cities().get(s.city));
    }

    /** {@code c} is null if nobody lives there. */
    void use(ServerPlayer p, AltarEntity a, ItemStack stack, Site s, CoreView.City c) {
        long now = p.level().getGameTime();
        boolean mine = p.getUUID().equals(a.owner());
        // What is theirs they may always have back.
        if (mine && (a.making() ? a.left(now) == 0 : stack.isEmpty() && p.isShiftKeyDown())) {
            boolean done = a.making();
            if (done) Found.mark(p, "made." + a.kind().id());
            for (ItemStack out : a.empty()) if (!p.getInventory().add(out)) Block.popResource(p.level(), p.blockPosition(), out);
            a.show(false);
            p.level().playSound(null, a.getBlockPos(), done ? SoundEvents.AMETHYST_BLOCK_CHIME : SoundEvents.SLIME_SQUISH_SMALL, SoundSource.BLOCKS, 1, 1);
            return;
        }
        if (!works(c, a.kind())) {
            say(p, "cold");
            return;
        }
        CoreView.Relation r = c.relations().get(p.getStringUUID());
        if (r == null || r.trust() < TRUST) {
            say(p, "stranger", s.name());
            cities.chase(s, p);
            return;
        }
        if (a.owner() != null && !mine) {
            say(p, "taken");
            return;
        }
        Component thing = FolkContent.thing(a.kind()).getDefaultInstance().getHoverName();
        if (a.making()) {
            say(p, "wait", thing, Math.ceilDiv(a.left(now), (long) MINUTE));
            return;
        }
        int n = a.put(p.getUUID(), stack, now);
        if (n > 0) {
            stack.consume(n, p);
            a.show(false);
            p.level().playSound(null, a.getBlockPos(), SoundEvents.SLIME_SQUISH_SMALL, SoundSource.BLOCKS, 1, 0.8f);
        }
        if (a.making()) say(p, "begun", thing);
        else say(p, "needs", thing, AltarEntity.CLAY - a.clay(), Items.CLAY.getDefaultInstance().getHoverName(), AltarEntity.RARE - a.rare(), a.kind().gift.getDefaultInstance().getHoverName());
    }

    private static void say(ServerPlayer p, String what, Object... with) {
        p.sendOverlayMessage(Component.translatable("message.clayfolk.altar." + what, with));
    }
}

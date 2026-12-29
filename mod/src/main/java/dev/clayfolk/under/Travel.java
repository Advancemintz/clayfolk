package dev.clayfolk.under;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.clayfolk.city.WorldRules;
import dev.clayfolk.folk.Shrinking;
import dev.clayfolk.mini.MiniContent;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;

/**
 * Going down through a crack and coming back up. Below, a piece is a block, so whoever arrives has their own size
 * there and the time they had left to be small waits for them. They come out at the same place on the map.
 */
public final class Travel {
    /**
     * What a player who is below keeps with them.
     *
     * @param crack  the door they came in by
     * @param facing the side of it the hole is in
     * @param left   ticks of being small that were left
     */
    public record Came(BlockPos crack, Direction facing, int left) {
        static final Codec<Came> CODEC = RecordCodecBuilder.create(i -> i.group(BlockPos.CODEC.fieldOf("crack").forGetter(Came::crack),
                Direction.CODEC.fieldOf("facing").forGetter(Came::facing), Codec.INT.fieldOf("left").forGetter(Came::left)).apply(i, Came::new));
    }

    private static final AttachmentType<Came> CAME = AttachmentRegistry.create(MiniContent.id("came_down"), b -> b.persistent(Came.CODEC).copyOnDeath());
    /** Nobody goes through a door again sooner than this many ticks after the last time. */
    private static final int WAIT = 40;
    /** Whoever comes up without any time left is small for this long, to get out of the well. */
    private static final int LEAST = 600;
    /** How far a root is filled in under its foot, and how tall its foot is. */
    private static final int FILL = 40, FOOT = 5;
    /** How many steps there may be from the door down to the ground. */
    private static final int STEPS = 12;

    private Travel() {}

    static void register() {
        ServerPlayerEvents.AFTER_RESPAWN.register(Travel::woke);
    }

    /** Whether this is the land under the map. */
    public static boolean below(Level level) {
        return level.dimension() == UnderContent.UNDERCLAY;
    }

    /** What a player who is below came down with, or null. */
    public static Came came(ServerPlayer p) {
        return p.getAttached(CAME);
    }

    /** A player has walked into the hole of a crack. */
    public static void down(ServerPlayer p, BlockPos where, Direction facing) {
        // The game hands out positions that it changes again afterwards.
        BlockPos crack = where.immutable();
        if (p.isSpectator() || p.isOnPortalCooldown() || p.isPassenger() || p.level().dimension() != Level.OVERWORLD) return;
        p.setPortalCooldown(WAIT);
        ServerLevel from = p.level(), to = from.getServer().getLevel(UnderContent.UNDERCLAY);
        if (to == null || !from.getGameRules().get(WorldRules.UNDERCLAY)) {
            p.sendOverlayMessage(Component.translatable("message.clayfolk.door.shut"));
            return;
        }
        Doors doors = Doors.of(from.getServer());
        Doors.Door door = doors.above(crack);
        if (door == null || door.facing() != facing) {
            door = new Doors.Door(crack, facing, root(to, crack.getX(), crack.getZ(), facing.getOpposite()));
            doors.add(door);
        }
        p.setAttached(CAME, new Came(crack, facing, Shrinking.left(p)));
        Direction out = facing.getOpposite(), right = out.getClockWise();
        Vec3 spot = Vec3.atBottomCenterOf(door.below()).add(right.getStepX() * 0.5 + out.getStepX() * 1.5, 0, right.getStepZ() * 0.5 + out.getStepZ() * 1.5);
        from.playSound(null, crack, SoundEvents.SLIME_SQUISH, SoundSource.PLAYERS, 1, 0.6f);
        ServerPlayer there = p.teleport(new TeleportTransition(to, spot, Vec3.ZERO, out.toYRot(), 0, TeleportTransition.DO_NOTHING));
        if (there == null) return;
        Shrinking.big(there);
        there.setPortalCooldown(WAIT);
        there.sendOverlayMessage(Component.translatable("message.clayfolk.door.down"));
    }

    /** A player has walked into the light at the foot of a root. */
    static void up(ServerPlayer p, BlockPos light) {
        if (p.isSpectator() || p.isOnPortalCooldown() || p.isPassenger() || !below(p.level())) return;
        p.setPortalCooldown(WAIT);
        Doors.Door door = Doors.of(p.level().getServer()).below(light);
        if (door == null) return;
        Came came = p.getAttached(CAME);
        ServerPlayer there = p.teleport(new TeleportTransition(p.level().getServer().overworld(), outside(door.above(), door.facing()), Vec3.ZERO, door.facing().toYRot(), 0, TeleportTransition.DO_NOTHING));
        if (there == null) return;
        there.removeAttached(CAME);
        there.setPortalCooldown(WAIT);
        Shrinking.small(there, Math.max(LEAST, came == null ? 0 : came.left()));
    }

    /** Just outside the hole of a crack, on the floor. */
    private static Vec3 outside(BlockPos crack, Direction facing) {
        return Vec3.atBottomCenterOf(crack).add(facing.getStepX() * 0.72, 0, facing.getStepZ() * 0.72);
    }

    /** Who is to wake at their door, see {@link #woke}. */
    private static final java.util.Map<java.util.UUID, Came> WAKING = new java.util.HashMap<>();

    /**
     * Whoever dies below without a bed there wakes at the door they came in by, above, and as big as they are.
     * Not at once: while the game still wakes them, it would move the one who died and not the one who woke.
     */
    private static void woke(ServerPlayer old, ServerPlayer p, boolean alive) {
        if (alive || !below(old.level()) || below(p.level())) return;
        // Asked of the one who died: what they had with them may not have been handed on yet.
        Came came = old.getAttached(CAME);
        if (came != null) WAKING.put(p.getUUID(), came);
    }

    public static void tick(net.minecraft.server.MinecraftServer server) {
        if (WAKING.isEmpty()) return;
        for (var waking : java.util.List.copyOf(WAKING.entrySet())) {
            WAKING.remove(waking.getKey());
            ServerPlayer p = server.getPlayerList().getPlayer(waking.getKey());
            Came came = waking.getValue();
            if (p == null || !p.isAlive() || below(p.level())) continue;
            p.removeAttached(CAME);
            ServerPlayer there = p.teleport(new TeleportTransition(server.overworld(), outside(came.crack(), came.facing()).add(came.facing().getStepX() * 0.5, 0, came.facing().getStepZ() * 0.5), Vec3.ZERO,
                    came.facing().toYRot(), 0, TeleportTransition.DO_NOTHING));
            if (there != null) Shrinking.settle(there);
        }
    }

    /**
     * The first open y over whatever stands or flows here. The game's own height maps only count blocks that a tag
     * names, and a map that was saved before a block was in the tag stays wrong, so this looks at the blocks.
     */
    private static int ground(ServerLevel to, int x, int z) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, to.getHeight(Heightmap.Types.WORLD_SURFACE, x, z), z);
        while (p.getY() > to.getMinY() + 1) {
            BlockState s = to.getBlockState(p.move(Direction.DOWN));
            if (!s.getFluidState().isEmpty() || !s.getCollisionShape(to, p).isEmpty()) return p.getY() + 1;
        }
        return to.getMinY() + 1;
    }

    /**
     * Sets a root down at this place on the map below, with its door to the side {@code out}, and says where the
     * door is. The root comes down from the roof of the world, so it can be seen from far off.
     */
    static BlockPos root(ServerLevel to, int x, int z, Direction out) {
        Direction right = out.getClockWise(), back = out.getOpposite();
        // Whatever is highest under the foot carries it.
        int y = to.getMinY() + 1;
        for (int r = -1; r <= 2; r++) {
            for (int t = -2; t <= 3; t++) {
                BlockPos c = new BlockPos(x, 0, z).relative(right, r).relative(back, t);
                to.getChunk(c);
                y = Math.max(y, ground(to, c.getX(), c.getZ()));
            }
        }
        y = Math.min(y, to.getMaxY() - FOOT - 2);
        BlockPos door = new BlockPos(x, y, z);
        BlockState root = UnderContent.TAPROOT.defaultBlockState(), air = Blocks.AIR.defaultBlockState(), light = UnderContent.CRACK_LIGHT.defaultBlockState();
        int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
        for (int r = -1; r <= 2; r++) {
            for (int t = -2; t <= 3; t++) {
                BlockPos c = door.relative(right, r).relative(back, t);
                // Filled in underneath, down to the ground.
                for (int d = 1; d <= FILL; d++) {
                    BlockPos under = c.below(d);
                    BlockState is = to.getBlockState(under);
                    if (under.getY() <= to.getMinY() || is.getFluidState().isEmpty() && is.isSolidRender()) break;
                    to.setBlock(under, root, flags);
                }
                for (int h = 0; h < FOOT; h++) {
                    boolean hole = t == 0 && (r == 0 || r == 1) && h < 3;
                    to.setBlock(c.above(h), t < 0 ? air : hole ? light : root, flags);
                }
            }
        }
        // Steps down to the ground in front, so that nobody has to climb to the door.
        for (int k = 1; k <= STEPS; k++) {
            boolean reached = true;
            for (int r = 0; r <= 1; r++) {
                BlockPos c = door.relative(right, r).relative(out, 2 + k);
                reached &= to.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, c.getX(), c.getZ()) >= y - k;
            }
            if (reached) break;
            for (int r = 0; r <= 1; r++) {
                BlockPos c = door.relative(right, r).relative(out, 2 + k).below(k);
                for (int d = 1; d <= FILL; d++) {
                    BlockPos under = c.below(d);
                    BlockState is = to.getBlockState(under);
                    if (under.getY() <= to.getMinY() || is.getFluidState().isEmpty() && is.isSolidRender()) break;
                    to.setBlock(under, root, flags);
                }
                for (int h = 0; h < 3; h++) if (to.getBlockState(c.above(h)).getFluidState().isEmpty()) to.setBlock(c.above(h), air, flags);
            }
        }
        // The rest of it, up out of sight.
        BlockState up = root.setValue(RotatedPillarBlock.AXIS, Direction.Axis.Y);
        for (int h = y + FOOT; h <= to.getMaxY(); h++) {
            for (int r = 0; r <= 1; r++) {
                for (int t = 1; t <= 2; t++) to.setBlock(new BlockPos(x, h, z).relative(right, r).relative(back, t), up, flags);
            }
        }
        return door;
    }
}

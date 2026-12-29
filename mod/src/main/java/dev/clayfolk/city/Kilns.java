package dev.clayfolk.city;

import com.mojang.math.Transformation;
import dev.clayfolk.under.UnderContent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FurnaceBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * The kiln of a town that has built one: umber bricks round a fire, by the town's own fire, at the size of its
 * people. Nothing here is saved, as the core knows who has one.
 */
final class Kilns {
    /** How big a block of it is. */
    private static final float BRICK = 0.3f;

    private record Kiln(Vec3 at, List<Display> parts) {}

    private final Map<Integer, Kiln> kilns = new HashMap<>();

    /** Puts it up if the town has one, and takes it away if not. */
    void show(ServerLevel level, Site s, boolean has, long now) {
        Kiln k = kilns.get(s.city);
        if (k != null && (!has || k.parts.stream().anyMatch(Display::isRemoved) || !level.getBlockState(BlockPos.containing(k.at)).isAir())) {
            forget(s.city);
            k = null;
        }
        if (!has) return;
        if (k == null) {
            Vec3 at = Rack.place(level, s, Math.PI / 2, 3);
            if (at == null) return;
            kilns.put(s.city, k = new Kiln(at, new ArrayList<>()));
            BlockState bricks = UnderContent.UMBER_BRICKS.defaultBlockState();
            // The fire looks at the middle of the town.
            float turn = (float) Math.toDegrees(Math.atan2(s.center.getX() + 0.5 - at.x, s.center.getZ() + 0.5 - at.z));
            // Two rows of bricks with the fire between the lower ones, and a narrow neck on top.
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = 0; dy < 2; dy++) {
                    boolean fire = dx == 0 && dy == 0;
                    add(level, k, fire ? Blocks.FURNACE.defaultBlockState().setValue(FurnaceBlock.LIT, true) : bricks, new Vector3f(dx * BRICK, dy * BRICK, 0), BRICK, turn);
                }
            }
            add(level, k, bricks, new Vector3f(0, 2 * BRICK, 0), BRICK * 0.6f, turn);
        }
        if (now % 40 < 20) level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, true, k.at.x, k.at.y + 2.7 * BRICK, k.at.z, 0, 0, 1, 0, 0.03);
    }

    private static void add(ServerLevel level, Kiln k, BlockState state, Vector3f at, float size, float turn) {
        Display.BlockDisplay d = new Display.BlockDisplay(EntityTypes.BLOCK_DISPLAY, level) {
            @Override
            public boolean shouldBeSaved() {
                return false;
            }
        };
        d.setBlockState(state);
        // A block is drawn from its corner, and stands on its middle here.
        d.setTransformation(new Transformation(new Vector3f(at.x - size / 2, at.y, at.z - size / 2), null, new Vector3f(size), null));
        d.snapTo(k.at.x, k.at.y, k.at.z, turn, 0);
        if (level.addFreshEntity(d)) k.parts.add(d);
    }

    void forget(int city) {
        Kiln k = kilns.remove(city);
        if (k != null) k.parts.forEach(Display::discard);
    }

    void clear() {
        List.copyOf(kilns.keySet()).forEach(this::forget);
    }

    /** Where it stands, for tests. Null if there is none. */
    Vec3 at(int city) {
        return kilns.containsKey(city) ? kilns.get(city).at : null;
    }
}

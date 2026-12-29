package dev.clayfolk.city;

import com.mojang.math.Transformation;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BannerPattern;
import net.minecraft.world.level.block.entity.BannerPatternLayers;
import net.minecraft.world.level.block.entity.BannerPatterns;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Every city of an empire flies the same flag near its fire: the colour of its ruler, with a sign of its own. Nothing here is saved. */
final class Flags {
    private static final List<ResourceKey<BannerPattern>> SIGNS = List.of(BannerPatterns.STRAIGHT_CROSS, BannerPatterns.CIRCLE_MIDDLE, BannerPatterns.RHOMBUS_MIDDLE, BannerPatterns.STRIPE_CENTER,
            BannerPatterns.TRIANGLE_BOTTOM, BannerPatterns.CROSS, BannerPatterns.STRIPE_MIDDLE, BannerPatterns.TRIANGLES_TOP, BannerPatterns.STRIPE_DOWNRIGHT, BannerPatterns.BORDER, BannerPatterns.HALF_HORIZONTAL);
    private static final Set<DyeColor> PALE = EnumSet.of(DyeColor.WHITE, DyeColor.YELLOW, DyeColor.LIGHT_GRAY, DyeColor.PINK, DyeColor.LIGHT_BLUE, DyeColor.LIME, DyeColor.ORANGE);

    private record Pole(Vec3 at, int empire, Display up) {}

    private final Map<Integer, Pole> poles = new HashMap<>();

    /** Whose flag a city flies: the one it answers to, or its own once others answer to it. -1 for none. */
    static int empire(CoreView view, int city) {
        if (city < 0 || city >= view.all().size()) return -1;
        int top = view.all().get(city).liege();
        return top != city || !Empires.subjects(view, city).isEmpty() ? top : -1;
    }

    /** The flag of the empire that this city rules. */
    static ItemStack of(ServerLevel level, CoreView view, int ruler) {
        DyeColor dye = Faction.of(view.all().get(ruler).faction()).dye;
        ItemStack flag = new ItemStack(Items.BANNER.pick(dye));
        var signs = level.registryAccess().lookupOrThrow(Registries.BANNER_PATTERN);
        flag.set(DataComponents.BANNER_PATTERNS, new BannerPatternLayers.Builder()
                .add(signs.getOrThrow(SIGNS.get(ruler % SIGNS.size())), PALE.contains(dye) ? DyeColor.BLACK : DyeColor.WHITE).build());
        return flag;
    }

    void show(ServerLevel level, Site s, CoreView view) {
        int empire = empire(view, s.city);
        Pole p = poles.get(s.city);
        // It changed hands, its chunk was unloaded, or something was built there.
        if (p != null && (p.empire != empire || p.up.isRemoved() || !level.getBlockState(BlockPos.containing(p.at)).isAir())) {
            forget(s.city);
            p = null;
        }
        if (p != null || empire < 0) return;
        // In a big town everything near the fire is paved, so it stands where the streets leave room.
        Vec3 at = null;
        for (int from = 2; from < 24 && at == null; from += 7) at = Rack.place(level, s, Math.PI / 2, from);
        if (at == null) return;
        Display.ItemDisplay d = new Display.ItemDisplay(EntityTypes.ITEM_DISPLAY, level) {
            @Override
            public boolean shouldBeSaved() {
                return false;
            }
        };
        d.setItemStack(of(level, view, empire));
        // Towards the fire. The pole is behind it.
        float turn = (float) Math.atan2(at.x - s.center.getX() - 0.5, at.z - s.center.getZ() - 0.5);
        d.setTransformation(new Transformation(new Vector3f(0, HIGH / 2, 0), new Quaternionf().rotationY(turn), new Vector3f(HIGH), null));
        d.setPos(at);
        if (level.addFreshEntity(d)) poles.put(s.city, new Pole(at, empire, d));
    }

    /** In blocks. The people are a quarter as tall. */
    static final float HIGH = 1.6f;

    void forget(int city) {
        Pole p = poles.remove(city);
        if (p != null) p.up.discard();
    }

    void clear() {
        List.copyOf(poles.keySet()).forEach(this::forget);
    }

    /** The flag that is up. Null if there is none. */
    Display.ItemDisplay up(int city) {
        return poles.containsKey(city) ? (Display.ItemDisplay) poles.get(city).up : null;
    }
}

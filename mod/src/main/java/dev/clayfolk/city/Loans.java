package dev.clayfolk.city;

import com.google.gson.JsonObject;
import com.mojang.math.Transformation;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Full-size tools that players gave to a city. The very same item is kept here, while the core
 * knows how much it is used and by whom. Between jobs it stands in the ground by the fire.
 */
final class Loans {
    /** The order of Gear in clay-core. */
    enum Kind {
        SHOVEL(ItemTags.SHOVELS), AXE(ItemTags.AXES), PICKAXE(ItemTags.PICKAXES);

        private final TagKey<Item> tag;

        Kind(TagKey<Item> tag) {
            this.tag = tag;
        }

        static Kind of(ItemStack stack) {
            for (Kind k : values()) if (stack.is(k.tag)) return k;
            return null;
        }

        String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** One tool. {@code since} is when they got it. */
    record Loan(int city, Kind kind, ItemStack stack, UUID giver, long since) {
        static final Codec<Loan> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.fieldOf("city").forGetter(Loan::city),
                Codec.intRange(0, Kind.values().length - 1).xmap(n -> Kind.values()[n], Kind::ordinal).fieldOf("kind").forGetter(Loan::kind),
                ItemStack.CODEC.fieldOf("stack").forGetter(Loan::stack),
                UUIDUtil.CODEC.fieldOf("giver").forGetter(Loan::giver),
                Codec.LONG.fieldOf("since").forGetter(Loan::since)).apply(i, Loan::new));
    }

    /** Uses of something that never breaks, and ticks after which the core must have heard of it. */
    private static final int FOREVER = 1_000_000, HEARD = 400;
    /** How far they go for wood and stone, and how often they look for a better place. */
    private static final int FAR = 32, LOOK = 2400;

    private record Goal(Vec3 at, long until) {}

    private final Cities cities;
    private final Map<Loan, Display> planted = new HashMap<>();
    private final Map<Loan, Goal> goals = new HashMap<>();
    /** Where the last of a crew was when a player got them. */
    private final Map<Loan, Vec3> struck = new HashMap<>();

    Loans(Cities cities) {
        this.cities = cities;
    }

    private List<Loan> all() {
        return cities.loans();
    }

    private Loan find(int city, Kind kind) {
        for (Loan l : all()) if (l.city == city && l.kind == kind) return l;
        return null;
    }

    List<Loan> of(int city) {
        return all().stream().filter(l -> l.city == city).toList();
    }

    void clear() {
        planted.values().forEach(Display::discard);
        planted.clear();
        goals.clear();
        struck.clear();
    }

    /** Dropped by the fire, treasures may have been dropped by mistake. Those have to be held out to it. */
    static boolean dear(ItemStack stack) {
        return Kind.of(stack) != null && (stack.isEnchanted() || stack.has(DataComponents.CUSTOM_NAME));
    }

    /** Takes one tool, and returns how many it took. */
    int accept(Site s, ServerPlayer giver, ItemStack stack) {
        Kind kind = Kind.of(stack);
        if (kind == null || giver == null || cities.view().cities().get(s.city) == null) return 0;
        if (find(s.city, kind) != null) {
            giver.sendOverlayMessage(Component.translatable("message.clayfolk.gear.full", s.name()));
            return 0;
        }
        ItemStack one = stack.copyWithCount(1);
        int left = one.isDamageableItem() ? one.getMaxDamage() - one.getDamageValue() : FOREVER;
        if (left <= 0) return 0;
        all().add(new Loan(s.city, kind, one, giver.getUUID(), cities.level().getGameTime()));
        cities.changed("lend", s.city, "gear", kind.id(), "left", left);
        giver.sendOverlayMessage(Component.translatable("message.clayfolk.gear.lent", s.name(), one.getHoverName()));
        return 1;
    }

    /** They want one back. False if nothing here is theirs. */
    boolean ask(ServerPlayer p, Site s) {
        CoreView.City c = cities.view().cities().get(s.city);
        List<Loan> mine = of(s.city).stream().filter(l -> l.giver.equals(p.getUUID())).toList();
        if (c == null || mine.isEmpty()) return false;
        for (Loan l : mine) {
            CoreView.Lent now = c.tools().gear().get(l.kind.ordinal());
            if (now != null && now.crew() > 0) continue;
            cities.changed("take_back", s.city, "gear", l.kind.id(), "player", p.getStringUUID());
            return true;
        }
        p.sendOverlayMessage(Component.translatable("message.clayfolk.gear.busy", mine.getFirst().stack.getHoverName()));
        return true;
    }

    /** A player got one of the crew here. The core knows whether it was the last. */
    void struck(int city, int tool, Vec3 at) {
        Loan l = find(city, Kind.values()[Scene.Crew.of(tool).kind()]);
        if (l != null) struck.put(l, at);
    }

    /** True if this was news about one of them. */
    boolean tell(String kind, JsonObject n) {
        if (!kind.startsWith("gear_")) return false;
        int city = n.get("city").getAsInt();
        Loan l = find(city, Kind.valueOf(n.get("gear").getAsString().toUpperCase(java.util.Locale.ROOT)));
        if (l == null) return true;
        Vec3 at = struck.get(l);
        ServerPlayer giver = cities.level().getPlayerByUUID(l.giver) instanceof ServerPlayer p ? p : null;
        remove(l);
        if (kind.equals("gear_worn")) {
            Site s = cities.site(city);
            if (s != null) cities.level().playSound(null, s.center, SoundEvents.ITEM_BREAK.value(), SoundSource.NEUTRAL, 0.7f, 1);
            // Only now, as a tool that is asked for again was no present.
            if (giver == null) return true;
            cities.deed(giver, city, "gift", Math.clamp(l.stack.getMaxDamage() / 150, 1, 10));
            giver.sendOverlayMessage(Component.translatable("message.clayfolk.gear.worn", Faction.of(cities.view().all().get(city).faction()).cityName(city), l.stack.getHoverName()));
            return true;
        }
        wear(l, n.get("left").getAsLong());
        ItemStack stack = l.stack.copy();
        if (kind.equals("gear_back") && giver != null) {
            giver.sendOverlayMessage(Component.translatable("message.clayfolk.gear.back", stack.getHoverName()));
            if (!giver.getInventory().add(stack)) drop(stack, giver.position());
        } else {
            drop(stack, at != null ? at : fire(city));
        }
        return true;
    }

    private Vec3 fire(int city) {
        Site s = cities.site(city);
        if (s != null) return Vec3.atCenterOf(s.center).add(0, 0.6, 0);
        BlockPos b = cities.whereabouts(city);
        return new Vec3(b.getX() + 0.5, Ground.top(cities.level(), b.getX(), b.getZ()) + 0.5, b.getZ() + 0.5);
    }

    private void drop(ItemStack stack, Vec3 at) {
        ItemEntity e = new ItemEntity(cities.level(), at.x, at.y + 0.2, at.z, stack);
        e.setUnlimitedLifetime(); // somebody's good shovel
        cities.level().addFreshEntity(e);
    }

    /** Keeps the item in step with its work, so that it is as worn if the city is gone tomorrow. */
    void wear(Loan l, long left) {
        ItemStack it = l.stack;
        if (!it.isDamageableItem()) return;
        int damage = (int) Math.clamp(it.getMaxDamage() - left, 0, it.getMaxDamage() - 1);
        if (damage == it.getDamageValue()) return;
        it.setDamageValue(damage);
        cities.dirty();
    }

    private void remove(Loan l) {
        all().remove(l);
        cities.dirty();
        goals.remove(l);
        struck.remove(l);
        Display d = planted.remove(l);
        if (d != null) d.discard();
    }

    /** Once a second. */
    void think() {
        ServerLevel level = cities.level();
        long now = level.getGameTime();
        for (Loan l : List.copyOf(all())) {
            CoreView.Brief b = l.city < cities.view().all().size() ? cities.view().all().get(l.city) : null;
            CoreView.City c = cities.view().cities().get(l.city);
            Site s = cities.site(l.city);
            CoreView.Lent lent = c == null ? null : c.tools().gear().get(l.kind.ordinal());
            boolean over = b != null && !b.alive() || c != null && c.alive() && lent == null && now - l.since > HEARD;
            if (lent != null) wear(l, lent.left());
            BlockPos home = cities.whereabouts(l.city);
            if (over) {
                // The city is gone, or lost track of it. It waits where the fire was until somebody comes by.
                if (home != null && level.players().stream().anyMatch(p -> Math.hypot(p.getX() - home.getX(), p.getZ() - home.getZ()) < 48) && Ground.loaded(level, home.getX(), home.getZ())
                        && Ground.top(level, home.getX(), home.getZ()) != Ground.NONE) {
                    Vec3 at = fire(l.city);
                    remove(l);
                    drop(l.stack.copy(), at);
                }
                continue;
            }
            Display d = planted.get(l);
            boolean here = s != null && !s.ruin && lent != null && lent.crew() == 0 && cities.loaded(s.center, 8);
            if (d != null && (d.isRemoved() || !here)) {
                d.discard();
                planted.remove(l);
                d = null;
            }
            if (d == null && here) plant(level, s, l);
        }
    }

    /** Blade down in the ground. */
    private void plant(ServerLevel level, Site s, Loan l) {
        Vec3 at = Rack.place(level, s, 1.6 + l.kind.ordinal() * 0.6, 3);
        if (at == null) return;
        Display.ItemDisplay d = new Display.ItemDisplay(EntityTypes.ITEM_DISPLAY, level) {
            @Override
            public boolean shouldBeSaved() {
                return false;
            }
        };
        d.setItemStack(l.stack.copy());
        // The blade is at the top right of the picture, which is drawn from behind. It leans a little.
        Quaternionf turn = new Quaternionf().rotationY(s.city + l.kind.ordinal()).rotateZ((float) Math.toRadians(128));
        d.setTransformation(new Transformation(new Vector3f(0, 0.42f, 0), turn, new Vector3f(0.85f), null));
        d.setPos(at);
        if (level.addFreshEntity(d)) planted.put(l, d);
    }

    /** What everyone near needs to know to draw them at work. */
    List<Scene.Big> shown(Site s) {
        List<Scene.Big> out = new ArrayList<>();
        for (Loan l : all()) {
            if (l.city == s.city) out.add(new Scene.Big(l.kind.ordinal(), BuiltInRegistries.ITEM.getId(l.stack.getItem()), l.kind == Kind.SHOVEL ? null : goal(s, l)));
        }
        return out;
    }

    /** The nearest tree or bare rock, or null if there is none about. */
    private Vec3 goal(Site s, Loan l) {
        long now = cities.level().getGameTime();
        Goal g = goals.get(l);
        if (g == null || g.until < now) {
            Vec3 at = null;
            if (cities.loaded(s.center, FAR)) {
                if (l.kind == Kind.AXE) {
                    List<Trees.Tree> near = Trees.near(cities.level(), s.center, FAR);
                    if (!near.isEmpty()) at = beside(s, near.getFirst().pos());
                } else {
                    at = rock(s);
                }
            }
            goals.put(l, g = new Goal(at, now + LOOK));
        }
        return g.at;
    }

    /** A step short of it. */
    private static Vec3 beside(Site s, BlockPos p) {
        Vec3 to = Vec3.atBottomCenterOf(p), way = Vec3.atBottomCenterOf(s.center).subtract(to).multiply(1, 0, 1).normalize();
        return to.add(way.scale(1.3));
    }

    private Vec3 rock(Site s) {
        ServerLevel level = cities.level();
        BlockPos best = null;
        for (int dx = -FAR; dx <= FAR; dx++) {
            for (int dz = -FAR; dz <= FAR; dz++) {
                int x = s.center.getX() + dx, z = s.center.getZ() + dz, d = dx * dx + dz * dz;
                if (d < 36 || d > FAR * FAR || best != null && d >= best.distToLowCornerSqr(s.center.getX(), best.getY(), s.center.getZ())) continue;
                int y = Ground.top(level, x, z);
                if (y != Ground.NONE && Math.abs(y - s.center.getY()) < 7 && level.getBlockState(new BlockPos(x, y - 1, z)).is(BlockTags.BASE_STONE_OVERWORLD)) best = new BlockPos(x, y, z);
            }
        }
        return best == null ? null : beside(s, best);
    }

    /** Who has what, for tests. */
    String describe(ServerPlayer p) {
        BlockPos camp = cities.nearestCamp(p.getX(), p.getZ(), 1000);
        return "at " + p.position() + ", camp " + (camp == null ? -1 : cities.cityAt(camp)) + ", " + all() + ", " + cities.view().cities().values().stream().map(c -> c.id() + " has " + c.tools().gear()).toList();
    }

    /** For tests. */
    Vec3 plantedAt(int city, Kind kind) {
        Display d = planted.get(find(city, kind));
        return d == null ? null : d.position();
    }
}

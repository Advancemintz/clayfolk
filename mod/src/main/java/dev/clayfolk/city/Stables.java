package dev.clayfolk.city;

import com.google.gson.JsonArray;
import dev.clayfolk.folk.SoldierMob;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.Difficulty;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Shows the animals a city rides, and how it breaks in a new one. The core
 * decides what they have and whether a taming works. Every animal here is made
 * for the purpose: wild ones and players' pets are left alone, unless a player
 * leads one to the fire.
 */
final class Stables {
    private static final int NEAR = 48;
    /** They stay about this near the spot where they are kept. */
    private static final double PEN = 2.5;
    /** One gets on for the first time after this share of the taming, then again this often, and stays on this long. */
    private static final double TRUST = 0.4;
    private static final int RIDE_EVERY = 300, RIDE = 60, STUCK = 160;

    private static final class Stable {
        final Map<Integer, Mob> out = new HashMap<>();
        /** Killed or let out here, but still in the core's last report. */
        final Set<Integer> gone = new HashSet<>();
        Vec3 pen;
        /** Being broken in, and by whom. */
        Mob wild;
        SoldierMob tamer;
        long nextRide, off;
        /** The core's clock when an animal was last brought, and how many since its last report. */
        long broughtAt;
        int brought;
    }

    private final Cities cities;
    private final Director director;
    private final Map<Integer, Stable> all = new HashMap<>();
    /** Cities whose surroundings the core knows about. */
    private final Set<Integer> told = new HashSet<>();

    Stables(Cities cities, Director director) {
        this.cities = cities;
        this.director = director;
    }

    void clear() {
        all.values().forEach(Stables::hide);
        all.clear();
        told.clear();
    }

    // ---- Showing them, once a second ----

    void show(ServerLevel level, Site s, CoreView.City c) {
        if (told.add(s.city)) cities.beasts("fauna", s.city, "kinds", fauna(level, s.center));
        if (c.march() != null || !watched(level, s)) return;
        Stable st = all.computeIfAbsent(s.city, k -> new Stable());
        if (st.pen == null || level.getRandom().nextInt(60) == 0 && !level.getBlockState(BlockPos.containing(st.pen)).isAir()) st.pen = spot(level, s, 5, 9);
        if (st.pen == null) return;
        List<CoreView.Beast> beasts = c.stable().beasts();
        st.gone.removeIf(id -> beasts.stream().noneMatch(b -> b.id() == id));
        st.out.entrySet().removeIf(e -> {
            // Unloaded, or gone the way monsters go in a peaceful world.
            if (e.getValue().isRemoved()) return true;
            if (beasts.stream().anyMatch(b -> b.id() == e.getKey())) return false;
            e.getValue().discard();
            return true;
        });
        for (CoreView.Beast b : beasts) {
            if (st.out.containsKey(b.id()) || st.gone.contains(b.id()) || !fits(level, b.kind())) continue;
            Mob m = c.stable().taming() == null ? settle(st, b.kind()) : null;
            if (m == null) m = b.kind().spawn(level, near(level, st.pen), level.getRandom().nextFloat() * 360);
            if (m != null) st.out.put(b.id(), m);
        }
        for (Mob m : st.out.values()) if (!m.isVehicle()) wander(level, st, m);
        tame(level, s, st, c.stable().taming());
    }

    /** Puts away what nobody is there to see, or whose city is gone. */
    void tidy() {
        ServerLevel level = cities.level();
        all.entrySet().removeIf(e -> {
            Site s = cities.site(e.getKey());
            CoreView.City c = cities.view().cities().get(e.getKey());
            if (s != null && c != null && c.alive() && c.march() == null && watched(level, s)) return false;
            Stable st = e.getValue();
            endTaming(st);
            // Whoever is out on patrol comes home first.
            st.out.values().removeIf(m -> {
                if (!m.isRemoved() && s != null && m.isVehicle()) return false;
                m.discard();
                return true;
            });
            return st.out.isEmpty();
        });
    }

    private static boolean watched(ServerLevel level, Site s) {
        return level.players().stream().anyMatch(p -> s.distanceTo(p.getX(), p.getZ()) < NEAR);
    }

    /** Monsters cannot stay in a peaceful world, so those are out of sight there. */
    private static boolean fits(ServerLevel level, Critter kind) {
        return !kind.monster() || level.getDifficulty() != Difficulty.PEACEFUL;
    }

    private static void wander(ServerLevel level, Stable st, Mob m) {
        double d = m.position().distanceTo(st.pen);
        if (d > 24) {
            // Carried off by water, or stuck somewhere.
            Vec3 at = near(level, st.pen);
            m.snapTo(at.x, at.y, at.z);
        } else if (d > PEN + 1 || level.getRandom().nextInt(9) == 0) {
            Vec3 to = near(level, st.pen);
            m.getNavigation().moveTo(to.x, to.y, to.z, 1);
        }
    }

    private static Vec3 near(ServerLevel level, Vec3 pen) {
        for (int i = 0; i < 6; i++) {
            double x = pen.x + (level.getRandom().nextDouble() - 0.5) * 2 * PEN, z = pen.z + (level.getRandom().nextDouble() - 0.5) * 2 * PEN;
            int y = Ground.top(level, (int) Math.floor(x), (int) Math.floor(z));
            if (y != Ground.NONE && Math.abs(y - pen.y) <= 1.5 && Ground.clear(level, (int) Math.floor(x), y, (int) Math.floor(z), 1)) return new Vec3(x, y, z);
        }
        return pen;
    }

    /** Open ground this far from the fire, away from doors. */
    private static Vec3 spot(ServerLevel level, Site s, int least, int most) {
        for (int r = least; r <= most; r++) {
            for (int i = 0; i < 12; i++) {
                double a = i * Math.PI / 6 + s.city * 2.1 + r;
                int x = (int) Math.floor(s.center.getX() + 0.5 + Math.cos(a) * r), z = (int) Math.floor(s.center.getZ() + 0.5 + Math.sin(a) * r), y = Ground.top(level, x, z);
                if (y == Ground.NONE || Math.abs(y - s.center.getY()) > 3 || !Ground.clear(level, x, y, z, 2)) continue;
                if (s.buildings.stream().anyMatch(b -> Math.hypot(b.doorX() - x - 0.5, b.doorZ() - z - 0.5) < 2.5)) continue;
                return new Vec3(x + 0.5, y, z + 0.5);
            }
        }
        return null;
    }

    // ---- Breaking one in ----

    private void tame(ServerLevel level, Site s, Stable st, CoreView.Taming t) {
        if (st.wild != null && (st.wild.isRemoved() || !st.wild.isAlive() || t != null && Critter.of(st.wild) != t.kind())) st.wild = null;
        if (t == null || !fits(level, t.kind())) {
            bolt(level, st);
            return;
        }
        long now = level.getGameTime();
        if (st.wild == null) {
            Vec3 at = spot(level, s, 9, 13);
            if (at == null || (st.wild = t.kind().spawn(level, at, level.getRandom().nextFloat() * 360)) == null) return;
            st.nextRide = now + 100;
        }
        if (st.tamer == null || st.tamer.isRemoved() || !st.tamer.isAlive()) {
            // Whoever falls is replaced, but not at once.
            if (st.tamer != null && now < st.nextRide) return;
            st.tamer = director.fighter(Vec3.atBottomCenterOf(s.center).add(1, 0, 0), s.faction, SoldierMob.Role.WARRIOR, 4, s.city, (int) Math.clamp(t.until() - cities.view().now(), 0, 20_000) + 1200);
            if (st.tamer == null) return;
            st.tamer.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(t.kind().bait));
            st.nextRide = now + 200;
        }
        Mob w = st.wild;
        SoldierMob who = st.tamer;
        if (who.getVehicle() == w) {
            if (now < st.off) {
                buck(level, w);
                return;
            }
            who.stopRiding();
            who.setDeltaMovement(level.getRandom().nextDouble() * 0.5 - 0.25, 0.45, level.getRandom().nextDouble() * 0.5 - 0.25);
            who.needsSync = true;
            level.playSound(null, w.blockPosition(), SoundEvents.DECORATED_POT_INSERT_FAIL, SoundSource.NEUTRAL, 0.7f, 1.5f);
            st.nextRide = now + RIDE_EVERY;
            return;
        }
        double trust = (cities.view().now() - t.since()) / (double) Math.max(1, t.until() - t.since());
        w.getLookControl().setLookAt(who);
        double d = w.distanceTo(who);
        if (trust > TRUST && now >= st.nextRide) {
            // If something small is in the way, the animal comes too, and a longer jump will do.
            boolean stuck = now > st.nextRide + STUCK;
            if (d < (stuck ? 3.5 : 1.8)) {
                who.setBubble(ItemStack.EMPTY);
                if (who.startRiding(w)) st.off = now + RIDE;
            } else {
                who.post = w.position();
                if (stuck) w.getNavigation().moveTo(who, 0.9);
            }
            return;
        }
        // Offers the bait from a little way off, and it comes nearer as it learns to trust them.
        who.setBubble(new ItemStack(t.kind().bait));
        double keep = 3.5 - 2 * Math.clamp(trust / TRUST, 0, 1);
        if (d > keep + 1.5) {
            Vec3 away = who.position().subtract(w.position()).multiply(1, 0, 1).normalize().scale(keep);
            who.post = w.position().add(away);
        } else if (level.getRandom().nextInt(6) == 0) {
            Vec3 to = w.position().add(level.getRandom().nextDouble() * 4 - 2, 0, level.getRandom().nextDouble() * 4 - 2);
            if (s.fromCenter(to.x, to.z) < 16) w.getNavigation().moveTo(to.x, to.y, to.z, 0.9);
        }
        if (level.getRandom().nextInt(8) == 0) level.sendParticles(trust > TRUST ? ParticleTypes.HEART : ParticleTypes.SMOKE, w.getX(), w.getY(1) + 0.2, w.getZ(), 2, 0.2, 0.1, 0.2, 0);
    }

    private static void buck(ServerLevel level, Mob w) {
        w.getNavigation().stop();
        w.setYRot(w.getYRot() + 60 + level.getRandom().nextInt(120));
        if (w.onGround()) w.setDeltaMovement(level.getRandom().nextDouble() * 0.4 - 0.2, 0.38, level.getRandom().nextDouble() * 0.4 - 0.2);
        level.sendParticles(ParticleTypes.ANGRY_VILLAGER, w.getX(), w.getY(1) + 0.4, w.getZ(), 1, 0.2, 0.1, 0.2, 0);
    }

    /** It is over and it was not theirs in the end: off into the bushes. */
    private static void bolt(ServerLevel level, Stable st) {
        if (st.wild != null) level.sendParticles(ParticleTypes.POOF, st.wild.getX(), st.wild.getY() + 0.3, st.wild.getZ(), 10, 0.3, 0.2, 0.3, 0.03);
        endTaming(st);
    }

    /** The one they broke in joins the others. */
    private static Mob settle(Stable st, Critter kind) {
        Mob m = st.wild;
        if (m == null || m.isRemoved() || !m.isAlive() || Critter.of(m) != kind) return null;
        st.wild = null;
        endTaming(st);
        return m;
    }

    private static void endTaming(Stable st) {
        if (st.tamer != null) {
            st.tamer.stopRiding();
            if (!st.tamer.isRemoved()) st.tamer.discard();
        }
        if (st.wild != null) st.wild.discard();
        st.tamer = null;
        st.wild = null;
    }

    private static void hide(Stable st) {
        endTaming(st);
        for (Mob m : st.out.values()) if (!m.isVehicle()) m.discard();
    }

    // ---- Riding ----

    /** Someone gets on one from their stable. False if there is none to be had. */
    boolean mount(Site s, SoldierMob rider) {
        Stable st = all.get(s.city);
        if (st == null) return false;
        for (Mob m : st.out.values()) {
            if (m.isRemoved() || !m.isAlive() || m.isVehicle()) continue;
            m.snapTo(rider.position(), rider.getYRot(), 0);
            return rider.startRiding(m);
        }
        return false;
    }

    /** Someone gets on an animal from elsewhere, which goes away with them. */
    static void ride(ServerLevel level, SoldierMob rider, Critter kind) {
        if (!fits(level, kind)) return;
        Mob m = kind.spawn(level, rider.position(), rider.getYRot());
        if (m != null) rider.startRiding(m);
    }

    // ---- What players do ----

    /** The city this animal belongs to, or that is breaking it in, or null. */
    Site keeper(LivingEntity e) {
        if (!Critter.kept(e)) return null;
        for (var st : all.entrySet()) if (st.getValue().wild == e || st.getValue().out.containsValue(e)) return cities.site(st.getKey());
        return null;
    }

    /** One died, whoever did it. False if it was none of theirs. */
    boolean fell(LivingEntity e, ServerPlayer by) {
        if (!Critter.kept(e)) return false;
        for (var entry : all.entrySet()) {
            Stable st = entry.getValue();
            boolean wild = st.wild == e;
            if (wild) cities.beasts("shoo", entry.getKey());
            else if (!lose(entry.getKey(), st, e)) continue;
            if (by != null) cities.deed(by, entry.getKey(), wild ? "break" : "steal", 1);
            break;
        }
        return true;
    }

    private boolean lose(int city, Stable st, LivingEntity e) {
        Integer id = null;
        for (var b : st.out.entrySet()) if (b.getValue() == e) id = b.getKey();
        if (id == null) return false;
        st.out.remove(id);
        st.gone.add(id);
        cities.beasts("unleash", city, "beast", id);
        return true;
    }

    /** Nobody but the clay people can feed, lead or ride these. Shears cut one loose for good. */
    boolean handle(ServerPlayer p, LivingEntity e, ItemStack with) {
        if (!Critter.kept(e)) return false;
        Site s = keeper(e);
        if (s == null) return true;
        if (!with.is(Items.SHEARS)) {
            p.sendOverlayMessage(Component.translatable("message.clayfolk.stable.theirs", s.name()));
            return true;
        }
        if (!lose(s.city, all.get(s.city), e)) return true;
        ServerLevel level = cities.level();
        Mob free = Critter.of(e).type.create(level, EntitySpawnReason.CONVERSION);
        if (free != null) {
            free.snapTo(e.position(), e.getYRot(), 0);
            free.setPersistenceRequired();
        }
        e.ejectPassengers();
        e.discard();
        if (free != null) level.addFreshEntity(free);
        with.hurtAndBreak(1, p, EquipmentSlot.MAINHAND);
        level.playSound(null, e.blockPosition(), SoundEvents.SHEARS_SNIP, SoundSource.PLAYERS, 1, 1);
        cities.deed(p, s.city, "steal", 1);
        p.sendOverlayMessage(Component.translatable("message.clayfolk.stable.loose", s.name()));
        return true;
    }

    /** A player at the fire with an animal on a lead gives it to them. False if there is none. */
    boolean give(ServerPlayer p, Site s) {
        ServerLevel level = cities.level();
        List<Mob> led = level.getEntitiesOfClass(Mob.class, new AABB(s.center).inflate(12), m -> m.getLeashHolder() == p && Critter.of(m) != null && !Critter.kept(m) && !m.isBaby() && !m.hasCustomName()
                && (!(m instanceof TamableAnimal a) || a.getOwnerReference() == null || a.getOwnerReference().getUUID().equals(p.getUUID())));
        CoreView.City c = cities.view().cities().get(s.city);
        if (led.isEmpty() || c == null) return false;
        Mob m = led.getFirst();
        Stable st = all.computeIfAbsent(s.city, k -> new Stable());
        if (st.broughtAt != cities.view().now()) st.brought = 0;
        st.broughtAt = cities.view().now();
        if (c.march() != null || c.stable().beasts().size() + st.brought >= c.stable().stalls()) {
            p.sendOverlayMessage(Component.translatable("message.clayfolk.stable.full", s.name()));
            return true;
        }
        st.brought++;
        m.dropLeash();
        m.ejectPassengers();
        cities.beasts("beast", s.city, "kind", Critter.of(m).id());
        m.discard();
        cities.deed(p, s.city, "gift", 4);
        director.pleased(p, s.city);
        cities.cheer(s);
        return true;
    }

    // ---- Words, and what lives where ----

    /** What the city screen says about them, or null. */
    static Component line(CoreView.Stable st) {
        if (st.taming() != null) return Component.translatable("screen.clayfolk.taming", st.taming().kind().title());
        if (st.beasts().isEmpty()) return null;
        Map<Critter, Integer> n = new EnumMap<>(Critter.class);
        for (CoreView.Beast b : st.beasts()) n.merge(b.kind(), 1, Integer::sum);
        // There is room for about this many names.
        if (n.size() > 3) return Component.translatable("screen.clayfolk.stable.many", st.beasts().size());
        MutableComponent list = Component.empty();
        n.forEach((k, v) -> {
            if (!list.getSiblings().isEmpty()) list.append(", ");
            list.append(v == 1 ? k.title() : Component.translatable("screen.clayfolk.stable.one", v, k.title()));
        });
        return Component.translatable("screen.clayfolk.stable", list);
    }

    /** Where nests grow on trees. */
    private static final Set<ResourceKey<Biome>> FLOWERS = Set.of(Biomes.PLAINS, Biomes.SUNFLOWER_PLAINS, Biomes.MEADOW, Biomes.CHERRY_GROVE, Biomes.FOREST, Biomes.FLOWER_FOREST,
            Biomes.BIRCH_FOREST, Biomes.OLD_GROWTH_BIRCH_FOREST, Biomes.MANGROVE_SWAMP);

    /**
     * What spawns within a short walk. Some never spawn by themselves, so for those it is enough that they could be there: cats where a village could
     * be, bees where nests grow, silverfish in mountains, and axolotls over lush caves.
     */
    static JsonArray fauna(ServerLevel level, BlockPos fire) {
        Set<Critter> found = EnumSet.noneOf(Critter.class);
        for (int i = 0; i < 9; i++) {
            double a = i * Math.PI / 4;
            BlockPos at = i == 8 ? fire : fire.offset((int) (Math.cos(a) * 40), 0, (int) (Math.sin(a) * 40));
            var spawns = level.environmentAttributes().getValue(EnvironmentAttributes.NATURAL_MOB_SPAWNS, at);
            for (MobCategory c : List.of(MobCategory.CREATURE, MobCategory.MONSTER)) {
                for (var w : spawns.getMobsToSpawn(c).unwrap()) {
                    for (Critter k : Critter.values()) if (w.value().type() == k.type) found.add(k);
                    if (w.value().type() == EntityTypes.OCELOT) found.add(Critter.CAT);
                }
            }
            var biome = level.getBiome(at);
            if (biome.unwrapKey().filter(FLOWERS::contains).isPresent()) found.add(Critter.BEE);
            if (biome.is(BiomeTags.IS_MOUNTAIN) || biome.is(BiomeTags.IS_HILL)) found.add(Critter.SILVERFISH);
            for (int y = 40; y > level.getMinY(); y -= 16) if (level.getBiome(at.atY(y)).is(Biomes.LUSH_CAVES)) found.add(Critter.AXOLOTL);
            for (var tag : List.of(BiomeTags.HAS_VILLAGE_PLAINS, BiomeTags.HAS_VILLAGE_DESERT, BiomeTags.HAS_VILLAGE_SAVANNA, BiomeTags.HAS_VILLAGE_SNOWY, BiomeTags.HAS_VILLAGE_TAIGA)) {
                if (biome.is(tag)) found.add(Critter.CAT);
            }
        }
        JsonArray out = new JsonArray();
        for (Critter k : found) if (fits(level, k)) out.add(k.id());
        return out;
    }

    // ---- For tests ----

    Map<Integer, Mob> out(int city) {
        Stable st = all.get(city);
        return st == null ? Map.of() : st.out;
    }

    Mob wild(int city) {
        Stable st = all.get(city);
        return st == null ? null : st.wild;
    }

    SoldierMob tamer(int city) {
        Stable st = all.get(city);
        return st == null ? null : st.tamer;
    }
}

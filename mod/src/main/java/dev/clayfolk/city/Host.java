package dev.clayfolk.city;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.clayfolk.folk.Found;
import dev.clayfolk.folk.GolemMob;
import dev.clayfolk.folk.SoldierMob;
import dev.clayfolk.folk.SoldierMob.Role;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * An army that stands outside a city with flags and drums, and waits for an
 * answer. The core decides what comes of it: they leave again, or the same
 * people go on to fight in a {@link Siege}.
 */
final class Host {
    /** Soldiers on show, how many stand side by side, and those of the city who come out to look at them. */
    private static final int MOST = 13, ROW = 4, GUARDS = 4;
    /** Where the first row stands outside the gate, how much further when they are wary, and how far they go before they are gone. */
    private static final double STAND = 7, BACK = 3.5, GONE = 26;
    private static final int LEAVE = 400, BACKED = 100;
    /** Without a wall to stand before, they keep this far from the fire. */
    private static final double OPEN = 13;

    final int from;
    private final Cities cities;
    private final Site site;
    private final Vec3 gate, out;
    private final List<SoldierMob> army = new ArrayList<>(), guards = new ArrayList<>();
    private GolemMob big;
    private Rig engine;
    private boolean wary, cheered;
    private Ranks ranks;
    private long leaving, backed;

    private Host(Cities cities, Site s, int from, Vec3 gate, Vec3 out) {
        this.cities = cities;
        this.site = s;
        this.from = from;
        this.gate = gate;
        this.out = out;
    }

    /** Null if there is nowhere for them to stand. */
    static Host raise(Cities cities, Director director, Site s, CoreView.Demand d, int faction, Vec3 came, JsonObject news) {
        ServerLevel level = cities.level();
        Vec3 hearth = Vec3.atBottomCenterOf(s.center), to = Siege.toward(level, s, came), gate = null;
        for (Ring ring : s.walls().reversed()) {
            List<Integer> at = Siege.gate(level, s, ring, to);
            if (at == null) continue;
            gate = Siege.middle(ring, at);
            to = ring.out(at, s.center);
            break;
        }
        for (int i = 0; gate == null && i < 16; i++) {
            Vec3 way = to.yRot((float) ((i + 1) / 2 * (i % 2 == 0 ? 1 : -1) * Math.PI / 8)), at = hearth.add(way.scale(OPEN));
            if (!Siege.open(level, at, way, 0) || !Siege.open(level, at, way, STAND) || !Siege.open(level, at, way, STAND + 3)) continue;
            gate = at;
            to = way;
        }
        if (gate == null) return null;
        Host h = new Host(cities, s, d.from(), gate, to);
        if (d.back()) h.ranks = new Ranks();
        int ticks = (int) Math.clamp(d.until() - cities.view().now(), 0, 24_000) + 1800;
        int[] mix = Troops.mix(news, "arms");
        // They stand at the back.
        int fusers = news.has("fusers") ? Math.min(2, news.get("fusers").getAsInt()) : 0;
        for (int i = 0, n = (int) Math.clamp(2 + d.party() / 4, 3, MOST); i < n; i++) {
            SoldierMob m = director.fighter(h.post(i).add(to.scale(8)), faction, i > n - 1 - fusers ? Role.FUSER : Troops.role(mix, i), 8, Siege.RAIDERS, ticks);
            if (m == null) continue;
            m.holds = true;
            m.post = h.post(i);
            // The one in front does the talking, and two carry flags.
            if (i == 0) m.setBubble(new ItemStack(switch (d.goal()) {
                case "rule" -> Items.GOLDEN_HELMET;
                case "destroy" -> Items.TNT;
                default -> Items.CLAY;
            }));
            if (i == 1 || i == ROW) m.setItemSlot(EquipmentSlot.HEAD, h.flag(faction));
            h.army.add(m);
        }
        if (h.army.isEmpty()) return null;
        h.big = director.giant(h.spot(STAND + 5, 0), faction, news.has("golems") ? news.getAsJsonArray("golems") : new JsonArray(), true, Siege.RAIDERS, ticks);
        String engine = CoreView.text(news.get("engine"));
        if (engine != null) h.engine = engine.equals("ladder") ? Rig.ladder(level, h.spot(STAND + 0.5, -3), new Vec3(-to.z, 0, to.x), 1.8) : Rig.catapult(level, h.spot(STAND + 1, 3.2), to.reverse());
        for (int i = 0; i < GUARDS; i++) {
            SoldierMob m = director.fighter(h.spot(-3.5 - i / 3, Siege.row(i)), s.faction, Troops.role(Troops.mix(news, "garrison"), i), 8, s.city, ticks);
            if (m == null) continue;
            m.holds = true;
            m.post = h.spot(-2.5 - i / 3 * 0.8, Siege.row(i));
            h.guards.add(m);
        }
        return h;
    }

    /** That of their empire, if they are part of one. */
    private ItemStack flag(int faction) {
        int empire = Flags.empire(cities.view(), from);
        return empire >= 0 ? Flags.of(cities.level(), cities.view(), empire) : new ItemStack(Items.BANNER.pick(Faction.of(faction).dye));
    }

    private Vec3 spot(double far, double side) {
        return Siege.spot(cities.level(), gate, out, far, side);
    }

    /** One in front, and the rest in rows behind. */
    private Vec3 post(int i) {
        double far = wary ? STAND + BACK : STAND;
        if (i == 0) return spot(far - 2.5, 0);
        return spot(far + (i - 1) / ROW * 1.1, ((i - 1) % ROW - (ROW - 1) / 2.0) * 1.1);
    }

    List<SoldierMob> army() {
        return army;
    }

    List<SoldierMob> guards() {
        return guards;
    }

    /** Whatever they brought is taken along, or left to a {@link Siege} that has its own. */
    void park() {
        if (engine != null) engine.gone();
        engine = null;
    }

    GolemMob big() {
        return big;
    }

    /** Whether this giant only stands there. */
    boolean waiting(GolemMob m) {
        return m == big;
    }

    /** They turn round. {@code pleased} if they got what they came for. */
    void leave(boolean pleased) {
        if (leaving > 0) return;
        ServerLevel level = cities.level();
        leaving = level.getGameTime();
        for (int i = 0; i < army.size(); i++) {
            SoldierMob m = army.get(i);
            m.setBubble(ItemStack.EMPTY);
            if (pleased && m.isAlive() && i % 3 == 0) m.wave(level);
            m.post = spot(GONE + 2, (i % ROW - 1.5) * 1.1);
        }
        if (big != null) big.post = spot(GONE + 3, 0);
        guards.forEach(SoldierMob::goHome);
    }

    /** False once nobody is left. */
    boolean tick(ServerLevel level) {
        long now = level.getGameTime();
        if (leaving > 0) {
            army.removeIf(m -> {
                boolean gone = !m.isAlive() || now - leaving > LEAVE || m.position().distanceTo(gate) > GONE;
                if (gone && m.isAlive()) vanish(level, m);
                return gone;
            });
            if (big != null && (now - leaving > LEAVE || army.isEmpty())) {
                if (big.isAlive()) vanish(level, big);
                big = null;
            }
            if (engine != null) {
                engine.move(Siege.onGround(level, engine.at.add(out.scale(0.06)), engine.at.y));
                if (now - leaving > LEAVE || army.isEmpty()) park();
            }
            return !army.isEmpty() || big != null;
        }
        if (now % 60 < 25 && now % 60 % 12 == 0) {
            level.playSound(null, BlockPos.containing(spot(STAND, 0)), SoundEvents.NOTE_BLOCK_BASEDRUM.value(), SoundSource.HOSTILE, 1.6f, now % 60 == 0 ? 0.6f : 0.8f);
        }
        if (now % 20 == 0) stand(level, now);
        return true;
    }

    /** Someone big by the defenders makes them think again. */
    private void stand(ServerLevel level, long now) {
        double reach = site.fromCenter(gate.x, gate.z) + 3;
        CoreView.City c = cities.view().cities().get(site.city);
        boolean with = false;
        for (ServerPlayer p : level.players()) {
            if (Sights.sees(p, gate.add(out.scale(STAND)).add(0, 1, 0), 48, false)) Found.mark(p, "army");
            if (p.isSpectator() || !p.isAlive() || site.fromCenter(p.getX(), p.getZ()) > reach || !Gates.welcome(c == null ? null : c.relations().get(p.getStringUUID()))) continue;
            with = true;
            Found.mark(p, "stand");
            if (backed == 0) p.sendOverlayMessage(Component.translatable("message.clayfolk.stand", site.name()));
        }
        if (ranks != null) {
            ranks.look(cities, level, site, spot(wary ? STAND + BACK : STAND, 0), reach, now);
            boolean joined = c != null && c.demand() != null && c.demand().joined();
            if (joined && !cheered) cheer(level);
            cheered = joined;
        }
        if (with && now - backed >= BACKED) {
            backed = now;
            cities.stand(site.city);
        }
        if (with == wary) return;
        wary = with;
        for (int i = 0; i < army.size(); i++) army.get(i).post = post(i);
    }

    /** They are glad of whoever has come to stand with them. */
    void cheer(ServerLevel level) {
        for (int i = 0; i < army.size(); i += 2) if (army.get(i).isAlive()) army.get(i).wave(level);
        level.playSound(null, BlockPos.containing(spot(STAND, 0)), SoundEvents.NOTE_BLOCK_BASEDRUM.value(), SoundSource.HOSTILE, 2, 1.2f);
    }

    private static void vanish(ServerLevel level, LivingEntity m) {
        level.sendParticles(ParticleTypes.POOF, m.getX(), m.getY() + 0.3, m.getZ(), 4, 0.1, 0.1, 0.1, 0.01);
        m.discard();
    }

    void end() {
        park();
        army.forEach(SoldierMob::discard);
        guards.forEach(SoldierMob::discard);
        if (big != null) big.discard();
    }
}

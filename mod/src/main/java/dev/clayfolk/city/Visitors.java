package dev.clayfolk.city;

import com.mojang.serialization.Codec;
import dev.clayfolk.folk.FolkContent;
import dev.clayfolk.folk.Found;
import dev.clayfolk.folk.Shrinking;
import dev.clayfolk.folk.SoldierMob;
import dev.clayfolk.mini.MiniContent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/** Giants who have become small: what each city makes of it, and who is given the potion for it. */
public final class Visitors {
    /** Trust it takes to be given one, how big the city must be, and days until the same city has another. */
    static final int TRUST = 60, STAGE = 3, DAYS = 20;
    /** From how far they notice, how near one must be for a present, and how long they stay to look. */
    private static final double SEEN = 32, NEAR = 24;
    private static final int STAY = 700;
    /** Eaves and a wall, in pieces. */
    private static final int WALL = 2;

    private static final AttachmentType<Map<String, Long>> GIVEN = AttachmentRegistry.create(MiniContent.id("potions"),
            b -> b.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)).copyOnDeath());

    /** People who have come to look at somebody. */
    private static final class Crowd {
        final List<SoldierMob> all = new ArrayList<>();
        final double far;
        final long until;

        Crowd(double far, long until) {
            this.far = far;
            this.until = until;
        }
    }

    private final Cities cities;
    private final Director director;
    private final Post post;
    /** By city and player, for as long as they are small. Null for those who had nobody come. */
    private final Map<String, Crowd> met = new HashMap<>();

    Visitors(Cities cities, Director director, Post post) {
        this.cities = cities;
        this.director = director;
        this.post = post;
    }

    /** Before any player is loaded, or what they were given would be forgotten. */
    public static void register() {}

    void clear() {
        met.clear();
    }

    /** What they do about it: come close, look from afar, or take their chance. */
    enum Answer {
        FRIEND, CURIOUS, SHY, FIERCE;

        static Answer of(CoreView.Relation r) {
            if (r.is("kill") || r.is("drive_off")) return FIERCE;
            if (r.trust() >= TRUST) return FRIEND;
            return r.is("avoid") ? SHY : CURIOUS;
        }
    }

    /** Once a second. */
    void think(ServerLevel level) {
        long now = level.getGameTime();
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || !p.isAlive()) continue;
            boolean small = Shrinking.small(p);
            for (Site s : cities.sites()) {
                CoreView.City c = s.ruin ? null : cities.view().cities().get(s.city);
                CoreView.Relation r = c == null ? null : c.relations().get(p.getStringUUID());
                double far = s.distanceTo(p.getX(), p.getZ());
                if (r == null || far > SEEN) continue;
                if (small && !met.containsKey(key(s.city, p.getUUID()))) meet(s, c, r, p, now);
                if (small && !Found.has(p, "guest") && s.buildings.stream().anyMatch(b -> indoors(level, b, p.position()))) Found.mark(p, "guest");
                if (!small && far < NEAR) present(s, c, r, p);
            }
        }
        met.entrySet().removeIf(e -> {
            ServerPlayer p = level.getPlayerByUUID(UUID.fromString(e.getKey().substring(e.getKey().indexOf('/') + 1))) instanceof ServerPlayer x ? x : null;
            boolean over = p == null || !Shrinking.small(p);
            Crowd k = e.getValue();
            if (k != null) follow(k, over || now > k.until ? null : p);
            return over;
        });
    }

    /** Within the walls of a house that is finished, and under its roof. The eaves do not count. */
    static boolean indoors(ServerLevel level, Site.Building b, Vec3 at) {
        if (!b.finished() || b.wonder() || !b.covers(BlockPos.containing(at))) return false;
        boolean along = (b.turns & 1) == 0;
        double x = (at.x - b.corner.getX()) * 4, z = (at.z - b.corner.getZ()) * 4, w = along ? b.blueprint().width() : b.blueprint().depth(), d = along ? b.blueprint().depth() : b.blueprint().width();
        if (x < WALL || z < WALL || x > w - WALL || z > d - WALL) return false;
        Vec3 head = at.add(0, 0.4, 0);
        return level.clip(new ClipContext(head, head.add(0, 3, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty())).getType() != HitResult.Type.MISS;
    }

    private static String key(int city, UUID player) {
        return city + "/" + player;
    }

    private void meet(Site s, CoreView.City c, CoreView.Relation r, ServerPlayer p, long now) {
        Answer a = Answer.of(r);
        Crowd k = null;
        if (a == Answer.FIERCE) {
            // So small, and all alone.
            director.begin(s, p, r.approach());
        } else {
            k = new Crowd(a == Answer.SHY ? 4.5 : 1.6, now + STAY);
            int n = Math.min(a == Answer.SHY ? 2 : 5, c.people() - 3);
            for (int i = 0; i < n; i++) {
                SoldierMob m = director.send(s, SoldierMob.Role.SCOUT, i);
                if (m == null) continue;
                m.setBubble(new ItemStack(a == Answer.FRIEND ? Items.POPPY : Items.ENDER_EYE));
                k.all.add(m);
            }
            follow(k, p);
        }
        met.put(key(s.city, p.getUUID()), k);
        Found.mark(p, "small");
        p.sendOverlayMessage(Component.translatable("message.clayfolk.small." + a.name().toLowerCase(java.util.Locale.ROOT), s.name()));
    }

    /** A ring around them, or home if there is nobody to look at. */
    private static void follow(Crowd k, ServerPlayer p) {
        k.all.removeIf(m -> m.isRemoved() || !m.isAlive() || m.isGoingHome());
        for (int i = 0; i < k.all.size(); i++) {
            SoldierMob m = k.all.get(i);
            if (p == null) {
                m.goHome();
                continue;
            }
            // Those who are close enough stay where they are, and nobody stands in the way for long.
            double d = m.position().subtract(p.position()).horizontalDistance();
            if (m.post != null && d > k.far * 0.6 && d < k.far * 1.7) continue;
            double a = Math.PI * 2 * i / k.all.size() + 0.4;
            m.post = p.position().add(Math.cos(a) * k.far, 0, Math.sin(a) * k.far);
        }
    }

    /** How many have come to look at this player, or -1 if they have not noticed. */
    int came(Site s, ServerPlayer p) {
        String key = key(s.city, p.getUUID());
        Crowd k = met.get(key);
        return !met.containsKey(key) ? -1 : k == null ? 0 : k.all.size();
    }

    /** Someone walks over with it. True if it was time for one. */
    boolean present(Site s, CoreView.City c, CoreView.Relation r, ServerPlayer p) {
        if (r.trust() < TRUST || c.stage() < STAGE) return false;
        Map<String, Long> given = p.getAttachedOrElse(GIVEN, Map.of());
        String city = String.valueOf(s.city);
        long today = cities.view().now() / 24_000;
        if (given.containsKey(city) && today < given.get(city) + DAYS) return false;
        Map<String, Long> next = new HashMap<>(given);
        next.put(city, today);
        p.setAttached(GIVEN, Map.copyOf(next));
        post.bring(p, s, new ItemStack(FolkContent.SHRINKING_POTION));
        p.sendOverlayMessage(Component.translatable("message.clayfolk.small.present", s.name()));
        return true;
    }
}

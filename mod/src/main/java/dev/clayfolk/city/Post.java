package dev.clayfolk.city;

import com.google.gson.JsonObject;
import dev.clayfolk.folk.FolkContent;
import dev.clayfolk.folk.Found;
import dev.clayfolk.folk.Letter;
import dev.clayfolk.folk.LetterItem;
import dev.clayfolk.folk.SoldierMob;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** Letters: who might be given one, how it reaches their hands, and what becomes of it. */
final class Post {
    /** How near someone must be to be asked, how often, and how long the walk over to them may take. */
    private static final int NEAR = 24, AGAIN = 600, PATIENCE = 300;
    /** The same as {@code trust} in the core, which has the last word. */
    private static final int TRUST = 30;

    private static final class Handing {
        SoldierMob mob;
        UUID player;
        ItemStack letter;
        long until;
    }

    private final Cities cities;
    private final Map<UUID, Long> asked = new HashMap<>();
    private final List<Handing> handing = new ArrayList<>();

    Post(Cities cities) {
        this.cities = cities;
    }

    /** Whatever is on its way over to someone gets there now, or it would be lost. */
    void clear() {
        for (Handing h : handing) give(h);
        handing.clear();
        asked.clear();
    }

    /** Once a second: anyone about who can be trusted with something? */
    void think() {
        ServerLevel level = cities.level();
        long now = level.getGameTime();
        asked.values().removeIf(t -> t <= now);
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || !p.isAlive() || asked.containsKey(p.getUUID())) continue;
            for (Site s : cities.sites()) {
                CoreView.City c = s.ruin || s.distanceTo(p.getX(), p.getZ()) > NEAR ? null : cities.view().cities().get(s.city);
                CoreView.Relation r = c == null ? null : c.relations().get(p.getStringUUID());
                if (r == null || r.trust() < TRUST) continue;
                asked.put(p.getUUID(), now + AGAIN);
                cities.entrust(s.city, p, false);
                break;
            }
        }
    }

    void tick() {
        long now = cities.level().getGameTime();
        if (handing.isEmpty() || now % 5 != 0) return;
        handing.removeIf(h -> {
            ServerPlayer p = cities.level().getPlayerByUUID(h.player) instanceof ServerPlayer x ? x : null;
            boolean gone = h.mob == null || h.mob.isRemoved() || !h.mob.isAlive();
            if (p != null && !gone && now < h.until && h.mob.distanceToSqr(p) > 5) {
                Vec3 off = h.mob.position().subtract(p.position()).multiply(1, 0, 1);
                h.mob.post = p.position().add(off.normalize().scale(1.4));
                return false;
            }
            give(h);
            return true;
        });
    }

    /** Something else than a letter for a player nearby. */
    void bring(ServerPlayer p, Site s, ItemStack what) {
        Handing h = new Handing();
        h.player = p.getUUID();
        h.letter = what;
        h.until = cities.level().getGameTime() + PATIENCE;
        h.mob = cities.messenger(s);
        if (h.mob != null) h.mob.setBubble(what.copy());
        handing.add(h);
    }

    private void give(Handing h) {
        ServerLevel level = cities.level();
        ServerPlayer p = level.getPlayerByUUID(h.player) instanceof ServerPlayer x ? x : null;
        boolean there = h.mob != null && !h.mob.isRemoved() && h.mob.isAlive();
        Vec3 at = there ? h.mob.position().add(0, 0.3, 0) : p != null ? p.position() : null;
        if (at != null) {
            ItemEntity e = new ItemEntity(level, at.x, at.y, at.z, h.letter);
            if (p != null) {
                e.setDeltaMovement(p.position().subtract(at).multiply(0.12, 0, 0.12).add(0, 0.15, 0));
                e.setTarget(p.getUUID()); // for nobody else
            }
            level.addFreshEntity(e);
        }
        if (there) h.mob.goHome();
    }

    /** A letter as the core tells it. */
    Letter read(JsonObject o) {
        long left = o.has("until") ? o.get("until").getAsLong() - cities.view().now() : 0;
        Letter.Place about = o.has("with") ? city(o.get("with").getAsInt()) : Letter.Place.NONE;
        if (o.has("x")) {
            Vec3 at = cities.place(o.get("x").getAsLong(), o.get("z").getAsLong());
            about = new Letter.Place(-1, 0, (int) Math.floor(at.x), (int) Math.floor(at.z));
        }
        return new Letter(o.get("id").getAsInt(), Letter.Kind.of(o.get("about").getAsString()), city(o.get("from").getAsInt()), city(o.get("to").getAsInt()),
                about, (int) Math.max(0, (left + 23_999) / 24_000), false);
    }

    private Letter.Place city(int id) {
        BlockPos at = cities.whereabouts(id);
        return at == null ? Letter.Place.NONE : new Letter.Place(id, cities.view().all().get(id).faction(), at.getX(), at.getZ());
    }

    /** Hands over a letter at a fire. Whoever it is not for says so, and leaves it to the player. */
    boolean deliver(ServerPlayer p, Site s, ItemStack stack) {
        if (!stack.is(FolkContent.LETTER)) return false;
        Letter l = LetterItem.letter(stack);
        if (l.to().city() != s.city && l.from().city() != s.city) {
            p.sendOverlayMessage(Component.translatable("message.clayfolk.letter.wrong", l.to().name()));
            return true;
        }
        cities.deliver(s.city, l.from().city(), l.id(), p, l.opened());
        if (l.to().city() == s.city && !l.opened()) Found.mark(p, "letter");
        if (l.from().city() == s.city) p.sendOverlayMessage(Component.translatable("message.clayfolk.letter.back", s.name()));
        stack.shrink(1);
        return true;
    }

    /** True if this was news about letters. {@code s} is the city's place in the world, if it has one. */
    boolean tell(String kind, JsonObject n, Site s) {
        switch (kind) {
            case "runner" -> {
                if (s != null) cities.near(s, 128, Component.translatable("message.clayfolk.runner", s.name(), city(n.get("to").getAsInt()).name()));
            }
            case "entrusted" -> hand(n, s);
            case "letter" -> {
                if (s == null) return true;
                String from = city(n.getAsJsonObject("letter").get("from").getAsInt()).name();
                boolean yours = !n.get("player").isJsonNull();
                boolean opened = n.get("opened").getAsBoolean();
                cities.near(s, 64, Component.translatable("message.clayfolk.letter." + (opened ? "nosy" : yours ? "yours" : "read"), s.name(), from));
                if (!opened) cities.cheer(s);
            }
            case "old_letter", "lost" -> {
                ServerPlayer p = player(n);
                if (p != null) p.sendOverlayMessage(Component.translatable("message.clayfolk.letter." + (kind.equals("lost") ? "lost" : "old"), city(n.get("city").getAsInt()).name()));
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    /** One of them walks up to the player with it. */
    private void hand(JsonObject n, Site s) {
        ServerPlayer p = player(n);
        if (p == null) return; // gone already, and it will count as lost
        Handing h = new Handing();
        h.player = p.getUUID();
        h.letter = LetterItem.stack(read(n.getAsJsonObject("letter")));
        h.until = cities.level().getGameTime() + PATIENCE;
        if (s != null && s.distanceTo(p.getX(), p.getZ()) < NEAR + 16) h.mob = cities.messenger(s);
        if (h.mob != null) h.mob.setBubble(h.letter.copy());
        handing.add(h);
        p.sendOverlayMessage(Component.translatable("message.clayfolk.letter.given", city(n.get("city").getAsInt()).name(), LetterItem.letter(h.letter).to().name()));
    }

    private ServerPlayer player(JsonObject n) {
        try {
            return cities.level().getPlayerByUUID(UUID.fromString(n.get("player").getAsString())) instanceof ServerPlayer x ? x : null;
        } catch (IllegalArgumentException e) {
            return null; // not a player this server knows
        }
    }
}

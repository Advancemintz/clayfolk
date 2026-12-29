package dev.clayfolk.client;

import dev.clayfolk.city.Scene;
import dev.clayfolk.city.Scene.Act;
import dev.clayfolk.city.Streets;
import dev.clayfolk.folk.SoldierMob;
import dev.clayfolk.mini.MiniContent;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/**
 * What a city sounds like: small voices, hammers, digging and the market. Each client makes it up from what it
 * draws anyway, so nothing is sent. Only so many are heard at once, the nearest first, and each is softer
 * the more people there are, so that a great city is a murmur.
 */
public final class Murmur {
    /** The names are those in {@code sounds.json}. {@code every} is how many ticks pass between two of the same person, and {@code most} how many are heard at once. */
    public enum Kind {
        TALK("voice.talk", 26, 3), GREET("voice.greet", 1, 1), AFRAID("voice.afraid", 34, 3), DANCE("voice.dance", 44, 3), MOURN("voice.mourn", 230, 1),
        HAMMER("work.hammer", 1, 3), DIG("work.dig", 32, 2), SWEEP("work.sweep", 30, 1), ROW("work.row", 1, 1), MARKET("market.murmur", 46, 2);

        final SoundEvent sound;
        final int every, most;

        Kind(String name, int every, int most) {
            sound = SoundEvent.createVariableRangeEvent(MiniContent.id(name));
            this.every = every;
            this.most = most;
        }

        public Identifier id() {
            return sound.location();
        }
    }

    /** All together, new ones in one tick, and for how many ticks each counts. */
    public static final int MOST = 7;
    private static final int NEW = 2, LASTS = 14;
    private static final double HEARD = 15;
    /** How many people may be about before all of them speak lower, and how low it gets. */
    private static final int FEW = 6;
    private static final float LOW = 0.35f;
    /** Someone who has greeted the player does not do so again for this long, and only does so this near. */
    private static final int AGAIN = 1200;
    private static final double GREETS = 3.5;

    private record Said(Kind kind, long at) {}

    private record Wish(Kind kind, Vec3 at, int who, double far) {}

    private static final List<Said> PLAYING = new ArrayList<>();
    private static final List<Wish> WISHES = new ArrayList<>();
    private static final Map<Integer, Long> GREETED = new HashMap<>();
    /** For tests. */
    private static final Map<Kind, Integer> COUNT = new HashMap<>();
    private static int peak;

    private Murmur() {}

    static void clear() {
        PLAYING.clear();
        WISHES.clear();
        GREETED.clear();
    }

    /** How often each was heard, for tests. */
    public static Map<Kind, Integer> heard() {
        return Map.copyOf(COUNT);
    }

    /** The most that were heard at once, for tests. */
    public static int peak() {
        return peak;
    }

    public static void forget() {
        COUNT.clear();
        peak = 0;
    }

    /** A blow of somebody's hammer, when their arm comes down. */
    static void hammer(SoldierMob m) {
        wish(Kind.HAMMER, m.position(), m.getId());
    }

    /** A stroke of somebody's oars. */
    static void row(SoldierMob m) {
        wish(Kind.ROW, m.position(), m.getId());
    }

    private static void wish(Kind kind, Vec3 at, int who) {
        LocalPlayer p = Minecraft.getInstance().player;
        double far = p == null ? HEARD : p.getEyePosition().distanceTo(at);
        if (far < HEARD) WISHES.add(new Wish(kind, at, who, far));
    }

    static void tick(ClientLevel level, LocalPlayer player, Collection<SoldierMob> all, Iterable<Scene> scenes, Function<Scene, Long> time) {
        long now = level.getGameTime();
        PLAYING.removeIf(s -> now - s.at >= LASTS || now < s.at);
        float loud = Loudness.get();
        int about = 0;
        if (loud > 0) {
            List<Vec3> alarmed = new ArrayList<>();
            for (Scene c : scenes) {
                Long then = time.apply(c);
                if (then == null) continue;
                if (then >= c.hiddenFrom() && then < c.hiddenUntil()) alarmed.add(Vec3.atCenterOf(c.center()));
                else market(c, all, now);
            }
            for (SoldierMob m : all) {
                if (m.distanceToSqr(player) > HEARD * HEARD) continue;
                about++;
                Kind k = kind(m, player, alarmed, now);
                if (k != null && Math.floorMod(now + m.getId() * 31L, k.every) == 0) wish(k, m.position(), m.getId());
            }
        }
        // The nearest first.
        WISHES.sort(Comparator.comparingDouble(Wish::far));
        float each = loud * Math.clamp((float) Math.sqrt(FEW / (double) Math.max(1, about)), LOW, 1);
        int left = NEW;
        for (Wish w : WISHES) {
            if (left == 0 || loud <= 0 || PLAYING.size() >= MOST) break;
            if (PLAYING.stream().filter(s -> s.kind == w.kind).count() >= w.kind.most) continue;
            left--;
            PLAYING.add(new Said(w.kind, now));
            COUNT.merge(w.kind, 1, Integer::sum);
            peak = Math.max(peak, PLAYING.size());
            if (w.kind == Kind.GREET) GREETED.put(w.who, now);
            // Everyone has a voice of their own.
            float voice = 0.93f + Math.floorMod(w.who * 7, 12) * 0.01f;
            Minecraft.getInstance().getSoundManager().play(new SimpleSoundInstance(w.kind.sound, SoundSource.NEUTRAL, each, voice, level.getRandom(), w.at.x, w.at.y + 0.3, w.at.z));
        }
        WISHES.clear();
        if (now % AGAIN == 0) GREETED.values().removeIf(t -> now - t >= AGAIN || now < t);
    }

    private static Kind kind(SoldierMob m, LocalPlayer player, List<Vec3> alarmed, long now) {
        if (m.act == Act.WALK && !alarmed.isEmpty() && alarmed.stream().anyMatch(c -> c.distanceToSqr(m.position()) < 48 * 48)) return Kind.AFRAID;
        return switch (m.act) {
            case TALK -> m.speaks ? Kind.TALK : null;
            case DANCE, CHEER -> Kind.DANCE;
            case MOURN -> Kind.MOURN;
            case DIG -> Kind.DIG;
            case SWEEP -> Kind.SWEEP;
            // They have turned their head to the player who goes by.
            case IDLE, GUARD, SIT -> Math.abs(m.glance) > 12 && !player.isSpectator() && m.distanceToSqr(player) < GREETS * GREETS
                    && now - GREETED.getOrDefault(m.getId(), now - AGAIN) >= AGAIN ? Kind.GREET : null;
            default -> null;
        };
    }

    /** Stalls are heard while somebody stands at them. */
    private static void market(Scene c, Collection<SoldierMob> all, long now) {
        List<Streets.Stall> stalls = c.stalls();
        for (int i = 0; i < stalls.size(); i++) {
            if (Math.floorMod(now + i * 17L, Kind.MARKET.every) != 0) continue;
            Vec3 at = stalls.get(i).table();
            if (all.stream().anyMatch(m -> m.distanceToSqr(at) < 4)) wish(Kind.MARKET, at, i);
        }
    }
}

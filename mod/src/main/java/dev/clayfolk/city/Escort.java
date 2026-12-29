package dev.clayfolk.city;

import dev.clayfolk.folk.GolemMob;
import dev.clayfolk.folk.SoldierMob;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * An avatar comes home with a load: children run beside it, and haulers take what it puts down to the store.
 * Like the crowds in {@link Visitors} they are real people, as nobody knows beforehand where it will walk.
 * What they carry is only for show. The core has its share from the avatar itself.
 */
final class Escort {
    /** From how far they see it coming, how many run, and how many carry. */
    private static final double SEEN = 26;
    static final int CHILDREN = 3, HAULERS = 4;
    private static final double CHILD = 0.7;
    /** Ticks after which they give up on wherever they were going. */
    private static final int PATIENCE = 600;

    /** The people around one avatar, for one load. */
    static final class Party {
        final GolemMob giant;
        final List<SoldierMob> children = new ArrayList<>(), haulers = new ArrayList<>();
        /** What each hauler is to take, and null from when they have it. */
        final List<Item> waiting = new ArrayList<>();
        /** Where it stands to unload. */
        Vec3 heap;
        long since;
        int carried;

        Party(GolemMob giant, long now) {
            this.giant = giant;
            since = now;
        }

        boolean done() {
            return children.isEmpty() && haulers.isEmpty();
        }
    }

    /** Sends out one more, or returns null if they have nobody to spare. */
    interface Sender {
        SoldierMob send(int number);
    }

    private final Map<Integer, Party> parties = new HashMap<>();

    void clear() {
        parties.clear();
    }

    Party of(int city) {
        return parties.get(city);
    }

    /** Twice a second for each city that is near a player. {@code calm} is false while they have other worries. */
    void think(Site s, AvatarWork.Job job, Vec3 store, boolean calm, int spare, Sender sender, long now) {
        Party p = parties.get(s.city);
        Vec3 fire = Vec3.atBottomCenterOf(s.center);
        boolean comes = calm && job != null && !job.over && job.homeward() && !job.load.isEmpty();
        if (p == null) {
            if (!comes || job.m.position().subtract(fire).horizontalDistance() > SEEN) return;
            p = new Party(job.m, now);
            for (int i = 0; i < Math.min(CHILDREN, spare); i++) {
                SoldierMob m = sender.send(i);
                if (m == null) continue;
                m.getAttribute(Attributes.SCALE).setBaseValue(m.getAttribute(Attributes.SCALE).getBaseValue() * CHILD);
                m.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
                p.children.add(m);
            }
            parties.put(s.city, p);
        }
        if (comes && job.stores() && p.heap == null) {
            p.heap = job.m.position();
            p.since = now;
            int n = store == null ? 0 : Math.min(Math.min(HAULERS, job.stacks()), spare - p.children.size());
            List<Item> kinds = List.copyOf(job.load.keySet());
            for (int i = 0; i < n; i++) {
                SoldierMob m = sender.send(CHILDREN + i);
                if (m == null) continue;
                m.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
                p.haulers.add(m);
                p.waiting.add(kinds.get(i % kinds.size()));
            }
        }
        // The store may be gone by now, too.
        boolean over = !calm || store == null && !p.haulers.isEmpty() || now - p.since > PATIENCE || p.heap == null && !comes || p.giant.isRemoved();
        run(p, over || p.heap != null && (job == null || job.over));
        carry(p, store, over);
        if (p.done()) {
            // One party for each load, so it is kept until the avatar is done.
            if (!comes) parties.remove(s.city);
        }
    }

    /** Beside its feet and a little behind, out of the way of the next step. */
    private static void run(Party p, boolean over) {
        p.children.removeIf(m -> m.isRemoved() || !m.isAlive() || m.isGoingHome());
        double a = Math.toRadians(p.giant.yBodyRot);
        Vec3 ahead = new Vec3(-Math.sin(a), 0, Math.cos(a));
        for (int i = 0; i < p.children.size(); i++) {
            SoldierMob m = p.children.get(i);
            if (over) {
                m.goHome();
                continue;
            }
            double side = i % 2 == 0 ? 1.4 : -1.4, back = 0.4 + i * 0.6;
            m.post = p.giant.position().add(ahead.scale(-back)).add(-ahead.z * side, 0, ahead.x * side);
        }
    }

    private static void carry(Party p, Vec3 store, boolean over) {
        for (int i = p.haulers.size() - 1; i >= 0; i--) {
            SoldierMob m = p.haulers.get(i);
            Item what = p.waiting.get(i);
            boolean gone = m.isRemoved() || !m.isAlive() || m.isGoingHome();
            if (!gone && !over && what != null) {
                // From the side they come from, as there may be a wall or a ditch on another.
                Vec3 from = m.position().subtract(p.heap).multiply(1, 0, 1);
                m.post = p.heap.add(from.length() < 0.1 ? new Vec3(1.2, 0, 0) : from.normalize().scale(1.2));
                if (m.position().subtract(p.heap).horizontalDistance() < 1.9) {
                    // Nobody finds it if something happens to them, as it was never really there.
                    m.setDropChance(EquipmentSlot.HEAD, 0);
                    m.setItemSlot(EquipmentSlot.HEAD, new ItemStack(what));
                    p.waiting.set(i, null);
                    m.post = store;
                }
                continue;
            }
            if (!gone && !over && m.position().subtract(store).horizontalDistance() > 1.3) continue;
            if (!gone) {
                if (what == null && !over) p.carried++;
                m.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
                m.goHome();
            }
            p.haulers.remove(i);
            p.waiting.remove(i);
        }
    }
}

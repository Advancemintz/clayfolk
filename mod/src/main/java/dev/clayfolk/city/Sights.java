package dev.clayfolk.city;

import dev.clayfolk.folk.Found;
import dev.clayfolk.folk.GolemMob;
import dev.clayfolk.folk.SoldierMob;
import java.util.Locale;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Once a second: what of the clay people each player has in view, for {@link Found}. */
final class Sights {
    private static final double PERSON = 14, GIANT = 40, RIDER = 24, SMOKE = 96, TOWN = 48, PARTY = 24, WONDER = 40, TREE = 24, WALL = 16;
    /** Trust of a good friend, as for a present. */
    static final int FRIEND = 60;
    private static final int CITY = 4;

    private final Cities cities;

    Sights(Cities cities) {
        this.cities = cities;
    }

    void think(ServerLevel level) {
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || !p.isAlive()) continue;
            for (GolemMob m : level.getEntitiesOfClass(GolemMob.class, p.getBoundingBox().inflate(GIANT), Entity::isAlive)) {
                if (sees(p, m.getEyePosition(), GIANT, true)) {
                    Found.mark(p, m.kind().name().toLowerCase(Locale.ROOT));
                    if (m.heart() != null) Found.mark(p, "heart." + m.heart().id());
                }
            }
            for (SoldierMob m : level.getEntitiesOfClass(SoldierMob.class, p.getBoundingBox().inflate(RIDER), Entity::isAlive)) {
                if (!sees(p, m.getEyePosition(), m.getVehicle() == null ? PERSON : RIDER, true)) continue;
                Found.mark(p, "person");
                if (m.role != SoldierMob.Role.STRAY && m.role != SoldierMob.Role.COMPANION && m.role != SoldierMob.Role.FOLK) Found.mark(p, "role." + m.role.name().toLowerCase(Locale.ROOT));
                if (m.getVehicle() != null && !(m.getVehicle() instanceof GolemMob)) Found.mark(p, "rider");
            }
            for (Mob m : level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(PERSON), Critter::kept)) {
                Critter k = Critter.of(m);
                if (k != null && sees(p, m.getEyePosition(), PERSON, true)) Found.mark(p, "animal." + k.id());
            }
            if (!Found.has(p, "wall.long") || !Found.has(p, "wall.great")) {
                for (LongWall w : cities.longWalls()) {
                    if (w.done.isEmpty() || w.posts.values().stream().noneMatch(at -> sees(p, Vec3.atCenterOf(at), TOWN, false))) continue;
                    Found.mark(p, "wall.long");
                    if (!w.left && Empires.closed(cities.view(), w.owner())) Found.mark(p, "wall.great");
                }
            }
            for (Site s : cities.sites()) {
                double far = s.distanceTo(p.getX(), p.getZ());
                if (far < TOWN && sees(p, Vec3.atCenterOf(s.center), TOWN, false)) Notes.saw(p, s, s.ruin ? null : cities.view().cities().get(s.city), cities.day());
                if (!s.ruin && far < SMOKE) look(p, s, cities.view().cities().get(s.city), far);
            }
        }
    }

    private void look(ServerPlayer p, Site s, CoreView.City c, double far) {
        if (c == null || !c.alive()) return;
        Vec3 fire = Vec3.atCenterOf(s.center);
        // It rises above whatever is in the way.
        if (sees(p, fire.add(0, 4, 0), SMOKE, false)) Found.mark(p, "smoke");
        if (c.stage() >= CITY && sees(p, fire, TOWN, false)) Found.mark(p, "city");
        if (far < PERSON + 24 && !Found.has(p, "person")) {
            for (Vec3 at : cities.visible(s).values()) {
                if (!sees(p, at.add(0, 0.4, 0), PERSON, true)) continue;
                Found.mark(p, "person");
                break;
            }
        }
        Display flag = cities.flag(s.city);
        if (flag != null && sees(p, flag.position().add(0, Flags.HIGH / 2, 0), TOWN, false)) Found.mark(p, "empire");
        if (far < PARTY && !s.raining && sees(p, fire, PARTY, false)) {
            String today = Occasion.going(s.occasions, cities.clock());
            if (today != null) Found.mark(p, today);
        }
        CoreView.Relation r = c.relations().get(p.getStringUUID());
        if (r != null && r.trust() >= FRIEND) Found.mark(p, "friend");
        for (Ring w : s.walls()) {
            String name = "wall." + w.tier;
            if (Found.has(p, name)) continue;
            for (int i = w.from; i < w.done; i++) {
                if (!sees(p, Vec3.atCenterOf(w.columns.get(i).pos()), WALL, false)) continue;
                Found.mark(p, name);
                break;
            }
        }
        for (Site.Building b : s.buildings) {
            if (!b.finished()) continue;
            Vec3 mid = Vec3.atLowerCornerOf(b.corner).add(b.blueprint().blocksX(b.turns) / 2.0, 2, b.blueprint().blocksZ(b.turns) / 2.0);
            if (b.wonder() && sees(p, mid, WONDER, false)) Found.mark(p, "wonder." + Marvel.of(b.plan).id());
            else if (TreeHome.is(b.plan) && sees(p, mid, TREE, false)) Found.mark(p, "tree");
        }
    }

    /** Whether they are looking that way. With {@code plain} nothing may be in between. */
    static boolean sees(ServerPlayer p, Vec3 at, double range, boolean plain) {
        Vec3 eye = p.getEyePosition(), way = at.subtract(eye);
        double far = way.length();
        if (far > range || far > 1.5 && way.scale(1 / far).dot(p.getLookAngle()) < 0.6) return false;
        return !plain || p.level().clip(new ClipContext(eye, at, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, p)).getType() == HitResult.Type.MISS;
    }
}

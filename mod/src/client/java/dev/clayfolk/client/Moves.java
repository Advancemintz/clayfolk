package dev.clayfolk.client;

import dev.clayfolk.city.Scene.Act;
import dev.clayfolk.folk.GolemMob;
import dev.clayfolk.folk.SoldierMob;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** How people hold themselves while they work, talk and rest, and whom they look at. Only for show. */
final class Moves {
    /** Blocks from which someone who goes by is worth a look, and how far they turn their heads. */
    private static final double NOTICE = 3.5;
    private static final float TURN = 65;
    /** Ticks that one of two speaks before it is the other's turn. */
    private static final int SAY = 50;

    /** One soldier's part in what is drawn. */
    static final class Look {
        Act act = Act.IDLE;
        boolean hands, speaks;
        /** Ticks, and different for everyone. */
        float beat;
        /** How far into a pull at the oars they are, the same for everyone. */
        float stroke;
    }

    private Moves() {}

    static void extract(SoldierMob mob, Look look, float partial) {
        look.act = mob.puppet || mob.person() >= 0 ? mob.act : Act.IDLE;
        look.hands = (mob.puppet || mob.person() >= 0) && mob.carries;
        look.beat = mob.tickCount + partial + (mob.getId() & 63) * 5;
        look.stroke = Boats.stroke(mob.level().getGameTime() + (double) partial);
        look.speaks = mob.speaks;
    }

    /** After the usual pose. Angles are in radians. */
    static void pose(HumanoidModel<?> m, Look look) {
        float wave = Mth.sin(look.beat * 0.45f);
        switch (look.act) {
            case DIG -> {
                // Down into the clay with both hands, and slower up again.
                float f = look.beat % 14 / 14, down = f < 0.35f ? f / 0.35f : 1 - (f - 0.35f) / 0.65f;
                bend(m, 0.15f + 0.4f * down);
                arms(m, -2.1f + 1.7f * down, 0.25f);
            }
            case LIFT -> {
                bend(m, 0.75f);
                arms(m, -0.75f, 0.15f);
            }
            case LAY -> {
                // Bend, press it down, and stand up for the next one.
                float f = 0.5f + 0.5f * Mth.sin(look.beat * 0.16f);
                bend(m, 0.6f * f);
                arms(m, -1.25f + 0.5f * f, 0.2f);
                m.rightArm.xRot += 0.12f * wave * f;
            }
            case TALK -> {
                if (!look.speaks) {
                    m.head.xRot += 0.08f * Mth.sin(look.beat * 0.2f);
                    return;
                }
                m.rightArm.xRot = -0.9f + 0.35f * Mth.sin(look.beat * 0.3f);
                m.rightArm.zRot = 0.2f + 0.15f * Mth.sin(look.beat * 0.23f);
                m.leftArm.xRot = -0.4f + 0.25f * Mth.sin(look.beat * 0.27f + 2);
                m.head.zRot = 0.06f * Mth.sin(look.beat * 0.19f);
            }
            case SIT -> {
                m.root().y += 9.5f;
                m.rightLeg.xRot = m.leftLeg.xRot = -1.45f;
                m.rightLeg.yRot = 0.3f;
                m.leftLeg.yRot = -0.3f;
                arms(m, -0.55f, 0);
                m.head.xRot += 0.12f + 0.05f * Mth.sin(look.beat * 0.05f);
            }
            case SWEEP -> {
                bend(m, 0.3f);
                arms(m, -0.85f, 0.45f);
                m.rightArm.yRot += 0.45f * wave;
                m.leftArm.yRot += 0.45f * wave;
                m.body.yRot = 0.12f * wave;
            }
            case GUARD -> {
                m.rightArm.xRot = -0.55f;
                m.rightArm.zRot = 0.08f;
                m.leftArm.xRot = 0.1f;
            }
            case DANCE -> {
                // A hop on every beat, arms up, one knee and then the other.
                float beat = look.beat * 0.25f, hop = Math.abs(Mth.sin(beat));
                m.root().y -= hop * 1.6f;
                m.rightArm.xRot = -2.5f + 0.5f * Mth.sin(beat);
                m.leftArm.xRot = -2.5f - 0.5f * Mth.sin(beat);
                m.rightArm.zRot = 0.35f;
                m.leftArm.zRot = -0.35f;
                m.rightLeg.xRot = -0.8f * Math.max(0, Mth.sin(beat));
                m.leftLeg.xRot = -0.8f * Math.max(0, -Mth.sin(beat));
                m.head.zRot = 0.12f * Mth.sin(beat);
            }
            case CHEER -> {
                // Clapping, or one arm up if there is a torch in the other hand.
                float clap = 0.25f + 0.25f * Mth.sin(look.beat * 0.5f);
                arms(m, -1.35f, 0.55f - clap);
                m.head.zRot = 0.08f * Mth.sin(look.beat * 0.25f);
            }
            case ANGLE -> {
                // The rod up in both hands, and a small tug at it now and then.
                arms(m, -1.15f - (look.beat % 230 < 16 ? 0.25f * Mth.sin(look.beat % 230 / 16 * Mth.PI) : 0), 0.35f);
                m.head.xRot += 0.18f;
            }
            case CAST -> {
                sit(m);
                arms(m, -1.05f, 0.35f);
                m.head.xRot += 0.12f;
            }
            case ROW -> {
                // Lean forward, and pull. In time with the oars.
                float pull = Mth.sin(look.stroke);
                sit(m);
                m.body.xRot = 0.12f + 0.12f * pull;
                arms(m, -0.95f - 0.35f * pull, 0.1f);
            }
            case GAZE -> {
                // Up at the top of it, and now and then a hand over the eyes.
                m.head.xRot -= 0.5f + 0.1f * Mth.sin(look.beat * 0.04f);
                if (Mth.sin(look.beat * 0.013f) > 0.4f) {
                    m.rightArm.xRot = -2.3f;
                    m.rightArm.yRot = -0.55f;
                }
            }
            case POINT -> {
                m.head.xRot -= 0.4f;
                m.rightArm.xRot = -2.05f + 0.1f * Mth.sin(look.beat * 0.3f);
                m.rightArm.yRot = 0.1f * Mth.sin(look.beat * 0.07f);
            }
            case MOURN -> {
                m.head.xRot += 0.6f;
                arms(m, -0.55f, 0.6f);
            }
            default -> {
                if (look.hands) arms(m, -1.05f, 0.25f);
            }
        }
    }

    /** On the bench of a boat, which hides their feet. */
    private static void sit(HumanoidModel<?> m) {
        m.root().y += 8;
        m.rightLeg.xRot = m.leftLeg.xRot = -1.45f;
        m.rightLeg.yRot = 0.1f;
        m.leftLeg.yRot = -0.1f;
    }

    private static void arms(HumanoidModel<?> m, float up, float in) {
        m.rightArm.xRot = m.leftArm.xRot = up;
        m.rightArm.yRot = -in;
        m.leftArm.yRot = in;
        m.rightArm.zRot = m.leftArm.zRot = 0;
    }

    /** Forward from the hips, which stay where they are. */
    private static void bend(HumanoidModel<?> m, float by) {
        float ahead = Mth.sin(by) * 12, low = (1 - Mth.cos(by)) * 12;
        m.body.xRot = by;
        for (var p : new net.minecraft.client.model.geom.ModelPart[] {m.body, m.head, m.rightArm, m.leftArm}) {
            p.y += low;
            p.z -= ahead;
        }
        m.head.xRot += by * 0.5f;
    }

    // ---- Each other ----

    /** Those who go by and are worth a look. */
    private static final List<Entity> PASSING = new ArrayList<>();

    static void passing(List<? extends Entity> who) {
        PASSING.clear();
        PASSING.addAll(who);
    }

    /** Turns their head towards the nearest of them, bit by bit. */
    static void look(SoldierMob mob) {
        float want = 0;
        if (mob.act == Act.IDLE || mob.act == Act.GUARD || mob.act == Act.SIT) {
            double best = Double.MAX_VALUE;
            for (Entity e : PASSING) {
                // A giant is seen from farther away.
                double seen = e instanceof GolemMob ? NOTICE * 2.5 : NOTICE;
                double dx = e.getX() - mob.getX(), dz = e.getZ() - mob.getZ(), off = dx * dx + dz * dz;
                if (off >= best || off > seen * seen || off < 0.01 || Math.abs(e.getY() - mob.getY()) > 4) continue;
                float turn = Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(-dx, dz)) - mob.yBodyRot);
                if (Math.abs(turn) > 110) continue;
                best = off;
                want = Math.clamp(turn, -TURN, TURN);
            }
        }
        mob.glance += (want - mob.glance) * 0.25f;
        mob.yHeadRot = mob.yBodyRot + mob.glance;
    }

    /** They take turns to talk, and nobody talks to themselves. */
    static void talk(java.util.Collection<SoldierMob> all, long now) {
        List<SoldierMob> talkers = new ArrayList<>();
        for (SoldierMob m : all) if (m.act == Act.TALK) talkers.add(m);
        for (SoldierMob m : talkers) {
            Vec3 at = m.position();
            SoldierMob with = null;
            for (SoldierMob o : talkers) if (o != m && o.position().distanceToSqr(at) < 1.6) with = with == null || o.position().distanceToSqr(at) < with.position().distanceToSqr(at) ? o : with;
            m.speaks = with != null && Math.floorDiv(now, SAY) % 2 == 0 == m.getId() > with.getId();
        }
    }
}

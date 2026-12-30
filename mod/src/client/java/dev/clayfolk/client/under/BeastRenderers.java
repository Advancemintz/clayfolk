package dev.clayfolk.client.under;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.clayfolk.mini.MiniContent;
import dev.clayfolk.under.Crazing;
import dev.clayfolk.under.beast.Beasts;
import dev.clayfolk.under.beast.ClayPigeon;
import dev.clayfolk.under.beast.Gargoyle;
import dev.clayfolk.under.beast.GlazeBeetle;
import dev.clayfolk.under.beast.KilnMoth;
import dev.clayfolk.under.beast.LurkingJar;
import dev.clayfolk.under.beast.SherdCrab;
import dev.clayfolk.under.beast.Sherdling;
import dev.clayfolk.under.beast.Steam;
import dev.clayfolk.under.beast.Potbelly;
import dev.clayfolk.under.beast.Urnback;
import dev.clayfolk.under.beast.WildLump;
import java.util.function.BiConsumer;
import java.util.function.Function;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;

/**
 * Draws the animals of the land below. A baked one has the shape of the soft one it was, with a picture of its own.
 * Each is a few boxes. Where a box lies on its picture is written here as x, y, width, height and depth,
 * and {@code tools/underclay_beasts.py}, which paints the pictures, has the same numbers.
 */
final class BeastRenderers {
    private BeastRenderers() {}

    /** A gargoyle is a clay pigeon this many times the size. */
    private static final float GARGOYLE = 2.4f;

    /** What the models need to know of an animal. */
    static final class State extends LivingEntityRenderState {
        /** A pigeon's wings, from folded to out. */
        float flap;
        /** A potbelly with water in it, a lump by a fire, an urnback with a chest and with a saddle. */
        boolean full, warm, chest, saddled;
        /** A baked one that is hot, and one that water has cracked. A sherdling that lies in a heap. */
        boolean hot, crazed, heap;
        /** One of the King's own where his fire is out: a statue. */
        boolean cold;
        /** A beetle at glaze, a crab that grinds, a jar with its lid open. */
        boolean feeds, grinds, awake;
        /** The glaze a beetle's shell has the colour of. */
        String shell = "celadon";
        /** So that not all of them do the same thing at the same time. */
        int id;
    }

    private static CubeListBuilder box(CubeListBuilder to, int[] part, float x, float y, float z) {
        return to.texOffs(part[0], part[1]).addBox(x, y, z, part[2], part[3], part[4]);
    }

    private static CubeListBuilder box(int[] part, float x, float y, float z) {
        return box(CubeListBuilder.create(), part, x, y, z);
    }

    /** The swing of a leg. Odd legs go against even ones. */
    private static float step(State s, int leg, float far) {
        return Mth.cos(s.walkAnimationPos * 0.6662f + (leg % 2 == 0 ? 0 : Mth.PI)) * far * Math.min(1, s.walkAnimationSpeed);
    }

    // ---- Slipworm: three lengths that bend against each other. ----
    static final class Worm extends EntityModel<State> {
        static final int[] HEAD = {0, 0, 4, 3, 4}, BODY = {0, 7, 4, 3, 5}, TAIL = {18, 0, 3, 2, 4};
        private final ModelPart head, body, tail;

        static LayerDefinition layer() {
            MeshDefinition mesh = new MeshDefinition();
            PartDefinition root = mesh.getRoot();
            root.addOrReplaceChild("head", box(HEAD, -2, -1.5f, -4), PartPose.offset(0, 22.5f, -2));
            root.addOrReplaceChild("body", box(BODY, -2, -1.5f, -2.5f), PartPose.offset(0, 22.5f, 0.5f));
            root.addOrReplaceChild("tail", box(TAIL, -1.5f, -1, 0), PartPose.offset(0, 23, 3));
            return LayerDefinition.create(mesh, 32, 16);
        }

        Worm(ModelPart root) {
            super(root);
            head = root.getChild("head");
            body = root.getChild("body");
            tail = root.getChild("tail");
        }

        @Override
        public void setupAnim(State s) {
            super.setupAnim(s);
            float go = Math.min(1, s.walkAnimationSpeed * 3), wave = Mth.sin(s.walkAnimationPos * 2.2f) * go;
            head.yRot = wave * 0.45f + s.yRot * Mth.DEG_TO_RAD * 0.5f;
            tail.yRot = -wave * 0.6f;
            body.zScale = 1 + 0.18f * Mth.cos(s.walkAnimationPos * 2.2f) * go;
            head.y -= Math.max(0, Mth.sin(s.ageInTicks * 0.05f)) * 0.6f;
        }
    }

    // ---- Potbelly: a pot with a spout for a nose, handles for ears, and four short legs. ----
    static final class Pot extends EntityModel<State> {
        static final int[] BELLY = {0, 0, 10, 8, 10}, RIM = {0, 18, 6, 2, 6}, LEG = {40, 0, 2, 4, 2}, SPOUT = {40, 6, 2, 2, 2}, HANDLE = {48, 0, 1, 3, 2};
        private final ModelPart body;
        private final ModelPart[] legs = new ModelPart[4];

        static LayerDefinition layer() {
            MeshDefinition mesh = new MeshDefinition();
            PartDefinition root = mesh.getRoot();
            CubeListBuilder pot = box(BELLY, -5, -8, -5);
            box(pot, RIM, -3, -10, -3);
            box(pot, SPOUT, -1, -6, -7);
            box(pot, HANDLE, -6, -7, -1);
            box(pot, HANDLE, 5, -7, -1);
            root.addOrReplaceChild("body", pot, PartPose.offset(0, 20, 0));
            for (int i = 0; i < 4; i++) root.addOrReplaceChild("leg" + i, box(LEG, -1, 0, -1), PartPose.offset(i % 2 == 0 ? -3 : 3, 20, i < 2 ? -3 : 3));
            return LayerDefinition.create(mesh, 64, 32);
        }

        Pot(ModelPart root) {
            super(root);
            body = root.getChild("body");
            for (int i = 0; i < 4; i++) legs[i] = root.getChild("leg" + i);
        }

        @Override
        public void setupAnim(State s) {
            super.setupAnim(s);
            for (int i = 0; i < 4; i++) legs[i].xRot = step(s, i < 2 ? i : i + 1, 0.9f);
            // It waddles.
            body.zRot = Mth.sin(s.walkAnimationPos * 0.6662f) * 0.07f * Math.min(1, s.walkAnimationSpeed);
            body.xRot = s.xRot * Mth.DEG_TO_RAD * 0.2f;
        }
    }

    // ---- Urnback: a low tortoise, an urn with a lid on its back, and what somebody has put on it. ----
    static final class Urn extends EntityModel<State> {
        static final int[] BODY = {0, 0, 12, 5, 16}, HEAD = {0, 21, 5, 4, 5}, LEG = {20, 21, 4, 5, 4}, TAIL = {36, 21, 2, 2, 3}, URN = {0, 30, 10, 9, 10}, NECK = {0, 49, 6, 2, 6},
                LID = {24, 49, 8, 1, 8}, CHEST = {40, 30, 3, 6, 6}, SADDLE = {0, 58, 8, 1, 4};
        private final ModelPart head, tail, saddle;
        private final ModelPart[] legs = new ModelPart[4], chests = new ModelPart[2];

        static LayerDefinition layer() {
            MeshDefinition mesh = new MeshDefinition();
            PartDefinition root = mesh.getRoot();
            CubeListBuilder shell = box(BODY, -6, 14, -8);
            box(shell, URN, -5, 5, -4);
            box(shell, NECK, -3, 3, -2);
            PartDefinition body = root.addOrReplaceChild("body", shell, PartPose.ZERO);
            body.addOrReplaceChild("saddle", box(SADDLE, -4, 1.95f, -1), PartPose.ZERO);
            body.addOrReplaceChild("lid", box(LID, -4, 2, -3), PartPose.ZERO);
            for (int i = 0; i < 2; i++) body.addOrReplaceChild("chest" + i, box(CHEST, i == 0 ? -8 : 5, 8, -2), PartPose.ZERO);
            root.addOrReplaceChild("head", box(HEAD, -2.5f, -2, -5), PartPose.offset(0, 15.5f, -8));
            root.addOrReplaceChild("tail", box(TAIL, -1, -1, 0), PartPose.offset(0, 16.5f, 8));
            for (int i = 0; i < 4; i++) root.addOrReplaceChild("leg" + i, box(LEG, -2, 0, -2), PartPose.offset(i % 2 == 0 ? -5 : 5, 19, i < 2 ? -6 : 6));
            return LayerDefinition.create(mesh, 64, 64);
        }

        Urn(ModelPart root) {
            super(root);
            ModelPart body = root.getChild("body");
            head = root.getChild("head");
            tail = root.getChild("tail");
            saddle = body.getChild("saddle");
            for (int i = 0; i < 4; i++) legs[i] = root.getChild("leg" + i);
            for (int i = 0; i < 2; i++) chests[i] = body.getChild("chest" + i);
        }

        @Override
        public void setupAnim(State s) {
            super.setupAnim(s);
            for (int i = 0; i < 4; i++) legs[i].xRot = step(s, i < 2 ? i : i + 1, 0.6f);
            head.yRot = Math.clamp(s.yRot, -35, 35) * Mth.DEG_TO_RAD;
            head.xRot = Math.clamp(s.xRot, -20, 25) * Mth.DEG_TO_RAD;
            head.z += Mth.sin(s.ageInTicks * 0.04f) * 0.4f;
            tail.yRot = Mth.sin(s.walkAnimationPos * 0.6662f) * 0.4f * Math.min(1, s.walkAnimationSpeed);
            for (ModelPart c : chests) c.visible = s.chest;
            saddle.visible = s.saddled;
        }
    }

    // ---- Clay pigeon: flat body, flat wings. ----
    static final class Bird extends EntityModel<State> {
        static final int[] BODY = {0, 0, 4, 2, 6}, HEAD = {0, 8, 3, 3, 3}, BEAK = {12, 8, 1, 1, 1}, WING = {0, 14, 6, 1, 4}, TAIL = {0, 19, 3, 1, 3}, LEG = {20, 0, 1, 2, 1};
        private final ModelPart all, head, right, left, tail, legs;

        static LayerDefinition layer() {
            MeshDefinition mesh = new MeshDefinition();
            PartDefinition all = mesh.getRoot().addOrReplaceChild("all", box(BODY, -2, -1, -3), PartPose.offset(0, 21, 0));
            CubeListBuilder face = box(HEAD, -1.5f, -3, -2.5f);
            all.addOrReplaceChild("head", box(face, BEAK, -0.5f, -1.5f, -3.5f), PartPose.offset(0, -0.5f, -3));
            all.addOrReplaceChild("right", box(WING, -6, -0.5f, -2), PartPose.offset(-2, -0.5f, 0));
            all.addOrReplaceChild("left", box(WING, 0, -0.5f, -2).mirror(), PartPose.offset(2, -0.5f, 0));
            all.addOrReplaceChild("tail", box(TAIL, -1.5f, -0.5f, 0), PartPose.offset(0, -0.5f, 3));
            CubeListBuilder feet = box(LEG, -1.5f, 0, 0);
            all.addOrReplaceChild("legs", box(feet, LEG, 0.5f, 0, 0), PartPose.offset(0, 1, 0));
            return LayerDefinition.create(mesh, 32, 32);
        }

        Bird(ModelPart root) {
            super(root);
            all = root.getChild("all");
            head = all.getChild("head");
            right = all.getChild("right");
            left = all.getChild("left");
            tail = all.getChild("tail");
            legs = all.getChild("legs");
        }

        @Override
        public void setupAnim(State s) {
            super.setupAnim(s);
            head.yRot = s.yRot * Mth.DEG_TO_RAD;
            head.xRot = s.xRot * Mth.DEG_TO_RAD;
            // Folded, the wings lie down along its sides. Out, they beat.
            float beat = Mth.sin(s.ageInTicks * 1.3f) * 0.75f, folded = 1.25f;
            right.zRot = Mth.lerp(s.flap, -folded, beat);
            left.zRot = -right.zRot;
            tail.xRot = Mth.lerp(s.flap, 0.15f, -0.25f);
            legs.xRot = s.flap * 0.9f;
            all.xRot = -s.flap * 0.15f;
            if (s.flap < 0.1f) head.y += Mth.sin(s.ageInTicks * 0.3f) > 0.9f ? 1 : 0;
        }
    }

    // ---- Marsh hound: a lean body on long legs, the head low. ----
    static final class Hound extends EntityModel<State> {
        static final int[] BODY = {0, 0, 5, 5, 10}, HEAD = {30, 0, 5, 5, 5}, SNOUT = {50, 0, 3, 3, 3}, EAR = {50, 6, 2, 2, 1}, LEG = {0, 15, 2, 9, 2}, TAIL = {8, 15, 2, 2, 6};
        private final ModelPart head, tail, body;
        private final ModelPart[] legs = new ModelPart[4];

        static LayerDefinition layer() {
            MeshDefinition mesh = new MeshDefinition();
            PartDefinition root = mesh.getRoot();
            root.addOrReplaceChild("body", box(BODY, -2.5f, -2.5f, -5), PartPose.offset(0, 12.5f, 0));
            CubeListBuilder face = box(HEAD, -2.5f, -3, -5);
            box(face, SNOUT, -1.5f, -1, -8);
            box(face, EAR, -2.5f, -5, -2);
            box(face, EAR, 0.5f, -5, -2);
            root.addOrReplaceChild("head", face, PartPose.offset(0, 11, -4.5f));
            root.addOrReplaceChild("tail", box(TAIL, -1, -1, 0), PartPose.offsetAndRotation(0, 11.5f, 5, -0.9f, 0, 0));
            for (int i = 0; i < 4; i++) root.addOrReplaceChild("leg" + i, box(LEG, -1, 0, -1), PartPose.offset(i % 2 == 0 ? -1.5f : 1.5f, 15, i < 2 ? -3.5f : 3.5f));
            return LayerDefinition.create(mesh, 64, 32);
        }

        Hound(ModelPart root) {
            super(root);
            body = root.getChild("body");
            head = root.getChild("head");
            tail = root.getChild("tail");
            for (int i = 0; i < 4; i++) legs[i] = root.getChild("leg" + i);
        }

        @Override
        public void setupAnim(State s) {
            super.setupAnim(s);
            for (int i = 0; i < 4; i++) legs[i].xRot = step(s, i < 2 ? i : i + 1, 1.1f);
            head.yRot = Math.clamp(s.yRot, -60, 60) * Mth.DEG_TO_RAD;
            head.xRot = Math.clamp(s.xRot, -30, 40) * Mth.DEG_TO_RAD + 0.15f;
            tail.yRot = Mth.sin(s.ageInTicks * 0.12f) * 0.25f;
            tail.xRot += Math.min(1, s.walkAnimationSpeed) * 0.6f;
            body.xRot = Mth.sin(s.walkAnimationPos * 0.6662f) * 0.03f;
        }
    }

    // ---- Wild lump: a heap with the start of a head and one arm. ----
    static final class Lump extends EntityModel<State> {
        static final int[] BASE = {0, 0, 12, 5, 12}, TOP = {0, 17, 8, 4, 8}, HEAD = {32, 17, 5, 4, 5}, ARM = {52, 17, 2, 5, 2};
        private final ModelPart all, top, head, arm;

        static LayerDefinition layer() {
            MeshDefinition mesh = new MeshDefinition();
            PartDefinition all = mesh.getRoot().addOrReplaceChild("all", box(BASE, -6, -5, -6), PartPose.offset(0, 24, 0));
            PartDefinition top = all.addOrReplaceChild("top", box(TOP, -4, -4, -4), PartPose.offset(0, -5, 0));
            top.addOrReplaceChild("head", box(HEAD, -2.5f, -4, -2.5f), PartPose.offsetAndRotation(0.5f, -3, -1, 0, 0, 0.18f));
            top.addOrReplaceChild("arm", box(ARM, 0, 0, -1), PartPose.offsetAndRotation(4, -3, 0, 0, 0, -0.5f));
            return LayerDefinition.create(mesh, 64, 32);
        }

        Lump(ModelPart root) {
            super(root);
            all = root.getChild("all");
            top = all.getChild("top");
            head = top.getChild("head");
            arm = top.getChild("arm");
        }

        @Override
        public void setupAnim(State s) {
            super.setupAnim(s);
            float go = Math.min(1, s.walkAnimationSpeed * 4), pulse = Mth.sin(s.walkAnimationPos * 2.5f) * go, breath = Mth.sin(s.ageInTicks * 0.08f);
            // It heaves itself along, and breathes when it lies still.
            all.yScale = 1 + 0.12f * pulse + 0.03f * breath;
            all.xScale = all.zScale = 1 - 0.07f * pulse - 0.015f * breath;
            head.yRot = s.yRot * Mth.DEG_TO_RAD * 0.6f;
            head.xRot = s.xRot * Mth.DEG_TO_RAD * 0.4f;
            arm.zRot += breath * 0.12f;
            // By a fire it sits up, as if it might still become someone.
            if (s.warm) {
                top.yScale = 1.35f;
                head.y -= 1;
                arm.zRot -= 1.1f;
            }
        }
    }

    // ---- Sherdling: a slab for a body, a piece of a pot for a head, and long blades for arms. In a heap, all of it lies on the ground. ----
    static final class Shard extends EntityModel<State> {
        static final int[] TORSO = {0, 0, 6, 9, 3}, HEAD = {18, 0, 4, 5, 4}, ARM = {34, 0, 2, 11, 2}, LEG = {42, 0, 2, 8, 2}, SPIKE = {50, 0, 1, 5, 1};
        private final ModelPart torso, head;
        private final ModelPart[] arms = new ModelPart[2], legs = new ModelPart[2], spikes = new ModelPart[2];

        static LayerDefinition layer() {
            MeshDefinition mesh = new MeshDefinition();
            PartDefinition root = mesh.getRoot();
            PartDefinition torso = root.addOrReplaceChild("torso", box(TORSO, -3, -9, -1.5f), PartPose.offsetAndRotation(0, 16, 0, 0.12f, 0, 0.06f));
            for (int i = 0; i < 2; i++) torso.addOrReplaceChild("spike" + i, box(SPIKE, -0.5f, -5, -0.5f), PartPose.offsetAndRotation(i == 0 ? -2 : 1.5f, -8, 1, -0.5f, 0, i == 0 ? -0.5f : 0.4f));
            root.addOrReplaceChild("head", box(HEAD, -2, -5, -2), PartPose.offsetAndRotation(0.3f, 7, -0.6f, 0, 0, -0.14f));
            for (int i = 0; i < 2; i++) {
                root.addOrReplaceChild("arm" + i, box(ARM, -1, 0, -1), PartPose.offset(i == 0 ? -4 : 4, 7.5f, -0.5f));
                root.addOrReplaceChild("leg" + i, box(LEG, -1, 0, -1), PartPose.offset(i == 0 ? -1.6f : 1.6f, 16, 0.4f));
            }
            return LayerDefinition.create(mesh, 64, 16);
        }

        Shard(ModelPart root) {
            super(root);
            torso = root.getChild("torso");
            head = root.getChild("head");
            for (int i = 0; i < 2; i++) {
                arms[i] = root.getChild("arm" + i);
                legs[i] = root.getChild("leg" + i);
                spikes[i] = torso.getChild("spike" + i);
            }
        }

        @Override
        public void setupAnim(State s) {
            super.setupAnim(s);
            if (s.heap) {
                // Everything where it fell.
                torso.setPos(0, 22.5f, 1);
                torso.setRotation(Mth.HALF_PI, 0, 0.3f);
                head.setPos(-4.5f, 24, -3);
                head.setRotation(0.2f, 0.9f, 0);
                for (int i = 0; i < 2; i++) {
                    arms[i].setPos(i == 0 ? -6 : 5, 23, i == 0 ? 3 : -4);
                    arms[i].setRotation(Mth.HALF_PI, i == 0 ? 0.7f : -1.9f, 0);
                    legs[i].setPos(i == 0 ? 2 : -1, 23, i == 0 ? 6 : -6);
                    legs[i].setRotation(Mth.HALF_PI, i == 0 ? 2.2f : 0.4f, 0);
                }
                return;
            }
            float go = Math.min(1, s.walkAnimationSpeed);
            for (int i = 0; i < 2; i++) {
                legs[i].xRot = step(s, i, 1.0f);
                arms[i].xRot = -0.25f - step(s, i, 0.7f) - go * 0.5f;
                arms[i].zRot = (i == 0 ? 1 : -1) * (0.12f + 0.04f * Mth.sin(s.ageInTicks * 0.09f + i));
            }
            head.yRot = s.yRot * Mth.DEG_TO_RAD;
            head.xRot = s.xRot * Mth.DEG_TO_RAD;
            // It never quite holds together.
            head.y += Mth.sin(s.ageInTicks * 0.13f) * 0.35f;
            torso.zRot += Mth.sin(s.ageInTicks * 0.07f) * 0.03f;
        }
    }

    // ---- Glaze beetle: a domed shell over a small head, on six legs. ----
    static final class Beetle extends EntityModel<State> {
        static final int[] SHELL = {0, 0, 6, 3, 7}, HEAD = {0, 10, 4, 2, 3}, LEG = {0, 15, 3, 1, 1}, FEELER = {8, 15, 1, 1, 2};
        private final ModelPart all, head;
        private final ModelPart[] legs = new ModelPart[6];

        static LayerDefinition layer() {
            MeshDefinition mesh = new MeshDefinition();
            PartDefinition all = mesh.getRoot().addOrReplaceChild("all", box(SHELL, -3, -3, -3), PartPose.offset(0, 23, 0));
            CubeListBuilder face = box(HEAD, -2, -1, -3);
            box(face, FEELER, -2, -1.5f, -5);
            box(face, FEELER, 1, -1.5f, -5);
            all.addOrReplaceChild("head", face, PartPose.offset(0, -1, -3));
            for (int i = 0; i < 6; i++) {
                boolean right = i % 2 == 0;
                all.addOrReplaceChild("leg" + i, right ? box(LEG, -3, 0, -0.5f) : box(LEG, 0, 0, -0.5f).mirror(), PartPose.offsetAndRotation(right ? -2.5f : 2.5f, -0.6f, -2 + i / 2 * 2.2f, 0, 0, right ? -0.5f : 0.5f));
            }
            return LayerDefinition.create(mesh, 32, 32);
        }

        Beetle(ModelPart root) {
            super(root);
            all = root.getChild("all");
            head = all.getChild("head");
            for (int i = 0; i < 6; i++) legs[i] = all.getChild("leg" + i);
        }

        @Override
        public void setupAnim(State s) {
            super.setupAnim(s);
            float go = Math.min(1, s.walkAnimationSpeed * 2);
            // Three legs go forward while the other three go back.
            for (int i = 0; i < 6; i++) legs[i].yRot = Mth.cos(s.walkAnimationPos * 1.6f + ((i + i / 2) % 2 == 0 ? 0 : Mth.PI)) * 0.5f * go * (i % 2 == 0 ? 1 : -1) + (i / 2 - 1) * (i % 2 == 0 ? -0.35f : 0.35f);
            head.yRot = Math.clamp(s.yRot, -30, 30) * Mth.DEG_TO_RAD;
            // At glaze its head is down and its back up, and it nods as it feeds.
            if (s.feeds) {
                all.xRot = 0.22f;
                head.xRot = 0.35f + Mth.sin(s.ageInTicks * 0.5f) * 0.15f;
            }
        }
    }

    // ---- Kiln moth: a thin body between two flat wings as wide as it is long. ----
    static final class Moth extends EntityModel<State> {
        static final int[] BODY = {0, 0, 2, 2, 5}, HEAD = {0, 8, 3, 2, 2}, WING = {0, 13, 6, 1, 5}, FEELER = {16, 0, 1, 2, 1};
        private final ModelPart all, right, left;

        static LayerDefinition layer() {
            MeshDefinition mesh = new MeshDefinition();
            PartDefinition all = mesh.getRoot().addOrReplaceChild("all", box(BODY, -1, -1, -2.5f), PartPose.offset(0, 22.5f, 0));
            CubeListBuilder face = box(HEAD, -1.5f, -1, -2);
            box(face, FEELER, -1.5f, -3, -1.5f);
            box(face, FEELER, 0.5f, -3, -1.5f);
            all.addOrReplaceChild("head", face, PartPose.offset(0, 0, -2.5f));
            all.addOrReplaceChild("right", box(WING, -6, -0.5f, -2.5f), PartPose.offset(-1, -0.6f, 0.5f));
            all.addOrReplaceChild("left", box(WING, 0, -0.5f, -2.5f).mirror(), PartPose.offset(1, -0.6f, 0.5f));
            return LayerDefinition.create(mesh, 32, 32);
        }

        Moth(ModelPart root) {
            super(root);
            all = root.getChild("all");
            right = all.getChild("right");
            left = all.getChild("left");
        }

        @Override
        public void setupAnim(State s) {
            super.setupAnim(s);
            // Sitting, the wings lie flat and open a little now and then. Flying, they beat fast.
            float beat = Mth.sin(s.ageInTicks * 1.9f) * 0.9f, still = Math.max(0, Mth.sin(s.ageInTicks * 0.11f + s.id)) * 0.35f - 0.1f;
            right.zRot = Mth.lerp(s.flap, still, beat);
            left.zRot = -right.zRot;
            all.xRot = -s.flap * 0.3f;
            all.y += s.flap * Mth.sin(s.ageInTicks * 0.9f) * 0.6f;
        }
    }

    // ---- Sherd crab: a flat body with two claws and six legs, and a broken cup on its back. The cup is open at the top. ----
    static final class Crab extends EntityModel<State> {
        static final int[] CUP = {0, 0, 6, 5, 6}, BODY = {0, 12, 5, 2, 4}, CLAW = {0, 19, 2, 2, 3}, LEG = {12, 19, 3, 1, 1}, EYE = {20, 12, 1, 2, 1};
        private final ModelPart all, cup;
        private final ModelPart[] legs = new ModelPart[6], claws = new ModelPart[2];

        static LayerDefinition layer() {
            MeshDefinition mesh = new MeshDefinition();
            CubeListBuilder flat = box(BODY, -2.5f, -2, -2);
            box(flat, EYE, -1.5f, -4, -2);
            box(flat, EYE, 0.5f, -4, -2);
            PartDefinition all = mesh.getRoot().addOrReplaceChild("all", flat, PartPose.offset(0, 23, -1));
            all.addOrReplaceChild("cup", box(CUP, -3, -5, -3), PartPose.offsetAndRotation(0, -1.2f, 2.5f, -0.25f, 0, 0.06f));
            for (int i = 0; i < 2; i++) all.addOrReplaceChild("claw" + i, box(CLAW, -1, -1, -3), PartPose.offsetAndRotation(i == 0 ? -3 : 3, -1, -1.5f, 0, i == 0 ? -0.3f : 0.3f, 0));
            for (int i = 0; i < 6; i++) {
                boolean right = i % 2 == 0;
                all.addOrReplaceChild("leg" + i, right ? box(LEG, -3, 0, -0.5f) : box(LEG, 0, 0, -0.5f).mirror(), PartPose.offsetAndRotation(right ? -2.3f : 2.3f, -0.8f, -0.6f + i / 2 * 1.3f, 0, 0, right ? -0.55f : 0.55f));
            }
            return LayerDefinition.create(mesh, 32, 32);
        }

        Crab(ModelPart root) {
            super(root);
            all = root.getChild("all");
            cup = all.getChild("cup");
            for (int i = 0; i < 6; i++) legs[i] = all.getChild("leg" + i);
            for (int i = 0; i < 2; i++) claws[i] = all.getChild("claw" + i);
        }

        @Override
        public void setupAnim(State s) {
            super.setupAnim(s);
            float go = Math.min(1, s.walkAnimationSpeed * 2);
            for (int i = 0; i < 6; i++) legs[i].zRot += Mth.cos(s.walkAnimationPos * 1.8f + ((i + i / 2) % 2 == 0 ? 0 : Mth.PI)) * 0.4f * go;
            cup.zRot += Mth.sin(s.walkAnimationPos * 0.9f) * 0.08f * go;
            for (int i = 0; i < 2; i++) {
                // The claws are up a little, and go at the shards it holds.
                claws[i].xRot = -0.2f + (s.grinds ? Mth.sin(s.ageInTicks * 1.4f + i * 1.6f) * 0.45f : Mth.sin(s.ageInTicks * 0.07f + i) * 0.06f);
                if (s.grinds) claws[i].yRot = i == 0 ? -0.75f : 0.75f;
            }
        }
    }

    // ---- Lurking jar: a pot in two halves, as wide and as high as the game's own. The upper half is a lid that opens on a row of teeth. ----
    static final class Jar extends EntityModel<State> {
        static final int[] LOWER = {0, 0, 14, 11, 14}, UPPER = {0, 25, 14, 5, 14}, NECK = {0, 44, 6, 1, 6}, RIM = {24, 44, 8, 3, 8}, TOOTH = {0, 56, 1, 2, 1};
        private final ModelPart all, lid;

        static LayerDefinition layer() {
            MeshDefinition mesh = new MeshDefinition();
            CubeListBuilder lower = box(LOWER, -7, -11, -7);
            // Teeth along the front and a little way down the sides. Shut, they are inside the upper half.
            for (int i = 0; i < 6; i++) box(lower, TOOTH, -6 + i * 2.2f, -13, -6.5f);
            for (int i = 0; i < 2; i++) {
                box(lower, TOOTH, -6.5f, -13, -4 + i * 2.5f);
                box(lower, TOOTH, 5.5f, -13, -4 + i * 2.5f);
            }
            PartDefinition all = mesh.getRoot().addOrReplaceChild("all", lower, PartPose.offset(0, 24, 0));
            CubeListBuilder upper = box(UPPER, -7, -5, -14);
            box(upper, NECK, -3, -6, -10);
            box(upper, RIM, -4, -9, -11);
            all.addOrReplaceChild("lid", upper, PartPose.offset(0, -11, 7));
            return LayerDefinition.create(mesh, 64, 64);
        }

        Jar(ModelPart root) {
            super(root);
            all = root.getChild("all");
            lid = all.getChild("lid");
        }

        @Override
        public void setupAnim(State s) {
            super.setupAnim(s);
            if (s.awake) {
                lid.xRot = -0.45f - 0.3f * Mth.sin(s.ageInTicks * 0.7f);
                // It lands heavily.
                float go = Math.min(1, s.walkAnimationSpeed * 2);
                all.yScale = 1 + 0.06f * Mth.sin(s.ageInTicks * 0.9f) * go;
                return;
            }
            // Asleep it is a jar. Every eight seconds or so the lid lifts by a hair, for those who look.
            float t = (s.ageInTicks + s.id * 37) % 160;
            lid.xRot = t < 8 ? -0.07f * Mth.sin(t / 8 * Mth.PI) : 0;
        }
    }

    /** What shows through a baked one: a dull glow while it is hot, and cracks of light when water has crazed it. */
    private static final class Glow<M extends EntityModel<State>> extends RenderLayer<State, M> {
        private final Identifier hot, cracks;

        Glow(RenderLayerParent<State, M> parent, String name) {
            super(parent);
            hot = MiniContent.id("textures/entity/beast/" + name + "_hot.png");
            cracks = MiniContent.id("textures/entity/beast/" + name + "_cracks.png");
        }

        @Override
        public void submit(PoseStack pose, SubmitNodeCollector to, int light, State s, float yRot, float xRot) {
            if (!s.crazed && !s.hot) return;
            to.order(1).submitModel(getParentModel(), s, pose, RenderTypes.eyes(s.crazed ? cracks : hot), light, OverlayTexture.NO_OVERLAY, s.outlineColor);
        }
    }

    /** One renderer for all of them: a model, a picture, and what the model is told. */
    /** One the fire has gone out of has a picture of its own, the grey of ash. This stops everything its drawing does by itself, each at a moment of its own. */
    static void still(LivingEntityRenderState state, int id) {
        state.ageInTicks = id * 13 % 97;
        state.walkAnimationSpeed = 0;
    }

    private static final class Renderer<T extends Mob, M extends EntityModel<State>> extends MobRenderer<T, State, M> {
        private final Function<State, String> picture;
        private final BiConsumer<T, State> tell;
        private final float size;

        Renderer(EntityRendererProvider.Context context, M model, float shadow, float size, String glows, Function<State, String> picture, BiConsumer<T, State> tell) {
            super(context, model, shadow);
            this.picture = picture;
            this.tell = tell;
            this.size = size;
            if (glows != null) addLayer(new Glow<>(this, glows));
        }

        @Override
        public State createRenderState() {
            return new State();
        }

        @Override
        public Identifier getTextureLocation(State state) {
            return MiniContent.id("textures/entity/beast/" + picture.apply(state) + (state.cold ? "_cold" : "") + ".png");
        }

        @Override
        public void extractRenderState(T mob, State state, float partial) {
            super.extractRenderState(mob, state, partial);
            tell.accept(mob, state);
            state.cold = Crazing.cold(mob);
            if (state.cold) still(state, mob.getId());
        }

        /** The young are the same, at half the size. */
        @Override
        protected void scale(State state, PoseStack pose) {
            float by = state.ageScale * size;
            pose.scale(by, by, by);
        }
    }

    private static <T extends Mob, M extends EntityModel<State>> void draw(String name, EntityType<T> type, Function<ModelPart, M> model, java.util.function.Supplier<LayerDefinition> layer, float shadow,
            Function<State, String> picture, BiConsumer<T, State> tell) {
        draw(name, type, model, layer, shadow, 1, false, picture, tell);
    }

    /** {@code size} is how many times as big as its model it is drawn. One that {@code glows} has two more pictures, for when it is hot and when it is crazed. */
    private static <T extends Mob, M extends EntityModel<State>> void draw(String name, EntityType<T> type, Function<ModelPart, M> model, java.util.function.Supplier<LayerDefinition> layer, float shadow,
            float size, boolean glows, Function<State, String> picture, BiConsumer<T, State> tell) {
        ModelLayerLocation where = new ModelLayerLocation(MiniContent.id(name), "main");
        ModelLayerRegistry.registerModelLayer(where, layer::get);
        EntityRendererProvider<T> renderer = context -> new Renderer<>(context, model.apply(context.bakeLayer(where)), shadow, size, glows ? name : null, picture, tell);
        Registry.register(BuiltInClientRegistries.ENTITY_RENDERER, MiniContent.id(name), renderer);
    }

    /** A baked one: the model of the soft one it was. */
    private static <T extends Mob, M extends EntityModel<State>> void baked(String name, EntityType<T> type, Function<ModelPart, M> model, java.util.function.Supplier<LayerDefinition> layer, float shadow, float size,
            BiConsumer<T, State> tell) {
        draw(name, type, model, layer, shadow, size, true, s -> name, (T m, State s) -> {
            s.hot = Crazing.hot(m);
            s.crazed = Crazing.crazed(m);
            tell.accept(m, s);
        });
    }

    static void register() {
        draw("slipworm", Beasts.SLIPWORM, Worm::new, Worm::layer, 0.2f, s -> "slipworm", (m, s) -> {});
        draw("potbelly", Beasts.POTBELLY, Pot::new, Pot::layer, 0.5f, s -> s.full ? "potbelly" : "potbelly_empty", (Potbelly m, State s) -> s.full = m.full());
        draw("urnback", Beasts.URNBACK, Urn::new, Urn::layer, 0.8f, s -> "urnback", (Urnback m, State s) -> {
            s.chest = m.hasChest();
            s.saddled = m.isSaddled();
        });
        draw("clay_pigeon", Beasts.PIGEON, Bird::new, Bird::layer, 0.25f, s -> "clay_pigeon", (ClayPigeon m, State s) -> s.flap = m.flap);
        draw("marsh_hound", Beasts.HOUND, Hound::new, Hound::layer, 0.4f, s -> "marsh_hound", (m, s) -> {});
        draw("wild_lump", Beasts.LUMP, Lump::new, Lump::layer, 0.5f, s -> "wild_lump", (WildLump m, State s) -> s.warm = m.warm());
        baked("crackhound", Beasts.CRACKHOUND, Hound::new, Hound::layer, 0.4f, 1, (m, s) -> {});
        baked("steamer", Beasts.STEAMER, Pot::new, Pot::layer, 0.5f, 1, (m, s) -> {});
        baked("kiln_ox", Beasts.KILN_OX, Urn::new, Urn::layer, 0.8f, 1, (m, s) -> {});
        baked("gargoyle", Beasts.GARGOYLE, Bird::new, Bird::layer, 0.6f, GARGOYLE, (Gargoyle m, State s) -> s.flap = m.flap);
        draw("sherdling", Beasts.SHERDLING, Shard::new, Shard::layer, 0.3f, s -> "sherdling", (Sherdling m, State s) -> s.heap = m.heap());
        draw("glaze_beetle", Beasts.BEETLE, Beetle::new, Beetle::layer, 0.3f, s -> "glaze_beetle_" + s.shell, (GlazeBeetle m, State s) -> {
            s.shell = m.shell().key;
            s.feeds = m.feeds();
        });
        draw("kiln_moth", Beasts.MOTH, Moth::new, Moth::layer, 0.15f, s -> "kiln_moth", (KilnMoth m, State s) -> {
            s.flap = m.flap;
            s.id = m.getId();
        });
        draw("sherd_crab", Beasts.CRAB, Crab::new, Crab::layer, 0.3f, s -> "sherd_crab", (SherdCrab m, State s) -> s.grinds = m.grinding());
        draw("lurking_jar", Beasts.JAR, Jar::new, Jar::layer, 0, s -> "lurking_jar", (LurkingJar m, State s) -> {
            s.awake = m.awake();
            s.id = m.getId();
        });
        EntityRendererProvider<Steam> steam = NoopRenderer::new;
        Registry.register(BuiltInClientRegistries.ENTITY_RENDERER, MiniContent.id("steam"), steam);
    }
}

package dev.clayfolk.client.under;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.clayfolk.mini.MiniContent;
import dev.clayfolk.under.boss.Bosses;
import dev.clayfolk.under.boss.BottleKiln;
import dev.clayfolk.under.boss.Empress;
import dev.clayfolk.under.boss.GlazeRun;
import dev.clayfolk.under.boss.KilnKing;
import dev.clayfolk.under.boss.OldCrazing;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;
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
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;

/**
 * Draws Old Crazing, its head and each length of its body, the Bottle Kiln, the Empress of Kaolin with her likenesses, and the Kiln King with the glaze that runs from him. Where a box lies on its picture is written here as x, y, width,
 * height and depth, and {@code tools/underclay_beasts.py}, which paints the pictures, has the same numbers.
 * While one is up, light shows in its cracks. A heap is dark, and so is a kiln whose fire is out.
 */
final class BossRenderers {
    private BossRenderers() {}

    /** How many times as big as his model the Kiln King is drawn. His model is 42 high, so he stands five and a half blocks tall. */
    private static final float KING = 2.1f;

    static final class State extends LivingEntityRenderState {
        boolean heap;
        /** One of the King's own where his fire is out: a statue. */
        boolean cold;
        /** Each length rides the wave a little after the one before it. */
        float wave;
        /** How far through a bite it is, from 0 to 1. */
        float bite;
        /** How far down the Empress is, from 0 standing to 1 kneeling. */
        float down;
        /** The Kiln King: which part of his fight it is, how far his cracks have spread, how far he has slumped, and how far his arms are up. */
        int part, cracks;
        float slump, lift;
    }

    private static CubeListBuilder box(int[] part, float x, float y, float z) {
        return CubeListBuilder.create().texOffs(part[0], part[1]).addBox(x, y, z, part[2], part[3], part[4]);
    }

    // ---- The head: a skull of shards with a jaw that works, two blades behind, and a neck. ----
    static final class Head extends EntityModel<State> {
        static final int[] SKULL = {0, 0, 12, 10, 12}, JAW = {0, 22, 10, 3, 10}, NECK = {0, 35, 8, 8, 8}, HORN = {48, 0, 2, 7, 2}, TOOTH = {56, 0, 1, 2, 1};
        private final ModelPart head, jaw, neck;

        static LayerDefinition layer() {
            MeshDefinition mesh = new MeshDefinition();
            PartDefinition root = mesh.getRoot();
            PartDefinition head = root.addOrReplaceChild("head", box(SKULL, -6, -10, -9), PartPose.offset(0, 12, 0));
            head.addOrReplaceChild("jaw", box(JAW, -5, 0, -10), PartPose.offset(0, 0.5f, 2));
            for (int i = 0; i < 2; i++) {
                head.addOrReplaceChild("horn" + i, box(HORN, -1, -7, -1), PartPose.offsetAndRotation(i == 0 ? -4 : 4, -9, 1, -0.7f, 0, i == 0 ? -0.3f : 0.3f));
                head.addOrReplaceChild("tooth" + i, box(TOOTH, -0.5f, 0, -0.5f), PartPose.offset(i == 0 ? -4 : 4, 0, -8));
            }
            root.addOrReplaceChild("neck", box(NECK, -4, -4, 0), PartPose.offset(0, 17, 2));
            return LayerDefinition.create(mesh, 64, 64);
        }

        Head(ModelPart root) {
            super(root);
            head = root.getChild("head");
            jaw = head.getChild("jaw");
            neck = root.getChild("neck");
        }

        @Override
        public void setupAnim(State s) {
            super.setupAnim(s);
            neck.visible = !s.heap;
            if (s.heap) {
                // On its side on the ground, with its mouth open.
                head.setPos(0, 19, 2);
                head.setRotation(0.1f, 0.4f, 1.15f);
                jaw.xRot = 0.8f;
                return;
            }
            head.yRot = s.yRot * Mth.DEG_TO_RAD;
            head.xRot = s.xRot * Mth.DEG_TO_RAD;
            head.y += Mth.sin(s.ageInTicks * 0.1f) * 1.2f;
            neck.y += Mth.sin(s.ageInTicks * 0.1f - 0.6f) * 0.8f;
            // It snaps when it strikes, and gapes as it breathes.
            jaw.xRot = 0.18f + 0.12f * Mth.sin(s.ageInTicks * 0.07f) + 0.7f * Mth.sin(s.bite * Mth.PI);
        }
    }

    // ---- One length of body: a block of shards with two blades on its back. ----
    static final class Length extends EntityModel<State> {
        static final int[] BODY = {0, 0, 14, 12, 14}, BLADE = {56, 0, 2, 6, 2};
        private final ModelPart body;
        private final ModelPart[] blades = new ModelPart[2];

        static LayerDefinition layer() {
            MeshDefinition mesh = new MeshDefinition();
            PartDefinition body = mesh.getRoot().addOrReplaceChild("body", box(BODY, -7, -12, -7), PartPose.offset(0, 23, 0));
            for (int i = 0; i < 2; i++) body.addOrReplaceChild("blade" + i, box(BLADE, -1, -6, -1), PartPose.offsetAndRotation(i == 0 ? -3 : 3, -11.5f, i == 0 ? -2 : 3, -0.4f, 0, i == 0 ? -0.25f : 0.3f));
            return LayerDefinition.create(mesh, 64, 32);
        }

        Length(ModelPart root) {
            super(root);
            body = root.getChild("body");
            for (int i = 0; i < 2; i++) blades[i] = body.getChild("blade" + i);
        }

        @Override
        public void setupAnim(State s) {
            super.setupAnim(s);
            if (s.heap) {
                // What is left of it: low, askew, its blades fallen flat.
                body.y = 24;
                body.yScale = 0.4f;
                body.xScale = body.zScale = 1.12f;
                body.setRotation(0, 0.5f, 0);
                for (int i = 0; i < 2; i++) blades[i].zRot = i == 0 ? -1.5f : 1.5f;
                return;
            }
            body.y += Mth.sin(s.ageInTicks * 0.1f - s.wave) * 1.5f - 1.5f;
            body.zRot = Mth.sin(s.ageInTicks * 0.1f - s.wave) * 0.06f;
        }
    }

    // ---- The Bottle Kiln: a round belly of brick on four legs, drawn in to a neck, with a fire door in front. ----
    static final class Kiln extends EntityModel<State> {
        static final int[] BELLY = {0, 0, 24, 16, 24}, SHOULDER = {0, 40, 16, 8, 16}, NECK = {96, 0, 8, 12, 8}, LEG = {96, 20, 5, 10, 5};
        private final ModelPart body;
        private final ModelPart[] legs = new ModelPart[4];

        static LayerDefinition layer() {
            MeshDefinition mesh = new MeshDefinition();
            PartDefinition root = mesh.getRoot();
            PartDefinition body = root.addOrReplaceChild("body", box(BELLY, -12, -16, -12), PartPose.offset(0, 14, 0));
            body.addOrReplaceChild("shoulder", box(SHOULDER, -8, -8, -8), PartPose.offset(0, -16, 0));
            body.addOrReplaceChild("neck", box(NECK, -4, -12, -4), PartPose.offset(0, -24, 0));
            for (int i = 0; i < 4; i++) root.addOrReplaceChild("leg" + i, box(LEG, -2.5f, 0, -2.5f), PartPose.offset(i % 2 == 0 ? -8 : 8, 14, i < 2 ? -8 : 8));
            return LayerDefinition.create(mesh, 128, 64);
        }

        Kiln(ModelPart root) {
            super(root);
            body = root.getChild("body");
            for (int i = 0; i < 4; i++) legs[i] = root.getChild("leg" + i);
        }

        @Override
        public void setupAnim(State s) {
            super.setupAnim(s);
            float go = Math.min(1, s.walkAnimationSpeed);
            for (int i = 0; i < 4; i++) legs[i].xRot = Mth.cos(s.walkAnimationPos * 0.5f + (i == 0 || i == 3 ? 0 : Mth.PI)) * 0.6f * go;
            // It rocks as it walks, and heaves when it tramples.
            body.zRot = Mth.sin(s.walkAnimationPos * 0.5f) * 0.05f * go;
            body.xRot = Mth.sin(s.bite * Mth.PI) * 0.35f;
            body.y += Mth.sin(s.ageInTicks * 0.08f) * 0.4f;
        }
    }

    // ---- The Empress: a figure of porcelain in a bell of a skirt, a blade in one hand and a plate on the other shoulder. ----
    static final class Lady extends EntityModel<State> {
        static final int[] LOWER = {0, 0, 12, 10, 12}, UPPER = {48, 0, 8, 6, 8}, HEM = {0, 22, 14, 2, 14}, BODY = {56, 14, 6, 8, 4}, HEAD = {0, 38, 6, 6, 6}, BUN = {24, 38, 4, 3, 4}, TIARA = {40, 38, 6, 2, 1},
                ARM = {80, 0, 2, 10, 2}, GUARD = {80, 12, 3, 1, 3}, PLATE = {76, 16, 4, 2, 4}, BLADE = {56, 26, 1, 16, 1};
        private final ModelPart skirt, upper, head, sword, other;
        private final boolean mirror;

        private static CubeListBuilder and(CubeListBuilder to, int[] part, float x, float y, float z) {
            return to.texOffs(part[0], part[1]).addBox(x, y, z, part[2], part[3], part[4]);
        }

        /** She holds the blade in her right hand. In a mirror it is the left. */
        static LayerDefinition layer(boolean mirror) {
            MeshDefinition mesh = new MeshDefinition();
            PartDefinition root = mesh.getRoot();
            // The skirt stands on the ground: a bell, narrow at the waist, with a hem that stands out.
            root.addOrReplaceChild("skirt", and(and(box(LOWER, -6, -10, -6), HEM, -7, -2, -7), UPPER, -4, -16, -4), PartPose.offset(0, 24, 0));
            PartDefinition upper = root.addOrReplaceChild("upper", box(BODY, -3, -8, -2), PartPose.offset(0, 8, 0));
            // Hair in a knot, set back, and a tiara that stands up over her brow.
            upper.addOrReplaceChild("head", and(and(box(HEAD, -3, -6, -3), BUN, -2, -9, -1), TIARA, -3, -8, -3.5f), PartPose.offset(0, -8, 0));
            int side = mirror ? 1 : -1;
            PartDefinition sword = upper.addOrReplaceChild("sword", box(ARM, -1, -1, -1), PartPose.offset(side * 4, -7, 0));
            sword.addOrReplaceChild("blade", and(box(GUARD, -1.5f, -0.5f, -1.5f), BLADE, -0.5f, 0.5f, -0.5f), PartPose.offset(0, 9, 0));
            upper.addOrReplaceChild("other", and(box(ARM, -1, -1, -1), PLATE, -2, -2.5f, -2), PartPose.offset(-side * 4, -7, 0));
            return LayerDefinition.create(mesh, 96, 64);
        }

        Lady(ModelPart root, boolean mirror) {
            super(root);
            this.mirror = mirror;
            skirt = root.getChild("skirt");
            upper = root.getChild("upper");
            head = upper.getChild("head");
            sword = upper.getChild("sword");
            other = upper.getChild("other");
        }

        @Override
        public void setupAnim(State s) {
            super.setupAnim(s);
            float go = Math.min(1, s.walkAnimationSpeed), down = s.down, side = mirror ? 1 : -1;
            float thrust = Mth.sin(s.bite * Mth.PI);
            head.yRot = s.yRot * Mth.DEG_TO_RAD * (1 - down);
            head.xRot = s.xRot * Mth.DEG_TO_RAD * (1 - down) + down * 0.45f;
            // She glides: the bell of the skirt sways, and she leans into her step and into a thrust.
            skirt.zRot = Mth.sin(s.walkAnimationPos * 0.5f) * 0.04f * go;
            // Kneeling, the skirt sinks, and she bows over the blade, whose point is on the ground.
            skirt.yScale = 1 - down * 0.3f;
            upper.y += down * 4.8f + Mth.sin(s.ageInTicks * 0.07f) * 0.2f;
            upper.xRot = 0.03f + go * 0.1f + thrust * 0.25f * (1 - down) + down * 0.35f;
            upper.yRot = (side * -0.25f + side * thrust * 0.3f) * (1 - down);
            // On guard the blade points at whoever stands before her.
            sword.xRot = Mth.lerp(down, -1.2f - thrust * 0.35f + Mth.sin(s.ageInTicks * 0.09f) * 0.04f, -0.35f);
            sword.zRot = side * -0.1f * (1 - down);
            other.xRot = Mth.lerp(down, 0.35f, -0.2f);
            other.zRot = side * -0.45f * (1 - down);
        }
    }

    // ---- The Kiln King: a broad figure of baked clay, crowned, on two thick legs. ----
    static final class King extends EntityModel<State> {
        static final int[] TORSO = {0, 0, 16, 14, 9}, HEAD = {52, 0, 10, 9, 9}, BAND = {0, 24, 12, 3, 11}, TINE = {48, 24, 2, 5, 2}, ARM = {60, 24, 5, 16, 5}, LEG = {84, 24, 6, 12, 6}, PAD = {0, 40, 7, 4, 7};
        private final ModelPart body, head, right, left;
        private final ModelPart[] legs = new ModelPart[2];

        static LayerDefinition layer() {
            MeshDefinition mesh = new MeshDefinition();
            PartDefinition root = mesh.getRoot();
            // Everything above the hips hangs on the body, so that it leans as one when he slumps.
            PartDefinition body = root.addOrReplaceChild("body", box(TORSO, -8, -14, -4.5f), PartPose.offset(0, 12, 0));
            PartDefinition head = body.addOrReplaceChild("head", box(HEAD, -5, -9, -4.5f), PartPose.offset(0, -14, 0));
            // The crown: a band round his brow, with a point at each corner and a taller one in front.
            PartDefinition crown = head.addOrReplaceChild("crown", box(BAND, -6, -3, -5.5f), PartPose.offset(0, -8, 0));
            for (int i = 0; i < 4; i++) crown.addOrReplaceChild("tine" + i, box(TINE, -1, -5, -1), PartPose.offset(i % 2 == 0 ? -5 : 5, -2, i < 2 ? -4.5f : 4.5f));
            crown.addOrReplaceChild("tine4", box(TINE, -1, -5, -1), PartPose.offset(0, -4, -4.5f));
            for (int i = 0; i < 2; i++) {
                int side = i == 0 ? -1 : 1;
                PartDefinition arm = body.addOrReplaceChild(i == 0 ? "right" : "left", box(ARM, -2.5f, -2, -2.5f), PartPose.offset(side * 10.5f, -11, 0));
                arm.addOrReplaceChild("pad", box(PAD, -3.5f, -4, -3.5f), PartPose.offset(0, -0.5f, 0));
                root.addOrReplaceChild("leg" + i, box(LEG, -3, 0, -3), PartPose.offset(side * 4.5f, 12, 0));
            }
            return LayerDefinition.create(mesh, 128, 64);
        }

        King(ModelPart root) {
            super(root);
            body = root.getChild("body");
            head = body.getChild("head");
            right = body.getChild("right");
            left = body.getChild("left");
            for (int i = 0; i < 2; i++) legs[i] = root.getChild("leg" + i);
        }

        @Override
        public void setupAnim(State s) {
            super.setupAnim(s);
            float go = Math.min(1, s.walkAnimationSpeed), step = Mth.cos(s.walkAnimationPos * 0.33f), blow = Mth.sin(s.bite * Mth.PI), slump = s.slump, lift = s.lift;
            head.yRot = s.yRot * Mth.DEG_TO_RAD * 0.7f;
            head.xRot = s.xRot * Mth.DEG_TO_RAD * 0.7f + slump * 0.5f;
            legs[0].xRot = step * 0.5f * go;
            legs[1].xRot = -step * 0.5f * go;
            // He rocks from leg to leg as he walks. Slumped, he hangs forward and to one side, and his arms drag.
            body.zRot = Mth.sin(s.walkAnimationPos * 0.33f) * 0.05f * go + slump * 0.12f;
            body.xRot = slump * 0.42f + blow * 0.3f - lift * 0.25f;
            body.y += slump * 1.5f + Mth.sin(s.ageInTicks * 0.05f) * 0.3f;
            right.xRot = -step * 0.4f * go - blow * 1.9f + slump * 0.3f;
            left.xRot = step * 0.4f * go + slump * 0.2f;
            right.zRot = 0.12f + slump * 0.1f;
            left.zRot = -0.12f - slump * 0.25f;
            // Both arms go up over his head before he stamps.
            right.xRot = Mth.lerp(lift, right.xRot, -2.9f);
            left.xRot = Mth.lerp(lift, left.xRot, -2.9f);
        }
    }

    /** What is laid over the King: the cracks that spread while he is baked, the light in them once he is crazed, and the heat of him when he is overbaked. */
    private static final class KingLayer extends RenderLayer<State, King> {
        private final Identifier[] cracks = new Identifier[KilnKing.CRACKS];
        private final Identifier glow = MiniContent.id("textures/entity/beast/kiln_king_glow.png"), hot = MiniContent.id("textures/entity/beast/kiln_king_hot.png");

        KingLayer(RenderLayerParent<State, King> parent) {
            super(parent);
            for (int i = 0; i < cracks.length; i++) cracks[i] = MiniContent.id("textures/entity/beast/kiln_king_cracks_" + (i + 1) + ".png");
        }

        @Override
        public void submit(PoseStack pose, SubmitNodeCollector to, int light, State s, float yRot, float xRot) {
            if (s.part == KilnKing.BAKED) {
                if (s.cracks > 0) to.order(1).submitModel(getParentModel(), s, pose, RenderTypes.entityTranslucent(cracks[Math.min(s.cracks, cracks.length) - 1]), light, OverlayTexture.NO_OVERLAY, s.outlineColor);
                return;
            }
            to.order(1).submitModel(getParentModel(), s, pose, RenderTypes.eyes(glow), light, OverlayTexture.NO_OVERLAY, s.outlineColor);
            if (s.part == KilnKing.OVERBAKED) to.order(2).submitModel(getParentModel(), s, pose, RenderTypes.eyes(hot), light, OverlayTexture.NO_OVERLAY, s.outlineColor);
        }
    }

    // ---- Glaze on the floor: one flat sheet, which shines by itself. ----
    static final class Pool extends EntityModel<PoolState> {
        static final int[] SHEET = {0, 0, 40, 1, 40};

        static LayerDefinition layer() {
            MeshDefinition mesh = new MeshDefinition();
            mesh.getRoot().addOrReplaceChild("sheet", CubeListBuilder.create().texOffs(SHEET[0], SHEET[1]).addBox(-20, -1, -20, SHEET[2], SHEET[3], SHEET[4]), PartPose.ZERO);
            return LayerDefinition.create(mesh, 160, 48);
        }

        Pool(ModelPart root) {
            super(root, RenderTypes::entityTranslucentEmissive);
        }
    }

    static final class PoolState extends EntityRenderState {
        float there, turn;
    }

    private static final class PoolRenderer extends EntityRenderer<GlazeRun, PoolState> {
        private static final Identifier PICTURE = MiniContent.id("textures/entity/beast/glaze_run.png");
        private final Pool model;

        PoolRenderer(EntityRendererProvider.Context context, Pool model) {
            super(context);
            this.model = model;
        }

        @Override
        public PoolState createRenderState() {
            return new PoolState();
        }

        @Override
        public void extractRenderState(GlazeRun pool, PoolState state, float partial) {
            super.extractRenderState(pool, state, partial);
            state.there = pool.there(partial);
            state.turn = pool.getYRot();
        }

        @Override
        public void submit(PoolState state, PoseStack pose, SubmitNodeCollector to, CameraRenderState camera) {
            if (state.there <= 0) return;
            pose.pushPose();
            // It spreads from its middle, and fades as it goes dull.
            float wide = 0.4f + 0.6f * Math.min(1, state.there * 1.5f);
            pose.rotateDegrees(Axis.YP, state.turn);
            pose.scale(-wide, -1, wide);
            int shows = ARGB.color((int) (255 * Math.min(1, state.there * 1.2f)), 255, 255, 255);
            to.submitModel(model, state, pose, RenderTypes.entityTranslucentEmissive(PICTURE), 0xF000F0, OverlayTexture.NO_OVERLAY, shows, null, state.outlineColor);
            pose.popPose();
            super.submit(state, pose, to, camera);
        }
    }

    /** The light in the cracks. */
    private static final class Glow<M extends EntityModel<State>> extends RenderLayer<State, M> {
        private final Identifier glow;

        Glow(RenderLayerParent<State, M> parent, String name) {
            super(parent);
            glow = MiniContent.id("textures/entity/beast/" + name + "_glow.png");
        }

        @Override
        public void submit(PoseStack pose, SubmitNodeCollector to, int light, State s, float yRot, float xRot) {
            if (!s.heap && !s.cold) to.order(1).submitModel(getParentModel(), s, pose, RenderTypes.eyes(glow), light, OverlayTexture.NO_OVERLAY, s.outlineColor);
        }
    }

    private static final class Renderer<T extends Mob, M extends EntityModel<State>> extends MobRenderer<T, State, M> {
        /** Its picture, and the one of it as a statue where the King's fire is out. */
        private final Identifier picture, cold;
        private final BiConsumer<T, State> tell;
        private final float size;

        /** {@code glows} says whether there is a second picture of it, for the light in its cracks. */
        Renderer(EntityRendererProvider.Context context, M model, float shadow, float size, String picture, boolean glows, BiConsumer<T, State> tell) {
            super(context, model, shadow);
            this.size = size;
            this.picture = MiniContent.id("textures/entity/beast/" + picture + ".png");
            cold = MiniContent.id("textures/entity/beast/" + picture + "_cold.png");
            this.tell = tell;
            if (glows) addLayer(new Glow<>(this, picture));
        }

        @Override
        public State createRenderState() {
            return new State();
        }

        @Override
        public Identifier getTextureLocation(State state) {
            return state.cold ? cold : picture;
        }

        @Override
        public void extractRenderState(T mob, State state, float partial) {
            super.extractRenderState(mob, state, partial);
            state.bite = mob.getSwingAnimation(partial);
            tell.accept(mob, state);
            state.cold = dev.clayfolk.under.Crazing.cold(mob);
            if (state.cold) BeastRenderers.still(state, mob.getId());
        }

        @Override
        protected void scale(State state, PoseStack pose) {
            pose.scale(size, size, size);
        }

        /** One more picture to lay over it. */
        void with(RenderLayer<State, M> layer) {
            addLayer(layer);
        }

        /** A heap does not turn red and fall over when it is taken in: it is gone. */
        @Override
        protected float getFlipDegrees() {
            return 0;
        }
    }

    private static <T extends Mob, M extends EntityModel<State>> void draw(String name, EntityType<T> type, Function<ModelPart, M> model, Supplier<LayerDefinition> layer, float shadow, BiConsumer<T, State> tell) {
        draw(name, type, model, layer, shadow, 1, tell);
    }

    /** {@code size} is how many times as big as its model it is drawn. */
    private static <T extends Mob, M extends EntityModel<State>> void draw(String name, EntityType<T> type, Function<ModelPart, M> model, Supplier<LayerDefinition> layer, float shadow, float size, BiConsumer<T, State> tell) {
        draw(name, name, true, type, model, layer, shadow, size, tell);
    }

    /** {@code picture} is the name of its picture, which two can share. */
    private static <T extends Mob, M extends EntityModel<State>> void draw(String name, String picture, boolean glows, EntityType<T> type, Function<ModelPart, M> model, Supplier<LayerDefinition> layer, float shadow, float size,
            BiConsumer<T, State> tell) {
        ModelLayerLocation where = new ModelLayerLocation(MiniContent.id(name), "main");
        ModelLayerRegistry.registerModelLayer(where, layer::get);
        EntityRendererProvider<T> renderer = context -> new Renderer<>(context, model.apply(context.bakeLayer(where)), shadow, size, picture, glows, tell);
        Registry.register(BuiltInClientRegistries.ENTITY_RENDERER, MiniContent.id(name), renderer);
    }

    static void register() {
        draw("old_crazing", Bosses.OLD_CRAZING, Head::new, Head::layer, 0.9f, (OldCrazing m, State s) -> s.heap = m.heap());
        draw("old_crazing_part", Bosses.PART, Length::new, Length::layer, 0.8f, (OldCrazing.Part m, State s) -> {
            s.heap = m.heap();
            s.wave = m.getId() * 0.7f;
        });
        // A kiln whose fire is out is as dark as a heap.
        draw("bottle_kiln", Bosses.BOTTLE_KILN, Kiln::new, Kiln::layer, 1.4f, 1.25f, (BottleKiln m, State s) -> s.heap = !m.lit());
        // A likeness is her in a mirror, with her own picture.
        draw("empress", "empress", false, Bosses.EMPRESS, root -> new Lady(root, false), () -> Lady.layer(false), 0.5f, 1.3f, (Empress m, State s) -> s.down = m.down(1));
        ModelLayerLocation king = new ModelLayerLocation(MiniContent.id("kiln_king"), "main");
        ModelLayerRegistry.registerModelLayer(king, King::layer);
        EntityRendererProvider<KilnKing> kingRenderer = context -> {
            Renderer<KilnKing, King> r = new Renderer<>(context, new King(context.bakeLayer(king)), 1.6f, KING, "kiln_king", false, (KilnKing m, State s) -> {
                s.part = m.part();
                s.cracks = m.cracks();
                s.slump = m.slump(1);
                s.lift = m.lift(1);
            });
            r.with(new KingLayer(r));
            return r;
        };
        Registry.register(BuiltInClientRegistries.ENTITY_RENDERER, MiniContent.id("kiln_king"), kingRenderer);
        ModelLayerLocation pool = new ModelLayerLocation(MiniContent.id("glaze_run"), "main");
        ModelLayerRegistry.registerModelLayer(pool, Pool::layer);
        EntityRendererProvider<GlazeRun> poolRenderer = context -> new PoolRenderer(context, new Pool(context.bakeLayer(pool)));
        Registry.register(BuiltInClientRegistries.ENTITY_RENDERER, MiniContent.id("glaze_run"), poolRenderer);
        draw("empress_likeness", "empress", false, Bosses.LIKENESS, root -> new Lady(root, true), () -> Lady.layer(true), 0.5f, 1.3f, (Empress.Likeness m, State s) -> s.down = 0);
    }
}

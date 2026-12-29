package dev.clayfolk.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.clayfolk.folk.Colossus;
import dev.clayfolk.folk.GolemMob;
import dev.clayfolk.folk.Heart;
import dev.clayfolk.mini.MiniContent;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

/** Draws the colossus: a tower of coiled clay on two legs, with battlements for a crown. */
final class ColossusRenderer extends MobRenderer<GolemMob, ColossusRenderer.State, ColossusRenderer.Model> {
    static final ModelLayerLocation LAYER = new ModelLayerLocation(MiniContent.id("colossus"), "main");
    private static final int WIDE = 256, HIGH = 64;
    /** Its parts on the picture: x, y, width, height, depth. */
    private static final int[] TORSO = {0, 0, 22, 24, 14}, HEAD = {72, 0, 12, 12, 12}, ARM = {120, 0, 8, 28, 10}, LEG = {156, 0, 10, 22, 11},
            BELT = {0, 40, 24, 6, 16}, FIST = {80, 40, 11, 9, 12}, PAD = {126, 40, 12, 9, 14}, RING = {178, 40, 14, 2, 14}, MERLON = {234, 40, 4, 4, 3};
    private static final int[][] PARTS = {TORSO, HEAD, ARM, LEG, BELT, FIST, PAD, RING, MERLON};

    static final class State extends LivingEntityRenderState {
        int faction, cracks;
        Heart heart;
        float foot, arm;
    }

    private static CubeListBuilder box(CubeListBuilder to, int[] part, float x, float y, float z) {
        return to.texOffs(part[0], part[1]).addBox(x, y, z, part[2], part[3], part[4]);
    }

    private static CubeListBuilder box(int[] part, float x, float y, float z) {
        return box(CubeListBuilder.create(), part, x, y, z);
    }

    static LayerDefinition layer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        CubeListBuilder trunk = box(TORSO, -11, -24, -7);
        PartDefinition body = root.addOrReplaceChild("body", box(trunk, BELT, -12, -5, -8), PartPose.offset(0, 3, 0));
        CubeListBuilder crown = box(HEAD, -6, -12, -7);
        box(crown, RING, -7, -13, -8);
        for (float x : new float[] {-7, -2, 3}) for (float z : new float[] {-8, 3}) box(crown, MERLON, x, -17, z);
        body.addOrReplaceChild("head", crown, PartPose.offset(0, -24, 0));
        for (int s : new int[] {-1, 1}) {
            CubeListBuilder arm = box(ARM, -4, -3, -5);
            box(arm, PAD, -6, -6, -7);
            box(arm, FIST, -5.5f, 22, -6);
            body.addOrReplaceChild(s < 0 ? "right_arm" : "left_arm", arm, PartPose.offset(s * 15.5f, -20, 0));
            root.addOrReplaceChild(s < 0 ? "right_leg" : "left_leg", box(LEG, -5, 0, -5.5f), PartPose.offset(s * 5.8f, 2, 0));
        }
        return LayerDefinition.create(mesh, WIDE, HIGH);
    }

    static final class Model extends EntityModel<State> {
        private final ModelPart body, head, rightArm, leftArm, rightLeg, leftLeg;

        Model(ModelPart root) {
            super(root);
            body = root.getChild("body");
            head = body.getChild("head");
            rightArm = body.getChild("right_arm");
            leftArm = body.getChild("left_arm");
            rightLeg = root.getChild("right_leg");
            leftLeg = root.getChild("left_leg");
        }

        @Override
        public void setupAnim(State state) {
            super.setupAnim(state);
            float far = Math.min(1, state.walkAnimationSpeed * 1.4f), swing = Mth.cos(state.walkAnimationPos * 0.6662f) * far, breath = Mth.sin(state.ageInTicks * 0.04f);
            head.yRot = Math.clamp(state.yRot, -50, 50) * Mth.DEG_TO_RAD;
            head.xRot = Math.clamp(state.xRot, -20, 45) * Mth.DEG_TO_RAD;
            rightLeg.xRot = swing * 0.55f - state.foot * 1.25f;
            leftLeg.xRot = -swing * 0.55f;
            rightArm.xRot = -swing * 0.4f - state.arm * 2.9f;
            leftArm.xRot = swing * 0.4f;
            rightArm.zRot = 0.07f + breath * 0.015f + state.foot * 0.3f;
            leftArm.zRot = -0.07f - breath * 0.015f - state.foot * 0.3f;
            // It sways from foot to foot, and leans back to throw.
            body.zRot = Mth.sin(state.walkAnimationPos * 0.6662f) * far * 0.05f;
            body.xRot = -state.arm * 0.15f - state.foot * 0.1f;
        }
    }

    private static final class Glow extends RenderLayer<State, Model> {
        Glow(RenderLayerParent<State, Model> parent) {
            super(parent);
        }

        @Override
        public void submit(PoseStack pose, SubmitNodeCollector out, int light, State state, float yaw, float pitch) {
            if (state.heart == null || state.isInvisible) return;
            Identifier picture = ClaySkins.picture("colossus_heart_" + state.heart, WIDE, () -> glow(state.heart.color));
            out.order(1).submitModel(getParentModel(), state, pose, RenderTypes.entityTranslucentEmissive(picture), LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, state.outlineColor);
        }
    }

    ColossusRenderer(EntityRendererProvider.Context context) {
        super(context, new Model(context.bakeLayer(LAYER)), 2);
        addLayer(new Glow(this));
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public Identifier getTextureLocation(State state) {
        return ClaySkins.picture("colossus_" + state.faction + "_" + state.cracks, WIDE, () -> skin(ClaySkins.color(state.faction), state.cracks));
    }

    @Override
    public void extractRenderState(GolemMob mob, State state, float partial) {
        super.extractRenderState(mob, state, partial);
        state.faction = mob.getFaction();
        state.cracks = mob.cracks();
        state.heart = mob.heart();
        state.foot = mob.colossus().foot(partial);
        state.arm = mob.colossus().arm(partial);
        // Its legs are long, so it takes fewer steps.
        state.walkAnimationPos *= 0.3f;
        if (mob.deathTime > 0) {
            // It topples slowly at first. The game's own fall ends after 13.5 ticks, and starts fast.
            float down = Math.min(1, (mob.deathTime + partial) / Colossus.FALLS);
            state.deathTime = 1 + 12.5f * down * down * down * down;
            state.hasRedOverlay = mob.hurtTime > 0;
        }
    }

    @Override
    protected void scale(State state, PoseStack pose) {
        pose.scale(2, 2, 2);
    }

    // ---- Its clay ----

    /** Coils laid on top of each other and smoothed by hand, with a face pressed into them. */
    private static int[] skin(int color, int cracks) {
        float[] light = new float[WIDE * HIGH];
        RandomSource random = RandomSource.create(5);
        for (int[] p : PARTS) {
            int u = p[0], v = p[1], w = p[2], h = p[3], d = p[4];
            float base = p == BELT || p == RING ? 0.82f : p == PAD || p == FIST ? 0.93f : 1;
            for (int x = 0; x < 2 * w; x++) for (int y = 0; y < d; y++) light[(v + y) * WIDE + u + d + x] = base * ClaySkins.grain(u + x, v + y) * (x < w ? 1.06f : 0.8f);
            for (int x = 0; x < 2 * (w + d); x++) {
                int in = x % (w + d) < d ? x % (w + d) : x % (w + d) - d, wide = x % (w + d) < d ? d : w;
                float edge = in == 0 || in == wide - 1 ? 0.86f : 1.02f;
                for (int y = 0; y < h; y++) {
                    // Every coil is dark where the next one lies on it.
                    int coil = h > 10 && p != HEAD ? (y + (Mth.sin(x * 0.35f) > 0.4f ? 1 : 0)) % 6 : 2;
                    light[(v + d + y) * WIDE + u + x] = base * ClaySkins.grain(u + x, v + d + y) * edge * (1.04f - 0.14f * y / h) * (coil == 5 ? 0.8f : coil == 0 ? 1.08f : 1);
                }
            }
            for (int n = 0; n < w * h / 40; n++) {
                int x = u + random.nextInt(2 * (w + d) - 2), y = v + d + random.nextInt(Math.max(1, h - 3));
                for (int dx = 0; dx < 2; dx++) for (int dy = 0; dy < 3 && dy < h; dy++) light[(y + dy) * WIDE + x + dx] *= dy == 0 ? 0.8f : dy == 1 ? 0.9f : 1.08f;
            }
        }
        face(light);
        for (int n = 0; n < cracks * 45; n++) {
            int x = random.nextInt(WIDE), y = random.nextInt(HIGH);
            for (int i = 0; i < 5 + cracks * 4; i++) {
                if (light[y * WIDE + x] > 0) light[y * WIDE + x] = 0.33f;
                x = Math.floorMod(x + random.nextInt(3) - 1, WIDE);
                y = Math.min(HIGH - 1, y + random.nextInt(2));
            }
        }
        int[] out = new int[WIDE * HIGH];
        for (int i = 0; i < out.length; i++) if (light[i] > 0) out[i] = ClaySkins.paint(color, light[i]);
        return out;
    }

    /** Deep eyes under a heavy brow, and a slit of a mouth. */
    private static void face(float[] light) {
        String[] rows = {"            ", " bbbbbbbbbb ", " bbbbbbbbbb ", " hee    eeh ", " hEE    EEh ", " hll nn llh ", "     nn     ", "     nn     ", "            ", "  mmmmmmmm  ", "  llllllll  ", "            "};
        for (int y = 0; y < rows.length; y++) for (int x = 0; x < 12; x++) {
            int i = (HEAD[1] + HEAD[4] + y) * WIDE + HEAD[0] + HEAD[4] + x;
            switch (rows[y].charAt(x)) {
                case 'b' -> light[i] *= y == 1 ? 1.12f : 0.72f;
                case 'e' -> light[i] = 0.2f;
                case 'E' -> light[i] = 0.32f;
                case 'h' -> light[i] *= 0.85f;
                case 'n', 'l' -> light[i] *= 1.14f;
                case 'm' -> light[i] = 0.35f;
                default -> { }
            }
        }
    }

    private static int[] glow(int color) {
        int[] out = new int[WIDE * HIGH];
        for (int y = 0; y < 10; y++) for (int x = 0; x < 10; x++) {
            double far = Math.hypot(x - 4.5, y - 4.5);
            if (far < 5) out[(TORSO[1] + TORSO[4] + 5 + y) * WIDE + TORSO[0] + TORSO[4] + 6 + x] = ClaySkins.paint(color, far > 4 ? 0.3 : far > 2.5 ? 0.8 : 1.35);
        }
        return out;
    }
}

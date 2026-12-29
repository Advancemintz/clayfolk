package dev.clayfolk.client;

import dev.clayfolk.legion.Unshaped;
import dev.clayfolk.mini.MiniContent;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

/** Draws the Unshaped: a heap of wet clay in three slumped layers, with faces that never came out and arms that reach. */
final class UnshapedRenderer extends MobRenderer<Unshaped, UnshapedRenderer.State, UnshapedRenderer.Model> {
    static final ModelLayerLocation LAYER = new ModelLayerLocation(MiniContent.id("unshaped"), "main");
    private static final int WIDE = 256, HIGH = 128;
    /** Its parts on the picture: x, y, width, height, depth. */
    private static final int[] BASE = {0, 0, 44, 12, 44}, MID = {0, 56, 34, 12, 34}, TOP = {136, 56, 22, 10, 22}, HEAD = {0, 104, 8, 8, 8}, ARM = {40, 104, 5, 16, 5};
    private static final int[][] PARTS = {BASE, MID, TOP, HEAD, ARM};

    static final class State extends LivingEntityRenderState {
        boolean stiff;
    }

    private static CubeListBuilder box(int[] part, float x, float y, float z) {
        return CubeListBuilder.create().texOffs(part[0], part[1]).addBox(x, y, z, part[2], part[3], part[4]);
    }

    static LayerDefinition layer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition base = mesh.getRoot().addOrReplaceChild("base", box(BASE, -22, -12, -22), PartPose.offset(0, 24, 0));
        PartDefinition mid = base.addOrReplaceChild("mid", box(MID, -17, -12, -17), PartPose.offset(2, -12, -1));
        PartDefinition top = mid.addOrReplaceChild("top", box(TOP, -11, -10, -11), PartPose.offset(-3, -12, 2));
        top.addOrReplaceChild("head0", box(HEAD, -4, -7, -4), PartPose.offsetAndRotation(1, -10, -3, -0.15f, 0.3f, 0.1f));
        mid.addOrReplaceChild("head1", box(HEAD, -4, -4, -6), PartPose.offsetAndRotation(-9, -7, -17, 0.2f, 0.25f, 0));
        base.addOrReplaceChild("head2", box(HEAD, -4, -4, -6), PartPose.offsetAndRotation(12, -7, -22, 0.3f, -0.3f, 0.2f));
        mid.addOrReplaceChild("arm0", box(ARM, -2.5f, -16, -2.5f), PartPose.offsetAndRotation(15, -8, -6, 0, 0, 0.7f));
        mid.addOrReplaceChild("arm1", box(ARM, -2.5f, -16, -2.5f), PartPose.offsetAndRotation(-15, -8, 4, 0, 0, -0.6f));
        top.addOrReplaceChild("arm2", box(ARM, -2.5f, -16, -2.5f), PartPose.offsetAndRotation(4, -8, 6, -0.4f, 0, 0.25f));
        return LayerDefinition.create(mesh, WIDE, HIGH);
    }

    static final class Model extends EntityModel<State> {
        private final ModelPart base, mid, top;
        private final ModelPart[] heads = new ModelPart[3], arms = new ModelPart[3];

        Model(ModelPart root) {
            super(root);
            base = root.getChild("base");
            mid = base.getChild("mid");
            top = mid.getChild("top");
            heads[0] = top.getChild("head0");
            heads[1] = mid.getChild("head1");
            heads[2] = base.getChild("head2");
            arms[0] = mid.getChild("arm0");
            arms[1] = mid.getChild("arm1");
            arms[2] = top.getChild("arm2");
        }

        @Override
        public void setupAnim(State s) {
            super.setupAnim(s);
            // Stiff, nothing about it moves.
            if (s.stiff) return;
            float go = Math.min(1, s.walkAnimationSpeed * 3), pulse = Mth.sin(s.walkAnimationPos * 1.6f) * go, breath = Mth.sin(s.ageInTicks * 0.06f);
            base.yScale = 1 + 0.1f * pulse + 0.04f * breath;
            base.xScale = base.zScale = 1 - 0.05f * pulse - 0.02f * breath;
            mid.xRot = 0.05f * Mth.sin(s.ageInTicks * 0.045f);
            top.zRot = 0.08f * Mth.sin(s.ageInTicks * 0.05f + 1);
            for (int i = 0; i < 3; i++) {
                arms[i].zRot += 0.25f * Mth.sin(s.ageInTicks * 0.07f + i * 2.1f);
                arms[i].xRot += 0.2f * Mth.cos(s.ageInTicks * 0.05f + i * 1.3f);
                heads[i].y += 1.2f * Mth.sin(s.ageInTicks * 0.04f + i * 1.7f);
            }
        }
    }

    UnshapedRenderer(EntityRendererProvider.Context context) {
        super(context, new Model(context.bakeLayer(LAYER)), 1.6f);
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public Identifier getTextureLocation(State state) {
        return ClaySkins.picture("unshaped_" + state.stiff, WIDE, () -> skin(state.stiff));
    }

    @Override
    public void extractRenderState(Unshaped mob, State state, float partial) {
        super.extractRenderState(mob, state, partial);
        state.stiff = mob.stiff();
    }

    /** Wet clay, dark where one layer lies on the next, with faces pressed in that never came out. Stiff, it is pale and cracked. */
    private static int[] skin(boolean stiff) {
        float[] light = new float[WIDE * HIGH];
        boolean[] on = new boolean[WIDE * HIGH];
        RandomSource random = RandomSource.create(11);
        for (int[] p : PARTS) {
            int u = p[0], v = p[1], w = p[2], h = p[3], d = p[4];
            for (int x = 0; x < 2 * w; x++) for (int y = 0; y < d; y++) {
                int at = (v + y) * WIDE + u + d + x;
                on[at] = true;
                light[at] = ClaySkins.grain(u + x, v + y) * (x < w ? 1.05f : 0.75f) * (0.96f + 0.08f * Mth.sin(x * 0.4f) * Mth.cos(y * 0.33f));
            }
            for (int x = 0; x < 2 * (w + d); x++) for (int y = 0; y < h; y++) {
                int at = (v + d + y) * WIDE + u + x;
                on[at] = true;
                // It runs: lighter at the top of each layer, with drips down the sides.
                float drip = Mth.sin(x * 0.55f + p[0]) > 0.55f ? 0.9f : 1;
                light[at] = ClaySkins.grain(u + x, v + d + y) * (1.08f - 0.22f * y / h) * drip;
            }
            // Faces on the sides of the big layers, and one on each head.
            int faces = p == HEAD ? 1 : p == ARM ? 0 : w / 9;
            for (int n = 0; n < faces; n++) {
                int x = p == HEAD ? u + d + 1 : u + 2 + random.nextInt(2 * (w + d) - 9), y = v + d + (p == HEAD ? 2 : 1 + random.nextInt(Math.max(1, h - 7)));
                for (int[] hole : new int[][] {{0, 0}, {1, 0}, {0, 1}, {1, 1}, {4, 0}, {5, 0}, {4, 1}, {5, 1}, {1, 4}, {2, 4}, {3, 4}, {4, 4}, {2, 5}, {3, 5}}) {
                    light[(y + hole[1]) * WIDE + x + hole[0]] *= 0.42f;
                }
            }
        }
        if (stiff) {
            for (int n = 0; n < 260; n++) {
                int x = random.nextInt(WIDE - 8), y = random.nextInt(HIGH - 8);
                for (int k = 0; k < 7; k++) {
                    if (on[y * WIDE + x]) light[y * WIDE + x] *= 0.6f;
                    x += random.nextInt(3) - 1 + (x < 1 ? 1 : 0);
                    y += random.nextInt(2);
                }
            }
        }
        int color = stiff ? 0xCFC6B2 : 0x7F8792;
        int[] out = new int[WIDE * HIGH];
        for (int i = 0; i < out.length; i++) {
            if (!on[i]) continue;
            float l = light[i];
            int r = Math.clamp(Math.round((color >> 16 & 255) * l), 0, 255), g = Math.clamp(Math.round((color >> 8 & 255) * l), 0, 255), b = Math.clamp(Math.round((color & 255) * l), 0, 255);
            out[i] = 0xFF000000 | r << 16 | g << 8 | b;
        }
        return out;
    }
}

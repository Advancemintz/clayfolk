package dev.clayfolk.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.clayfolk.folk.GolemMob;
import dev.clayfolk.folk.Heart;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;

/** Draws the clay giants: a soldier's shape grown heavy, with cracks that spread as it is hurt. */
final class GolemRenderer extends HumanoidMobRenderer<GolemMob, GolemRenderer.State, GolemRenderer.Model> {
    static final class State extends HumanoidRenderState {
        int faction, cracks;
        Heart heart;
    }

    /** Small head, broad chest and long, thick arms. */
    static final class Model extends HumanoidModel<State> {
        Model(ModelPart root) {
            super(SoldierRenderer.bare(root));
        }

        @Override
        public void setupAnim(State state) {
            super.setupAnim(state);
            head.xScale = head.yScale = head.zScale = 0.85f;
            body.xScale = 1.35f;
            body.zScale = 1.6f;
            rightArm.x -= 1.8f;
            leftArm.x += 1.8f;
            for (ModelPart arm : new ModelPart[] {rightArm, leftArm}) {
                arm.xScale = arm.zScale = 1.45f;
                arm.yScale = 1.2f;
            }
            for (ModelPart leg : new ModelPart[] {rightLeg, leftLeg}) leg.xScale = leg.zScale = 1.25f;
        }
    }

    /** Its heart, which can be seen in the dark. */
    private static final class Glow extends RenderLayer<State, Model> {
        Glow(RenderLayerParent<State, Model> parent) {
            super(parent);
        }

        @Override
        public void submit(PoseStack pose, SubmitNodeCollector out, int light, State state, float yaw, float pitch) {
            if (state.heart == null || state.isInvisible) return;
            out.order(1).submitModel(getParentModel(), state, pose, RenderTypes.entityTranslucentEmissive(ClaySkins.heart(state.heart)), LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, state.outlineColor);
        }
    }

    private final float scale;

    GolemRenderer(EntityRendererProvider.Context context, GolemMob.Kind kind) {
        super(context, new Model(context.bakeLayer(SoldierRenderer.LAYER)), kind == GolemMob.Kind.BRUTE ? 0.35f : 0.9f);
        addLayer(new Glow(this));
        scale = kind == GolemMob.Kind.BRUTE ? 0.55f : 1.6f;
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public Identifier getTextureLocation(State state) {
        return ClaySkins.giant(state.faction, state.cracks);
    }

    @Override
    public void extractRenderState(GolemMob mob, State state, float partial) {
        super.extractRenderState(mob, state, partial);
        state.faction = mob.getFaction();
        state.cracks = mob.cracks();
        state.heart = mob.heart();
    }

    @Override
    protected void scale(State state, PoseStack pose) {
        pose.scale(scale, scale, scale);
    }
}

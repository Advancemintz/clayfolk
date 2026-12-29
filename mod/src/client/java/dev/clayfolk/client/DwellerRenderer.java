package dev.clayfolk.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.clayfolk.towns.Dweller;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemDisplayContext;

/** Draws the people of the towns below: the same clay people, at the size you are down there. */
final class DwellerRenderer extends HumanoidMobRenderer<Dweller, DwellerRenderer.State, HumanoidModel<DwellerRenderer.State>> {
    private static final float SCALE = 0.9375f;

    static final class State extends HumanoidRenderState {
        int faction, look;
        final ItemStackRenderState bubble = new ItemStackRenderState();
    }

    DwellerRenderer(EntityRendererProvider.Context context) {
        super(context, new HumanoidModel<>(SoldierRenderer.bare(context.bakeLayer(SoldierRenderer.LAYER))), 0.5f);
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public Identifier getTextureLocation(State state) {
        return ClaySkins.person(state.faction, state.look);
    }

    @Override
    public void extractRenderState(Dweller mob, State state, float partial) {
        super.extractRenderState(mob, state, partial);
        state.faction = mob.getFaction();
        state.look = mob.getLook();
        itemModelResolver.updateForNonLiving(state.bubble, mob.getBubble(), ItemDisplayContext.GUI, mob);
    }

    @Override
    protected void scale(State state, PoseStack pose) {
        pose.scale(SCALE, SCALE, SCALE);
    }

    @Override
    public void submit(State state, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
        super.submit(state, pose, out, camera);
        if (state.bubble.isEmpty()) return;
        pose.pushPose();
        pose.translate(0, 2.5f + (float) Math.sin(state.ageInTicks * 0.12f) * 0.06f, 0);
        pose.rotate(camera.orientation);
        pose.scale(0.8f, 0.8f, 0.8f);
        state.bubble.submit(pose, out, state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
        pose.popPose();
    }
}

package dev.clayfolk.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.clayfolk.folk.AltarEntity;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;

/** What is being made hangs over the altar and turns slowly. */
final class AltarRenderer implements BlockEntityRenderer<AltarEntity, AltarRenderer.State> {
    static final class State extends BlockEntityRenderState {
        final ItemStackRenderState item = new ItemStackRenderState();
        float time;
    }

    private final ItemModelResolver items;

    AltarRenderer(BlockEntityRendererProvider.Context context) {
        items = context.itemModelResolver();
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(AltarEntity altar, State state, float partial, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay breaking) {
        BlockEntityRenderer.super.extractRenderState(altar, state, partial, camera, breaking);
        items.updateForTopItem(state.item, altar.shown(), ItemDisplayContext.FIXED, altar.getLevel(), null, 0);
        state.time = altar.getLevel() == null ? 0 : altar.getLevel().getGameTime() % 7200 + partial;
    }

    @Override
    public void submit(State state, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
        if (state.item.isEmpty()) return;
        pose.pushPose();
        pose.translate(0.5f, 1.15f + (float) Math.sin(state.time * Math.PI / 60) * 0.04f, 0.5f);
        pose.rotateDegrees(Axis.YP, state.time * 1.5f % 360);
        pose.scale(0.5f, 0.5f, 0.5f);
        state.item.submit(pose, out, state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
        pose.popPose();
    }
}

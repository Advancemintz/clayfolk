package dev.clayfolk.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.clayfolk.folk.TradeMatEntity;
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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** Lays the offer on the left of the mat. The payment appears on the right. */
final class TradeMatRenderer implements BlockEntityRenderer<TradeMatEntity, TradeMatRenderer.State> {
    static final class State extends BlockEntityRenderState {
        final ItemStackRenderState left = new ItemStackRenderState(), right = new ItemStackRenderState();
    }

    private final ItemModelResolver items;

    TradeMatRenderer(BlockEntityRendererProvider.Context context) {
        items = context.itemModelResolver();
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(TradeMatEntity mat, State state, float partial, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay breaking) {
        BlockEntityRenderer.super.extractRenderState(mat, state, partial, camera, breaking);
        items.updateForTopItem(state.left, mat.done() ? ItemStack.EMPTY : mat.offer(), ItemDisplayContext.FIXED, mat.getLevel(), null, 0);
        items.updateForTopItem(state.right, mat.done() ? mat.want() : ItemStack.EMPTY, ItemDisplayContext.FIXED, mat.getLevel(), null, 1);
    }

    @Override
    public void submit(State state, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
        lay(state.left, 0.29f, state, pose, out);
        lay(state.right, 0.71f, state, pose, out);
    }

    private static void lay(ItemStackRenderState item, float x, State state, PoseStack pose, SubmitNodeCollector out) {
        if (item.isEmpty()) return;
        pose.pushPose();
        pose.translate(x, 0.075f, 0.5f);
        pose.rotateDegrees(Axis.XP, 90);
        pose.scale(0.32f, 0.32f, 0.32f);
        item.submit(pose, out, state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
        pose.popPose();
    }
}

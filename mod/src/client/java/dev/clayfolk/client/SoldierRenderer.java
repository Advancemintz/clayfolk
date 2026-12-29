package dev.clayfolk.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.clayfolk.folk.SoldierMob;
import dev.clayfolk.mini.MiniContent;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.Items;

/** Draws every soldier, real or picture, a quarter the height of a player. */
final class SoldierRenderer extends HumanoidMobRenderer<SoldierMob, SoldierRenderer.State, SoldierRenderer.Model> {
    static final ModelLayerLocation LAYER = new ModelLayerLocation(MiniContent.id("soldier"), "main");
    private static final float SCALE = 0.25f;

    static final class State extends HumanoidRenderState {
        int faction, look, clay;
        boolean baked;
        int glaze;
        final Moves.Look moves = new Moves.Look();
        final ItemStackRenderState bubble = new ItemStackRenderState();
    }

    /** The shape of a player, and nothing over the clay. */
    static final class Model extends HumanoidModel<State> {
        Model(ModelPart root) {
            super(bare(root));
        }

        @Override
        public void setupAnim(State state) {
            super.setupAnim(state);
            Moves.pose(this, state.moves);
        }
    }

    /** Hides what players have as a second layer, which takes as long to draw as the first. */
    static ModelPart bare(ModelPart root) {
        for (String[] p : new String[][] {{"head", "hat"}, {"body", "jacket"}, {"left_arm", "left_sleeve"}, {"right_arm", "right_sleeve"}, {"left_leg", "left_pants"}, {"right_leg", "right_pants"}}) {
            root.getChild(p[0]).getChild(p[1]).visible = false;
        }
        return root;
    }

    SoldierRenderer(EntityRendererProvider.Context context) {
        super(context, new Model(context.bakeLayer(LAYER)), 0.12f);
    }

    static LayerDefinition layer() {
        return LayerDefinition.create(PlayerModel.createMesh(CubeDeformation.NONE, false), 64, 64);
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public Identifier getTextureLocation(State state) {
        return ClaySkins.person(state.faction, state.look, state.clay, state.baked, state.glaze);
    }

    @Override
    public void extractRenderState(SoldierMob mob, State state, float partial) {
        super.extractRenderState(mob, state, partial);
        state.faction = mob.getFaction();
        state.clay = mob.clay();
        state.baked = mob.baked();
        state.glaze = mob.glaze();
        // Someone with a name always looks the same, also in your hand.
        state.look = mob.getCustomName() == null ? mob.getId() : mob.getCustomName().getString().hashCode();
        Moves.extract(mob, state.moves, partial);
        itemModelResolver.updateForNonLiving(state.bubble, mob.getBubble(), ItemDisplayContext.GUI, mob);
    }

    @Override
    protected HumanoidModel.ArmPose getArmPose(SoldierMob mob, HumanoidArm arm) {
        if (mob.getMainArm() == arm && mob.isAggressive() && mob.getMainHandItem().is(Items.BOW)) return HumanoidModel.ArmPose.BOW_AND_ARROW;
        return super.getArmPose(mob, arm);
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
        pose.translate(0, 0.8f + (float) Math.sin(state.ageInTicks * 0.12f) * 0.03f, 0);
        pose.rotate(camera.orientation);
        pose.scale(0.28f, 0.28f, 0.28f);
        state.bubble.submit(pose, out, state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
        pose.popPose();
    }
}

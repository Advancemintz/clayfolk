package dev.clayfolk.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.clayfolk.city.Faction;
import dev.clayfolk.folk.SoldierMob;
import dev.clayfolk.mini.MiniContent;
import java.util.Locale;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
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
    private static final Identifier STRAY = texture("stray");
    private static final Identifier[] TEXTURES = java.util.Arrays.stream(Faction.values()).map(f -> texture(f.style().name().toLowerCase(Locale.ROOT))).toArray(Identifier[]::new);

    static final class State extends HumanoidRenderState {
        int faction;
        final Moves.Look look = new Moves.Look();
        final ItemStackRenderState bubble = new ItemStackRenderState();
    }

    /** The usual shape with a bigger head and shorter limbs. */
    static final class Model extends HumanoidModel<State> {
        Model(ModelPart root) {
            super(root);
        }

        @Override
        public void setupAnim(State state) {
            super.setupAnim(state);
            Moves.pose(this, state.look);
            head.xScale = head.yScale = head.zScale = 1.3f;
        }
    }

    SoldierRenderer(EntityRendererProvider.Context context) {
        super(context, new Model(context.bakeLayer(LAYER)), 0.12f);
    }

    static LayerDefinition layer() {
        return LayerDefinition.create(HumanoidModel.createMesh(CubeDeformation.NONE, 0), 64, 64);
    }

    private static Identifier texture(String name) {
        return MiniContent.id("textures/entity/soldier/" + name + ".png");
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public Identifier getTextureLocation(State state) {
        return state.faction < 0 ? STRAY : TEXTURES[state.faction % TEXTURES.length];
    }

    @Override
    public void extractRenderState(SoldierMob mob, State state, float partial) {
        super.extractRenderState(mob, state, partial);
        state.faction = mob.getFaction();
        Moves.extract(mob, state.look, partial);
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

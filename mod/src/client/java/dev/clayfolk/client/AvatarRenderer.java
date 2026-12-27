package dev.clayfolk.client;

import dev.clayfolk.folk.GolemMob;
import dev.clayfolk.mini.MiniContent;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;
import com.mojang.blaze3d.vertex.PoseStack;

/** Draws an avatar: the shape of a player, and often the likeness of one, all in clay. */
final class AvatarRenderer extends HumanoidMobRenderer<GolemMob, AvatarRenderer.State, HumanoidModel<AvatarRenderer.State>> {
    static final ModelLayerLocation WIDE = new ModelLayerLocation(MiniContent.id("avatar"), "wide");
    static final ModelLayerLocation SLIM = new ModelLayerLocation(MiniContent.id("avatar"), "slim");

    static final class State extends HumanoidRenderState {
        boolean slim;
        Identifier texture;
    }

    private final HumanoidModel<State> wide, slim;

    AvatarRenderer(EntityRendererProvider.Context context) {
        super(context, new HumanoidModel<>(context.bakeLayer(WIDE)), 0.5f);
        wide = model;
        slim = new HumanoidModel<>(context.bakeLayer(SLIM));
    }

    static LayerDefinition layer(boolean slim) {
        return LayerDefinition.create(PlayerModel.createMesh(CubeDeformation.NONE, slim), 64, 64);
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public Identifier getTextureLocation(State state) {
        return state.texture;
    }

    @Override
    public void extractRenderState(GolemMob mob, State state, float partial) {
        super.extractRenderState(mob, state, partial);
        PlayerSkin skin = skin(mob.getLike());
        state.slim = skin != null && skin.model() == PlayerModelType.SLIM;
        state.texture = ClaySkins.get(skin == null ? null : skin.body().texturePath(), mob.getFaction(), mob.cracks());
    }

    /** What that player looks like, or null if it is like nobody. */
    private static PlayerSkin skin(String player) {
        if (player.isEmpty()) return null;
        try {
            UUID id = UUID.fromString(player);
            var connection = Minecraft.getInstance().getConnection();
            PlayerInfo info = connection == null ? null : connection.getPlayerInfo(id);
            return info != null ? ClaySkins.remember(id, info.getSkin()) : ClaySkins.last(id, DefaultPlayerSkin.get(id));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    @Override
    public void submit(State state, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
        model = state.slim ? slim : wide;
        super.submit(state, pose, out, camera);
    }
}

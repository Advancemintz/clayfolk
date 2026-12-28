package dev.clayfolk.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.clayfolk.city.Faction;
import dev.clayfolk.folk.GolemMob;
import dev.clayfolk.mini.MiniContent;
import java.util.Locale;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.resources.Identifier;

/** Draws the clay giants: a soldier's shape grown heavy, with cracks that spread as it is hurt. */
final class GolemRenderer extends HumanoidMobRenderer<GolemMob, GolemRenderer.State, GolemRenderer.Model> {
    private static final int CRACKS = 3;
    /** By faction, then by how cracked it is. */
    private static final Identifier[][] TEXTURES = new Identifier[Faction.values().length][CRACKS];

    static {
        for (Faction f : Faction.values()) {
            for (int i = 0; i < CRACKS; i++) {
                TEXTURES[f.ordinal()][i] = MiniContent.id("textures/entity/golem/" + f.style().name().toLowerCase(Locale.ROOT) + "_" + i + ".png");
            }
        }
    }

    static final class State extends HumanoidRenderState {
        int faction, cracks;
    }

    /** Small head, broad chest and long, thick arms. */
    static final class Model extends HumanoidModel<State> {
        Model(ModelPart root) {
            super(root);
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

    private final float scale;

    GolemRenderer(EntityRendererProvider.Context context, GolemMob.Kind kind) {
        super(context, new Model(context.bakeLayer(SoldierRenderer.LAYER)), kind == GolemMob.Kind.BRUTE ? 0.35f : 0.9f);
        scale = kind == GolemMob.Kind.BRUTE ? 0.55f : 1.6f;
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public Identifier getTextureLocation(State state) {
        return TEXTURES[Math.floorMod(state.faction, TEXTURES.length)][state.cracks];
    }

    @Override
    public void extractRenderState(GolemMob mob, State state, float partial) {
        super.extractRenderState(mob, state, partial);
        state.faction = mob.getFaction();
        state.cracks = mob.cracks();
    }

    @Override
    protected void scale(State state, PoseStack pose) {
        pose.scale(scale, scale, scale);
    }
}

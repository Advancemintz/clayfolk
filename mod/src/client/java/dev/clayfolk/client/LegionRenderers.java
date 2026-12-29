package dev.clayfolk.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.clayfolk.legion.Captive;
import dev.clayfolk.legion.Legionary;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.resources.Identifier;

/** Draws the Legion, those it holds, the Mended and the Kaolin Court: clay people at the size you are below. */
final class LegionRenderers {
    private static final float SCALE = 0.9375f;

    static final class State extends HumanoidRenderState {
        int faction, look, heat;
        boolean standing;
    }

    private LegionRenderers() {}

    /** Pale orange, every one. Those who stand in their rows hold still. */
    static final class OfLegion extends HumanoidMobRenderer<Legionary, State, HumanoidModel<State>> {
        OfLegion(EntityRendererProvider.Context context) {
            super(context, new HumanoidModel<>(SoldierRenderer.bare(context.bakeLayer(SoldierRenderer.LAYER))), 0.5f);
        }

        @Override
        public State createRenderState() {
            return new State();
        }

        @Override
        public Identifier getTextureLocation(State state) {
            return ClaySkins.legion(state.look, state.heat);
        }

        @Override
        public void extractRenderState(Legionary mob, State state, float partial) {
            super.extractRenderState(mob, state, partial);
            state.look = mob.look();
            state.heat = dev.clayfolk.under.Crazing.crazed(mob) ? 2 : dev.clayfolk.under.Crazing.hot(mob) ? 1 : 0;
            state.standing = mob.standing();
            if (state.standing) {
                // Nothing about them moves.
                state.walkAnimationPos = 0;
                state.walkAnimationSpeed = 0;
                state.ageInTicks = 0;
                state.yRot = 0;
                state.xRot = 0;
            }
        }

        @Override
        protected void scale(State state, PoseStack pose) {
            pose.scale(SCALE, SCALE, SCALE);
        }
    }

    /** One of the Mended. */
    static final class OfMended extends HumanoidMobRenderer<dev.clayfolk.legion.Mended, State, HumanoidModel<State>> {
        OfMended(EntityRendererProvider.Context context) {
            super(context, new HumanoidModel<>(SoldierRenderer.bare(context.bakeLayer(SoldierRenderer.LAYER))), 0.5f);
        }

        @Override
        public State createRenderState() {
            return new State();
        }

        @Override
        public Identifier getTextureLocation(State state) {
            return ClaySkins.mended(state.look);
        }

        @Override
        public void extractRenderState(dev.clayfolk.legion.Mended mob, State state, float partial) {
            super.extractRenderState(mob, state, partial);
            state.look = mob.look();
        }

        @Override
        protected void scale(State state, PoseStack pose) {
            pose.scale(SCALE, SCALE, SCALE);
        }
    }

    /** One of the Kaolin Court: thinner than anyone else, and taller. */
    static final class OfCourt extends HumanoidMobRenderer<dev.clayfolk.court.Courtier, State, HumanoidModel<State>> {
        OfCourt(EntityRendererProvider.Context context) {
            super(context, new HumanoidModel<>(SoldierRenderer.bare(context.bakeLayer(SoldierRenderer.LAYER))), 0.4f);
        }

        @Override
        public State createRenderState() {
            return new State();
        }

        @Override
        public Identifier getTextureLocation(State state) {
            return ClaySkins.courtier(state.look);
        }

        @Override
        public void extractRenderState(dev.clayfolk.court.Courtier mob, State state, float partial) {
            super.extractRenderState(mob, state, partial);
            state.look = mob.look();
        }

        @Override
        protected void scale(State state, PoseStack pose) {
            pose.scale(SCALE * 0.8f, SCALE * 1.12f, SCALE * 0.8f);
        }
    }

    /** Someone of the Soft, in the colour of the town they were taken from. */
    static final class OfCaptive extends HumanoidMobRenderer<Captive, State, HumanoidModel<State>> {
        OfCaptive(EntityRendererProvider.Context context) {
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
        public void extractRenderState(Captive mob, State state, float partial) {
            super.extractRenderState(mob, state, partial);
            state.faction = mob.getFaction();
            state.look = mob.look();
        }

        @Override
        protected void scale(State state, PoseStack pose) {
            pose.scale(SCALE, SCALE, SCALE);
        }
    }

    /** One of the many hands at the First Pool, in the colour of the town that sent them, or somebody who has just risen from it. */
    static final class OfHand extends HumanoidMobRenderer<dev.clayfolk.great.Hand, State, HumanoidModel<State>> {
        OfHand(EntityRendererProvider.Context context) {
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
        public void extractRenderState(dev.clayfolk.great.Hand mob, State state, float partial) {
            super.extractRenderState(mob, state, partial);
            state.faction = mob.getFaction();
            state.look = mob.look();
        }

        @Override
        protected void scale(State state, PoseStack pose) {
            pose.scale(SCALE, SCALE, SCALE);
        }
    }
}

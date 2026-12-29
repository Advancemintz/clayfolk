package dev.clayfolk.client.under;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.clayfolk.mini.MiniContent;
import dev.clayfolk.under.boss.Bosses;
import dev.clayfolk.under.boss.BottleKiln;
import dev.clayfolk.under.boss.Empress;
import dev.clayfolk.under.boss.OldCrazing;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;

/**
 * Draws Old Crazing, its head and each length of its body, the Bottle Kiln, and the Empress of Kaolin with her likenesses. Where a box lies on its picture is written here as x, y, width,
 * height and depth, and {@code tools/underclay_beasts.py}, which paints the pictures, has the same numbers.
 * While one is up, light shows in its cracks. A heap is dark, and so is a kiln whose fire is out.
 */
final class BossRenderers {
    private BossRenderers() {}

    static final class State extends LivingEntityRenderState {
        boolean heap;
        /** Each length rides the wave a little after the one before it. */
        float wave;
        /** How far through a bite it is, from 0 to 1. */
        float bite;
        /** How far down the Empress is, from 0 standing to 1 kneeling. */
        float down;
    }

    private static CubeListBuilder box(int[] part, float x, float y, float z) {
        return CubeListBuilder.create().texOffs(part[0], part[1]).addBox(x, y, z, part[2], part[3], part[4]);
    }

    // ---- The head: a skull of shards with a jaw that works, two blades behind, and a neck. ----
    static final class Head extends EntityModel<State> {
        static final int[] SKULL = {0, 0, 12, 10, 12}, JAW = {0, 22, 10, 3, 10}, NECK = {0, 35, 8, 8, 8}, HORN = {48, 0, 2, 7, 2}, TOOTH = {56, 0, 1, 2, 1};
        private final ModelPart head, jaw, neck;

        static LayerDefinition layer() {
            MeshDefinition mesh = new MeshDefinition();
            PartDefinition root = mesh.getRoot();
            PartDefinition head = root.addOrReplaceChild("head", box(SKULL, -6, -10, -9), PartPose.offset(0, 12, 0));
            head.addOrReplaceChild("jaw", box(JAW, -5, 0, -10), PartPose.offset(0, 0.5f, 2));
            for (int i = 0; i < 2; i++) {
                head.addOrReplaceChild("horn" + i, box(HORN, -1, -7, -1), PartPose.offsetAndRotation(i == 0 ? -4 : 4, -9, 1, -0.7f, 0, i == 0 ? -0.3f : 0.3f));
                head.addOrReplaceChild("tooth" + i, box(TOOTH, -0.5f, 0, -0.5f), PartPose.offset(i == 0 ? -4 : 4, 0, -8));
            }
            root.addOrReplaceChild("neck", box(NECK, -4, -4, 0), PartPose.offset(0, 17, 2));
            return LayerDefinition.create(mesh, 64, 64);
        }

        Head(ModelPart root) {
            super(root);
            head = root.getChild("head");
            jaw = head.getChild("jaw");
            neck = root.getChild("neck");
        }

        @Override
        public void setupAnim(State s) {
            super.setupAnim(s);
            neck.visible = !s.heap;
            if (s.heap) {
                // On its side on the ground, with its mouth open.
                head.setPos(0, 19, 2);
                head.setRotation(0.1f, 0.4f, 1.15f);
                jaw.xRot = 0.8f;
                return;
            }
            head.yRot = s.yRot * Mth.DEG_TO_RAD;
            head.xRot = s.xRot * Mth.DEG_TO_RAD;
            head.y += Mth.sin(s.ageInTicks * 0.1f) * 1.2f;
            neck.y += Mth.sin(s.ageInTicks * 0.1f - 0.6f) * 0.8f;
            // It snaps when it strikes, and gapes as it breathes.
            jaw.xRot = 0.18f + 0.12f * Mth.sin(s.ageInTicks * 0.07f) + 0.7f * Mth.sin(s.bite * Mth.PI);
        }
    }

    // ---- One length of body: a block of shards with two blades on its back. ----
    static final class Length extends EntityModel<State> {
        static final int[] BODY = {0, 0, 14, 12, 14}, BLADE = {56, 0, 2, 6, 2};
        private final ModelPart body;
        private final ModelPart[] blades = new ModelPart[2];

        static LayerDefinition layer() {
            MeshDefinition mesh = new MeshDefinition();
            PartDefinition body = mesh.getRoot().addOrReplaceChild("body", box(BODY, -7, -12, -7), PartPose.offset(0, 23, 0));
            for (int i = 0; i < 2; i++) body.addOrReplaceChild("blade" + i, box(BLADE, -1, -6, -1), PartPose.offsetAndRotation(i == 0 ? -3 : 3, -11.5f, i == 0 ? -2 : 3, -0.4f, 0, i == 0 ? -0.25f : 0.3f));
            return LayerDefinition.create(mesh, 64, 32);
        }

        Length(ModelPart root) {
            super(root);
            body = root.getChild("body");
            for (int i = 0; i < 2; i++) blades[i] = body.getChild("blade" + i);
        }

        @Override
        public void setupAnim(State s) {
            super.setupAnim(s);
            if (s.heap) {
                // What is left of it: low, askew, its blades fallen flat.
                body.y = 24;
                body.yScale = 0.4f;
                body.xScale = body.zScale = 1.12f;
                body.setRotation(0, 0.5f, 0);
                for (int i = 0; i < 2; i++) blades[i].zRot = i == 0 ? -1.5f : 1.5f;
                return;
            }
            body.y += Mth.sin(s.ageInTicks * 0.1f - s.wave) * 1.5f - 1.5f;
            body.zRot = Mth.sin(s.ageInTicks * 0.1f - s.wave) * 0.06f;
        }
    }

    // ---- The Bottle Kiln: a round belly of brick on four legs, drawn in to a neck, with a fire door in front. ----
    static final class Kiln extends EntityModel<State> {
        static final int[] BELLY = {0, 0, 24, 16, 24}, SHOULDER = {0, 40, 16, 8, 16}, NECK = {96, 0, 8, 12, 8}, LEG = {96, 20, 5, 10, 5};
        private final ModelPart body;
        private final ModelPart[] legs = new ModelPart[4];

        static LayerDefinition layer() {
            MeshDefinition mesh = new MeshDefinition();
            PartDefinition root = mesh.getRoot();
            PartDefinition body = root.addOrReplaceChild("body", box(BELLY, -12, -16, -12), PartPose.offset(0, 14, 0));
            body.addOrReplaceChild("shoulder", box(SHOULDER, -8, -8, -8), PartPose.offset(0, -16, 0));
            body.addOrReplaceChild("neck", box(NECK, -4, -12, -4), PartPose.offset(0, -24, 0));
            for (int i = 0; i < 4; i++) root.addOrReplaceChild("leg" + i, box(LEG, -2.5f, 0, -2.5f), PartPose.offset(i % 2 == 0 ? -8 : 8, 14, i < 2 ? -8 : 8));
            return LayerDefinition.create(mesh, 128, 64);
        }

        Kiln(ModelPart root) {
            super(root);
            body = root.getChild("body");
            for (int i = 0; i < 4; i++) legs[i] = root.getChild("leg" + i);
        }

        @Override
        public void setupAnim(State s) {
            super.setupAnim(s);
            float go = Math.min(1, s.walkAnimationSpeed);
            for (int i = 0; i < 4; i++) legs[i].xRot = Mth.cos(s.walkAnimationPos * 0.5f + (i == 0 || i == 3 ? 0 : Mth.PI)) * 0.6f * go;
            // It rocks as it walks, and heaves when it tramples.
            body.zRot = Mth.sin(s.walkAnimationPos * 0.5f) * 0.05f * go;
            body.xRot = Mth.sin(s.bite * Mth.PI) * 0.35f;
            body.y += Mth.sin(s.ageInTicks * 0.08f) * 0.4f;
        }
    }

    // ---- The Empress: a figure of porcelain in a bell of a skirt, a blade in one hand and a plate on the other shoulder. ----
    static final class Lady extends EntityModel<State> {
        static final int[] LOWER = {0, 0, 12, 10, 12}, UPPER = {48, 0, 8, 6, 8}, HEM = {0, 22, 14, 2, 14}, BODY = {56, 14, 6, 8, 4}, HEAD = {0, 38, 6, 6, 6}, BUN = {24, 38, 4, 3, 4}, TIARA = {40, 38, 6, 2, 1},
                ARM = {80, 0, 2, 10, 2}, GUARD = {80, 12, 3, 1, 3}, PLATE = {76, 16, 4, 2, 4}, BLADE = {56, 26, 1, 16, 1};
        private final ModelPart skirt, upper, head, sword, other;
        private final boolean mirror;

        private static CubeListBuilder and(CubeListBuilder to, int[] part, float x, float y, float z) {
            return to.texOffs(part[0], part[1]).addBox(x, y, z, part[2], part[3], part[4]);
        }

        /** She holds the blade in her right hand. In a mirror it is the left. */
        static LayerDefinition layer(boolean mirror) {
            MeshDefinition mesh = new MeshDefinition();
            PartDefinition root = mesh.getRoot();
            // The skirt stands on the ground: a bell, narrow at the waist, with a hem that stands out.
            root.addOrReplaceChild("skirt", and(and(box(LOWER, -6, -10, -6), HEM, -7, -2, -7), UPPER, -4, -16, -4), PartPose.offset(0, 24, 0));
            PartDefinition upper = root.addOrReplaceChild("upper", box(BODY, -3, -8, -2), PartPose.offset(0, 8, 0));
            // Hair in a knot, set back, and a tiara that stands up over her brow.
            upper.addOrReplaceChild("head", and(and(box(HEAD, -3, -6, -3), BUN, -2, -9, -1), TIARA, -3, -8, -3.5f), PartPose.offset(0, -8, 0));
            int side = mirror ? 1 : -1;
            PartDefinition sword = upper.addOrReplaceChild("sword", box(ARM, -1, -1, -1), PartPose.offset(side * 4, -7, 0));
            sword.addOrReplaceChild("blade", and(box(GUARD, -1.5f, -0.5f, -1.5f), BLADE, -0.5f, 0.5f, -0.5f), PartPose.offset(0, 9, 0));
            upper.addOrReplaceChild("other", and(box(ARM, -1, -1, -1), PLATE, -2, -2.5f, -2), PartPose.offset(-side * 4, -7, 0));
            return LayerDefinition.create(mesh, 96, 64);
        }

        Lady(ModelPart root, boolean mirror) {
            super(root);
            this.mirror = mirror;
            skirt = root.getChild("skirt");
            upper = root.getChild("upper");
            head = upper.getChild("head");
            sword = upper.getChild("sword");
            other = upper.getChild("other");
        }

        @Override
        public void setupAnim(State s) {
            super.setupAnim(s);
            float go = Math.min(1, s.walkAnimationSpeed), down = s.down, side = mirror ? 1 : -1;
            float thrust = Mth.sin(s.bite * Mth.PI);
            head.yRot = s.yRot * Mth.DEG_TO_RAD * (1 - down);
            head.xRot = s.xRot * Mth.DEG_TO_RAD * (1 - down) + down * 0.45f;
            // She glides: the bell of the skirt sways, and she leans into her step and into a thrust.
            skirt.zRot = Mth.sin(s.walkAnimationPos * 0.5f) * 0.04f * go;
            // Kneeling, the skirt sinks, and she bows over the blade, whose point is on the ground.
            skirt.yScale = 1 - down * 0.3f;
            upper.y += down * 4.8f + Mth.sin(s.ageInTicks * 0.07f) * 0.2f;
            upper.xRot = 0.03f + go * 0.1f + thrust * 0.25f * (1 - down) + down * 0.35f;
            upper.yRot = (side * -0.25f + side * thrust * 0.3f) * (1 - down);
            // On guard the blade points at whoever stands before her.
            sword.xRot = Mth.lerp(down, -1.2f - thrust * 0.35f + Mth.sin(s.ageInTicks * 0.09f) * 0.04f, -0.35f);
            sword.zRot = side * -0.1f * (1 - down);
            other.xRot = Mth.lerp(down, 0.35f, -0.2f);
            other.zRot = side * -0.45f * (1 - down);
        }
    }

    /** The light in the cracks. */
    private static final class Glow<M extends EntityModel<State>> extends RenderLayer<State, M> {
        private final Identifier glow;

        Glow(RenderLayerParent<State, M> parent, String name) {
            super(parent);
            glow = MiniContent.id("textures/entity/beast/" + name + "_glow.png");
        }

        @Override
        public void submit(PoseStack pose, SubmitNodeCollector to, int light, State s, float yRot, float xRot) {
            if (!s.heap) to.order(1).submitModel(getParentModel(), s, pose, RenderTypes.eyes(glow), light, OverlayTexture.NO_OVERLAY, s.outlineColor);
        }
    }

    private static final class Renderer<T extends Mob, M extends EntityModel<State>> extends MobRenderer<T, State, M> {
        private final Identifier picture;
        private final BiConsumer<T, State> tell;
        private final float size;

        /** {@code glows} says whether there is a second picture of it, for the light in its cracks. */
        Renderer(EntityRendererProvider.Context context, M model, float shadow, float size, String picture, boolean glows, BiConsumer<T, State> tell) {
            super(context, model, shadow);
            this.size = size;
            this.picture = MiniContent.id("textures/entity/beast/" + picture + ".png");
            this.tell = tell;
            if (glows) addLayer(new Glow<>(this, picture));
        }

        @Override
        public State createRenderState() {
            return new State();
        }

        @Override
        public Identifier getTextureLocation(State state) {
            return picture;
        }

        @Override
        public void extractRenderState(T mob, State state, float partial) {
            super.extractRenderState(mob, state, partial);
            state.bite = mob.getSwingAnimation(partial);
            tell.accept(mob, state);
        }

        @Override
        protected void scale(State state, PoseStack pose) {
            pose.scale(size, size, size);
        }

        /** A heap does not turn red and fall over when it is taken in: it is gone. */
        @Override
        protected float getFlipDegrees() {
            return 0;
        }
    }

    private static <T extends Mob, M extends EntityModel<State>> void draw(String name, EntityType<T> type, Function<ModelPart, M> model, Supplier<LayerDefinition> layer, float shadow, BiConsumer<T, State> tell) {
        draw(name, type, model, layer, shadow, 1, tell);
    }

    /** {@code size} is how many times as big as its model it is drawn. */
    private static <T extends Mob, M extends EntityModel<State>> void draw(String name, EntityType<T> type, Function<ModelPart, M> model, Supplier<LayerDefinition> layer, float shadow, float size, BiConsumer<T, State> tell) {
        draw(name, name, true, type, model, layer, shadow, size, tell);
    }

    /** {@code picture} is the name of its picture, which two can share. */
    private static <T extends Mob, M extends EntityModel<State>> void draw(String name, String picture, boolean glows, EntityType<T> type, Function<ModelPart, M> model, Supplier<LayerDefinition> layer, float shadow, float size,
            BiConsumer<T, State> tell) {
        ModelLayerLocation where = new ModelLayerLocation(MiniContent.id(name), "main");
        ModelLayerRegistry.registerModelLayer(where, layer::get);
        EntityRendererProvider<T> renderer = context -> new Renderer<>(context, model.apply(context.bakeLayer(where)), shadow, size, picture, glows, tell);
        Registry.register(BuiltInClientRegistries.ENTITY_RENDERER, MiniContent.id(name), renderer);
    }

    static void register() {
        draw("old_crazing", Bosses.OLD_CRAZING, Head::new, Head::layer, 0.9f, (OldCrazing m, State s) -> s.heap = m.heap());
        draw("old_crazing_part", Bosses.PART, Length::new, Length::layer, 0.8f, (OldCrazing.Part m, State s) -> {
            s.heap = m.heap();
            s.wave = m.getId() * 0.7f;
        });
        // A kiln whose fire is out is as dark as a heap.
        draw("bottle_kiln", Bosses.BOTTLE_KILN, Kiln::new, Kiln::layer, 1.4f, 1.25f, (BottleKiln m, State s) -> s.heap = !m.lit());
        // A likeness is her in a mirror, with her own picture.
        draw("empress", "empress", false, Bosses.EMPRESS, root -> new Lady(root, false), () -> Lady.layer(false), 0.45f, 1.1f, (Empress m, State s) -> s.down = m.down(1));
        draw("empress_likeness", "empress", false, Bosses.LIKENESS, root -> new Lady(root, true), () -> Lady.layer(true), 0.45f, 1.1f, (Empress.Likeness m, State s) -> s.down = 0);
    }
}

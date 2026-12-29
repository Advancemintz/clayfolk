package dev.clayfolk.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.serialization.MapCodec;
import dev.clayfolk.folk.CompanionItem;
import dev.clayfolk.folk.Rider;
import java.util.function.Consumer;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.util.Unit;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/** A clay person in the hand or in a slot, with the very same skin as when they walk. */
final class PersonItem implements SpecialModelRenderer<PersonItem.Who> {
    /** How big they are in a slot. */
    private static final float SCALE = 0.4f;

    record Who(int faction, int look, int clay, boolean baked, int glaze) {}

    record Unbaked() implements SpecialModelRenderer.Unbaked<Who> {
        static final MapCodec<Unbaked> CODEC = MapCodec.unit(new Unbaked());

        @Override
        public SpecialModelRenderer<Who> bake(BakingContext context) {
            return new PersonItem(context.entityModelSet().bakeLayer(SoldierRenderer.LAYER));
        }

        @Override
        public MapCodec<Unbaked> type() {
            return CODEC;
        }
    }

    private static final class Still extends Model<Unit> {
        Still(ModelPart root) {
            super(SoldierRenderer.bare(root), RenderTypes::entityCutout);
        }
    }

    private final Still model;

    private PersonItem(ModelPart root) {
        model = new Still(root);
    }

    private static void stand(PoseStack pose) {
        // Bodies are drawn upside down and looking away, from the neck.
        pose.translate(0.5f, 0, 0.5f);
        pose.scale(SCALE, -SCALE, -SCALE);
        pose.translate(0, -1.5f, 0);
    }

    @Override
    public void submit(Who who, PoseStack pose, SubmitNodeCollector out, int light, int overlay, boolean foil, int outline) {
        pose.pushPose();
        stand(pose);
        out.submitModel(model, Unit.INSTANCE, pose, ClaySkins.person(who.faction, who.look, who.clay, who.baked, who.glaze), light, overlay, outline);
        pose.popPose();
    }

    @Override
    public void getExtents(Consumer<Vector3fc> out) {
        PoseStack pose = new PoseStack();
        stand(pose);
        model.root().getExtentsForGui(pose, out);
    }

    @Override
    public Who extractArgument(ItemStack stack) {
        Rider r = CompanionItem.rider(stack);
        return new Who(r.faction(), Math.floorMod(r.name().hashCode(), ClaySkins.LOOKS), r.clay(), r.baked(), r.glaze());
    }
}

package dev.clayfolk.client;

import com.mojang.serialization.MapCodec;
import dev.clayfolk.mini.Piece;
import dev.clayfolk.mini.PieceItem;
import dev.clayfolk.mini.Shape;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.resources.model.ResolvableModel;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/** Shows a piece as its material's own block, shrunk and cut to shape. */
final class PieceItemModel implements ItemModel {
    private static final float SCALE = 0.6f;

    @Override
    public void update(ItemStackRenderState output, ItemStack item, ItemModelResolver resolver, ItemDisplayContext context, @Nullable ClientLevel level, @Nullable ItemOwner owner, int seed) {
        Piece piece = PieceItem.piece(item);
        // Icons are cached, so say how this one differs from the full block.
        output.appendModelIdentityElement(this);
        output.appendModelIdentityElement(piece);
        // What is held or shown is in the middle, however it sits when placed.
        Vector3f low = new Vector3f(1), high = new Vector3f();
        for (Shape.Box b : piece.shape().boxes) {
            low.min(new Vector3f(b.x0(), b.y0(), b.z0()));
            high.max(new Vector3f(b.x1(), b.y1(), b.z1()));
        }
        for (Shape.Box b : piece.shape().boxes) {
            int first = output.activeLayerCount;
            resolver.appendItemLayers(output, new ItemStack(piece.material()), context, level, owner, seed);
            Matrix4f cut = new Matrix4f().translation(0.5f, 0.5f, 0.5f).scale(SCALE)
                    .translate(b.x0() - (low.x + high.x) / 2, b.y0() - (low.y + high.y) / 2, b.z0() - (low.z + high.z) / 2)
                    .scale(b.x1() - b.x0(), b.y1() - b.y0(), b.z1() - b.z0());
            for (int i = first; i < output.activeLayerCount; i++) output.layers[i].setLocalTransform(cut);
        }
    }

    record Unbaked() implements ItemModel.Unbaked {
        static final MapCodec<Unbaked> CODEC = MapCodec.unit(new Unbaked());

        @Override
        public MapCodec<? extends ItemModel.Unbaked> type() {
            return CODEC;
        }

        @Override
        public ItemModel bake(ItemModel.BakingContext context, Matrix4fc transformation) {
            return new PieceItemModel();
        }

        @Override
        public void resolveDependencies(ResolvableModel.Resolver resolver) {}
    }
}

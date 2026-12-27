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
        int first = output.activeLayerCount;
        resolver.appendItemLayers(output, new ItemStack(piece.material()), context, level, owner, seed);
        Shape s = piece.shape();
        Matrix4f shrink = new Matrix4f().translation(0.5f, 0.5f, 0.5f)
                .scale(SCALE * (s.x1 - s.x0), SCALE * (s.y1 - s.y0), SCALE * (s.z1 - s.z0))
                .translate(-0.5f, -0.5f, -0.5f);
        for (int i = first; i < output.activeLayerCount; i++) output.layers[i].setLocalTransform(shrink);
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

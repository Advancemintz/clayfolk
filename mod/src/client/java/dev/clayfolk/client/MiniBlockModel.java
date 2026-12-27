package dev.clayfolk.client;

import dev.clayfolk.mini.Piece;
import dev.clayfolk.mini.PieceGrid;
import dev.clayfolk.mini.Shape;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.client.model.loading.v1.wrapper.WrapperBlockStateModel;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableQuadView;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * Draws a mini block as part of the chunk, so it costs nothing per frame
 * beyond its faces. Hidden faces are skipped, and touching faces of one
 * material become a single rectangle.
 */
final class MiniBlockModel extends WrapperBlockStateModel {
    private static final int N = PieceGrid.SIZE;

    MiniBlockModel(BlockStateModel fallback) {
        super(fallback);
    }

    @Override
    public void emitQuads(QuadEmitter out, BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random, Predicate<@Nullable Direction> cull) {
        if (!(level.getBlockEntityRenderData(pos) instanceof PieceGrid grid)) return;
        for (Direction face : Direction.values()) {
            PieceGrid beside = level.getBlockEntityRenderData(pos.relative(face)) instanceof PieceGrid g ? g : null;
            for (int depth = 0; depth < N; depth++) {
                // The outermost layer can be hidden by a full block next door.
                if (depth == 0 && cull.test(face)) continue;
                drawLayer(out, level, pos, grid, beside, face, depth);
            }
        }
        drawSmallShapes(out, level, pos, grid, cull);
    }

    /** One slice of cube faces, {@code depth} pieces in from the surface. */
    private static void drawLayer(QuadEmitter out, BlockAndTintGetter level, BlockPos pos, PieceGrid grid, @Nullable PieceGrid beside, Direction face, int depth) {
        Piece[] faces = new Piece[N * N];
        boolean any = false;
        for (int v = 0; v < N; v++) {
            for (int u = 0; u < N; u++) {
                Piece p = at(grid, face, u, v, depth);
                if (p == null || p.shape() != Shape.CUBE) continue;
                Piece front = depth > 0 ? at(grid, face, u, v, depth - 1) : beside == null ? null : at(beside, face, u, v, N - 1);
                if (front != null && front.shape() == Shape.CUBE && (front.solid() || front.material() == p.material())) continue;
                faces[u + v * N] = p;
                any = true;
            }
        }
        if (!any) return;
        for (int v = 0; v < N; v++) {
            for (int u = 0; u < N; u++) {
                Piece p = faces[u + v * N];
                if (p == null) continue;
                int w = 1, h = 1;
                while (u + w < N && p.equals(faces[u + w + v * N])) w++;
                while (v + h < N && row(faces, p, u, v + h, w)) h++;
                for (int y = v; y < v + h; y++) for (int x = u; x < u + w; x++) faces[x + y * N] = null;
                quad(out, level, pos, p, face, u / (float) N, v / (float) N, (u + w) / (float) N, (v + h) / (float) N, depth / (float) N);
            }
        }
    }

    private static boolean row(Piece[] faces, Piece p, int u, int v, int w) {
        for (int i = 0; i < w; i++) if (!p.equals(faces[u + i + v * N])) return false;
        return true;
    }

    /** Reads a cell by its place on a face: across, up, and in from the surface. */
    private static @Nullable Piece at(PieceGrid grid, Direction face, int u, int v, int depth) {
        int m = N - 1;
        return switch (face) {
            case UP -> grid.get(u, m - depth, m - v);
            case DOWN -> grid.get(u, depth, v);
            case NORTH -> grid.get(m - u, v, depth);
            case SOUTH -> grid.get(u, v, m - depth);
            case WEST -> grid.get(depth, v, u);
            case EAST -> grid.get(m - depth, v, m - u);
        };
    }

    private static void drawSmallShapes(QuadEmitter out, BlockAndTintGetter level, BlockPos pos, PieceGrid grid, Predicate<@Nullable Direction> cull) {
        for (int y = 0; y < N; y++) {
            for (int z = 0; z < N; z++) {
                for (int x = 0; x < N; x++) {
                    Piece p = grid.get(x, y, z);
                    if (p == null || p.shape() == Shape.CUBE) continue;
                    Shape s = p.shape();
                    float x0 = (x + s.x0) / N, y0 = (y + s.y0) / N, z0 = (z + s.z0) / N;
                    float x1 = (x + s.x1) / N, y1 = (y + s.y1) / N, z1 = (z + s.z1) / N;
                    for (Direction face : Direction.values()) {
                        float depth = switch (face) {
                            case UP -> 1 - y1;
                            case DOWN -> y0;
                            case NORTH -> z0;
                            case SOUTH -> 1 - z1;
                            case WEST -> x0;
                            case EAST -> 1 - x1;
                        };
                        if (depth == 0 && cull.test(face)) continue;
                        if (hidden(grid, p, x, y, z, face)) continue;
                        switch (face) {
                            case UP -> quad(out, level, pos, p, face, x0, 1 - z1, x1, 1 - z0, depth);
                            case DOWN -> quad(out, level, pos, p, face, x0, z0, x1, z1, depth);
                            case NORTH -> quad(out, level, pos, p, face, 1 - x1, y0, 1 - x0, y1, depth);
                            case SOUTH -> quad(out, level, pos, p, face, x0, y0, x1, y1, depth);
                            case WEST -> quad(out, level, pos, p, face, z0, y0, z1, y1, depth);
                            case EAST -> quad(out, level, pos, p, face, 1 - z1, y0, 1 - z0, y1, depth);
                        }
                    }
                }
            }
        }
    }

    /** Whether a small shape's face lies against something that covers it. */
    private static boolean hidden(PieceGrid grid, Piece p, int x, int y, int z, Direction face) {
        Shape s = p.shape();
        boolean touches = switch (face) {
            case UP -> s.y1 == 1;
            case DOWN -> s.y0 == 0;
            case NORTH -> s.z0 == 0;
            case SOUTH -> s.z1 == 1;
            case WEST -> s.x0 == 0;
            case EAST -> s.x1 == 1;
        };
        int nx = x + face.getStepX(), ny = y + face.getStepY(), nz = z + face.getStepZ();
        if (!touches || !PieceGrid.inside(nx, ny, nz)) return false;
        Piece next = grid.get(nx, ny, nz);
        return next != null && (next.solid() || next.equals(p));
    }

    private static void quad(QuadEmitter out, BlockAndTintGetter level, BlockPos pos, Piece piece, Direction face, float left, float bottom, float right, float top, float depth) {
        BlockState material = piece.material().defaultBlockState();
        for (BakedQuad source : faceOf(material, face)) {
            BakedQuad.MaterialInfo info = source.materialInfo();
            out.square(face, left, bottom, right, top, depth);
            // Textures line up across pieces, as they do on full blocks.
            out.materialBake(new Material.Baked(info.sprite(), info.layer().translucent()), MutableQuadView.BAKE_LOCK_UV);
            int color = -1;
            if (info.isTinted()) {
                BlockTintSource tint = Minecraft.getInstance().getBlockColors().getTintSource(material, info.tintIndex());
                if (tint != null) color = 0xFF000000 | tint.colorInWorld(material, level, pos);
            }
            out.color(color, color, color, color);
            out.emit();
        }
    }

    private static List<BakedQuad> faceOf(BlockState material, Direction face) {
        List<BlockStateModelPart> parts = new ArrayList<>();
        Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(material).collectParts(RandomSource.create(42), parts);
        List<BakedQuad> quads = new ArrayList<>();
        for (BlockStateModelPart part : parts) quads.addAll(part.getQuads(face));
        return quads;
    }

    /** The grid says exactly what is drawn, but neighbours matter too. */
    @Override
    public @Nullable Object createGeometryKey(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random) {
        return null;
    }

    @Override
    public Material.Baked particleMaterial(BlockAndTintGetter level, BlockPos pos, BlockState state) {
        if (level.getBlockEntityRenderData(pos) instanceof PieceGrid grid && !grid.isEmpty()) {
            BlockState material = grid.pieces().getFirst().material().defaultBlockState();
            return Minecraft.getInstance().getModelManager().getBlockStateModelSet().getParticleMaterial(material);
        }
        return super.particleMaterial(level, pos, state);
    }

    /** Glass pieces need the see-through layer, so allow for every kind. */
    @Override
    public int materialFlags(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random) {
        return BakedQuad.FLAG_TRANSLUCENT | BakedQuad.FLAG_ANIMATED;
    }

    @Override
    public boolean hasMaterialFlag(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random, int flag) {
        return (materialFlags(level, pos, state, random) & flag) != 0;
    }
}

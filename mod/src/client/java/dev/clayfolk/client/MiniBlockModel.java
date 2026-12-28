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

    /** One face of something smaller than a cube, as it lies on that side of the block. */
    private static final class Patch {
        final Piece piece;
        final float depth;
        float left, bottom, right, top;

        Patch(Piece piece, Direction face, float x0, float y0, float z0, float x1, float y1, float z1) {
            this.piece = piece;
            depth = switch (face) {
                case UP -> N - y1;
                case DOWN -> y0;
                case NORTH -> z0;
                case SOUTH -> N - z1;
                case WEST -> x0;
                case EAST -> N - x1;
            };
            left = switch (face) {
                case UP, DOWN, SOUTH -> x0;
                case NORTH -> N - x1;
                case WEST -> z0;
                case EAST -> N - z1;
            };
            right = left + (face.getAxis() == Direction.Axis.X ? z1 - z0 : x1 - x0);
            bottom = face == Direction.UP ? N - z1 : face == Direction.DOWN ? z0 : y0;
            top = bottom + (face.getAxis() == Direction.Axis.Y ? z1 - z0 : y1 - y0);
        }

        /** Takes in another that carries on where this one ends. */
        boolean join(Patch p) {
            if (depth != p.depth || !piece.equals(p.piece)) return false;
            if (bottom == p.bottom && top == p.top && (right == p.left || p.right == left)) {
                left = Math.min(left, p.left);
                right = Math.max(right, p.right);
                return true;
            }
            if (left == p.left && right == p.right && (top == p.bottom || p.top == bottom)) {
                bottom = Math.min(bottom, p.bottom);
                top = Math.max(top, p.top);
                return true;
            }
            return false;
        }
    }

    private static void drawSmallShapes(QuadEmitter out, BlockAndTintGetter level, BlockPos pos, PieceGrid grid, Predicate<@Nullable Direction> cull) {
        List<int[]> small = new ArrayList<>();
        for (int y = 0; y < N; y++) {
            for (int z = 0; z < N; z++) {
                for (int x = 0; x < N; x++) {
                    Piece p = grid.get(x, y, z);
                    if (p != null && p.shape() != Shape.CUBE) small.add(new int[] {x, y, z});
                }
            }
        }
        if (small.isEmpty()) return;
        for (Direction face : Direction.values()) {
            boolean covered = cull.test(face);
            List<Patch> patches = new ArrayList<>();
            for (int[] c : small) {
                Piece p = grid.get(c[0], c[1], c[2]);
                for (Shape.Box b : p.shape().boxes) {
                    if (hidden(grid, p, b, c[0], c[1], c[2], face)) continue;
                    Patch patch = new Patch(p, face, c[0] + b.x0(), c[1] + b.y0(), c[2] + b.z0(), c[0] + b.x1(), c[1] + b.y1(), c[2] + b.z1());
                    if (patch.depth == 0 && covered) continue;
                    add(patches, patch);
                }
            }
            for (Patch q : patches) quad(out, level, pos, q.piece, face, q.left / N, q.bottom / N, q.right / N, q.top / N, q.depth / N);
        }
    }

    /** Adds a face to the others, joined to as many of them as it can be. */
    private static void add(List<Patch> patches, Patch patch) {
        for (int i = patches.size() - 1; i >= 0; i--) {
            if (!patches.get(i).join(patch)) continue;
            patch = patches.remove(i);
            i = patches.size(); // longer now, so it may meet another
        }
        patches.add(patch);
    }

    /** Whether one face of a box lies against something that covers it. */
    private static boolean hidden(PieceGrid grid, Piece p, Shape.Box b, int x, int y, int z, Direction face) {
        for (Shape.Box o : p.shape().boxes) if (o != b && end(b, face) == 1 - end(o, face.getOpposite()) && covers(o, b, face.getAxis())) return true;
        int nx = x + face.getStepX(), ny = y + face.getStepY(), nz = z + face.getStepZ();
        if (end(b, face) != 1 || !PieceGrid.inside(nx, ny, nz)) return false;
        Piece next = grid.get(nx, ny, nz);
        if (next == null) return false;
        if (next.solid()) return true;
        if (next.material() != p.material() && !next.material().defaultBlockState().isSolidRender()) return false;
        for (Shape.Box o : next.shape().boxes) if (end(o, face.getOpposite()) == 1 && covers(o, b, face.getAxis())) return true;
        return false;
    }

    /** How far a box reaches towards a side, from 0 to 1. */
    private static float end(Shape.Box b, Direction face) {
        return switch (face) {
            case UP -> b.y1();
            case DOWN -> 1 - b.y0();
            case NORTH -> 1 - b.z0();
            case SOUTH -> b.z1();
            case WEST -> 1 - b.x0();
            case EAST -> b.x1();
        };
    }

    /** Whether {@code o} hides all of {@code b}, seen along an axis. */
    private static boolean covers(Shape.Box o, Shape.Box b, Direction.Axis axis) {
        return (axis == Direction.Axis.X || o.x0() <= b.x0() && o.x1() >= b.x1())
                && (axis == Direction.Axis.Y || o.y0() <= b.y0() && o.y1() >= b.y1())
                && (axis == Direction.Axis.Z || o.z0() <= b.z0() && o.z1() >= b.z1());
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

package dev.chysalis.ripen.client;

import dev.chysalis.ripen.block.TerrainBlock;
import dev.chysalis.ripen.config.RipenConfig;
import net.fabricmc.fabric.api.client.renderer.v1.Renderer;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.Mesh;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableMesh;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * Chunk-mesh geometry of catalogue terrain ({@link TerrainBlock}). Everything that depends only on the block
 * state (the top surface and the steps inside the block) is built once per state and style and cached as a
 * Fabric mesh; per block only the bottom and the four sides are added, each side only where it rises above
 * the neighbouring terrain (faces between two terrain blocks that meet are never drawn).
 *
 * <p>Styles ({@code render_style}): fast (the four corners joined into one quad or two triangles), smooth
 * (2x2 grid on the curved bilinear patch), smooth_fine (4x4), terraced (4x4 cells, quarter-block steps),
 * chunky (2x2 cells, half-block steps). Planar shapes are always a single quad. Only generated terrain is
 * simplified like this; player-made chiseled blocks are Chysalis' and keep every bit.
 */
final class TerrainMesher {
    private TerrainMesher() {}

    private static final Map<BlockState, Mesh[]> TOPS = new ConcurrentHashMap<>();
    /** Set while building the cached part of a grass block (risers use full grass sides). */
    private static final ThreadLocal<Boolean> GRASS = ThreadLocal.withInitial(() -> false);

    /** Drops cached meshes (style change, resource reload). */
    static void clear() {
        TOPS.clear();
    }

    private static String style() {
        return RipenConfig.defaults().render_style;
    }

    /** Cells per side for stepped styles, 0 for surface styles. */
    private static int stepCells(String style) {
        return switch (style) {
            case "bits" -> 16; // every bit column, like Chysalis' own blocks (most polygons)
            case "terraced" -> 4;
            case "chunky" -> 2;
            default -> 0;
        };
    }

    static void emit(QuadEmitter e, BlockAndTintGetter view, BlockPos pos, BlockState state, Predicate<Direction> cull) {
        TerrainBlock block = (TerrainBlock) state.getBlock();
        BlockState mat = block.materialState();
        Mesh faces = MaterialFaces.of(mat, view, pos);
        String style = style();
        // texture variation: each block's faces get one of 8 orientations (rotation x mirror), like vanilla's random
        // rotations of grass, dirt and sand, so slopes don't show the same tile over and over
        int orient = orientation(pos);
        Mesh[] tops = TOPS.computeIfAbsent(state, k -> new Mesh[8]);
        Mesh top = tops[orient];
        if (top == null) {
            MutableMesh mm = Renderer.get().mutableMesh();
            GRASS.set(GrassSides.isGrass(mat));
            Faces.ORIENT.set(orient);
            try {
                buildTop(mm.emitter(), faces, TerrainBlock.corners(state), style);
            } finally {
                GRASS.set(false);
                Faces.ORIENT.set(0);
            }
            top = mm.immutableCopy();
            tops[orient] = top;
        }
        boolean hang = block.hanging();
        // ceilings (cave roofs): the same geometry upside down
        if (hang) e.pushTransform(TerrainMesher::flip);
        try {
            top.outputTo(e);
            Faces.ORIENT.set(orient);
            emitSidesAndBottom(e, view, pos, mat, faces, style, hang ? d -> cull.test(d == Direction.DOWN ? Direction.UP : d) : cull, state);
        } finally {
            Faces.ORIENT.set(0);
            if (hang) e.popTransform();
        }
    }

    /** Mirrors a quad top to bottom (y -> 1 - y), keeping it facing outwards (vertex order reversed). */
    private static boolean flip(net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableQuadView q) {
        float[] x = new float[4], y = new float[4], z = new float[4], u = new float[4], v = new float[4];
        float[] nx = new float[4], ny = new float[4], nz = new float[4];
        int[] col = new int[4], light = new int[4];
        boolean[] hasN = new boolean[4];
        for (int i = 0; i < 4; i++) {
            x[i] = q.x(i);
            y[i] = 1f - q.y(i);
            z[i] = q.z(i);
            u[i] = q.u(i);
            v[i] = q.v(i);
            col[i] = q.color(i);
            light[i] = q.lightmap(i);
            hasN[i] = q.hasNormal(i);
            if (hasN[i]) {
                nx[i] = q.normalX(i);
                ny[i] = -q.normalY(i);
                nz[i] = q.normalZ(i);
            }
        }
        for (int i = 0; i < 4; i++) {
            int k = (4 - i) & 3; // 0, 3, 2, 1
            q.pos(i, x[k], y[k], z[k]);
            q.uv(i, u[k], v[k]);
            q.color(i, col[k]);
            q.lightmap(i, light[k]);
            if (hasN[k]) q.normal(i, nx[k], ny[k], nz[k]);
        }
        Direction nf = q.nominalFace();
        if (nf != null && nf.getAxis() == Direction.Axis.Y) q.nominalFace(nf.getOpposite());
        Direction cf = q.cullFace();
        if (cf != null && cf.getAxis() == Direction.Axis.Y) q.cullFace(cf.getOpposite());
        return true;
    }

    /** 0..7: rotation (bits 0-1) and mirror (bit 2) of the textures of the block at pos. */
    static int orientation(BlockPos pos) {
        long h = pos.asLong() * 0xC2B2AE3D27D4EB4FL;
        return (int) ((h >>> 41) & 7);
    }

    private static void emitSidesAndBottom(QuadEmitter e, BlockAndTintGetter view, BlockPos pos, BlockState mat, Mesh faces,
                                           String style, Predicate<Direction> cull, BlockState state) {
        int[] c = TerrainBlock.corners(state);
        int cells = stepCells(style);
        for (Direction d : Direction.Plane.HORIZONTAL) {
            if (cull.test(d)) continue;
            BlockState n = view.getBlockState(pos.relative(d));
            boolean hang = ((TerrainBlock) state.getBlock()).hanging();
            int[] nc = n.getBlock() instanceof TerrainBlock nt && nt.hanging() == hang ? TerrainBlock.corners(n) : null;
            int grass = !hang && GrassSides.enabled() && GrassSides.isGrass(mat) ? GrassSides.level(view, pos, d) : -1;
            int flip = GrassSides.variant(pos, d);
            if (cells == 0) side(e, faces, d, c, nc, grass, flip);
            else steppedSide(e, faces, d, c, nc, cells, style, grass, flip);
        }
        if (!cull.test(Direction.DOWN)) bottom(e, faces, c, cells);
    }

    /**
     * The underside, only below the part of the block that has something in it: a block that grows over a slope
     * is empty along its low edge, and a full bottom face there showed as a paper-thin overhang with the
     * material's underside (dirt under grass) above the block below.
     */
    private static void bottom(QuadEmitter e, Mesh faces, int[] c, int cells) {
        int n = cells > 0 ? cells : 4;
        boolean[] occ = new boolean[n * n];
        boolean all = true;
        int[] q = cells > 0 ? steps(c, cells) : null;
        for (int j = 0; j < n; j++)
            for (int i = 0; i < n; i++) {
                boolean o = q != null ? q[i + n * j] > 0 : Math.round(TerrainBlock.height(c, (i + 0.5f) / n, (j + 0.5f) / n)) > 0;
                occ[i + n * j] = o;
                all &= o;
            }
        if (all) {
            Faces.polygon(e, faces, Direction.DOWN, new float[]{0, 0, 1, 0, 0, 0, 1, 0, 0, 1, 0, 1}, null);
            return;
        }
        for (int j = 0; j < n; j++) {
            int i = 0;
            while (i < n) {
                if (!occ[i + n * j]) {
                    i++;
                    continue;
                }
                int i0 = i;
                while (i < n && occ[i + n * j]) i++;
                float x0 = i0 / (float) n, x1 = i / (float) n, z0 = j / (float) n, z1 = (j + 1) / (float) n;
                Faces.polygon(e, faces, Direction.DOWN, new float[]{x0, 0, z1, x0, 0, z0, x1, 0, z0, x1, 0, z1}, null);
            }
        }
    }

    // ---- state-only geometry (cached) ------------------------------------------------------------

    private static void buildTop(QuadEmitter e, Mesh faces, int[] c, String style) {
        int cells = stepCells(style);
        if (cells > 0) {
            stepped(e, faces, c, cells, style);
            return;
        }
        boolean planar = c[0] + c[3] == c[1] + c[2];
        if (planar) {
            quadUp(e, faces, 0, 0, 1, 1, c[0], c[2], c[3], c[1]);
            return;
        }
        if ("fast".equals(style)) {
            // two triangles; split along the flatter diagonal (looks like natural terrain, never folds sharply)
            float nw = c[0] / 16f, ne = c[1] / 16f, sw = c[2] / 16f, se = c[3] / 16f;
            if (Math.abs(c[0] - c[3]) <= Math.abs(c[1] - c[2])) {
                Faces.polygon(e, faces, Direction.UP, new float[]{0, nw, 0, 0, sw, 1, 1, se, 1}, null);
                Faces.polygon(e, faces, Direction.UP, new float[]{0, nw, 0, 1, se, 1, 1, ne, 0}, null);
            } else {
                Faces.polygon(e, faces, Direction.UP, new float[]{0, nw, 0, 0, sw, 1, 1, ne, 0}, null);
                Faces.polygon(e, faces, Direction.UP, new float[]{0, sw, 1, 1, se, 1, 1, ne, 0}, null);
            }
            return;
        }
        int n = "smooth_fine".equals(style) ? 4 : 2;
        for (int j = 0; j < n; j++)
            for (int i = 0; i < n; i++) {
                float u0 = i / (float) n, u1 = (i + 1) / (float) n, v0 = j / (float) n, v1 = (j + 1) / (float) n;
                quadUp(e, faces, u0, v0, u1, v1, TerrainBlock.height(c, u0, v0), TerrainBlock.height(c, u0, v1),
                        TerrainBlock.height(c, u1, v1), TerrainBlock.height(c, u1, v0));
            }
    }

    /** Upward quad over [u0,u1]x[v0,v1] with corner heights in bits, vanilla vertex order. */
    private static void quadUp(QuadEmitter e, Mesh faces, float u0, float v0, float u1, float v1,
                               float h00, float h01, float h11, float h10) {
        Faces.polygon(e, faces, Direction.UP, new float[]{u0, h00 / 16f, v0, u0, h01 / 16f, v1, u1, h11 / 16f, v1, u1, h10 / 16f, v0}, null);
    }

    /**
     * Step heights (bits) of the cells of a stepped style. Halves round down, so thin layers are never drawn
     * thicker than they are; where that leaves a cell empty but the block has ground there (its collision
     * column), the cell gets a thin plate at its real height instead of a whole step (no holes, no lumps).
     */
    static int[] steps(int[] c, int cells) {
        int unit = 16 / cells;
        int[] q = new int[cells * cells];
        for (int j = 0; j < cells; j++)
            for (int i = 0; i < cells; i++) {
                float h = TerrainBlock.height(c, (i + 0.5f) / cells, (j + 0.5f) / cells);
                int s = (int) Math.floor((h + unit / 2f - 0.01f) / unit) * unit;
                if (s <= 0) {
                    int col = Math.round(TerrainBlock.height(c, ((i * 4 / cells) + 0.5f) / 4f, ((j * 4 / cells) + 0.5f) / 4f));
                    if (col > 0) s = Math.max(1, Math.round(h));
                }
                q[i + cells * j] = Math.max(0, Math.min(16, s));
            }
        return q;
    }

    private static void stepped(QuadEmitter e, Mesh faces, int[] c, int cells, String style) {
        int[] q = steps(c, cells);
        for (int j = 0; j < cells; j++)
            for (int i = 0; i < cells; i++) {
                int h = q[i + cells * j];
                if (h <= 0) continue;
                float u0 = i / (float) cells, u1 = (i + 1) / (float) cells, v0 = j / (float) cells, v1 = (j + 1) / (float) cells;
                quadUp(e, faces, u0, v0, u1, v1, h, h, h, h);
            }
        // risers between cells (inside the block)
        for (int j = 0; j < cells; j++)
            for (int i = 0; i < cells; i++) {
                float h0 = q[i + cells * j] / 16f;
                if (i + 1 < cells) riser(e, faces, (i + 1) / (float) cells, j, cells, h0, q[i + 1 + cells * j] / 16f, true);
                if (j + 1 < cells) riser(e, faces, (j + 1) / (float) cells, i, cells, h0, q[i + cells * (j + 1)] / 16f, false);
            }
    }

    private static void riser(QuadEmitter e, Mesh faces, float at, int k, int cells, float h0, float h1, boolean alongX) {
        if (Math.abs(h0 - h1) < 1e-4f) return;
        boolean grassMaterial = GRASS.get();
        float a = k / (float) cells, b = (k + 1) / (float) cells;
        float top = Math.max(h0, h1), bot = Math.min(h0, h1);
        Direction d = alongX ? (h0 > h1 ? Direction.EAST : Direction.WEST) : (h0 > h1 ? Direction.SOUTH : Direction.NORTH);
        float[] pa = alongX ? new float[]{at, a} : new float[]{a, at};
        float[] pb = alongX ? new float[]{at, b} : new float[]{b, at};
        if (GrassSides.enabled() && grassMaterial) GrassSides.side(e, faces, d, pa, pb, top, top, bot, bot, 4, 0);
        else Faces.sideQuad(e, faces, d, pa, pb, top, top, bot, bot);
    }

    // ---- sides (per block: depend on the neighbour) ------------------------------------------------

    /** Corner heights (bits) at the two ends of face d, in edge-parameter order (see {@link Faces#edgePoint}). */
    private static int[] edge(int[] c, Direction d) {
        return switch (d) {
            case NORTH -> new int[]{c[0], c[1]};
            case SOUTH -> new int[]{c[2], c[3]};
            case WEST -> new int[]{c[0], c[2]};
            default -> new int[]{c[1], c[3]}; // EAST
        };
    }

    /** Linear edge: draw where this block's edge rises above the neighbour's matching edge. */
    /** Side quad: the material's own faces, or natural grass at {@code grass} (0..4) when that is >= 0. */
    private static void sideQuad(QuadEmitter e, Mesh faces, Direction d, float[] a, float[] b, float ta, float tb, float ba, float bb,
                                 int grass, int flip) {
        if (grass >= 0) GrassSides.side(e, faces, d, a, b, ta, tb, ba, bb, grass, flip);
        else Faces.sideQuad(e, faces, d, a, b, ta, tb, ba, bb);
    }

    private static void side(QuadEmitter e, Mesh faces, Direction d, int[] c, int[] nc, int grass, int flip) {
        int[] a = edge(c, d);
        int[] b = nc == null ? new int[]{0, 0} : edge(nc, d.getOpposite());
        float a0 = a[0] / 16f, a1 = a[1] / 16f, b0 = b[0] / 16f, b1 = b[1] / 16f;
        boolean in0 = a0 > b0 + 1e-4f, in1 = a1 > b1 + 1e-4f;
        if (!in0 && !in1) return;
        float[] p0 = Faces.edgePoint(d, 0f), p1 = Faces.edgePoint(d, 1f);
        if (in0 && in1) {
            sideQuad(e, faces, d, p0, p1, a0, a1, b0, b1, grass, flip);
            return;
        }
        // the edges cross: only the part where this block is higher (a triangle)
        float t = (a0 - b0) / ((a0 - b0) - (a1 - b1));
        float[] pm = Faces.edgePoint(d, t);
        float hm = a0 + (a1 - a0) * t;
        if (in0) sideQuad(e, faces, d, p0, pm, a0, hm, b0, hm, grass, flip);
        else sideQuad(e, faces, d, pm, p1, hm, a1, hm, b1, grass, flip);
    }

    private static void steppedSide(QuadEmitter e, Mesh faces, Direction d, int[] c, int[] nc, int cells, String style,
                                    int grass, int flip) {
        int[] q = steps(c, cells);
        int[] nq = nc == null ? null : steps(nc, cells);
        for (int k = 0; k < cells; k++) {
            int i = d == Direction.WEST ? 0 : d == Direction.EAST ? cells - 1 : k;
            int j = d == Direction.NORTH ? 0 : d == Direction.SOUTH ? cells - 1 : k;
            float top = q[i + cells * j] / 16f, bot = 0f;
            if (nq != null) {
                int ni = d == Direction.WEST ? cells - 1 : d == Direction.EAST ? 0 : k;
                int nj = d == Direction.NORTH ? cells - 1 : d == Direction.SOUTH ? 0 : k;
                bot = nq[ni + cells * nj] / 16f;
            }
            if (top <= bot + 1e-4f) continue;
            float a = k / (float) cells, b = (k + 1) / (float) cells;
            sideQuad(e, faces, d, Faces.edgePoint(d, a), Faces.edgePoint(d, b), top, top, bot, bot, grass, flip);
        }
    }
}

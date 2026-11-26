package dev.chysalis.ripen.client;

import dev.chysalis.ripen.Ripen;
import dev.chysalis.ripen.compat.Recipes;
import dev.chysalis.ripen.config.RipenConfig;
import dev.chysalis.ripen.core.Surface;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.Mesh;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.state.BlockState;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.function.Predicate;

/**
 * Draws Ripen's chiseled terrain straight from its recipe (Chysalis 0.5.1+ recipe renderer), without building
 * the 4096 bits on the client. Styles (Mod Menu, {@code render_style}):
 * <ul>
 *   <li><b>smooth</b>: the surface as a 4x4 grid of quads (flat areas: one quad). About as many quads as the
 *       visible faces of 3-4 normal blocks; no stair-step moire, smooth light.</li>
 *   <li><b>smooth_fine</b>: 8x8 grid, rounder hills, more quads.</li>
 *   <li><b>terraced</b>: 4x4 flat steps of a quarter block (a chunky "bits" look, cheap).</li>
 *   <li><b>bits</b>: Chysalis' own voxel mesh (every bit; slowest).</li>
 * </ul>
 * Faces between two terrain blocks that meet are never drawn (neighbours are read from their recipes); faces
 * against full blocks are culled like vanilla.
 */
public final class TerrainRenderer {
    private TerrainRenderer() {}

    private static MethodHandle recipeSource, recipeParams;
    private static Class<?> recipeClass;

    /** Registers with Chysalis if it has recipe renderers (0.5.1+). */
    public static void register() {
        try {
            ClassLoader cl = TerrainRenderer.class.getClassLoader();
            Class<?> render = Class.forName("dev.chysalis.api.client.ChysalisRender", true, cl);
            Class<?> iface = Class.forName("dev.chysalis.api.client.ChysalisRender$RecipeRenderer", true, cl);
            recipeClass = Class.forName("dev.chysalis.block.GridRecipe", true, cl);
            MethodHandles.Lookup l = MethodHandles.publicLookup();
            recipeSource = l.findVirtual(recipeClass, "source", MethodType.methodType(Identifier.class));
            recipeParams = l.findVirtual(recipeClass, "params", MethodType.methodType(int[].class));
            MethodHandle reg = l.findStatic(render, "registerRecipeRenderer", MethodType.methodType(void.class, Identifier.class, iface));
            Object proxy = Proxy.newProxyInstance(cl, new Class<?>[]{iface}, (p, m, a) -> switch (m.getName()) {
                case "emit" -> emit(cast(a[0]), (int[]) a[1], (QuadEmitter) a[2], (BlockAndTintGetter) a[3], (BlockPos) a[4], castPred(a[5]));
                case "hashCode" -> System.identityHashCode(p);
                case "equals" -> p == a[0];
                default -> "ripen terrain renderer";
            });
            reg.invoke(Recipes.TERRAIN, proxy);
        } catch (Throwable t) {
            Ripen.LOG.info("Ripen: smooth terrain rendering needs Chysalis 0.5.1+ ({}); terrain is drawn as bits", t.toString());
        }
    }

    @SuppressWarnings("unchecked")
    private static List<BlockState> cast(Object o) {
        return (List<BlockState>) o;
    }

    @SuppressWarnings("unchecked")
    private static Predicate<Direction> castPred(Object o) {
        return (Predicate<Direction>) o;
    }

    private static volatile boolean warned;

    static boolean emit(List<BlockState> mats, int[] params, QuadEmitter emitter, BlockAndTintGetter view, BlockPos pos,
                        Predicate<Direction> cull) {
        String style = RipenConfig.defaults().render_style;
        if ("bits".equals(style)) return false;
        int[] c = Recipes.controls(params);
        if (c == null || mats.isEmpty()) return false;
        try {
            Ctx x = new Ctx(mats.get(0), view, pos, emitter, cull);
            if ("terraced".equals(style) || "chunky".equals(style)) terraced(x, c);
            else smooth(x, c, "smooth_fine".equals(style) ? 8 : "fast".equals(style) ? 2 : 4);
            return true;
        } catch (Throwable t) {
            if (!warned) {
                warned = true;
                Ripen.LOG.error("Ripen: could not draw terrain at {}; using bits", pos, t);
            }
            return false;
        }
    }

    // ---- shared state of one block --------------------------------------------------------------------

    private static final class Ctx {
        final BlockState mat;
        final BlockAndTintGetter view;
        final BlockPos pos;
        final QuadEmitter e;
        final Predicate<Direction> cull;
        final Mesh faces;
        final int[][] neighbour = new int[6][]; // controls of neighbouring terrain blocks (null: not terrain)
        final boolean[] read = new boolean[6];

        Ctx(BlockState mat, BlockAndTintGetter view, BlockPos pos, QuadEmitter e, Predicate<Direction> cull) {
            this.mat = mat;
            this.view = view;
            this.pos = pos;
            this.e = e;
            this.cull = cull;
            this.faces = MaterialFaces.of(mat, view, pos);
        }

        int[] terrain(Direction d) {
            int i = d.ordinal();
            if (!read[i]) {
                read[i] = true;
                neighbour[i] = terrainControls(view.getBlockEntityRenderData(pos.relative(d)));
            }
            return neighbour[i];
        }
    }

    /** Controls of a Ripen terrain recipe (render data of a neighbour), or null. */
    static int[] terrainControls(Object renderData) {
        if (renderData == null || recipeClass == null || !recipeClass.isInstance(renderData)) return null;
        try {
            if (!Recipes.TERRAIN.equals(recipeSource.invoke(renderData))) return null;
            return Recipes.controls((int[]) recipeParams.invoke(renderData));
        } catch (Throwable t) {
            return null;
        }
    }

    // ---- smooth ------------------------------------------------------------------------------------

    private static void smooth(Ctx x, int[] c, int n) {
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (int v : c) {
            lo = Math.min(lo, v);
            hi = Math.max(hi, v);
        }
        if (hi - lo <= 1) n = 1; // flat: one quad
        float[] h = new float[(n + 1) * (n + 1)];
        for (int j = 0; j <= n; j++)
            for (int i = 0; i <= n; i++) h[i + (n + 1) * j] = Surface.heightAt(c, i / (float) n, j / (float) n) / 16f;
        boolean capTop = !x.cull.test(Direction.UP) && x.terrain(Direction.UP) == null;
        for (int j = 0; j < n; j++)
            for (int i = 0; i < n; i++) {
                float u0 = i / (float) n, u1 = (i + 1) / (float) n, v0 = j / (float) n, v1 = (j + 1) / (float) n;
                // vanilla up-face order: (u0,v0) (u0,v1) (u1,v1) (u1,v0)
                float[] q = {u0, h[i + (n + 1) * j], v0, u0, h[i + (n + 1) * (j + 1)], v1,
                        u1, h[i + 1 + (n + 1) * (j + 1)], v1, u1, h[i + 1 + (n + 1) * j], v0};
                float[] in = clip(clip(q, 0f, true), 1f, false);
                if (in != null) polygon(x, Direction.UP, in, null);
                if (capTop) { // surface runs above this block and nothing grows there: close it flat at the top
                    float[] over = clip(q, 1f, true);
                    if (over != null) {
                        for (int k = 1; k < over.length; k += 3) over[k] = 1f;
                        polygon(x, Direction.UP, over, null);
                    }
                }
            }
        for (Direction d : Direction.Plane.HORIZONTAL) side(x, c, d, n);
        bottom(x, lo);
    }

    /** One side: strips from the neighbour's surface (or the block bottom) up to this block's edge. */
    private static void side(Ctx x, int[] c, Direction d, int n) {
        if (x.cull.test(d)) return;
        int[] nb = x.terrain(d);
        for (int s = 0; s < n; s++) {
            float a = s / (float) n, b = (s + 1) / (float) n;
            float[] ea = edgePoint(d, a), eb = edgePoint(d, b);
            float ta = clamp01(Surface.heightAt(c, ea[0], ea[1]) / 16f), tb = clamp01(Surface.heightAt(c, eb[0], eb[1]) / 16f);
            float ba = 0f, bb = 0f;
            if (nb != null) { // the neighbour's surface along the same edge (seen from its side)
                float[] na = mirror(d, ea), nbp = mirror(d, eb);
                ba = clamp01(Surface.heightAt(nb, na[0], na[1]) / 16f);
                bb = clamp01(Surface.heightAt(nb, nbp[0], nbp[1]) / 16f);
            }
            if (ta <= ba + 1e-4f && tb <= bb + 1e-4f) continue;
            ba = Math.min(ba, ta);
            bb = Math.min(bb, tb);
            sideQuad(x, d, ea, eb, ta, tb, ba, bb);
        }
    }

    /** Point on the edge of face d at parameter t (0..1), returned as (u, v) on the top plane. */
    private static float[] edgePoint(Direction d, float t) {
        return switch (d) {
            case NORTH -> new float[]{t, 0f};
            case SOUTH -> new float[]{t, 1f};
            case WEST -> new float[]{0f, t};
            default -> new float[]{1f, t}; // EAST
        };
    }

    /** The same point in the neighbour's coordinates. */
    private static float[] mirror(Direction d, float[] p) {
        return switch (d) {
            case NORTH -> new float[]{p[0], 1f};
            case SOUTH -> new float[]{p[0], 0f};
            case WEST -> new float[]{1f, p[1]};
            default -> new float[]{0f, p[1]};
        };
    }

    /** Vertical quad on face d between edge points a and b, from bottoms ba/bb up to tops ta/tb, vanilla order. */
    private static void sideQuad(Ctx x, Direction d, float[] a, float[] b, float ta, float tb, float ba, float bb) {
        // vanilla vertex order per face: top-left, bottom-left, bottom-right, top-right as seen from outside
        float[] pa = {a[0], 0, a[1]}, pb = {b[0], 0, b[1]};
        boolean swap = d == Direction.NORTH || d == Direction.EAST; // edge parameter runs right-to-left there
        float[] L = swap ? pb : pa, R = swap ? pa : pb;
        float tl = swap ? tb : ta, tr = swap ? ta : tb, bl = swap ? bb : ba, br = swap ? ba : bb;
        float[] q = {L[0], tl, L[2], L[0], bl, L[2], R[0], br, R[2], R[0], tr, R[2]};
        polygon(x, d, q, new float[]{tl, tl, tr, tr});
    }

    private static void bottom(Ctx x, int lo) {
        if (lo <= 0 || x.cull.test(Direction.DOWN)) return;
        polygon(x, Direction.DOWN, new float[]{0, 0, 1, 0, 0, 0, 1, 0, 0, 1, 0, 1}, null);
    }

    // ---- terraced ----------------------------------------------------------------------------------

    private static final int T = 4; // 4x4 steps per block

    private static int step(int[] c, int i, int j) {
        float h = Surface.heightAt(c, (i + 0.5f) / T, (j + 0.5f) / T);
        return Math.round(h / 4f) * 4; // quarter-block steps (bits)
    }

    private static void terraced(Ctx x, int[] c) {
        int[] q = new int[T * T];
        int lo = Integer.MAX_VALUE;
        for (int j = 0; j < T; j++)
            for (int i = 0; i < T; i++) {
                q[i + T * j] = step(c, i, j);
                lo = Math.min(lo, q[i + T * j]);
            }
        boolean capTop = !x.cull.test(Direction.UP) && x.terrain(Direction.UP) == null;
        for (int j = 0; j < T; j++)
            for (int i = 0; i < T; i++) {
                int hq = q[i + T * j];
                float y = hq / 16f;
                if (y <= 0f || (y > 1f && !capTop)) continue;
                y = Math.min(1f, y);
                float u0 = i / (float) T, u1 = (i + 1) / (float) T, v0 = j / (float) T, v1 = (j + 1) / (float) T;
                polygon(x, Direction.UP, new float[]{u0, y, v0, u0, y, v1, u1, y, v1, u1, y, v0}, null);
            }
        // risers inside the block (towards +x and +z) and at the block edges (against the neighbour)
        for (int j = 0; j < T; j++)
            for (int i = 0; i < T; i++) {
                float h0 = clamp01(q[i + T * j] / 16f);
                if (i + 1 < T) riser(x, (i + 1) / (float) T, j, h0, clamp01(q[i + 1 + T * j] / 16f), true);
                if (j + 1 < T) riser(x, (j + 1) / (float) T, i, h0, clamp01(q[i + T * (j + 1)] / 16f), false);
            }
        for (Direction d : Direction.Plane.HORIZONTAL) {
            if (x.cull.test(d)) continue;
            int[] nb = x.terrain(d);
            for (int k = 0; k < T; k++) {
                int i = d == Direction.WEST ? 0 : d == Direction.EAST ? T - 1 : k;
                int j = d == Direction.NORTH ? 0 : d == Direction.SOUTH ? T - 1 : k;
                float top = clamp01(q[i + T * j] / 16f);
                float bot = 0f;
                if (nb != null) {
                    int ni = d == Direction.WEST ? T - 1 : d == Direction.EAST ? 0 : k;
                    int nj = d == Direction.NORTH ? T - 1 : d == Direction.SOUTH ? 0 : k;
                    bot = clamp01(step(nb, ni, nj) / 16f);
                }
                if (top <= bot + 1e-4f) continue;
                float a = k / (float) T, b = (k + 1) / (float) T;
                sideQuad(x, d, edgePoint(d, a), edgePoint(d, b), top, top, bot, bot);
            }
        }
        bottom(x, lo);
    }

    /** Vertical step between two neighbouring sub-columns inside the block. */
    private static void riser(Ctx x, float at, int k, float h0, float h1, boolean alongX) {
        if (Math.abs(h0 - h1) < 1e-4f) return;
        float a = k / (float) T, b = (k + 1) / (float) T;
        float top = Math.max(h0, h1), bot = Math.min(h0, h1);
        // faces towards the lower side
        Direction d = alongX ? (h0 > h1 ? Direction.EAST : Direction.WEST) : (h0 > h1 ? Direction.SOUTH : Direction.NORTH);
        float[] pa = alongX ? new float[]{at, a} : new float[]{a, at};
        float[] pb = alongX ? new float[]{at, b} : new float[]{b, at};
        sideQuad(x, d, pa, pb, top, top, bot, bot);
    }

    // ---- emission ----------------------------------------------------------------------------------

    /**
     * Emits a polygon (3 to 6 vertices, x y z each, in winding order) once per material quad facing d (grass:
     * side + tinted overlay). Polygons with more than 4 corners are split into a fan. edgeTop: for sides, the
     * height of the top edge above each vertex (texture follows the slope); null for horizontal faces.
     */
    private static void polygon(Ctx x, Direction d, float[] p, float[] edgeTop) {
        int nv = p.length / 3;
        if (nv < 3) return;
        for (int s = 1; s + 1 < nv; s += 2) {
            int v1 = s, v2 = s + 1, v3 = Math.min(s + 2, nv - 1);
            emitQuad(x, d, p, edgeTop, new int[]{0, v1, v2, v3});
        }
    }

    private static void emitQuad(Ctx x, Direction d, float[] p, float[] edgeTop, int[] idx) {
        x.faces.forEach(mq -> {
            if (mq.nominalFace() != d) return;
            float u0 = Float.MAX_VALUE, u1 = -Float.MAX_VALUE, v0 = Float.MAX_VALUE, v1 = -Float.MAX_VALUE;
            for (int i = 0; i < 4; i++) {
                u0 = Math.min(u0, mq.u(i));
                u1 = Math.max(u1, mq.u(i));
                v0 = Math.min(v0, mq.v(i));
                v1 = Math.max(v1, mq.v(i));
            }
            int tintIndex = mq.tintIndex();
            x.e.copyFrom(mq);
            int color = tint(x, tintIndex);
            for (int i = 0; i < 4; i++) {
                int k = idx[i];
                float px = p[k * 3], py = p[k * 3 + 1], pz = p[k * 3 + 2];
                float top = edgeTop == null ? 1f : edgeTop[Math.min(k, edgeTop.length - 1)];
                float fu, fv;
                switch (d) {
                    case UP -> { fu = px; fv = pz; }
                    case DOWN -> { fu = px; fv = 1 - pz; }
                    case NORTH -> { fu = 1 - px; fv = top - py; }
                    case SOUTH -> { fu = px; fv = top - py; }
                    case WEST -> { fu = pz; fv = top - py; }
                    default -> { fu = 1 - pz; fv = top - py; }
                }
                x.e.pos(i, px, py, pz);
                x.e.uv(i, u0 + (u1 - u0) * clamp01(fu), v0 + (v1 - v0) * clamp01(fv));
                if (tintIndex >= 0) x.e.color(i, color);
            }
            if (tintIndex >= 0) x.e.tintIndex(-1); // the chiseled block has no tint of its own: colour baked in
            x.e.nominalFace(d);
            x.e.cullFace(null);
            x.e.emit();
        });
    }

    /** Biome tint of the material (grass, leaves ...) at this position, as ARGB. */
    private static int tint(Ctx x, int tintIndex) {
        if (tintIndex < 0) return 0xFFFFFFFF;
        List<BlockTintSource> sources = Minecraft.getInstance().getBlockColors().getTintSources(x.mat);
        if (sources == null || tintIndex >= sources.size()) return 0xFFFFFFFF;
        return 0xFF000000 | sources.get(tintIndex).colorInWorld(x.mat, x.view, x.pos);
    }

    // ---- geometry helpers ----------------------------------------------------------------------------

    /**
     * Clips a polygon (x y z triples) against the plane y = level, keeping y >= level (keepAbove) or y <= level.
     * Returns null if nothing remains.
     */
    static float[] clip(float[] p, float level, boolean keepAbove) {
        if (p == null) return null;
        int n = p.length / 3;
        float[] out = new float[(n + 2) * 3];
        int m = 0;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            float yi = p[i * 3 + 1], yj = p[j * 3 + 1];
            boolean ii = keepAbove ? yi >= level : yi <= level;
            boolean jj = keepAbove ? yj >= level : yj <= level;
            if (ii) {
                System.arraycopy(p, i * 3, out, m * 3, 3);
                m++;
            }
            if (ii != jj) {
                float t = (level - yi) / (yj - yi);
                out[m * 3] = p[i * 3] + (p[j * 3] - p[i * 3]) * t;
                out[m * 3 + 1] = level;
                out[m * 3 + 2] = p[i * 3 + 2] + (p[j * 3 + 2] - p[i * 3 + 2]) * t;
                m++;
            }
        }
        if (m < 3) return null;
        return java.util.Arrays.copyOf(out, m * 3);
    }

    private static float clamp01(float f) {
        return f < 0 ? 0 : f > 1 ? 1 : f;
    }
}

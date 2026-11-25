package dev.chysalis.ripen.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Polygons of a ripened cell in block units (0..1), in Minecraft's vertex order for each face, so the
 * client mesher only has to copy them into quads. Also the collision columns.
 *
 * <p>A polygon is a float[12]: four vertices (x, y, z). Triangles repeat their last vertex.
 * Every face: one or two top polygons (sloped, facing up), one per side whose edge isn't zero high,
 * and the full bottom.
 */
public final class Geometry {
    private Geometry() {}

    /** Top surface: one quad for planar shapes, two triangles along the split diagonal otherwise. */
    public static List<float[]> top(Corners c) {
        float nw = c.nw() / 16f, ne = c.ne() / 16f, sw = c.sw() / 16f, se = c.se() / 16f;
        List<float[]> out = new ArrayList<>(2);
        // Vanilla up face order: (0,0) NW, (0,1) SW, (1,1) SE, (1,0) NE.
        boolean planar = (c.nw() + c.se()) == (c.ne() + c.sw());
        if (planar) {
            out.add(new float[]{0, nw, 0, 0, sw, 1, 1, se, 1, 1, ne, 0});
        } else if (c.splitNwSe()) {
            out.add(new float[]{0, nw, 0, 0, sw, 1, 1, se, 1, 1, se, 1});
            out.add(new float[]{0, nw, 0, 1, se, 1, 1, ne, 0, 1, ne, 0});
        } else {
            out.add(new float[]{0, nw, 0, 0, sw, 1, 1, ne, 0, 1, ne, 0});
            out.add(new float[]{0, sw, 1, 1, se, 1, 1, ne, 0, 1, ne, 0});
        }
        return out;
    }

    /**
     * One side, face index as in {@link Facing}; null if the edge is zero high on both ends.
     * Vertex order follows vanilla's quads for that face (top-left of the texture first).
     */
    public static float[] side(Corners c, int face) {
        int[] e = c.edge(face);
        if (e[0] == 0 && e[1] == 0) return null;
        float a = e[0] / 16f, b = e[1] / 16f;
        return switch (face & 3) {
            // north: (1,hNE,0) (1,0,0) (0,0,0) (0,hNW,0)
            case Facing.NORTH -> new float[]{1, b, 0, 1, 0, 0, 0, 0, 0, 0, a, 0};
            // east: (1,hSE,1) (1,0,1) (1,0,0) (1,hNE,0)
            case Facing.EAST -> new float[]{1, b, 1, 1, 0, 1, 1, 0, 0, 1, a, 0};
            // south: (0,hSW,1) (0,0,1) (1,0,1) (1,hSE,1)
            case Facing.SOUTH -> new float[]{0, a, 1, 0, 0, 1, 1, 0, 1, 1, b, 1};
            // west: (0,hNW,0) (0,0,0) (0,0,1) (0,hSW,1)
            default -> new float[]{0, a, 0, 0, 0, 0, 0, 0, 1, 0, b, 1};
        };
    }

    /** Vanilla down face: (0,0,1) (0,0,0) (1,0,0) (1,0,1). */
    public static float[] bottom() {
        return new float[]{0, 0, 1, 0, 0, 0, 1, 0, 0, 1, 0, 1};
    }

    /** True if a side face is full height (can be culled like a normal block face). */
    public static boolean fullSide(Corners c, int face) {
        int[] e = c.edge(face);
        return e[0] == 16 && e[1] == 16;
    }

    /**
     * Collision / outline: the cell split into n x n columns, each as high as the surface at its centre
     * (rounded to 1/16, at least 1/16). Index {@code x + n * z}, heights in 1/16 block.
     */
    public static int[] columns(Corners c, int n) {
        int[] out = new int[n * n];
        for (int z = 0; z < n; z++)
            for (int x = 0; x < n; x++) {
                float h = c.heightAt((x + 0.5f) / n, (z + 0.5f) / n);
                out[x + n * z] = Math.max(1, Math.min(16, Math.round(h)));
            }
        return out;
    }

    /** Voxels of the cell as Chysalis sees them (16x16x16, index x + 16 * (y + 16 * z)). */
    public static boolean[] voxels(Corners c) {
        boolean[] v = new boolean[4096];
        for (int z = 0; z < 16; z++)
            for (int x = 0; x < 16; x++) {
                float h = c.heightAt((x + 0.5f) / 16f, (z + 0.5f) / 16f);
                for (int y = 0; y < 16 && y + 0.5f < h; y++) v[x + 16 * (y + 16 * z)] = true;
            }
        return v;
    }

    /** Newell normal of a polygon (not normalised), for tests. */
    public static float[] normal(float[] p) {
        float nx = 0, ny = 0, nz = 0;
        for (int i = 0; i < 4; i++) {
            int j = (i + 1) & 3;
            float x0 = p[i * 3], y0 = p[i * 3 + 1], z0 = p[i * 3 + 2];
            float x1 = p[j * 3], y1 = p[j * 3 + 1], z1 = p[j * 3 + 2];
            nx += (y0 - y1) * (z0 + z1);
            ny += (z0 - z1) * (x0 + x1);
            nz += (x0 - x1) * (y0 + y1);
        }
        return new float[]{nx, ny, nz};
    }
}

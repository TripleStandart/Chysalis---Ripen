package dev.chysalis.ripen.core;

/**
 * The bit-resolution surface of one block column: a smooth (Catmull-Rom) patch through the 4x4 corner
 * heights around the block. Shared by the planner (world generation) and the grid source (which rebuilds
 * the bits on server and clients from the same 16 numbers), so both always agree exactly.
 *
 * <p>Neighbouring blocks use the same corner values along their shared edge, and a Catmull-Rom edge only
 * depends on the four controls on that edge line, so the surface is seamless across blocks and chunks.
 */
public final class Surface {
    private Surface() {}

    /**
     * Voxel heights (in 1/16 block, relative to the block's bottom, may be below 0 or above 16) of the 16x16
     * voxel columns of a block.
     *
     * @param c 16 corner heights, index {@code i + 4 * j} for corner x = i - 1, z = j - 1 relative to the block's
     *          north-west corner (so the block's own corners are i, j in 1..2), same units
     * @return 256 heights, index {@code x + 16 * z}, rounded (same units and base as the controls)
     */
    public static int[] heights(int[] c) {
        int[] out = new int[256];
        float[] row = new float[4];
        for (int z = 0; z < 16; z++) {
            float v = (z + 0.5f) / 16f;
            for (int x = 0; x < 16; x++) {
                float u = (x + 0.5f) / 16f;
                for (int j = 0; j < 4; j++) row[j] = crc(c[4 * j], c[1 + 4 * j], c[2 + 4 * j], c[3 + 4 * j], u);
                float h = crc(row[0], row[1], row[2], row[3], v);
                out[x + 16 * z] = Math.round(h);
            }
        }
        return out;
    }

    /**
     * Catmull-Rom clamped to the segment's own ends: no dips before a step or bumps after it. The clamp only
     * uses p1 and p2, so both blocks sharing an edge compute the same edge curve (seamless).
     */
    static float crc(float p0, float p1, float p2, float p3, float t) {
        float v = cr(p0, p1, p2, p3, t);
        return Math.max(Math.min(p1, p2), Math.min(Math.max(p1, p2), v));
    }

    /** Surface height at any point of the block (u, v in 0..1, x and z), same units as the controls. */
    public static float heightAt(int[] c, float u, float v) {
        float r0 = crc(c[0], c[1], c[2], c[3], u), r1 = crc(c[4], c[5], c[6], c[7], u);
        float r2 = crc(c[8], c[9], c[10], c[11], u), r3 = crc(c[12], c[13], c[14], c[15], u);
        return crc(r0, r1, r2, r3, v);
    }

    /** Catmull-Rom between p1 (t=0) and p2 (t=1). */
    static float cr(float p0, float p1, float p2, float p3, float t) {
        float t2 = t * t, t3 = t2 * t;
        return 0.5f * (2 * p1 + (-p0 + p2) * t + (2 * p0 - 5 * p1 + 4 * p2 - p3) * t2 + (-p0 + 3 * p1 - 3 * p2 + p3) * t3);
    }

    /** Voxels of a block filled up to the surface (heights relative to the block's bottom; index x + 16 * (y + 16 * z)). */
    public static boolean[] solid(int[] heights) {
        boolean[] v = new boolean[4096];
        for (int z = 0; z < 16; z++)
            for (int x = 0; x < 16; x++) {
                int h = Math.max(0, Math.min(16, heights[x + 16 * z]));
                for (int y = 0; y < h; y++) v[x + 16 * (y + 16 * z)] = true;
            }
        return v;
    }
}

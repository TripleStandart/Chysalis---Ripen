package dev.chysalis.ripen.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SurfacePlannerTest {
    private static final int W = SurfacePlanner.W, P = SurfacePlanner.PAD;
    private static final SurfacePlanner.Options NO_BLOCKY = new SurfacePlanner.Options(0f, 0f, 64, 32);

    /** Column tops in blocks (converted to bits). */
    private static final class T {
        final int[] tops = new int[W * W];
        final boolean[] eligible = new boolean[W * W], rocky = new boolean[W * W];

        T(int h) {
            java.util.Arrays.fill(tops, h * 16);
            java.util.Arrays.fill(eligible, true);
        }

        T box(int x0, int z0, int x1, int z1, int h) {
            return bits(x0, z0, x1, z1, h * 16);
        }

        T bits(int x0, int z0, int x1, int z1, int b) {
            for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) tops[(z + P) * W + x + P] = b;
            return this;
        }

        SurfacePlanner.Column[] plan(SurfacePlanner.Options o) {
            return SurfacePlanner.plan(tops, eligible, rocky, -P, -P, 42L, o);
        }

        int top(int x, int z) {
            return tops[(z + P) * W + x + P];
        }
    }

    /** Surface height (bits) at voxel column (vx, vz) of block column (x, z). */
    private static int h(T t, SurfacePlanner.Column[] plan, int x, int z, int vx, int vz) {
        SurfacePlanner.Column c = plan[x + 16 * z];
        return c == null ? t.top(x, z) : Surface.heights(c.controls)[vx + 16 * vz];
    }

    @Test
    void flatGroundIsUntouched() {
        for (SurfacePlanner.Column c : new T(64).plan(NO_BLOCKY)) assertNull(c);
    }

    @Test
    void oneBlockStepBecomesARampOfBits() {
        T t = new T(64).box(-2, 8, 17, 17, 65);
        SurfacePlanner.Column[] p = t.plan(NO_BLOCKY);
        int prev = h(t, p, 5, 6, 8, 0);
        for (int z = 6; z <= 10; z++)
            for (int vz = 0; vz < 16; vz++) {
                int v = h(t, p, 5, z, 8, vz);
                assertTrue(v >= prev, "monotone at z " + z + " vz " + vz);
                assertTrue(v - prev <= 3, "step " + (v - prev) + " at z " + z);
                prev = v;
            }
        assertTrue(p[5 + 16 * 8].min < 65 * 16, "upper edge is cut");
        assertTrue(p[5 + 16 * 7].max > 64 * 16, "lower edge grows bits");
    }

    @Test
    void threeBlockStepsAreSmoothedWallsOfFourStaySharp() {
        T three = new T(64).box(-2, 8, 17, 17, 67);
        SurfacePlanner.Column[] p3 = three.plan(NO_BLOCKY);
        assertTrue(p3[5 + 16 * 8] != null, "a 3-block step is smoothed");
        T four = new T(64).box(-2, 8, 17, 17, 68);
        SurfacePlanner.Column[] p4 = four.plan(NO_BLOCKY);
        for (int x = 0; x < 16; x++) {
            assertNull(p4[x + 16 * 7], "foot of a 4-block wall stays flat");
            assertNull(p4[x + 16 * 8], "top edge of a 4-block wall stays crisp");
        }
    }

    @Test
    void slabsBlendIn() {
        // a row of bottom slabs (half a block) on flat ground: the slab column rises 8 bits, neighbours meet it
        T t = new T(64).bits(-2, 8, 17, 8, 64 * 16 + 8);
        SurfacePlanner.Column[] p = t.plan(NO_BLOCKY);
        assertTrue(p[5 + 16 * 7] != null && p[5 + 16 * 7].max > 64 * 16, "ground beside the slab rises towards it");
        assertTrue(p[5 + 16 * 8] != null, "the slab itself is reshaped");
    }

    @Test
    void surfaceIsSeamlessBetweenBlocks() {
        T t = new T(64);
        for (int z = -P; z < 16 + P; z++)
            for (int x = -P; x < 16 + P; x++)
                t.tops[(z + P) * W + x + P] = 16 * (64 + (int) Math.round(1.2 * Math.sin(x * 0.4) + 1.2 * Math.cos(z * 0.33)));
        SurfacePlanner.Column[] p = t.plan(NO_BLOCKY);
        int jumps = 0;
        for (int z = 0; z < 16; z++)
            for (int x = 0; x < 15; x++)
                for (int vz = 0; vz < 16; vz++)
                    if (Math.abs(h(t, p, x, z, 15, vz) - h(t, p, x + 1, z, 0, vz)) > 3) jumps++;
        assertEquals(0, jumps);
    }

    @Test
    void sameAnswerFromAShiftedWindow() {
        T a = new T(64), b = new T(64);
        for (int z = 0; z < W; z++)
            for (int x = 0; x < W; x++) {
                a.tops[z * W + x] = 16 * hill(x - P, z - P);
                b.tops[z * W + x] = 16 * hill(x - P + 8, z - P);
            }
        SurfacePlanner.Column[] pa = SurfacePlanner.plan(a.tops, a.eligible, a.rocky, -P, -P, 7L, SurfacePlanner.Options.DEFAULT);
        SurfacePlanner.Column[] pb = SurfacePlanner.plan(b.tops, b.eligible, b.rocky, 8 - P, -P, 7L, SurfacePlanner.Options.DEFAULT);
        for (int z = 0; z < 16; z++)
            for (int x = 8; x < 16; x++) {
                SurfacePlanner.Column ca = pa[x + 16 * z], cb = pb[x - 8 + 16 * z];
                assertEquals(ca == null, cb == null, "cell " + x + "," + z);
                if (ca != null) assertTrue(java.util.Arrays.equals(ca.controls, cb.controls), "cell " + x + "," + z);
            }
    }

    private static int hill(int x, int z) {
        return 64 + (int) Math.round(2 * Math.sin(x * 0.3) * Math.cos(z * 0.25));
    }

    @Test
    void ineligibleColumnsAreNotWritten() {
        T t = new T(64).box(-2, 8, 17, 17, 65);
        t.eligible[(8 + P) * W + 5 + P] = false;
        assertNull(t.plan(NO_BLOCKY)[5 + 16 * 8]);
    }

    @Test
    void heightAtMatchesTheVoxelHeights() {
        int[] c = {0, 4, 8, 12, 2, 6, 10, 14, 4, 8, 12, 16, 6, 10, 14, 18};
        int[] h = Surface.heights(c);
        for (int vz = 0; vz < 16; vz++)
            for (int vx = 0; vx < 16; vx++)
                assertEquals(h[vx + 16 * vz], Math.round(Surface.heightAt(c, (vx + 0.5f) / 16f, (vz + 0.5f) / 16f)));
    }

    @Test
    void obstacleCornersArePinnedToTheObstacleTop() {
        int w = SurfacePlanner.W;
        int[] tops = new int[w * w];
        boolean[] eligible = new boolean[w * w], rocky = new boolean[w * w], obstacle = new boolean[w * w];
        java.util.Arrays.fill(tops, 64 * 16 + 2); // snow layer everywhere
        java.util.Arrays.fill(eligible, true);
        int ox = SurfacePlanner.PAD + 5, oz = SurfacePlanner.PAD + 5;
        tops[oz * w + ox] = 64 * 16; // a plant on grass: no snow, kept as it is
        eligible[oz * w + ox] = false;
        obstacle[oz * w + ox] = true;
        SurfacePlanner.Column[] plan = SurfacePlanner.plan(tops, eligible, rocky, obstacle, 0, 0, 1L,
                new SurfacePlanner.Options(0f, 0f, 64, 32));
        // the column east of the obstacle: its two west corners touch the obstacle and must equal its top
        SurfacePlanner.Column east = plan[(5 + 1) + 16 * 5];
        assertEquals(64 * 16, east.controls[5], "north-west corner pinned");
        assertEquals(64 * 16, east.controls[9], "south-west corner pinned");
    }
}

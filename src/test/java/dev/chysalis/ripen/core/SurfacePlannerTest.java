package dev.chysalis.ripen.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SurfacePlannerTest {
    private static final int W = SurfacePlanner.W, P = SurfacePlanner.PAD;
    private static final SurfacePlanner.Options NO_BLOCKY = new SurfacePlanner.Options(0f, 0f);

    private static final class T {
        final int[] tops = new int[W * W];
        final boolean[] eligible = new boolean[W * W], rocky = new boolean[W * W];

        T(int h) {
            java.util.Arrays.fill(tops, h);
            java.util.Arrays.fill(eligible, true);
        }

        T box(int x0, int z0, int x1, int z1, int h) {
            for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) tops[(z + P) * W + x + P] = h;
            return this;
        }

        SurfacePlanner.Column[] plan(SurfacePlanner.Options o) {
            return SurfacePlanner.plan(tops, eligible, rocky, -P, -P, 42L, o);
        }

        int top(int x, int z) {
            return tops[(z + P) * W + x + P];
        }
    }

    /** World height (in bits) of voxel column (vx, vz) of block column (x, z). */
    private static int worldHeight(T t, SurfacePlanner.Column[] plan, int x, int z, int vx, int vz) {
        SurfacePlanner.Column c = plan[x + 16 * z];
        int top = t.top(x, z);
        if (c == null) return top * 16;
        return (top - 1) * 16 + Surface.heights(c.controls)[vx + 16 * vz];
    }

    @Test
    void flatGroundIsUntouched() {
        for (SurfacePlanner.Column c : new T(64).plan(NO_BLOCKY)) assertNull(c);
    }

    @Test
    void oneBlockStepBecomesARampOfBits() {
        T t = new T(64).box(-2, 8, 17, 17, 65); // south half one block higher
        SurfacePlanner.Column[] p = t.plan(NO_BLOCKY);
        // across the step the surface rises gradually, never by more than a few bits between voxel columns
        int prev = worldHeight(t, p, 5, 6, 8, 0);
        for (int z = 6; z <= 10; z++)
            for (int vz = 0; vz < 16; vz++) {
                int h = worldHeight(t, p, 5, z, 8, vz);
                assertTrue(h >= prev, "monotone at z " + z + " vz " + vz);
                assertTrue(h - prev <= 3, "step " + (h - prev) + " at z " + z + " vz " + vz);
                prev = h;
            }
        SurfacePlanner.Column high = p[5 + 16 * 8], low = p[5 + 16 * 7];
        assertTrue(high != null && high.cut, "upper edge block is cut");
        assertTrue(low != null && low.fill, "lower edge block grows into the air above");
    }

    @Test
    void cliffsStaySharp() {
        T t = new T(64).box(-2, 8, 17, 17, 70); // six blocks up
        SurfacePlanner.Column[] p = t.plan(NO_BLOCKY);
        for (int x = 0; x < 16; x++) {
            assertNull(p[x + 16 * 7], "foot of the wall stays flat");
            assertNull(p[x + 16 * 8], "top edge of the wall stays crisp");
        }
    }

    @Test
    void surfaceIsSeamlessBetweenBlocks() {
        T t = new T(64);
        for (int z = -P; z < 16 + P; z++)
            for (int x = -P; x < 16 + P; x++)
                t.tops[(z + P) * W + x + P] = 64 + (int) Math.round(1.2 * Math.sin(x * 0.4) + 1.2 * Math.cos(z * 0.33));
        SurfacePlanner.Column[] p = t.plan(NO_BLOCKY);
        int jumps = 0, checked = 0;
        for (int z = 0; z < 16; z++)
            for (int x = 0; x < 15; x++)
                for (int vz = 0; vz < 16; vz++) {
                    int a = worldHeight(t, p, x, z, 15, vz), b = worldHeight(t, p, x + 1, z, 0, vz);
                    checked++;
                    if (Math.abs(a - b) > 3) jumps++;
                }
        assertTrue(jumps == 0, jumps + " of " + checked + " seams jump more than 3 bits");
    }

    @Test
    void sameAnswerFromAShiftedWindow() {
        T a = new T(64), b = new T(64);
        for (int z = 0; z < W; z++)
            for (int x = 0; x < W; x++) {
                a.tops[z * W + x] = h(x - P, z - P);
                b.tops[z * W + x] = h(x - P + 8, z - P);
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

    private static int h(int x, int z) {
        return 64 + (int) Math.round(2 * Math.sin(x * 0.3) * Math.cos(z * 0.25));
    }

    @Test
    void ineligibleColumnsAreNotWritten() {
        T t = new T(64).box(-2, 8, 17, 17, 65);
        t.eligible[(8 + P) * W + 5 + P] = false;
        assertNull(t.plan(NO_BLOCKY)[5 + 16 * 8]);
    }

    @Test
    void blockyPatchesKeepSomeStepsSharp() {
        T t = new T(64);
        for (int z = -P; z < 16 + P; z++) for (int x = -P; x < 16 + P; x++) t.tops[(z + P) * W + x + P] = 64 + ((x + z) / 3 & 1);
        int smooth = 0, blocky = 0;
        for (SurfacePlanner.Column c : t.plan(NO_BLOCKY)) if (c != null) smooth++;
        for (SurfacePlanner.Column c : t.plan(new SurfacePlanner.Options(0.5f, 0f))) if (c != null) blocky++;
        assertTrue(blocky < smooth, "blocky " + blocky + " smooth " + smooth);
    }

    @Test
    void solidVoxelsFollowHeights() {
        int[] c = new int[16];
        java.util.Arrays.fill(c, 8);
        int[] h = Surface.heights(c);
        for (int v : h) assertEquals(8, v);
        int n = 0;
        for (boolean b : Surface.solid(h)) if (b) n++;
        assertEquals(2048, n);
    }
}

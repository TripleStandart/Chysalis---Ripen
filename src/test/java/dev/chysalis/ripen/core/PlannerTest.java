package dev.chysalis.ripen.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlannerTest {

    /** A window for the given run, everything flat at y=64 and eligible. */
    private static final class Terrain {
        final int run, p, w;
        final int[] eff;
        final boolean[] eligible;

        Terrain(int run) {
            this.run = run;
            p = Planner.pad(run);
            w = Planner.width(run);
            eff = new int[w * w];
            eligible = new boolean[w * w];
            java.util.Arrays.fill(eff, 64);
            java.util.Arrays.fill(eligible, true);
        }

        /** Sets a rectangle of chunk-local columns (may reach into the pad) to height y. */
        Terrain box(int x0, int z0, int x1, int z1, int y) {
            for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) eff[(z + p) * w + (x + p)] = y;
            return this;
        }

        int[] plan(boolean round) {
            return Planner.plan(eff, eligible, run, round);
        }
    }

    private static Shape shape(int[] plan, int x, int z) {
        return Planner.shape(plan[x + 16 * z]);
    }

    private static int facing(int[] plan, int x, int z) {
        return Planner.facing(plan[x + 16 * z]);
    }

    @Test
    void flatGroundStaysFull() {
        int[] plan = new Terrain(1).plan(true);
        for (int c : plan) assertEquals(0, c);
    }

    @Test
    void plateauGetsSlopesAndCorners() {
        // 6x6 plateau one block higher, cells 5..10.
        int[] plan = new Terrain(1).box(5, 5, 10, 10, 65).plan(true);
        assertEquals(Shape.SLOPE, shape(plan, 7, 5));
        assertEquals(Facing.NORTH, facing(plan, 7, 5));
        assertEquals(Shape.SLOPE, shape(plan, 7, 10));
        assertEquals(Facing.SOUTH, facing(plan, 7, 10));
        assertEquals(Shape.SLOPE, shape(plan, 10, 7));
        assertEquals(Facing.EAST, facing(plan, 10, 7));
        assertEquals(Shape.SLOPE, shape(plan, 5, 7));
        assertEquals(Facing.WEST, facing(plan, 5, 7));
        assertEquals(Shape.CORNER_OUT, shape(plan, 5, 5));
        assertEquals(Shape.CORNER_OUT, shape(plan, 10, 10));
        assertNull(shape(plan, 7, 7));          // middle of the plateau
        assertNull(shape(plan, 4, 7));          // the low ground beside it
    }

    @Test
    void notchMakesInnerCorner() {
        // plateau covering the whole window except one low column at chunk (8,8): its 8 neighbours dip.
        Terrain t = new Terrain(1);
        java.util.Arrays.fill(t.eff, 65);
        t.box(8, 8, 8, 8, 64);
        int[] plan = t.plan(true);
        assertEquals(Shape.CORNER_IN, shape(plan, 7, 7));  // diagonal neighbour: one low corner (SE)
        assertEquals(Facing.EAST, facing(plan, 7, 7));
        assertEquals(Shape.SLOPE, shape(plan, 8, 7));      // north of the hole: slopes down into it
        assertEquals(Facing.SOUTH, facing(plan, 8, 7));
    }

    @Test
    void lowLoneBumpAndSaddleStayFull() {
        int[] plan = new Terrain(1).box(3, 3, 3, 3, 65).box(8, 3, 8, 12, 65).plan(true);
        assertNull(shape(plan, 3, 3));    // lone bump: four low corners
        assertNull(shape(plan, 8, 7));    // 1-wide ridge: low on both sides, all four corners low
    }

    @Test
    void cliffsOnlyRoundedWhenAsked() {
        Terrain t = new Terrain(1).box(0, 0, 15, 7, 70); // north half 6 blocks higher
        assertEquals(Shape.SLOPE, shape(t.plan(true), 4, 7));
        assertNull(shape(t.plan(false), 4, 7));
    }

    @Test
    void unknownColumnsCountAsHigh() {
        Terrain t = new Terrain(1).box(0, 0, 15, 15, 65);
        for (int i = 0; i < t.w; i++) t.eff[i] = Planner.UNKNOWN; // the row north of the chunk
        int[] plan = t.plan(true);
        assertNull(shape(plan, 4, 0));
    }

    @Test
    void ineligibleCellsAreNotTouchedButStillShapeNeighbours() {
        Terrain t = new Terrain(1).box(5, 5, 10, 10, 65);
        t.eligible[(5 + t.p) * t.w + (7 + t.p)] = false;
        int[] plan = t.plan(true);
        assertNull(shape(plan, 7, 5));
        assertEquals(Shape.SLOPE, shape(plan, 8, 5));
    }

    @Test
    void gentleSlopeOnLongStraightEdge() {
        // South half one higher: straight edge along z=8 facing north, flat behind.
        int[] plan = new Terrain(2).box(-7, 8, 22, 22, 65).plan(true);
        assertEquals(Shape.GENTLE_LOW, shape(plan, 6, 8));
        assertEquals(Facing.NORTH, facing(plan, 6, 8));
        assertEquals(Shape.GENTLE_HIGH, shape(plan, 6, 9));
        assertNull(shape(plan, 6, 10));
    }

    @Test
    void gentleStopsAtTheEndsOfARun() {
        // Plateau corner at chunk (10, 8): the corner is 1:1, its neighbour too (lateral is a corner).
        int[] plan = new Terrain(2).box(-7, 8, 10, 22, 65).plan(true);
        assertEquals(Shape.CORNER_OUT, shape(plan, 10, 8));
        assertEquals(Shape.SLOPE, shape(plan, 9, 8));
        assertEquals(Shape.GENTLE_LOW, shape(plan, 8, 8));
    }

    @Test
    void narrowRidgeKeepsOneToOne() {
        // 3-wide ridge: the middle row would be the back of both sides -> both stay 1:1.
        int[] plan = new Terrain(2).box(-7, 7, 22, 9, 65).plan(true);
        assertEquals(Shape.SLOPE, shape(plan, 5, 7));
        assertEquals(Shape.SLOPE, shape(plan, 5, 9));
        assertNull(shape(plan, 5, 8));
    }

    @Test
    void shallowSlopeOverFourBlocks() {
        int[] plan = new Terrain(4).box(-15, 6, 30, 30, 65).plan(true);
        assertEquals(Shape.SHALLOW_1, shape(plan, 7, 6));
        assertEquals(Shape.SHALLOW_2, shape(plan, 7, 7));
        assertEquals(Shape.SHALLOW_3, shape(plan, 7, 8));
        assertEquals(Shape.SHALLOW_4, shape(plan, 7, 9));
        assertNull(shape(plan, 7, 10));
    }

    /** The surface is continuous: wherever two neighbouring cells meet, their shared corners agree
     *  (1:1 run; saddles and lone bumps are left full on purpose and skipped). */
    @Test
    void neighboursShareCornerHeights() {
        Terrain t = new Terrain(1);
        java.util.Random r = new java.util.Random(7);
        for (int z = 0; z < t.w; z++)
            for (int x = 0; x < t.w; x++)
                t.eff[z * t.w + x] = 64 + (int) Math.round(1.5 + 1.5 * Math.sin(x * 0.35 + r.nextDouble() * 0.2) * Math.cos(z * 0.3));
        int[] plan = t.plan(true);
        int checked = 0;
        for (int z = 0; z < 16; z++)
            for (int x = 0; x < 15; x++) {
                if (keptWithLowCorners(t, plan, x, z) || keptWithLowCorners(t, plan, x + 1, z)) continue;
                if (Math.abs(t.eff[(z + t.p) * t.w + x + t.p] - t.eff[(z + t.p) * t.w + x + 1 + t.p]) > 1) continue;
                float[] a = edgeWorld(t, plan, x, z, Facing.EAST);
                float[] b = edgeWorld(t, plan, x + 1, z, Facing.WEST);
                assertEquals(a[0], b[0], 1e-4, "east edge at " + x + "," + z);
                assertEquals(a[1], b[1], 1e-4, "east edge at " + x + "," + z);
                checked++;
            }
        assertTrue(checked > 100);
    }

    private static boolean keptWithLowCorners(Terrain t, int[] plan, int x, int z) {
        if (plan[x + 16 * z] != 0) return false;
        int h = t.eff[(z + t.p) * t.w + x + t.p];
        for (int dz = -1; dz <= 1; dz++)
            for (int dx = -1; dx <= 1; dx++)
                if (t.eff[(z + dz + t.p) * t.w + x + dx + t.p] < h) return true;
        return false;
    }

    /** World heights of one edge of a cell (block y + corner fraction), both ends. */
    private static float[] edgeWorld(Terrain t, int[] plan, int x, int z, int face) {
        int h = t.eff[(z + t.p) * t.w + (x + t.p)];
        int code = plan[x + 16 * z];
        if (code == 0) return new float[]{h + 1, h + 1};
        int[] e = Corners.of(Planner.shape(code), Planner.facing(code)).edge(face);
        return new float[]{h + e[0] / 16f, h + e[1] / 16f};
    }

    @Test
    void sameDecisionFromBothChunks() {
        // A hill crossing the chunk border: chunk A's column 15 must equal what chunk B (shifted by 16)
        // decides for its column -1, i.e. the planner only looks at the window.
        Terrain a = new Terrain(2);
        for (int z = 0; z < a.w; z++) for (int x = 0; x < a.w; x++) a.eff[z * a.w + x] = hill(x - a.p, z - a.p);
        int[] pa = a.plan(true);
        // The same terrain seen from a window shifted 8 columns east must decide the overlap the same.
        Terrain c = new Terrain(2);
        for (int z = 0; z < c.w; z++) for (int x = 0; x < c.w; x++) c.eff[z * c.w + x] = hill(x - c.p + 8, z - c.p);
        int[] pc = c.plan(true);
        for (int z = 0; z < 16; z++)
            for (int x = 8; x < 16; x++) assertEquals(pa[x + 16 * z], pc[(x - 8) + 16 * z], "cell " + x + "," + z);
        assertTrue(java.util.Arrays.stream(pa).anyMatch(v -> v != 0));
    }

    private static int hill(int x, int z) {
        double d = Math.sqrt((x - 12) * (x - 12) + (z - 6) * (z - 6));
        return 64 + Math.max(0, 5 - (int) (d / 2.5));
    }
}

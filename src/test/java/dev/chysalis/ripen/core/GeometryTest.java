package dev.chysalis.ripen.core;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GeometryTest {

    @Test
    void slopeFacesDownhill() {
        Corners c = Corners.of(Shape.SLOPE, Facing.NORTH);
        assertEquals(0, c.nw());
        assertEquals(0, c.ne());
        assertEquals(16, c.sw());
        assertEquals(16, c.se());
        assertEquals(8f, c.heightAt(0.5f, 0.5f), 1e-4);
    }

    @Test
    void cornerShapesMatchChysalisExpressions() {
        // corner_out: height = min of the distances from the two low edges; corner_in: max.
        Corners out = Corners.of(Shape.CORNER_OUT, Facing.SOUTH); // high corner NE (x=1, z=0)
        Corners in = Corners.of(Shape.CORNER_IN, Facing.SOUTH);   // low corner SW (x=0, z=1)
        for (float fx = 0; fx <= 1f; fx += 0.125f)
            for (float fz = 0; fz <= 1f; fz += 0.125f) {
                assertEquals(16 * Math.min(fx, 1 - fz), out.heightAt(fx, fz), 1e-3);
                assertEquals(16 * Math.max(fx, 1 - fz), in.heightAt(fx, fz), 1e-3);
            }
    }

    @Test
    void allFacesPointOutwards() {
        for (Shape s : Shape.VALUES)
            for (int f = 0; f < 4; f++) {
                Corners c = Corners.of(s, f);
                for (float[] p : Geometry.top(c)) assertTrue(Geometry.normal(p)[1] > 0, s + " " + f + " top");
                float[] b = Geometry.normal(Geometry.bottom());
                assertTrue(b[1] < 0);
                for (int face = 0; face < 4; face++) {
                    float[] side = Geometry.side(c, face);
                    if (side == null) continue;
                    float[] n = Geometry.normal(side);
                    float out = n[0] * Facing.dx(face) + n[2] * Facing.dz(face);
                    assertTrue(out > 0, s + " facing " + f + " side " + face);
                }
            }
    }

    @Test
    void topTriangulationReproducesTheSurface() {
        for (Shape s : Shape.VALUES)
            for (int f = 0; f < 4; f++) {
                Corners c = Corners.of(s, f);
                List<float[]> top = Geometry.top(c);
                assertEquals(s.planar() ? 1 : 2, top.size(), s.id());
                for (float[] p : top)
                    for (int v = 0; v < 4; v++)
                        assertEquals(c.heightAt(p[v * 3], p[v * 3 + 2]) / 16f, p[v * 3 + 1], 1e-4);
            }
    }

    @Test
    void zeroHighEdgesHaveNoSide() {
        Corners c = Corners.of(Shape.SLOPE, Facing.SOUTH);
        assertNull(Geometry.side(c, Facing.SOUTH));
        assertTrue(Geometry.fullSide(c, Facing.NORTH));
    }

    @Test
    void voxelsAndColumnsFollowTheSlope() {
        Corners c = Corners.of(Shape.SLOPE, Facing.SOUTH);
        boolean[] v = Geometry.voxels(c);
        int count = 0;
        for (boolean b : v) if (b) count++;
        assertEquals(16 * 120, count); // staircase: 15, 14, ... 0 voxels high along the slope
        int[] cols = Geometry.columns(c, 4);
        assertEquals(14, cols[0]);
        assertEquals(2, cols[12]);
    }

    @Test
    void gentlePairJoins() {
        Corners back = Corners.of(Shape.GENTLE_HIGH, Facing.EAST);
        Corners front = Corners.of(Shape.GENTLE_LOW, Facing.EAST);
        // back's east edge meets front's west edge
        assertEquals(back.ne(), front.nw());
        assertEquals(back.se(), front.sw());
    }
}
